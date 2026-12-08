package com.fearmikey.garage.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A single completed maintenance/service event for a vehicle.
 *
 * [date] is stored as epoch millis (UTC) for easy sorting/formatting.
 * [cost] is stored in the device's local currency as a plain [Double]; this
 * is a hobbyist logging app, not an accounting tool, so we intentionally
 * avoid pulling in a currency/money library.
 */
@Entity(
    tableName = "maintenance_records",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("uuid"), Index("vehicleId")],
)
data class MaintenanceRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val vehicleId: Long,
    val date: Long,
    val mileage: Double,
    val description: String,
    val cost: Double,
    val category: MaintenanceCategory,
    /**
     * The specific [com.fearmikey.garage.data.schedule.MaintenanceRule.taskName] this record
     * fulfills, e.g. "Coolant flush" vs. "Brake fluid flush" (both under [MaintenanceCategory.FLUIDS]).
     *
     * [category] alone is too coarse to know which task was actually performed whenever a
     * category has more than one rule (fluids, filters, etc.) -- without this, logging one
     * fluid service would incorrectly mark every other fluid task as "just done" too. Null
     * means either a pre-migration record or a free-form/custom entry that doesn't correspond
     * to one of the built-in MaintenanceScheduleRules; those records fall back to
     * category-only matching in MaintenanceScheduleEngine.
     */
    val taskName: String? = null,
    /**
     * Free-form notes in Markdown (issue #72), stored raw and rendered in the timeline. Synced with
     * the notes of the matching LubeLogger service/repair record. Added in schema v41.
     */
    @ColumnInfo(defaultValue = "")
    val notes: String = "",
    /**
     * Attached receipts, invoices and other files (images, PDFs, or any file type synced from
     * LubeLogger). Replaced the single `receiptUri` column in schema v39; the migration turned an
     * existing receipt into the first attachment (see Migrations.kt).
     */
    @ColumnInfo(defaultValue = "[]")
    val attachments: List<MaintenanceAttachment> = emptyList(),
    /**
     * Whether this record represents an inspection (deferral) rather than a full replacement/service.
     */
    @ColumnInfo(defaultValue = "0")
    val isDeferred: Boolean = false,
    /**
     * If [isDeferred] is true, the number of miles until the next reminder.
     */
    val deferredMiles: Double? = null,
    /**
     * If [isDeferred] is true, the number of months until the next reminder.
     */
    val deferredMonths: Int? = null,
    @ColumnInfo(defaultValue = "NULL")
    val lubeLoggerId: Int? = null,
    @ColumnInfo(defaultValue = "NULL")
    val lubeLoggerSyncHash: String? = null,
    @ColumnInfo(defaultValue = "NULL")
    val lubeLoggerRecordType: LubeLoggerRecordType? = null,
    /**
     * Every LubeLogger file location (e.g. "/documents/abc.pdf") this record has already mirrored,
     * in either direction. The sync downloads only server files that aren't listed here, so an
     * attachment removed in Garage isn't pulled back in (and is never deleted on the server).
     */
    @ColumnInfo(defaultValue = "[]")
    val lubeLoggerFileLocations: List<String> = emptyList(),
    /** Sync key shared with Garage Server (see SyncSchema); filled in by database triggers. */
    @ColumnInfo(defaultValue = "")
    val uuid: String = "",
    /** Last local change, epoch ms; stamped by database triggers (see SyncSchema). */
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0,
) {
    /** The same record detached from LubeLogger: the next sync adds it, and its files, as new. */
    fun unlinkedFromLubeLogger(): MaintenanceRecord = copy(
        lubeLoggerId = null,
        lubeLoggerSyncHash = null,
        lubeLoggerRecordType = null,
        lubeLoggerFileLocations = emptyList(),
        attachments = attachments.map { it.copy(lubeLoggerLocation = null) },
    )
}
