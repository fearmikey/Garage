package com.fearmikey.garage.data.sync

import com.fearmikey.garage.data.local.SyncSchema
import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.sql.SQLException

/**
 * Every kind of app write reaches the outbox, for every synced table of the newest schema, with
 * the conflict clauses Room really uses (`INSERT OR ABORT`, `INSERT OR REPLACE`, `UPDATE OR
 * ABORT`, @Upsert's failed insert + update, raw @Query updates and deletes, FK cascades).
 */
class SyncTriggerCoverageTest {
    private lateinit var db: JdbcSupportDatabase
    private var vehicleId = 0L

    private val schema = JdbcSupportDatabase.schemaJson()

    private fun entity(table: String): JsonObject =
        schema.getAsJsonArray("entities").map { it.asJsonObject }.first { it.get("tableName").asString == table }

    private fun primaryKey(table: String): List<String> = entity(table).getAsJsonObject("primaryKey").getAsJsonArray("columnNames").map { it.asString }

    private val children = SyncSchema.TABLES.filter { it.name != "vehicles" }

    @Before
    fun setUp() {
        db = JdbcSupportDatabase.create()
        db.execSQL("INSERT OR ABORT INTO vehicles (id, vin, make, model, trim) VALUES (nullif(0, 0), '', 'Honda', 'Civic', '')")
        vehicleId = db.long("SELECT id FROM vehicles")
        db.execSQL("DELETE FROM sync_outbox")
    }

