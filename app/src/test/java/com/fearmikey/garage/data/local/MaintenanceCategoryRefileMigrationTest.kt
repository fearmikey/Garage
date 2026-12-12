package com.fearmikey.garage.data.local

import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager

/**
 * MIGRATION_43_44 (issue #73) on desktop SQLite with the real v43 schema and sync triggers: Other
 * records without a task are re-filed by description once; everything else is left alone.
 * Runs the migration's own SQL and classifier step (JDBC instead of SupportSQLiteDatabase).
 */
class MaintenanceCategoryRefileMigrationTest {
    private lateinit var dir: File
    private lateinit var db: Connection

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("refile-migration").toFile()
        db = DriverManager.getConnection("jdbc:sqlite:${File(dir, "garage.db").path}")
        exec("PRAGMA foreign_keys = ON")
        createStatements(schema(43)).forEach(::exec)
        SyncSchema.setup().forEach(::exec)
        exec("INSERT INTO vehicles (id, vin, make, model, trim) VALUES (1, '', 'Honda', 'Civic', '')")
        insert(10, "Oil change", "OTHER", null)
        insert(11, "Front struts", "OTHER", null)
        insert(12, "Annual service", "OTHER", null)
        insert(13, "Logged from GitHub", "OTHER", null)
        insert(14, "Oil change", "OTHER", "My custom task") // task chosen: leave alone
        insert(15, "Brake pads", "BODY", null) // already filed by hand: leave alone
        insert(16, "Wheel hub", "OTHER", "")
        exec("DELETE FROM sync_outbox")
        exec("PRAGMA user_version = 43")
    }

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    @Test
    fun `refiles matching Other records only`() {
        migrate()
        assertEquals("FLUIDS", category(10))
        assertEquals("SUSPENSION", category(11))
        assertEquals("OTHER", category(12))
        assertEquals("OTHER", category(13))
        assertEquals("OTHER", category(14))
        assertEquals("BODY", category(15))
        assertEquals("SUSPENSION", category(16))
    }

    @Test
    fun `refiled records are stamped for Garage Server sync`() {
        val refiledBefore = long("SELECT updatedAt FROM maintenance_records WHERE id = 10")
        val keptBefore = long("SELECT updatedAt FROM maintenance_records WHERE id = 12")
        migrate()
        assertTrue(long("SELECT updatedAt FROM maintenance_records WHERE id = 10") > refiledBefore)
        assertEquals(keptBefore, long("SELECT updatedAt FROM maintenance_records WHERE id = 12"))
        assertEquals(3L, long("SELECT COUNT(*) FROM sync_outbox WHERE tbl = 'maintenance_records'"))
    }

    @Test
    fun `runs once - a category set back to Other later is kept`() {
        // The re-file is the 43 -> 44 migration, the only registered step leaving v43.
        assertEquals(1, ALL_MANUAL_MIGRATIONS.count { it.startVersion == 43 })
        assertTrue(GARAGE_DATABASE_VERSION >= 44)
        migrate()
        // The user moves the record back to Other by hand; nothing re-files it on later opens
        // (no migration runs once the database is at v44).
        exec("UPDATE maintenance_records SET category = 'OTHER' WHERE id = 10")
        // Later steps never re-file: 44 -> 45 only adds fuel_records.missedFuelUp.
        assertTrue(ALL_MANUAL_MIGRATIONS.filter { it.startVersion >= 44 }.none { it === MIGRATION_43_44 })
        assertTrue(MIGRATION_44_45_STATEMENTS.none { "maintenance_records" in it })
        assertEquals("OTHER", category(10))
    }

    @Test
    fun `classifier step returns only rows with a specific category`() {
        val result = refiledOtherCategories(listOf(1L to "Oil change", 2L to "Service", 3L to "github hub"))
        assertEquals(listOf(1L to MaintenanceCategory.FLUIDS, 3L to MaintenanceCategory.SUSPENSION), result)
    }

    private fun migrate() {
        val rows = db.createStatement().use { s ->
            s.executeQuery(REFILE_OTHER_SELECT_SQL).use { rs ->
                buildList { while (rs.next()) add(rs.getLong(1) to rs.getString(2).orEmpty()) }
            }
        }
        for ((id, category) in refiledOtherCategories(rows)) {
            db.prepareStatement(REFILE_OTHER_UPDATE_SQL).use {
                it.setString(1, category.name)
                it.setLong(2, id)
                it.executeUpdate()
            }
        }
    }

    private fun insert(id: Long, description: String, category: String, task: String?) {
        db.prepareStatement(
            "INSERT INTO maintenance_records (id, vehicleId, date, mileage, description, cost, category, taskName) " +
                "VALUES (?, 1, 1000, 2000, ?, 0, ?, ?)",
        ).use {
            it.setLong(1, id)
            it.setString(2, description)
            it.setString(3, category)
            it.setString(4, task)
            it.executeUpdate()
        }
    }

    private fun category(id: Long): String =
        db.createStatement().use { s -> s.executeQuery("SELECT category FROM maintenance_records WHERE id = $id").use { it.next(); it.getString(1) } }

    private fun long(sql: String): Long = db.createStatement().use { s -> s.executeQuery(sql).use { it.next(); it.getLong(1) } }

    private fun exec(sql: String) {
        db.createStatement().use { it.execute(sql) }
    }

    private fun schema(version: Int): JsonObject {
        val file = File("schemas/com.fearmikey.garage.data.local.GarageDatabase/$version.json")
        return JsonParser.parseString(file.readText()).asJsonObject.getAsJsonObject("database")
    }

    private fun createStatements(schema: JsonObject): List<String> =
        schema.getAsJsonArray("entities").flatMap { e ->
            val entity = e.asJsonObject
            val indices = entity.getAsJsonArray("indices")?.map { it.asJsonObject.get("createSql").asString }.orEmpty()
            (listOf(entity.get("createSql").asString) + indices).map { it.replace("\${TABLE_NAME}", entity.get("tableName").asString) }
        }
}
