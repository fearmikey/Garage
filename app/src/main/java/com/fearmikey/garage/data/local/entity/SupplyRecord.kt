package com.fearmikey.garage.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A part or consumable bought for (or kept in stock for) a vehicle, e.g. a box of oil filters or
 * a jug of coolant. Shown in the Supplies list of the "Parts & Supplies" tab, under the
 * [VehiclePartsInfo] quick reference, and synced two-way with LubeLogger's Supplies.
 *
 * [cost] is the total paid for [quantity] units, matching LubeLogger's supply cost.
 */
@Entity(
    tableName = "supply_records",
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
data class SupplyRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val vehicleId: Long,
    val description: String,
    val partNumber: String = "",
    val supplier: String = "",
    val quantity: Double = 1.0,
    val cost: Double = 0.0,
    val date: Long = System.currentTimeMillis(),
    val notes: String = "",
    /** Product page or other link; synced with the supply's first link in LubeLogger. */
    @ColumnInfo(defaultValue = "")
    val productUrl: String = "",
    val lubeLoggerId: Int? = null,
    val lubeLoggerSyncHash: String? = null,
    /** Sync key shared with Garage Server (see SyncSchema); filled in by database triggers. */
    @ColumnInfo(defaultValue = "")
    val uuid: String = "",
    /** Last local change, epoch ms; stamped by database triggers (see SyncSchema). */
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0,
)
