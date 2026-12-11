package com.fearmikey.garage.widget

import com.fearmikey.garage.data.repository.ReminderStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * Pure (Android-free) widget logic, kept out of the Glance composables so JVM unit tests cover it.
 */

/**
 * Picks the vehicle a single-vehicle widget shows: the vehicle chosen on that widget (if it still
 * exists), else the app's default vehicle, else the first vehicle.
 */
internal fun resolveWidgetVehicleId(vehicleIds: List<Long>, storedId: Long?, defaultId: Long?): Long? =
    storedId?.takeIf { it in vehicleIds }
        ?: defaultId?.takeIf { it in vehicleIds }
        ?: vehicleIds.firstOrNull()

/**
 * The next selection when the user taps a widget's "switch vehicle" button.
 *
 * With [allowAll] (the maintenance widget) the cycle is All vehicles (null) -> each vehicle -> All.
 * Without it, [current] should be the resolved vehicle and the cycle wraps through [vehicleIds].
 */
internal fun nextWidgetVehicleSelection(vehicleIds: List<Long>, current: Long?, allowAll: Boolean): Long? {
    if (vehicleIds.isEmpty()) return null
    val cycle: List<Long?> = if (allowAll) listOf<Long?>(null) + vehicleIds else vehicleIds
    val index = cycle.indexOf(current.takeIf { it in vehicleIds })
    return cycle[(index + 1).mod(cycle.size)]
}

/**
 * How far away a reminder is. Negative values mean overdue.
 * [distanceLeft] is in canonical miles; [daysLeft] in calendar days.
 */
internal data class DueDelta(val distanceLeft: Double?, val daysLeft: Long?)

internal fun dueDelta(
    nextDueMileage: Double?,
    nextDueDate: Long?,
    currentMileage: Double?,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): DueDelta {
    val distanceLeft = if ((nextDueMileage != null) && (currentMileage != null)) nextDueMileage - currentMileage else null
    val daysLeft = nextDueDate?.let {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val due: LocalDate = Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
        ChronoUnit.DAYS.between(today, due)
    }
    return DueDelta(distanceLeft, daysLeft)
}

/** Minimal shape needed to order reminders; implemented by the widget's reminder rows. */
internal interface SortableReminder {
    val status: ReminderStatus
    val delta: DueDelta
}

/**
 * Overdue first, then upcoming. Within a group, the soonest (or most overdue) first: days are
 * compared as-is, distances are converted at roughly 40 miles a day so a reminder 30 miles away
 * sorts before one due in 10 days.
 */
internal fun <T : SortableReminder> sortReminders(rows: List<T>): List<T> =
    rows.sortedWith(
        compareBy<T> { if (it.status == ReminderStatus.OVERDUE) 0 else 1 }
            .thenBy { urgencyDays(it.delta) ?: Double.MAX_VALUE },
    )

private const val MILES_PER_DAY_ESTIMATE = 40.0

internal fun urgencyDays(delta: DueDelta): Double? {
    val byDistance = delta.distanceLeft?.div(MILES_PER_DAY_ESTIMATE)
    val byDays = delta.daysLeft?.toDouble()
    return listOfNotNull(byDistance, byDays).minOrNull()
}

internal data class ReminderCounts(val overdue: Int, val upcoming: Int) {
    val total: Int get() = overdue + upcoming
}

internal fun countReminders(statuses: List<ReminderStatus>): ReminderCounts =
    ReminderCounts(
        overdue = statuses.count { it == ReminderStatus.OVERDUE },
        upcoming = statuses.count { it == ReminderStatus.UPCOMING },
    )

/**
 * Layout tier for a widget size in dp. Thresholds follow the launcher grid: one cell is roughly
 * 57-73 dp wide and 60-100 dp tall depending on the device.
 */
internal enum class WidgetTier { TINY, ROW, COMPACT, FULL }

internal fun widgetTier(widthDp: Float, heightDp: Float): WidgetTier = when {
    widthDp < 100f -> WidgetTier.TINY
    heightDp < 100f -> WidgetTier.ROW
    heightDp < 170f -> WidgetTier.COMPACT
    else -> WidgetTier.FULL
}
