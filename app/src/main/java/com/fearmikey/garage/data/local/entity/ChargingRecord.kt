package com.fearmikey.garage.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ChargerSpeed(val displayName: String) {
    LEVEL_1("Level 1 (120V)"),
    LEVEL_2("Level 2 (240V)"),
    DC_FAST("DC Fast Charging"),
}

enum class ChargerVendorType(val displayName: String) {
    HOME("Home"),
    PUBLIC("Public"),
}

/**
 * A single charging session for an Electric Vehicle (EV) or Plug-in Hybrid (PHEV).
 *
 * [date] is stored as epoch millis (UTC), same convention as [FuelRecord.date].
 */
@Entity(
    tableName = "charging_records",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("uuid"), Index("vehicleId")],
)
data class ChargingRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val vehicleId: Long,
    val date: Long,
    val mileage: Double,
    val kwhAdded: Double,
    val chargerSpeed: ChargerSpeed = ChargerSpeed.LEVEL_2,
    val batteryPercentStart: Int = 20,
    val batteryPercentEnd: Int = 80,
    val totalCost: Double = 0.0,
    val vendor: String = "",
    val vendorType: ChargerVendorType = ChargerVendorType.HOME,
    /**
     * Estimated battery range at 100% State of Charge (SoC) in canonical distance units (miles).
     * Used by Battery Health Tracker to plot range degradation over time.
     */
    val estimatedRangeAt100: Int? = null,
    @androidx.room.ColumnInfo(defaultValue = "NULL")
    val lubeLoggerId: Int? = null,
    @androidx.room.ColumnInfo(defaultValue = "NULL")
    val lubeLoggerSyncHash: String? = null,
    /** Sync key shared with Garage Server (see SyncSchema); filled in by database triggers. */
    @ColumnInfo(defaultValue = "")
    val uuid: String = "",
    /** Last local change, epoch ms; stamped by database triggers (see SyncSchema). */
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0,
)
