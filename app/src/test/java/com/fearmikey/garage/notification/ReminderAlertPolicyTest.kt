package com.fearmikey.garage.notification

import com.fearmikey.garage.data.repository.OverdueRemindFrequency
import com.fearmikey.garage.data.repository.ReminderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class ReminderAlertPolicyTest {

    private val t0 = 1_800_000_000_000L
    private val hour = TimeUnit.HOURS.toMillis(1)
    private val day = TimeUnit.DAYS.toMillis(1)

    private fun overdueAt(time: Long) = ReminderAlertRecord(time, ReminderStatus.OVERDUE)

    private fun alert(
        previous: ReminderAlertRecord?,
        status: ReminderStatus = ReminderStatus.OVERDUE,
        now: Long = t0,
        frequency: OverdueRemindFrequency = OverdueRemindFrequency.DAILY,
        allowRepeat: Boolean = true,
        isShowing: Boolean = false,
    ) = ReminderAlertPolicy.shouldAlert(previous, status, now, frequency, allowRepeat, isShowing)

    @Test
    fun `new item alerts on periodic and immediate checks`() {
        assertTrue(alert(null, ReminderStatus.OVERDUE))
        assertTrue(alert(null, ReminderStatus.UPCOMING))
        assertTrue(alert(null, ReminderStatus.OVERDUE, allowRepeat = false))
        assertTrue(alert(null, ReminderStatus.UPCOMING, allowRepeat = false))
    }

    @Test
    fun `item already showing without a record does not alert`() {
        assertFalse(alert(null, isShowing = true))
    }

    @Test
    fun `immediate check never repeats an alert`() {
        // E.g. a fuel record was added: the overdue item stays quiet, however long ago it alerted.
        assertFalse(alert(overdueAt(t0 - 1), now = t0, allowRepeat = false))
        assertFalse(alert(overdueAt(t0 - 400 * day), now = t0, allowRepeat = false))
        assertFalse(
            alert(ReminderAlertRecord(t0 - 400 * day, ReminderStatus.UPCOMING), ReminderStatus.UPCOMING, allowRepeat = false),
        )
    }

    @Test
    fun `same overdue item within the period does not alert`() {
        assertFalse(alert(overdueAt(t0), now = t0 + 10 * hour))
        assertFalse(alert(overdueAt(t0), now = t0 + 5 * day, frequency = OverdueRemindFrequency.WEEKLY))
        assertFalse(alert(overdueAt(t0), now = t0 + 20 * day, frequency = OverdueRemindFrequency.MONTHLY))
    }

    @Test
    fun `overdue item alerts again once the period passed`() {
        assertTrue(alert(overdueAt(t0), now = t0 + day))
        assertTrue(alert(overdueAt(t0), now = t0 + 7 * day, frequency = OverdueRemindFrequency.WEEKLY))
        assertTrue(alert(overdueAt(t0), now = t0 + 30 * day, frequency = OverdueRemindFrequency.MONTHLY))
    }

    @Test
    fun `period allows a small grace for periodic check drift`() {
        assertTrue(alert(overdueAt(t0), now = t0 + day - hour))
        assertFalse(alert(overdueAt(t0), now = t0 + day - 3 * hour))
        assertTrue(alert(overdueAt(t0), now = t0 + 7 * day - hour, frequency = OverdueRemindFrequency.WEEKLY))
        assertFalse(alert(overdueAt(t0), now = t0 + 6 * day, frequency = OverdueRemindFrequency.WEEKLY))
    }

    @Test
    fun `upcoming item does not repeat its alert`() {
        val upcoming = ReminderAlertRecord(t0, ReminderStatus.UPCOMING)
        assertFalse(alert(upcoming, ReminderStatus.UPCOMING, now = t0 + 40 * day))
    }

    @Test
    fun `upcoming item that becomes overdue alerts, also on an immediate check`() {
        val upcoming = ReminderAlertRecord(t0, ReminderStatus.UPCOMING)
        assertTrue(alert(upcoming, ReminderStatus.OVERDUE, now = t0 + hour))
        assertTrue(alert(upcoming, ReminderStatus.OVERDUE, now = t0 + hour, allowRepeat = false))
    }

    @Test
    fun `resolved item alerts again when it becomes due again`() {
        // The worker deletes the record once the item is no longer due (e.g. it was logged).
        assertTrue(alert(previous = null, now = t0 + hour, allowRepeat = false))
    }

    @Test
    fun `frequency parsing falls back to daily`() {
        assertEquals(OverdueRemindFrequency.DAILY, OverdueRemindFrequency.DEFAULT)
        assertEquals(OverdueRemindFrequency.WEEKLY, OverdueRemindFrequency.fromString("WEEKLY"))
        assertEquals(OverdueRemindFrequency.MONTHLY, OverdueRemindFrequency.fromString("MONTHLY"))
        assertEquals(OverdueRemindFrequency.DAILY, OverdueRemindFrequency.fromString(null))
        assertEquals(OverdueRemindFrequency.DAILY, OverdueRemindFrequency.fromString("bogus"))
    }
}
