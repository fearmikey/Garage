package com.fearmikey.garage.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment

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

/** Register these on every [GarageDatabase] builder (app, tests). */
val ALL_MANUAL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_38_39)

/**
 * The v39 `attachments` value for a pre-v39 `receiptUri`, or null when the record had no receipt
 * (the column default `[]` then stays).
 */
internal fun legacyReceiptToAttachmentsJson(receiptUri: String?): String? =
    MaintenanceAttachment.fromLegacyReceipt(receiptUri)
        .takeIf { it.isNotEmpty() }
        ?.let { Converters().fromMaintenanceAttachments(it) }
