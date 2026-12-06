package com.fearmikey.garage.ui.maintenance

import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.schedule.MaintenanceRule

/**
 * The record the "Log now" sheet opens with, for both schedule cards and custom rule cards:
 * task name, category and the latest odometer reading are prefilled. [description] is the
 * localized task name (computed in the composable). vehicleId 0 is replaced on save.
 */
internal fun prefilledLogRecord(
    rule: MaintenanceRule,
    description: String,
    latestMileage: Double?,
    now: Long,
): MaintenanceRecord = MaintenanceRecord(
    vehicleId = 0,
    date = now,
    mileage = latestMileage ?: 0.0,
    description = description,
    cost = 0.0,
    category = rule.category,
    taskName = rule.taskName,
)
