package com.fearmikey.garage.data.importer

import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.ui.util.UnitConverter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** User choices that turn a [ParsedImport] into records. */
data class ImportOptions(
    val distanceUnit: ImportDistanceUnit,
    val volumeUnit: ImportVolumeUnit,
    /** Also import running costs and unknown cost types (insurance, tax, tolls...) as "Other" maintenance. */
    val includeOtherCosts: Boolean = false,
)

/** What an import would add, after unit conversion and duplicate removal. */
data class ImportPlan(
    val fuelRecords: List<FuelRecord>,
    val maintenanceRecords: List<MaintenanceRecord>,
    /** Rows that match a record already in Garage (or an earlier row in the same file). */
    val duplicateCount: Int,
    /** Cost rows left out because they are not maintenance and [ImportOptions.includeOtherCosts] is off. */
    val otherCostCount: Int,
    val skippedCount: Int,
) {
    val isEmpty: Boolean get() = fuelRecords.isEmpty() && maintenanceRecords.isEmpty()
}

/**
 * Converts parsed rows to Garage's canonical units (miles, US gallons) and drops duplicates, so importing
 * the same file twice adds nothing the second time. Pure logic, unit tested.
 */
object ImportPlanner {
    private const val UK_GALLON_IN_US_GALLONS = 4.54609 / UnitConverter.LITERS_PER_GALLON

    fun toMiles(value: Double, unit: ImportDistanceUnit): Double = when (unit) {
        ImportDistanceUnit.MILES -> value
        ImportDistanceUnit.KILOMETERS -> UnitConverter.kmToMiles(value)
    }

    fun toUsGallons(value: Double, unit: ImportVolumeUnit): Double = when (unit) {
        ImportVolumeUnit.US_GALLONS -> value
        ImportVolumeUnit.LITERS -> UnitConverter.litersToGallons(value)
        ImportVolumeUnit.UK_GALLONS -> value * UK_GALLON_IN_US_GALLONS
    }

    fun plan(
        parsed: ParsedImport,
        vehicleId: Long,
        options: ImportOptions,
        existingFuel: List<FuelRecord>,
        existingMaintenance: List<MaintenanceRecord>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ImportPlan {
        fun millis(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
        fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

        var duplicates = 0
        val fuelSeen = existingFuel.toMutableList()
        val newFuel = mutableListOf<FuelRecord>()
        for (row in parsed.fuel) {
            val miles = toMiles(row.odometer, options.distanceUnit)
            val gallons = toUsGallons(row.quantity, options.volumeUnit)
            val isDuplicate = fuelSeen.any {
                day(it.date) == row.date && abs(it.mileage - miles) < 1.0 && abs(it.gallons - gallons) < 0.02
            }
            if (isDuplicate) {
                duplicates++
                continue
            }
            val record = FuelRecord(
                vehicleId = vehicleId,
                date = millis(row.date),
                mileage = miles,
                gallons = gallons,
                totalCost = row.totalCost,
                pricePerGallon = if (gallons > 0) row.totalCost / gallons else 0.0,
                isFullTank = row.isFullTank,
                fuelGrade = row.fuelGrade,
            )
            newFuel += record
            fuelSeen += record
        }

        var otherCosts = 0
        val maintenanceSeen = existingMaintenance.toMutableList()
        val newMaintenance = mutableListOf<MaintenanceRecord>()
        for (row in parsed.costs) {
            if (!row.isMaintenance && !options.includeOtherCosts) {
                otherCosts++
                continue
            }
            val isDuplicate = maintenanceSeen.any {
                day(it.date) == row.date && abs(it.cost - row.cost) < 0.005 &&
                    it.description.trim().equals(row.description.trim(), ignoreCase = true)
            }
            if (isDuplicate) {
                duplicates++
                continue
            }
            val record = MaintenanceRecord(
                vehicleId = vehicleId,
                date = millis(row.date),
                mileage = toMiles(row.odometer, options.distanceUnit),
                description = row.description,
                cost = row.cost,
                category = row.category,
            )
            newMaintenance += record
            maintenanceSeen += record
        }

        return ImportPlan(
            fuelRecords = newFuel,
            maintenanceRecords = newMaintenance,
            duplicateCount = duplicates,
            otherCostCount = otherCosts,
            skippedCount = parsed.skipped.size,
        )
    }
}
