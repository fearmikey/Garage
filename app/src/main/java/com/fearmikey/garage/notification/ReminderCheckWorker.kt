package com.fearmikey.garage.notification

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.fearmikey.garage.MainActivity
import com.fearmikey.garage.R
import com.fearmikey.garage.data.local.entity.CustomDocument
import com.fearmikey.garage.data.repository.CustomDocumentRepository
import com.fearmikey.garage.data.repository.CustomMaintenanceRuleRepository
import com.fearmikey.garage.data.repository.MaintenanceRepository
import com.fearmikey.garage.data.repository.OverdueRemindFrequency
import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.data.repository.ReminderStatus
import com.fearmikey.garage.data.repository.VehicleRepository
import com.fearmikey.garage.data.schedule.DocumentExpirationEngine
import com.fearmikey.garage.data.schedule.DocumentExpirationReminder
import com.fearmikey.garage.data.schedule.MaintenanceScheduleEngine
import com.fearmikey.garage.data.schedule.toMaintenanceRule
import com.fearmikey.garage.ui.util.localizedTaskName
import com.fearmikey.garage.widget.WidgetRefresher
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.firstOrNull
import java.util.concurrent.TimeUnit

/**
 * Runs periodically (see [WorkScheduler]) or immediately upon data changes
 * and re-evaluates every incomplete reminder and maintenance interval across all vehicles,
 * notifying for anything overdue or due soon.
 *
 * Only newly due items alert. An item that stays overdue alerts again once per the user's
 * "Remind me about overdue items" period, and only from the periodic check: immediate checks
 * just refresh notifications that are still showing, silently (see [ReminderAlertPolicy]).
 */
