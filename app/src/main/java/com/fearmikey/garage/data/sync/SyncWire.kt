package com.fearmikey.garage.data.sync

import com.fearmikey.garage.data.local.SyncSchema
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/**
 * Row <-> wire mapping for Garage Server sync (docs/SYNC-DESIGN.md in Garage-Server). Pure Kotlin
 * so it is unit-tested on the JVM.
 *
 * A row travels as `{entity, uuid, updatedAt, deletedAt, base, fields}`. `fields` holds every
 * column except the local `id`, `uuid`, `updatedAt` and `vehicleId`; the vehicle link travels as
 * `vehicleUuid`, because integer ids differ per device.
 */
object SyncWire {
    /** Columns that never travel as fields. */
    val LOCAL_COLUMNS = setOf("id", "uuid", "updatedAt", "vehicleId")

    /** A column as reported by `PRAGMA table_info`. */
    data class Column(val name: String, val type: String, val notNull: Boolean, val default: String?, val pk: Boolean)

    /** Columns holding a single file name under ImageStorageManager.imagesDir. */
    private val FILE_COLUMN = Regex("(imageUri\\d?|.*ImageUri\\d?)")

    /** The service records' JSON list of attached files (`[{"filename": ...}]`). */
    const val ATTACHMENTS = "attachments"

    /** True for a column that holds one file name (Garage Server's retention uses the same rule). */
    fun isFileColumn(name: String): Boolean = FILE_COLUMN.matches(name)

    /** The wire fields of a local row (values as read from SQLite). */
    fun fields(row: Map<String, Any?>, vehicleUuid: String?): JsonObject = JsonObject().apply {
        for ((k, v) in row) {
            if (k in LOCAL_COLUMNS) continue
            add(k, toJson(v))
        }
        if (vehicleUuid != null) addProperty("vehicleUuid", vehicleUuid)
    }

    fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull.INSTANCE
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is ByteArray -> JsonNull.INSTANCE // no BLOB columns in Garage
        else -> JsonPrimitive(v.toString())
    }

    /**
     * SQL values for [columns] from wire [fields]. Only columns the fields mention are returned,
     * unless [forInsert], when every NOT NULL column without a default gets a type-appropriate
     * empty value so a record created elsewhere always inserts.
     */
    fun columnValues(fields: JsonObject, columns: List<Column>, forInsert: Boolean): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (c in columns) {
            if (c.name in LOCAL_COLUMNS) continue
            val v = fields.get(c.name)
            if (v == null) {
                if (forInsert && c.notNull && c.default == null) out[c.name] = emptyValue(c)
                continue
            }
            out[c.name] = sqlValue(v, c)
        }
        return out
    }

    private fun sqlValue(v: JsonElement, c: Column): Any? = when {
        v.isJsonNull -> if (c.notNull) (c.default?.let(::unquote) ?: emptyValue(c)) else null
        v.isJsonPrimitive && v.asJsonPrimitive.isBoolean -> if (v.asBoolean) 1L else 0L
        v.isJsonPrimitive && v.asJsonPrimitive.isNumber -> when (affinity(c)) {
            // Exact for whole numbers beyond 2^53 too (a round trip through Double isn't).
            "INTEGER" -> v.asString.toLongOrNull() ?: v.asNumber.toDouble().let { d -> if (d % 1.0 == 0.0) d.toLong() else d }
            "REAL" -> v.asDouble
            else -> v.asJsonPrimitive.asString
        }
        v.isJsonPrimitive -> v.asString
        else -> v.toString() // a JSON column sent as a structure
    }

    private fun emptyValue(c: Column): Any = when (affinity(c)) {
        "INTEGER" -> 0L
        "REAL" -> 0.0
        else -> ""
    }

    private fun unquote(d: String): Any = d.trim().let { s ->
        if (s.length >= 2 && s.startsWith("'") && s.endsWith("'")) s.substring(1, s.length - 1) else s.toLongOrNull() ?: s.toDoubleOrNull() ?: s
    }

    private fun affinity(c: Column): String {
        val t = c.type.uppercase()
        return when {
            "INT" in t -> "INTEGER"
            "REAL" in t || "FLOA" in t || "DOUB" in t -> "REAL"
            else -> "TEXT"
        }
    }

    /** File names a record points to (photos, receipts, attachments). */
    fun referencedFiles(fields: JsonObject): Set<String> = buildSet {
        for ((k, v) in fields.entrySet()) {
            if (v.isJsonNull || !v.isJsonPrimitive) continue
            if (FILE_COLUMN.matches(k)) v.asString.trim().takeIf { isSafeFileName(it) }?.let(::add)
        }
        val attachments = fields.get(ATTACHMENTS)
        val list: JsonArray? = when {
            attachments == null || attachments.isJsonNull -> null
            attachments.isJsonArray -> attachments.asJsonArray
            attachments.isJsonPrimitive -> runCatching { JsonParser.parseString(attachments.asString).asJsonArray }.getOrNull()
            else -> null
        }
        list?.forEach { a ->
            val name = (a as? JsonObject)?.get("filename")?.takeIf { it.isJsonPrimitive }?.asString
            if (name != null && isSafeFileName(name)) add(name)
        }
    }

    fun isSafeFileName(name: String): Boolean = name.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,199}"))

    /** Push order: parents first, so a phone that applies in order never sees an orphan. */
    fun tableOrder(entity: String): Int = SyncSchema.TABLES.indexOfFirst { it.name == entity }.let { if (it < 0) Int.MAX_VALUE else it }
}
