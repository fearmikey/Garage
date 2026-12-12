package com.fearmikey.garage.data.sync

import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * The phone's apply side of a sync cycle on a real (desktop) SQLite: pulling pages where records
 * come before their vehicle, interrupted pulls, the server's answer to a push racing a newer local
 * edit, the file sweep, and the first-sync decisions.
 */
class SyncApplyIntegrityTest {

    private val vehicleUuid = "veh-1"

    private fun vehicle(updatedAt: Long = 3_000) = RemoteRecord(
        "vehicles", vehicleUuid, updatedAt, null,
        JsonObject().apply { addProperty("make", "Honda"); addProperty("model", "Civic"); addProperty("vin", ""); addProperty("trim", ""); addProperty("imageUri", "car.jpg") },
    )

    private fun fuel(uuid: String, notes: String = "fill-up", updatedAt: Long = 1_000) = RemoteRecord(
        "fuel_records", uuid, updatedAt, null,
        JsonObject().apply { addProperty("vehicleUuid", vehicleUuid); addProperty("date", 5); addProperty("mileage", 100.0); addProperty("fuelGrade", notes) },
    )

    /** A server feed: each page is the records of one `/changes` answer. */
    private class Feed(private val pages: List<List<RemoteRecord>>, private val failAt: Int? = null) {
        var calls = 0
        fun fetch(since: Long): ChangesPage {
            val i = since.toInt()
            calls++
            if (i == failAt) throw IOException("connection reset")
            return ChangesPage(pages[i], (i + 1).toLong(), more = i + 1 < pages.size)
        }
    }

    @Test
    fun aRecordOnAnEarlierPageThanItsVehicleIsNotLost() {
        // The vehicle was edited after its fill-ups, so the server lists it last (500 per page).
        val db = JdbcSupportDatabase.create()
        val feed = Feed(listOf(listOf(fuel("f1"), fuel("f2")), listOf(vehicle())))
        val r = db.engine().pull(feed::fetch)
        assertEquals(2L, db.long("SELECT COUNT(*) FROM fuel_records"))
        assertEquals(0, r.orphans)
        assertEquals(2L, db.engine().cursor())
        assertEquals(setOf("car.jpg"), r.files)
    }

    @Test
    fun anInterruptedPullNeverMovesTheCursorPastAWaitingRecord() {
        val db = JdbcSupportDatabase.create()
        val pages = listOf(listOf(fuel("f1")), listOf(fuel("f-other-vehicle").copy(fields = JsonObject().apply { addProperty("vehicleUuid", "veh-2") })), listOf(vehicle()))
        runCatching { db.engine().pull(Feed(pages, failAt = 2)::fetch) }
        // f1 is still waiting for its vehicle: the cursor stays before it.
        assertNull(db.engine().cursor())
        assertEquals(0L, db.long("SELECT COUNT(*) FROM fuel_records"))
        db.engine().pull(Feed(pages)::fetch)
        assertEquals(1L, db.long("SELECT COUNT(*) FROM fuel_records WHERE uuid = 'f1'"))
        assertEquals(3L, db.engine().cursor())
    }

    @Test
    fun aRecordWhoseVehicleIsGoneIsDroppedAfterTheLastPage() {
        val db = JdbcSupportDatabase.create()
        val r = db.engine().pull(Feed(listOf(listOf(vehicle()), listOf(fuel("f1").copy(fields = JsonObject().apply { addProperty("vehicleUuid", "deleted-vehicle") }))))::fetch)
        assertEquals(1, r.orphans)
        assertEquals(2L, db.engine().cursor())
    }

    @Test
    fun aNewerVersionOfAWaitingRecordWins() {
        val db = JdbcSupportDatabase.create()
        db.engine().pull(Feed(listOf(listOf(fuel("f1", "old")), listOf(fuel("f1", "new", updatedAt = 2_000), vehicle())))::fetch)
        assertEquals("new", db.str("SELECT fuelGrade FROM fuel_records WHERE uuid = 'f1'"))
    }

