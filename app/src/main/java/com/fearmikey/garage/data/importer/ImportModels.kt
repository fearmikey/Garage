package com.fearmikey.garage.data.importer

import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import java.time.LocalDate

/** Apps whose export files Garage can read. */
enum class ImportSource {
    SPRITMONITOR_FUEL,
    SPRITMONITOR_COSTS,
    FUELLY,
    FUELIO,
    GENERIC_CSV,
}

enum class ImportDistanceUnit { KILOMETERS, MILES }

enum class ImportVolumeUnit { LITERS, US_GALLONS, UK_GALLONS }

/** One fill-up as written in the source file, still in the source's units. */
data class ParsedFuel(
    val line: Int,
    val date: LocalDate,
    val odometer: Double,
    val quantity: Double,
    val totalCost: Double,
    val isFullTank: Boolean = true,
    /** A stored fuel grade value (FuelGrade name or free text), or null. */
    val fuelGrade: String? = null,
)

/** One service or expense entry as written in the source file. */
data class ParsedCost(
    val line: Int,
    val date: LocalDate,
    val odometer: Double,
    val description: String,
    val cost: Double,
    val category: MaintenanceCategory,
    /** False for running costs that are not maintenance (insurance, tax, tolls, parking, fines...) or unknown types. */
    val isMaintenance: Boolean,
)

enum class SkipReason {
    /** Date, odometer or quantity could not be read. */
    UNREADABLE,
    /** Electric charging or AdBlue entries, which are not fuel fill-ups. */
    NOT_FUEL,
    /** Entries the source app itself marks invalid, templates, or income. */
    NOT_APPLICABLE,
}

data class SkippedRow(val line: Int, val reason: SkipReason)

/** Vehicle details found in the file, used to pre-fill a new vehicle. */
data class SourceVehicle(
    val name: String = "",
    val make: String = "",
    val model: String = "",
    val year: Int? = null,
    val vin: String = "",
)

data class ParsedImport(
    val source: ImportSource,
    val fuel: List<ParsedFuel> = emptyList(),
    val costs: List<ParsedCost> = emptyList(),
    val skipped: List<SkippedRow> = emptyList(),
    /** Units stated by the file itself; null when the format doesn't say (the user must choose). */
    val distanceUnit: ImportDistanceUnit? = null,
    val volumeUnit: ImportVolumeUnit? = null,
    val vehicle: SourceVehicle? = null,
)

/** Raised when a file is not in any supported format, or a mapping misses a required column. */
class ImportFormatException(message: String) : Exception(message)
