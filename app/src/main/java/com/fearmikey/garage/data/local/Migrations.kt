package com.fearmikey.garage.data.local

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.schedule.MaintenanceCategoryClassifier

/**
 * Hand-written migrations, for schema changes Room's auto-migrations can't express. Every
 * `Room.databaseBuilder` for [GarageDatabase] must register [ALL_MANUAL_MIGRATIONS].
 */
val MIGRATION_38_39: Migration = object : Migration(38, 39) {
    /**
     * maintenance_records: the single `receiptUri` column becomes the `attachments` JSON list (an
     * existing receipt is kept as the first attachment), and `lubeLoggerFileLocations` is added.
     * SQLite can only drop a column from Android 14 on, so the table is rebuilt instead.
     */
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `_new_maintenance_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`vehicleId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `mileage` REAL NOT NULL, `description` TEXT NOT NULL, " +
                "`cost` REAL NOT NULL, `category` TEXT NOT NULL, `taskName` TEXT, `attachments` TEXT NOT NULL DEFAULT '[]', " +
                "`isDeferred` INTEGER NOT NULL DEFAULT 0, `deferredMiles` REAL, `deferredMonths` INTEGER, " +
                "`lubeLoggerId` INTEGER DEFAULT NULL, `lubeLoggerSyncHash` TEXT DEFAULT NULL, `lubeLoggerRecordType` TEXT DEFAULT NULL, " +
                "`lubeLoggerFileLocations` TEXT NOT NULL DEFAULT '[]', " +
                "FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        val sharedColumns = "`id`, `vehicleId`, `date`, `mileage`, `description`, `cost`, `category`, `taskName`, " +
            "`isDeferred`, `deferredMiles`, `deferredMonths`, `lubeLoggerId`, `lubeLoggerSyncHash`, `lubeLoggerRecordType`"
        db.execSQL(
            "INSERT INTO `_new_maintenance_records` ($sharedColumns, `attachments`, `lubeLoggerFileLocations`) " +
                "SELECT $sharedColumns, '[]', '[]' FROM `maintenance_records`",
        )
        db.query("SELECT `id`, `receiptUri` FROM `maintenance_records` WHERE `receiptUri` IS NOT NULL").use { cursor ->
            while (cursor.moveToNext()) {
                val json = legacyReceiptToAttachmentsJson(cursor.getString(1)) ?: continue
                db.execSQL(
                    "UPDATE `_new_maintenance_records` SET `attachments` = ? WHERE `id` = ?",
                    arrayOf<Any>(json, cursor.getLong(0)),
                )
            }
        }
        db.execSQL("DROP TABLE `maintenance_records`")
        db.execSQL("ALTER TABLE `_new_maintenance_records` RENAME TO `maintenance_records`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_records_vehicleId` ON `maintenance_records` (`vehicleId`)")
    }
}

/**
 * Garage Server sync (see [SyncSchema]): adds and backfills `uuid`/`updatedAt` on every synced
 * table and creates the outbox/tombstone tables and the triggers that maintain them.
 */
val MIGRATION_39_40: Migration = object : Migration(39, 40) {
    override fun migrate(db: SupportSQLiteDatabase) {
        SyncSchema.migration39To40().forEach(db::execSQL)
    }
}

/** Statements of [MIGRATION_40_41], kept separate so JVM tests can run them on desktop SQLite. */
internal val MIGRATION_40_41_STATEMENTS: List<String> = listOf(
    "ALTER TABLE `maintenance_records` ADD COLUMN `notes` TEXT NOT NULL DEFAULT ''",
)

/**
 * maintenance_records gets a Markdown `notes` column (issue #72). Existing rows, and databases
 * restored from older backups, get an empty note.
 */
val MIGRATION_40_41: Migration = object : Migration(40, 41) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_40_41_STATEMENTS.forEach(db::execSQL)
    }
}

/**
 * Statements of [MIGRATION_41_42]: the `custom_tasks` table exactly as Room exports it in v42,
 * its uuid index and its sync triggers. Kept separate so JVM tests can run them on desktop SQLite.
 */
