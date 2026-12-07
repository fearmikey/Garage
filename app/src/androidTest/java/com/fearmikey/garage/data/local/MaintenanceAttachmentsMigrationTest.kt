package com.fearmikey.garage.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies MIGRATION_38_39: maintenance_records.receiptUri becomes the attachments list (the
 * receipt is kept as the first attachment) and lubeLoggerFileLocations is added, with every row
 * and every other column kept. The v38 statements are generated from app/schemas/.../38.json.
 */
@RunWith(AndroidJUnit4::class)
class MaintenanceAttachmentsMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "migration-test-38-39.db"

    @Before
    fun setUp() {
        context.deleteDatabase(dbName)
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(dbName), null).use { db ->
            V38_SCHEMA.forEach(db::execSQL)
            V38_DATA.forEach(db::execSQL)
            db.version = 38
        }
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun receiptBecomesFirstAttachmentAndNothingIsLost() = runBlocking {
        val room = Room.databaseBuilder(context, GarageDatabase::class.java, dbName)
            .addMigrations(*ALL_MANUAL_MIGRATIONS)
            .build()
        try {
            val db = room.openHelper.writableDatabase
            assertEquals(GARAGE_DATABASE_VERSION, db.version)
            assertEquals(3L, db.longFor("SELECT COUNT(*) FROM maintenance_records"))

            val records = room.maintenanceDao().getRecordsForVehicleByDate(1).first().associateBy { it.id }
            assertEquals(listOf(MaintenanceAttachment(filename = "3f1c.pdf")), records.getValue(10).attachments)
            assertEquals(listOf(MaintenanceAttachment(filename = "aa.jpg")), records.getValue(11).attachments)
            assertEquals(emptyList<MaintenanceAttachment>(), records.getValue(12).attachments)
            records.values.forEach { assertEquals(emptyList<String>(), it.lubeLoggerFileLocations) }

            // Every other column survives the table rebuild.
            val linked = records.getValue(11)
            assertEquals("Oil change", linked.description)
            assertEquals(2237.5, linked.mileage, 0.0)
            assertEquals(49.99, linked.cost, 0.0)
            assertEquals("Engine oil & filter", linked.taskName)
            assertEquals(true, linked.isDeferred)
            assertEquals(500.0, linked.deferredMiles!!, 0.0)
            assertEquals(6, linked.deferredMonths)
            assertEquals(77, linked.lubeLoggerId)
            assertEquals("hash", linked.lubeLoggerSyncHash)

            // The cascade from vehicles still works on the rebuilt table.
            db.execSQL("DELETE FROM vehicles WHERE id = 1")
            assertEquals(0L, db.longFor("SELECT COUNT(*) FROM maintenance_records"))
            assertEquals("foreign key violations", 0L, db.longFor("SELECT COUNT(*) FROM pragma_foreign_key_check"))
        } finally {
            room.close()
        }
    }

    private fun SupportSQLiteDatabase.longFor(sql: String): Long = query(sql).use { it.moveToFirst(); it.getLong(0) }

    internal companion object {
        /** Also used by SyncMigrationTest to start from a real pre-sync database. */
        val V38_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `vehicles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vin` TEXT NOT NULL, `year` INTEGER, `make` TEXT NOT NULL, `model` TEXT NOT NULL, `trim` TEXT NOT NULL, `imageUri` TEXT, `drivetrain` TEXT NOT NULL DEFAULT 'UNKNOWN', `imageOffsetY` REAL NOT NULL DEFAULT 0.0, `imageUri2` TEXT, `imageOffsetY2` REAL NOT NULL DEFAULT 0.0, `imageUri3` TEXT, `imageOffsetY3` REAL NOT NULL DEFAULT 0.0, `purchasedNew` INTEGER NOT NULL DEFAULT 0, `initialMileage` REAL, `themeColor` INTEGER, `vehicleType` TEXT NOT NULL DEFAULT 'CAR', `hiddenTabs` TEXT NOT NULL DEFAULT '')",
            "CREATE TABLE IF NOT EXISTS `maintenance_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `mileage` REAL NOT NULL, `description` TEXT NOT NULL, `cost` REAL NOT NULL, `category` TEXT NOT NULL, `taskName` TEXT, `receiptUri` TEXT, `isDeferred` INTEGER NOT NULL DEFAULT 0, `deferredMiles` REAL, `deferredMonths` INTEGER, `lubeLoggerId` INTEGER DEFAULT NULL, `lubeLoggerSyncHash` TEXT DEFAULT NULL, `lubeLoggerRecordType` TEXT DEFAULT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_maintenance_records_vehicleId` ON `maintenance_records` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `vehicle_specs` (`vehicleId` INTEGER NOT NULL, `engineCylinders` TEXT, `displacementL` TEXT, `engineHp` TEXT, `fuelType` TEXT, `fuelTypeSecondary` TEXT, `electrificationLevel` TEXT, `transmissionStyle` TEXT, `transmissionSpeeds` TEXT, `bodyClass` TEXT, `doors` TEXT, `gvwr` TEXT, `series` TEXT, `vehicleType` TEXT, `plantCity` TEXT, `plantState` TEXT, `plantCountry` TEXT, `manufacturer` TEXT, `trailerBrakedCapacity` TEXT, `trailerUnbrakedCapacity` TEXT, `gcwr` TEXT, `curbWeight` TEXT, `customSpecs` TEXT NOT NULL DEFAULT '[]', PRIMARY KEY(`vehicleId`), FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE TABLE IF NOT EXISTS `fuel_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `mileage` REAL NOT NULL, `gallons` REAL NOT NULL, `totalCost` REAL NOT NULL, `pricePerGallon` REAL NOT NULL, `isFullTank` INTEGER NOT NULL, `lubeLoggerId` INTEGER DEFAULT NULL, `lubeLoggerSyncHash` TEXT DEFAULT NULL, `fuelGrade` TEXT DEFAULT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_fuel_records_vehicleId` ON `fuel_records` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `vehicle_parts_info` (`vehicleId` INTEGER NOT NULL, `oilViscosity` TEXT, `oilCapacity` TEXT, `oilFilterPartNumber` TEXT, `sparkPlugPartNumber` TEXT, `sparkPlugGap` TEXT, `engineAirFilterPartNumber` TEXT, `cabinAirFilterPartNumber` TEXT, `tireSizeFront` TEXT, `tireSizeRear` TEXT, `tirePsiFront` TEXT, `tirePsiRear` TEXT, `wiperBladeSizeDriver` TEXT, `wiperBladeSizePassenger` TEXT, `wiperBladeSizeRear` TEXT, PRIMARY KEY(`vehicleId`), FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE TABLE IF NOT EXISTS `custom_maintenance_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `taskName` TEXT NOT NULL, `category` TEXT NOT NULL, `intervalMiles` REAL, `intervalMonths` INTEGER, `isDeferrable` INTEGER NOT NULL DEFAULT 0, `notes` TEXT, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_custom_maintenance_rules_vehicleId` ON `custom_maintenance_rules` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `modification_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `title` TEXT NOT NULL, `category` TEXT NOT NULL, `description` TEXT NOT NULL, `imageUri` TEXT, `date` INTEGER NOT NULL, `cost` REAL NOT NULL, `productUrl` TEXT NOT NULL DEFAULT '', `imageUri2` TEXT, `imageUri3` TEXT, `imageUri4` TEXT, `imageUri5` TEXT, `imageUri6` TEXT, `lubeLoggerId` INTEGER DEFAULT NULL, `lubeLoggerSyncHash` TEXT DEFAULT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_modification_records_vehicleId` ON `modification_records` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `vehicle_registration_insurance` (`vehicleId` INTEGER NOT NULL, `licensePlate` TEXT, `registrationState` TEXT, `registrationExpiration` INTEGER, `registrationFee` REAL, `registrationNotes` TEXT, `registrationImageUri` TEXT, `registrationImageUri2` TEXT, `inspectionExpiration` INTEGER, `inspectionDate` INTEGER, `inspectionResult` TEXT, `inspectionNotes` TEXT, `emissionsExpiration` INTEGER, `emissionsDate` INTEGER, `emissionsResult` TEXT, `emissionsNotes` TEXT, `inspectionStickerExpiration` INTEGER, `inspectionStickerNumber` TEXT, `inspectionStickerNotes` TEXT, `insuranceProvider` TEXT, `policyNumber` TEXT, `insuranceExpiration` INTEGER, `insurancePremium` REAL, `insuranceAgentContact` TEXT, `insuranceNotes` TEXT, `insuranceImageUri` TEXT, `tollPassParkingExpiration` INTEGER, `tollPassParkingAccount` TEXT, `tollPassParkingNotes` TEXT, `driversLicenseExpiration` INTEGER, `driversLicenseNumber` TEXT, `driversLicenseState` TEXT, `driversLicenseNotes` TEXT, `purchasePrice` REAL, `purchaseDate` INTEGER, `purchaseSeller` TEXT, `purchaseNotes` TEXT, `purchaseImageUri` TEXT, PRIMARY KEY(`vehicleId`), FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE TABLE IF NOT EXISTS `charging_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `date` INTEGER NOT NULL, `mileage` REAL NOT NULL, `kwhAdded` REAL NOT NULL, `chargerSpeed` TEXT NOT NULL, `batteryPercentStart` INTEGER NOT NULL, `batteryPercentEnd` INTEGER NOT NULL, `totalCost` REAL NOT NULL, `vendor` TEXT NOT NULL, `vendorType` TEXT NOT NULL, `estimatedRangeAt100` INTEGER, `lubeLoggerId` INTEGER DEFAULT NULL, `lubeLoggerSyncHash` TEXT DEFAULT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_charging_records_vehicleId` ON `charging_records` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `ignored_maintenance_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `taskName` TEXT NOT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_ignored_maintenance_rules_vehicleId_taskName` ON `ignored_maintenance_rules` (`vehicleId`, `taskName`)",
            "CREATE TABLE IF NOT EXISTS `recall_campaign_states` (`vehicleId` INTEGER NOT NULL, `campaignNumber` TEXT NOT NULL, `state` TEXT NOT NULL, PRIMARY KEY(`vehicleId`, `campaignNumber`), FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_recall_campaign_states_vehicleId` ON `recall_campaign_states` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `lubelogger_pending_deletes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `lubeLoggerId` INTEGER NOT NULL, `lubeLoggerVehicleId` INTEGER NOT NULL, FOREIGN KEY(`lubeLoggerVehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_lubelogger_pending_deletes_lubeLoggerVehicleId` ON `lubelogger_pending_deletes` (`lubeLoggerVehicleId`)",
            "CREATE TABLE IF NOT EXISTS `torque_specs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `component` TEXT NOT NULL, `torqueNm` REAL, `torqueFtLbs` REAL, `notes` TEXT NOT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_torque_specs_vehicleId` ON `torque_specs` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `vehicle_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `category` TEXT NOT NULL, `lastUpdated` INTEGER NOT NULL, `lubeLoggerId` INTEGER DEFAULT NULL, `lubeLoggerSyncHash` TEXT DEFAULT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_vehicle_notes_vehicleId` ON `vehicle_notes` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `trip_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `startDate` INTEGER NOT NULL, `endDate` INTEGER NOT NULL, `startOdometer` REAL NOT NULL, `endOdometer` REAL NOT NULL, `calculatedDistance` REAL NOT NULL, `category` TEXT NOT NULL, `reimbursementRate` REAL NOT NULL, `tollExpense` REAL NOT NULL, `parkingExpense` REAL NOT NULL, `notes` TEXT NOT NULL, `isReimbursed` INTEGER NOT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_trip_records_vehicleId` ON `trip_records` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `custom_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `title` TEXT NOT NULL, `referenceNumber` TEXT, `expiration` INTEGER, `cost` REAL, `notes` TEXT, `imageUri` TEXT, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_custom_documents_vehicleId` ON `custom_documents` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS `supply_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `description` TEXT NOT NULL, `partNumber` TEXT NOT NULL, `supplier` TEXT NOT NULL, `quantity` REAL NOT NULL, `cost` REAL NOT NULL, `date` INTEGER NOT NULL, `notes` TEXT NOT NULL, `productUrl` TEXT NOT NULL DEFAULT '', `lubeLoggerId` INTEGER, `lubeLoggerSyncHash` TEXT, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_supply_records_vehicleId` ON `supply_records` (`vehicleId`)",
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '9f56b8a39725d310a484401b32b95cae')",
        )

        val V38_DATA = listOf(
            "INSERT INTO `vehicles` (`id`,`vin`,`make`,`model`,`trim`) VALUES (1,'','Honda','Civic','')",
            "INSERT INTO `maintenance_records` (`id`,`vehicleId`,`date`,`mileage`,`description`,`cost`,`category`,`receiptUri`) " +
                "VALUES (10,1,1000,2000,'Brakes',100.0,'BRAKES','3f1c.pdf')",
            "INSERT INTO `maintenance_records` (`id`,`vehicleId`,`date`,`mileage`,`description`,`cost`,`category`,`taskName`,`receiptUri`," +
                "`isDeferred`,`deferredMiles`,`deferredMonths`,`lubeLoggerId`,`lubeLoggerSyncHash`,`lubeLoggerRecordType`) " +
                "VALUES (11,1,2000,2237.5,'Oil change',49.99,'FLUIDS','Engine oil & filter','aa.jpg',1,500,6,77,'hash','SERVICE')",
            "INSERT INTO `maintenance_records` (`id`,`vehicleId`,`date`,`mileage`,`description`,`cost`,`category`,`receiptUri`) " +
                "VALUES (12,1,3000,2500,'Wipers',10.0,'OTHER','  ')",
        )
    }
}
