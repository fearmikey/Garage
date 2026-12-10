package com.fearmikey.garage.data.local

import com.fearmikey.garage.data.sync.GarageSyncRepository
import com.fearmikey.garage.data.sync.MergeRecord
import com.fearmikey.garage.data.sync.SyncMerge
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager

/**
 * MIGRATION_42_43 (issue #79) on desktop SQLite: the real v42 schema (app/schemas/.../42.json) gets
 * the `recurring_costs` table exactly as Room exported it in v43; its sync triggers work like the
 * other synced tables'; deleting a vehicle deletes its recurring costs; an old v42 backup migrates
 * to an empty list. Also the Garage Server side: feature gate and first-sync matching.
 */
class RecurringCostMigrationTest {
    private lateinit var dir: File
    private lateinit var dbFile: File
    private lateinit var db: Connection

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("recurring-cost-migration").toFile()
        dbFile = File(dir, "garage.db")
        db = DriverManager.getConnection("jdbc:sqlite:${dbFile.path}")
        exec("PRAGMA foreign_keys = ON")
        createStatements(schema(42)).forEach(::exec)
        SyncSchema.setup(42).forEach(::exec)
        exec("INSERT INTO vehicles (id, vin, make, model, trim) VALUES (1, '', 'Honda', 'Civic', '')")
        exec("PRAGMA user_version = 42")
    }

    @After
    fun tearDown() {
        if (!db.isClosed) db.close()
        dir.deleteRecursively()
    }

    @Test
    fun `migration creates recurring_costs as in the exported v43 schema`() {
        MIGRATION_42_43_STATEMENTS.forEach(::exec)

        val reference = DriverManager.getConnection("jdbc:sqlite::memory:").use { ref ->
            ref.createStatement().use { it.execute("CREATE TABLE vehicles (id INTEGER PRIMARY KEY)") }
            createStatements(schema(43).entity("recurring_costs")).forEach { sql -> ref.createStatement().use { it.execute(sql) } }
            columns(ref) to indexes(ref)
        }
        assertEquals(reference, columns(db) to indexes(db))
        assertEquals(0L, long("SELECT COUNT(*) FROM recurring_costs"))
        assertEquals(tableNames(schema(43)), tableNames(db))
    }

    @Test
    fun `recurring costs get a sync key, are queued and leave a tombstone when deleted`() {
        MIGRATION_42_43_STATEMENTS.forEach(::exec)
        exec(
            "INSERT INTO recurring_costs (id, vehicleId, name, category, amount, interval, startDate) " +
                "VALUES (nullif(0, 0), 1, 'Car insurance', 'INSURANCE', 84.5, 'MONTHLY', 1735689600000)",
        )
        val uuid = str("SELECT uuid FROM recurring_costs")
        assertEquals(36, uuid.length)
        assertTrue(long("SELECT updatedAt FROM recurring_costs") > 1_600_000_000_000)
        assertEquals(1L, long("SELECT COUNT(*) FROM sync_outbox WHERE tbl = 'recurring_costs' AND uuid = '$uuid'"))

        exec("UPDATE recurring_costs SET amount = 90")
        assertEquals(uuid, str("SELECT uuid FROM recurring_costs"))

        exec("DELETE FROM recurring_costs")
        assertEquals(1L, long("SELECT COUNT(*) FROM sync_tombstones WHERE tbl = 'recurring_costs' AND uuid = '$uuid'"))
    }

    @Test
    fun `deleting a vehicle deletes its recurring costs`() {
        MIGRATION_42_43_STATEMENTS.forEach(::exec)
        exec("INSERT INTO recurring_costs (vehicleId, name, category, amount, interval, startDate) VALUES (1, 'Tax', 'TAX', 120, 'ANNUAL', 0)")
        exec("DELETE FROM vehicles WHERE id = 1")
        assertEquals(0L, long("SELECT COUNT(*) FROM recurring_costs"))
    }

    @Test
    fun `old backup migrates to an empty list and a recurring cost survives a backup copy`() {
        db.close()
        val restored = File(dir, "restored.db")
        dbFile.copyTo(restored)
        DriverManager.getConnection("jdbc:sqlite:${restored.path}").use { conn ->
            MIGRATION_42_43_STATEMENTS.forEach { sql -> conn.createStatement().use { it.execute(sql) } }
            assertEquals("0", conn.str("SELECT COUNT(*) FROM recurring_costs"))
            conn.createStatement().use {
                it.execute("INSERT INTO recurring_costs (vehicleId, name, category, amount, interval, startDate) VALUES (1, 'Lease', 'LOAN_LEASE', 299, 'MONTHLY', 0)")
            }
        }
        val backup = File(dir, "backup.db")
        restored.copyTo(backup)
        DriverManager.getConnection("jdbc:sqlite:${backup.path}").use { conn ->
            assertEquals("Lease|LOAN_LEASE|MONTHLY", conn.str("SELECT name || '|' || category || '|' || interval FROM recurring_costs"))
        }
    }

    @Test
    fun `recurring costs are a vehicle table added in v43 and only sync when the server supports them`() {
        val t = SyncSchema.table(SyncSchema.RECURRING_COSTS)
        assertTrue(t.hasVehicle)
        assertEquals(SyncSchema.Key.Random, t.key)
        assertEquals(43, t.since)
        assertFalse(SyncSchema.tablesAt(42).any { it.name == SyncSchema.RECURRING_COSTS })
        assertTrue(SyncSchema.RECURRING_COSTS in GarageSyncRepository.unsupportedTables(setOf(GarageSyncRepository.FEATURE_CUSTOM_TASKS)))
        assertFalse(SyncSchema.RECURRING_COSTS in GarageSyncRepository.unsupportedTables(setOf(GarageSyncRepository.FEATURE_RECURRING_COSTS)))
    }

    @Test
    fun `first-sync merge matches recurring costs by name, category, start day and amount`() {
        fun vehicle(uuid: String) = MergeRecord("vehicles", uuid, 1, false, json("""{"vin":"1HGCM82633A004352","make":"Honda","model":"Civic"}"""))
        fun cost(uuid: String, vehicle: String, name: String, amount: Double, start: Long = 1_735_689_600_000) =
            MergeRecord(SyncSchema.RECURRING_COSTS, uuid, 1_000, false, json(
                """{"vehicleUuid":"$vehicle","name":"$name","category":"INSURANCE","amount":$amount,"interval":"MONTHLY","startDate":$start}""",
            ))
        val plan = SyncMerge.plan(
            listOf(vehicle("LV"), cost("L1", "LV", "car insurance", 84.5), cost("L2", "LV", "Car insurance", 90.0)),
            listOf(vehicle("SV"), cost("S1", "SV", "Car insurance", 84.5, start = 1_735_689_600_000 + 3_600_000)),
        )
        assertEquals("S1", plan.renames[SyncSchema.RECURRING_COSTS to "L1"])
        assertNull(plan.renames[SyncSchema.RECURRING_COSTS to "L2"])
    }

    private fun json(s: String): JsonObject = JsonParser.parseString(s).asJsonObject

    private fun exec(sql: String) {
        db.createStatement().use { it.execute(sql) }
    }

    private fun str(sql: String): String = db.str(sql)

    private fun long(sql: String): Long = db.createStatement().use { s -> s.executeQuery(sql).use { it.next(); it.getLong(1) } }

    private fun Connection.str(sql: String): String =
        createStatement().use { s -> s.executeQuery(sql).use { it.next(); it.getString(1) } }

    private fun columns(conn: Connection): Map<String, Triple<String, Boolean, String?>> =
        conn.createStatement().use { s ->
            s.executeQuery("PRAGMA table_info(`recurring_costs`)").use { rs ->
                buildMap {
                    while (rs.next()) put(rs.getString("name"), Triple(rs.getString("type"), rs.getInt("notnull") == 1, rs.getString("dflt_value")))
                }
            }
        }

    private fun indexes(conn: Connection): Set<String> =
        conn.createStatement().use { s ->
            s.executeQuery("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'recurring_costs' AND sql IS NOT NULL").use { rs ->
                buildSet { while (rs.next()) add(rs.getString(1)) }
            }
        }

    private fun tableNames(conn: Connection): Set<String> =
        conn.createStatement().use { s ->
            s.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'sync_%'").use { rs ->
                buildSet { while (rs.next()) add(rs.getString(1)) }
            }
        }

    private fun tableNames(schema: JsonObject): Set<String> =
        schema.getAsJsonArray("entities").map { it.asJsonObject.get("tableName").asString }.toSet()

    private fun schema(version: Int): JsonObject {
        val file = File("schemas/com.fearmikey.garage.data.local.GarageDatabase/$version.json")
        return JsonParser.parseString(file.readText()).asJsonObject.getAsJsonObject("database")
    }

    private fun JsonObject.entity(table: String): JsonObject {
        val match = getAsJsonArray("entities").map { it.asJsonObject }.first { it.get("tableName").asString == table }
        return JsonObject().apply { add("entities", com.google.gson.JsonArray().apply { add(match) }) }
    }

    private fun createStatements(schema: JsonObject): List<String> =
        schema.getAsJsonArray("entities").flatMap { e ->
            val entity = e.asJsonObject
            val indices = entity.getAsJsonArray("indices")?.map { it.asJsonObject.get("createSql").asString }.orEmpty()
            (listOf(entity.get("createSql").asString) + indices).map { it.replace("\${TABLE_NAME}", entity.get("tableName").asString) }
        }
}
