package com.fearmikey.garage.data.local

/**
 * Sync bookkeeping for Garage Server two-way sync (schema v40, see Garage-Server
 * docs/SYNC-DESIGN.md). Pure SQL generation with no Android dependencies, so the trigger logic is
 * tested on the JVM against a real SQLite (SyncSchemaTest).
 *
 * Every synced table gets a stable `uuid` and an `updatedAt` (epoch ms) that SQLite triggers fill
 * in, so no DAO or ViewModel has to know about sync:
 * - insert / update by the app: keep or create the uuid, stamp `updatedAt = max(now, previous + 1)`
 *   and queue the row in `sync_outbox`;
 * - delete (including FK cascades from `vehicles`): write a tombstone to `sync_tombstones` and
 *   queue it;
 * - while `sync_state.applying = '1'` (the sync engine writing server data) the triggers do nothing.
 *
 * Trigger bodies never use `INSERT OR IGNORE/REPLACE`: SQLite applies the *outer* statement's
 * conflict policy inside triggers, and Room writes with `UPDATE OR ABORT` / `INSERT OR REPLACE`.
 *
 * Rows stay hard-deleted locally, so no read query changes. The triggers run whether or not sync
 * is enabled, so turning sync on later never misses a delete.
 */
object SyncSchema {

    /** How a table's sync key (`uuid`) is formed. */
    sealed interface Key {
        /** A random UUID per row. */
        data object Random : Key

        /** The owning vehicle's uuid (1:1 tables keyed by vehicleId). */
        data object Vehicle : Key

        /** `<vehicle uuid>/<column>` (natural-key tables). */
        data class VehiclePlus(val column: String) : Key
    }

    /**
     * @param match SQL that finds this row by its local primary/natural key, written against `NEW`
     *   (rewritten to `OLD` where needed).
     */
    /**
     * @param since the schema version that added the table, so older migrations (39 -> 40) and
     *   tests on older schemas only touch the tables that exist at that point.
     */
    data class Table(val name: String, val key: Key, val match: String, val hasVehicle: Boolean = true, val since: Int = 40)

    /** Custom task names (issue #75, v42): global, no vehicle link. */
    const val CUSTOM_TASKS = "custom_tasks"

    /** Recurring vehicle costs (issue #79, v43). */
    const val RECURRING_COSTS = "recurring_costs"

    private const val BY_ID = "id = NEW.id"
    private const val BY_VEHICLE = "vehicleId = NEW.vehicleId"

    /** Synced tables, parents first (push and apply order). `lubelogger_pending_deletes` is device-local. */
    val TABLES: List<Table> = listOf(
        Table("vehicles", Key.Random, BY_ID, hasVehicle = false),
        Table("maintenance_records", Key.Random, BY_ID),
        Table("fuel_records", Key.Random, BY_ID),
        Table("charging_records", Key.Random, BY_ID),
        Table("modification_records", Key.Random, BY_ID),
        Table("supply_records", Key.Random, BY_ID),
        Table("trip_records", Key.Random, BY_ID),
        Table("custom_documents", Key.Random, BY_ID),
        Table("custom_maintenance_rules", Key.Random, BY_ID),
        Table("torque_specs", Key.Random, BY_ID),
        Table("vehicle_notes", Key.Random, BY_ID),
        Table("ignored_maintenance_rules", Key.VehiclePlus("taskName"), "vehicleId = NEW.vehicleId AND taskName = NEW.taskName"),
        Table("vehicle_specs", Key.Vehicle, BY_VEHICLE),
        Table("vehicle_parts_info", Key.Vehicle, BY_VEHICLE),
        Table("vehicle_registration_insurance", Key.Vehicle, BY_VEHICLE),
        Table("recall_campaign_states", Key.VehiclePlus("campaignNumber"), "vehicleId = NEW.vehicleId AND campaignNumber = NEW.campaignNumber"),
        Table(CUSTOM_TASKS, Key.Random, BY_ID, hasVehicle = false, since = 42),
        Table(RECURRING_COSTS, Key.Random, BY_ID, since = 43),
    )

    fun table(name: String): Table = TABLES.first { it.name == name }

    /** The synced tables of schema [version]. */
    fun tablesAt(version: Int): List<Table> = TABLES.filter { it.since <= version }

    val TABLE_NAMES: Set<String> = TABLES.map { it.name }.toSet()

    /** Epoch milliseconds in SQL. */
    const val NOW_MS = "CAST((julianday('now') - 2440587.5) * 86400000.0 AS INTEGER)"

