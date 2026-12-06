package com.fearmikey.garage.ui.maintenance

import com.fearmikey.garage.data.local.entity.CustomMaintenanceRule
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.schedule.MaintenanceRule
import com.fearmikey.garage.data.schedule.toMaintenanceRule
import org.junit.Assert.assertEquals
import org.junit.Test

class LogPrefillTest {

    @Test
    fun `custom rule prefills task name, category and odometer`() {
        val custom = CustomMaintenanceRule(
            id = 7,
            vehicleId = 3,
            taskName = "Chain lube",
            category = MaintenanceCategory.DRIVETRAIN,
            intervalMiles = 500.0,
        )

        val record = prefilledLogRecord(
            rule = custom.toMaintenanceRule(),
            description = "Chain lube",
            latestMileage = 12_345.0,
            now = 1_000L,
        )

        assertEquals("Chain lube", record.taskName)
        assertEquals("Chain lube", record.description)
        assertEquals(MaintenanceCategory.DRIVETRAIN, record.category)
        assertEquals(12_345.0, record.mileage, 0.0)
        assertEquals(1_000L, record.date)
        assertEquals(0.0, record.cost, 0.0)
    }

    @Test
    fun `missing odometer falls back to zero`() {
        val rule = MaintenanceRule(
            taskName = "Oil change",
            category = MaintenanceCategory.FLUIDS,
            intervalMiles = 5_000.0,
        )

        val record = prefilledLogRecord(rule, "Oil change", latestMileage = null, now = 0L)

        assertEquals(0.0, record.mileage, 0.0)
        assertEquals("Oil change", record.taskName)
        assertEquals(MaintenanceCategory.FLUIDS, record.category)
    }
}
