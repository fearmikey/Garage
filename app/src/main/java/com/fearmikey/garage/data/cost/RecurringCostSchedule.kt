package com.fearmikey.garage.data.cost

import com.fearmikey.garage.data.local.entity.RecurringCost
import com.fearmikey.garage.data.local.entity.RecurringCostInterval
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Payment dates of a [RecurringCost] (issue #79). Pure, so the calendar rules are unit-tested on the
 * JVM (RecurringCostScheduleTest).
 *
 * Payment k falls on the start date plus k × interval months, always counted from the start date,
 * so a cost starting Jan 31 is paid Feb 28 (29 in leap years), Mar 31, Apr 30... instead of drifting
 * to the 28th. Payments are counted up to the end date and up to today (both inclusive, compared
 * by calendar day in [zone]); a start date in the future has no payments yet.
 */
object RecurringCostSchedule {
    /** Upper bound on payments per cost (100 years of monthly payments), against corrupt dates. */
    private const val MAX_PAYMENTS = 1_200

    /**
     * Epoch-ms payment times of [cost] up to [now], limited to [rangeStart]..[rangeEnd] (inclusive,
     * null = open) like the other records in Cost of Ownership. Each keeps the start date's time of day.
     */
    fun paymentDates(
        cost: RecurringCost,
        now: Long,
        rangeStart: Long? = null,
        rangeEnd: Long? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Long> = paymentDates(cost.startDate, cost.interval, cost.endDate, now, rangeStart, rangeEnd, zone)

    fun paymentDates(
        startDate: Long,
        interval: RecurringCostInterval,
        endDate: Long?,
        now: Long,
        rangeStart: Long? = null,
        rangeEnd: Long? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Long> {
        val start = Instant.ofEpochMilli(startDate).atZone(zone).toLocalDateTime()
        val today = localDate(now, zone)
        val lastDay = endDate?.let { localDate(it, zone) }?.let { minOf(it, today) } ?: today
        val result = ArrayList<Long>()
        for (k in 0 until MAX_PAYMENTS) {
            val payment = start.plusMonths(k.toLong() * interval.months)
            if (payment.toLocalDate() > lastDay) break
            val millis = payment.atZone(zone).toInstant().toEpochMilli()
            if (rangeEnd != null && millis > rangeEnd) break
            if (rangeStart == null || millis >= rangeStart) result += millis
        }
        return result
    }

    private fun localDate(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
}