    /** A full row for [table] like a Room entity (every column), with [seed] in the text columns. */
    private fun row(table: String, seed: String, id: Long? = null): LinkedHashMap<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (f in entity(table).getAsJsonArray("fields").map { it.asJsonObject }) {
            val col = f.get("columnName").asString
            out[col] = when {
                col == "id" -> id
                col == "vehicleId" -> vehicleId
                col == "uuid" -> ""
                col == "updatedAt" -> 0L
                f.get("affinity").asString == "INTEGER" -> 7L
                f.get("affinity").asString == "REAL" -> 1.5
                else -> "$seed-$col"
            }
        }
        return out
    }

    private fun insert(table: String, values: Map<String, Any?>, verb: String = "INSERT OR ABORT") {
        // Room binds an unset autoGenerate id as nullif(?, 0).
        val marks = values.keys.joinToString { if (it == "id") "nullif(?, 0)" else "?" }
        db.execSQL("$verb INTO `$table` (${values.keys.joinToString { "`$it`" }}) VALUES ($marks)", values.values.map { if (it == null) 0L else it }.toTypedArray())
    }

    private fun current(table: String): Map<String, Any?> = db.rows(table).single()

    private fun where(table: String, r: Map<String, Any?>): Pair<String, Array<Any?>> {
        val pk = primaryKey(table)
        return pk.joinToString(" AND ") { "`$it` = ?" } to pk.map { r[it] }.toTypedArray()
    }

    /** Room's @Update: every column, `UPDATE OR ABORT`, by primary key. */
    private fun roomUpdate(table: String, r: Map<String, Any?>) {
        val (w, args) = where(table, r)
        db.execSQL("UPDATE OR ABORT `$table` SET ${r.keys.joinToString { "`$it` = ?" }} WHERE $w", (r.values.toList() + args).toTypedArray())
    }

    private fun queued(table: String, uuid: Any?): Boolean =
        db.long("SELECT COUNT(*) FROM sync_outbox WHERE tbl = ? AND uuid = ?", table, uuid) == 1L

    private fun clearOutbox() = db.execSQL("DELETE FROM sync_outbox")

    @Test
    fun everyWriteKindOfEveryTableIsQueued() {
        for (t in children) {
            val name = t.name
            insert(name, row(name, "a"))
            val inserted = current(name)
            val uuid = inserted["uuid"]
            assertEquals("$name insert gets a key", true, (uuid as String).isNotEmpty())
            assertTrue("$name insert stamped", (inserted["updatedAt"] as Long) > 1_600_000_000_000)
            assertTrue("$name insert queued", queued(name, uuid))

            clearOutbox()
            roomUpdate(name, edited(name, inserted, "edited"))
            assertTrue("$name @Update queued", queued(name, uuid))
            assertTrue("$name @Update stamped", (current(name)["updatedAt"] as Long) > (inserted["updatedAt"] as Long))

            // An edit screen holding a higher stamp than the row (the sync adopted the server's
            // clamped, older stamp after the screen loaded): still an edit, still queued.
            clearOutbox()
            val now = current(name)
            roomUpdate(name, edited(name, now, "stale-screen") + mapOf("updatedAt" to (now["updatedAt"] as Long) + 3_600_000))
            assertTrue("$name @Update with a higher stamp queued", queued(name, uuid))
            assertTrue("$name stamp only rises", (current(name)["updatedAt"] as Long) > (now["updatedAt"] as Long))

            // @Query("UPDATE ... SET one column").
            clearOutbox()
            val (w, args) = where(name, current(name))
            db.execSQL("UPDATE `$name` SET `${textColumn(name)}` = `${textColumn(name)}` || '' WHERE $w", args)
            assertTrue("$name raw update queued", queued(name, uuid))

            // @Insert(onConflict = REPLACE) over the existing row keeps its identity.
            clearOutbox()
            insert(name, edited(name, current(name), "replaced") + mapOf("uuid" to ""), verb = "INSERT OR REPLACE")
            assertEquals("$name REPLACE keeps the key", uuid, current(name)["uuid"])
            assertTrue("$name REPLACE queued", queued(name, uuid))
            assertEquals("$name REPLACE is no delete", 0L, db.long("SELECT COUNT(*) FROM sync_tombstones WHERE tbl = ?", name))

            // @Upsert: the insert fails on the key, then Room updates.
            clearOutbox()
            val existing = current(name)
            try {
                insert(name, edited(name, existing, "upserted"))
                throw AssertionError("$name: expected a key conflict")
            } catch (_: SQLException) {
                roomUpdate(name, edited(name, existing, "upserted"))
            }
            assertTrue("$name upsert queued", queued(name, uuid))
            assertEquals(uuid, current(name)["uuid"])

            // @Delete / @Query("DELETE ...").
            clearOutbox()
            val (w2, args2) = where(name, current(name))
            db.execSQL("DELETE FROM `$name` WHERE $w2", args2)
            assertTrue("$name delete queued", queued(name, uuid))
            assertEquals("$name tombstone", 1L, db.long("SELECT COUNT(*) FROM sync_tombstones WHERE tbl = ? AND uuid = ?", name, uuid))
            db.execSQL("DELETE FROM sync_tombstones")
            clearOutbox()
        }
    }

    @Test
    fun deletingAVehicleTombstonesEveryChildTable() {
        for (t in children) if (t.hasVehicle) insert(t.name, row(t.name, "c"))
        val uuids = children.filter { it.hasVehicle }.associate { it.name to current(it.name)["uuid"] }
        val vehicleUuid = db.str("SELECT uuid FROM vehicles")
        clearOutbox()
        db.execSQL("DELETE FROM vehicles WHERE id = ?", arrayOf(vehicleId))
        assertTrue(queued("vehicles", vehicleUuid))
        for ((table, uuid) in uuids) {
            assertEquals("$table row cascaded", 0L, db.long("SELECT COUNT(*) FROM `$table`"))
            assertTrue("$table cascade queued", queued(table, uuid))
            assertEquals("$table cascade tombstone", 1L, db.long("SELECT COUNT(*) FROM sync_tombstones WHERE tbl = ? AND uuid = ?", table, uuid))
        }
    }

    @Test
    fun applyingServerDataIsNeverQueuedButTheNextLocalEditIs() {
        val vehicleUuid = db.str("SELECT uuid FROM vehicles")!!
        val fields = JsonObject().apply { addProperty("vehicleUuid", vehicleUuid); addProperty("fuelGrade", "from the web"); addProperty("date", 5); addProperty("mileage", 10.0) }
        db.engine().apply(listOf(RemoteRecord("fuel_records", "srv-1", 2_000_000_000_000, null, fields)), force = false)
        assertEquals(0L, db.long("SELECT COUNT(*) FROM sync_outbox"))
        val applied = current("fuel_records")
        assertEquals(2_000_000_000_000L, applied["updatedAt"])
        roomUpdate("fuel_records", applied + mapOf("fuelGrade" to "phone edit"))
        assertTrue(queued("fuel_records", "srv-1"))
        assertNotEquals(2_000_000_000_000L, current("fuel_records")["updatedAt"])
    }

    /**
     * A text column of [table] the tests can change (not part of a natural key; the app never
     * renames those). Tables without one (ignored rules) are re-saved unchanged.
     */
    private fun textColumn(table: String): String {
        val natural = setOf("taskName", "campaignNumber", "uuid")
        return entity(table).getAsJsonArray("fields").map { it.asJsonObject }
            .firstOrNull { it.get("affinity").asString == "TEXT" && it.get("columnName").asString !in natural }
            ?.get("columnName")?.asString ?: "taskName"
    }

    /** [r] with [textColumn] set to [value], unless that's a natural key. */
    private fun edited(table: String, r: Map<String, Any?>, value: String): Map<String, Any?> =
        textColumn(table).let { c -> if (c == "taskName") r else r + mapOf(c to value) }
}
