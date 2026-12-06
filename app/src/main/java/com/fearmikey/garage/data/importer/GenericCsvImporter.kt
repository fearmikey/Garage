package com.fearmikey.garage.data.importer

/** Fuel fields a generic CSV column can be mapped to. */
enum class ImportField(val required: Boolean) {
    DATE(true),
    ODOMETER(true),
    QUANTITY(true),
    TOTAL_COST(false),
    UNIT_PRICE(false),
    FULL_TANK(false),
    PARTIAL_FILL(false),
    FUEL_GRADE(false),
}

/** Column index per field (null = not mapped) plus the date pattern to read the date column with. */
data class ColumnMapping(
    val columns: Map<ImportField, Int?> = emptyMap(),
    val datePattern: String? = null,
) {
    operator fun get(field: ImportField): Int? = columns[field]
    fun with(field: ImportField, column: Int?) = copy(columns = columns + (field to column))
    val isComplete: Boolean get() = ImportField.entries.filter { it.required }.all { columns[it] != null }
}

/** Fuel-log import from any CSV with a header row, using a [ColumnMapping]. */
object GenericCsvImporter {

    private val hints: Map<ImportField, List<String>> = mapOf(
        ImportField.DATE to listOf("date", "datum", "fecha", "data", "tarih", "день", "дата", "日期", "day"),
        ImportField.ODOMETER to listOf("odometer", "odo", "mileage", "kilometerstand", "km-stand", "kilometrage", "kilométrage", "cuentakilómetros", "chilometraggio", "quilometragem", "kilometerstand", "licznik", "пробег", "kilometre", "里程", "kilometer"),
        ImportField.QUANTITY to listOf("quantity", "gallons", "litres", "liters", "volume", "menge", "fuel amount", "amount of fuel", "fuel (", "liter", "litros", "litri", "cantidad", "ilość", "объем", "объём", "литр", "加油量"),
        ImportField.TOTAL_COST to listOf("total cost", "total price", "total", "cost", "gesamtpreis", "kosten", "betrag", "amount", "coût", "costo", "custo", "importe", "koszt", "стоимость", "сумма", "tutar", "金额", "费用"),
        ImportField.UNIT_PRICE to listOf("price per", "unit price", "price/", "volumeprice", "preis pro", "literpreis", "prix", "precio", "prezzo", "preço", "cena", "цена", "fiyat", "单价", "price"),
        ImportField.FULL_TANK to listOf("full", "voll", "plein", "lleno", "pieno", "cheio", "pełny", "полный", "dolu", "加满"),
        ImportField.PARTIAL_FILL to listOf("partial", "teil", "partiel", "parcial", "parziale", "częściowe", "частичн", "kısmi"),
        ImportField.FUEL_GRADE to listOf("fuel type", "fuel grade", "grade", "kraftstoff", "sorte", "carburant", "combustible", "carburante", "combustível", "paliwo", "топливо", "yakıt", "燃油"),
    )

    /** Guesses a mapping from header names; each column is used at most once. */
    fun guessMapping(header: List<String>, sampleRows: List<List<String>>): ColumnMapping {
        val lower = header.map { it.trim().lowercase() }
        val used = mutableSetOf<Int>()
        val columns = mutableMapOf<ImportField, Int?>()
        for (field in ImportField.entries) {
            val index = hints.getValue(field).firstNotNullOfOrNull { hint ->
                lower.indices.firstOrNull { it !in used && lower[it].contains(hint) }
            }
            if (index != null) used += index
            columns[field] = index
        }
        val dateCol = columns[ImportField.DATE]
        val pattern = dateCol?.let { c -> ImportValues.detectDatePattern(sampleRows.mapNotNull { it.getOrNull(c) }) }
        return ColumnMapping(columns, pattern)
    }

    /**
     * Parses data rows (everything after the header) with [mapping]. Total cost comes from the total column,
     * or unit price x quantity when only a unit price is mapped.
     */
    fun parse(rows: List<List<String>>, mapping: ColumnMapping, decimalComma: Boolean): ParsedImport {
        if (!mapping.isComplete) throw ImportFormatException("Date, odometer and quantity columns must be mapped")
        val dateCol = mapping[ImportField.DATE]!!
        val odoCol = mapping[ImportField.ODOMETER]!!
        val qtyCol = mapping[ImportField.QUANTITY]!!
        val pattern = mapping.datePattern
            ?: ImportValues.detectDatePattern(rows.drop(1).mapNotNull { it.getOrNull(dateCol) })
            ?: "yyyy-MM-dd"

        val fuel = mutableListOf<ParsedFuel>()
        val skipped = mutableListOf<SkippedRow>()
        rows.forEachIndexed { index, row ->
            if (index == 0) return@forEachIndexed
            val line = index + 1
            val date = ImportValues.parseDate(row.getOrNull(dateCol), pattern)
            val odometer = ImportValues.parseNumber(row.getOrNull(odoCol), decimalComma)
            val quantity = ImportValues.parseNumber(row.getOrNull(qtyCol), decimalComma)
            if (date == null || odometer == null || quantity == null || quantity <= 0.0) {
                skipped += SkippedRow(line, SkipReason.UNREADABLE); return@forEachIndexed
            }
            val total = mapping[ImportField.TOTAL_COST]?.let { ImportValues.parseNumber(row.getOrNull(it), decimalComma) }
                ?: mapping[ImportField.UNIT_PRICE]?.let { ImportValues.parseNumber(row.getOrNull(it), decimalComma) }?.let { it * quantity }
                ?: 0.0
            val full = mapping[ImportField.FULL_TANK]?.let { ImportValues.parseFlag(row.getOrNull(it)) }
            val partial = mapping[ImportField.PARTIAL_FILL]?.let { ImportValues.parseFlag(row.getOrNull(it)) }
            fuel += ParsedFuel(
                line = line,
                date = date,
                odometer = odometer,
                quantity = quantity,
                totalCost = total,
                isFullTank = when {
                    full != null -> full
                    partial != null -> !partial
                    else -> true
                },
                fuelGrade = mapping[ImportField.FUEL_GRADE]?.let { row.getOrNull(it) }?.takeIf { it.isNotBlank() },
            )
        }
        return ParsedImport(ImportSource.GENERIC_CSV, fuel = fuel, skipped = skipped)
    }
}
