package com.fearmikey.garage.data.schedule

import com.fearmikey.garage.data.local.entity.CustomTask
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.VehicleType

/**
 * Pure rules for custom task names (issue #75), unit-tested in CustomTaskNamesTest.
 *
 * Names are compared case-insensitively with runs of whitespace collapsed, per category: "Manual
 * transmission flush" can exist once under Fluids, and never twice next to a built-in task with
 * the same name.
 */
object CustomTaskNames {
    const val MAX_LENGTH = 100

    /** One entry in the "Specific task" dropdown. */
    data class Option(val name: String, val custom: Boolean)

    /** Trimmed, inner whitespace collapsed, capped at [MAX_LENGTH]; null when blank. */
    fun clean(raw: String): String? =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_LENGTH).trim().takeIf { it.isNotEmpty() }

    fun key(name: String): String = name.trim().replace(Regex("\\s+"), " ").lowercase()

    /** Built-in task names of [category] (any vehicle type). */
    fun builtInNames(category: MaintenanceCategory, vehicleType: VehicleType? = null): List<String> =
        MaintenanceScheduleRules.rules
            .asSequence()
            .filter { it.category == category && (vehicleType == null || it.appliesTo(vehicleType)) }
            .map { it.taskName }
            .distinctBy { it.lowercase() }
            .sorted()
            .toList()

    /**
     * The spelling [name] already has in [category]: a built-in task (for any vehicle type) or one
     * of [customTasks]. Null when the name is new there.
     */
    fun existingName(name: String, category: MaintenanceCategory, customTasks: List<CustomTask>): String? {
        val k = key(name)
        builtInNames(category).firstOrNull { key(it) == k }?.let { return it }
        return customTasks.firstOrNull { it.category == category && key(it.name) == k }?.name
    }

    /**
     * The "Specific task" choices for [category]: built-in tasks for [vehicleType] first, then the
     * custom ones (alphabetical, duplicates of a built-in name left out). [current] (the record's
     * task) is kept as a custom entry when neither list has it, e.g. a custom task renamed or
     * deleted after the record was saved, so the field still shows it.
     */
    fun options(
        category: MaintenanceCategory?,
        vehicleType: VehicleType,
        customTasks: List<CustomTask>,
        current: String? = null,
    ): List<Option> {
        if (category == null) return emptyList()
        val builtIn = builtInNames(category, vehicleType)
        val seen = builtIn.mapTo(HashSet()) { key(it) }
        val custom = customTasks
            .filter { it.category == category }
            .map { it.name }
            .filter { seen.add(key(it)) }
            .sortedBy { it.lowercase() }
        val out = builtIn.map { Option(it, custom = false) } + custom.map { Option(it, custom = true) }
        val cur = current?.takeIf { it.isNotBlank() }
        return if (cur != null && out.none { key(it.name) == key(cur) }) out + Option(cur, custom = true) else out
    }

    /** Custom tasks grouped by category in the enum's order, each group alphabetical. */
    fun grouped(customTasks: List<CustomTask>): List<Pair<MaintenanceCategory, List<CustomTask>>> =
        MaintenanceCategory.entries.mapNotNull { c ->
            customTasks.filter { it.category == c }.sortedBy { it.name.lowercase() }.takeIf { it.isNotEmpty() }?.let { c to it }
        }
}
