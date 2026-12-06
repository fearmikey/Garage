package com.fearmikey.garage.data.importer

/**
 * Detects which app produced an export and parses it into [ParsedImport].
 *
 * Formats were taken from real exports published by their users:
 * - Spritmonitor.de: separate fuelings and costs CSVs (';' delimited, dd.MM.yyyy dates, decimal commas).
 *   Columns are read by position so exports with translated headers still work.
 * - Fuelly (fuelly.com "export"): one CSV with car_name, odometer, gallons/litres, price, fuelup_date...
 * - Fuelio: the full CSV backup with "## Vehicle", "## Log", "## CostCategories" and "## Costs" sections.
 * Anything else falls back to [GenericCsvImporter] with a user-editable column mapping.
 */
object ImportFormatDetector {

    private val spritmonitorDate = Regex("""\d{1,2}\.\d{1,2}\.\d{4}""")
    private val currency = Regex("""[A-Za-z]{3}""")

    fun detect(rows: List<List<String>>, delimiter: Char): ImportSource {
        if (rows.isEmpty()) return ImportSource.GENERIC_CSV
        if (rows.any { it.firstOrNull() == "## Log" } || rows.first().firstOrNull() == "## Vehicle") {
            return ImportSource.FUELIO
        }
        val header = rows.first().map { it.lowercase() }
        if ("fuelup_date" in header && "odometer" in header) return ImportSource.FUELLY
        if (delimiter == ';') {
            val data = rows.drop(1).take(20)
            if (data.isNotEmpty() && data.all { spritmonitorDate.matches(it.getOrElse(0) { "" }) }) {
                if (data.all { it.size >= 11 && currency.matches(it[5]) }) return ImportSource.SPRITMONITOR_FUEL
                if (data.all { it.size in 5..8 && currency.matches(it[4]) }) return ImportSource.SPRITMONITOR_COSTS
            }
        }
        return ImportSource.GENERIC_CSV
    }

    /** Parses a known format. [ImportSource.GENERIC_CSV] needs a mapping: use [GenericCsvImporter] instead. */
    fun parse(source: ImportSource, rows: List<List<String>>): ParsedImport = when (source) {
        ImportSource.SPRITMONITOR_FUEL -> SpritmonitorImporter.parseFuel(rows)
        ImportSource.SPRITMONITOR_COSTS -> SpritmonitorImporter.parseCosts(rows)
        ImportSource.FUELLY -> FuellyImporter.parse(rows)
        ImportSource.FUELIO -> FuelioImporter.parse(rows)
        ImportSource.GENERIC_CSV -> throw ImportFormatException("Generic CSV needs a column mapping")
    }
}

/** Line numbers are 1-based and count the header, matching what a spreadsheet shows. */
private fun lineOf(index: Int) = index + 1

object SpritmonitorImporter {
    private const val DATE = "dd.MM.yyyy"

    fun parseFuel(rows: List<List<String>>): ParsedImport {
        val fuel = mutableListOf<ParsedFuel>()
        val skipped = mutableListOf<SkippedRow>()
        rows.forEachIndexed { index, row ->
            if (index == 0) return@forEachIndexed
            val line = lineOf(index)
            val fuelCode = row.getOrNull(10)?.toIntOrNull()
            val type = row.getOrNull(6)?.toIntOrNull()
            // 19 = electricity, 24 = green electricity, 21 = AdBlue
            if (fuelCode == 19 || fuelCode == 24 || fuelCode == 21) {
                skipped += SkippedRow(line, SkipReason.NOT_FUEL); return@forEachIndexed
            }
            if (type == 0) {
                skipped += SkippedRow(line, SkipReason.NOT_APPLICABLE); return@forEachIndexed
            }
            val date = ImportValues.parseDate(row.getOrNull(0), DATE)
            val odometer = ImportValues.parseNumber(row.getOrNull(1), decimalComma = true)
            val quantity = ImportValues.parseNumber(row.getOrNull(3), decimalComma = true)
            if (date == null || odometer == null || quantity == null || quantity <= 0.0) {
                skipped += SkippedRow(line, SkipReason.UNREADABLE); return@forEachIndexed
            }
            fuel += ParsedFuel(
                line = line,
                date = date,
                odometer = odometer,
                quantity = quantity,
                totalCost = ImportValues.parseNumber(row.getOrNull(4), decimalComma = true) ?: 0.0,
                // 1 = full, 2 = partial, 3 = first fill-up (treated as full)
                isFullTank = type != 2,
                fuelGrade = ImportValues.spritmonitorFuelGrade(fuelCode),
            )
        }
        return ParsedImport(ImportSource.SPRITMONITOR_FUEL, fuel = fuel, skipped = skipped)
    }

