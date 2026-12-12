package com.fearmikey.garage.data.sync

import com.fearmikey.garage.data.local.SyncSchema
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Nothing is lost between two phones and Garage Server: on the newest bundled Room schema, a row
 * in every synced table with EVERY column set to a distinctive non-default value (file names,
 * attachments JSON, whole numbers beyond 2^53, ...) is queued by the triggers, serialized, sent
 * through JSON like the server stores it, applied on a second, empty phone, and compared column by
 * column. New tables and columns are covered without touching this test; a table that is neither
 * synced nor listed as device-local, or a file column the retention rule wouldn't count, fails it.
 */
class SyncRoundTripTest {

    /** Tables that deliberately stay on the device, with the reason. */
    private val deviceLocal = mapOf(
        // Queue of LubeLogger deletions still to send to the user's LubeLogger server; meaningless
        // on another device (each phone talks to LubeLogger itself).
        "lubelogger_pending_deletes" to "per-device LubeLogger work queue",
    )

    /** Columns whose name looks like a file but that hold no file name, with the reason. */
    private val notFiles = mapOf(
        "imageOffsetY" to "photo crop offset (a number)",
        "imageOffsetY2" to "photo crop offset (a number)",
        "imageOffsetY3" to "photo crop offset (a number)",
        "lubeLoggerFileLocations" to "paths on the LubeLogger server, not files in Garage's storage",
    )

    private val schema = JdbcSupportDatabase.schemaJson()

    private val entities: Map<String, JsonObject> =
        schema.getAsJsonArray("entities").associate { it.asJsonObject.get("tableName").asString to it.asJsonObject }

    private fun columnsOf(table: String): List<Pair<String, String>> =
        entities.getValue(table).getAsJsonArray("fields").map { f -> f.asJsonObject.let { it.get("columnName").asString to it.get("affinity").asString } }

    @Test
    fun everyTableIsSyncedOrDeliberatelyDeviceLocal() {
        val unclassified = entities.keys - SyncSchema.TABLE_NAMES - deviceLocal.keys
        assertTrue("Tables neither synced (SyncSchema.TABLES) nor device-local: $unclassified", unclassified.isEmpty())
        val gone = SyncSchema.TABLE_NAMES - entities.keys
        assertTrue("SyncSchema lists tables the schema doesn't have: $gone", gone.isEmpty())
        // Every synced table carries its sync key and stamp.
        for (t in SyncSchema.TABLE_NAMES) {
            val cols = columnsOf(t).map { it.first }
            assertTrue("$t lacks uuid/updatedAt", "uuid" in cols && "updatedAt" in cols)
        }
    }

    @Test
    fun everyFileLikeColumnIsCountedAsAFile() {
        val fileLike = Regex("(?i).*(uri|image|photo|file|pdf|receipt|scan|attach|document|picture).*")
        for (t in SyncSchema.TABLE_NAMES) {
            for ((col, _) in columnsOf(t)) {
                if (!fileLike.matches(col) || col in notFiles) continue
                if (!(SyncWire.isFileColumn(col) || col == SyncWire.ATTACHMENTS)) {
                    fail("$t.$col looks like a file column but SyncWire (and Garage Server's retention) wouldn't count it: add it to FILE_COLUMN on both sides, or to notFiles with a reason")
                }
            }
        }
    }

    @Test
    fun everyColumnOfEveryTableSurvivesPushAndPullOntoAnotherPhone() {
        val phoneA = JdbcSupportDatabase.create()
        val expected = fillEveryTable(phoneA)

        // 1. The triggers queued every row; serialize the outbox like a push.
        val outgoing = phoneA.engine().collectOutbox()
        assertEquals(SyncSchema.TABLE_NAMES, outgoing.map { it.entity }.toSet())
        for (r in outgoing) {
            val row = phoneA.query("SELECT * FROM `${r.entity}` WHERE uuid = ?", arrayOf(r.uuid)).use { c ->
                c.moveToFirst(); (0 until c.columnCount).associate { c.getColumnName(it) to (c as JdbcSupportDatabase.RowsCursor).raw(it) }
            }
            for ((col, v) in row) {
                if (col in SyncWire.LOCAL_COLUMNS) continue
                assertTrue("${r.entity}.$col not sent", r.fields.has(col))
                assertEquals("${r.entity}.$col", v?.toString(), r.fields.get(col).takeUnless { it.isJsonNull }?.asString)
            }
            assertEquals(r.updatedAt, row["updatedAt"])
        }

        // 2. Through JSON text (what Garage Server stores and sends back from /changes).
        val remote = outgoing.map { r ->
            val wire = JsonObject().apply {
                addProperty("entity", r.entity); addProperty("uuid", r.uuid); addProperty("updatedAt", r.updatedAt)
                add("fields", r.fields)
            }
            val back = JsonParser.parseString(wire.toString()).asJsonObject
            RemoteRecord(back.get("entity").asString, back.get("uuid").asString, back.get("updatedAt").asLong, null, back.getAsJsonObject("fields"))
        }

        // 3. A second phone applies the page.
        val phoneB = JdbcSupportDatabase.create()
        val result = phoneB.engine().apply(remote.shuffled(java.util.Random(7)), force = false, newCursor = 1)
        assertEquals(remote.size, result.applied)
        assertEquals(0, result.orphans)
        assertEquals(0L, phoneB.long("SELECT COUNT(*) FROM sync_outbox")) // applying isn't an edit

        // 4. Column by column, every table equal (local ids map to the same vehicle).
        val vehicleUuidA = phoneA.rows("vehicles").associate { it["id"] to it["uuid"] }
        val vehicleUuidB = phoneB.rows("vehicles").associate { it["id"] to it["uuid"] }
        for (t in SyncSchema.TABLE_NAMES) {
            val a = phoneA.rows(t).single()
            val b = phoneB.rows(t).single()
            for ((col, v) in a) {
                when (col) {
                    "id" -> Unit
                    "vehicleId" -> assertEquals("$t.vehicleId", vehicleUuidA[v], vehicleUuidB[b[col]])
                    else -> assertEquals("$t.$col", v, b[col])
                }
            }
        }

        // 5. Every file the rows point to is uploaded (named in a pushed record) and downloaded back.
        val expectedFiles = expected.files
        assertEquals(expectedFiles, outgoing.flatMap { SyncWire.referencedFiles(it.fields) }.toSet())
        assertEquals(expectedFiles, result.files)
        assertEquals(expectedFiles, phoneB.engine().referencedFiles())
    }

