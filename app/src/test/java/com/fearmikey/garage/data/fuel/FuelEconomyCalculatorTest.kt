package com.fearmikey.garage.data.fuel

import com.fearmikey.garage.data.local.entity.FuelRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelEconomyCalculatorTest {

    @Test
    fun `entriesFor returns empty list when no records`() {
        val entries = FuelEconomyCalculator.entriesFor(emptyList())
        assertTrue(entries.isEmpty())
        assertNull(FuelEconomyCalculator.bestMpg(entries))
        assertNull(FuelEconomyCalculator.worstMpg(entries))
    }

    @Test
    fun `entriesFor returns empty list when no full tank record`() {
        val records = listOf(
            FuelRecord(id = 1, vehicleId = 1, date = 1000L, mileage = 10000.0, gallons = 10.0, totalCost = 35.0, pricePerGallon = 3.5, isFullTank = false),
            FuelRecord(id = 2, vehicleId = 1, date = 2000L, mileage = 10250.0, gallons = 8.0, totalCost = 28.0, pricePerGallon = 3.5, isFullTank = false),
        )
        val entries = FuelEconomyCalculator.entriesFor(records)
        assertTrue(entries.isEmpty())
        assertNull(FuelEconomyCalculator.bestMpg(entries))
        assertNull(FuelEconomyCalculator.worstMpg(entries))
    }

    @Test
    fun `entriesFor computes segment MPG and most recent tank correctly`() {
        val records = listOf(
            FuelRecord(id = 1, vehicleId = 1, date = 1000L, mileage = 10000.0, gallons = 12.0, totalCost = 42.0, pricePerGallon = 3.5, isFullTank = true),
            FuelRecord(id = 2, vehicleId = 1, date = 2000L, mileage = 10300.0, gallons = 10.0, totalCost = 35.0, pricePerGallon = 3.5, isFullTank = true), // 300 miles / 10 gallons = 30.0 mpg
            FuelRecord(id = 3, vehicleId = 1, date = 3000L, mileage = 10550.0, gallons = 10.0, totalCost = 35.0, pricePerGallon = 3.5, isFullTank = true), // 250 miles / 10 gallons = 25.0 mpg
        )

        val entries = FuelEconomyCalculator.entriesFor(records)
        assertEquals(2, entries.size)

        assertEquals(30.0, entries[0].mpg, 0.001)
        assertEquals(25.0, entries[1].mpg, 0.001)

        val recentTankEntry = entries.lastOrNull()
        assertEquals(25.0, recentTankEntry?.mpg ?: 0.0, 0.001)
    }

    @Test
    fun `entriesFor correctly handles partial fill-ups rolled into next full tank`() {
        val records = listOf(
            FuelRecord(id = 1, vehicleId = 1, date = 1000L, mileage = 10000.0, gallons = 12.0, totalCost = 42.0, pricePerGallon = 3.5, isFullTank = true),
            FuelRecord(id = 2, vehicleId = 1, date = 2000L, mileage = 10150.0, gallons = 5.0, totalCost = 17.5, pricePerGallon = 3.5, isFullTank = false), // Partial
            FuelRecord(id = 3, vehicleId = 1, date = 3000L, mileage = 10300.0, gallons = 5.0, totalCost = 17.5, pricePerGallon = 3.5, isFullTank = true), // Full -> total miles = 300, total gallons = 10.0 -> 30.0 mpg
        )

        val entries = FuelEconomyCalculator.entriesFor(records)
        assertEquals(1, entries.size)
        assertEquals(30.0, entries.last().mpg, 0.001)
    }

    @Test
    fun `averageMpg computes overall weighted average and best worst Mpg`() {
        val records = listOf(
            FuelRecord(id = 1, vehicleId = 1, date = 1000L, mileage = 10000.0, gallons = 12.0, totalCost = 42.0, pricePerGallon = 3.5, isFullTank = true),
            FuelRecord(id = 2, vehicleId = 1, date = 2000L, mileage = 10300.0, gallons = 10.0, totalCost = 35.0, pricePerGallon = 3.5, isFullTank = true), // 300 / 10 = 30
            FuelRecord(id = 3, vehicleId = 1, date = 3000L, mileage = 10500.0, gallons = 10.0, totalCost = 35.0, pricePerGallon = 3.5, isFullTank = true), // 200 / 10 = 20
        )

        val entries = FuelEconomyCalculator.entriesFor(records)
        // Total miles = 500, total gallons = 20 -> weighted average = 25.0
        val avg = FuelEconomyCalculator.averageMpg(entries)
        assertEquals(25.0, avg!!, 0.001)
        assertEquals(30.0, FuelEconomyCalculator.bestMpg(entries)!!, 0.001)
        assertEquals(20.0, FuelEconomyCalculator.worstMpg(entries)!!, 0.001)
    }

    private fun fill(id: Long, mileage: Double, gallons: Double, full: Boolean = true, missed: Boolean = false) =
        FuelRecord(
            id = id, vehicleId = 1, date = id * 1000L, mileage = mileage, gallons = gallons,
            totalCost = gallons * 3.5, pricePerGallon = 3.5, isFullTank = full, missedFuelUp = missed,
        )

    @Test
    fun `missed fill-up drops the gap and the full tank starts a new segment`() {
        val records = listOf(
            fill(1, 10000.0, 12.0),
            fill(2, 10300.0, 10.0), // 30 mpg
            // A tank around 10600 was never logged: 600 mi on 10 gal would read 60 mpg.
            fill(3, 10900.0, 10.0, missed = true),
            fill(4, 11150.0, 10.0), // 25 mpg, measured from record 3
        )
        val entries = FuelEconomyCalculator.entriesFor(records)
        assertEquals(listOf(2L, 4L), entries.map { it.record.id })
        assertEquals(30.0, entries[0].mpg, 0.001)
        assertEquals(25.0, entries[1].mpg, 0.001)
        assertEquals(550.0 / 20.0, FuelEconomyCalculator.averageMpg(entries)!!, 0.001)
        assertEquals(30.0, FuelEconomyCalculator.bestMpg(entries)!!, 0.001)
    }

    @Test
    fun `missed partial fill-up drops pending gallons and waits for the next full tank`() {
        val records = listOf(
            fill(1, 10000.0, 12.0),
            fill(2, 10100.0, 4.0, full = false), // dropped with the gap
            fill(3, 10500.0, 5.0, full = false, missed = true),
            fill(4, 10700.0, 9.0), // baseline only: fuel before it is unknown
            fill(5, 11000.0, 10.0), // 30 mpg
        )
        val entries = FuelEconomyCalculator.entriesFor(records)
        assertEquals(listOf(5L), entries.map { it.record.id })
        assertEquals(30.0, entries.single().mpg, 0.001)
        assertEquals(35.0, entries.single().costUsed, 0.001)
    }

    @Test
    fun `missed flag on the very first fill-up changes nothing`() {
        val plain = listOf(fill(1, 10000.0, 12.0), fill(2, 10300.0, 10.0))
        val flagged = listOf(fill(1, 10000.0, 12.0, missed = true), fill(2, 10300.0, 10.0))
        assertEquals(
            FuelEconomyCalculator.entriesFor(plain).map { it.mpg },
            FuelEconomyCalculator.entriesFor(flagged).map { it.mpg },
        )
    }

    @Test
    fun `likely missed flags only segments far above the usual economy`() {
        val records = listOf(
            fill(1, 10000.0, 12.0),
            fill(2, 10300.0, 10.0), // 30
            fill(3, 10590.0, 10.0), // 29
            fill(4, 11200.0, 10.0), // 61: a tank was skipped
            fill(5, 11510.0, 10.0), // 31
            fill(6, 11790.0, 10.0), // 28
            fill(7, 11890.0, 10.0), // 10: low outlier (towing?), not a missed fill-up
        )
        val entries = FuelEconomyCalculator.entriesFor(records)
        assertEquals(setOf(4L), FuelEconomyCalculator.likelyMissedRecordIds(entries))

        // Once marked, the gap is gone and nothing is flagged any more.
        val fixed = FuelEconomyCalculator.entriesFor(records.map { if (it.id == 4L) it.copy(missedFuelUp = true) else it })
        assertEquals(emptySet<Long>(), FuelEconomyCalculator.likelyMissedRecordIds(fixed))
        assertEquals(false, fixed.any { it.record.id == 4L })
    }

    @Test
    fun `likely missed needs enough history`() {
        val entries = FuelEconomyCalculator.entriesFor(listOf(fill(1, 10000.0, 12.0), fill(2, 10300.0, 10.0), fill(3, 10900.0, 10.0)))
        assertTrue(FuelEconomyCalculator.likelyMissedRecordIds(entries).isEmpty())
    }
}
