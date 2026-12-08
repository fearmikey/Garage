package com.fearmikey.garage.data.schedule

import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Keyword classifier shared by the importers, the LubeLogger sync and the OTHER re-file (issue #73). */
class MaintenanceCategoryClassifierTest {

    private fun classify(text: String) = MaintenanceCategoryClassifier.classify(text)

    @Test
    fun `fluids and oil`() {
        assertEquals(MaintenanceCategory.FLUIDS, classify("Oil change"))
        assertEquals(MaintenanceCategory.FLUIDS, classify("Transmission fluid flush"))
        assertEquals(MaintenanceCategory.FLUIDS, classify("Coolant top-up"))
        // Fluid words win over the part they belong to.
        assertEquals(MaintenanceCategory.FLUIDS, classify("Brake fluid"))
        assertEquals(MaintenanceCategory.FLUIDS, classify("Power steering fluid"))
    }

    @Test
    fun `suspension and steering words from the issue`() {
        for (text in listOf(
            "Steering rack", "Front struts", "Rear shocks replaced", "Axle boot", "Wheel hub", "Hub assembly",
            "Lower control arm", "Outer tie rod end", "Ball joint", "Sway bar bushings", "Wheel alignment",
        )) {
            assertEquals(text, MaintenanceCategory.SUSPENSION, classify(text))
        }
    }

    @Test
    fun `brake words stay brakes`() {
        assertEquals(MaintenanceCategory.BRAKES, classify("Brake pads (front)"))
        assertEquals(MaintenanceCategory.BRAKES, classify("Rear caliper"))
        assertEquals(MaintenanceCategory.BRAKES, classify("Brake repair"))
    }

    @Test
    fun `engine electrical hvac body`() {
        assertEquals(MaintenanceCategory.ENGINE, classify("Spark plugs"))
        assertEquals(MaintenanceCategory.ENGINE, classify("Timing belt and water pump"))
        assertEquals(MaintenanceCategory.ELECTRICAL, classify("Alternator replaced"))
        assertEquals(MaintenanceCategory.ELECTRICAL, classify("Headlight bulb"))
        assertEquals(MaintenanceCategory.HVAC, classify("A/C recharge"))
        assertEquals(MaintenanceCategory.HVAC, classify("AC compressor"))
        assertEquals(MaintenanceCategory.HVAC, classify("Heater core"))
        assertEquals(MaintenanceCategory.BODY, classify("Windshield replacement"))
        assertEquals(MaintenanceCategory.BODY, classify("Wiper blades"))
        assertEquals(MaintenanceCategory.DRIVETRAIN, classify("Clutch kit"))
        assertEquals(MaintenanceCategory.DRIVETRAIN, classify("CV axle"))
    }

    @Test
    fun `matching is case-insensitive`() {
        assertEquals(MaintenanceCategory.FLUIDS, classify("OIL CHANGE"))
        assertEquals(MaintenanceCategory.SUSPENSION, classify("sTeErInG"))
        assertEquals(MaintenanceCategory.SUSPENSION, classify("HUB"))
    }

    @Test
    fun `short keywords match whole words only`() {
        // "hub" must not match inside other words.
        assertNull(classify("Logged from GitHub"))
        assertNull(classify("Hubcap shopping"))
        // "oil" / "ac" / "mot" likewise.
        assertNull(classify("Boiler check"))
        assertNull(classify("Tachometer"))
        assertNull(classify("Motorway toll"))
        assertEquals(MaintenanceCategory.SUSPENSION, classify("hub, front left"))
    }

    @Test
    fun `generic or unknown text has no category`() {
        assertNull(classify("Service"))
        assertNull(classify("Annual maintenance"))
        assertNull(classify("Car wash"))
        assertNull(classify(""))
        assertEquals(MaintenanceCategory.OTHER, MaintenanceCategoryClassifier.match("Service"))
        assertNull(MaintenanceCategoryClassifier.match("Car wash"))
    }
}