    fun parseCosts(rows: List<List<String>>): ParsedImport {
        val costs = mutableListOf<ParsedCost>()
        val skipped = mutableListOf<SkippedRow>()
        rows.forEachIndexed { index, row ->
            if (index == 0) return@forEachIndexed
            val line = lineOf(index)
            val date = ImportValues.parseDate(row.getOrNull(0), DATE)
            val odometer = ImportValues.parseNumber(row.getOrNull(1), decimalComma = true) ?: 0.0
            val cost = ImportValues.parseNumber(row.getOrNull(3), decimalComma = true)
            if (date == null || cost == null) {
                skipped += SkippedRow(line, SkipReason.UNREADABLE); return@forEachIndexed
            }
            val typeName = ImportValues.spritmonitorCostTypeName(row.getOrElse(2) { "" })
            val note = row.getOrElse(5) { "" }.trim()
            val (category, isMaintenance) = ImportValues.classifyCost(typeName)
            costs += ParsedCost(
                line = line,
                date = date,
                odometer = odometer,
                description = describe(typeName, note),
                cost = cost,
                category = category,
                isMaintenance = isMaintenance,
            )
        }
        return ParsedImport(ImportSource.SPRITMONITOR_COSTS, costs = costs, skipped = skipped)
    }
}

/** "Change oil" + "" -> "Change oil"; "Maintenance" + "Front pads" -> "Maintenance: Front pads". */
internal fun describe(type: String, note: String): String = when {
    note.isBlank() -> type.ifBlank { "Imported cost" }
    type.isBlank() || note.equals(type, ignoreCase = true) -> note
    else -> "$type: $note"
}

object FuellyImporter {
    fun parse(rows: List<List<String>>): ParsedImport {
        val header = rows.first().map { it.trim().lowercase() }
        fun col(vararg names: String) = names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } }

        val distanceUnit = when {
            "km" in header -> ImportDistanceUnit.KILOMETERS
            "miles" in header -> ImportDistanceUnit.MILES
            else -> null
        }
        val volumeUnit = when {
            "litres" in header || "liters" in header -> ImportVolumeUnit.LITERS
            "gallons" in header -> ImportVolumeUnit.US_GALLONS
            else -> null
        }
        val odoCol = col("odometer")
        val qtyCol = col("gallons", "litres", "liters")
        val priceCol = col("price")
        val totalCol = col("total", "total_cost", "cost")
        val dateCol = col("fuelup_date")
        val partialCol = col("partial_fuelup")
        if (odoCol == null || qtyCol == null || dateCol == null) {
            throw ImportFormatException("Fuelly export is missing odometer, quantity or date columns")
        }
        val datePattern = ImportValues.detectDatePattern(rows.drop(1).mapNotNull { it.getOrNull(dateCol) })
            ?: "yyyy-MM-dd"

        val fuel = mutableListOf<ParsedFuel>()
        val skipped = mutableListOf<SkippedRow>()
        rows.forEachIndexed { index, row ->
            if (index == 0) return@forEachIndexed
            val line = lineOf(index)
            val date = ImportValues.parseDate(row.getOrNull(dateCol), datePattern)
            val odometer = ImportValues.parseNumber(row.getOrNull(odoCol))
            val quantity = ImportValues.parseNumber(row.getOrNull(qtyCol))
            if (date == null || odometer == null || odometer <= 0.0 || quantity == null || quantity <= 0.0) {
                skipped += SkippedRow(line, SkipReason.UNREADABLE); return@forEachIndexed
            }
            val total = totalCol?.let { ImportValues.parseNumber(row.getOrNull(it)) }
                ?: priceCol?.let { ImportValues.parseNumber(row.getOrNull(it)) }?.let { it * quantity }
                ?: 0.0
            fuel += ParsedFuel(
                line = line,
                date = date,
                odometer = odometer,
                quantity = quantity,
                totalCost = total,
                isFullTank = partialCol?.let { ImportValues.parseFlag(row.getOrNull(it)) } != true,
            )
        }
        val first = rows.getOrNull(1)
        val vehicle = first?.let {
            SourceVehicle(
                name = col("car_name")?.let { c -> it.getOrNull(c) }.orEmpty(),
                model = col("model")?.let { c -> it.getOrNull(c) }.orEmpty(),
            )
        }
        return ParsedImport(ImportSource.FUELLY, fuel = fuel, skipped = skipped, distanceUnit = distanceUnit, volumeUnit = volumeUnit, vehicle = vehicle)
    }
}