internal val MIGRATION_41_42_STATEMENTS: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `custom_tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
        "`category` TEXT NOT NULL, `createdAt` INTEGER NOT NULL DEFAULT 0, `uuid` TEXT NOT NULL DEFAULT '', " +
        "`updatedAt` INTEGER NOT NULL DEFAULT 0)",
    "CREATE INDEX IF NOT EXISTS `index_custom_tasks_uuid` ON `custom_tasks` (`uuid`)",
) + SyncSchema.triggers(SyncSchema.table(SyncSchema.CUSTOM_TASKS))

/**
 * Custom task names (issue #75): a global list of task names per maintenance category, synced
 * with Garage Server. Starts empty; databases restored from older backups get it on migration.
 */
val MIGRATION_41_42: Migration = object : Migration(41, 42) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_41_42_STATEMENTS.forEach(db::execSQL)
    }
}

/**
 * Statements of [MIGRATION_42_43]: the `recurring_costs` table exactly as Room exports it in v43,
 * its indexes and its sync triggers. Kept separate so JVM tests can run them on desktop SQLite.
 */
internal val MIGRATION_42_43_STATEMENTS: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `recurring_costs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, " +
        "`name` TEXT NOT NULL, `category` TEXT NOT NULL, `amount` REAL NOT NULL, `interval` TEXT NOT NULL, " +
        "`startDate` INTEGER NOT NULL, `endDate` INTEGER, `notes` TEXT, `uuid` TEXT NOT NULL DEFAULT '', " +
        "`updatedAt` INTEGER NOT NULL DEFAULT 0, " +
        "FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_recurring_costs_uuid` ON `recurring_costs` (`uuid`)",
    "CREATE INDEX IF NOT EXISTS `index_recurring_costs_vehicleId` ON `recurring_costs` (`vehicleId`)",
) + SyncSchema.triggers(SyncSchema.table(SyncSchema.RECURRING_COSTS))

/**
 * Recurring costs (issue #79): per-vehicle insurance, tax, registration, loan/lease payments that
 * Cost of Ownership counts. Starts empty; databases restored from older backups get it on migration.
 */
val MIGRATION_42_43: Migration = object : Migration(42, 43) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_42_43_STATEMENTS.forEach(db::execSQL)
    }
}

/** Maintenance records [MIGRATION_43_44] may re-file: Other, with no built-in task chosen. */
internal const val REFILE_OTHER_SELECT_SQL =
    "SELECT `id`, `description` FROM `maintenance_records` " +
        "WHERE `category` = 'OTHER' AND (`taskName` IS NULL OR trim(`taskName`) = '')"

/** Sets the category (arg 1) of one record (arg 2), only if it is still Other. */
internal const val REFILE_OTHER_UPDATE_SQL =
    "UPDATE `maintenance_records` SET `category` = ? WHERE `id` = ? AND `category` = 'OTHER'"

/**
 * New categories for the (id, description) rows of [REFILE_OTHER_SELECT_SQL]: those whose description
 * names a specific part or system. Unmatched rows stay Other and are left out.
 */
internal fun refiledOtherCategories(rows: List<Pair<Long, String>>): List<Pair<Long, MaintenanceCategory>> =
    rows.mapNotNull { (id, description) -> MaintenanceCategoryClassifier.classify(description)?.let { id to it } }

/**
 * Data only, no schema change (issue #73): one-time re-file of Other maintenance records that have
 * no task, by the keywords in their description (records synced from LubeLogger all arrived as
 * Other). Running as a migration makes it happen exactly once per database; categories set by hand
 * afterwards are never touched again. The update triggers (see [SyncSchema]) stamp `updatedAt`,
 * and the changed fingerprint makes the next LubeLogger sync push the new category.
 */
val MIGRATION_43_44: Migration = object : Migration(43, 44) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val rows = db.query(REFILE_OTHER_SELECT_SQL).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getString(1).orEmpty()) }
        }
        for ((id, category) in refiledOtherCategories(rows)) {
            db.execSQL(REFILE_OTHER_UPDATE_SQL, arrayOf<Any>(category.name, id))
        }
    }
}

/** Statements of [MIGRATION_44_45], kept separate so JVM tests can run them on desktop SQLite. */
internal val MIGRATION_44_45_STATEMENTS: List<String> = listOf(
    "ALTER TABLE `fuel_records` ADD COLUMN `missedFuelUp` INTEGER NOT NULL DEFAULT 0",
)

/**
 * fuel_records gets a `missedFuelUp` flag: a fill-up before this one was never logged, so the
 * segment ending here is left out of fuel economy. Existing rows (and old backups) default to false.
 * The sync triggers are row-level, so they need no change.
 */
val MIGRATION_44_45: Migration = object : Migration(44, 45) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_44_45_STATEMENTS.forEach(db::execSQL)
    }
}

/** Register these on every [GarageDatabase] builder (app, tests). */
val ALL_MANUAL_MIGRATIONS: Array<Migration> =
    arrayOf(MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43, MIGRATION_43_44, MIGRATION_44_45)

/**
 * Creates the sync bookkeeping tables and triggers on a fresh install and re-creates them on every
 * open (idempotent), so a database restored from a backup always has the current triggers.
 * Register on every [GarageDatabase] builder next to [ALL_MANUAL_MIGRATIONS].
 */
object SyncDatabaseCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        SyncSchema.setup().forEach(db::execSQL)
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        SyncSchema.setup().forEach(db::execSQL)
    }
}

/**
 * The v39 `attachments` value for a pre-v39 `receiptUri`, or null when the record had no receipt
 * (the column default `[]` then stays).
 */
internal fun legacyReceiptToAttachmentsJson(receiptUri: String?): String? =
    MaintenanceAttachment.fromLegacyReceipt(receiptUri)
        .takeIf { it.isNotEmpty() }
        ?.let { Converters().fromMaintenanceAttachments(it) }
