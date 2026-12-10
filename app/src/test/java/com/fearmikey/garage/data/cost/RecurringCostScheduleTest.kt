package com.fearmikey.garage.data.cost

import com.fearmikey.garage.data.local.entity.RecurringCostInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Payment dates of recurring costs (issue #79): month ends, intervals, end date, range, future start. */
class RecurringCostScheduleTest {
    private val zone: ZoneId = ZoneOffset.UTC

    private fun day(y: Int, m: Int, d: Int): Long = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun dates(millis: List<Long>): List<LocalDate> = millis.map { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }

    private fun payments(
        start: Long,
        interval: RecurringCostInterval,
        now: Long,
        end: Long? = null,
        rangeStart: Long? = null,
        rangeEnd: Long? = null,
    ) = dates(RecurringCostSchedule.paymentDates(start, interval, end, now, rangeStart, rangeEnd, zone))

    @Test
    fun `monthly from Jan 31 lands on the last day of shorter months without drifting`() {
        assertEquals(
            listOf(LocalDate.of(2025, 1, 31), LocalDate.of(2025, 2, 28), LocalDate.of(2025, 3, 31), LocalDate.of(2025, 4, 30), LocalDate.of(2025, 5, 31)),
            payments(day(2025, 1, 31), RecurringCostInterval.MONTHLY, now = day(2025, 6, 15)),
        )
    }

    @Test
    fun `leap year February gets the 29th`() {
        assertEquals(
            listOf(LocalDate.of(2024, 1, 31), LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 31)),
            payments(day(2024, 1, 31), RecurringCostInterval.MONTHLY, now = day(2024, 4, 29)),
        )
    }

    @Test
    fun `quarterly pays every three months`() {
        assertEquals(
            listOf(LocalDate.of(2025, 1, 15), LocalDate.of(2025, 4, 15), LocalDate.of(2025, 7, 15), LocalDate.of(2025, 10, 15)),
            payments(day(2025, 1, 15), RecurringCostInterval.QUARTERLY, now = day(2025, 12, 31)),
        )
    }

    @Test
    fun `annual from Feb 29 pays Feb 28 in common years`() {
        assertEquals(
            listOf(LocalDate.of(2024, 2, 29), LocalDate.of(2025, 2, 28), LocalDate.of(2026, 2, 28), LocalDate.of(2027, 2, 28), LocalDate.of(2028, 2, 29)),
            payments(day(2024, 2, 29), RecurringCostInterval.ANNUAL, now = day(2028, 3, 1)),
        )
    }

    @Test
    fun `today counts, tomorrow doesn't`() {
        val start = day(2025, 1, 10)
        assertEquals(3, payments(start, RecurringCostInterval.MONTHLY, now = day(2025, 3, 10) + 1).size)
        assertEquals(2, payments(start, RecurringCostInterval.MONTHLY, now = day(2025, 3, 9)).size)
    }

    @Test
    fun `payments stop at the end date, inclusive`() {
        val start = day(2025, 1, 1)
        assertEquals(
            listOf(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 2, 1), LocalDate.of(2025, 3, 1)),
            payments(start, RecurringCostInterval.MONTHLY, now = day(2026, 1, 1), end = day(2025, 3, 1)),
        )
        assertEquals(2, payments(start, RecurringCostInterval.MONTHLY, now = day(2026, 1, 1), end = day(2025, 2, 28)).size)
    }

    @Test
    fun `an end date in the future still stops at today`() {
        assertEquals(3, payments(day(2025, 1, 1), RecurringCostInterval.MONTHLY, now = day(2025, 3, 20), end = day(2030, 1, 1)).size)
    }

    @Test
    fun `range clips payments like other records`() {
        val got = payments(
            day(2024, 11, 1),
            RecurringCostInterval.MONTHLY,
            now = day(2026, 6, 1),
            rangeStart = day(2025, 1, 1),
            rangeEnd = day(2026, 1, 1) - 1,
        )
        assertEquals(12, got.size)
        assertEquals(LocalDate.of(2025, 1, 1), got.first())
        assertEquals(LocalDate.of(2025, 12, 1), got.last())
    }

    @Test
    fun `a future start has no payments yet`() {
        assertTrue(payments(day(2026, 1, 1), RecurringCostInterval.MONTHLY, now = day(2025, 12, 31)).isEmpty())
    }

    @Test
    fun `an end date before the start has no payments`() {
        assertTrue(payments(day(2025, 5, 1), RecurringCostInterval.MONTHLY, now = day(2026, 1, 1), end = day(2025, 4, 1)).isEmpty())
    }

    @Test
    fun `payments keep the start time of day`() {
        val start = day(2025, 1, 31) + 9 * 3_600_000L
        val got = RecurringCostSchedule.paymentDates(start, RecurringCostInterval.MONTHLY, null, day(2025, 3, 1), zone = zone)
        assertEquals(listOf(start, day(2025, 2, 28) + 9 * 3_600_000L), got)
    }
}
