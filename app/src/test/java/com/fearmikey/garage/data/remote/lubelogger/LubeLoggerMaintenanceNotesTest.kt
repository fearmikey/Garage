package com.fearmikey.garage.data.remote.lubelogger

import com.fearmikey.garage.data.local.entity.LubeLoggerRecordType
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.google.gson.Gson
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Maintenance record notes (issue #72): raw Markdown synced both ways with LubeLogger. */
class LubeLoggerMaintenanceNotesTest {

    private val day: Long = Calendar.getInstance().apply { set(2025, Calendar.MARCH, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private val markdown = """
        ## Parts
        - **Oil:** 5W-30 _full synthetic_, 4.5 qt
        - Filter: [Wix 51348](https://example.com/wix?id=51348&ref=garage)

        1. Drained warm
        2. `torque` drain plug to 25 ft-lb

        > Next time: replace crush washer
    """.trimIndent()

    private fun record(notes: String = "", lubeLoggerId: Int? = 7, hash: String? = null) = MaintenanceRecord(
        vehicleId = 1, date = day, mileage = 50000.0, description = "Oil change", cost = 60.0,
        category = MaintenanceCategory.FLUIDS, taskName = "Engine oil & filter", notes = notes,
        lubeLoggerId = lubeLoggerId, lubeLoggerSyncHash = hash,
    )

    private fun serviceDto(notes: String?) = LubeLoggerServiceRecordDto(
        id = 7, date = "2025-03-01", odometer = "50000", description = "Oil change", cost = "60.00", notes = notes,
        extraFields = listOf(LubeLoggerExtraFieldDto("Garage Category", "FLUIDS"), LubeLoggerExtraFieldDto("Garage Task", "Engine oil & filter")),
    )

    @Test
    fun `push sends Garage notes on service and repair records`() {
        val server = serviceDto("old server text")
        assertEquals(markdown, record(markdown).toLubeLoggerDto(42, remote = server).notes)
        assertEquals(markdown, record(markdown).toLubeLoggerRepairDto(42, remote = null).notes)
        // A note cleared in Garage clears it on the server too.
        assertEquals("", record("").toLubeLoggerDto(42, remote = server).notes)
    }

    @Test
    fun `pull imports server notes for service and repair records`() {
        assertEquals(markdown, serviceDto(markdown).toMaintenanceRecord(5L)!!.notes)
        val repair = LubeLoggerRepairRecordDto(id = 9, date = "2025-03-01", odometer = "1000", description = "Alternator", notes = markdown)
        assertEquals(markdown, repair.toMaintenanceRecord(5L)!!.notes)
        assertEquals("", serviceDto(null).toMaintenanceRecord(5L)!!.notes)
    }

    @Test
    fun `windows line endings from the server are normalized`() {
        val crlf = markdown.replace("\n", "\r\n")
        assertEquals(markdown, serviceDto(crlf).toMaintenanceRecord(5L)!!.notes)
    }

    @Test
    fun `markdown round-trips unchanged through the mapper and JSON`() {
        val gson = Gson()
        val pushed = gson.fromJson(gson.toJson(record(markdown).toLubeLoggerDto(42)), LubeLoggerServiceRecordDto::class.java)
        val pulled = pushed.copy(id = 7).toMaintenanceRecord(1L, existing = record())!!
        assertEquals(markdown, pulled.notes)
        assertEquals(record(markdown).syncFingerprint(), pulled.syncFingerprint())

        val pushedRepair = gson.fromJson(gson.toJson(record(markdown).toLubeLoggerRepairDto(42)), LubeLoggerRepairRecordDto::class.java)
        assertEquals(markdown, pushedRepair.copy(id = 7).toMaintenanceRecord(1L)!!.notes)
    }

    @Test
    fun `fingerprint without notes is unchanged so stored hashes stay valid`() {
        val legacy = "2025-03-01|50000|Oil change|60.00|FLUIDS|Engine oil & filter|false"
        assertEquals(legacy, record().syncFingerprint())
        assertTrue(record("Note").syncFingerprint().startsWith("$legacy|"))
        assertTrue(record("a").syncFingerprint() != record("b").syncFingerprint())
    }

    @Test
    fun `a record linked for the first time keeps its notes when the server has none`() {
        val unlinked = record(markdown, lubeLoggerId = null)
        assertEquals(markdown, serviceDto("").toMaintenanceRecord(1L, existing = unlinked)!!.notes)
        // Server notes win when both have some, and a linked record follows the server.
        assertEquals("server", serviceDto("server").toMaintenanceRecord(1L, existing = unlinked)!!.notes)
        assertEquals("", serviceDto("").toMaintenanceRecord(1L, existing = record(markdown))!!.notes)
    }

    @Test
    fun `withServerNotesIfBlank fills only blank notes`() {
        assertEquals("server", record("").withServerNotesIfBlank("server").notes)
        assertEquals("mine", record("mine").withServerNotesIfBlank("server").notes)
        assertEquals("", record("").withServerNotesIfBlank(null).notes)
    }

    /**
     * Upgrading: a record linked before notes synced, edited in Garage while its LubeLogger copy has
     * notes, is a conflict ("both changed"). Garage wins, but the server notes must survive.
     */
    @Test
    fun `conflict push keeps server notes Garage did not have yet`() = runTest {
        val serverNotes = "Torqued to **25 ft-lb**"
        val oldHash = record().syncFingerprint()
        val editedInGarage = record(hash = oldHash).copy(cost = 75.0)
        val server = serviceDto(serverNotes)
        var pushed: LubeLoggerServiceRecordDto? = null
        var savedLocal: MaintenanceRecord? = null

        syncLubeLoggerRecords(
            localRecords = listOf(editedInGarage),
            remoteRecords = listOf(server),
            pendingDeletes = emptyList(),
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { it.id ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint() },
            getRemoteFingerprint = { it.toMaintenanceRecord(1L)?.syncFingerprint().orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerDto(42, remote = remote) },
            toLocal = { dto, existing -> dto.toMaintenanceRecord(1L, existing = existing) },
            isSameReadingAs = { _, _ -> false },
            addLocal = { },
            updateLocal = { savedLocal = it },
            deleteLocal = { },
            addRemote = { null },
            updateRemote = { pushed = it; true },
            deleteRemote = { true },
            onPendingDeleteProcessed = { },
            withSyncState = { local, remoteId, hash ->
                local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash, lubeLoggerRecordType = LubeLoggerRecordType.SERVICE)
            },
            mergeBeforeOverwrite = { local, remote -> local.withServerNotesIfBlank(remote.notes) },
        )

        assertEquals("75.00", pushed!!.cost)
        assertEquals(serverNotes, pushed!!.notes)
        assertEquals(serverNotes, savedLocal!!.notes)
        assertEquals(savedLocal!!.syncFingerprint(), savedLocal!!.lubeLoggerSyncHash)
    }
}
