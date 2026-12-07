package com.fearmikey.garage.ui.fuel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TripDistanceEntryTest {

    private val zone: ZoneId = ZoneId.of("America/Chicago")

    private fun day(year: Int, month: Int, dayOfMonth: Int, hour: Int = 0): Long =
        LocalDate.of(year, month, dayOfMonth).atStartOfDay(zone).plusHours(hour.toLong()).toInstant().toEpochMilli()

    @Test
    fun noEarlierReading_isUnavailable() {
        assertNull(tripBaseMileage(emptyList(), day(2026, 12, 6), zone = zone))
    }

    @Test
    fun onlyLaterReadings_isUnavailable() {
        val readings = listOf(OdometerReading(day(2026, 12, 10), 12_000.0))
        assertNull(tripBaseMileage(readings, day(2026, 12, 6), zone = zone))
    }

    @Test
    fun newFillUp_usesHighestReadingAcrossRecordTypes() {
        val readings = listOf(
            OdometerReading(day(2026, 11, 1), 10_000.0, fuelRecordId = 1),
            OdometerReading(day(2026, 11, 20), 10_450.0), // maintenance
            OdometerReading(day(2026, 11, 25), 10_300.0), // charging, lower than the oil change
        )
        assertEquals(10_450.0, tripBaseMileage(readings, day(2026, 12, 6, hour = 15), zone = zone)!!, 0.0)
    }

    @Test
    fun newFillUp_includesReadingsFromTheSameDay() {
        val readings = listOf(
            OdometerReading(day(2026, 12, 1), 10_000.0, fuelRecordId = 1),
            OdometerReading(day(2026, 12, 6, hour = 8), 10_200.0), // maintenance logged this morning
        )
        assertEquals(10_200.0, tripBaseMileage(readings, day(2026, 12, 6, hour = 18), zone = zone)!!, 0.0)
    }

    @Test
    fun newFillUp_backdated_ignoresLaterReadings() {
        val readings = listOf(
            OdometerReading(day(2026, 11, 1), 10_000.0, fuelRecordId = 1),
            OdometerReading(day(2026, 12, 1), 10_800.0, fuelRecordId = 2),
        )
        assertEquals(10_000.0, tripBaseMileage(readings, day(2026, 11, 15), zone = zone)!!, 0.0)
    }

    @Test
    fun editing_usesLatestReadingBeforeTheRecordNotTheNewest() {
        val edited = OdometerReading(day(2026, 11, 15), 10_400.0, fuelRecordId = 2)
        val readings = listOf(
            OdometerReading(day(2026, 11, 1), 10_000.0, fuelRecordId = 1),
            edited,
            OdometerReading(day(2026, 12, 1), 10_800.0, fuelRecordId = 3),
        )
        assertEquals(10_000.0, tripBaseMileage(readings, edited.date, editing = edited, zone = zone)!!, 0.0)
    }

    @Test
    fun editing_neverUsesTheRecordItself() {
        val edited = OdometerReading(day(2026, 11, 1), 10_000.0, fuelRecordId = 1)
        assertNull(tripBaseMileage(listOf(edited), edited.date, editing = edited, zone = zone))
    }

    @Test
    fun editing_sameDayReadings_orderedByOdometer() {
        val edited = OdometerReading(day(2026, 11, 15), 10_400.0, fuelRecordId = 2)
        val readings = listOf(
            OdometerReading(day(2026, 11, 1), 10_000.0, fuelRecordId = 1),
            OdometerReading(day(2026, 11, 15), 10_250.0), // earlier the same day
            edited,
            OdometerReading(day(2026, 11, 15), 10_600.0, fuelRecordId = 3), // later the same day
        )
        assertEquals(10_250.0, tripBaseMileage(readings, edited.date, editing = edited, zone = zone)!!, 0.0)
    }

    @Test
    fun editing_withChangedDate_usesTheNewDate() {
        val edited = OdometerReading(day(2026, 11, 15), 10_400.0, fuelRecordId = 2)
        val readings = listOf(
            OdometerReading(day(2026, 11, 1), 10_000.0, fuelRecordId = 1),
            edited,
            OdometerReading(day(2026, 12, 1), 10_800.0, fuelRecordId = 3),
        )
        assertEquals(10_800.0, tripBaseMileage(readings, day(2026, 12, 5), editing = edited, zone = zone)!!, 0.0)
    }

    @Test
    fun resultIsBasePlusDistance() {
        assertEquals(10_317, tripResultDisplayOdometer(10_000, "317"))
        assertEquals(10_000, tripResultDisplayOdometer(10_000, "0"))
    }

    @Test
    fun resultMissingWithoutBaseOrDistance() {
        assertNull(tripResultDisplayOdometer(null, "317"))
        assertNull(tripResultDisplayOdometer(10_000, ""))
    }
}
