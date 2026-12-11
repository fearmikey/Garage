package com.fearmikey.garage.data.remote.lubelogger

import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import org.junit.Assert.assertEquals
import org.junit.Test

/** Category autodetection for service records pulled from LubeLogger (issue #73). */
class LubeLoggerCategoryDetectionTest {

    private fun service(description: String, vararg fields: Pair<String, String>) = LubeLoggerServiceRecordDto(
        id = 7, date = "2025-03-01", odometer = "50000", description = description, cost = "60.00",
        extraFields = fields.map { (name, value) -> LubeLoggerExtraFieldDto(name, value) }.ifEmpty { null },
    )

    @Test
    fun `record created in LubeLogger gets a category from its description`() {
        assertEquals(MaintenanceCategory.FLUIDS, service("Oil and filter").toMaintenanceRecord(1)!!.category)
        assertEquals(MaintenanceCategory.SUSPENSION, service("Front struts").toMaintenanceRecord(1)!!.category)
        assertEquals(MaintenanceCategory.BRAKES, service("Brake pads").toMaintenanceRecord(1)!!.category)
    }

    @Test
    fun `unmatched description stays Other`() {
        assertEquals(MaintenanceCategory.OTHER, service("Annual service").toMaintenanceRecord(1)!!.category)
        assertEquals(MaintenanceCategory.OTHER, service("Logged from GitHub").toMaintenanceRecord(1)!!.category)
    }

    @Test
    fun `category chosen in Garage is never re-guessed`() {
        // Pushed by Garage as Other on purpose: keep it.
        val other = service("Oil and filter", "Garage Category" to "OTHER").toMaintenanceRecord(1)!!
        assertEquals(MaintenanceCategory.OTHER, other.category)
        val body = service("Front struts", "Garage Category" to "BODY").toMaintenanceRecord(1)!!
        assertEquals(MaintenanceCategory.BODY, body.category)
    }

    @Test
    fun `repair records keep the Repair default`() {
        val repair = LubeLoggerRepairRecordDto(id = 8, date = "2025-03-01", odometer = "50000", description = "Front struts", cost = "0")
        assertEquals(MaintenanceCategory.REPAIR, repair.toMaintenanceRecord(1)!!.category)
    }
}
