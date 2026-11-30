package com.fearmikey.garage.data.schedule

import com.fearmikey.garage.data.local.entity.Drivetrain
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.local.entity.VehicleType
import com.fearmikey.garage.data.repository.ReminderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class MaintenanceScheduleEngineTest {

    private val fwdCivic = Vehicle(
        id = 1,
        make = "Honda",
        model = "Civic",
        drivetrain = Drivetrain.FWD,
    )

    private val fourWdTacoma = Vehicle(
        id = 2,
        make = "Toyota",
        model = "Tacoma",
        drivetrain = Drivetrain.FOUR_WD,
    )

    private val fourWdF150 = Vehicle(
        id = 3,
        make = "Ford",
        model = "F-150",
        drivetrain = Drivetrain.FOUR_WD,
    )

    private val pureEvModel = Vehicle(
        id = 4,
        make = "Tesla",
        model = "Model 3",
        drivetrain = Drivetrain.AWD,
    )

    private val motorcycle = Vehicle(
        id = 5,
        make = "Honda",
        model = "CB650R",
        vehicleType = VehicleType.MOTORCYCLE,
    )

    @Test
    fun `car-only tasks are excluded for motorcycles`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(motorcycle, latestMileage = 0.0, records = emptyList())

        listOf(
            "Cabin air filter replacement",
            "Wiper blade replacement",
            "Rotation and Balance",
            "Power steering fluid",
            "Serpentine belt replacement",
            "Automatic transmission fluid service",
            "Transfer case fluid change",
        ).forEach { task -> assertTrue("$task should not apply", suggestions.none { it.rule.taskName == task }) }
    }

    @Test
    fun `motorcycles get motorcycle-only tasks and overridden intervals`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(motorcycle, latestMileage = 0.0, records = emptyList())

        assertTrue(suggestions.any { it.rule.taskName == "Drive chain clean & lube" })
        assertTrue(suggestions.any { it.rule.taskName == "Fork oil change" })
        assertTrue(suggestions.any { it.rule.taskName == "Valve clearance check" })
        assertEquals(1, suggestions.count { it.rule.taskName == "Engine oil change" })
        assertEquals(4_000.0, suggestions.first { it.rule.taskName == "Engine oil change" }.rule.intervalMiles)
    }

    @Test
    fun `cars do not get motorcycle-only tasks`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 0.0, records = emptyList())

        assertTrue(suggestions.none { it.rule.taskName == "Drive chain clean & lube" })
        assertTrue(suggestions.none { it.rule.taskName == "Fork oil change" })
        assertEquals(5_000.0, suggestions.first { it.rule.taskName == "Engine oil change" }.rule.intervalMiles)
    }

    @Test
    fun `generic rules apply to any vehicle`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, isPureEv = false, latestMileage = 0.0, records = emptyList())

        assertTrue(suggestions.any { it.rule.taskName == "Engine oil change" })
        assertTrue(suggestions.any { it.rule.taskName == "Rotation and Balance" })
        assertTrue(suggestions.any { it.rule.taskName == "Rust prevention" })
        assertTrue(suggestions.any { it.rule.taskName == "Paint protection" })
    }

    @Test
    fun `ICE rules are excluded for pure EVs`() {
        // pureEvModel is a Tesla Model 3
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(pureEvModel, isPureEv = true, latestMileage = 0.0, records = emptyList())

        // Included generic stuff
        assertTrue(suggestions.any { it.rule.taskName == "Rotation and Balance" })
        assertTrue(suggestions.any { it.rule.taskName == "Wiper blade replacement" })
        assertTrue(suggestions.any { it.rule.taskName == "Cabin air filter replacement" })

        // Excluded ICE stuff
        assertTrue(suggestions.none { it.rule.taskName == "Engine oil change" })
        assertTrue(suggestions.none { it.rule.taskName == "Spark plug replacement" })
        assertTrue(suggestions.none { it.rule.taskName == "Engine air filter replacement" })
        assertTrue(suggestions.none { it.rule.taskName == "Serpentine belt replacement" })
        assertTrue(suggestions.none { it.rule.taskName == "Coolant flush" })
    }

    @Test
    fun `ignored tasks are excluded from suggestions`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(
            vehicle = fwdCivic,
            latestMileage = 0.0,
            records = emptyList(),
            ignoredTaskNames = setOf("Paint protection", "Rust prevention", "Wiper blade replacement"),
        )

        assertTrue(suggestions.none { it.rule.taskName == "Paint protection" })
        assertTrue(suggestions.none { it.rule.taskName == "Rust prevention" })
        assertTrue(suggestions.none { it.rule.taskName == "Wiper blade replacement" })
        assertTrue(suggestions.any { it.rule.taskName == "Engine oil change" })
    }

    @Test
    fun `optional items like paint protection, wiper blades, and rust prevention are deferrable`() {
        val rules = MaintenanceScheduleRules.rules
        assertTrue(rules.first { it.taskName == "Paint protection" }.isDeferrable)
        assertTrue(rules.first { it.taskName == "Rust prevention" }.isDeferrable)
        assertTrue(rules.first { it.taskName == "Wiper blade replacement" }.isDeferrable)
    }

    @Test
    fun `drivetrain-only rules are excluded for a vehicle without that drivetrain`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 0.0, records = emptyList())

        assertTrue(suggestions.none { it.rule.taskName == "Transfer case fluid change" })
    }

    @Test
    fun `make and model specific rules only apply to matching vehicles`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fourWdTacoma, latestMileage = 0.0, records = emptyList())

        assertTrue(suggestions.any { it.rule.taskName == "Front differential fluid change" })
        assertTrue(suggestions.any { it.rule.taskName == "Rear differential fluid change" })
    }

    @Test
    fun `front differential rule does not apply to a non-Tacoma 4WD truck`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fourWdF150, latestMileage = 0.0, records = emptyList())

        assertTrue(suggestions.none { it.rule.taskName == "Front differential fluid change" })
    }

    @Test
    fun `most specific rule wins when a generic and make-specific rule share a task name`() {
        val tacomaSuggestions = MaintenanceScheduleEngine.suggestionsFor(fourWdTacoma, latestMileage = 0.0, records = emptyList())
        val f150Suggestions = MaintenanceScheduleEngine.suggestionsFor(fourWdF150, latestMileage = 0.0, records = emptyList())

        // Both get exactly one "Transfer case fluid change" suggestion (no duplicates)...
        assertEquals(1, tacomaSuggestions.count { it.rule.taskName == "Transfer case fluid change" })
        assertEquals(1, f150Suggestions.count { it.rule.taskName == "Transfer case fluid change" })

        // ...but the Tacoma gets the make/model-specific rule, and the F-150 the generic fallback.
        val tacomaRule = tacomaSuggestions.first { it.rule.taskName == "Transfer case fluid change" }.rule
        val f150Rule = f150Suggestions.first { it.rule.taskName == "Transfer case fluid change" }.rule
        assertEquals("Toyota", tacomaRule.makeMatch)
        assertNull(f150Rule.makeMatch)
    }

    @Test
    fun `baseline mileage comes from the most recent matching service record`() {
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = 0,
                mileage = 20_000.0,
                description = "Engine oil change",
                cost = 50.0,
                category = MaintenanceCategory.FLUIDS,
            ),
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 20_200.0, records = records)
        val oilChange = suggestions.first { it.rule.taskName == "Engine oil change" }

        assertEquals(20_000.0, oilChange.lastServiceMileage)
        assertEquals(25_000.0, oilChange.nextDueMileage)
    }

    @Test
    fun `suggestion is upcoming when within the upcoming mileage window`() {
        val testNow = System.currentTimeMillis()
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = testNow,
                mileage = 20_000.0,
                description = "Engine oil change",
                cost = 50.0,
                category = MaintenanceCategory.FLUIDS,
            )
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(
            fwdCivic,
            latestMileage = 24_700.0,
            records = records,
            now = testNow,
        )
        val oilChange = suggestions.first { it.rule.taskName == "Engine oil change" }

        assertEquals(25_000.0, oilChange.nextDueMileage)
        assertEquals(ReminderStatus.UPCOMING, oilChange.status)
    }

    @Test
    fun `suggestion is overdue when latest mileage reaches or passes next due mileage`() {
        val testNow = System.currentTimeMillis()
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = testNow,
                mileage = 20_000.0,
                description = "Engine oil change",
                cost = 50.0,
                category = MaintenanceCategory.FLUIDS,
            )
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(
            fwdCivic,
            latestMileage = 25_100.0,
            records = records,
            now = testNow,
        )
        val oilChange = suggestions.first { it.rule.taskName == "Engine oil change" }

        assertEquals(25_000.0, oilChange.nextDueMileage)
        assertEquals(ReminderStatus.OVERDUE, oilChange.status)
    }

    @Test
    fun `next due mileage rolls forward past multiple missed intervals for a never-serviced task`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 47_000.0, records = emptyList())
        val oilChange = suggestions.first { it.rule.taskName == "Engine oil change" }

        assertNull(oilChange.lastServiceMileage)
        // Interval is 5,000mi: 5k, 10k, ..., 45k are all <= 47k, so the next unpassed multiple is 50k.
        assertEquals(50_000.0, oilChange.nextDueMileage)
        assertEquals(ReminderStatus.OK, oilChange.status)
    }

    @Test
    fun `status is OK when latest mileage is unknown`() {
        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = null, records = emptyList())
        val oilChange = suggestions.first { it.rule.taskName == "Engine oil change" }

        assertEquals(5_000.0, oilChange.nextDueMileage)
        assertEquals(ReminderStatus.OK, oilChange.status)
    }

    @Test
    fun `logging one task-tagged fluids record does not satisfy a different fluids task`() {
        // Regression test for a real bug report: logging a brake fluid flush (category FLUIDS)
        // must not be mistaken for a coolant flush, ATF service, etc. just because they share a
        // category -- each needs its own taskName to be tracked independently.
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fourWdTacoma.id,
                date = 0,
                mileage = 20_000.0,
                description = "Brake fluid flush",
                cost = 100.0,
                category = MaintenanceCategory.FLUIDS,
                taskName = "Brake fluid flush",
            )
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fourWdTacoma, latestMileage = 20_100.0, records = records)

        val brakeFluid = suggestions.first { it.rule.taskName == "Brake fluid flush" }
        assertEquals(20_000.0, brakeFluid.lastServiceMileage)

        val coolant = suggestions.first { it.rule.taskName == "Coolant flush" }
        assertNull(coolant.lastServiceMileage)

        val atf = suggestions.first { it.rule.taskName == "Automatic transmission fluid service" }
        assertNull(atf.lastServiceMileage)
    }

    @Test
    fun `a taskName match is honored even for records whose free-text description differs`() {
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = 0,
                mileage = 30_000.0,
                description = "Flushed the coolant system at Joe's Garage",
                cost = 120.0,
                category = MaintenanceCategory.FLUIDS,
                taskName = "Coolant flush",
            )
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 30_100.0, records = records)
        val coolant = suggestions.first { it.rule.taskName == "Coolant flush" }

        assertEquals(30_000.0, coolant.lastServiceMileage)
    }

    @Test
    fun `untagged custom other record matches matching keywords but not unrelated tasks`() {
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = 0,
                mileage = 15_000.0,
                description = "Replaced cabin air filter",
                cost = 30.0,
                category = MaintenanceCategory.OTHER,
            )
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 15_100.0, records = records)

        val cabinFilter = suggestions.first { it.rule.taskName == "Cabin air filter replacement" }
        val engineFilter = suggestions.first { it.rule.taskName == "Engine air filter replacement" }
        val sparkPlugs = suggestions.first { it.rule.taskName == "Spark plug replacement" }

        assertEquals(15_000.0, cabinFilter.lastServiceMileage)
        assertNull(engineFilter.lastServiceMileage)
        assertNull(sparkPlugs.lastServiceMileage)
    }

    @Test
    fun `custom other entry like daytime running lights does not satisfy spark plug replacement`() {
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = 0,
                mileage = 63_285.0,
                description = "Replacing daytime running lights",
                cost = 25.0,
                category = MaintenanceCategory.OTHER,
                taskName = null,
            )
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 63_300.0, records = records)

        val sparkPlugs = suggestions.first { it.rule.taskName == "Spark plug replacement" }
        assertNull(sparkPlugs.lastServiceMileage)

        val cabinFilter = suggestions.first { it.rule.taskName == "Cabin air filter replacement" }
        assertNull(cabinFilter.lastServiceMileage)
    }

    @Test
    fun `logging rotation satisfies rotation and balance rule`() {
        val testNow = System.currentTimeMillis()
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = testNow,
                mileage = 12_000.0,
                description = "Tire rotation",
                cost = 40.0,
                category = MaintenanceCategory.TIRES,
                taskName = "Rotation",
            )
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(
            fwdCivic,
            latestMileage = 12_100.0,
            records = records,
            now = testNow,
        )

        val rotationAndBalance = suggestions.first { it.rule.taskName == "Rotation and Balance" }

        assertEquals(12_000.0, rotationAndBalance.lastServiceMileage)
        assertEquals(18_000.0, rotationAndBalance.nextDueMileage)
        assertEquals(ReminderStatus.OK, rotationAndBalance.status)
    }

    @Test
    fun `suggestionsFor respects custom upcoming window miles`() {
        val testNow = System.currentTimeMillis()
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = testNow,
                mileage = 20_000.0,
                description = "Engine oil change",
                cost = 50.0,
                category = MaintenanceCategory.FLUIDS,
            )
        )

        // Next due mileage is 25_000. Current mileage is 24_700 (300 miles away).
        // With window = 250 miles: 300 > 250 -> OK
        val suggestionsOk = MaintenanceScheduleEngine.suggestionsFor(
            vehicle = fwdCivic,
            latestMileage = 24_700.0,
            records = records,
            now = testNow,
            upcomingWindowMiles = 250,
        )
        val oilChangeOk = suggestionsOk.first { it.rule.taskName == "Engine oil change" }
        assertEquals(ReminderStatus.OK, oilChangeOk.status)

        // With window = 500 miles: 300 <= 500 -> UPCOMING
        val suggestionsUpcoming = MaintenanceScheduleEngine.suggestionsFor(
            vehicle = fwdCivic,
            latestMileage = 24_700.0,
            records = records,
            now = testNow,
            upcomingWindowMiles = 500,
        )
        val oilChangeUpcoming = suggestionsUpcoming.first { it.rule.taskName == "Engine oil change" }
        assertEquals(ReminderStatus.UPCOMING, oilChangeUpcoming.status)
    }

    @Test
    fun `custom upcoming window days affects status`() {
        val testNow = System.currentTimeMillis()
        val fifteenDaysMillis = TimeUnit.DAYS.toMillis(15)
        val sixMonthsAgoPlus15Days = Instant.ofEpochMilli(testNow)
            .atZone(ZoneId.systemDefault())
            .minusMonths(6)
            .toInstant()
            .toEpochMilli() + fifteenDaysMillis

        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = sixMonthsAgoPlus15Days,
                mileage = 10_000.0,
                taskName = "Engine oil change",
                description = "Oil change",
                cost = 50.0,
                category = MaintenanceCategory.FLUIDS,
            )
        )

        // With upcomingWindowDays = 7: due in 15 days > 7 days -> OK
        val suggestionsOk = MaintenanceScheduleEngine.suggestionsFor(
            vehicle = fwdCivic,
            latestMileage = 10_000.0,
            records = records,
            now = testNow,
            upcomingWindowDays = 7,
        )
        val oilChangeOk = suggestionsOk.first { it.rule.taskName == "Engine oil change" }
        assertEquals(ReminderStatus.OK, oilChangeOk.status)

        // With upcomingWindowDays = 20: due in 15 days <= 20 days -> UPCOMING
        val suggestionsUpcoming = MaintenanceScheduleEngine.suggestionsFor(
            vehicle = fwdCivic,
            latestMileage = 10_000.0,
            records = records,
            now = testNow,
            upcomingWindowDays = 20,
        )
        val oilChangeUpcoming = suggestionsUpcoming.first { it.rule.taskName == "Engine oil change" }
        assertEquals(ReminderStatus.UPCOMING, oilChangeUpcoming.status)
    }

    @Test
    fun `logging rust proofing or paint protection satisfies respective rule`() {
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = 0,
                mileage = 10_000.0,
                description = "Applied rust proofing undercoat",
                cost = 120.0,
                category = MaintenanceCategory.OTHER,
            ),
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = 0,
                mileage = 12_000.0,
                description = "Paint protection ceramic coat",
                cost = 200.0,
                category = MaintenanceCategory.OTHER,
            )
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 13_000.0, records = records)

        val rustPrevention = suggestions.first { it.rule.taskName == "Rust prevention" }
        assertEquals(10_000.0, rustPrevention.lastServiceMileage)

        val paintProtection = suggestions.first { it.rule.taskName == "Paint protection" }
        assertEquals(12_000.0, paintProtection.lastServiceMileage)
    }

    @Test
    fun `untagged record in a new fine-grained category matches by keyword but not across categories`() {
        val records = listOf(
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = 0,
                mileage = 15_000.0,
                description = "Replaced cabin air filter",
                cost = 30.0,
                category = MaintenanceCategory.FILTERS,
            ),
            // Same keywords, but BODY must not satisfy a FILTERS rule.
            MaintenanceRecord(
                vehicleId = fwdCivic.id,
                date = 0,
                mileage = 16_000.0,
                description = "Engine air filter",
                cost = 30.0,
                category = MaintenanceCategory.BODY,
            ),
        )

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(fwdCivic, latestMileage = 16_100.0, records = records)

        assertEquals(15_000.0, suggestions.first { it.rule.taskName == "Cabin air filter replacement" }.lastServiceMileage)
        assertNull(suggestions.first { it.rule.taskName == "Engine air filter replacement" }.lastServiceMileage)
    }

    @Test
    fun `categoryForTask resolves built-in tasks to their current category`() {
        assertEquals(MaintenanceCategory.FILTERS, MaintenanceScheduleRules.categoryForTask("engine AIR filter replacement"))
        assertEquals(MaintenanceCategory.ENGINE, MaintenanceScheduleRules.categoryForTask("Spark plug replacement"))
        assertNull(MaintenanceScheduleRules.categoryForTask("Not a real task"))
    }

    @Test
    fun `time-only rules sort alongside mileage rules without crashing`() {
        // Rules with only a month interval have no next-due mileage. They must still be
        // comparable with mileage-based rules of the same status, and sort after them.
        val timeOnlyRules = (1..12).map { i ->
            MaintenanceRule(
                taskName = "Seasonal check $i",
                category = MaintenanceCategory.OTHER,
                intervalMonths = 12 + i,
                isCustom = true,
            )
        }

        val suggestions = MaintenanceScheduleEngine.suggestionsFor(
            vehicle = fwdCivic,
            latestMileage = 1_000.0,
            records = emptyList(),
            customRules = timeOnlyRules,
        )

        val ok = suggestions.filter { it.status == ReminderStatus.OK }
        assertEquals(12, ok.count { it.nextDueMileage == null })
        assertTrue(ok.any { it.nextDueMileage != null })
        val firstTimeOnly = ok.indexOfFirst { it.nextDueMileage == null }
        assertTrue(ok.drop(firstTimeOnly).all { it.nextDueMileage == null })
        assertEquals(
            (1..12).map { "Seasonal check $it" },
            ok.drop(firstTimeOnly).map { it.rule.taskName },
        )
    }
}