object FuelioImporter {
    fun parse(rows: List<List<String>>): ParsedImport {
        val sections = mutableMapOf<String, MutableList<Pair<Int, List<String>>>>()
        var current: String? = null
        rows.forEachIndexed { index, row ->
            val first = row.firstOrNull().orEmpty()
            if (first.startsWith("## ")) {
                current = first.removePrefix("## ").trim()
                sections[current!!] = mutableListOf()
            } else {
                current?.let { sections.getValue(it).add(lineOf(index) to row) }
            }
        }

        val vehicleRows = sections["Vehicle"].orEmpty()
        val vehicleHeader = vehicleRows.firstOrNull()?.second.orEmpty()
        val vehicleRow = vehicleRows.getOrNull(1)?.second
        fun vehicleField(name: String) = vehicleHeader.indexOf(name).takeIf { it >= 0 }?.let { vehicleRow?.getOrNull(it) }.orEmpty()
        val vehicle = vehicleRow?.let {
            SourceVehicle(
                name = vehicleField("Name"),
                make = vehicleField("Make"),
                model = vehicleField("Model"),
                year = vehicleField("Year").toIntOrNull()?.takeIf { y -> y in 1886..2100 },
                vin = vehicleField("VIN"),
            )
        }

        val log = sections["Log"].orEmpty()
        val logHeader = log.firstOrNull()?.second.orEmpty()
        val odoHeader = logHeader.getOrElse(1) { "" }.lowercase()
        val fuelHeader = logHeader.getOrElse(2) { "" }.lowercase()
        val distanceUnit = when {
            "(km)" in odoHeader -> ImportDistanceUnit.KILOMETERS
            "(mi" in odoHeader -> ImportDistanceUnit.MILES
            else -> null
        }
        val volumeUnit = when {
            "litre" in fuelHeader || "liter" in fuelHeader -> ImportVolumeUnit.LITERS
            "gal" in fuelHeader && ("uk" in fuelHeader || "imp" in fuelHeader) -> ImportVolumeUnit.UK_GALLONS
            "gal" in fuelHeader -> ImportVolumeUnit.US_GALLONS
            else -> null
        }

        val fuel = mutableListOf<ParsedFuel>()
        val skipped = mutableListOf<SkippedRow>()
        val logDatePattern = ImportValues.detectDatePattern(log.drop(1).mapNotNull { it.second.getOrNull(0) }) ?: "yyyy-MM-dd"
        log.drop(1).forEach { (line, row) ->
            val date = ImportValues.parseDate(row.getOrNull(0), logDatePattern)
            val odometer = ImportValues.parseNumber(row.getOrNull(1))
            val quantity = ImportValues.parseNumber(row.getOrNull(2))
            if (date == null || odometer == null || quantity == null || quantity <= 0.0) {
                skipped += SkippedRow(line, SkipReason.UNREADABLE); return@forEach
            }
            fuel += ParsedFuel(
                line = line,
                date = date,
                odometer = odometer,
                quantity = quantity,
                totalCost = ImportValues.parseNumber(row.getOrNull(4)) ?: 0.0,
                isFullTank = ImportValues.parseFlag(row.getOrNull(3)) != false,
            )
        }

        val categories = sections["CostCategories"].orEmpty().drop(1)
            .associate { (_, row) -> row.getOrElse(0) { "" } to row.getOrElse(1) { "" } }
        val costRows = sections["Costs"].orEmpty()
        val costHeader = costRows.firstOrNull()?.second.orEmpty()
        fun costIndex(name: String) = costHeader.indexOf(name).takeIf { it >= 0 }
        val titleCol = costIndex("CostTitle") ?: 0
        val dateCol = costIndex("Date") ?: 1
        val odoCol = costIndex("Odo") ?: 2
        val typeCol = costIndex("CostTypeID") ?: 3
        val notesCol = costIndex("Notes") ?: 4
        val amountCol = costIndex("Cost") ?: 5
        val templateCol = costIndex("isTemplate")
        val incomeCol = costIndex("isIncome")
        val costDatePattern = ImportValues.detectDatePattern(costRows.drop(1).mapNotNull { it.second.getOrNull(dateCol) }) ?: "yyyy-MM-dd"
        val costs = mutableListOf<ParsedCost>()
        costRows.drop(1).forEach { (line, row) ->
            if (templateCol?.let { row.getOrNull(it) } == "1" || incomeCol?.let { row.getOrNull(it) } == "1") {
                skipped += SkippedRow(line, SkipReason.NOT_APPLICABLE); return@forEach
            }
            val date = ImportValues.parseDate(row.getOrNull(dateCol), costDatePattern)
            val cost = ImportValues.parseNumber(row.getOrNull(amountCol))
            if (date == null || cost == null) {
                skipped += SkippedRow(line, SkipReason.UNREADABLE); return@forEach
            }
            val title = row.getOrElse(titleCol) { "" }.trim()
            val typeName = categories[row.getOrElse(typeCol) { "" }].orEmpty()
            // Classify by category first; fall back to the entry's own title ("Oil change" filed under "Other").
            val byType = ImportValues.classifyCost(typeName)
            val (category, isMaintenance) = if (byType.second) byType else ImportValues.classifyCost(title)
            costs += ParsedCost(
                line = line,
                date = date,
                odometer = ImportValues.parseNumber(row.getOrNull(odoCol)) ?: 0.0,
                description = describe(title.ifBlank { typeName }, row.getOrElse(notesCol) { "" }.trim()),
                cost = cost,
                category = category,
                isMaintenance = isMaintenance,
            )
        }
        return ParsedImport(
            ImportSource.FUELIO,
            fuel = fuel,
            costs = costs,
            skipped = skipped,
            distanceUnit = distanceUnit,
            volumeUnit = volumeUnit,
            vehicle = vehicle,
        )
    }
}
