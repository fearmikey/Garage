package com.fearmikey.garage.widget

import android.content.Context
import com.fearmikey.garage.R
import com.fearmikey.garage.data.fuel.FuelEconomyCalculator
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.repository.ChargingRepository
import com.fearmikey.garage.data.repository.CustomMaintenanceRuleRepository
import com.fearmikey.garage.data.repository.FuelRepository
import com.fearmikey.garage.data.repository.MaintenanceRepository
import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.data.repository.ReminderStatus
import com.fearmikey.garage.data.repository.VehicleRepository
import com.fearmikey.garage.data.schedule.MaintenanceScheduleEngine
import com.fearmikey.garage.data.schedule.toMaintenanceRule
import com.fearmikey.garage.ui.util.AppCurrency
import com.fearmikey.garage.ui.util.UnitConverter
import com.fearmikey.garage.ui.util.UnitSystem
import com.fearmikey.garage.ui.util.localizedTaskName
import com.fearmikey.garage.ui.util.toDisplayDate
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/**
 * Glance widgets aren't constructed by Hilt (the receivers instantiate them), so repositories are
 * pulled out of the Application's Hilt container via this entry point instead.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface GarageWidgetEntryPoint {
    fun vehicleRepository(): VehicleRepository
    fun maintenanceRepository(): MaintenanceRepository
    fun customMaintenanceRuleRepository(): CustomMaintenanceRuleRepository
    fun preferencesRepository(): PreferencesRepository
    fun fuelRepository(): FuelRepository
    fun chargingRepository(): ChargingRepository
}

internal data class WidgetVehicle(val id: Long, val label: String)

internal data class WidgetReminder(
    val vehicleId: Long,
    val vehicleLabel: String,
    val taskName: String,
    override val status: ReminderStatus,
    override val delta: DueDelta,
    val dueText: String,
) : SortableReminder

internal data class FuelSummary(
    /** Economy of the most recent full-tank segment, already formatted. */
    val lastEconomy: String?,
    val averageEconomy: String?,
    /** "Jan 5, 2026 · $45.20" for the newest fill-up or charge; null when nothing is logged. */
    val lastFillUp: String?,
    val lastIsCharge: Boolean,
)

internal data class WidgetSnapshot(
    val vehicles: List<WidgetVehicle>,
    /** Vehicle the widget is showing; null on the maintenance widget means "all vehicles". */
    val vehicle: WidgetVehicle?,
    val odometer: String?,
    val fuel: FuelSummary?,
    val reminders: List<WidgetReminder>,
    val counts: ReminderCounts,
    val dynamicColor: Boolean,
    val paletteId: String,
) {
    val canSwitchVehicle: Boolean get() = vehicles.size > 1
    val hasVehicles: Boolean get() = vehicles.isNotEmpty()
}

/** Which data a widget needs, so cheap widgets skip the schedule engine. */
internal enum class ReminderScope {
    NONE,

    /** Reminders of the selected vehicle (odometer widget: "next service"). */
    SELECTED_VEHICLE,

    /** Maintenance widget: all vehicles when nothing is selected, else the selected one. */
    ALL_OR_SELECTED,
}

internal class WidgetDataLoader(private val context: Context) {
    private val entryPoint = EntryPointAccessors.fromApplication<GarageWidgetEntryPoint>(context.applicationContext)

    suspend fun load(storedVehicleId: Long?, reminderScope: ReminderScope, includeFuel: Boolean): WidgetSnapshot {
        val prefs = entryPoint.preferencesRepository()
        val vehicles = entryPoint.vehicleRepository().getAllVehicles().first()
        val ids = vehicles.map { it.id }
        val unitSystem = prefs.unitSystem.first()

        val selectedId: Long? = if (reminderScope == ReminderScope.ALL_OR_SELECTED) {
            storedVehicleId?.takeIf { it in ids }
        } else {
            resolveWidgetVehicleId(ids, storedVehicleId, prefs.defaultVehicleId.first())
        }
        val selected = vehicles.find { it.id == selectedId }

        val odometer = selected?.let { vehicle ->
            entryPoint.maintenanceRepository().getLatestMileageForVehicle(vehicle.id).first()
                ?.let { UnitConverter.formatDistance(it, unitSystem) }
        }

        val reminderVehicles = when (reminderScope) {
            ReminderScope.NONE -> emptyList()
            ReminderScope.SELECTED_VEHICLE -> listOfNotNull(selected)
            ReminderScope.ALL_OR_SELECTED -> selected?.let { listOf(it) } ?: vehicles
        }
        val reminders = sortReminders(reminderVehicles.flatMap { remindersFor(it, unitSystem) })

        return WidgetSnapshot(
            vehicles = vehicles.map { WidgetVehicle(it.id, it.widgetLabel()) },
            vehicle = selected?.let { WidgetVehicle(it.id, it.widgetLabel()) },
            odometer = odometer,
            fuel = if (includeFuel && (selected != null)) fuelSummary(selected, unitSystem, prefs) else null,
            reminders = reminders,
            counts = countReminders(reminders.map { it.status }),
            dynamicColor = prefs.dynamicColor.first(),
            paletteId = prefs.appPalette.first(),
        )
    }