@HiltWorker
class ReminderCheckWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val vehicleRepository: VehicleRepository,
    private val maintenanceRepository: MaintenanceRepository,
    private val customMaintenanceRuleRepository: CustomMaintenanceRuleRepository,
    private val preferencesRepository: PreferencesRepository,
    private val notifier: ReminderNotifier,
    private val customDocumentRepository: CustomDocumentRepository,
    private val alertStore: ReminderAlertStore,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        notifier.ensureChannel()

        val now = System.currentTimeMillis()
        val allowRepeat = !inputData.getBoolean(KEY_IMMEDIATE, false)
        val frequency = preferencesRepository.overdueRemindFrequency.firstOrNull()
            ?: OverdueRemindFrequency.DEFAULT
        val seenKeys = mutableSetOf<String>()

        /**
         * Shows, refreshes or cancels one reminder's notification. [post] posts it, with
         * sound when its argument is `true`, and returns whether it was posted.
         */
        fun handleReminder(key: String, notificationId: Int, status: ReminderStatus, isDue: Boolean, post: (alert: Boolean) -> Boolean) {
            seenKeys += key
            if (!isDue) {
                // Resolved: forget it so it alerts again the next time it becomes due.
                alertStore.remove(key)
                notifier.cancel(notificationId.toLong())
                return
            }
            val previous = alertStore.get(key)
            val isShowing = notifier.isShowing(notificationId)
            val alert = ReminderAlertPolicy.shouldAlert(previous, status, now, frequency, allowRepeat, isShowing)
            if (alert) {
                if (post(true)) alertStore.put(key, ReminderAlertRecord(now, status))
            } else {
                // Never re-post a notification the user dismissed; only refresh one that's showing.
                if (isShowing) post(false)
                alertStore.put(key, ReminderAlertRecord(previous?.lastAlertAt ?: now, status))
            }
        }

        val upcomingWindowMiles = preferencesRepository.maintenanceMileageWindow.firstOrNull()
            ?: DEFAULT_UPCOMING_WINDOW_MILES
        val upcomingWindowDays = preferencesRepository.maintenanceDaysWindow.firstOrNull()
            ?: DEFAULT_UPCOMING_WINDOW_DAYS

        val docRemindersEnabled = preferencesRepository.documentExpirationRemindersEnabled.firstOrNull() ?: true
        val docDaysWindow = preferencesRepository.documentExpirationDaysWindow.firstOrNull() ?: 30

        val allVehicles = vehicleRepository.getAllVehicles().firstOrNull() ?: emptyList()
        for (vehicle in allVehicles) {
            val latestMileage = maintenanceRepository.getLatestMileageForVehicle(vehicle.id).firstOrNull()
            val records = maintenanceRepository.getRecordsForVehicle(vehicle.id).firstOrNull() ?: emptyList()
            val customRules = customMaintenanceRuleRepository.getRulesForVehicle(vehicle.id).firstOrNull() ?: emptyList()
            val ignoredRules = maintenanceRepository.getIgnoredRulesForVehicle(vehicle.id).firstOrNull() ?: emptyList()

            val vehicleLabel = listOfNotNull(vehicle.year?.toString(), vehicle.make, vehicle.model)
                .joinToString(" ")
                .ifBlank { vehicle.vin }

            val suggestions = MaintenanceScheduleEngine.suggestionsFor(
                vehicle = vehicle,
                latestMileage = latestMileage,
                records = records,
                customRules = customRules.map { it.toMaintenanceRule() },
                ignoredTaskNames = ignoredRules.map { it.taskName }.toSet(),
                upcomingWindowMiles = upcomingWindowMiles,
                upcomingWindowDays = upcomingWindowDays,
            )

            for (suggestion in suggestions) {
                val taskNameLower = suggestion.rule.taskName.lowercase()

                val notificationId = taskNameLower.hashCode() xor vehicle.id.toInt()
                val isDue = (suggestion.status == ReminderStatus.OVERDUE) || (suggestion.status == ReminderStatus.UPCOMING)
                handleReminder("maintenance_${vehicle.id}_$taskNameLower", notificationId, suggestion.status, isDue) { alert ->
                    notifier.notifyDue(
                        notificationId = notificationId,
                        taskName = applicationContext.localizedTaskName(suggestion.rule.taskName),
                        vehicleLabel = vehicleLabel,
                        status = suggestion.status,
                        vehicleId = vehicle.id,
                        alert = alert,
                    )
                }
            }

            // Document & Renewal Expiry Reminders
            val regIns = vehicleRepository.getRegistrationInsurance(vehicle.id).firstOrNull()
            val customDocuments = customDocumentRepository.getDocumentsForVehicle(vehicle.id).firstOrNull().orEmpty()
            val docReminders = DocumentExpirationEngine.checkAll(
                record = regIns,
                customDocuments = customDocuments,
                upcomingWindowDays = docDaysWindow,
            )
            for (docReminder in docReminders) {
                val notificationId = (vehicle.id.toString() + "_" + docReminder.idKey).hashCode()
                // When reminders are switched off, also clear any document notifications still showing.
                val isDue = (docReminder.status == ReminderStatus.OVERDUE) || (docReminder.status == ReminderStatus.UPCOMING)
                handleReminder("document_${vehicle.id}_${docReminder.idKey}", notificationId, docReminder.status, docRemindersEnabled && isDue) { alert ->
                    notifier.notifyDue(
                        notificationId = notificationId,
                        taskName = docReminder.localizedTitle(customDocuments),
                        vehicleLabel = vehicleLabel,
                        status = docReminder.status,
                        vehicleId = vehicle.id,
                        action = MainActivity.ACTION_OPEN_DOCUMENTS,
                        alert = alert,
                    )
                }
            }
        }

        // Personal Driver's License Expiry Reminder
        val dlExpiration = preferencesRepository.driversLicenseExpiration.firstOrNull()
        val dlNotificationId = "personal_drivers_license".hashCode()
        val dlStatus = if (dlExpiration != null && docRemindersEnabled) {
            val windowMillis = TimeUnit.DAYS.toMillis(docDaysWindow.coerceAtLeast(1).toLong())
            when {
                dlExpiration <= now -> ReminderStatus.OVERDUE
                dlExpiration <= (now + windowMillis) -> ReminderStatus.UPCOMING
                else -> ReminderStatus.OK
            }
        } else {
            ReminderStatus.OK
        }
        val dlIsDue = (dlStatus == ReminderStatus.OVERDUE) || (dlStatus == ReminderStatus.UPCOMING)
        handleReminder("personal_drivers_license", dlNotificationId, dlStatus, dlIsDue) { alert ->
            notifier.notifyDue(
                notificationId = dlNotificationId,
                taskName = applicationContext.getString(R.string.reminder_doc_drivers_license),
                vehicleLabel = applicationContext.getString(R.string.reminder_personal_document),
                status = dlStatus,
                action = MainActivity.ACTION_OPEN_DRIVERS_LICENSE,
                alert = alert,
            )
        }

        // Forget reminders that no longer exist, so they alert again if they ever come back.
        alertStore.retainOnly(seenKeys)

        WidgetRefresher.refresh(applicationContext)
        return Result.success()
    }

    /** The reminder's title in the app language ([DocumentExpirationReminder.title] is English). */
    private fun DocumentExpirationReminder.localizedTitle(customDocuments: List<CustomDocument>): String {
        val res = when (idKey) {
            "registration" -> R.string.reminder_doc_registration
            "inspection" -> R.string.reminder_doc_inspection
            "emissions" -> R.string.reminder_doc_emissions
            "inspection_sticker" -> R.string.reminder_doc_sticker
            "insurance" -> R.string.reminder_doc_insurance
            "toll_parking" -> R.string.reminder_doc_toll
            "drivers_license" -> R.string.reminder_doc_drivers_license
            else -> null
        }
        if (res != null) return applicationContext.getString(res)
        val customId = idKey.removePrefix("custom_").toLongOrNull() ?: return title
        val name = customDocuments.firstOrNull { it.id == customId }?.title?.takeIf { it.isNotBlank() }
            ?: applicationContext.getString(R.string.reminder_doc_custom_fallback)
        return applicationContext.getString(R.string.reminder_doc_custom, name)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "reminder-check"
        const val IMMEDIATE_WORK_NAME = "reminder-check-immediate"
        /** Input flag set on immediate (non-periodic) checks; they never repeat an alert. */
        const val KEY_IMMEDIATE = "immediate"
        const val DEFAULT_UPCOMING_WINDOW_MILES = 500
        const val DEFAULT_UPCOMING_WINDOW_DAYS = 10
    }
}
