package com.fearmikey.garage.ui.settings

import android.content.Context
import android.content.ContextWrapper
import androidx.room.DatabaseConfiguration
import androidx.room.InvalidationTracker
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.fearmikey.garage.data.local.CloudBackupPreferencesManager
import com.fearmikey.garage.data.local.GarageDatabase
import com.fearmikey.garage.data.local.dao.ChargingDao
import com.fearmikey.garage.data.local.dao.CustomMaintenanceRuleDao
import com.fearmikey.garage.data.local.dao.FuelDao
import com.fearmikey.garage.data.local.dao.IgnoredMaintenanceRuleDao
import com.fearmikey.garage.data.local.dao.MaintenanceDao
import com.fearmikey.garage.data.local.dao.ModificationDao
import com.fearmikey.garage.data.local.dao.RecallCampaignStateDao
import com.fearmikey.garage.data.local.dao.VehicleDao
import com.fearmikey.garage.data.local.dao.VehiclePartsDao
import com.fearmikey.garage.data.local.dao.VehicleRegistrationDao
import com.fearmikey.garage.data.local.dao.VehicleSpecsDao
import com.fearmikey.garage.data.local.entity.ChargingRecord
import com.fearmikey.garage.data.local.entity.CustomMaintenanceRule
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.IgnoredMaintenanceRule
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.ModificationRecord
import com.fearmikey.garage.data.local.entity.RecallCampaignState
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.local.entity.VehiclePartsInfo
import com.fearmikey.garage.data.local.entity.VehicleRegistrationInsurance
import com.fearmikey.garage.data.local.entity.VehicleSpecs
import com.fearmikey.garage.data.remote.VinDecoderApi
import com.fearmikey.garage.data.remote.dto.VinDecodeResponse
import com.fearmikey.garage.data.repository.AutoBackupManager
import com.fearmikey.garage.data.repository.BackupRepository
import com.fearmikey.garage.data.repository.ImageStorageManager
import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.data.repository.VehicleRepository
import com.fearmikey.garage.data.repository.WebDavBackupRepository
import com.fearmikey.garage.notification.ReminderNotifier
import com.fearmikey.garage.obd.ObdConnectionManager
import com.fearmikey.garage.obd.ObdAdapterConfig
import com.fearmikey.garage.obd.ObdDevice
import com.fearmikey.garage.ui.util.AppCurrency
import com.fearmikey.garage.ui.util.UnitSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class TestContext : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun checkSelfPermission(permission: String): Int = 0
    }

    private open class FakePreferencesRepository : PreferencesRepository {
        val currencyCodeFlow = MutableStateFlow("USD")
        val maintenanceMileageWindowFlow = MutableStateFlow(500)
        val maintenanceDaysWindowFlow = MutableStateFlow(10)
        val themeTypeFlow = MutableStateFlow("system")
        val amoledDarkFlow = MutableStateFlow(false)
        val dynamicColorFlow = MutableStateFlow(true)
        val appPaletteFlow = MutableStateFlow("default")
        override val unitsType: Flow<String> = MutableStateFlow("metric")
        override val unitSystem: Flow<UnitSystem> = MutableStateFlow(UnitSystem.METRIC)
        override val currencyCode: Flow<String> = currencyCodeFlow
        override val appCurrency: Flow<AppCurrency> = MutableStateFlow(AppCurrency.USD)
        override val themeType: Flow<String> = themeTypeFlow
        override val amoledDark: Flow<Boolean> = amoledDarkFlow
        override val dynamicColor: Flow<Boolean> = dynamicColorFlow
        override val appPalette: Flow<String> = appPaletteFlow
        val vehicleThemingEnabledFlow = MutableStateFlow(true)
        override val vehicleThemingEnabled: Flow<Boolean> = vehicleThemingEnabledFlow
        override val onboardingCompleted: Flow<Boolean> = MutableStateFlow(true)
        override val defaultVehicleId: Flow<Long?> = MutableStateFlow(null)
        override val maintenanceMileageWindow: Flow<Int> = maintenanceMileageWindowFlow
        override val maintenanceDaysWindow: Flow<Int> = maintenanceDaysWindowFlow
        override val appOpenCount: Flow<Int> = MutableStateFlow(1)
        override val buyMeACoffeeDontAskAgain: Flow<Boolean> = MutableStateFlow(false)
        override val buyMeACoffeeNextPromptOpenCount: Flow<Int> = MutableStateFlow(2)
        val obdAdapterFlow = MutableStateFlow<ObdAdapterConfig?>(null)
        override val savedObdAdapter: Flow<ObdAdapterConfig?> = obdAdapterFlow

        override suspend fun setSavedObdAdapter(config: ObdAdapterConfig?) {
            obdAdapterFlow.value = config
        }

        override suspend fun setUnitsType(units: String) {}
        override suspend fun setCurrencyCode(currencyCode: String) {
            currencyCodeFlow.value = currencyCode
        }
        override suspend fun setThemeType(theme: String) {
            themeTypeFlow.value = theme
        }
        override suspend fun setAmoledDark(enabled: Boolean) {
            amoledDarkFlow.value = enabled
        }
        override suspend fun setDynamicColor(enabled: Boolean) {
            dynamicColorFlow.value = enabled
        }
        override suspend fun setAppPalette(palette: String) {
            appPaletteFlow.value = palette
        }
        override suspend fun setVehicleThemingEnabled(enabled: Boolean) {
            vehicleThemingEnabledFlow.value = enabled
        }
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setDefaultVehicleId(vehicleId: Long?) {}
        override suspend fun setMaintenanceMileageWindow(miles: Int) {
            maintenanceMileageWindowFlow.value = miles
        }
        override suspend fun setMaintenanceDaysWindow(days: Int) {
            maintenanceDaysWindowFlow.value = days
        }
        override suspend fun incrementAppOpenCount(): Int = 1
        override suspend fun setBuyMeACoffeeDontAskAgain(dontAskAgain: Boolean) {}
        override suspend fun setBuyMeACoffeeNextPromptOpenCount(openCount: Int) {}
    }

    private class FakeVehicleDao : VehicleDao {
        val vehiclesFlow = MutableStateFlow<List<Vehicle>>(emptyList())
        override fun getAllVehicles(): Flow<List<Vehicle>> = vehiclesFlow
        override fun getVehicleById(vehicleId: Long): Flow<Vehicle?> = MutableStateFlow(null)
        override suspend fun getVehicleByIdOnce(vehicleId: Long): Vehicle? = null
        override suspend fun upsert(vehicle: Vehicle): Long = 1L
        override suspend fun update(vehicle: Vehicle) {}
        override suspend fun delete(vehicle: Vehicle) {}
    }

    private class FakeVehicleSpecsDao : VehicleSpecsDao {
        override fun getByVehicleId(vehicleId: Long): Flow<VehicleSpecs?> = MutableStateFlow(null)
        override suspend fun getByVehicleIdOnce(vehicleId: Long): VehicleSpecs? = null
        override suspend fun upsert(specs: VehicleSpecs) {}
    }

    private class FakeVehiclePartsDao : VehiclePartsDao {
        override fun getByVehicleId(vehicleId: Long): Flow<VehiclePartsInfo?> = MutableStateFlow(null)
        override suspend fun upsert(info: VehiclePartsInfo) {}
    }

    private class FakeVehicleRegistrationDao : VehicleRegistrationDao {
        override fun getByVehicleId(vehicleId: Long) = MutableStateFlow(null)
        override suspend fun upsert(registrationInsurance: VehicleRegistrationInsurance) {}
        override suspend fun deleteByVehicleId(vehicleId: Long) {}
    }

    private class FakeVinDecoderApi : VinDecoderApi {
        override suspend fun decodeVin(vin: String, format: String): VinDecodeResponse = VinDecodeResponse(results = emptyList())
    }

    private class FakeIgnoredMaintenanceRuleDao : IgnoredMaintenanceRuleDao {
        override fun getIgnoredRulesForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<IgnoredMaintenanceRule>())
        override suspend fun ignoreRule(rule: IgnoredMaintenanceRule) {}
        override suspend fun unignoreRule(vehicleId: Long, taskName: String) {}
    }

    private class FakeRecallCampaignStateDao : RecallCampaignStateDao {
        override fun getStatesForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<RecallCampaignState>())
        override suspend fun saveState(state: RecallCampaignState) {}
    }

    private class TestCloudBackupPreferencesManager(context: Context) : CloudBackupPreferencesManager(context) {
        val enabledFlow = MutableStateFlow(false)
        val folderUriFlow = MutableStateFlow("")
        val timestampFlow = MutableStateFlow<Long?>(null)
        val errorFlow = MutableStateFlow<String?>(null)

        override val localBackupEnabled: Flow<Boolean> get() = enabledFlow
        override val localBackupFolderUri: Flow<String> get() = folderUriFlow
        override val lastLocalBackupTimestamp: Flow<Long?> get() = timestampFlow
        override val lastLocalBackupError: Flow<String?> get() = errorFlow

        override val cloudSyncEnabled: Flow<Boolean> get() = MutableStateFlow(false)
        override val webdavUrl: Flow<String> get() = MutableStateFlow("")
        override val webdavUsername: Flow<String> get() = MutableStateFlow("")
        override val lastSyncTimestamp: Flow<Long?> get() = MutableStateFlow(null)
        override val lastSyncError: Flow<String?> get() = MutableStateFlow(null)

        override fun getWebdavPassword(): String? = null

        override suspend fun setLocalBackupEnabled(enabled: Boolean) {
            enabledFlow.value = enabled
        }

        override suspend fun setLocalBackupFolderUri(uri: String) {
            folderUriFlow.value = uri
        }
    }

    /** In-memory stand-in: the real class needs the Android Keystore, which JVM tests lack. */
    private class TestLubeLoggerCredentialsManager(context: Context) :
        com.fearmikey.garage.data.remote.lubelogger.LubeLoggerCredentialsManager(context) {
        private var serverUrl: String? = null
        private var username: String? = null
        private var password: String? = null
        private var apiKey: String? = null
        private var unitSystem = "imperial"
        private var syncEnabled = true
        private val vehicleMappings = mutableMapOf<Long, Int>()

        override fun saveCredentials(serverUrl: String, username: String, password: String?, apiKey: String?, unitSystem: String, syncEnabled: Boolean) {
            this.serverUrl = serverUrl
            this.username = username
            this.password = password ?: this.password
            this.apiKey = apiKey
            this.unitSystem = unitSystem
            this.syncEnabled = syncEnabled
        }

        override fun isSyncEnabled() = syncEnabled
        override fun setSyncEnabled(enabled: Boolean) {
            this.syncEnabled = enabled
        }

        override fun getServerUrl() = serverUrl
        override fun getUsername() = username
        override fun getPassword() = password
        override fun getApiKey() = apiKey
        override fun getUnitSystem() = unitSystem
        override fun clearCredentials() {
            serverUrl = null; username = null; password = null; apiKey = null; unitSystem = "imperial"
            syncEnabled = true
            vehicleMappings.clear()
        }
        override fun getVehicleMapping(localVehicleId: Long) = vehicleMappings[localVehicleId]
        override fun saveVehicleMapping(localVehicleId: Long, lubeLoggerVehicleId: Int) {
            vehicleMappings[localVehicleId] = lubeLoggerVehicleId
        }
        private val snapshots = mutableMapOf<Long, com.fearmikey.garage.data.remote.lubelogger.VehicleSyncDetails>()
        override fun getVehicleDetailsSnapshot(localVehicleId: Long) = snapshots[localVehicleId]
        override fun saveVehicleDetailsSnapshot(localVehicleId: Long, details: com.fearmikey.garage.data.remote.lubelogger.VehicleSyncDetails) {
            snapshots[localVehicleId] = details
        }
        val status = MutableStateFlow<com.fearmikey.garage.data.remote.lubelogger.LubeLoggerSyncStatus>(
            com.fearmikey.garage.data.remote.lubelogger.LubeLoggerSyncStatus.NeverSynced,
        )
        override fun syncStatus() = status
        override fun markSyncStarted() { status.value = com.fearmikey.garage.data.remote.lubelogger.LubeLoggerSyncStatus.Syncing(null) }
        override fun markSyncSucceeded(at: Long) { status.value = com.fearmikey.garage.data.remote.lubelogger.LubeLoggerSyncStatus.Success(at) }
        override fun markSyncFailed(message: String, at: Long) { status.value = com.fearmikey.garage.data.remote.lubelogger.LubeLoggerSyncStatus.Failed(at, message, null) }
        override fun markSyncCancelled() = Unit
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `local backup preferences flow updates uiState`() = runTest {
        val context = TestContext()
        val prefsRepo = FakePreferencesRepository()
        val vehicleRepo = VehicleRepository(
            vehicleDao = FakeVehicleDao(),
            vehicleSpecsDao = FakeVehicleSpecsDao(),
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = FakeVinDecoderApi(),
        )

        val cloudPrefs = TestCloudBackupPreferencesManager(context)
        @Suppress("DEPRECATION")
        val dummyDb = object : GarageDatabase() {
            override fun vehicleDao(): VehicleDao = FakeVehicleDao()
            override fun maintenanceDao(): MaintenanceDao = object : MaintenanceDao {
                override fun getRecordsForVehicleByDate(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getRecordsForVehicleByMileage(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getLatestMileageForVehicle(vehicleId: Long) = MutableStateFlow(null)
                override suspend fun upsert(record: MaintenanceRecord) = 1L
                override suspend fun update(record: MaintenanceRecord) {}
                override suspend fun delete(record: MaintenanceRecord) {}
            }
            override fun vehicleSpecsDao(): VehicleSpecsDao = FakeVehicleSpecsDao()
            override fun fuelDao(): FuelDao = object : FuelDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<FuelRecord>())
                override suspend fun upsert(record: FuelRecord) = 1L
                override suspend fun update(record: FuelRecord) {}
                override suspend fun delete(record: FuelRecord) {}
            }
            override fun chargingDao(): ChargingDao = object : ChargingDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ChargingRecord>())
                override suspend fun upsert(record: ChargingRecord) = 1L
                override suspend fun update(record: ChargingRecord) {}
                override suspend fun delete(record: ChargingRecord) {}
            }
            override fun vehiclePartsDao(): VehiclePartsDao = FakeVehiclePartsDao()
            override fun customMaintenanceRuleDao(): CustomMaintenanceRuleDao = object : CustomMaintenanceRuleDao {
                override fun getForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<CustomMaintenanceRule>())
                override suspend fun upsert(rule: CustomMaintenanceRule) = 1L
                override suspend fun delete(rule: CustomMaintenanceRule) {}
            }
            override fun modificationDao(): ModificationDao = object : ModificationDao {
                override fun getModsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ModificationRecord>())
                override suspend fun getModById(id: Long) = null
                override suspend fun upsert(mod: ModificationRecord) = 1L
                override suspend fun update(mod: ModificationRecord) {}
                override suspend fun delete(mod: ModificationRecord) {}
            }
            override fun vehicleRegistrationDao(): VehicleRegistrationDao = FakeVehicleRegistrationDao()
            override fun ignoredMaintenanceRuleDao(): IgnoredMaintenanceRuleDao = FakeIgnoredMaintenanceRuleDao()
            override fun recallCampaignStateDao(): RecallCampaignStateDao = FakeRecallCampaignStateDao()
            override fun lubeLoggerPendingDeleteDao(): com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao = throw NotImplementedError()
            override fun knowledgeDao(): com.fearmikey.garage.data.local.dao.KnowledgeDao = throw NotImplementedError()
            override fun tripDao(): com.fearmikey.garage.data.local.dao.TripDao = throw NotImplementedError()
            override fun customDocumentDao(): com.fearmikey.garage.data.local.dao.CustomDocumentDao = throw NotImplementedError()
            override fun supplyDao(): com.fearmikey.garage.data.local.dao.SupplyDao = throw NotImplementedError()
            override fun customTaskDao(): com.fearmikey.garage.data.local.dao.CustomTaskDao = throw NotImplementedError()
            override fun recurringCostDao(): com.fearmikey.garage.data.local.dao.RecurringCostDao = throw NotImplementedError()
            override fun createOpenHelper(config: DatabaseConfiguration): SupportSQLiteOpenHelper {
                throw UnsupportedOperationException()
            }
            override fun createInvalidationTracker(): InvalidationTracker {
                return InvalidationTracker(this, emptyMap(), emptyMap(), "vehicles")
            }
            override fun clearAllTables() {}
        }

        val backupRepo = BackupRepository(context, dummyDb, ImageStorageManager(context), cloudPrefs)
        val webDavRepo = WebDavBackupRepository(context, backupRepo, cloudPrefs, okhttp3.OkHttpClient())
        val lubeLoggerCredsManager = TestLubeLoggerCredentialsManager(context)
        val autoBackupManager = AutoBackupManager(context, dummyDb, backupRepo, cloudPrefs, lubeLoggerCredsManager)
        val notifier = ReminderNotifier(context)

        val viewModel = SettingsViewModel(
            context = context,
            backupRepository = backupRepo,
            preferencesRepository = prefsRepo,
            vehicleRepository = vehicleRepo,
            webDavBackupRepository = webDavRepo,
            cloudBackupPreferencesManager = cloudPrefs,
            autoBackupManager = autoBackupManager,
            reminderNotifier = notifier,
            obdConnectionManager = ObdConnectionManager(context),
            lubeLoggerCredentialsManager = lubeLoggerCredsManager
        )

        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, viewModel.uiState.value.localBackupEnabled)
        assertEquals("", viewModel.uiState.value.localBackupFolderUri)

        cloudPrefs.enabledFlow.value = true
        cloudPrefs.folderUriFlow.value = "content://com.android.externalstorage.documents/tree/primary%3ABackups"
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.localBackupEnabled)
        assertEquals("content://com.android.externalstorage.documents/tree/primary%3ABackups", viewModel.uiState.value.localBackupFolderUri)
    }

    @Test
    fun `maintenance mileage window preference updates uiState and repository`() = runTest {
        val context = TestContext()
        val prefsRepo = FakePreferencesRepository()
        val vehicleRepo = VehicleRepository(
            vehicleDao = FakeVehicleDao(),
            vehicleSpecsDao = FakeVehicleSpecsDao(),
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = FakeVinDecoderApi(),
        )
        val cloudPrefs = TestCloudBackupPreferencesManager(context)
        @Suppress("DEPRECATION")
        val dummyDb = object : GarageDatabase() {
            override fun vehicleDao(): VehicleDao = FakeVehicleDao()
            override fun maintenanceDao(): MaintenanceDao = object : MaintenanceDao {
                override fun getRecordsForVehicleByDate(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getRecordsForVehicleByMileage(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getLatestMileageForVehicle(vehicleId: Long) = MutableStateFlow(null)
                override suspend fun upsert(record: MaintenanceRecord) = 1L
                override suspend fun update(record: MaintenanceRecord) {}
                override suspend fun delete(record: MaintenanceRecord) {}
            }
            override fun vehicleSpecsDao(): VehicleSpecsDao = FakeVehicleSpecsDao()
            override fun fuelDao(): FuelDao = object : FuelDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<FuelRecord>())
                override suspend fun upsert(record: FuelRecord) = 1L
                override suspend fun update(record: FuelRecord) {}
                override suspend fun delete(record: FuelRecord) {}
            }
            override fun chargingDao(): ChargingDao = object : ChargingDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ChargingRecord>())
                override suspend fun upsert(record: ChargingRecord) = 1L
                override suspend fun update(record: ChargingRecord) {}
                override suspend fun delete(record: ChargingRecord) {}
            }
            override fun vehiclePartsDao(): VehiclePartsDao = FakeVehiclePartsDao()
            override fun customMaintenanceRuleDao(): CustomMaintenanceRuleDao = object : CustomMaintenanceRuleDao {
                override fun getForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<CustomMaintenanceRule>())
                override suspend fun upsert(rule: CustomMaintenanceRule) = 1L
                override suspend fun delete(rule: CustomMaintenanceRule) {}
            }
            override fun modificationDao(): ModificationDao = object : ModificationDao {
                override fun getModsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ModificationRecord>())
                override suspend fun getModById(id: Long) = null
                override suspend fun upsert(mod: ModificationRecord) = 1L
                override suspend fun update(mod: ModificationRecord) {}
                override suspend fun delete(mod: ModificationRecord) {}
            }
            override fun vehicleRegistrationDao(): VehicleRegistrationDao = FakeVehicleRegistrationDao()
            override fun ignoredMaintenanceRuleDao(): IgnoredMaintenanceRuleDao = FakeIgnoredMaintenanceRuleDao()
            override fun recallCampaignStateDao(): RecallCampaignStateDao = FakeRecallCampaignStateDao()
            override fun lubeLoggerPendingDeleteDao(): com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao = throw NotImplementedError()
            override fun knowledgeDao(): com.fearmikey.garage.data.local.dao.KnowledgeDao = throw NotImplementedError()
            override fun tripDao(): com.fearmikey.garage.data.local.dao.TripDao = throw NotImplementedError()
            override fun customDocumentDao(): com.fearmikey.garage.data.local.dao.CustomDocumentDao = throw NotImplementedError()
            override fun supplyDao(): com.fearmikey.garage.data.local.dao.SupplyDao = throw NotImplementedError()
            override fun customTaskDao(): com.fearmikey.garage.data.local.dao.CustomTaskDao = throw NotImplementedError()
            override fun recurringCostDao(): com.fearmikey.garage.data.local.dao.RecurringCostDao = throw NotImplementedError()
            override fun createOpenHelper(config: DatabaseConfiguration): SupportSQLiteOpenHelper {
                throw UnsupportedOperationException()
            }
            override fun createInvalidationTracker(): InvalidationTracker {
                return InvalidationTracker(this, emptyMap(), emptyMap(), "vehicles")
            }
            override fun clearAllTables() {}
        }
        val backupRepo = BackupRepository(context, dummyDb, ImageStorageManager(context), cloudPrefs)
        val webDavRepo = WebDavBackupRepository(context, backupRepo, cloudPrefs, okhttp3.OkHttpClient())
        val lubeLoggerCredsManager = TestLubeLoggerCredentialsManager(context)
        val autoBackupManager = AutoBackupManager(context, dummyDb, backupRepo, cloudPrefs, lubeLoggerCredsManager)
        val notifier = ReminderNotifier(context)

        val viewModel = SettingsViewModel(
            context = context,
            backupRepository = backupRepo,
            preferencesRepository = prefsRepo,
            vehicleRepository = vehicleRepo,
            webDavBackupRepository = webDavRepo,
            cloudBackupPreferencesManager = cloudPrefs,
            autoBackupManager = autoBackupManager,
            reminderNotifier = notifier,
            obdConnectionManager = ObdConnectionManager(context),
            lubeLoggerCredentialsManager = lubeLoggerCredsManager
        )

        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(500, viewModel.uiState.value.maintenanceMileageWindow)
        assertEquals(10, viewModel.uiState.value.maintenanceDaysWindow)

        viewModel.setMaintenanceMileageWindow(250)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(250, prefsRepo.maintenanceMileageWindowFlow.value)
        assertEquals(250, viewModel.uiState.value.maintenanceMileageWindow)

        viewModel.setMaintenanceDaysWindow(14)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(14, prefsRepo.maintenanceDaysWindowFlow.value)
        assertEquals(14, viewModel.uiState.value.maintenanceDaysWindow)

        // OBD2 adapter preference: save then clear
        assertEquals(null, viewModel.uiState.value.savedObdAdapter)
        viewModel.setSavedObdAdapter(ObdDevice(name = "Veepeak VP11", address = "AA:BB:CC:DD:EE:FF").toConfig())
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals("AA:BB:CC:DD:EE:FF", viewModel.uiState.value.savedObdAdapter?.address)
        assertEquals("Veepeak VP11", viewModel.uiState.value.savedObdAdapter?.name)

        val wifi = ObdAdapterConfig.wifi("192.168.0.10", 35000)
        viewModel.setSavedObdAdapter(wifi)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(wifi, viewModel.uiState.value.savedObdAdapter)

        viewModel.clearSavedObdAdapter()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.savedObdAdapter)
    }

    @Test
    fun `document expiration preferences update uiState and repository`() = runTest {
        val context = TestContext()
        val prefsRepo = object : FakePreferencesRepository() {
            val docRemindersEnabledFlow = MutableStateFlow(true)
            val docDaysWindowFlow = MutableStateFlow(30)

            override val documentExpirationRemindersEnabled = docRemindersEnabledFlow
            override val documentExpirationDaysWindow = docDaysWindowFlow

            override suspend fun setDocumentExpirationRemindersEnabled(enabled: Boolean) {
                docRemindersEnabledFlow.value = enabled
            }

            override suspend fun setDocumentExpirationDaysWindow(days: Int) {
                docDaysWindowFlow.value = days
            }
        }
        val vehicleRepo = VehicleRepository(
            vehicleDao = FakeVehicleDao(),
            vehicleSpecsDao = FakeVehicleSpecsDao(),
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = FakeVinDecoderApi(),
        )
        val cloudPrefs = TestCloudBackupPreferencesManager(context)
        @Suppress("DEPRECATION")
        val dummyDb = object : GarageDatabase() {
            override fun vehicleDao(): VehicleDao = FakeVehicleDao()
            override fun maintenanceDao(): MaintenanceDao = object : MaintenanceDao {
                override fun getRecordsForVehicleByDate(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getRecordsForVehicleByMileage(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getLatestMileageForVehicle(vehicleId: Long) = MutableStateFlow(null)
                override suspend fun upsert(record: MaintenanceRecord) = 1L
                override suspend fun update(record: MaintenanceRecord) {}
                override suspend fun delete(record: MaintenanceRecord) {}
            }
            override fun vehicleSpecsDao(): VehicleSpecsDao = FakeVehicleSpecsDao()
            override fun fuelDao(): FuelDao = object : FuelDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<FuelRecord>())
                override suspend fun upsert(record: FuelRecord) = 1L
                override suspend fun update(record: FuelRecord) {}
                override suspend fun delete(record: FuelRecord) {}
            }
            override fun chargingDao(): ChargingDao = object : ChargingDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ChargingRecord>())
                override suspend fun upsert(record: ChargingRecord) = 1L
                override suspend fun update(record: ChargingRecord) {}
                override suspend fun delete(record: ChargingRecord) {}
            }
            override fun vehiclePartsDao(): VehiclePartsDao = FakeVehiclePartsDao()
            override fun customMaintenanceRuleDao(): CustomMaintenanceRuleDao = object : CustomMaintenanceRuleDao {
                override fun getForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<CustomMaintenanceRule>())
                override suspend fun upsert(rule: CustomMaintenanceRule) = 1L
                override suspend fun delete(rule: CustomMaintenanceRule) {}
            }
            override fun modificationDao(): ModificationDao = object : ModificationDao {
                override fun getModsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ModificationRecord>())
                override suspend fun getModById(id: Long) = null
                override suspend fun upsert(mod: ModificationRecord) = 1L
                override suspend fun update(mod: ModificationRecord) {}
                override suspend fun delete(mod: ModificationRecord) {}
            }
            override fun vehicleRegistrationDao(): VehicleRegistrationDao = FakeVehicleRegistrationDao()
            override fun ignoredMaintenanceRuleDao(): IgnoredMaintenanceRuleDao = FakeIgnoredMaintenanceRuleDao()
            override fun recallCampaignStateDao(): RecallCampaignStateDao = FakeRecallCampaignStateDao()
            override fun lubeLoggerPendingDeleteDao(): com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao = throw NotImplementedError()
            override fun knowledgeDao(): com.fearmikey.garage.data.local.dao.KnowledgeDao = throw NotImplementedError()
            override fun tripDao(): com.fearmikey.garage.data.local.dao.TripDao = throw NotImplementedError()
            override fun customDocumentDao(): com.fearmikey.garage.data.local.dao.CustomDocumentDao = throw NotImplementedError()
            override fun supplyDao(): com.fearmikey.garage.data.local.dao.SupplyDao = throw NotImplementedError()
            override fun customTaskDao(): com.fearmikey.garage.data.local.dao.CustomTaskDao = throw NotImplementedError()
            override fun recurringCostDao(): com.fearmikey.garage.data.local.dao.RecurringCostDao = throw NotImplementedError()
            override fun createOpenHelper(config: DatabaseConfiguration): SupportSQLiteOpenHelper {
                throw UnsupportedOperationException()
            }
            override fun createInvalidationTracker(): InvalidationTracker {
                return InvalidationTracker(this, emptyMap(), emptyMap(), "vehicles")
            }
            override fun clearAllTables() {}
        }
        val backupRepo = BackupRepository(context, dummyDb, ImageStorageManager(context), cloudPrefs)
        val webDavRepo = WebDavBackupRepository(context, backupRepo, cloudPrefs, okhttp3.OkHttpClient())
        val lubeLoggerCredsManager = TestLubeLoggerCredentialsManager(context)
        val autoBackupManager = AutoBackupManager(context, dummyDb, backupRepo, cloudPrefs, lubeLoggerCredsManager)
        val notifier = ReminderNotifier(context)

        val viewModel = SettingsViewModel(
            context = context,
            backupRepository = backupRepo,
            preferencesRepository = prefsRepo,
            vehicleRepository = vehicleRepo,
            webDavBackupRepository = webDavRepo,
            cloudBackupPreferencesManager = cloudPrefs,
            autoBackupManager = autoBackupManager,
            reminderNotifier = notifier,
            obdConnectionManager = ObdConnectionManager(context),
            lubeLoggerCredentialsManager = lubeLoggerCredsManager
        )

        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.documentExpirationRemindersEnabled)
        assertEquals(30, viewModel.uiState.value.documentExpirationDaysWindow)

        viewModel.setDocumentExpirationRemindersEnabled(false)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, prefsRepo.docRemindersEnabledFlow.value)
        assertEquals(false, viewModel.uiState.value.documentExpirationRemindersEnabled)

        viewModel.setDocumentExpirationDaysWindow(60)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(60, prefsRepo.docDaysWindowFlow.value)
        assertEquals(60, viewModel.uiState.value.documentExpirationDaysWindow)
    }

    @Test
    fun `theme and appearance settings update uiState and propagate to repository`() = runTest {
        val context = TestContext()
        val prefsRepo = FakePreferencesRepository()
        val vehicleRepo = VehicleRepository(
            vehicleDao = FakeVehicleDao(),
            vehicleSpecsDao = FakeVehicleSpecsDao(),
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = FakeVinDecoderApi(),
        )

        val cloudPrefs = TestCloudBackupPreferencesManager(context)
        @Suppress("DEPRECATION")
        val dummyDb = object : GarageDatabase() {
            override fun vehicleDao(): VehicleDao = FakeVehicleDao()
            override fun maintenanceDao(): MaintenanceDao = object : MaintenanceDao {
                override fun getRecordsForVehicleByDate(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getRecordsForVehicleByMileage(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getLatestMileageForVehicle(vehicleId: Long) = MutableStateFlow(null)
                override suspend fun upsert(record: MaintenanceRecord) = 1L
                override suspend fun update(record: MaintenanceRecord) {}
                override suspend fun delete(record: MaintenanceRecord) {}
            }
            override fun vehicleSpecsDao(): VehicleSpecsDao = FakeVehicleSpecsDao()
            override fun fuelDao(): FuelDao = object : FuelDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<FuelRecord>())
                override suspend fun upsert(record: FuelRecord) = 1L
                override suspend fun update(record: FuelRecord) {}
                override suspend fun delete(record: FuelRecord) {}
            }
            override fun chargingDao(): ChargingDao = object : ChargingDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ChargingRecord>())
                override suspend fun upsert(record: ChargingRecord) = 1L
                override suspend fun update(record: ChargingRecord) {}
                override suspend fun delete(record: ChargingRecord) {}
            }
            override fun vehiclePartsDao(): VehiclePartsDao = FakeVehiclePartsDao()
            override fun customMaintenanceRuleDao(): CustomMaintenanceRuleDao = object : CustomMaintenanceRuleDao {
                override fun getForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<CustomMaintenanceRule>())
                override suspend fun upsert(rule: CustomMaintenanceRule) = 1L
                override suspend fun delete(rule: CustomMaintenanceRule) {}
            }
            override fun modificationDao(): ModificationDao = object : ModificationDao {
                override fun getModsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ModificationRecord>())
                override suspend fun getModById(id: Long) = null
                override suspend fun upsert(mod: ModificationRecord) = 1L
                override suspend fun update(mod: ModificationRecord) {}
                override suspend fun delete(mod: ModificationRecord) {}
            }
            override fun vehicleRegistrationDao(): VehicleRegistrationDao = FakeVehicleRegistrationDao()
            override fun ignoredMaintenanceRuleDao(): IgnoredMaintenanceRuleDao = FakeIgnoredMaintenanceRuleDao()
            override fun recallCampaignStateDao(): RecallCampaignStateDao = FakeRecallCampaignStateDao()
            override fun lubeLoggerPendingDeleteDao(): com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao = throw NotImplementedError()
            override fun knowledgeDao(): com.fearmikey.garage.data.local.dao.KnowledgeDao = throw NotImplementedError()
            override fun tripDao(): com.fearmikey.garage.data.local.dao.TripDao = throw NotImplementedError()
            override fun customDocumentDao(): com.fearmikey.garage.data.local.dao.CustomDocumentDao = throw NotImplementedError()
            override fun supplyDao(): com.fearmikey.garage.data.local.dao.SupplyDao = throw NotImplementedError()
            override fun customTaskDao(): com.fearmikey.garage.data.local.dao.CustomTaskDao = throw NotImplementedError()
            override fun recurringCostDao(): com.fearmikey.garage.data.local.dao.RecurringCostDao = throw NotImplementedError()
            override fun createOpenHelper(config: DatabaseConfiguration): SupportSQLiteOpenHelper {
                throw UnsupportedOperationException()
            }
            override fun createInvalidationTracker(): InvalidationTracker {
                return InvalidationTracker(this, emptyMap(), emptyMap(), "vehicles")
            }
            override fun clearAllTables() {}
        }

        val backupRepo = BackupRepository(context, dummyDb, ImageStorageManager(context), cloudPrefs)
        val webDavRepo = WebDavBackupRepository(context, backupRepo, cloudPrefs, okhttp3.OkHttpClient())
        val lubeLoggerCredsManager = TestLubeLoggerCredentialsManager(context)
        val autoBackupManager = AutoBackupManager(context, dummyDb, backupRepo, cloudPrefs, lubeLoggerCredsManager)
        val notifier = ReminderNotifier(context)

        val viewModel = SettingsViewModel(
            context = context,
            backupRepository = backupRepo,
            preferencesRepository = prefsRepo,
            vehicleRepository = vehicleRepo,
            webDavBackupRepository = webDavRepo,
            cloudBackupPreferencesManager = cloudPrefs,
            autoBackupManager = autoBackupManager,
            reminderNotifier = notifier,
            obdConnectionManager = ObdConnectionManager(context),
            lubeLoggerCredentialsManager = lubeLoggerCredsManager
        )

        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("system", viewModel.uiState.value.theme)
        assertEquals(false, viewModel.uiState.value.amoledDark)
        assertEquals(true, viewModel.uiState.value.dynamicColor)
        assertEquals("default", viewModel.uiState.value.appPalette)

        viewModel.setTheme("dark")
        viewModel.setAmoledDark(true)
        viewModel.setDynamicColor(false)
        viewModel.setAppPalette("racing_green")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("dark", prefsRepo.themeTypeFlow.value)
        assertEquals(true, prefsRepo.amoledDarkFlow.value)
        assertEquals(false, prefsRepo.dynamicColorFlow.value)
        assertEquals("racing_green", prefsRepo.appPaletteFlow.value)

        assertEquals("dark", viewModel.uiState.value.theme)
        assertEquals(true, viewModel.uiState.value.amoledDark)
        assertEquals(false, viewModel.uiState.value.dynamicColor)
        assertEquals("racing_green", viewModel.uiState.value.appPalette)
        assertEquals(true, viewModel.uiState.value.vehicleThemingEnabled)

        viewModel.setVehicleThemingEnabled(false)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, prefsRepo.vehicleThemingEnabledFlow.value)
        assertEquals(false, viewModel.uiState.value.vehicleThemingEnabled)
    }

    @Test
    fun `lubeLogger sync toggle enables and disables sync setting`() = runTest {
        val context = TestContext()
        val prefsRepo = FakePreferencesRepository()
        val vehicleRepo = VehicleRepository(
            vehicleDao = FakeVehicleDao(),
            vehicleSpecsDao = FakeVehicleSpecsDao(),
            vehiclePartsDao = FakeVehiclePartsDao(),
            vehicleRegistrationDao = FakeVehicleRegistrationDao(),
            vinDecoderApi = FakeVinDecoderApi(),
        )

        val cloudPrefs = TestCloudBackupPreferencesManager(context)
        @Suppress("DEPRECATION")
        val dummyDb = object : GarageDatabase() {
            override fun vehicleDao(): VehicleDao = FakeVehicleDao()
            override fun maintenanceDao(): MaintenanceDao = object : MaintenanceDao {
                override fun getRecordsForVehicleByDate(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getRecordsForVehicleByMileage(vehicleId: Long) = MutableStateFlow(emptyList<MaintenanceRecord>())
                override fun getLatestMileageForVehicle(vehicleId: Long) = MutableStateFlow(null)
                override suspend fun upsert(record: MaintenanceRecord) = 1L
                override suspend fun update(record: MaintenanceRecord) {}
                override suspend fun delete(record: MaintenanceRecord) {}
            }
            override fun vehicleSpecsDao(): VehicleSpecsDao = FakeVehicleSpecsDao()
            override fun fuelDao(): FuelDao = object : FuelDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<FuelRecord>())
                override suspend fun upsert(record: FuelRecord) = 1L
                override suspend fun update(record: FuelRecord) {}
                override suspend fun delete(record: FuelRecord) {}
            }
            override fun chargingDao(): ChargingDao = object : ChargingDao {
                override fun getRecordsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ChargingRecord>())
                override suspend fun upsert(record: ChargingRecord) = 1L
                override suspend fun update(record: ChargingRecord) {}
                override suspend fun delete(record: ChargingRecord) {}
            }
            override fun vehiclePartsDao(): VehiclePartsDao = FakeVehiclePartsDao()
            override fun customMaintenanceRuleDao(): CustomMaintenanceRuleDao = object : CustomMaintenanceRuleDao {
                override fun getForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<CustomMaintenanceRule>())
                override suspend fun upsert(rule: CustomMaintenanceRule) = 1L
                override suspend fun delete(rule: CustomMaintenanceRule) {}
            }
            override fun modificationDao(): ModificationDao = object : ModificationDao {
                override fun getModsForVehicle(vehicleId: Long) = MutableStateFlow(emptyList<ModificationRecord>())
                override suspend fun getModById(id: Long) = null
                override suspend fun upsert(mod: ModificationRecord) = 1L
                override suspend fun update(mod: ModificationRecord) {}
                override suspend fun delete(mod: ModificationRecord) {}
            }
            override fun vehicleRegistrationDao(): VehicleRegistrationDao = FakeVehicleRegistrationDao()
            override fun ignoredMaintenanceRuleDao(): IgnoredMaintenanceRuleDao = FakeIgnoredMaintenanceRuleDao()
            override fun recallCampaignStateDao(): RecallCampaignStateDao = FakeRecallCampaignStateDao()
            override fun lubeLoggerPendingDeleteDao(): com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao = throw NotImplementedError()
            override fun knowledgeDao(): com.fearmikey.garage.data.local.dao.KnowledgeDao = throw NotImplementedError()
            override fun tripDao(): com.fearmikey.garage.data.local.dao.TripDao = throw NotImplementedError()
            override fun customDocumentDao(): com.fearmikey.garage.data.local.dao.CustomDocumentDao = throw NotImplementedError()
            override fun supplyDao(): com.fearmikey.garage.data.local.dao.SupplyDao = throw NotImplementedError()
            override fun customTaskDao(): com.fearmikey.garage.data.local.dao.CustomTaskDao = throw NotImplementedError()
            override fun recurringCostDao(): com.fearmikey.garage.data.local.dao.RecurringCostDao = throw NotImplementedError()
            override fun createOpenHelper(config: DatabaseConfiguration): SupportSQLiteOpenHelper {
                throw UnsupportedOperationException()
            }
            override fun createInvalidationTracker(): InvalidationTracker {
                return InvalidationTracker(this, emptyMap(), emptyMap(), "vehicles")
            }
            override fun clearAllTables() {}
        }

        val backupRepo = BackupRepository(context, dummyDb, ImageStorageManager(context), cloudPrefs)
        val webDavRepo = WebDavBackupRepository(context, backupRepo, cloudPrefs, okhttp3.OkHttpClient())
        val lubeLoggerCredsManager = TestLubeLoggerCredentialsManager(context)
        val autoBackupManager = AutoBackupManager(context, dummyDb, backupRepo, cloudPrefs, lubeLoggerCredsManager)
        val notifier = ReminderNotifier(context)

        val viewModel = SettingsViewModel(
            context = context,
            backupRepository = backupRepo,
            preferencesRepository = prefsRepo,
            vehicleRepository = vehicleRepo,
            webDavBackupRepository = webDavRepo,
            cloudBackupPreferencesManager = cloudPrefs,
            autoBackupManager = autoBackupManager,
            reminderNotifier = notifier,
            obdConnectionManager = ObdConnectionManager(context),
            lubeLoggerCredentialsManager = lubeLoggerCredsManager
        )

        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.lubeLoggerSyncEnabled)

        viewModel.setLubeLoggerCredentials("https://ll.example.com", "user", "pass", null, "metric", syncEnabled = false)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, lubeLoggerCredsManager.isSyncEnabled())
        assertEquals(false, viewModel.uiState.value.lubeLoggerSyncEnabled)

        viewModel.setLubeLoggerSyncEnabled(true)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(true, lubeLoggerCredsManager.isSyncEnabled())
        assertEquals(true, viewModel.uiState.value.lubeLoggerSyncEnabled)
    }
}