    @Test
    fun anOlderAppsRecordWithoutNewColumnsLeavesThemAlone() {
        val phone = JdbcSupportDatabase.create()
        fillEveryTable(phone)
        val before = SyncSchema.TABLE_NAMES.associateWith { phone.rows(it).single() }
        // Every table gets an update that names only one field (as from an app or form that
        // doesn't know the others); nothing else may change.
        val updates = SyncSchema.TABLE_NAMES.map { t ->
            val row = before.getValue(t)
            val fields = JsonObject()
            row["vehicleId"]?.let { fields.addProperty("vehicleUuid", phone.str("SELECT uuid FROM vehicles WHERE id = ?", it)) }
            RemoteRecord(t, row["uuid"] as String, (row["updatedAt"] as Long) + 10, null, fields)
        }
        phone.execSQL("DELETE FROM sync_outbox")
        phone.engine().apply(updates, force = false)
        for (t in SyncSchema.TABLE_NAMES) {
            val after = phone.rows(t).single()
            for ((col, v) in before.getValue(t)) {
                if (col == "updatedAt") continue
                assertEquals("$t.$col", v, after[col])
            }
        }
    }

    private class Filled(val files: Set<String>)

    /**
     * One row per synced table (parents first), every column distinctive and non-default,
     * written like Room does (autoGenerate id bound as nullif(?, 0), `INSERT OR ABORT`).
     */
    private fun fillEveryTable(db: JdbcSupportDatabase): Filled {
        val files = HashSet<String>()
        var n = 0
        db.execSQL("INSERT OR ABORT INTO vehicles (id, vin, make, model, trim) VALUES (nullif(0, 0), 'x', 'x', 'x', 'x')")
        val vehicleId = db.long("SELECT id FROM vehicles")
        for (t in SyncSchema.TABLES) {
            val values = LinkedHashMap<String, Any?>()
            for ((col, affinity) in columnsOf(t.name)) {
                n++
                values[col] = when {
                    col == "id" || col == "uuid" || col == "updatedAt" -> continue
                    col == "vehicleId" -> vehicleId
                    SyncWire.isFileColumn(col) -> "$col-${t.name.replace('_', '-')}.${if (n % 2 == 0) "pdf" else "jpg"}".also { files += it }
                    col == SyncWire.ATTACHMENTS -> {
                        files += "att-$n-a.pdf"; files += "att-$n-b.jpg"
                        JsonArray().apply {
                            add(JsonObject().apply { addProperty("filename", "att-$n-a.pdf"); addProperty("name", "invoice ü.pdf"); addProperty("lubeLoggerLocation", "/documents/a.pdf") })
                            add(JsonObject().apply { addProperty("filename", "att-$n-b.jpg") })
                        }.toString()
                    }
                    affinity == "INTEGER" -> 9_007_199_254_740_993L + n // beyond 2^53: exact as Long only
                    affinity == "REAL" -> 1234.5678 + n / 1000.0
                    else -> "${t.name}.$col ✓ \"quoted\" ü $n"
                }
            }
            if (t.name == "vehicles") {
                val sets = values.keys.joinToString { "`$it` = ?" }
                db.execSQL("UPDATE OR ABORT vehicles SET $sets WHERE id = ?", (values.values + vehicleId).toTypedArray())
            } else {
                db.execSQL(
                    "INSERT OR ABORT INTO `${t.name}` (${values.keys.joinToString { "`$it`" }}) VALUES (${values.keys.joinToString { "?" }})",
                    values.values.toTypedArray(),
                )
            }
        }
        return Filled(files)
    }
}
