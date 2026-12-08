package com.fearmikey.garage.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A task name the user added to a maintenance category's "Specific task" list (issue #75), e.g.
 * Fluids -> "Manual transmission flush". Global: it shows for every vehicle, next to the built-in
 * tasks of [category]. Records keep the chosen name as text in `MaintenanceRecord.taskName`, so
 * renaming or deleting an entry never rewrites past records.
 *
 * Synced with Garage Server like the other tables (see SyncSchema); it has no vehicle link.
 */
@Entity(
    tableName = "custom_tasks",
    indices = [Index("uuid")],
)
data class CustomTask(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val category: MaintenanceCategory,
    /** When the user added it, epoch ms. */
    @ColumnInfo(defaultValue = "0")
    val createdAt: Long = 0,
    /** Sync key shared with Garage Server (see SyncSchema); filled in by database triggers. */
    @ColumnInfo(defaultValue = "")
    val uuid: String = "",
    /** Last local change, epoch ms; stamped by database triggers (see SyncSchema). */
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0,
)
