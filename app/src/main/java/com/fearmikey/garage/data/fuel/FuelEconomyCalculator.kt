package com.fearmikey.garage.data.fuel

import com.fearmikey.garage.data.local.entity.FuelRecord

/**
 * A single full-tank-to-full-tank fuel economy data point, anchored on the
 * fill-up ([record]) that completed the segment.
 */
data class FuelEconomyEntry(
    val record: FuelRecord,
    val milesDriven: Double,
    val gallonsUsed: Double,
    /** Total spent on every fill-up in this segment (partials included), matching [gallonsUsed]. */
    val costUsed: Double = 0.0,
) {
    val mpg: Double get() = milesDriven / gallonsUsed
}

/**
 * Computes fuel economy using the standard "fill-to-full" method: MPG for a
 * segment is the mileage driven between two full-tank fill-ups, divided by
 * *every* gallon purchased in between -- including any partial fill-ups
 * along the way, not just the gallons from the final (full) fill-up.
 *
 * A partial fill-up can never produce a standalone data point on its own,
 * since there's no way to know how much fuel was already in the tank when it
 * happened; its gallons are simply rolled forward into the next full-tank
 * segment instead.
 *
 * A fill-up marked [FuelRecord.missedFuelUp] (a fill-up before it was never logged) breaks the
 * chain: the segment that would end there counts miles whose fuel is unknown, so it is dropped
 * along with any gallons gathered since the last full tank. A full tank marked that way becomes
 * the start of the next segment; a partial one leaves no start until the next full tank.
 */
object FuelEconomyCalculator {

    /** One entry per full-tank fill-up that completes a measurable segment, oldest first. */
    fun entriesFor(records: List<FuelRecord>): List<FuelEconomyEntry> {
        val sorted = records.sortedBy { it.mileage }
        val entries = mutableListOf<FuelEconomyEntry>()
        var segmentStart: FuelRecord? = null
        var gallonsSinceLastFull = 0.0
        var costSinceLastFull = 0.0
        for (record in sorted) {
            if (record.missedFuelUp) {
                segmentStart = record.takeIf { it.isFullTank }
                gallonsSinceLastFull = 0.0
                costSinceLastFull = 0.0
                continue
            }
            val start = segmentStart
            if (start == null) {
                // Nothing to measure from yet: the first full tank becomes the baseline.
                if (record.isFullTank) segmentStart = record
                continue
            }
            gallonsSinceLastFull += record.gallons
            costSinceLastFull += record.totalCost
            if (record.isFullTank) {
                val milesDriven = record.mileage - start.mileage
                if ((milesDriven > 0) && (gallonsSinceLastFull > 0.0)) {
                    entries.add(FuelEconomyEntry(record, milesDriven, gallonsSinceLastFull, costSinceLastFull))
                }
                segmentStart = record
                gallonsSinceLastFull = 0.0
                costSinceLastFull = 0.0
            }
        }
        return entries
    }

    /**
     * Ids of fill-ups whose segment looks like a fill-up was never logged before them: an economy
     * outlier on the high side (far more miles than the logged fuel could cover). Only a hint for
     * the UI, which offers to mark the record as [FuelRecord.missedFuelUp]; nothing changes on its own.
     */
    fun likelyMissedRecordIds(entries: List<FuelEconomyEntry>): Set<Long> {
        val values = entries.map { it.mpg }
        val outliers = TrendStats.outlierIndices(values)
        if (outliers.isEmpty()) return emptySet()
        val median = TrendStats.median(values)
        return outliers.filter { values[it] > median }.map { entries[it].record.id }.toSet()
    }

    /**
     * Overall average MPG across every computed segment, weighted by
     * distance -- i.e. total miles driven / total gallons burned across all
     * segments, not a simple average of each segment's individual MPG.
     */
    fun averageMpg(entries: List<FuelEconomyEntry>): Double? {
        if (entries.isEmpty()) return null
        val totalMiles = entries.sumOf { it.milesDriven }
        val totalGallons = entries.sumOf { it.gallonsUsed }
        return totalGallons.takeIf { it > 0.0 }?.let { totalMiles / it }
    }

    /** Best (highest) MPG achieved across all computed segments. */
    fun bestMpg(entries: List<FuelEconomyEntry>): Double? = entries.maxOfOrNull { it.mpg }

    /** Worst (lowest) MPG achieved across all computed segments. */
    fun worstMpg(entries: List<FuelEconomyEntry>): Double? = entries.minOfOrNull { it.mpg }
}