    private suspend fun remindersFor(vehicle: Vehicle, unitSystem: UnitSystem): List<WidgetReminder> {
        val maintenance = entryPoint.maintenanceRepository()
        val prefs = entryPoint.preferencesRepository()
        val latestMileage = maintenance.getLatestMileageForVehicle(vehicle.id).first()
        val specs = entryPoint.vehicleRepository().getVehicleSpecsOnce(vehicle.id)
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(
            vehicle = vehicle,
            isPureEv = vehicle.isPureEv(specs),
            latestMileage = latestMileage,
            records = maintenance.getRecordsForVehicle(vehicle.id).first(),
            customRules = entryPoint.customMaintenanceRuleRepository().getRulesForVehicle(vehicle.id).first()
                .map { it.toMaintenanceRule() },
            ignoredTaskNames = maintenance.getIgnoredRulesForVehicle(vehicle.id).first().map { it.taskName }.toSet(),
            upcomingWindowMiles = prefs.maintenanceMileageWindow.first(),
            upcomingWindowDays = prefs.maintenanceDaysWindow.first(),
        )
        val now = System.currentTimeMillis()
        return suggestions
            .filter { (it.status == ReminderStatus.OVERDUE) || (it.status == ReminderStatus.UPCOMING) }
            .map { suggestion ->
                val delta = dueDelta(suggestion.nextDueMileage, suggestion.nextDueDate, latestMileage, now)
                WidgetReminder(
                    vehicleId = vehicle.id,
                    vehicleLabel = vehicle.widgetLabel(),
                    taskName = context.localizedTaskName(suggestion.rule.taskName),
                    status = suggestion.status,
                    delta = delta,
                    dueText = dueText(suggestion.status, delta, suggestion.nextDueDate, unitSystem),
                )
            }
    }

    private suspend fun fuelSummary(vehicle: Vehicle, unitSystem: UnitSystem, prefs: PreferencesRepository): FuelSummary {
        val currency = AppCurrency.fromCode(prefs.currencyCode.first())
        val fuelRecords = entryPoint.fuelRepository().getRecordsForVehicle(vehicle.id).first()
        val charges = entryPoint.chargingRepository().getRecordsForVehicle(vehicle.id).first()
        val entries = FuelEconomyCalculator.entriesFor(fuelRecords)

        val lastFuel = fuelRecords.maxByOrNull { it.date }
        val lastCharge = charges.maxByOrNull { it.date }
        val lastIsCharge = (lastCharge != null) && ((lastFuel == null) || (lastCharge.date > lastFuel.date))
        val lastFillUp = if (lastIsCharge) {
            lastCharge?.let { activityLine(it.date, it.totalCost, currency) }
        } else {
            lastFuel?.let { activityLine(it.date, it.totalCost, currency) }
        }
        return FuelSummary(
            lastEconomy = entries.lastOrNull()?.mpg?.let { UnitConverter.formatFuelEconomy(it, unitSystem) },
            averageEconomy = FuelEconomyCalculator.averageMpg(entries)
                ?.takeIf { entries.size > 1 }
                ?.let { UnitConverter.formatFuelEconomy(it, unitSystem) },
            lastFillUp = lastFillUp,
            lastIsCharge = lastIsCharge,
        )
    }

    private fun activityLine(date: Long, cost: Double, currency: AppCurrency): String =
        listOfNotNull(date.toDisplayDate(), cost.takeIf { it > 0.0 }?.let { "%s%.2f".format(currency.symbol, it) })
            .joinToString(" · ")

    private fun dueText(status: ReminderStatus, delta: DueDelta, nextDueDate: Long?, unitSystem: UnitSystem): String {
        val res = context.resources
        val overdue = status == ReminderStatus.OVERDUE
        val parts = mutableListOf<String>()
        delta.distanceLeft?.let { left ->
            when {
                left < 0 -> parts += context.getString(R.string.widget_distance_over, UnitConverter.formatDistance(-left, unitSystem))
                !overdue -> parts += context.getString(R.string.widget_distance_left, UnitConverter.formatDistance(left, unitSystem))
            }
        }
        delta.daysLeft?.let { days ->
            when {
                days < 0 -> parts += res.getQuantityString(R.plurals.widget_days_overdue, (-days).toInt(), (-days).toInt())
                days == 0L -> parts += context.getString(R.string.widget_due_today)
                !overdue -> parts += res.getQuantityString(R.plurals.widget_due_in_days, days.toInt(), days.toInt())
            }
        }
        if (parts.isEmpty()) {
            // Overdue by a rule we can't express as a delta (e.g. no mileage logged yet): fall back to the date.
            parts += context.getString(if (overdue) R.string.status_overdue else R.string.widget_due)
            nextDueDate?.let { parts += it.toDisplayDate() }
        }
        return parts.joinToString(" · ")
    }
}

internal fun Vehicle.widgetLabel(): String =
    listOfNotNull(year?.toString(), make, model).joinToString(" ").ifBlank { vin }
