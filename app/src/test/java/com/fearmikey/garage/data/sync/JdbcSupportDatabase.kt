package com.fearmikey.garage.data.sync

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fearmikey.garage.data.local.SyncSchema
import com.google.gson.JsonParser
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement

/**
 * Just enough of [SupportSQLiteDatabase] (and [Cursor]) on top of a desktop SQLite (sqlite-jdbc)
 * to run [GarageSyncEngine] in JVM tests: query, execSQL and delete. Everything else throws.
 */
class JdbcSupportDatabase(val conn: Connection) : SupportSQLiteDatabase by unsupported() {

    override fun query(query: String): Cursor = query(query, emptyArray())

    override fun query(query: String, bindArgs: Array<out Any?>): Cursor =
        conn.prepareStatement(query).use { ps ->
            bind(ps, bindArgs)
            ps.executeQuery().use { rs ->
                val md = rs.metaData
                val names = (1..md.columnCount).map { md.getColumnLabel(it) }
                val rows = buildList { while (rs.next()) add((1..names.size).map { rs.getObject(it) }) }
                RowsCursor(names, rows)
            }
        }

    override fun execSQL(sql: String) {
        conn.createStatement().use { it.execute(sql) }
    }

    override fun execSQL(sql: String, bindArgs: Array<out Any?>) {
        conn.prepareStatement(sql).use { ps -> bind(ps, bindArgs); ps.execute() }
    }

    override fun delete(table: String, whereClause: String?, whereArgs: Array<out Any?>?): Int =
        conn.prepareStatement("DELETE FROM `$table`" + (whereClause?.let { " WHERE $it" } ?: "")).use { ps ->
            bind(ps, whereArgs ?: emptyArray())
            ps.executeUpdate()
        }

    private fun bind(ps: PreparedStatement, args: Array<out Any?>) {
        args.forEachIndexed { i, a -> ps.setObject(i + 1, a) }
    }

    /** A plain transaction, like Room's runInTransaction. */
    fun inTransaction(block: () -> Unit) {
        val auto = conn.autoCommit
        conn.autoCommit = false
        try {
            block()
            conn.commit()
        } catch (e: Throwable) {
            conn.rollback()
            throw e
        } finally {
            conn.autoCommit = auto
        }
    }

    fun engine() = GarageSyncEngine({ this }, { block -> inTransaction(block) })

    fun long(sql: String, vararg args: Any?): Long = query(sql, args).use { it.moveToFirst(); it.getLong(0) }

    fun str(sql: String, vararg args: Any?): String? = query(sql, args).use { if (it.moveToFirst()) it.getString(0) else null }

    /** Every column of every row of [table], keyed by column name, ordered by rowid. */
    fun rows(table: String): List<Map<String, Any?>> = query("SELECT * FROM `$table` ORDER BY rowid").use { c ->
        buildList {
            while (c.moveToNext()) add((0 until c.columnCount).associate { c.getColumnName(it) to (c as RowsCursor).raw(it) })
        }
    }

    companion object {
        private val SCHEMA_DIR = File("schemas/com.fearmikey.garage.data.local.GarageDatabase")

        /** The newest Room schema the app ships (picks up new versions by itself). */
        val NEWEST_SCHEMA: Int = SCHEMA_DIR.listFiles()!!.mapNotNull { it.name.removeSuffix(".json").toIntOrNull() }.max()

        fun schemaJson(version: Int = NEWEST_SCHEMA) =
            JsonParser.parseString(File(SCHEMA_DIR, "$version.json").readText()).asJsonObject.getAsJsonObject("database")

        /** A fresh database at [version] exactly as Room exported it, plus the sync triggers. */
        fun create(version: Int = NEWEST_SCHEMA): JdbcSupportDatabase {
            val db = JdbcSupportDatabase(DriverManager.getConnection("jdbc:sqlite::memory:"))
            db.execSQL("PRAGMA foreign_keys = ON")
            for (e in schemaJson(version).getAsJsonArray("entities")) {
                val entity = e.asJsonObject
                val table = entity.get("tableName").asString
                val indices = entity.getAsJsonArray("indices")?.map { it.asJsonObject.get("createSql").asString }.orEmpty()
                (listOf(entity.get("createSql").asString) + indices).forEach { db.execSQL(it.replace("\${TABLE_NAME}", table)) }
            }
            SyncSchema.setup(version).forEach(db::execSQL)
            return db
        }

        @Suppress("UNCHECKED_CAST")
        private inline fun <reified T> unsupported(): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ ->
                throw UnsupportedOperationException("${T::class.java.simpleName}.${m.name} isn't needed by the sync engine")
            } as T
    }

    /** A materialized result set. */
    class RowsCursor(private val names: List<String>, private val rows: List<List<Any?>>) : Cursor by unsupported() {
        private var pos = -1

        fun raw(i: Int): Any? = rows[pos][i]

        override fun moveToNext(): Boolean = (++pos < rows.size)
        override fun moveToFirst(): Boolean { pos = 0; return rows.isNotEmpty() }
        override fun getCount(): Int = rows.size
        override fun getColumnCount(): Int = names.size
        override fun getColumnName(columnIndex: Int): String = names[columnIndex]
        override fun getColumnIndex(columnName: String): Int = names.indexOf(columnName)
        override fun getColumnIndexOrThrow(columnName: String): Int = names.indexOf(columnName).also { require(it >= 0) { columnName } }
        override fun isNull(columnIndex: Int): Boolean = raw(columnIndex) == null
        override fun getString(columnIndex: Int): String? = raw(columnIndex)?.toString()
        override fun getLong(columnIndex: Int): Long = (raw(columnIndex) as? Number)?.toLong() ?: raw(columnIndex)?.toString()?.toLongOrNull() ?: 0L
        override fun getInt(columnIndex: Int): Int = getLong(columnIndex).toInt()
        override fun getDouble(columnIndex: Int): Double = (raw(columnIndex) as? Number)?.toDouble() ?: 0.0
        override fun getType(columnIndex: Int): Int = when (raw(columnIndex)) {
            null -> Cursor.FIELD_TYPE_NULL
            is Int, is Long, is Short, is Byte -> Cursor.FIELD_TYPE_INTEGER
            is Float, is Double -> Cursor.FIELD_TYPE_FLOAT
            is ByteArray -> Cursor.FIELD_TYPE_BLOB
            else -> Cursor.FIELD_TYPE_STRING
        }
        override fun close() = Unit
    }
}
