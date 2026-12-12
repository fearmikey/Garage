package com.fearmikey.garage.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteTable
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import com.fearmikey.garage.data.local.dao.ChargingDao
import com.fearmikey.garage.data.local.dao.CustomDocumentDao
import com.fearmikey.garage.data.local.dao.CustomMaintenanceRuleDao
import com.fearmikey.garage.data.local.dao.CustomTaskDao
import com.fearmikey.garage.data.local.dao.FuelDao
import com.fearmikey.garage.data.local.dao.IgnoredMaintenanceRuleDao
import com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao
import com.fearmikey.garage.data.local.dao.MaintenanceDao
import com.fearmikey.garage.data.local.dao.ModificationDao
import com.fearmikey.garage.data.local.dao.RecallCampaignStateDao
import com.fearmikey.garage.data.local.dao.RecurringCostDao
import com.fearmikey.garage.data.local.dao.SupplyDao
import com.fearmikey.garage.data.local.dao.TripDao
import com.fearmikey.garage.data.local.dao.KnowledgeDao
import com.fearmikey.garage.data.local.dao.VehicleDao
import com.fearmikey.garage.data.local.dao.VehiclePartsDao
import com.fearmikey.garage.data.local.dao.VehicleRegistrationDao
import com.fearmikey.garage.data.local.dao.VehicleSpecsDao
import com.fearmikey.garage.data.local.entity.ChargingRecord
import com.fearmikey.garage.data.local.entity.CustomDocument
import com.fearmikey.garage.data.local.entity.CustomMaintenanceRule
import com.fearmikey.garage.data.local.entity.CustomTask
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.IgnoredMaintenanceRule
import com.fearmikey.garage.data.local.entity.LubeLoggerPendingDelete
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.ModificationRecord
import com.fearmikey.garage.data.local.entity.RecallCampaignState
import com.fearmikey.garage.data.local.entity.RecurringCost
import com.fearmikey.garage.data.local.entity.SupplyRecord
import com.fearmikey.garage.data.local.entity.TorqueSpec
import com.fearmikey.garage.data.local.entity.TripRecord
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.local.entity.VehicleNote
import com.fearmikey.garage.data.local.entity.VehiclePartsInfo
import com.fearmikey.garage.data.local.entity.VehicleRegistrationInsurance
import com.fearmikey.garage.data.local.entity.VehicleSpecs

/** The filename used on disk; referenced by BackupRepository during export/import. */
const val GARAGE_DATABASE_NAME = "garage.db"

/**
 * The current Room schema version, kept as a standalone constant so it can be
 * compared against a backup's on-disk schema version before restoring it.
 */
const val GARAGE_DATABASE_VERSION = 45

@DeleteTable.Entries(value = [DeleteTable(tableName = "reminders")])
class DeleteRemindersTableSpec : AutoMigrationSpec