    @Test
    fun theServersAnswerToAPushNeverOverwritesANewerLocalEdit() {
        val db = JdbcSupportDatabase.create()
        db.engine().apply(listOf(vehicle(), fuel("f1")), force = false)
        db.execSQL("UPDATE OR ABORT fuel_records SET fuelGrade = 'pushed edit' WHERE uuid = 'f1'")
        val sentSeq = db.long("SELECT seq FROM sync_outbox WHERE uuid = 'f1'")
        // While the push is on its way, the user edits the row again.
        db.execSQL("UPDATE OR ABORT fuel_records SET fuelGrade = 'newer edit' WHERE uuid = 'f1'")
        val serverKept = fuel("f1", "web edit", updatedAt = 9_999_999_999_999)
        db.engine().apply(listOf(serverKept), force = true, sentSeqs = mapOf(("fuel_records" to "f1") to sentSeq))
        assertEquals("newer edit", db.str("SELECT fuelGrade FROM fuel_records WHERE uuid = 'f1'"))
        assertEquals(1L, db.long("SELECT COUNT(*) FROM sync_outbox WHERE uuid = 'f1'"))

        // Without a newer edit the server's version is taken and nothing stays queued.
        val nowSeq = db.long("SELECT seq FROM sync_outbox WHERE uuid = 'f1'")
        db.engine().apply(listOf(serverKept), force = true, sentSeqs = mapOf(("fuel_records" to "f1") to nowSeq))
        assertEquals("web edit", db.str("SELECT fuelGrade FROM fuel_records WHERE uuid = 'f1'"))
        assertEquals(0L, db.long("SELECT COUNT(*) FROM sync_outbox WHERE uuid = 'f1'"))
    }

    @Test
    fun mergingDuplicateVehiclesInTheBrowserKeepsTheirRecordsOnThePhone() {
        val db = JdbcSupportDatabase.create()
        val copy = vehicle().copy(uuid = "veh-copy")
        fun on(v: String, r: RemoteRecord) = r.copy(fields = r.fields.deepCopy().apply { addProperty("vehicleUuid", v) })
        db.engine().apply(listOf(vehicle(), copy, on("veh-copy", fuel("f1")), on("veh-copy", fuel("f2"))), force = false)
        // A local edit of f2 is still queued when the browser merges the copy into veh-1.
        db.execSQL("UPDATE OR ABORT fuel_records SET fuelGrade = 'phone edit' WHERE uuid = 'f2'")
        // Garage Server moves the records (earlier seq) and then deletes the copy, all on one page.
        val page = listOf(
            RemoteRecord("vehicles", "veh-copy", 5_000, 5_000, JsonObject()),
            on(vehicleUuid, fuel("f1", "moved", updatedAt = 4_000)),
            on(vehicleUuid, fuel("f2", "moved", updatedAt = 4_000)),
        )
        db.engine().apply(page, force = false, newCursor = 9)
        val vehicleId = db.long("SELECT id FROM vehicles WHERE uuid = ?", vehicleUuid)
        assertEquals(0L, db.long("SELECT COUNT(*) FROM vehicles WHERE uuid = 'veh-copy'"))
        assertEquals(vehicleId, db.long("SELECT vehicleId FROM fuel_records WHERE uuid = 'f1'"))
        assertEquals("moved", db.str("SELECT fuelGrade FROM fuel_records WHERE uuid = 'f1'"))
        // The queued edit survives on the kept vehicle and is still pushed.
        assertEquals(vehicleId, db.long("SELECT vehicleId FROM fuel_records WHERE uuid = 'f2'"))
        assertEquals("phone edit", db.str("SELECT fuelGrade FROM fuel_records WHERE uuid = 'f2'"))
        val out = db.engine().collectOutbox().single { it.uuid == "f2" }
        assertEquals(vehicleUuid, out.fields.get("vehicleUuid").asString)
    }

