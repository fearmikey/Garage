package com.fearmikey.garage.di

import android.content.Context
import androidx.room.Room
import com.fearmikey.garage.data.local.ALL_MANUAL_MIGRATIONS
import com.fearmikey.garage.data.local.GARAGE_DATABASE_NAME
import com.fearmikey.garage.data.local.GarageDatabase
import com.fearmikey.garage.data.local.SyncDatabaseCallback
import com.fearmikey.garage.data.local.dao.ChargingDao
import com.fearmikey.garage.data.local.dao.CustomDocumentDao
import com.fearmikey.garage.data.local.dao.CustomMaintenanceRuleDao
import com.fearmikey.garage.data.local.dao.FuelDao
import com.fearmikey.garage.data.local.dao.IgnoredMaintenanceRuleDao
import com.fearmikey.garage.data.local.dao.MaintenanceDao
import com.fearmikey.garage.data.local.dao.ModificationDao
import com.fearmikey.garage.data.local.dao.RecallCampaignStateDao
import com.fearmikey.garage.data.local.dao.KnowledgeDao
import com.fearmikey.garage.data.local.dao.TripDao
import com.fearmikey.garage.data.local.dao.VehicleDao
import com.fearmikey.garage.data.local.dao.VehiclePartsDao
import com.fearmikey.garage.data.local.dao.VehicleRegistrationDao
import com.fearmikey.garage.data.local.dao.VehicleSpecsDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideGarageDatabase(@ApplicationContext context: Context): GarageDatabase =
        Room.databaseBuilder(context, GarageDatabase::class.java, GARAGE_DATABASE_NAME)
            .addMigrations(*ALL_MANUAL_MIGRATIONS)
            .addCallback(SyncDatabaseCallback)
            .build()

    @Provides
    fun provideVehicleDao(database: GarageDatabase): VehicleDao = database.vehicleDao()

    @Provides
    fun provideMaintenanceDao(database: GarageDatabase): MaintenanceDao = database.maintenanceDao()

    @Provides
    fun provideVehicleSpecsDao(database: GarageDatabase): VehicleSpecsDao = database.vehicleSpecsDao()

    @Provides
    fun provideFuelDao(database: GarageDatabase): FuelDao = database.fuelDao()

    @Provides
    fun provideChargingDao(database: GarageDatabase): ChargingDao = database.chargingDao()

    @Provides
    fun provideVehiclePartsDao(database: GarageDatabase): VehiclePartsDao = database.vehiclePartsDao()

    @Provides
    fun provideCustomMaintenanceRuleDao(database: GarageDatabase): CustomMaintenanceRuleDao =
        database.customMaintenanceRuleDao()

    @Provides
    fun provideModificationDao(database: GarageDatabase): ModificationDao =
        database.modificationDao()

    @Provides
    fun provideVehicleRegistrationDao(database: GarageDatabase): VehicleRegistrationDao =
        database.vehicleRegistrationDao()

    @Provides
    fun provideIgnoredMaintenanceRuleDao(database: GarageDatabase): IgnoredMaintenanceRuleDao =
        database.ignoredMaintenanceRuleDao()

    @Provides
    fun provideRecallCampaignStateDao(database: GarageDatabase): RecallCampaignStateDao =
        database.recallCampaignStateDao()

    @Provides
    fun provideTripDao(database: GarageDatabase): TripDao =
        database.tripDao()

    @Provides
    fun provideKnowledgeDao(database: GarageDatabase): KnowledgeDao =
        database.knowledgeDao()

    @Provides
    fun provideCustomDocumentDao(database: GarageDatabase): CustomDocumentDao =
        database.customDocumentDao()

    @Provides
    fun provideSupplyDao(database: GarageDatabase): com.fearmikey.garage.data.local.dao.SupplyDao =
        database.supplyDao()

    @Provides
    fun provideCustomTaskDao(database: GarageDatabase): com.fearmikey.garage.data.local.dao.CustomTaskDao =
        database.customTaskDao()

    @Provides
    fun provideRecurringCostDao(database: GarageDatabase): com.fearmikey.garage.data.local.dao.RecurringCostDao =
        database.recurringCostDao()

    @Provides
    fun provideLubeLoggerPendingDeleteDao(database: GarageDatabase): com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao =
        database.lubeLoggerPendingDeleteDao()
}
