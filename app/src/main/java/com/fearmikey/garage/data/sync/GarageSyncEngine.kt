package com.fearmikey.garage.data.sync

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fearmikey.garage.data.local.SyncSchema
import com.google.gson.JsonObject

/** A row to push. [outboxSeq] is null for a first full push (nothing to clear). */
data class OutgoingRecord(
    val entity: String,
    val uuid: String,
    val updatedAt: Long,
    val deletedAt: Long?,
    val base: Long,
    val fields: JsonObject,
    val outboxSeq: Long?,
)

/** A row from the server. */
data class RemoteRecord(
    val entity: String,
    val uuid: String,
    val updatedAt: Long,
    val deletedAt: Long?,
    val fields: JsonObject,
)

/**
 * The database side of Garage Server sync: reads what to push (from the trigger-fed outbox, see
 * [SyncSchema]) and writes server data with the triggers switched off. Works on raw SQL with column
 * names from `PRAGMA table_info`, so it follows schema changes without code changes.
 */
class GarageSyncEngine(
    private val db: () -> SupportSQLiteDatabase,
    /**
     * Runs a block in a database transaction. The app passes Room's `runInTransaction`, so open
     * screens refresh after server data is written (raw SupportSQLite transactions don't notify
     * Room's InvalidationTracker).
     */
    private val inTransaction: (() -> Unit) -> Unit,
) {

    private val columnCache = HashMap<String, List<SyncWire.Column>>()

    fun columns(table: String): List<SyncWire.Column> = columnCache.getOrPut(table) {
        db().query("PRAGMA table_info(`$table`)").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        SyncWire.Column(
                            name = c.getString(c.getColumnIndexOrThrow("name")),
                            type = c.getString(c.getColumnIndexOrThrow("type")).orEmpty(),
                            notNull = c.getInt(c.getColumnIndexOrThrow("notnull")) == 1,
                            default = c.getString(c.getColumnIndexOrThrow("dflt_value")),
                            pk = c.getInt(c.getColumnIndexOrThrow("pk")) > 0,
                        ),
                    )
                }
            }
        }
    }

    // State kept inside the database, so a restored backup rewinds it together with the data.

    fun cursor(): Long? = state("cursor")?.toLongOrNull()

    fun setCursor(seq: Long) = setState("cursor", seq.toString())

    /** Set by "Delete all data"; consumed (returns true once) by the next sync. */
    fun consumeClearedFlag(): Boolean {
        val set = state("cleared") == "1"
        if (set) db().execSQL("DELETE FROM sync_state WHERE k = 'cleared'")
        return set
    }

    fun pendingCount(): Int = db().query("SELECT COUNT(*) FROM sync_outbox").use { it.moveToFirst(); it.getInt(0) }

    fun pendingDeletes(): Int =
        db().query("SELECT COUNT(*) FROM sync_outbox o JOIN sync_tombstones t ON t.tbl = o.tbl AND t.uuid = o.uuid").use { it.moveToFirst(); it.getInt(0) }

    /** Live rows in the synced tables, except [excluded] (tables the server doesn't take yet). */
    fun liveRowCount(excluded: Set<String> = emptySet()): Int =
        SyncSchema.TABLES.filter { it.name !in excluded }.sumOf { t -> db().query("SELECT COUNT(*) FROM `${t.name}`").use { it.moveToFirst(); it.getInt(0) } }

    /** True when the device has nothing at all (fresh install). */
    fun isEmpty(excluded: Set<String> = emptySet()): Boolean = liveRowCount(excluded) == 0

    // Push

    /**
     * Everything this device has: rows plus tombstones (the first sync with a server). [excluded]
     * tables (ones the server doesn't support yet, see [GarageSyncRepository]) are left out.
     */
    fun collectAll(excluded: Set<String> = emptySet()): List<OutgoingRecord> = buildList {
        val vehicleUuids = vehicleUuidsById()
        for (t in SyncSchema.TABLES) {
            if (t.name in excluded) continue
            db().query("SELECT * FROM `${t.name}`").use { c ->
                while (c.moveToNext()) add(outgoing(t.name, c, vehicleUuids, base = 0, outboxSeq = null))
            }
        }
        db().query("SELECT tbl, uuid, deletedAt FROM sync_tombstones").use { c ->
            while (c.moveToNext()) {
                if (c.getString(0) in excluded) continue
                add(tombstone(c.getString(0), c.getString(1), c.getLong(2), 0, null))
            }
        }
    }.sortedBy { SyncWire.tableOrder(it.entity) }

    /** The rows changed since the last push. [excluded] tables stay queued for a later server. */
    fun collectOutbox(excluded: Set<String> = emptySet()): List<OutgoingRecord> {
        val vehicleUuids = vehicleUuidsById()
        val entries = db().query("SELECT tbl, uuid, base, seq FROM sync_outbox ORDER BY seq").use { c ->
            buildList { while (c.moveToNext()) add(listOf(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3))) }
        }
        return entries.mapNotNull { (tbl, uuid, base, seq) ->
            tbl as String; uuid as String; base as Long; seq as Long
            if (tbl !in SyncSchema.TABLE_NAMES || tbl in excluded) return@mapNotNull null
            db().query("SELECT * FROM `$tbl` WHERE uuid = ?", arrayOf(uuid)).use { c ->
                if (c.moveToFirst()) return@mapNotNull outgoing(tbl, c, vehicleUuids, base, seq)
            }
            db().query("SELECT deletedAt FROM sync_tombstones WHERE tbl = ? AND uuid = ?", arrayOf(tbl, uuid)).use { c ->
                if (c.moveToFirst()) return@mapNotNull tombstone(tbl, uuid, c.getLong(0), base, seq)
            }
            // Changed and then removed in a way that left no tombstone: nothing to send.
            db().delete("sync_outbox", "tbl = ? AND uuid = ? AND seq <= ?", arrayOf<Any>(tbl, uuid, seq))
            null
        }.sortedBy { SyncWire.tableOrder(it.entity) }
    }

    fun outboxSignature(): OutboxSignature =
        db().query("SELECT COUNT(*), COALESCE(MAX(seq), 0) FROM sync_outbox").use { it.moveToFirst(); OutboxSignature(it.getInt(0), it.getLong(1)) }

    fun maxOutboxSeq(): Long = db().query("SELECT COALESCE(MAX(seq), 0) FROM sync_outbox").use { it.moveToFirst(); it.getLong(0) }

    /**
     * After a full first push: everything queued up to [seq] is on the server now, except the
     * [excluded] tables, which weren't sent and stay queued.
     */
    fun clearOutboxUpTo(seq: Long, excluded: Set<String> = emptySet()) {
        if (excluded.isEmpty()) {
            db().delete("sync_outbox", "seq <= ?", arrayOf<Any>(seq))
        } else {
            val marks = excluded.joinToString { "?" }
            db().delete("sync_outbox", "seq <= ? AND tbl NOT IN ($marks)", (listOf<Any>(seq) + excluded).toTypedArray())
        }
        db().execSQL("DELETE FROM sync_tombstones WHERE NOT EXISTS (SELECT 1 FROM sync_outbox o WHERE o.tbl = sync_tombstones.tbl AND o.uuid = sync_tombstones.uuid)")
    }

    /** Clears pushed outbox entries unless the row changed again meanwhile (its seq moved on). */
    fun markPushed(records: List<OutgoingRecord>) {
        val d = db()
        inTransaction {
            for (r in records) {
                val seq = r.outboxSeq ?: continue
                d.delete("sync_outbox", "tbl = ? AND uuid = ? AND seq <= ?", arrayOf<Any>(r.entity, r.uuid, seq))
                if (r.deletedAt != null) d.delete("sync_tombstones", "tbl = ? AND uuid = ? AND NOT EXISTS (SELECT 1 FROM sync_outbox o WHERE o.tbl = ? AND o.uuid = ?)", arrayOf(r.entity, r.uuid, r.entity, r.uuid))
            }
        }
    }

    private fun outgoing(table: String, c: Cursor, vehicleUuids: Map<Long, String>, base: Long, outboxSeq: Long?): OutgoingRecord {
        val row = HashMap<String, Any?>()
        for (i in 0 until c.columnCount) {
            row[c.getColumnName(i)] = when (c.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> null
                Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                else -> c.getString(i)
            }
        }
        val vehicleUuid = (row["vehicleId"] as? Long)?.let { vehicleUuids[it] }
        return OutgoingRecord(
            entity = table,
            uuid = row["uuid"] as String,
            updatedAt = row["updatedAt"] as? Long ?: 0,
            deletedAt = null,
            base = base,
            fields = SyncWire.fields(row, vehicleUuid),
            outboxSeq = outboxSeq,
        )
    }

    private fun tombstone(tbl: String, uuid: String, deletedAt: Long, base: Long, seq: Long?) =
        OutgoingRecord(tbl, uuid, deletedAt, deletedAt, base, JsonObject(), seq)

    private fun vehicleUuidsById(): Map<Long, String> = db().query("SELECT id, uuid FROM vehicles").use { c ->
        buildMap { while (c.moveToNext()) put(c.getLong(0), c.getString(1)) }
    }

    // Apply

    /** Outcome counters for the status line and logs. */
    data class ApplyResult(val applied: Int, val skippedPending: Int, val orphans: Int, val files: Set<String>)

    /**
     * Writes server records with the triggers off. Rows with an unpushed local change are skipped
     * unless [force] (the server already decided against them: a "stale" push result).
     */
    fun apply(records: List<RemoteRecord>, force: Boolean, newCursor: Long? = null): ApplyResult {
        val d = db()
        var applied = 0
        var skipped = 0
        var orphans = 0
        val files = HashSet<String>()
        inTransaction {
            setState("applying", "1")
            for (r in records.sortedBy { SyncWire.tableOrder(it.entity) }) {
                if (r.entity !in SyncSchema.TABLE_NAMES) continue // unknown to this app version
                val pending = d.query("SELECT 1 FROM sync_outbox WHERE tbl = ? AND uuid = ?", arrayOf(r.entity, r.uuid)).use { it.moveToFirst() }
                if (pending && !force) { skipped++; continue }
                if (r.deletedAt != null) {
                    d.delete(r.entity, "uuid = ?", arrayOf(r.uuid))
                } else {
                    when (upsert(d, r)) {
                        Upsert.ORPHAN -> { orphans++; continue }
                        Upsert.OK -> files += SyncWire.referencedFiles(r.fields)
                    }
                    d.delete("sync_tombstones", "tbl = ? AND uuid = ?", arrayOf(r.entity, r.uuid))
                }
                if (force) d.delete("sync_outbox", "tbl = ? AND uuid = ?", arrayOf(r.entity, r.uuid))
                applied++
            }
            if (newCursor != null) setState("cursor", newCursor.toString())
            d.delete("sync_state", "k = 'applying'", null)
        }
        return ApplyResult(applied, skipped, orphans, files)
    }

    private enum class Upsert { OK, ORPHAN }

    private fun upsert(d: SupportSQLiteDatabase, r: RemoteRecord): Upsert {
        val cols = columns(r.entity)
        val hasVehicle = cols.any { it.name == "vehicleId" }
        var vehicleId: Long? = null
        if (hasVehicle) {
            val vUuid = r.fields.get("vehicleUuid")?.takeIf { it.isJsonPrimitive }?.asString ?: return Upsert.ORPHAN
            vehicleId = d.query("SELECT id FROM vehicles WHERE uuid = ?", arrayOf(vUuid)).use { if (it.moveToFirst()) it.getLong(0) else null }
                ?: return Upsert.ORPHAN
        }
        val exists = d.query("SELECT 1 FROM `${r.entity}` WHERE uuid = ?", arrayOf(r.uuid)).use { it.moveToFirst() }
        val values = SyncWire.columnValues(r.fields, cols, forInsert = !exists).toMutableMap()
        values["updatedAt"] = r.updatedAt
        if (exists) {
            if (hasVehicle) values["vehicleId"] = vehicleId
            val sets = values.keys.joinToString { "`$it` = ?" }
            d.execSQL("UPDATE `${r.entity}` SET $sets WHERE uuid = ?", (values.values + r.uuid).toTypedArray())
        } else {
            values["uuid"] = r.uuid
            if (hasVehicle) values["vehicleId"] = vehicleId
            // 1:1 / natural-key tables: a local row for the same key under an older uuid is replaced.
            val names = values.keys.joinToString { "`$it`" }
            d.execSQL("INSERT OR REPLACE INTO `${r.entity}` ($names) VALUES (${values.keys.joinToString { "?" }})", values.values.toTypedArray())
        }
        return Upsert.OK
    }

    private fun state(k: String): String? = db().query("SELECT v FROM sync_state WHERE k = ?", arrayOf(k)).use { if (it.moveToFirst()) it.getString(0) else null }

    private fun setState(k: String, v: String) = db().execSQL("INSERT OR REPLACE INTO sync_state (k, v) VALUES (?, ?)", arrayOf(k, v))

    /** Forgets the server cursor, so the next sync is a first sync again (e.g. a different server). */
    fun reset() {
        db().execSQL("DELETE FROM sync_state WHERE k = 'cursor'")
    }

    // First sync with a server that already has data (SyncMerge)

    /**
     * "Replace this phone's data with the server's": removes every synced row with the triggers
     * off (no tombstones, nothing to push) and forgets the cursor, so the next pull loads the
     * server's data from the start. Device-local tables (LubeLogger delete queue) stay.
     */
    fun wipeForReplace() {
        val d = db()
        inTransaction {
            setState("applying", "1")
            for (t in SyncSchema.TABLES.asReversed()) d.execSQL("DELETE FROM `${t.name}`")
            d.execSQL("DELETE FROM sync_outbox")
            d.execSQL("DELETE FROM sync_tombstones")
            d.execSQL("DELETE FROM sync_state WHERE k = 'cursor'")
            d.delete("sync_state", "k = 'applying'", null)
        }
    }

    /**
     * Gives matched local rows the server's keys ([MergePlan.renames]) with the triggers off.
     * Children keep pointing at their vehicle by local id, so only the `uuid` column changes.
     */
    fun rekey(renames: Map<Pair<String, String>, String>) {
        if (renames.isEmpty()) return
        val d = db()
        inTransaction {
            setState("applying", "1")
            for ((key, newUuid) in renames) {
                val (tbl, oldUuid) = key
                if (tbl !in SyncSchema.TABLE_NAMES) continue
                d.execSQL("UPDATE `$tbl` SET uuid = ? WHERE uuid = ?", arrayOf(newUuid, oldUuid))
                d.delete("sync_tombstones", "tbl = ? AND uuid = ?", arrayOf(tbl, oldUuid))
            }
            d.delete("sync_state", "k = 'applying'", null)
        }
    }
}
