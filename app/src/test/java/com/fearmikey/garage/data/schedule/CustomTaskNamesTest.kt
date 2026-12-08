package com.fearmikey.garage.data.schedule

import com.fearmikey.garage.data.local.entity.CustomTask
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomTaskNamesTest {
    private fun task(name: String, category: MaintenanceCategory = MaintenanceCategory.FLUIDS, id: Long = 0) =
        CustomTask(id = id, name = name, category = category)

    @Test
    fun cleanTrimsCollapsesSpacesAndRejectsBlank() {
        assertEquals("Manual transmission flush", CustomTaskNames.clean("  Manual   transmission\tflush "))
        assertNull(CustomTaskNames.clean("   "))
        assertEquals(CustomTaskNames.MAX_LENGTH, CustomTaskNames.clean("x".repeat(300))!!.length)
    }

    @Test
    fun existingNameFindsBuiltInAndCustomTasksIgnoringCase() {
        val builtIn = CustomTaskNames.builtInNames(MaintenanceCategory.FLUIDS).first()
        assertEquals(builtIn, CustomTaskNames.existingName(builtIn.uppercase(), MaintenanceCategory.FLUIDS, emptyList()))
        val customs = listOf(task("Manual transmission flush"))
        assertEquals("Manual transmission flush", CustomTaskNames.existingName("manual  TRANSMISSION flush", MaintenanceCategory.FLUIDS, customs))
        // Per category: the same name under another category is new there.
        assertNull(CustomTaskNames.existingName("Manual transmission flush", MaintenanceCategory.REPAIR, customs))
        assertNull(CustomTaskNames.existingName("Clutch fluid", MaintenanceCategory.FLUIDS, customs))
    }

    @Test
    fun optionsListBuiltInsFirstThenCustomTasksOfTheCategory() {
        val customs = listOf(task("Zeta flush"), task("alpha flush"), task("Headlight restore", MaintenanceCategory.ELECTRICAL))
        val options = CustomTaskNames.options(MaintenanceCategory.FLUIDS, VehicleType.CAR, customs)
        val builtIn = CustomTaskNames.builtInNames(MaintenanceCategory.FLUIDS, VehicleType.CAR)
        assertTrue(builtIn.isNotEmpty())
        assertEquals(builtIn, options.filter { !it.custom }.map { it.name })
        assertEquals(listOf("alpha flush", "Zeta flush"), options.filter { it.custom }.map { it.name })
        assertEquals(builtIn.size, options.indexOfFirst { it.custom })
        assertFalse(options.any { it.name == "Headlight restore" })
    }

    @Test
    fun optionsSkipCustomDuplicatesOfBuiltInsAndKeepTheRecordsCurrentTask() {
        val builtIn = CustomTaskNames.builtInNames(MaintenanceCategory.FLUIDS, VehicleType.CAR).first()
        val options = CustomTaskNames.options(MaintenanceCategory.FLUIDS, VehicleType.CAR, listOf(task(builtIn.lowercase())), current = "Old renamed task")
        assertEquals(1, options.count { it.name.equals(builtIn, ignoreCase = true) })
        assertEquals(CustomTaskNames.Option("Old renamed task", custom = true), options.last())
        // A current task that is already listed isn't added twice.
        assertEquals(options.size - 1, CustomTaskNames.options(MaintenanceCategory.FLUIDS, VehicleType.CAR, emptyList(), current = builtIn).size)
    }

    @Test
    fun categoriesWithoutBuiltInsOfferOnlyCustomTasksAndNoCategoryOffersNothing() {
        val options = CustomTaskNames.options(MaintenanceCategory.REPAIR, VehicleType.CAR, listOf(task("Exhaust weld", MaintenanceCategory.REPAIR)))
        assertTrue(options.all { it.custom || it.name in CustomTaskNames.builtInNames(MaintenanceCategory.REPAIR) })
        assertTrue(options.any { it.name == "Exhaust weld" })
        assertEquals(emptyList<CustomTaskNames.Option>(), CustomTaskNames.options(null, VehicleType.CAR, listOf(task("x"))))
    }

    @Test
    fun groupedFollowsCategoryOrderAndSortsNames() {
        val grouped = CustomTaskNames.grouped(
            listOf(task("b", MaintenanceCategory.OTHER), task("B task"), task("a task"), task("x", MaintenanceCategory.BRAKES)),
        )
        assertEquals(listOf(MaintenanceCategory.FLUIDS, MaintenanceCategory.BRAKES, MaintenanceCategory.OTHER), grouped.map { it.first })
        assertEquals(listOf("a task", "B task"), grouped.first().second.map { it.name })
    }
}
