package com.fearmikey.garage.widget

import com.fearmikey.garage.data.repository.ReminderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class WidgetLogicTest {

    private val zone: ZoneId = ZoneOffset.UTC
    private fun millis(date: String, hour: Int = 12): Long =
        LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun resolveVehicle_prefersStoredThenDefaultThenFirst() {
        val ids = listOf(1L, 2L, 3L)
        assertEquals(3L, resolveWidgetVehicleId(ids, storedId = 3L, defaultId = 2L))
        assertEquals(2L, resolveWidgetVehicleId(ids, storedId = 99L, defaultId = 2L))
        assertEquals(1L, resolveWidgetVehicleId(ids, storedId = null, defaultId = 99L))
        assertNull(resolveWidgetVehicleId(emptyList(), storedId = 1L, defaultId = 1L))
    }

    @Test
    fun nextSelection_withAll_cyclesThroughAllVehiclesAndBack() {
        val ids = listOf(5L, 7L)
        assertEquals(5L, nextWidgetVehicleSelection(ids, current = null, allowAll = true))
        assertEquals(7L, nextWidgetVehicleSelection(ids, current = 5L, allowAll = true))
        assertNull(nextWidgetVehicleSelection(ids, current = 7L, allowAll = true))
        // A deleted vehicle counts as "All", so the next tap shows the first vehicle.
        assertEquals(5L, nextWidgetVehicleSelection(ids, current = 42L, allowAll = true))
    }

    @Test
    fun nextSelection_singleVehicleWidget_wraps() {
        val ids = listOf(5L, 7L, 9L)
        assertEquals(7L, nextWidgetVehicleSelection(ids, current = 5L, allowAll = false))
        assertEquals(5L, nextWidgetVehicleSelection(ids, current = 9L, allowAll = false))
        assertEquals(5L, nextWidgetVehicleSelection(ids, current = null, allowAll = false))
        assertNull(nextWidgetVehicleSelection(emptyList(), current = null, allowAll = false))
    }

    @Test
    fun dueDelta_computesDistanceAndCalendarDays() {
        val now = millis("2026-12-10", hour = 23)
        val delta = dueDelta(nextDueMileage = 50_500.0, nextDueDate = millis("2026-12-22", hour = 1), currentMileage = 50_000.0, nowMillis = now, zone = zone)
        assertEquals(500.0, delta.distanceLeft!!, 0.001)
        assertEquals(12L, delta.daysLeft)

        val overdue = dueDelta(nextDueMileage = 49_000.0, nextDueDate = millis("2026-12-07"), currentMileage = 50_000.0, nowMillis = now, zone = zone)
        assertEquals(-1_000.0, overdue.distanceLeft!!, 0.001)
        assertEquals(-3L, overdue.daysLeft)
    }

    @Test
    fun dueDelta_withoutMileage_hasNoDistance() {
        val delta = dueDelta(nextDueMileage = 50_500.0, nextDueDate = null, currentMileage = null, nowMillis = millis("2026-12-10"), zone = zone)
        assertNull(delta.distanceLeft)
        assertNull(delta.daysLeft)
    }

    private data class Row(val name: String, override val status: ReminderStatus, override val delta: DueDelta) : SortableReminder

    @Test
    fun sortReminders_overdueFirstThenMostUrgent() {
        val rows = listOf(
            Row("upcoming in 10 days", ReminderStatus.UPCOMING, DueDelta(null, 10)),
            Row("upcoming 40 mi", ReminderStatus.UPCOMING, DueDelta(40.0, 30)),
            Row("overdue 2 days", ReminderStatus.OVERDUE, DueDelta(null, -2)),
            Row("upcoming unknown", ReminderStatus.UPCOMING, DueDelta(null, null)),
            Row("overdue 2000 mi", ReminderStatus.OVERDUE, DueDelta(-2_000.0, null)),
        )
        assertEquals(
            listOf("overdue 2000 mi", "overdue 2 days", "upcoming 40 mi", "upcoming in 10 days", "upcoming unknown"),
            sortReminders(rows).map { it.name },
        )
    }

    @Test
    fun countReminders_ignoresOk() {
        val counts = countReminders(listOf(ReminderStatus.OVERDUE, ReminderStatus.UPCOMING, ReminderStatus.UPCOMING, ReminderStatus.OK))
        assertEquals(ReminderCounts(overdue = 1, upcoming = 2), counts)
        assertEquals(3, counts.total)
    }

    @Test
    fun widgetTier_followsLauncherCells() {
        assertEquals(WidgetTier.TINY, widgetTier(57f, 50f))
        assertEquals(WidgetTier.TINY, widgetTier(57f, 180f))
        assertEquals(WidgetTier.ROW, widgetTier(250f, 50f))
        assertEquals(WidgetTier.COMPACT, widgetTier(180f, 110f))
        assertEquals(WidgetTier.FULL, widgetTier(250f, 180f))
    }
}
