package com.fearmikey.garage.ui.cost

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import com.fearmikey.garage.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fearmikey.garage.data.local.entity.ChargingRecord
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.ModificationCategory
import com.fearmikey.garage.data.local.entity.ModificationRecord
import com.fearmikey.garage.data.local.entity.RecurringCost
import com.fearmikey.garage.data.local.entity.RecurringCostCategory
import com.fearmikey.garage.data.local.entity.VehicleRegistrationInsurance
import com.fearmikey.garage.data.repository.ChargingRepository
import com.fearmikey.garage.data.repository.FuelRepository
import com.fearmikey.garage.data.repository.MaintenanceRepository
import com.fearmikey.garage.data.repository.ModificationRepository
import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.data.repository.RecurringCostRepository
import com.fearmikey.garage.data.cost.RecurringCostSchedule
import com.fearmikey.garage.data.repository.VehicleRepository
import com.fearmikey.garage.ui.navigation.Destinations
import com.fearmikey.garage.ui.util.AppCurrency
import com.fearmikey.garage.ui.util.UnitConverter
import com.fearmikey.garage.ui.util.UnitSystem
import com.fearmikey.garage.ui.util.labelRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject

enum class TimeFilter(val displayName: String) {
    ALL_TIME("All Time"),
    THIS_YEAR("This Year"),
    LAST_YEAR("Last Year"),
    PAST_12_MONTHS("12 Months"),
    PAST_6_MONTHS("6 Months"),
}

data class CostEntry(
    val id: Long,
    val date: Long,
    val title: String,
    val cost: Double,
    val mileage: Double,
    val detail: String? = null,
    /** When set, the UI shows this localized title instead of [title]; [titleArgRes] fills its %1$s. */
    @param:StringRes val titleRes: Int? = null,
    @param:StringRes val titleArgRes: Int? = null,
    /** Shown (localized) when [detail] is blank. */
    val modCategory: ModificationCategory? = null,
    /** Shown (localized) when [detail] is blank, e.g. a recurring cost's interval. */
    @param:StringRes val detailRes: Int? = null,
)

data class CategoryCostItem(
    val key: String,
    val title: String,
    val totalCost: Double,
    val percentage: Float, // 0..100
    val recordCount: Int,
    val entries: List<CostEntry>,
    val category: MaintenanceCategory? = null,
    val modificationCategory: ModificationCategory? = null,
    /** Localized title for the non-maintenance groups (fuel, charging, mods, purchase). */
    @param:StringRes val titleRes: Int? = null,
    /** Set for the recurring cost groups (insurance, tax...; issue #79). */
    val recurringCategory: RecurringCostCategory? = null,
)

data class CostOfOwnershipUiState(
    val totalCost: Double = 0.0,
    val maintenanceCost: Double = 0.0,
    val fuelCost: Double = 0.0,
    val modCost: Double = 0.0,
    /** Recurring cost payments (insurance, tax...) in the selected period, part of [totalCost]. */
    val recurringCost: Double = 0.0,
    val recurringPaymentCount: Int = 0,
    val maintenanceRecordCount: Int = 0,
    val fuelRecordCount: Int = 0,
    val modRecordCount: Int = 0,
    val includeModsInCost: Boolean = false,
    /** Purchase price recorded in Documents, or null when none was entered. */
    val purchasePrice: Double? = null,
    val includePurchaseInCost: Boolean = false,
    /** Whether the purchase price is part of [totalCost] for the selected time filter. */
    val purchaseCounted: Boolean = false,
    val categories: List<CategoryCostItem> = emptyList(),
    val selectedTimeFilter: TimeFilter = TimeFilter.ALL_TIME,
    val unitSystem: UnitSystem = UnitSystem.IMPERIAL,
    val currencySymbol: String = "$",
)

