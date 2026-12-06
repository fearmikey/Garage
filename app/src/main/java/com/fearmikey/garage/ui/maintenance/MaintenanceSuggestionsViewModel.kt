package com.fearmikey.garage.ui.maintenance

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fearmikey.garage.data.local.entity.CustomMaintenanceRule
import com.fearmikey.garage.data.local.entity.IgnoredMaintenanceRule
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.local.entity.VehicleSpecs
import com.fearmikey.garage.data.local.entity.VehicleType
import com.fearmikey.garage.data.repository.CustomMaintenanceRuleRepository
import com.fearmikey.garage.data.repository.MaintenanceRepository
import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.data.repository.VehicleRepository
import com.fearmikey.garage.data.schedule.MaintenanceScheduleEngine
import com.fearmikey.garage.data.schedule.MaintenanceSuggestion
import com.fearmikey.garage.data.schedule.MaintenanceTemplate
import com.fearmikey.garage.data.schedule.toMaintenanceRule
import com.fearmikey.garage.notification.WorkScheduler
import com.fearmikey.garage.ui.navigation.Destinations
import com.fearmikey.garage.ui.util.UnitSystem
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class MaintenanceSuggestionsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    vehicleRepository: VehicleRepository,
    private val maintenanceRepository: MaintenanceRepository,
    private val customMaintenanceRuleRepository: CustomMaintenanceRuleRepository,
    preferencesRepository: PreferencesRepository,
    @ApplicationContext private val context: Context? = null,
) : ViewModel() {

    private val vehicleId: Long = checkNotNull(savedStateHandle[Destinations.VEHICLE_ID_ARG])

    val unitSystem: StateFlow<UnitSystem> = preferencesRepository.unitSystem
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UnitSystem.IMPERIAL)

    val vehicleType: StateFlow<VehicleType> = vehicleRepository.getVehicleById(vehicleId)
        .map { it?.vehicleType ?: VehicleType.CAR }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VehicleType.CAR)

    val latestMileage: StateFlow<Double?> = maintenanceRepository.getLatestMileageForVehicle(vehicleId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val customRules: StateFlow<List<CustomMaintenanceRule>> =
        customMaintenanceRuleRepository.getRulesForVehicle(vehicleId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ignoredRules: StateFlow<List<IgnoredMaintenanceRule>> =
        maintenanceRepository.getIgnoredRulesForVehicle(vehicleId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val suggestions: StateFlow<List<MaintenanceSuggestion>> = combine(
        vehicleRepository.getVehicleById(vehicleId),
        vehicleRepository.getVehicleSpecs(vehicleId),
        maintenanceRepository.getRecordsForVehicle(vehicleId),
        maintenanceRepository.getLatestMileageForVehicle(vehicleId),
        customMaintenanceRuleRepository.getRulesForVehicle(vehicleId),
        maintenanceRepository.getIgnoredRulesForVehicle(vehicleId),
        preferencesRepository.maintenanceMileageWindow,
        preferencesRepository.maintenanceDaysWindow,
    ) { flows: Array<Any?> ->
        val vehicle = flows[0] as? Vehicle
        val specs = flows[1] as? VehicleSpecs
        val records = (flows[2] as? List<*>)?.filterIsInstance<MaintenanceRecord>() ?: emptyList()
        val latestMileage = flows[3] as? Double
        val customRules = (flows[4] as? List<*>)?.filterIsInstance<CustomMaintenanceRule>() ?: emptyList()
        val ignoredRules = (flows[5] as? List<*>)?.filterIsInstance<IgnoredMaintenanceRule>() ?: emptyList()
        val mileageWindow = (flows[6] as? Int) ?: 500
        val daysWindow = (flows[7] as? Int) ?: 10

        if (vehicle == null) {
            emptyList()
        } else {
            MaintenanceScheduleEngine.suggestionsFor(
                vehicle = vehicle,
                isPureEv = vehicle.isPureEv(specs),
                latestMileage = latestMileage,
                records = records,
                customRules = customRules.map { it.toMaintenanceRule() },
                ignoredTaskNames = ignoredRules.map { it.taskName }.toSet(),
                upcomingWindowMiles = mileageWindow,
                upcomingWindowDays = daysWindow,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun receiptFileFor(filename: String): File? = maintenanceRepository.imageFileFor(filename)

    /**
     * Saves a [MaintenanceRecord] logged directly from a suggestion (the "Log now" action).
     * The record already carries the suggestion's [MaintenanceRecord.category] and
     * [MaintenanceRecord.taskName] (see [AddEditMaintenanceRecordSheet]),
     * so it's tracked precisely rather than lumped in with other tasks in the same category.
     */
    fun logMaintenance(
        record: MaintenanceRecord,
        newPickedFiles: List<Uri> = emptyList(),
        removedAttachments: List<MaintenanceAttachment> = emptyList(),
    ) {
        viewModelScope.launch {
            maintenanceRepository.saveRecord(
                record = record.copy(vehicleId = vehicleId),
                newPickedFiles = newPickedFiles,
                removedAttachments = removedAttachments,
            )
            context?.let {
                WorkScheduler.triggerImmediateReminderCheck(it)
                WorkScheduler.triggerImmediateLubeLoggerSync(it)
            }
        }
    }

    fun ignoreRule(taskName: String) {
        viewModelScope.launch {
            maintenanceRepository.ignoreRule(vehicleId, taskName)
            context?.let { WorkScheduler.triggerImmediateReminderCheck(it) }
        }
    }

    fun unignoreRule(taskName: String) {
        viewModelScope.launch {
            maintenanceRepository.unignoreRule(vehicleId, taskName)
            context?.let { WorkScheduler.triggerImmediateReminderCheck(it) }
        }
    }

    fun saveCustomRule(rule: CustomMaintenanceRule) {
        viewModelScope.launch {
            val existing = customRules.value.find { it.taskName.equals(rule.taskName, ignoreCase = true) }
            val ruleToSave = if (existing != null) {
                rule.copy(id = existing.id, vehicleId = vehicleId)
            } else {
                rule.copy(vehicleId = vehicleId)
            }
            customMaintenanceRuleRepository.saveRule(ruleToSave)
            context?.let { WorkScheduler.triggerImmediateReminderCheck(it) }
        }
    }

    fun applyTemplate(template: MaintenanceTemplate) {
        viewModelScope.launch {
            val existing = customMaintenanceRuleRepository.getRulesForVehicle(vehicleId).first()
            val existingTaskNames = existing.asSequence().map { it.taskName.lowercase() }.toSet()

            for (rule in template.rules) {
                if (rule.taskName.lowercase() !in existingTaskNames) {
                    customMaintenanceRuleRepository.saveRule(
                        CustomMaintenanceRule(
                            vehicleId = vehicleId,
                            taskName = rule.taskName,
                            category = rule.category,
                            intervalMiles = rule.intervalMiles,
                            intervalMonths = rule.intervalMonths,
                            notes = rule.notes,
                        ),
                    )
                }
            }
            context?.let { WorkScheduler.triggerImmediateReminderCheck(it) }
        }
    }

    fun deleteCustomRule(rule: CustomMaintenanceRule) {
        viewModelScope.launch {
            customMaintenanceRuleRepository.deleteRule(rule)
            context?.let { WorkScheduler.triggerImmediateReminderCheck(it) }
        }
    }
}
