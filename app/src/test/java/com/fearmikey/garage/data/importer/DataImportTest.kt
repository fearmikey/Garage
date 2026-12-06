package com.fearmikey.garage.data.importer

import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class DataImportTest {

    private fun rows(name: String): Pair<List<List<String>>, Char> {
        val bytes = javaClass.classLoader!!.getResourceAsStream("import/$name")!!.readBytes()
        val text = CsvReader.decode(bytes)
        val delimiter = CsvReader.detectDelimiter(text)
        return CsvReader.parse(text, delimiter) to delimiter
    }

    private fun load(name: String): ParsedImport {
        val (rows, delimiter) = rows(name)
        return ImportFormatDetector.parse(ImportFormatDetector.detect(rows, delimiter), rows)
    }

    // --- CSV reader ---

    @Test
    fun csvReader_handlesQuotesEmbeddedDelimitersAndCrLf() {
        val rows = CsvReader.parse("a,\"b, c\",\"say \"\"hi\"\"\"\r\n\r\n1,2,3\n", ',')
        assertEquals(listOf(listOf("a", "b, c", "say \"hi\""), listOf("1", "2", "3")), rows)
    }

    @Test
    fun csvReader_detectsDelimiter() {
        assertEquals(';', CsvReader.detectDelimiter("Date;Odometer;Trip\n"))
        assertEquals(',', CsvReader.detectDelimiter("\"a;b\",c,d\n"))
        assertEquals('\t', CsvReader.detectDelimiter("a\tb\tc\n"))
    }

    @Test
    fun csvReader_decodesBomAndLatin1() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Datum".toByteArray()
        assertEquals("Datum", CsvReader.decode(bom))
        val latin1 = "Währung".toByteArray(Charsets.ISO_8859_1)
        assertEquals("Währung", CsvReader.decode(latin1))
        assertEquals("Währung", CsvReader.decode("Währung".toByteArray(Charsets.UTF_8)))
    }

    // --- values ---

    @Test
    fun parseNumber_handlesBothDecimalSeparators() {
        assertEquals(12200.0, ImportValues.parseNumber("12200,00", decimalComma = true)!!, 1e-9)
        assertEquals(1234.56, ImportValues.parseNumber("1.234,56")!!, 1e-9)
        assertEquals(1234.56, ImportValues.parseNumber("1,234.56")!!, 1e-9)
        assertEquals(45.5, ImportValues.parseNumber("45,5")!!, 1e-9)
        assertEquals(1234.0, ImportValues.parseNumber("1,234")!!, 1e-9)
        assertEquals(1234.0, ImportValues.parseNumber("1.234", decimalComma = true)!!, 1e-9)
        assertEquals(3.499, ImportValues.parseNumber("$3.499")!!, 1e-9)
        assertNull(ImportValues.parseNumber(""))
        assertNull(ImportValues.parseNumber("abc"))
    }

    @Test
    fun detectDatePattern_prefersDayFirstOnlyWhenNeeded() {
        assertEquals("MM/dd/yyyy", ImportValues.detectDatePattern(listOf("03/15/2024", "03/02/2024")))
        assertEquals("dd/MM/yyyy", ImportValues.detectDatePattern(listOf("15/03/2024", "02/03/2024")))
        assertEquals("yyyy-MM-dd", ImportValues.detectDatePattern(listOf("2024-03-10 16:01")))
        assertEquals("dd.MM.yyyy", ImportValues.detectDatePattern(listOf("08.01.2024")))
    }

    @Test
    fun classifyCost_separatesMaintenanceFromRunningCosts() {
        assertEquals(MaintenanceCategory.FLUIDS to true, ImportValues.classifyCost("Change oil"))
        assertEquals(MaintenanceCategory.TIRES to true, ImportValues.classifyCost("Change tires"))
        assertEquals(MaintenanceCategory.INSPECTION to true, ImportValues.classifyCost("MOT"))
        assertEquals(MaintenanceCategory.INSPECTION to true, ImportValues.classifyCost("Supervisory board"))
        assertEquals(MaintenanceCategory.REPAIR to true, ImportValues.classifyCost("Repair"))
        assertFalse(ImportValues.classifyCost("Insurance").second)
        assertFalse(ImportValues.classifyCost("Parking tax").second)
        assertFalse(ImportValues.classifyCost("Purchase price").second)
        // "mot" must match the whole word only
        assertFalse(ImportValues.classifyCost("Motorway toll").second)
    }

    // --- Spritmonitor ---

    @Test
    fun spritmonitorFuelings_areDetectedAndParsed() {
        val (rows, delimiter) = rows("spritmonitor_fuelings.csv")
        assertEquals(ImportSource.SPRITMONITOR_FUEL, ImportFormatDetector.detect(rows, delimiter))
        val parsed = load("spritmonitor_fuelings.csv")
        assertEquals(4, parsed.fuel.size)
        val first = parsed.fuel.first()
        assertEquals(LocalDate.of(2024, 1, 8), first.date)
        assertEquals(12200.0, first.odometer, 1e-9)
        assertEquals(45.0, first.quantity, 1e-9)
        assertEquals(82.80, first.totalCost, 1e-9)
        assertTrue(first.isFullTank)
        assertEquals("Super", first.fuelGrade)
        assertFalse(parsed.fuel[1].isFullTank) // type 2 = partial
        assertTrue(parsed.fuel[3].isFullTank) // type 3 = first fill-up
        // The electricity row (fuel sort 19) is not a fuel fill-up.
        assertEquals(listOf(SkippedRow(6, SkipReason.NOT_FUEL)), parsed.skipped)
        assertNull(parsed.distanceUnit)
    }

    @Test
    fun spritmonitorFuelings_withTranslatedHeaders_areDetectedByStructure() {
        val text = "Datum;Kilometerstand;Strecke;Menge;Gesamtpreis;Währung;Typ;Reifen;Straßen;Fahrweise;Kraftstoff;Bemerkung\n" +
            "08.01.2024;12200,00;550,00;45,00;82,80;\"EUR\";1;2;10;2;1;\"\"\n"
        val rows = CsvReader.parse(text, ';')
        assertEquals(ImportSource.SPRITMONITOR_FUEL, ImportFormatDetector.detect(rows, ';'))
        assertEquals("DIESEL", SpritmonitorImporter.parseFuel(rows).fuel.single().fuelGrade)
    }

    @Test
    fun spritmonitorCosts_areDetectedAndClassified() {
        val (rows, delimiter) = rows("spritmonitor_costs.csv")
        assertEquals(ImportSource.SPRITMONITOR_COSTS, ImportFormatDetector.detect(rows, delimiter))
        val costs = load("spritmonitor_costs.csv").costs
        assertEquals(3, costs.size)
        assertEquals("Maintenance: Demo demo", costs[0].description)
        assertTrue(costs[0].isMaintenance)
        assertEquals("Change oil", costs[1].description)
        assertEquals(MaintenanceCategory.FLUIDS, costs[1].category)
        assertFalse(costs[2].isMaintenance) // purchase price
        assertEquals(5000.0, costs[2].cost, 1e-9)
    }

    @Test
    fun spritmonitorCosts_numericTypesUseTheDocumentedNames() {
        val rows = CsvReader.parse("Date;Odometer;Cost type;Total price;Currency;Note\n05.01.2024;100;4;25,00;EUR;\n", ';')
        val cost = SpritmonitorImporter.parseCosts(rows).costs.single()
        assertEquals("Change oil", cost.description)
        assertEquals(MaintenanceCategory.FLUIDS, cost.category)
    }

    // --- Fuelly ---

    @Test
    fun fuellyMetricExport_readsUnitsAndPartialFlag() {
        val (rows, delimiter) = rows("fuelly_metric.csv")
        assertEquals(ImportSource.FUELLY, ImportFormatDetector.detect(rows, delimiter))
        val parsed = load("fuelly_metric.csv")
        assertEquals(ImportDistanceUnit.KILOMETERS, parsed.distanceUnit)
        assertEquals(ImportVolumeUnit.LITERS, parsed.volumeUnit)
        assertEquals(3, parsed.fuel.size)
        val first = parsed.fuel.first()
        assertEquals(LocalDate.of(2024, 1, 3), first.date)
        assertEquals(222998.0, first.odometer, 1e-9)
        assertEquals(31.139 * 1.139, first.totalCost, 1e-9) // price is per litre
        assertFalse(parsed.fuel[1].isFullTank)
        assertEquals("My SX4", parsed.vehicle?.name)
    }

    @Test
    fun fuellyUsExport_readsMonthFirstDates() {
        val parsed = load("fuelly_us.csv")
        assertEquals(ImportDistanceUnit.MILES, parsed.distanceUnit)
        assertEquals(ImportVolumeUnit.US_GALLONS, parsed.volumeUnit)
        assertEquals(LocalDate.of(2024, 3, 15), parsed.fuel.first().date)
    }

    // --- Fuelio ---

    @Test
    fun fuelioBackup_readsLogCostsAndVehicle() {
        val parsed = load("fuelio_backup.csv")
        assertEquals(ImportSource.FUELIO, parsed.source)
        assertEquals(ImportDistanceUnit.MILES, parsed.distanceUnit)
        assertEquals(ImportVolumeUnit.LITERS, parsed.volumeUnit)
        assertEquals(SourceVehicle(name = "Daily", make = "Skoda", model = "Octavia", year = 2015), parsed.vehicle)

        assertEquals(2, parsed.fuel.size)
        assertEquals(LocalDate.of(2024, 3, 10), parsed.fuel[0].date)
        assertEquals(61.58, parsed.fuel[0].totalCost, 1e-9)
        assertFalse(parsed.fuel[1].isFullTank)

        val costs = parsed.costs
        assertEquals(4, costs.size) // the template row is skipped
        assertEquals("Annual service: Oil and filters", costs[0].description)
        assertTrue(costs[0].isMaintenance)
        assertFalse(costs[1].isMaintenance) // parking
        assertEquals(MaintenanceCategory.INSPECTION, costs[2].category)
        // Filed under "Other" but the title says oil: classified by title.
        assertEquals(MaintenanceCategory.FLUIDS, costs[3].category)
        assertTrue(costs[3].isMaintenance)
        assertEquals(listOf(SkippedRow(20, SkipReason.NOT_APPLICABLE)), parsed.skipped.filter { it.reason == SkipReason.NOT_APPLICABLE })
    }

    // --- generic CSV ---

    @Test
    fun genericCsv_guessesMappingAndParsesDecimalCommas() {
        val (rows, delimiter) = rows("generic_semicolon.csv")
        assertEquals(ImportSource.GENERIC_CSV, ImportFormatDetector.detect(rows, delimiter))
        val mapping = GenericCsvImporter.guessMapping(rows.first(), rows.drop(1))
        assertEquals(0, mapping[ImportField.DATE])
        assertEquals(1, mapping[ImportField.ODOMETER])
        assertEquals(2, mapping[ImportField.QUANTITY])
        assertEquals(3, mapping[ImportField.TOTAL_COST])
        assertEquals(4, mapping[ImportField.FULL_TANK])
        assertEquals("dd.MM.yyyy", mapping.datePattern)

        val parsed = GenericCsvImporter.parse(rows, mapping, decimalComma = true)
        assertEquals(2, parsed.fuel.size)
        assertEquals(1234.0, parsed.fuel[0].odometer, 1e-9)
        assertEquals(40.5, parsed.fuel[0].quantity, 1e-9)
        assertTrue(parsed.fuel[0].isFullTank)
        assertFalse(parsed.fuel[1].isFullTank)
        assertEquals(listOf(SkippedRow(4, SkipReason.UNREADABLE)), parsed.skipped)
    }

    @Test(expected = ImportFormatException::class)
    fun genericCsv_requiresDateOdometerAndQuantity() {
        GenericCsvImporter.parse(listOf(listOf("a")), ColumnMapping(), decimalComma = false)
    }

    @Test
    fun genericCsv_computesTotalFromUnitPrice() {
        val rows = listOf(listOf("date", "odo", "qty", "price"), listOf("2024-01-01", "100", "10", "1.5"))
        val mapping = ColumnMapping(
            mapOf(ImportField.DATE to 0, ImportField.ODOMETER to 1, ImportField.QUANTITY to 2, ImportField.UNIT_PRICE to 3),
        )
        assertEquals(15.0, GenericCsvImporter.parse(rows, mapping, decimalComma = false).fuel.single().totalCost, 1e-9)
    }

    // --- planner ---

    @Test
    fun planner_convertsToCanonicalUnitsAndPricePerGallon() {
        val parsed = load("spritmonitor_fuelings.csv")
        val plan = ImportPlanner.plan(
            parsed, vehicleId = 7, options = ImportOptions(ImportDistanceUnit.KILOMETERS, ImportVolumeUnit.LITERS),
            existingFuel = emptyList(), existingMaintenance = emptyList(), zone = ZoneOffset.UTC,
        )
        assertEquals(4, plan.fuelRecords.size)
        val record = plan.fuelRecords.first()
        assertEquals(7L, record.vehicleId)
        assertEquals(12200.0 / 1.609344, record.mileage, 1e-6)
        assertEquals(45.0 / 3.785411784, record.gallons, 1e-6)
        assertEquals(82.80 / record.gallons, record.pricePerGallon, 1e-6)
        assertEquals(LocalDate.of(2024, 1, 8).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), record.date)
        assertEquals(1, plan.skippedCount)
    }

    @Test
    fun planner_ukGallons() {
        assertEquals(1.200950, ImportPlanner.toUsGallons(1.0, ImportVolumeUnit.UK_GALLONS), 1e-5)
    }

    @Test
    fun planner_skipsRecordsAlreadyInGarage_soReimportAddsNothing() {
        val parsed = load("fuelio_backup.csv")
        val options = ImportOptions(ImportDistanceUnit.MILES, ImportVolumeUnit.LITERS)
        val first = ImportPlanner.plan(parsed, 1, options, emptyList(), emptyList(), ZoneOffset.UTC)
        assertEquals(2, first.fuelRecords.size)
        assertEquals(3, first.maintenanceRecords.size)
        assertEquals(1, first.otherCostCount)

        val second = ImportPlanner.plan(parsed, 1, options, first.fuelRecords, first.maintenanceRecords, ZoneOffset.UTC)
        assertTrue(second.isEmpty)
        assertEquals(5, second.duplicateCount)
    }

    @Test
    fun planner_includeOtherCosts_importsRunningCostsAsOther() {
        val parsed = load("spritmonitor_costs.csv")
        val plan = ImportPlanner.plan(
            parsed, 1, ImportOptions(ImportDistanceUnit.KILOMETERS, ImportVolumeUnit.LITERS, includeOtherCosts = true),
            emptyList(), emptyList(), ZoneOffset.UTC,
        )
        assertEquals(3, plan.maintenanceRecords.size)
        assertEquals(MaintenanceCategory.OTHER, plan.maintenanceRecords.last().category)
        assertEquals(0, plan.otherCostCount)
    }

    @Test
    fun planner_matchesExistingRecordsEnteredByHand() {
        val parsed = ParsedImport(
            ImportSource.GENERIC_CSV,
            fuel = listOf(ParsedFuel(2, LocalDate.of(2024, 1, 1), 1000.0, 10.0, 30.0)),
            costs = listOf(ParsedCost(3, LocalDate.of(2024, 1, 2), 1000.0, "Oil change", 50.0, MaintenanceCategory.FLUIDS, true)),
        )
        val day1 = LocalDate.of(2024, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + 3_600_000
        val day2 = LocalDate.of(2024, 1, 2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val existingFuel = listOf(FuelRecord(id = 5, vehicleId = 1, date = day1, mileage = 1000.3, gallons = 10.005, totalCost = 30.0, pricePerGallon = 3.0))
        val existingService = listOf(MaintenanceRecord(id = 6, vehicleId = 1, date = day2, mileage = 1000.0, description = "oil change ", cost = 50.0, category = MaintenanceCategory.FLUIDS))
        val plan = ImportPlanner.plan(
            parsed, 1, ImportOptions(ImportDistanceUnit.MILES, ImportVolumeUnit.US_GALLONS), existingFuel, existingService, ZoneOffset.UTC,
        )
        assertTrue(plan.isEmpty)
        assertEquals(2, plan.duplicateCount)
    }
}