@Database(
    entities = [
        Vehicle::class, MaintenanceRecord::class, VehicleSpecs::class, FuelRecord::class,
        VehiclePartsInfo::class, CustomMaintenanceRule::class, ModificationRecord::class, VehicleRegistrationInsurance::class,
        ChargingRecord::class, IgnoredMaintenanceRule::class, RecallCampaignState::class, LubeLoggerPendingDelete::class,
        TorqueSpec::class, VehicleNote::class, TripRecord::class, CustomDocument::class,
        SupplyRecord::class, CustomTask::class, RecurringCost::class,
    ],
    version = GARAGE_DATABASE_VERSION,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
        // Additive: receiptUri added to maintenance_records table.
        AutoMigration(from = 11, to = 12),
        // Removed reminders table.
        AutoMigration(from = 12, to = 13, spec = DeleteRemindersTableSpec::class),
        // Additive: productUrl added to modification_records table.
        AutoMigration(from = 13, to = 14),
        // Additive: imageUri2, imageOffsetY2, imageUri3, imageOffsetY3 added to vehicles table.
        AutoMigration(from = 14, to = 15),
        // Additive: imageUri2..6 added to modification_records table.
        AutoMigration(from = 15, to = 16),
        // Additive: isDeferred, deferredMiles, deferredMonths added to maintenance_records table.
        AutoMigration(from = 16, to = 17),
        // Additive: charging_records table added, fuelTypeSecondary and electrificationLevel added to vehicle_specs table.
        AutoMigration(from = 17, to = 18),
        // Additive: emissions, inspection sticker, toll pass/parking, and driver's license fields added to vehicle_registration_insurance table.
        AutoMigration(from = 18, to = 19),
        // Additive: ignored_maintenance_rules table added for ignoring maintenance suggestions per vehicle.
        AutoMigration(from = 19, to = 20),
        // Additive: purchasedNew and initialMileage added to vehicles table.
        AutoMigration(from = 20, to = 21),
        // Additive: recall_campaign_states table added
        AutoMigration(from = 21, to = 22),
        // Additive: engineAirFilterPartNumber and cabinAirFilterPartNumber added to vehicle_parts_info table
        AutoMigration(from = 22, to = 23),
        // Additive: lubeLoggerId added to fuel_records and maintenance_records tables
        AutoMigration(from = 23, to = 24),
        // Additive: LubeLogger sync hashes, LubeLoggerPendingDelete table, new lubeLoggerId fields
        AutoMigration(from = 24, to = 25),
        // Additive: themeColor added to vehicles table
        AutoMigration(from = 25, to = 26),
        // Additive: torque_specs and vehicle_notes tables added
        AutoMigration(from = 26, to = 27),
        // Additive: trip_records table added
        AutoMigration(from = 27, to = 28),
        // Additive: vehicleType added to vehicles table (car vs. motorcycle)
        AutoMigration(from = 28, to = 29),
        // Additive: hiddenTabs added to vehicles table (per-vehicle tab visibility)
        AutoMigration(from = 29, to = 30),
        // Additive: registrationImageUri2 (back side / second page) added to vehicle_registration_insurance table
        AutoMigration(from = 30, to = 31),
        // Additive: purchase fields on vehicle_registration_insurance, custom_documents table.
        // Data: re-files OTHER maintenance records/custom rules into the new finer categories.
        AutoMigration(from = 31, to = 32, spec = MaintenanceCategorySplitSpec::class),
        // Additive: customSpecs (user-defined spec rows, JSON) added to vehicle_specs table.
        AutoMigration(from = 32, to = 33),
        // Type change: mileage/odometer columns INTEGER -> REAL (fractional canonical miles) so
        // kilometre input round-trips exactly. Room recreates the affected tables and copies data.
        AutoMigration(from = 33, to = 34),
        // Additive: fuelGrade (preset grade name or custom text) added to fuel_records table.
        AutoMigration(from = 34, to = 35),
        // Additive: supply_records table (Parts & Supplies tab, synced with LubeLogger Supplies).
        AutoMigration(from = 35, to = 36),
        // Additive: lubeLoggerId and lubeLoggerSyncHash added to vehicle_notes (LubeLogger Notes sync).
        AutoMigration(from = 36, to = 37),
        // Additive: productUrl added to supply_records (synced with LubeLogger supply links).
        AutoMigration(from = 37, to = 38),
        // 38 -> 39 is manual (MIGRATION_38_39 in Migrations.kt): maintenance_records.receiptUri
        // becomes the attachments list. Builders must add ALL_MANUAL_MIGRATIONS.
        // 39 -> 40 is manual (MIGRATION_39_40): uuid/updatedAt + sync triggers (SyncSchema).
        // 40 -> 41 is manual (MIGRATION_40_41): maintenance_records.notes (Markdown, default '').
        // 41 -> 42 is manual (MIGRATION_41_42): custom_tasks table (issue #75) + its sync triggers.
        // 42 -> 43 is manual (MIGRATION_42_43): recurring_costs table (issue #79) + its sync triggers.
        // 43 -> 44 is manual (MIGRATION_43_44): data only, one-time re-file of OTHER records by description.
        // 44 -> 45 is manual (MIGRATION_44_45): fuel_records.missedFuelUp (missed fill-up flag).
    ],
)
@TypeConverters(Converters::class)
abstract class GarageDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun maintenanceDao(): MaintenanceDao
    abstract fun vehicleSpecsDao(): VehicleSpecsDao
    abstract fun fuelDao(): FuelDao
    abstract fun chargingDao(): ChargingDao
    abstract fun vehiclePartsDao(): VehiclePartsDao
    abstract fun customMaintenanceRuleDao(): CustomMaintenanceRuleDao
    abstract fun modificationDao(): ModificationDao
    abstract fun vehicleRegistrationDao(): VehicleRegistrationDao
    abstract fun ignoredMaintenanceRuleDao(): IgnoredMaintenanceRuleDao
    abstract fun recallCampaignStateDao(): RecallCampaignStateDao
    abstract fun lubeLoggerPendingDeleteDao(): LubeLoggerPendingDeleteDao
    abstract fun knowledgeDao(): KnowledgeDao
    abstract fun tripDao(): TripDao
    abstract fun customDocumentDao(): CustomDocumentDao
    abstract fun supplyDao(): SupplyDao
    abstract fun customTaskDao(): CustomTaskDao
    abstract fun recurringCostDao(): RecurringCostDao
}
