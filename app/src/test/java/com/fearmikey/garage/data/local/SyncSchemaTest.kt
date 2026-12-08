package com.fearmikey.garage.data.local

import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/**
 * Runs the real v39 schema (app/schemas/.../39.json), MIGRATION_39_40's statements and the sync
 * triggers on a desktop SQLite, and checks what the triggers record for each kind of app write.
 * Room's schema validation of v40 is covered by the instrumented SyncMigrationTest.
 */
class SyncSchemaTest {
    private lateinit var db: Connection

    @Before
    fun setUp() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        exec("PRAGMA foreign_keys = ON")
        v39CreateStatements().forEach(::exec)
        exec("INSERT INTO vehicles (id, vin, make, model, trim) VALUES (1, '', 'Honda', 'Civic', ''), (2, '', 'Ford', 'F-150', '')")
        exec("INSERT INTO maintenance_records (id, vehicleId, date, mileage, description, cost, category) VALUES (10, 1, 1000, 2000, 'Brakes', 100.0, 'BRAKES')")
        exec("INSERT INTO vehicle_specs (vehicleId) VALUES (1)")
        exec("INSERT INTO recall_campaign_states (vehicleId, campaignNumber, state) VALUES (1, '24V123', 'OPEN')")
        exec("INSERT INTO ignored_maintenance_rules (vehicleId, taskName) VALUES (1, 'Cabin air filter')")
        exec("INSERT INTO torque_specs (id, vehicleId, component, torqueNm, torqueFtLbs, notes) VALUES (5, 1, 'Lug nuts', 108, 80, '')")
        SyncSchema.migration39To40().forEach(::exec)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun migrationBackfillsKeysWithoutQueueingExistingRows() {
        val v1 = str("SELECT uuid FROM vehicles WHERE id = 1")
        val v2 = str("SELECT uuid FROM vehicles WHERE id = 2")
        assertTrue(v1.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")))
        assertNotEquals(v1, v2)
        assertEquals(36, str("SELECT uuid FROM maintenance_records WHERE id = 10").length)
        assertEquals(v1, str("SELECT uuid FROM vehicle_specs WHERE vehicleId = 1"))
        assertEquals("$v1/24V123", str("SELECT uuid FROM recall_campaign_states"))
        assertEquals("$v1/Cabin air filter", str("SELECT uuid FROM ignored_maintenance_rules"))
        assertTrue(long("SELECT MIN(updatedAt) FROM vehicles") > 1_600_000_000_000)
        assertEquals(0L, long("SELECT COUNT(*) FROM sync_outbox"))
        assertEquals(0L, long("SELECT COUNT(*) FROM vehicles WHERE uuid = ''"))
    }

    @Test
    fun insertGetsKeyStampAndOutboxEntry() {
        // Room binds an unset autoGenerate id as nullif(?, 0).
        exec("INSERT INTO fuel_records (id, vehicleId, date, mileage, gallons, totalCost, pricePerGallon, isFullTank) VALUES (nullif(0, 0), 1, 5, 2100, 10, 35, 3.5, 1)")
        val uuid = str("SELECT uuid FROM fuel_records")
        assertEquals(36, uuid.length)
        assertTrue(long("SELECT updatedAt FROM fuel_records") > 1_600_000_000_000)
        assertEquals(listOf("fuel_records|$uuid|0"), rows("SELECT tbl || '|' || uuid || '|' || base FROM sync_outbox"))
    }

    @Test
    fun updateKeepsUuidRaisesTimestampAndRecordsBase() {
        val before = long("SELECT updatedAt FROM maintenance_records WHERE id = 10")
        val uuid = str("SELECT uuid FROM maintenance_records WHERE id = 10")
        // An entity built from scratch with the existing id: uuid '' and updatedAt 0.
        exec("UPDATE maintenance_records SET description = 'Pads', uuid = '', updatedAt = 0 WHERE id = 10")
        assertEquals(uuid, str("SELECT uuid FROM maintenance_records WHERE id = 10"))
        assertTrue(long("SELECT updatedAt FROM maintenance_records WHERE id = 10") > before)
        assertEquals("$uuid|$before", str("SELECT uuid || '|' || base FROM sync_outbox"))
        // A second edit keeps the first base (the version the server last gave us).
        exec("UPDATE maintenance_records SET description = 'Rotors' WHERE id = 10")
        assertEquals("$uuid|$before", str("SELECT uuid || '|' || base FROM sync_outbox"))
    }

    @Test
    fun roomConflictClausesDoNotLeakIntoTheTriggers() {
        // Room's @Update is UPDATE OR ABORT and @Insert(REPLACE) is INSERT OR REPLACE; SQLite applies
        // the outer policy to statements inside triggers.
        exec("UPDATE OR ABORT vehicles SET make = 'Acura' WHERE id = 1")
        exec("UPDATE OR ABORT vehicles SET make = 'Honda' WHERE id = 1")
        exec("INSERT OR REPLACE INTO torque_specs (id, vehicleId, component, torqueNm, torqueFtLbs, notes) VALUES (5, 1, 'Lug nuts', 1, 1, '')")
        exec("INSERT OR REPLACE INTO torque_specs (id, vehicleId, component, torqueNm, torqueFtLbs, notes) VALUES (5, 1, 'Lug nuts', 2, 2, '')")
        exec("DELETE FROM torque_specs WHERE id = 5")
        assertEquals(2L, long("SELECT COUNT(*) FROM sync_outbox"))
        assertEquals(1L, long("SELECT COUNT(*) FROM sync_tombstones"))
    }

    @Test
    fun timestampIsMonotonicEvenWhenTheClockIsBehind() {
        val future = 4_000_000_000_000L // year 2096
        exec("INSERT INTO sync_state (k, v) VALUES ('applying', '1')")
        exec("UPDATE torque_specs SET updatedAt = $future WHERE id = 5")
        exec("DELETE FROM sync_state WHERE k = 'applying'")
        exec("UPDATE torque_specs SET notes = 'Star pattern' WHERE id = 5")
        assertEquals(future + 1, long("SELECT updatedAt FROM torque_specs WHERE id = 5"))
    }

    @Test
    fun replaceInsertKeepsIdentityAndWritesNoTombstone() {
        val uuid = str("SELECT uuid FROM torque_specs WHERE id = 5")
        val before = long("SELECT updatedAt FROM torque_specs WHERE id = 5")
        // KnowledgeDao's @Insert(onConflict = REPLACE) with a freshly built entity.
        exec("INSERT OR REPLACE INTO torque_specs (id, vehicleId, component, torqueNm, torqueFtLbs, notes, uuid, updatedAt) VALUES (5, 1, 'Lug nuts', 110, 81, '', '', 0)")
        assertEquals(uuid, str("SELECT uuid FROM torque_specs WHERE id = 5"))
        assertTrue(long("SELECT updatedAt FROM torque_specs WHERE id = 5") > before)
        assertEquals(0L, long("SELECT COUNT(*) FROM sync_tombstones"))
        assertEquals("$uuid|$before", str("SELECT uuid || '|' || base FROM sync_outbox"))
    }

    @Test
    fun replaceOnOneToOneTableKeepsVehicleKey() {
        val v1 = str("SELECT uuid FROM vehicles WHERE id = 1")
        exec("INSERT OR REPLACE INTO vehicle_specs (vehicleId, engineHp, customSpecs) VALUES (1, '158', '[]')")
        assertEquals(v1, str("SELECT uuid FROM vehicle_specs WHERE vehicleId = 1"))
        exec("INSERT INTO vehicle_parts_info (vehicleId, oilViscosity) VALUES (2, '0W-20')")
        assertEquals(str("SELECT uuid FROM vehicles WHERE id = 2"), str("SELECT uuid FROM vehicle_parts_info"))
    }

    @Test
    fun deletingAVehicleTombstonesItAndEveryCascadedChild() {
        val v1 = str("SELECT uuid FROM vehicles WHERE id = 1")
        exec("DELETE FROM vehicles WHERE id = 1")
        val tombstones = rows("SELECT tbl FROM sync_tombstones ORDER BY tbl")
        assertEquals(
            listOf("ignored_maintenance_rules", "maintenance_records", "recall_campaign_states", "torque_specs", "vehicle_specs", "vehicles"),
            tombstones,
        )
        assertTrue(rows("SELECT uuid FROM sync_tombstones").contains(v1))
        assertEquals(6L, long("SELECT COUNT(*) FROM sync_outbox"))
    }

    @Test
    fun readdingADerivedKeyClearsItsTombstone() {
        exec("DELETE FROM ignored_maintenance_rules WHERE vehicleId = 1 AND LOWER(taskName) = LOWER('cabin air filter')")
        assertEquals(1L, long("SELECT COUNT(*) FROM sync_tombstones"))
        exec("INSERT OR REPLACE INTO ignored_maintenance_rules (id, vehicleId, taskName) VALUES (nullif(0, 0), 1, 'Cabin air filter')")
        assertEquals(0L, long("SELECT COUNT(*) FROM sync_tombstones"))
    }

    @Test
    fun applyingServerDataIsNotTracked() {
        exec("INSERT INTO sync_state (k, v) VALUES ('applying', '1')")
        exec("INSERT INTO vehicles (vin, make, model, trim, uuid, updatedAt) VALUES ('', 'Mazda', 'MX-5', '', 'u-1', 123)")
        exec("UPDATE maintenance_records SET description = 'From server' WHERE id = 10")
        exec("DELETE FROM torque_specs WHERE id = 5")
        exec("DELETE FROM sync_state WHERE k = 'applying'")
        assertEquals("u-1|123", str("SELECT uuid || '|' || updatedAt FROM vehicles WHERE make = 'Mazda'"))
        assertEquals(0L, long("SELECT COUNT(*) FROM sync_outbox"))
        assertEquals(0L, long("SELECT COUNT(*) FROM sync_tombstones"))
    }

    @Test
    fun setupIsIdempotentAndClearsAStaleApplyingFlag() {
        exec("INSERT INTO sync_state (k, v) VALUES ('applying', '1')")
        SyncSchema.setup(40).forEach(::exec)
        SyncSchema.setup(40).forEach(::exec)
        exec("UPDATE vehicles SET make = 'Acura' WHERE id = 1")
        assertEquals(1L, long("SELECT COUNT(*) FROM sync_outbox"))
    }

    private fun exec(sql: String) {
        db.createStatement().use { it.execute(sql) }
    }

    private fun rows(sql: String): List<String> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
    }

    private fun str(sql: String): String = rows(sql).single()

    private fun long(sql: String): Long = db.createStatement().use { st -> st.executeQuery(sql).use { it.next(); it.getLong(1) } }

    /** The v39 CREATE statements, exactly as Room exported them. */
    private fun v39CreateStatements(): List<String> {
        val file = File("schemas/com.fearmikey.garage.data.local.GarageDatabase/39.json")
        val json = JsonParser.parseString(file.readText()).asJsonObject.getAsJsonObject("database")
        return json.getAsJsonArray("entities").flatMap { e ->
            val entity = e.asJsonObject
            val indices = entity.getAsJsonArray("indices")?.map { it.asJsonObject.get("createSql").asString }.orEmpty()
            (listOf(entity.get("createSql").asString) + indices).map { it.replace("\${TABLE_NAME}", entity.get("tableName").asString) }
        }
    }
}