    /** A random version-4 UUID in SQL (evaluated per row). */
    const val NEW_UUID =
        "lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-4' || substr(hex(randomblob(2)), 2) || '-' || " +
            "substr('89ab', 1 + (abs(random()) % 4), 1) || substr(hex(randomblob(2)), 2) || '-' || hex(randomblob(6)))"

    private const val NOT_APPLYING = "NOT EXISTS (SELECT 1 FROM sync_state WHERE k = 'applying' AND v = '1')"

    /**
     * Set by the insert trigger only while it stamps the new row, so the update trigger can tell its
     * own stamping apart from an app write. Comparing timestamps instead would miss an app write that
     * carries a higher `updatedAt` than the row has now (an edit screen loaded before a sync adopted
     * the server's clamped stamp): that edit would never be queued.
     */
    private const val NOT_STAMPING = "NOT EXISTS (SELECT 1 FROM sync_state WHERE k = 'stamping')"

    /** Bookkeeping tables (not Room entities). */
    val BOOKKEEPING: List<String> = listOf(
        "CREATE TABLE IF NOT EXISTS `sync_outbox` (`tbl` TEXT NOT NULL, `uuid` TEXT NOT NULL, `base` INTEGER NOT NULL DEFAULT 0, " +
            "`seq` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`tbl`, `uuid`))",
        "CREATE TABLE IF NOT EXISTS `sync_tombstones` (`tbl` TEXT NOT NULL, `uuid` TEXT NOT NULL, `deletedAt` INTEGER NOT NULL, " +
            "PRIMARY KEY(`tbl`, `uuid`))",
        "CREATE TABLE IF NOT EXISTS `sync_state` (`k` TEXT NOT NULL PRIMARY KEY, `v` TEXT)",
        "CREATE TABLE IF NOT EXISTS `sync_stash` (`tbl` TEXT NOT NULL PRIMARY KEY, `uuid` TEXT, `updatedAt` INTEGER)",
        // A stale flag (e.g. a crash mid-apply restored from a backup) must never disable tracking.
        "DELETE FROM `sync_state` WHERE k = 'applying'",
    )

    /** The uuid expression for a row of [t], written against `NEW`. */
    private fun keyExpr(t: Table, row: String = "NEW"): String = when (val k = t.key) {
        Key.Random -> "COALESCE(NULLIF($row.uuid, ''), (SELECT NULLIF(uuid, '') FROM sync_stash WHERE tbl = '${t.name}'), $NEW_UUID)"
        Key.Vehicle -> "(SELECT uuid FROM vehicles WHERE id = $row.vehicleId)"
        is Key.VehiclePlus -> "((SELECT uuid FROM vehicles WHERE id = $row.vehicleId) || '/' || $row.${k.column})"
    }

    /** Statements creating (or re-creating) the four triggers of every synced table (of schema [version]). */
    fun triggers(version: Int = Int.MAX_VALUE): List<String> = tablesAt(version).flatMap { triggers(it) }

