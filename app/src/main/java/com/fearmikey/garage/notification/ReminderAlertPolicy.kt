package com.fearmikey.garage.notification

import com.fearmikey.garage.data.repository.OverdueRemindFrequency
import com.fearmikey.garage.data.repository.ReminderStatus
import java.util.concurrent.TimeUnit

/** What was last notified for one reminder: when it last alerted and with which status. */
data class ReminderAlertRecord(
    val lastAlertAt: Long,
    val status: ReminderStatus,
)

/**
 * Decides whether a due reminder should alert (sound/vibration) or only refresh a
 * notification that is already showing.
 */
object ReminderAlertPolicy {

    /**
     * Periodic checks don't run at exactly the same time every day, so a period counts as
     * passed slightly early. Otherwise a "daily" reminder could slip to every other day.
     */
    val PERIOD_GRACE_MILLIS: Long = TimeUnit.HOURS.toMillis(2)

    /**
     * @param previous what was last notified for this reminder, or `null` if it never was
     *   (or it was resolved since).
     * @param status the reminder's current status (OVERDUE or UPCOMING).
     * @param allowRepeat `true` for the scheduled periodic check. Immediate checks (after a data
     *   or settings change, or app start) pass `false`, so they never repeat an alert.
     * @param isShowing whether the reminder's notification is currently showing. A showing
     *   notification without a record (e.g. posted by an older app version) is not re-alerted.
     */
    fun shouldAlert(
        previous: ReminderAlertRecord?,
        status: ReminderStatus,
        now: Long,
        frequency: OverdueRemindFrequency,
        allowRepeat: Boolean,
        isShowing: Boolean = false,
    ): Boolean {
        if (previous == null) return !isShowing
        if (status != ReminderStatus.OVERDUE) return false
        // Newly overdue (it was only upcoming when it last alerted).
        if (previous.status != ReminderStatus.OVERDUE) return true
        if (!allowRepeat) return false
        return (now - previous.lastAlertAt) >= (frequency.periodMillis - PERIOD_GRACE_MILLIS)
    }
}
