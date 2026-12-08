package com.fearmikey.garage.data.local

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
 * MIGRATION_41_42 (issue #75) on desktop SQLite: the real v41 schema (app/schemas/.../41.json) gets
 * the `custom_tasks` table exactly as Room exported it in v42, and the table's sync triggers work
 * like the other synced tables' (uuid, outbox, tombstone). An old v41 backup migrates to an empty
 * list; a custom task survives a backup copy.
 */
class CustomTaskMigrationTest {
    private lateinit var dir: File
    private lateinit var dbFile: File
    private lateinit var db: Connection

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("custom-task-migration").toFile()
        dbFile = File(dir, "garage.db")
        db = DriverManager.getConnection("jdbc:sqlite:${dbFile.path}")
        exec("PRAGMA foreign_keys = ON")
        createStatements(schema(41)).forEach(::exec)
        SyncSchema.setup(41).forEach(::exec)
        exec("INSERT INTO vehicles (id, vin, make, model, trim) VALUES (1, '', 'Honda', 'Civic', '')")
        exec("PRAGMA user_version = 41")
    }

    @After
    fun tearDown() {
        if (!db.isClosed) db.close()
        dir.deleteRecursively()
    }

    @Test
    fun `migration creates custom_tasks as in the exported v42 schema`() {
        MIGRATION_41_42_STATEMENTS.forEach(::exec)

        val reference = DriverManager.getConnection("jdbc:sqlite::memory:").use { ref ->
            createStatements(schema(42).entity("custom_tasks")).forEach { sql -> ref.createStatement().use { it.execute(sql) } }
            columns(ref) to indexes(ref)
        }
        assertEquals(reference, columns(db) to indexes(db))
        assertEquals(0L, long("SELECT COUNT(*) FROM custom_tasks"))
        // Every other table is unchanged: same columns as the v42 export.
        assertEquals(tableNames(schema(42)), tableNames(db))
    }

    @Test
    fun `custom tasks get a sync key, are queued and leave a tombstone when deleted`() {
        MIGRATION_41_42_STATEMENTS.forEach(::exec)
        // Room binds an unset autoGenerate id as nullif(?, 0).
        exec("INSERT INTO custom_tasks (id, name, category, createdAt) VALUES (nullif(0, 0), 'Manual transmission flush', 'FLUIDS', 5)")
        val uuid = str("SELECT uuid FROM custom_tasks")
        assertEquals(36, uuid.length)
        assertTrue(long("SELECT updatedAt FROM custom_tasks") > 1_600_000_000_000)
        assertEquals(1L, long("SELECT COUNT(*) FROM sync_outbox WHERE tbl = 'custom_tasks' AND uuid = '$uuid'"))

        exec("UPDATE custom_tasks SET name = 'Manual gearbox oil change'")
        assertEquals(uuid, str("SELECT uuid FROM custom_tasks"))

        exec("DELETE FROM custom_tasks")
        assertEquals(1L, long("SELECT COUNT(*) FROM sync_tombstones WHERE tbl = 'custom_tasks' AND uuid = '$uuid'"))
    }

    @Test
    fun `deleting a vehicle leaves custom tasks alone`() {
        MIGRATION_41_42_STATEMENTS.forEach(::exec)
        exec("INSERT INTO custom_tasks (name, category) VALUES ('Clutch fluid', 'FLUIDS')")
        exec("DELETE FROM vehicles WHERE id = 1")
        assertEquals(1L, long("SELECT COUNT(*) FROM custom_tasks"))
    }

    @Test
    fun `old backup migrates to an empty list and a custom task survives a backup copy`() {
        db.close()
        val restored = File(dir, "restored.db")
        dbFile.copyTo(restored)
        DriverManager.getConnection("jdbc:sqlite:${restored.path}").use { conn ->
            MIGRATION_41_42_STATEMENTS.forEach { sql -> conn.createStatement().use { it.execute(sql) } }
            assertEquals("0", conn.str("SELECT COUNT(*) FROM custom_tasks"))
            conn.createStatement().use { it.execute("INSERT INTO custom_tasks (name, category) VALUES ('Manual transmission flush', 'FLUIDS')") }
        }
        val backup = File(dir, "backup.db")
        restored.copyTo(backup)
        DriverManager.getConnection("jdbc:sqlite:${backup.path}").use { conn ->
            assertEquals("Manual transmission flush|FLUIDS", conn.str("SELECT name || '|' || category FROM custom_tasks"))
        }
    }

    private fun exec(sql: String) {
        db.createStatement().use { it.execute(sql) }
    }

    private fun str(sql: String): String = db.str(sql)

    private fun long(sql: String): Long = db.createStatement().use { s -> s.executeQuery(sql).use { it.next(); it.getLong(1) } }

    private fun Connection.str(sql: String): String =
        createStatement().use { s -> s.executeQuery(sql).use { it.next(); it.getString(1) } }

    private fun columns(conn: Connection): Map<String, Triple<String, Boolean, String?>> =
        conn.createStatement().use { s ->
            s.executeQuery("PRAGMA table_info(`custom_tasks`)").use { rs ->
                buildMap {
                    while (rs.next()) put(rs.getString("name"), Triple(rs.getString("type"), rs.getInt("notnull") == 1, rs.getString("dflt_value")))
                }
            }
        }

    private fun indexes(conn: Connection): Set<String> =
        conn.createStatement().use { s ->
            s.executeQuery("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'custom_tasks' AND sql IS NOT NULL").use { rs ->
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
