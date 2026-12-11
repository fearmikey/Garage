package com.fearmikey.garage.data.schedule

import com.fearmikey.garage.data.local.entity.MaintenanceCategory

/**
 * Picks a [MaintenanceCategory] from free text (a record description or another app's cost type
 * name) by keyword. Shared by the importers (ImportValues.classifyCost), the LubeLogger sync for
 * service records Garage never wrote, and the one-time re-file of OTHER records (issue #73).
 *
 * Matching is case-insensitive. Keywords of up to three characters ("oil", "hub", "mot", "a/c")
 * must be a whole word, so "hub" doesn't match "GitHub". Longer keywords match anywhere in the
 * text, which also catches plurals and German compounds ("Ölfilter", "Bremsen").
 *
 * The first matching keyword wins, so order matters: fluids come first ("brake fluid" is
 * Fluids), specific parts come before the generic inspection/repair/service words.
 */
object MaintenanceCategoryClassifier {

    private val keywords: List<Pair<String, MaintenanceCategory>> = buildList {
        fun add(category: MaintenanceCategory, vararg words: String) = words.forEach { add(it to category) }

        add(MaintenanceCategory.FLUIDS, "oil", "öl", "fluid", "coolant", "antifreeze")
        add(MaintenanceCategory.TIRES, "tire", "tyre", "reifen")
        add(MaintenanceCategory.BRAKES, "brake", "bremse", "caliper")
        add(MaintenanceCategory.BATTERY, "battery", "batterie")
        add(MaintenanceCategory.FILTERS, "filter")
        add(
            MaintenanceCategory.ENGINE,
            "engine", "spark plug", "ignition", "timing belt", "timing chain", "serpentine", "valve", "gasket",
            "injector", "throttle", "turbo", "water pump", "thermostat", "radiator",
        )
        add(
            MaintenanceCategory.DRIVETRAIN,
            "clutch", "differential", "driveshaft", "drive shaft", "cv joint", "cv axle", "transmission", "gearbox",
            "chain", "sprocket",
        )
        add(
            MaintenanceCategory.SUSPENSION,
            "suspension", "steering", "strut", "shock", "axle", "hub", "hubs", "control arm", "tie rod",
            "ball joint", "bushing", "alignment", "wheel bearing", "sway bar",
        )
        add(
            MaintenanceCategory.ELECTRICAL,
            "electrical", "alternator", "starter", "fuse", "headlight", "taillight", "tail light", "fog light",
            "bulb", "wiring",
        )
        add(
            MaintenanceCategory.HVAC,
            "a/c", "ac", "hvac", "air con", "heater", "heating", "refrigerant", "blower", "climate control",
        )
        add(
            MaintenanceCategory.BODY,
            "body", "glass", "windshield", "windscreen", "wiper", "mirror", "bumper", "paint", "door",
        )
        add(MaintenanceCategory.INSPECTION, "inspection", "supervisory", "mot", "tüv", "tuv")
        add(MaintenanceCategory.REPAIR, "repair", "reparatur", "spare part", "ersatzteil")
        // Generic maintenance words: maintenance, but no specific category.
        add(
            MaintenanceCategory.OTHER,
            "maintenance", "wartung", "service", "tuning", "accessor", "zubehör",
        )
    }

    private val matchers: List<Pair<Regex, MaintenanceCategory>> = keywords.map { (keyword, category) ->
        val escaped = Regex.escape(keyword)
        val pattern = if (keyword.length <= 3) "(?<!\\p{L})$escaped(?!\\p{L})" else escaped
        Regex(pattern, RegexOption.IGNORE_CASE) to category
    }

    /**
     * The category of the first keyword found in [text], or null when none matches. Generic
     * maintenance words ("service", "maintenance") return [MaintenanceCategory.OTHER].
     */
    fun match(text: String): MaintenanceCategory? {
        val normalized = text.trim().lowercase()
        if (normalized.isEmpty()) return null
        return matchers.firstOrNull { (regex, _) -> regex.containsMatchIn(normalized) }?.second
    }

    /** A specific category for [text], or null when it only says "service" or matches nothing. */
    fun classify(text: String): MaintenanceCategory? =
        match(text)?.takeIf { it != MaintenanceCategory.OTHER }
}
