package com.fearmikey.garage.data.importer

import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Number, date, flag and cost-type parsing shared by the importers. */
object ImportValues {

    /**
     * Parses a number written with either decimal separator. When both '.' and ',' appear, the last one is
     * the decimal separator. With only one of them, [decimalComma] decides, except that a lone ',' followed
     * by other than exactly three digits is always a decimal comma ("45,5").
     */
    fun parseNumber(raw: String?, decimalComma: Boolean = false): Double? {
        var s = raw?.trim()?.replace("\u00A0", "")?.replace(" ", "")?.replace("'", "") ?: return null
        s = s.trimStart('+').filter { it.isDigit() || it == '.' || it == ',' || it == '-' }
        if (s.isEmpty() || s == "-") return null
        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        s = when {
            lastDot >= 0 && lastComma >= 0 ->
                if (lastComma > lastDot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            lastComma >= 0 -> {
                val decimals = s.length - lastComma - 1
                val commaCount = s.count { it == ',' }
                if (decimalComma || (commaCount == 1 && decimals != 3)) s.replace(',', '.') else s.replace(",", "")
            }
            lastDot >= 0 && decimalComma && (s.count { it == '.' } > 1 || s.length - lastDot - 1 == 3) ->
                s.replace(".", "")
            else -> s
        }
        return s.toDoubleOrNull()
    }

    private val datePatterns = listOf(
        "yyyy-MM-dd", "dd.MM.yyyy", "d.M.yyyy", "dd.MM.yy", "yyyy/MM/dd", "MM/dd/yyyy", "M/d/yyyy",
        "dd/MM/yyyy", "d/M/yyyy", "dd-MM-yyyy", "MM-dd-yyyy", "yyyyMMdd",
    )

    /** Date patterns offered for manual selection in the generic CSV importer. */
    val selectableDatePatterns: List<String> = listOf(
        "yyyy-MM-dd", "dd.MM.yyyy", "MM/dd/yyyy", "dd/MM/yyyy", "yyyy/MM/dd", "dd-MM-yyyy", "MM-dd-yyyy",
    )

    /** Strips a time part ("2024-03-10 16:01", "2024-03-10T16:01:00") so only the date is parsed. */
    private fun datePart(raw: String): String = raw.trim().substringBefore('T').substringBefore(' ')

    fun parseDate(raw: String?, pattern: String): LocalDate? {
        val text = raw?.let(::datePart)?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            LocalDate.parse(text, DateTimeFormatter.ofPattern(pattern))
        } catch (_: DateTimeParseException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Picks the date pattern that reads the most values in [samples]. For slash dates, a day above 12 in the first
     * position selects dd/MM; otherwise MM/dd comes first (US apps such as Fuelly).
     */
    fun detectDatePattern(samples: List<String>): String? {
        val values = samples.map(::datePart).filter { it.isNotEmpty() }
        if (values.isEmpty()) return null
        val firstFieldOver12 = values.any { v -> v.split('/', '-', '.').firstOrNull()?.toIntOrNull()?.let { it in 13..31 } == true }
        val ordered = if (firstFieldOver12) {
            datePatterns.sortedBy { if (it.startsWith("MM") || it.startsWith("M/")) 1 else 0 }
        } else {
            datePatterns
        }
        // The pattern that reads the most values wins (a stray bad row must not hide the right one); ties keep order.
        var best: String? = null
        var bestCount = 0
        for (pattern in ordered) {
            val count = values.count { parseDate(it, pattern) != null }
            if (count > bestCount) {
                best = pattern
                bestCount = count
            }
        }
        return best
    }

    /** Reads yes/no style flags: 1, true, yes, y, x, full (and a few translations). */
    fun parseFlag(raw: String?): Boolean? {
        val v = raw?.trim()?.lowercase() ?: return null
        return when (v) {
            "1", "true", "yes", "y", "x", "full", "ja", "oui", "si", "sí", "sim", "tak", "da", "evet" -> true
            "0", "false", "no", "n", "", "partial", "nein", "non", "nee", "nie", "não", "nao", "hayır" -> false
            else -> null
        }
    }

    /** Spritmonitor's numeric cost types (export documentation) mapped to their English names. */
    private val spritmonitorCostTypes = mapOf(
        1 to "Maintenance", 2 to "Repair", 3 to "Change tires", 4 to "Change oil", 5 to "Insurance", 6 to "Tax",
        7 to "Supervisory board", 8 to "Tuning", 9 to "Accessories", 10 to "Purchase price", 11 to "Miscellaneous",
        12 to "Care", 13 to "Payment", 14 to "Registration", 15 to "Financing", 16 to "Refund", 17 to "Fine",
        18 to "Parking tax", 19 to "Toll", 20 to "Spare parts",
    )

    fun spritmonitorCostTypeName(raw: String): String =
        raw.trim().toIntOrNull()?.let { spritmonitorCostTypes[it] } ?: raw.trim()

    private val maintenanceKeywords: List<Pair<String, MaintenanceCategory>> = listOf(
        "oil" to MaintenanceCategory.FLUIDS,
        "öl" to MaintenanceCategory.FLUIDS,
        "fluid" to MaintenanceCategory.FLUIDS,
        "tire" to MaintenanceCategory.TIRES,
        "tyre" to MaintenanceCategory.TIRES,
        "reifen" to MaintenanceCategory.TIRES,
        "brake" to MaintenanceCategory.BRAKES,
        "bremse" to MaintenanceCategory.BRAKES,
        "battery" to MaintenanceCategory.BATTERY,
        "batterie" to MaintenanceCategory.BATTERY,
        "filter" to MaintenanceCategory.FILTERS,
        "inspection" to MaintenanceCategory.INSPECTION,
        "supervisory" to MaintenanceCategory.INSPECTION,
        "mot" to MaintenanceCategory.INSPECTION,
        "tüv" to MaintenanceCategory.INSPECTION,
        "tuv" to MaintenanceCategory.INSPECTION,
        "repair" to MaintenanceCategory.REPAIR,
        "reparatur" to MaintenanceCategory.REPAIR,
        "spare part" to MaintenanceCategory.REPAIR,
        "ersatzteil" to MaintenanceCategory.REPAIR,
        "maintenance" to MaintenanceCategory.OTHER,
        "wartung" to MaintenanceCategory.OTHER,
        "service" to MaintenanceCategory.OTHER,
        "tuning" to MaintenanceCategory.OTHER,
        "accessor" to MaintenanceCategory.OTHER,
        "zubehör" to MaintenanceCategory.OTHER,
    )

    /**
     * Classifies a cost type name from another app. Returns the maintenance category and whether the entry is
     * maintenance at all; unknown types and running costs (insurance, tax, parking...) are not maintenance.
     */
    fun classifyCost(typeName: String): Pair<MaintenanceCategory, Boolean> {
        val name = typeName.trim().lowercase()
        val words = name.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        for ((keyword, category) in maintenanceKeywords) {
            val match = if (keyword.length <= 3) keyword in words else name.contains(keyword)
            if (match) return category to true
        }
        return MaintenanceCategory.OTHER to false
    }

    /** Spritmonitor fuel sort codes mapped to a stored fuel grade (FuelGrade name or free text). */
    fun spritmonitorFuelGrade(code: Int?): String? = when (code) {
        1, 2, 3, 4, 25 -> "DIESEL"
        6 -> "REGULAR"
        7 -> "Super"
        8 -> "Super Plus"
        9, 22 -> "100 RON"
        18 -> "PREMIUM"
        20 -> "E10"
        15 -> "E85"
        12 -> "LPG"
        13, 14 -> "CNG"
        16 -> "Two-stroke"
        23 -> "Hydrogen"
        else -> null
    }
}
