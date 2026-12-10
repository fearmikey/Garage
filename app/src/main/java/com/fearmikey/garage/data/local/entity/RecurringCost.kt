package com.fearmikey.garage.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** What a [RecurringCost] pays for. Stored by name; unknown names read back as [OTHER]. */
enum class RecurringCostCategory {
    INSURANCE,
    TAX,
    REGISTRATION,
    LOAN_LEASE,
    OTHER,
}

/** How often a [RecurringCost] is paid, as a number of calendar months between payments. */
enum class RecurringCostInterval(val months: Int) {
    MONTHLY(1),
    QUARTERLY(3),
    ANNUAL(12),
}

/**
 * A cost a vehicle has on a fixed schedule (issue #79): insurance, vehicle tax, registration,
 * loan or lease payments... [amount] is paid every [interval], starting on [startDate] and, when
 * set, ending on [endDate] (both inclusive). Cost of Ownership counts each payment that falls in
 * its time filter, up to today (see data/cost/RecurringCostSchedule.kt).
 *
 * Independent of the premium/fee fields in [VehicleRegistrationInsurance], which stay
 * informational and aren't counted. Synced with Garage Server like the other tables (SyncSchema),
 * once the server supports it; not synced with LubeLogger.
 */
@Entity(
    tableName = "recurring_costs",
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
data class RecurringCost(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val vehicleId: Long,
    val name: String,
    val category: RecurringCostCategory = RecurringCostCategory.OTHER,
    /** Paid per [interval], in the app currency like every other cost. */
    val amount: Double,
    val interval: RecurringCostInterval = RecurringCostInterval.MONTHLY,
    /** Date of the first payment, epoch ms. */
    val startDate: Long,
    /** Date of the last payment, epoch ms, or null while it keeps going. */
    val endDate: Long? = null,
    val notes: String? = null,
    /** Sync key shared with Garage Server (see SyncSchema); filled in by database triggers. */
    @ColumnInfo(defaultValue = "")
    val uuid: String = "",
    /** Last local change, epoch ms; stamped by database triggers (see SyncSchema). */
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0,
)