    @Test
    fun theFileSweepListsEveryFileTheRowsPointTo() {
        val db = JdbcSupportDatabase.create()
        db.engine().apply(listOf(vehicle()), force = false)
        val vehicleId = db.long("SELECT id FROM vehicles")
        db.execSQL("UPDATE vehicles SET imageUri2 = 'car2.jpg', imageUri3 = '../escape' WHERE id = ?", arrayOf(vehicleId))
        db.execSQL(
            "INSERT INTO maintenance_records (vehicleId, date, mileage, description, cost, category, attachments) VALUES (?, 1, 1, 'Brakes', 1, 'BRAKES', ?)",
            arrayOf<Any?>(vehicleId, """[{"filename":"invoice.pdf","name":"Invoice"}]"""),
        )
        db.execSQL("INSERT INTO vehicle_registration_insurance (vehicleId, registrationImageUri, purchaseImageUri) VALUES (?, 'reg.pdf', 'sale.jpg')", arrayOf(vehicleId))
        assertEquals(setOf("car.jpg", "car2.jpg", "invoice.pdf", "reg.pdf", "sale.jpg"), db.engine().referencedFiles())
        assertEquals(setOf("car.jpg", "car2.jpg", "reg.pdf", "sale.jpg"), db.engine().referencedFiles(excluded = setOf("maintenance_records")))
    }

    @Test
    fun anInterruptedFirstSyncDoesNotAskToReplace() {
        val local = listOf(
            MergeRecord("vehicles", "v1", 1, false, JsonObject()),
            MergeRecord("fuel_records", "f1", 1, false, JsonObject()),
            MergeRecord("fuel_records", "f2", 1, false, JsonObject()),
        )
        // The server got the first batch only.
        val server = listOf(MergeRecord("vehicles", "v1", 1, false, JsonObject()), MergeRecord("fuel_records", "f1", 1, false, JsonObject()))
        assertFalse(SyncMerge.allKnown(local, server))
        assertTrue(SyncMerge.serverKnown(local, server))
        assertFalse(SyncMerge.serverKnown(local, server + MergeRecord("fuel_records", "web-1", 1, false, JsonObject())))
    }

    @Test
    fun aMergeSendsTheLocalVersionsItReplacesAsLosingPushes() {
        fun json(s: String) = com.google.gson.JsonParser.parseString(s).asJsonObject
        val v = """"make":"Honda","model":"Civic","vin":"1HGCM82633A004352""""
        val local = listOf(
            MergeRecord("vehicles", "L-v", 500, false, json("{$v}")),
            MergeRecord("fuel_records", "L-f", 500, false, json("""{"vehicleUuid":"L-v","date":86400000,"mileage":100.0,"totalCost":40.0,"notes":"phone notes"}""")),
        )
        val server = listOf(
            MergeRecord("vehicles", "S-v", 400, false, json("{$v}")),
            MergeRecord("fuel_records", "S-f", 900, false, json("""{"vehicleUuid":"S-v","date":86400000,"mileage":100.0,"totalCost":40.0,"notes":"web notes"}""")),
        )
        val plan = SyncMerge.plan(local, server)
        // After re-keying the phone's rows carry the server uuids.
        val rekeyed = listOf(
            OutgoingRecord("vehicles", "S-v", 500, null, 0, json("{$v}"), null),
            OutgoingRecord("fuel_records", "S-f", 500, null, 0, json("""{"vehicleUuid":"S-v","notes":"phone notes"}"""), 7),
        )
        val losers = SyncMerge.losers(rekeyed, plan)
        assertEquals(listOf("S-f"), losers.map { it.uuid })
        val l = losers.single()
        assertTrue("stamped older than the server's version, so it loses", l.updatedAt < 900)
        assertEquals("phone notes", l.fields.get("notes").asString)
        assertNull(l.outboxSeq)
        assertEquals(0L, l.base)
    }
}
