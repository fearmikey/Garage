package com.fearmikey.garage.data.local

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager

/**
 * MIGRATION_40_41 (issue #72) on desktop SQLite: the real v40 schema (app/schemas/.../40.json) gets
 * `maintenance_records.notes`, matching the v41 schema Room exported. Also checks that an old
 * backup (a v40 garage.db file) restores with empty notes and that Markdown notes survive a
 * backup copy byte for byte; backups are plain copies of the database file (BackupRepository).
 */
class MaintenanceNotesMigrationTest {
    private lateinit var dir: File
    private lateinit var dbFile: File
    private lateinit var db: Connection

    private val markdown = "## Parts\n- **Oil:** 5W-30 _synthetic_\n- [Filter](https://example.com/f?a=1&b=2)\n\n> `25 ft-lb`  \nDone ✓"

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("notes-migration").toFile()
        dbFile = File(dir, "garage.db")
        db = DriverManager.getConnection("jdbc:sqlite:${dbFile.path}")
        exec("PRAGMA foreign_keys = ON")
        createStatements(schema(40)).forEach(::exec)
        SyncSchema.setup(40).forEach(::exec)
        exec("INSERT INTO vehicles (id, vin, make, model, trim) VALUES (1, '', 'Honda', 'Civic', '')")
        exec(
            "INSERT INTO maintenance_records (id, vehicleId, date, mileage, description, cost, category, taskName) " +
                "VALUES (10, 1, 1000, 2000, 'Oil change', 49.99, 'FLUIDS', 'Engine oil & filter')",
        )
        exec("PRAGMA user_version = 40")
    }

    @After
    fun tearDown() {
        if (!db.isClosed) db.close()
        dir.deleteRecursively()
    }

    @Test
    fun `migration adds notes as in the exported v41 schema and keeps existing rows`() {
        MIGRATION_40_41_STATEMENTS.forEach(::exec)

        val expected = createStatements(schema(41).entity("maintenance_records")).first()
        val reference = DriverManager.getConnection("jdbc:sqlite::memory:").use { ref ->
            ref.createStatement().use { it.execute(expected) }
            columns(ref)
        }
        assertEquals(reference, columns(db))

        assertEquals("", str("SELECT notes FROM maintenance_records WHERE id = 10"))
        assertEquals("Oil change", str("SELECT description FROM maintenance_records WHERE id = 10"))
        assertEquals("Engine oil & filter", str("SELECT taskName FROM maintenance_records WHERE id = 10"))

        // Rows written by v40 code paths (no notes column in the insert) still get the default.
        exec("INSERT INTO maintenance_records (vehicleId, date, mileage, description, cost, category) VALUES (1, 2000, 2100, 'Tires', 0, 'TIRES')")
        assertEquals("", str("SELECT notes FROM maintenance_records WHERE description = 'Tires'"))
    }

    @Test
    fun `old backup restores with empty notes and markdown survives a backup copy`() {
        db.close()
        // "Restore" the v40 backup, then let the app migrate it.
        val restored = File(dir, "restored.db")
        dbFile.copyTo(restored)
        DriverManager.getConnection("jdbc:sqlite:${restored.path}").use { conn ->
            MIGRATION_40_41_STATEMENTS.forEach { sql -> conn.createStatement().use { it.execute(sql) } }
            assertEquals("", conn.str("SELECT notes FROM maintenance_records WHERE id = 10"))
            conn.prepareStatement("UPDATE maintenance_records SET notes = ? WHERE id = 10").use {
                it.setString(1, markdown)
                it.executeUpdate()
            }
        }
        // Back up the v41 database (a file copy) and read the note from the copy.
        val backup = File(dir, "backup.db")
        restored.copyTo(backup)
        DriverManager.getConnection("jdbc:sqlite:${backup.path}").use { conn ->
            assertEquals(markdown, conn.str("SELECT notes FROM maintenance_records WHERE id = 10"))
        }
    }

    private fun exec(sql: String) {
        db.createStatement().use { it.execute(sql) }
    }

    private fun str(sql: String): String = db.str(sql)

    private fun Connection.str(sql: String): String =
        createStatement().use { s -> s.executeQuery(sql).use { it.next(); it.getString(1) } }

    /** name -> (type, notNull, default) of maintenance_records. */
    private fun columns(conn: Connection): Map<String, Triple<String, Boolean, String?>> =
        conn.createStatement().use { s ->
            s.executeQuery("PRAGMA table_info(`maintenance_records`)").use { rs ->
                buildMap {
                    while (rs.next()) put(rs.getString("name"), Triple(rs.getString("type"), rs.getInt("notnull") == 1, rs.getString("dflt_value")))
                }
            }
        }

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
