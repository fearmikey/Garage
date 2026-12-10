package com.fearmikey.garage.ui.cost

import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import com.fearmikey.garage.data.local.dao.ChargingDao
import com.fearmikey.garage.data.local.dao.FuelDao
import com.fearmikey.garage.data.local.dao.MaintenanceDao
import com.fearmikey.garage.data.local.dao.ModificationDao
import com.fearmikey.garage.data.local.dao.RecurringCostDao
import com.fearmikey.garage.data.local.entity.RecurringCost
import com.fearmikey.garage.data.local.entity.RecurringCostCategory
import com.fearmikey.garage.data.local.entity.RecurringCostInterval
import com.fearmikey.garage.data.repository.RecurringCostRepository
import com.fearmikey.garage.data.local.dao.VehicleRegistrationDao
import com.fearmikey.garage.data.local.entity.VehicleRegistrationInsurance
import com.fearmikey.garage.data.repository.VehicleRepository
import com.fearmikey.garage.data.local.entity.ChargingRecord
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.ModificationCategory
import com.fearmikey.garage.data.local.entity.ModificationRecord
import com.fearmikey.garage.data.repository.ChargingRepository
import com.fearmikey.garage.data.repository.FuelRepository
import com.fearmikey.garage.data.repository.ImageStorageManager
import com.fearmikey.garage.data.repository.MaintenanceRepository
import com.fearmikey.garage.data.repository.ModificationRepository
import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.ui.util.AppCurrency
import com.fearmikey.garage.ui.util.UnitSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
class CostOfOwnershipViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeImageStorageManager : ImageStorageManager(ContextWrapper(null)) {
        override fun imageFile(filename: String): File = File(filename)
    }

    private class FakeMaintenanceDao : MaintenanceDao {
        val recordsFlow = MutableStateFlow<List<MaintenanceRecord>>(emptyList())
        override fun getRecordsForVehicleByDate(vehicleId: Long): Flow<List<MaintenanceRecord>> = recordsFlow
        override fun getRecordsForVehicleByMileage(vehicleId: Long): Flow<List<MaintenanceRecord>> = recordsFlow
        override fun getLatestMileageForVehicle(vehicleId: Long): Flow<Double?> = MutableStateFlow(null)
        override suspend fun upsert(record: MaintenanceRecord): Long = 1L
        override suspend fun update(record: MaintenanceRecord) {}
        override suspend fun delete(record: MaintenanceRecord) {}
    }

    private class FakeFuelDao : FuelDao {
        val recordsFlow = MutableStateFlow<List<FuelRecord>>(emptyList())
        override fun getRecordsForVehicle(vehicleId: Long): Flow<List<FuelRecord>> = recordsFlow
        override suspend fun upsert(record: FuelRecord): Long = 1L
        override suspend fun update(record: FuelRecord) {}
        override suspend fun delete(record: FuelRecord) {}
    }

    private class FakeChargingDao : ChargingDao {
        val recordsFlow = MutableStateFlow<List<ChargingRecord>>(emptyList())
        override fun getRecordsForVehicle(vehicleId: Long): Flow<List<ChargingRecord>> = recordsFlow
        override suspend fun upsert(record: ChargingRecord): Long = 1L
        override suspend fun update(record: ChargingRecord) {}
        override suspend fun delete(record: ChargingRecord) {}
    }

    private class FakeModificationDao : ModificationDao {
        val recordsFlow = MutableStateFlow<List<ModificationRecord>>(emptyList())
        override fun getModsForVehicle(vehicleId: Long): Flow<List<ModificationRecord>> = recordsFlow
        override suspend fun getModById(id: Long): ModificationRecord? = recordsFlow.value.find { it.id == id }
        override suspend fun upsert(mod: ModificationRecord): Long = 1L
        override suspend fun update(mod: ModificationRecord) {}
        override suspend fun delete(mod: ModificationRecord) {}
    }

    private class FakePreferencesRepository : PreferencesRepository {
        val includeModsFlow = MutableStateFlow(false)
        val includePurchaseFlow = MutableStateFlow(false)
        override val includePurchaseInCost: Flow<Boolean> = includePurchaseFlow
        override suspend fun setIncludePurchaseInCost(include: Boolean) {
            includePurchaseFlow.value = include
        }
        override val unitsType: Flow<String> = MutableStateFlow("imperial")
        override val unitSystem: Flow<UnitSystem> = MutableStateFlow(UnitSystem.IMPERIAL)
        override val currencyCode: Flow<String> = MutableStateFlow("USD")
        override val appCurrency: Flow<AppCurrency> = MutableStateFlow(AppCurrency.USD)
        override val themeType: Flow<String> = MutableStateFlow("system")
        override val onboardingCompleted: Flow<Boolean> = MutableStateFlow(true)
        override val defaultVehicleId: Flow<Long?> = MutableStateFlow(null)
        override val maintenanceMileageWindow: Flow<Int> = MutableStateFlow(500)
        override val maintenanceDaysWindow: Flow<Int> = MutableStateFlow(10)
        override val includeModsInCost: Flow<Boolean> = includeModsFlow
        override val affiliateLinksEnabled: Flow<Boolean> = MutableStateFlow(true)
        override val appOpenCount: Flow<Int> = MutableStateFlow(1)
        override val buyMeACoffeeNextPromptOpenCount: Flow<Int> = MutableStateFlow(10)
        override val buyMeACoffeeDontAskAgain: Flow<Boolean> = MutableStateFlow(false)

        override suspend fun setUnitsType(units: String) {}
        override suspend fun setCurrencyCode(currencyCode: String) {}
        override suspend fun setThemeType(theme: String) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setDefaultVehicleId(vehicleId: Long?) {}
        override suspend fun setMaintenanceMileageWindow(miles: Int) {}
        override suspend fun setMaintenanceDaysWindow(days: Int) {}
        override suspend fun setIncludeModsInCost(includeMods: Boolean) {
            includeModsFlow.value = includeMods
        }
        override suspend fun setAffiliateLinksEnabled(enabled: Boolean) {}
        override suspend fun incrementAppOpenCount(): Int = 1
        override suspend fun setBuyMeACoffeeNextPromptOpenCount(openCount: Int) {}
        override suspend fun setBuyMeACoffeeDontAskAgain(dontAskAgain: Boolean) {}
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
    fun `uiState calculates totals correctly for ALL_TIME without mods`() = runTest {
        val vehicleId = 1L
        val savedStateHandle = SavedStateHandle(mapOf("vehicleId" to vehicleId))

        val maintDao = FakeMaintenanceDao()
        val fuelDao = FakeFuelDao()
        val chargingDao = FakeChargingDao()
        val modDao = FakeModificationDao()
        val imageStorageManager = FakeImageStorageManager()

        val maintenanceRepo = MaintenanceRepository(maintDao)
        val fuelRepo = FuelRepository(fuelDao)
        val chargingRepo = ChargingRepository(chargingDao)
        val modRepo = ModificationRepository(modDao, imageStorageManager)
        val prefsRepo = FakePreferencesRepository()

        val now = System.currentTimeMillis()

        maintDao.recordsFlow.value = listOf(
            MaintenanceRecord(
                id = 1,
                vehicleId = vehicleId,
                date = now,
                mileage = 10000.0,
                description = "Oil Change",
                cost = 100.00,
                category = MaintenanceCategory.FLUIDS,
            ),
            MaintenanceRecord(
                id = 2,
                vehicleId = vehicleId,
                date = now,
                mileage = 12000.0,
                description = "New Tires",
                cost = 200.00,
                category = MaintenanceCategory.TIRES,
            ),
        )

        fuelDao.recordsFlow.value = listOf(
            FuelRecord(
                id = 1,
                vehicleId = vehicleId,
                date = now,
                mileage = 15000.0,
                gallons = 15.0,
                totalCost = 50.00,
                pricePerGallon = 3.333,
            ),
        )

        val viewModel = CostOfOwnershipViewModel(
            savedStateHandle = savedStateHandle,
            maintenanceRepository = maintenanceRepo,
            fuelRepository = fuelRepo,
            chargingRepository = chargingRepo,
            modificationRepository = modRepo,
            preferencesRepository = prefsRepo,
        )

        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value

        assertEquals(350.00, state.totalCost, 0.001)
        assertEquals(300.00, state.maintenanceCost, 0.001)
        assertEquals(50.00, state.fuelCost, 0.001)
        assertEquals(2, state.maintenanceRecordCount)
        assertEquals(1, state.fuelRecordCount)

        val categories = state.categories
        assertNotNull(categories)

        collectJob.cancel()
    }

    @Test
    fun `toggleIncludeMods includes modifications in total cost`() = runTest {
        val vehicleId = 1L
        val savedStateHandle = SavedStateHandle(mapOf("vehicleId" to vehicleId))

        val maintDao = FakeMaintenanceDao()
        val fuelDao = FakeFuelDao()
        val chargingDao = FakeChargingDao()
        val modDao = FakeModificationDao()
        val imageStorageManager = FakeImageStorageManager()

        val maintenanceRepo = MaintenanceRepository(maintDao)
        val fuelRepo = FuelRepository(fuelDao)
        val chargingRepo = ChargingRepository(chargingDao)
        val modRepo = ModificationRepository(modDao, imageStorageManager)
        val prefsRepo = FakePreferencesRepository()

        val now = System.currentTimeMillis()

        maintDao.recordsFlow.value = listOf(
            MaintenanceRecord(
                id = 1,
                vehicleId = vehicleId,
                date = now,
                mileage = 10000.0,
                description = "Oil Change",
                cost = 100.00,
                category = MaintenanceCategory.FLUIDS,
            ),
        )

        modDao.recordsFlow.value = listOf(
            ModificationRecord(
                id = 1,
                vehicleId = vehicleId,
                title = "Exhaust System",
                description = "Cat-back exhaust",
                cost = 500.00,
                category = ModificationCategory.PERFORMANCE,
                date = now,
            ),
        )

        val viewModel = CostOfOwnershipViewModel(
            savedStateHandle = savedStateHandle,
            maintenanceRepository = maintenanceRepo,
            fuelRepository = fuelRepo,
            chargingRepository = chargingRepo,
            modificationRepository = modRepo,
            preferencesRepository = prefsRepo,
        )

        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(100.00, viewModel.uiState.value.totalCost, 0.001)

        viewModel.toggleIncludeMods(true)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(600.00, viewModel.uiState.value.totalCost, 0.001)

        collectJob.cancel()
    }

    @Test
    fun `setTimeFilter filters records by date`() = runTest {
        val vehicleId = 1L
        val savedStateHandle = SavedStateHandle(mapOf("vehicleId" to vehicleId))

        val maintDao = FakeMaintenanceDao()
        val fuelDao = FakeFuelDao()
        val chargingDao = FakeChargingDao()
        val modDao = FakeModificationDao()
        val imageStorageManager = FakeImageStorageManager()

        val maintenanceRepo = MaintenanceRepository(maintDao)
        val fuelRepo = FuelRepository(fuelDao)
        val chargingRepo = ChargingRepository(chargingDao)
        val modRepo = ModificationRepository(modDao, imageStorageManager)
        val prefsRepo = FakePreferencesRepository()

        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        cal.add(Calendar.YEAR, -2)
        val oldDate = cal.timeInMillis

        maintDao.recordsFlow.value = listOf(
            MaintenanceRecord(
                id = 1,
                vehicleId = vehicleId,
                date = now,
                mileage = 10000.0,
                description = "Recent Oil Change",
                cost = 100.00,
                category = MaintenanceCategory.FLUIDS,
            ),
            MaintenanceRecord(
                id = 2,
                vehicleId = vehicleId,
                date = oldDate,
                mileage = 5000.0,
                description = "Old Oil Change",
                cost = 80.00,
                category = MaintenanceCategory.FLUIDS,
            ),
        )

        val viewModel = CostOfOwnershipViewModel(
            savedStateHandle = savedStateHandle,
            maintenanceRepository = maintenanceRepo,
            fuelRepository = fuelRepo,
            chargingRepository = chargingRepo,
            modificationRepository = modRepo,
            preferencesRepository = prefsRepo,
        )

        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(180.00, viewModel.uiState.value.totalCost, 0.001)

        viewModel.setTimeFilter(TimeFilter.THIS_YEAR)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(100.00, viewModel.uiState.value.totalCost, 0.001)

        collectJob.cancel()
    }

    @Test
    fun `purchase price is only counted when toggled on and within the time filter`() = runTest {
        val vehicleId = 1L
        val savedStateHandle = SavedStateHandle(mapOf("vehicleId" to vehicleId))
        val maintDao = FakeMaintenanceDao()
        val prefsRepo = FakePreferencesRepository()
        val lastYear = Calendar.getInstance().apply { add(Calendar.YEAR, -1) }.timeInMillis

        maintDao.recordsFlow.value = listOf(
            MaintenanceRecord(
                id = 1,
                vehicleId = vehicleId,
                date = System.currentTimeMillis(),
                mileage = 10000.0,
                description = "Oil Change",
                cost = 100.00,
                category = MaintenanceCategory.FLUIDS,
            ),
        )
        val registrationFlow = MutableStateFlow<VehicleRegistrationInsurance?>(
            VehicleRegistrationInsurance(
                vehicleId = vehicleId,
                purchasePrice = 20_000.0,
                purchaseDate = lastYear,
                purchaseSeller = "Main Street Toyota",
            ),
        )
        val registrationDao = object : VehicleRegistrationDao {
            override fun getByVehicleId(vehicleId: Long): Flow<VehicleRegistrationInsurance?> = registrationFlow
            override suspend fun upsert(registrationInsurance: VehicleRegistrationInsurance) {}
            override suspend fun deleteByVehicleId(vehicleId: Long) {}
        }

        val viewModel = CostOfOwnershipViewModel(
            savedStateHandle = savedStateHandle,
            maintenanceRepository = MaintenanceRepository(maintDao),
            fuelRepository = FuelRepository(FakeFuelDao()),
            chargingRepository = ChargingRepository(FakeChargingDao()),
            modificationRepository = ModificationRepository(FakeModificationDao(), FakeImageStorageManager()),
            preferencesRepository = prefsRepo,
            vehicleRepository = VehicleRepository(
                vehicleDao = unused(),
                vehicleSpecsDao = unused(),
                vehiclePartsDao = unused(),
                vehicleRegistrationDao = registrationDao,
                vinDecoderApi = unused(),
            ),
        )

        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        testDispatcher.scheduler.advanceUntilIdle()

        // Off by default: the price is exposed so the toggle can be shown, but not counted.
        assertEquals(20_000.0, viewModel.uiState.value.purchasePrice!!, 0.001)
        assertFalse(viewModel.uiState.value.purchaseCounted)
        assertEquals(100.00, viewModel.uiState.value.totalCost, 0.001)

        viewModel.toggleIncludePurchase(true)
        testDispatcher.scheduler.advanceUntilIdle()

        val included = viewModel.uiState.value
        assertTrue(included.purchaseCounted)
        assertEquals(20_100.00, included.totalCost, 0.001)
        assertEquals(CostOfOwnershipViewModel.PURCHASE_KEY, included.categories.first().key)

        // Bought last year, so it falls outside "This Year".
        viewModel.setTimeFilter(TimeFilter.THIS_YEAR)
        testDispatcher.scheduler.advanceUntilIdle()
        assertFalse(viewModel.uiState.value.purchaseCounted)
        assertEquals(100.00, viewModel.uiState.value.totalCost, 0.001)

        collectJob.cancel()
    }

    private inline fun <reified T> unused(): T =
        java.lang.reflect.Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ ->
            throw UnsupportedOperationException()
        } as T

    private class FakeRecurringCostDao : RecurringCostDao {
        val costsFlow = MutableStateFlow<List<RecurringCost>>(emptyList())
        override fun getForVehicle(vehicleId: Long): Flow<List<RecurringCost>> = costsFlow
        override suspend fun upsert(cost: RecurringCost): Long = 1L
        override suspend fun delete(cost: RecurringCost) {}
    }

    @Test
    fun `recurring costs count each payment made so far, grouped by category`() = runTest {
        val vehicleId = 1L
        val maintDao = FakeMaintenanceDao()
        val recurringDao = FakeRecurringCostDao()
        val day = 86_400_000L
        val now = 1_750_000_000_000L
        maintDao.recordsFlow.value = listOf(
            MaintenanceRecord(id = 1, vehicleId = vehicleId, date = now, mileage = 1000.0, description = "Oil", cost = 100.0, category = MaintenanceCategory.FLUIDS),
        )
        recurringDao.costsFlow.value = listOf(
            // 1st payment ~95 days ago: 4 monthly payments so far (about 0, 1, 2, 3 months after the start).
            RecurringCost(id = 1, vehicleId = vehicleId, name = "Insurance", category = RecurringCostCategory.INSURANCE, amount = 50.0,
                interval = RecurringCostInterval.MONTHLY, startDate = now - 95 * day),
            // Starts tomorrow: nothing yet.
            RecurringCost(id = 2, vehicleId = vehicleId, name = "Tax", category = RecurringCostCategory.TAX, amount = 200.0,
                interval = RecurringCostInterval.ANNUAL, startDate = now + day),
        )

        val viewModel = CostOfOwnershipViewModel(
            savedStateHandle = SavedStateHandle(mapOf("vehicleId" to vehicleId)),
            maintenanceRepository = MaintenanceRepository(maintDao),
            fuelRepository = FuelRepository(FakeFuelDao()),
            chargingRepository = ChargingRepository(FakeChargingDao()),
            modificationRepository = ModificationRepository(FakeModificationDao(), FakeImageStorageManager()),
            preferencesRepository = FakePreferencesRepository(),
            recurringCostRepository = RecurringCostRepository(recurringDao),
        )
        viewModel.clock = { now }

        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        testDispatcher.scheduler.advanceUntilIdle()
        val state = viewModel.uiState.value

        assertEquals(200.0, state.recurringCost, 0.001)
        assertEquals(4, state.recurringPaymentCount)
        assertEquals(300.0, state.totalCost, 0.001)
        assertEquals(100.0, state.maintenanceCost, 0.001)
        val insurance = state.categories.single { it.recurringCategory == RecurringCostCategory.INSURANCE }
        assertEquals(CostOfOwnershipViewModel.RECURRING_KEY_PREFIX + "INSURANCE", insurance.key)
        assertEquals(4, insurance.entries.size)
        assertTrue(insurance.entries.all { it.title == "Insurance" && it.cost == 50.0 && it.date <= now })
        assertFalse(state.categories.any { it.recurringCategory == RecurringCostCategory.TAX })

        // The payments are 2/3 of the 300 total.
        assertEquals(66.67f, insurance.percentage, 0.01f)
        collectJob.cancel()
    }
}