@HiltViewModel
class CostOfOwnershipViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    maintenanceRepository: MaintenanceRepository,
    fuelRepository: FuelRepository,
    chargingRepository: ChargingRepository,
    modificationRepository: ModificationRepository,
    private val preferencesRepository: PreferencesRepository,
    vehicleRepository: VehicleRepository? = null,
    recurringCostRepository: RecurringCostRepository? = null,
) : ViewModel() {

    /** Current time, for the recurring payments made so far; tests pin it before collecting. */
    internal var clock: () -> Long = System::currentTimeMillis

    val vehicleId: Long = checkNotNull(savedStateHandle[Destinations.VEHICLE_ID_ARG])

    private val _timeFilter = MutableStateFlow(TimeFilter.ALL_TIME)

    val uiState: StateFlow<CostOfOwnershipUiState> = combine(
        maintenanceRepository.getRecordsForVehicle(vehicleId),
        fuelRepository.getRecordsForVehicle(vehicleId),
        chargingRepository.getRecordsForVehicle(vehicleId),
        modificationRepository.getModsForVehicle(vehicleId),
        preferencesRepository.unitSystem,
        preferencesRepository.appCurrency,
        preferencesRepository.includeModsInCost,
        _timeFilter,
        vehicleRepository?.getRegistrationInsurance(vehicleId) ?: flowOf(null),
        preferencesRepository.includePurchaseInCost,
        recurringCostRepository?.getForVehicle(vehicleId) ?: flowOf(emptyList<RecurringCost>()),
    ) { array ->
        @Suppress("UNCHECKED_CAST")
        val maintenanceRecords = array[0] as List<MaintenanceRecord>
        @Suppress("UNCHECKED_CAST")
        val fuelRecords = array[1] as List<FuelRecord>
        @Suppress("UNCHECKED_CAST")
        val chargingRecords = array[2] as List<ChargingRecord>
        @Suppress("UNCHECKED_CAST")
        val modRecords = array[3] as List<ModificationRecord>
        val unitSystem = array[4] as UnitSystem
        val currency = array[5] as AppCurrency
        val includeMods = array[6] as Boolean
        val filter = array[7] as TimeFilter
        val documents = array[8] as VehicleRegistrationInsurance?
        val includePurchase = array[9] as Boolean
        @Suppress("UNCHECKED_CAST")
        val recurringCosts = array[10] as List<RecurringCost>

        val now = clock()
        val timeRange = computeTimeRange(filter, now)

        // Every payment of each recurring cost made so far that falls in the period (issue #79).
        val recurringPayments = recurringCosts.flatMap { cost ->
            RecurringCostSchedule.paymentDates(cost, now, timeRange.start, timeRange.end).map { date -> cost to date }
        }
        val recurringTotal = recurringPayments.sumOf { (cost, _) -> cost.amount }

        val purchasePrice = documents?.purchasePrice?.takeIf { it > 0.0 }
        val purchaseDate = documents?.purchaseDate
        // An undated purchase can only be placed in "All Time"; a dated one follows the filter.
        val purchaseInRange = if (purchaseDate == null) {
            (timeRange.start == null) && (timeRange.end == null)
        } else {
            ((timeRange.start == null) || (purchaseDate >= timeRange.start)) &&
                ((timeRange.end == null) || (purchaseDate <= timeRange.end))
        }
        val purchaseCounted = includePurchase && (purchasePrice != null) && purchaseInRange
        val purchaseTotal = if (purchaseCounted) purchasePrice else 0.0

        val filteredMaintenance = maintenanceRecords.filter { record ->
            ((timeRange.start == null) || (record.date >= timeRange.start)) &&
            ((timeRange.end == null) || (record.date <= timeRange.end))
        }

        val filteredFuel = fuelRecords.filter { record ->
            ((timeRange.start == null) || (record.date >= timeRange.start)) &&
            ((timeRange.end == null) || (record.date <= timeRange.end))
        }

        val filteredCharging = chargingRecords.filter { record ->
            ((timeRange.start == null) || (record.date >= timeRange.start)) &&
            ((timeRange.end == null) || (record.date <= timeRange.end))
        }

        val filteredMods = modRecords.filter { record ->
            ((timeRange.start == null) || (record.date >= timeRange.start)) &&
            ((timeRange.end == null) || (record.date <= timeRange.end))
        }

        val maintTotal = filteredMaintenance.sumOf { it.cost }
        val fuelTotal = filteredFuel.sumOf { it.totalCost } + filteredCharging.sumOf { it.totalCost }
        val modTotal = filteredMods.sumOf { it.cost }

        val grandTotal = maintTotal + fuelTotal + (if (includeMods) modTotal else 0.0) + purchaseTotal + recurringTotal

        val categoryItems = mutableListOf<CategoryCostItem>()

        val maintenanceByCategory = filteredMaintenance.groupBy { it.category }

        MaintenanceCategory.entries.forEach { category ->
            val records = maintenanceByCategory[category].orEmpty()
            val categoryTotal = records.sumOf { it.cost }
            if (records.isNotEmpty() || (categoryTotal > 0.0)) {
                val pct = if (grandTotal > 0.0) ((categoryTotal / grandTotal) * 100).toFloat() else 0f
                val entries = records.asSequence().sortedByDescending { it.date }.map { record ->
                    CostEntry(
                        id = record.id,
                        date = record.date,
                        title = record.taskName?.ifBlank { null } ?: record.description.ifBlank { category.displayName },
                        cost = record.cost,
                        mileage = record.mileage,
                        detail = record.description.takeIf { (it.isNotBlank()) && (it != record.taskName) },
                    )
                }
                categoryItems.add(
                    CategoryCostItem(
                        key = category.name,
                        title = category.displayName,
                        totalCost = categoryTotal,
                        percentage = pct,
                        recordCount = records.size,
                        entries = entries.toList(),
                        category = category,
                    ),
                )
            }
        }

        if (filteredFuel.isNotEmpty()) {
            val gasTotal = filteredFuel.sumOf { it.totalCost }
            val pct = if (grandTotal > 0.0) ((gasTotal / grandTotal) * 100).toFloat() else 0f
            val entries = filteredFuel.asSequence().sortedByDescending { it.date }.map { record ->
                val displayVolume = UnitConverter.displayVolumeValue(record.gallons, unitSystem)
                val volumeUnit = unitSystem.volumeUnit
                val displayPrice = if (unitSystem == UnitSystem.IMPERIAL) record.pricePerGallon else record.pricePerGallon / UnitConverter.LITERS_PER_GALLON
                CostEntry(
                    id = record.id,
                    date = record.date,
                    title = "Fuel Fill-Up",
                    titleRes = R.string.cost_fuel_fillup,
                    cost = record.totalCost,
                    mileage = record.mileage,
                    detail = "%.1f %s @ %s%.2f/%s".format(displayVolume, volumeUnit, currency.symbol, displayPrice, volumeUnit),
                )
            }.toList()
            categoryItems.add(
                CategoryCostItem(
                    key = "FUEL",
                    title = "Fuel",
                    titleRes = R.string.cost_fuel,
                    totalCost = gasTotal,
                    percentage = pct,
                    recordCount = filteredFuel.size,
                    entries = entries,
                    category = null,
                ),
            )
        }

        if (filteredCharging.isNotEmpty()) {
            val chargeTotal = filteredCharging.sumOf { it.totalCost }
            val pct = if (grandTotal > 0.0) ((chargeTotal / grandTotal) * 100).toFloat() else 0f
            val entries = filteredCharging.asSequence().sortedByDescending { it.date }.map { record ->
                CostEntry(
                    id = record.id,
                    date = record.date,
                    title = "Charging Session (${record.chargerSpeed.displayName})",
                    titleRes = R.string.cost_charging_session,
                    titleArgRes = record.chargerSpeed.labelRes,
                    cost = record.totalCost,
                    mileage = record.mileage,
                    detail = "%.1f kWh · %d%% → %d%%".format(record.kwhAdded, record.batteryPercentStart, record.batteryPercentEnd),
                )
            }.toList()
            categoryItems.add(
                CategoryCostItem(
                    key = "CHARGING",
                    title = "EV Charging",
                    titleRes = R.string.cost_ev_charging,
                    totalCost = chargeTotal,
                    percentage = pct,
                    recordCount = filteredCharging.size,
                    entries = entries,
                    category = null,
                ),
            )
        }

        if (includeMods && filteredMods.isNotEmpty()) {
            val modTotalCost = filteredMods.sumOf { it.cost }
            val pct = if (grandTotal > 0.0) ((modTotalCost / grandTotal) * 100).toFloat() else 0f
            val entries = filteredMods.asSequence().sortedByDescending { it.date }.map { record ->
                CostEntry(
                    id = record.id,
                    date = record.date,
                    title = record.title.ifBlank { record.category.displayName },
                    cost = record.cost,
                    mileage = 0.0,
                    detail = record.description.takeIf { it.isNotBlank() },
                    modCategory = record.category,
                )
            }.toList()
            categoryItems.add(
                CategoryCostItem(
                    key = "MODIFICATIONS",
                    title = "Modifications",
                    titleRes = R.string.cost_modifications,
                    totalCost = modTotalCost,
                    percentage = pct,
                    recordCount = filteredMods.size,
                    entries = entries,
                    category = null,
                    modificationCategory = null,
                ),
            )
        }

        recurringPayments.groupBy { (cost, _) -> cost.category }.forEach { (category, payments) ->
            val categoryTotal = payments.sumOf { (cost, _) -> cost.amount }
            val pct = if (grandTotal > 0.0) ((categoryTotal / grandTotal) * 100).toFloat() else 0f
            val entries = payments.sortedByDescending { (_, date) -> date }.map { (cost, date) ->
                CostEntry(
                    id = cost.id,
                    date = date,
                    title = cost.name,
                    cost = cost.amount,
                    mileage = 0.0,
                    detailRes = cost.interval.labelRes,
                )
            }
            categoryItems.add(
                CategoryCostItem(
                    key = RECURRING_KEY_PREFIX + category.name,
                    title = category.name,
                    titleRes = category.labelRes,
                    totalCost = categoryTotal,
                    percentage = pct,
                    recordCount = payments.size,
                    entries = entries,
                    recurringCategory = category,
                ),
            )
        }

        if (purchaseCounted) {
            val pct = if (grandTotal > 0.0) ((purchaseTotal / grandTotal) * 100).toFloat() else 0f
            categoryItems.add(
                CategoryCostItem(
                    key = PURCHASE_KEY,
                    title = "Vehicle Purchase",
                    titleRes = R.string.cost_vehicle_purchase,
                    totalCost = purchaseTotal,
                    percentage = pct,
                    recordCount = 1,
                    entries = listOf(
                        CostEntry(
                            id = 0L,
                            date = purchaseDate ?: 0L,
                            title = "Purchase Price",
                            titleRes = R.string.vehicle_purchase_price,
                            cost = purchaseTotal,
                            mileage = 0.0,
                            detail = documents?.purchaseSeller?.takeIf { it.isNotBlank() },
                        ),
                    ),
                ),
            )
        }

        categoryItems.sortByDescending { it.totalCost }

        CostOfOwnershipUiState(
            totalCost = grandTotal,
            maintenanceCost = maintTotal,
            fuelCost = fuelTotal,
            modCost = modTotal,
            recurringCost = recurringTotal,
            recurringPaymentCount = recurringPayments.size,
            maintenanceRecordCount = filteredMaintenance.size,
            fuelRecordCount = filteredFuel.size + filteredCharging.size,
            modRecordCount = filteredMods.size,
            includeModsInCost = includeMods,
            purchasePrice = purchasePrice,
            includePurchaseInCost = includePurchase,
            purchaseCounted = purchaseCounted,
            categories = categoryItems,
            selectedTimeFilter = filter,
            unitSystem = unitSystem,
            currencySymbol = currency.symbol,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CostOfOwnershipUiState())

    fun setTimeFilter(filter: TimeFilter) {
        _timeFilter.value = filter
    }

    fun toggleIncludeMods(include: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setIncludeModsInCost(include)
        }
    }

    fun toggleIncludePurchase(include: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setIncludePurchaseInCost(include)
        }
    }

    companion object {
        const val PURCHASE_KEY = "PURCHASE"

        /** Category keys of the recurring cost groups: this prefix + the RecurringCostCategory name. */
        const val RECURRING_KEY_PREFIX = "RECURRING_"
    }

    private data class TimeRange(val start: Long? = null, val end: Long? = null)

    private fun computeTimeRange(filter: TimeFilter, now: Long): TimeRange {
        return when (filter) {
            TimeFilter.ALL_TIME -> TimeRange()
            TimeFilter.THIS_YEAR -> {
                val cal = Calendar.getInstance()
                cal.timeInMillis = now
                cal[Calendar.DAY_OF_YEAR] = 1
                cal[Calendar.HOUR_OF_DAY] = 0
                cal[Calendar.MINUTE] = 0
                cal[Calendar.SECOND] = 0
                cal[Calendar.MILLISECOND] = 0
                TimeRange(start = cal.timeInMillis)
            }
            TimeFilter.LAST_YEAR -> {
                val cal = Calendar.getInstance()
                cal.timeInMillis = now
                cal[Calendar.DAY_OF_YEAR] = 1
                cal[Calendar.HOUR_OF_DAY] = 0
                cal[Calendar.MINUTE] = 0
                cal[Calendar.SECOND] = 0
                cal[Calendar.MILLISECOND] = 0
                val startOfThisYear = cal.timeInMillis

                cal.add(Calendar.YEAR, -1)
                val startOfLastYear = cal.timeInMillis

                TimeRange(start = startOfLastYear, end = startOfThisYear - 1)
            }
            TimeFilter.PAST_12_MONTHS -> TimeRange(start = now - TimeUnit.DAYS.toMillis(365))
            TimeFilter.PAST_6_MONTHS -> TimeRange(start = now - TimeUnit.DAYS.toMillis(180))
        }
    }
}
