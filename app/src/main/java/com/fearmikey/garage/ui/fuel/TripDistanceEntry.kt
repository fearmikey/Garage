package com.fearmikey.garage.ui.fuel

import com.fearmikey.garage.ui.util.parseToIntOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * One odometer reading the app knows about for a vehicle: the same maintenance, fuel, and charging
 * records that make up its "last odometer" (see MaintenanceDao.getLatestMileageForVehicle).
 * [fuelRecordId] is set for fuel records so the record being edited can be left out.
 */
data class OdometerReading(
    val date: Long,
    /** Canonical miles, as stored in the database. */
    val mileage: Double,
    val fuelRecordId: Long? = null,
)

/**
 * The odometer reading a trip distance is added to when logging a fill-up by distance (issue #57).
 *
 * - New fill-up ([editing] null): the highest reading dated on or before [date]'s day, which for
 *   a fill-up dated today is the vehicle's last odometer reading.
 * - Editing [editing]: the highest reading dated before [date]'s day, plus readings on that same day
 *   that are lower than the record's own odometer (same-day readings carry no time of day, so the
 *   odometer decides their order). The record itself is never its own base.
 *
 * Returns null when there is no earlier reading: the first fill-up needs a real odometer reading.
 */
internal fun tripBaseMileage(
    readings: List<OdometerReading>,
    date: Long,
    editing: OdometerReading? = null,
    zone: ZoneId = ZoneId.systemDefault(),
): Double? {
    val day = date.toLocalDate(zone)
    return readings
        .asSequence()
        .filter { (editing == null) || (editing.fuelRecordId == null) || (it.fuelRecordId != editing.fuelRecordId) }
        .filter { reading ->
            val readingDay = reading.date.toLocalDate(zone)
            when {
                readingDay.isBefore(day) -> true
                readingDay.isAfter(day) -> false
                editing == null -> true
                else -> reading.mileage < editing.mileage
            }
        }
        .maxOfOrNull { it.mileage }
}

/**
 * The odometer value (in the display unit) a trip distance produces: the base reading shown in the
 * display unit plus the distance typed. Null when either part is missing.
 */
internal fun tripResultDisplayOdometer(baseDisplayOdometer: Int?, tripDistance: String): Int? {
    val distance = tripDistance.parseToIntOrNull() ?: return null
    if (baseDisplayOdometer == null) return null
    return baseDisplayOdometer + distance
}

private fun Long.toLocalDate(zone: ZoneId): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
