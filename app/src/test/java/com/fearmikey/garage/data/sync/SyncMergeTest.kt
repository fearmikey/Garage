package com.fearmikey.garage.data.sync

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergeTest {
    private val day = 86_400_000L
    private val jan10 = 20_000 * day // a UTC midnight

    private fun json(s: String): JsonObject = JsonParser.parseString(s).asJsonObject

    private fun rec(entity: String, uuid: String, fields: String, updatedAt: Long = 1_000, deleted: Boolean = false) =
        MergeRecord(entity, uuid, updatedAt, deleted, json(fields))

    private fun vehicle(uuid: String, fields: String, updatedAt: Long = 1_000) = rec("vehicles", uuid, fields, updatedAt)

    private fun fuel(uuid: String, vehicle: String, date: Long, mileage: Double, gallons: Double, cost: Double, updatedAt: Long = 1_000) =
        rec("fuel_records", uuid, """{"vehicleUuid":"$vehicle","date":$date,"mileage":$mileage,"gallons":$gallons,"totalCost":$cost,"isFullTank":1}""", updatedAt)

    @Test
    fun vehiclesMatchByVinIgnoringCaseAndSpaces() {
        val plan = SyncMerge.plan(
            listOf(vehicle("L1", """{"vin":"1hgcm82633a004352","year":2003,"make":"Honda","model":"Accord"}""")),
            listOf(vehicle("S1", """{"vin":"1HGCM 82633A004352","year":2004,"make":"Honda","model":"Accord EX"}""")),
        )
        assertEquals("S1", plan.renames["vehicles" to "L1"])
        assertEquals(1, plan.matches.size)
    }

    @Test
    fun vehiclesWithoutVinMatchByYearMakeModelAndTrim() {
        val local = listOf(
            vehicle("L1", """{"vin":null,"year":2018,"make":"Toyota ","model":"tacoma","trim":"TRD"}"""),
            vehicle("L2", """{"vin":"","year":2015,"make":"Mazda","model":"MX-5","trim":"Club"}"""),
        )
        val server = listOf(
            vehicle("S1", """{"vin":"5TFAZ5CN0JX000001","year":2018,"make":"Toyota","model":"Tacoma","trim":null}"""),
            vehicle("S2", """{"vin":"","year":2015,"make":"Mazda","model":"MX-5","trim":"Grand Touring"}"""),
        )
        val plan = SyncMerge.plan(local, server)
        assertEquals("S1", plan.renames["vehicles" to "L1"]) // trim missing on one side still matches
        assertNull(plan.renames["vehicles" to "L2"]) // different trims: a different car
    }

    @Test
    fun differentVinsNeverMatchEvenWithTheSameDescription() {
        val plan = SyncMerge.plan(
            listOf(vehicle("L1", """{"vin":"AAAAAAAAAAAAAAAAA","year":2020,"make":"Ford","model":"F-150"}""")),
            listOf(vehicle("S1", """{"vin":"BBBBBBBBBBBBBBBBB","year":2020,"make":"Ford","model":"F-150"}""")),
        )
        assertTrue(plan.matches.isEmpty())
    }

    @Test
    fun aVinMatchWinsOverAnEarlierLooseMatch() {
        // Two identical-looking trucks on the server; the local one has the second one's VIN.
        val plan = SyncMerge.plan(
            listOf(vehicle("L1", """{"vin":"CCCCCCCCCCCCCCCCC","year":2020,"make":"Ford","model":"F-150"}""")),
            listOf(
                vehicle("S1", """{"vin":"","year":2020,"make":"Ford","model":"F-150"}"""),
                vehicle("S2", """{"vin":"CCCCCCCCCCCCCCCCC","year":2020,"make":"Ford","model":"F-150"}"""),
            ),
        )
        assertEquals("S2", plan.renames["vehicles" to "L1"])
    }

    @Test
    fun eachServerVehicleMatchesOnce() {
        val v = """{"year":2010,"make":"VW","model":"Golf"}"""
        val plan = SyncMerge.plan(listOf(vehicle("L1", v), vehicle("L2", v)), listOf(vehicle("S1", v)))
        assertEquals("S1", plan.renames["vehicles" to "L1"])
        assertNull(plan.renames["vehicles" to "L2"])
    }

    @Test
    fun fuelRecordsMatchByVehicleDayOdometerAndAmount() {
        val v = """{"year":2010,"make":"VW","model":"Golf"}"""
        val local = listOf(
            vehicle("L1", v),
            fuel("LF1", "L1", jan10 + 3_600_000, 12000.0, 10.5, 42.0), // same day, different time
            fuel("LF2", "L1", jan10 + day, 12300.0, 9.0, 36.0), // only local
            fuel("LF3", "L1", jan10 + 2 * day, 12600.0, 8.0, 33.33), // same odometer + gallons, cost differs by a cent
        )
        val server = listOf(
            vehicle("S1", v),
            fuel("SF1", "S1", jan10, 12000.0, 10.5, 42.0),
            fuel("SF3", "S1", jan10 + 2 * day, 12600.0, 8.0, 33.34),
            fuel("SF9", "S1", jan10 + 5 * day, 13000.0, 9.0, 36.0), // only on the server
        )
        val plan = SyncMerge.plan(local, server)
        assertEquals("SF1", plan.renames["fuel_records" to "LF1"])
        assertEquals("SF3", plan.renames["fuel_records" to "LF3"])
        assertNull(plan.renames["fuel_records" to "LF2"])
        assertEquals(3, plan.matches.size) // the vehicle and two fill-ups
    }

    @Test
    fun recordsOfAnUnmatchedVehicleNeverMatch() {
        val local = listOf(
            vehicle("L1", """{"year":2010,"make":"VW","model":"Golf"}"""),
            fuel("LF1", "L1", jan10, 12000.0, 10.5, 42.0),
        )
        val server = listOf(
            vehicle("S1", """{"year":2012,"make":"VW","model":"Polo"}"""),
            fuel("SF1", "S1", jan10, 12000.0, 10.5, 42.0),
        )
        assertTrue(SyncMerge.plan(local, server).matches.isEmpty())
    }

    @Test
    fun serviceRecordsNeedTheSameTaskAndCost() {
        val v = """{"year":2010,"make":"VW","model":"Golf"}"""
        fun svc(uuid: String, veh: String, task: String?, desc: String, cost: Double) = rec(
            "maintenance_records", uuid,
            """{"vehicleUuid":"$veh","date":$jan10,"mileage":15000.0,"taskName":${task?.let { "\"$it\"" } ?: "null"},"description":"$desc","cost":$cost}""",
        )
        val local = listOf(vehicle("L1", v), svc("LM1", "L1", "Oil Change", "5W-30", 60.0), svc("LM2", "L1", null, "Wipers", 25.0), svc("LM3", "L1", "Tire Rotation", "", 20.0))
        val server = listOf(vehicle("S1", v), svc("SM1", "S1", "oil change", "5w-30 synthetic", 60.0), svc("SM2", "S1", null, "wipers", 25.0), svc("SM3", "S1", "Tire Rotation", "", 25.0))
        val plan = SyncMerge.plan(local, server)
        assertEquals("SM1", plan.renames["maintenance_records" to "LM1"])
        assertEquals("SM2", plan.renames["maintenance_records" to "LM2"])
        assertNull(plan.renames["maintenance_records" to "LM3"]) // different cost
    }

    @Test
    fun derivedKeysFollowTheMatchedVehicle() {
        val v = """{"year":2010,"make":"VW","model":"Golf"}"""
        val local = listOf(
            vehicle("L1", v),
            rec("vehicle_specs", "L1", """{"vehicleUuid":"L1","engineHp":110}"""),
            rec("ignored_maintenance_rules", "L1/Timing Belt", """{"vehicleUuid":"L1","taskName":"Timing Belt"}"""),
        )
        val server = listOf(vehicle("S1", v), rec("vehicle_specs", "S1", """{"vehicleUuid":"S1","engineHp":110}"""))
        val plan = SyncMerge.plan(local, server)
        assertEquals("S1", plan.renames["vehicle_specs" to "L1"])
        assertEquals(MergeWinner.SAME, plan.match("vehicle_specs", "S1")?.winner)
        // Not on the server: still re-keyed so it belongs to the server's vehicle.
        assertEquals("S1/Timing Belt", plan.renames["ignored_maintenance_rules" to "L1/Timing Belt"])
        assertNull(plan.match("ignored_maintenance_rules", "S1/Timing Belt"))
    }

    @Test
    fun sameUuidAlwaysMatchesAndNewerEditWins() {
        val local = listOf(vehicle("V", """{"year":2010,"make":"VW","model":"Golf","trim":"GTI"}""", updatedAt = 5_000))
        val server = listOf(vehicle("V", """{"year":2010,"make":"VW","model":"Golf","trim":"TDI"}""", updatedAt = 4_000))
        val plan = SyncMerge.plan(local, server)
        assertTrue(plan.renames.isEmpty())
        assertEquals(MergeWinner.LOCAL, plan.match("vehicles", "V")?.winner)

        val older = SyncMerge.plan(listOf(local[0].copy(updatedAt = 3_000)), server)
        assertEquals(MergeWinner.SERVER, older.match("vehicles", "V")?.winner)
    }

    @Test
    fun identicalContentIsSameDespiteNumberAndBooleanFormats() {
        val v = """{"year":2010,"make":"VW","model":"Golf"}"""
        val local = listOf(vehicle("L1", v), fuel("LF1", "L1", jan10, 12000.0, 10.5, 42.0, updatedAt = 9_000))
        val server = listOf(
            vehicle("S1", v),
            rec("fuel_records", "SF1", """{"vehicleUuid":"S1","date":$jan10,"mileage":12000,"gallons":10.5,"totalCost":42,"isFullTank":true,"fuelGrade":null}"""),
        )
        val plan = SyncMerge.plan(local, server)
        assertEquals(MergeWinner.SAME, plan.match("fuel_records", "SF1")?.winner)
        assertEquals(MergeWinner.SAME, plan.match("vehicles", "S1")?.winner)
    }

    @Test
    fun serverTombstonesOnlyMatchByUuid() {
        val v = """{"year":2010,"make":"VW","model":"Golf"}"""
        val plan = SyncMerge.plan(listOf(vehicle("L1", v)), listOf(rec("vehicles", "S1", v, deleted = true)))
        assertTrue(plan.matches.isEmpty())
    }

    @Test
    fun lubeLoggerLinkDecides() {
        val v = """{"year":2010,"make":"VW","model":"Golf"}"""
        val local = listOf(vehicle("L1", v), rec("vehicle_notes", "LN", """{"vehicleUuid":"L1","title":"Tires","content":"a","lubeLoggerId":7}"""))
        val server = listOf(vehicle("S1", v), rec("vehicle_notes", "SN", """{"vehicleUuid":"S1","title":"Tyres","content":"b","lubeLoggerId":7}"""))
        assertEquals("SN", SyncMerge.plan(local, server).renames["vehicle_notes" to "LN"])
    }

    @Test
    fun allKnownSpotsARestoredBackup() {
        val local = listOf(vehicle("V", "{}"), rec("fuel_records", "F", "{}"))
        assertTrue(SyncMerge.allKnown(local, listOf(vehicle("V", "{}"), rec("fuel_records", "F", "{}", deleted = true))))
        assertFalse(SyncMerge.allKnown(local, listOf(vehicle("V", "{}"))))
    }

    @Test
    fun mergePushesOnlyWhatTheServerLacksOrWhereThePhoneIsNewer() {
        fun out(uuid: String, updatedAt: Long = 10, deletedAt: Long? = null) =
            OutgoingRecord("fuel_records", uuid, updatedAt, deletedAt, 0, json("{}"), null)
        fun remote(uuid: String, updatedAt: Long = 5, deletedAt: Long? = null) =
            RemoteRecord("fuel_records", uuid, updatedAt, deletedAt, json("{}"))
        val plan = MergePlan(
            renames = emptyMap(),
            matches = listOf(
                MergeMatch("fuel_records", "L-newer", "S-newer", MergeWinner.LOCAL, 5),
                MergeMatch("fuel_records", "L-same", "S-same", MergeWinner.SAME, 5),
            ),
        )
        val local = listOf(
            out("S-newer"), // re-keyed, local version newer
            out("S-same"), // re-keyed, identical
            out("S-only"), // applied from the server (no match): must not bounce back
            out("L-only"), // only on this phone
            out("S-gone", deletedAt = 11), // deleted here, still live on the server
            out("X-gone", deletedAt = 11), // deleted here, unknown to the server
        )
        val server = listOf(remote("S-newer"), remote("S-same"), remote("S-only"), remote("S-gone", updatedAt = 7))
        val sent = SyncMerge.outgoing(local, server, plan).associateBy { it.uuid }
        assertEquals(setOf("S-newer", "L-only", "S-gone"), sent.keys)
        assertEquals(5L, sent.getValue("S-newer").base)
        assertEquals(0L, sent.getValue("L-only").base)
        assertEquals(7L, sent.getValue("S-gone").base)
    }
}