    fun triggers(t: Table): List<String> {
        val n = t.name
        val matchNew = t.match
        val stashed = "(SELECT updatedAt FROM sync_stash WHERE tbl = '$n')"
        val uuidOfRow = "(SELECT uuid FROM `$n` WHERE $matchNew)"
        val updateUuid = if (t.key == Key.Random) {
            "CASE WHEN NEW.uuid = '' THEN COALESCE(NULLIF(OLD.uuid, ''), $NEW_UUID) ELSE NEW.uuid END"
        } else {
            keyExpr(t)
        }
        return listOf(
            "DROP TRIGGER IF EXISTS `sync_${n}_bi`",
            "DROP TRIGGER IF EXISTS `sync_${n}_ai`",
            "DROP TRIGGER IF EXISTS `sync_${n}_au`",
            "DROP TRIGGER IF EXISTS `sync_${n}_ad`",
            // REPLACE inserts delete the old row without firing delete triggers: remember its
            // uuid/updatedAt so the new row keeps its identity.
            "CREATE TRIGGER `sync_${n}_bi` BEFORE INSERT ON `$n` WHEN $NOT_APPLYING BEGIN " +
                "DELETE FROM sync_stash WHERE tbl = '$n'; " +
                "INSERT INTO sync_stash(tbl, uuid, updatedAt) SELECT '$n', uuid, updatedAt FROM `$n` WHERE $matchNew LIMIT 1; " +
                "END",
            "CREATE TRIGGER `sync_${n}_ai` AFTER INSERT ON `$n` WHEN $NOT_APPLYING BEGIN " +
                "INSERT INTO sync_state(k, v) SELECT 'stamping', '1' WHERE $NOT_STAMPING; " +
                "UPDATE `$n` SET uuid = ${keyExpr(t)}, " +
                "updatedAt = MAX($NOW_MS, COALESCE($stashed, 0) + 1, NEW.updatedAt + 1) WHERE $matchNew; " +
                "DELETE FROM sync_state WHERE k = 'stamping'; " +
                "DELETE FROM sync_tombstones WHERE tbl = '$n' AND uuid = $uuidOfRow; " +
                "INSERT INTO sync_outbox(tbl, uuid, base) SELECT '$n', $uuidOfRow, COALESCE($stashed, 0) " +
                "WHERE NOT EXISTS (SELECT 1 FROM sync_outbox WHERE tbl = '$n' AND uuid = $uuidOfRow); " +
                "UPDATE sync_outbox SET seq = (SELECT COALESCE(MAX(seq), 0) + 1 FROM sync_outbox) WHERE tbl = '$n' AND uuid = $uuidOfRow; " +
                "DELETE FROM sync_stash WHERE tbl = '$n'; " +
                "END",
            // Skips the insert trigger's stamping; its own UPDATE doesn't re-fire it (recursive
            // triggers are off in SQLite and Room).
            "CREATE TRIGGER `sync_${n}_au` AFTER UPDATE ON `$n` WHEN $NOT_APPLYING AND $NOT_STAMPING BEGIN " +
                "UPDATE `$n` SET uuid = $updateUuid, updatedAt = MAX($NOW_MS, OLD.updatedAt + 1) WHERE $matchNew; " +
                "INSERT INTO sync_outbox(tbl, uuid, base) SELECT '$n', $uuidOfRow, OLD.updatedAt " +
                "WHERE NOT EXISTS (SELECT 1 FROM sync_outbox WHERE tbl = '$n' AND uuid = $uuidOfRow); " +
                "UPDATE sync_outbox SET seq = (SELECT COALESCE(MAX(seq), 0) + 1 FROM sync_outbox) WHERE tbl = '$n' AND uuid = $uuidOfRow; " +
                "END",
            "CREATE TRIGGER `sync_${n}_ad` AFTER DELETE ON `$n` WHEN $NOT_APPLYING AND OLD.uuid <> '' BEGIN " +
                "DELETE FROM sync_tombstones WHERE tbl = '$n' AND uuid = OLD.uuid; " +
                "INSERT INTO sync_tombstones(tbl, uuid, deletedAt) VALUES ('$n', OLD.uuid, MAX($NOW_MS, OLD.updatedAt + 1)); " +
                "INSERT INTO sync_outbox(tbl, uuid, base) SELECT '$n', OLD.uuid, OLD.updatedAt " +
                "WHERE NOT EXISTS (SELECT 1 FROM sync_outbox WHERE tbl = '$n' AND uuid = OLD.uuid); " +
                "UPDATE sync_outbox SET seq = (SELECT COALESCE(MAX(seq), 0) + 1 FROM sync_outbox) WHERE tbl = '$n' AND uuid = OLD.uuid; " +
                "END",
        )
    }

    /**
     * Everything the database needs beyond Room's own tables (idempotent; run on create and open).
     * [version] limits the triggers to the tables of an older schema (migrations, tests).
     */
    fun setup(version: Int = Int.MAX_VALUE): List<String> = BOOKKEEPING + triggers(version)

    /**
     * The 39 -> 40 migration: adds and backfills `uuid`/`updatedAt` on every synced table, then
     * creates the bookkeeping tables and triggers. Existing rows are not queued in the outbox: the
     * first sync pushes every row anyway.
     */
    fun migration39To40(): List<String> = buildList {
        for (t in tablesAt(40)) {
            add("ALTER TABLE `${t.name}` ADD COLUMN `uuid` TEXT NOT NULL DEFAULT ''")
            add("ALTER TABLE `${t.name}` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
            val key = when (val k = t.key) {
                Key.Random -> NEW_UUID
                Key.Vehicle -> "(SELECT v.uuid FROM vehicles v WHERE v.id = `${t.name}`.vehicleId)"
                is Key.VehiclePlus -> "((SELECT v.uuid FROM vehicles v WHERE v.id = `${t.name}`.vehicleId) || '/' || `${t.name}`.${k.column})"
            }
            add("UPDATE `${t.name}` SET uuid = $key, updatedAt = $NOW_MS")
            add("CREATE INDEX IF NOT EXISTS `index_${t.name}_uuid` ON `${t.name}` (`uuid`)")
        }
        addAll(setup(40))
    }
}
