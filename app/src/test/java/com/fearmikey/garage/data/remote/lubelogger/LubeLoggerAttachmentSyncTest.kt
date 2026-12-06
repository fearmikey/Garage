package com.fearmikey.garage.data.remote.lubelogger

import com.fearmikey.garage.data.local.entity.LubeLoggerRecordType
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LubeLoggerAttachmentSyncTest {

    private fun file(name: String, location: String, pending: Boolean? = null) = JsonObject().apply {
        addProperty("name", name)
        addProperty("location", location)
        pending?.let { addProperty("isPending", it) }
    }

    private fun record(
        attachments: List<MaintenanceAttachment> = emptyList(),
        known: List<String> = emptyList(),
    ) = MaintenanceRecord(
        id = 1,
        vehicleId = 1,
        date = 0,
        mileage = 1000.0,
        description = "Oil change",
        cost = 50.0,
        category = MaintenanceCategory.FLUIDS,
        attachments = attachments,
        lubeLoggerId = 7,
        lubeLoggerSyncHash = "h",
        lubeLoggerRecordType = LubeLoggerRecordType.SERVICE,
        lubeLoggerFileLocations = known,
    )

    @Test
    fun `server documents exclude links and pending temp uploads`() {
        val files = listOf(
            file("invoice.pdf", "/documents/a.pdf"),
            file("Parts store", "https://example.com/part"),
            file("photo.jpg", "documents/b.jpg"),
            file("draft.pdf", "/temp/c.pdf", pending = true),
            file("dupe.pdf", "documents/a.pdf"),
        )
        assertEquals(
            listOf(LubeLoggerServerFile("invoice.pdf", "/documents/a.pdf"), LubeLoggerServerFile("photo.jpg", "documents/b.jpg")),
            serverDocuments(files),
        )
    }

    @Test
    fun `server file keys are read case-insensitively and a missing name falls back to the file`() {
        val pascal = JsonParser.parseString("""{"Name":"Receipt.PDF","Location":"/documents/x.pdf","IsPending":false}""").asJsonObject
        val unnamed = JsonParser.parseString("""{"location":"/documents/y.png"}""").asJsonObject
        assertEquals(LubeLoggerServerFile("Receipt.PDF", "/documents/x.pdf"), pascal.toServerFileOrNull())
        assertEquals(LubeLoggerServerFile("y.png", "/documents/y.png"), unnamed.toServerFileOrNull())
        assertNull(JsonParser.parseString("""{"name":"no location"}""").asJsonObject.toServerFileOrNull())
    }

    @Test
    fun `new server files are downloaded and garage-only attachments uploaded`() {
        val local = record(
            attachments = listOf(
                MaintenanceAttachment("synced.pdf", "synced.pdf", "/documents/s.pdf"),
                MaintenanceAttachment("garage.jpg"),
            ),
            known = listOf("/documents/s.pdf"),
        )
        val plan = planAttachmentSync(local, listOf(file("synced.pdf", "/documents/s.pdf"), file("new.pdf", "/documents/n.pdf")))
        assertEquals(listOf(LubeLoggerServerFile("new.pdf", "/documents/n.pdf")), plan.toDownload)
        assertEquals(listOf(MaintenanceAttachment("garage.jpg")), plan.toUpload)
    }

    @Test
    fun `an attachment removed in garage is not downloaded again`() {
        // The user removed the downloaded file; its location stays known.
        val local = record(attachments = emptyList(), known = listOf("/documents/gone.pdf"))
        assertTrue(planAttachmentSync(local, listOf(file("gone.pdf", "documents/gone.pdf"))).isEmpty)
    }

    @Test
    fun `a file deleted on the server is neither re-uploaded nor removed locally`() {
        val local = record(
            attachments = listOf(MaintenanceAttachment("kept.pdf", "kept.pdf", "/documents/k.pdf")),
            known = listOf("/documents/k.pdf"),
        )
        assertTrue(planAttachmentSync(local, emptyList()).isEmpty)
        assertTrue(planAttachmentSync(local, null).isEmpty)
    }

    @Test
    fun `downloaded file is appended and remembered`() {
        val updated = record(attachments = listOf(MaintenanceAttachment("mine.jpg")))
            .withDownloadedAttachment(LubeLoggerServerFile("invoice.pdf", "/documents/n.pdf"), "uuid.pdf")
        assertEquals(
            listOf(MaintenanceAttachment("mine.jpg"), MaintenanceAttachment("uuid.pdf", "invoice.pdf", "/documents/n.pdf")),
            updated.attachments,
        )
        assertEquals(listOf("/documents/n.pdf"), updated.lubeLoggerFileLocations)
    }

    @Test
    fun `uploaded attachments get their server location, failed ones stay unsynced`() {
        val updated = record(attachments = listOf(MaintenanceAttachment("a.jpg"), MaintenanceAttachment("b.pdf")))
            .withUploadedAttachments(mapOf("a.jpg" to LubeLoggerServerFile("a.jpg", "/documents/1.jpg")))
        assertEquals(listOf(MaintenanceAttachment("a.jpg", null, "/documents/1.jpg"), MaintenanceAttachment("b.pdf")), updated.attachments)
        assertEquals(listOf("/documents/1.jpg"), updated.lubeLoggerFileLocations)
        assertEquals(listOf(MaintenanceAttachment("b.pdf")), planAttachmentSync(updated, filesWithUploads(null, listOf(LubeLoggerServerFile("a.jpg", "/documents/1.jpg")))).toUpload)
    }

    @Test
    fun `uploads are appended to the server files, keeping documents and links`() {
        val link = file("Shop", "https://shop.example/x")
        val doc = file("old.pdf", "/documents/old.pdf")
        val result = filesWithUploads(listOf(doc, link), listOf(LubeLoggerServerFile("new.jpg", "/documents/new.jpg")))
        assertEquals(3, result.size)
        assertEquals(doc, result[0])
        assertEquals(link, result[1])
        assertEquals("/documents/new.jpg", result[2].get("location").asString)
        assertEquals("new.jpg", result[2].get("name").asString)
    }

    @Test
    fun `upload name keeps the real extension`() {
        assertEquals("invoice.pdf", uploadFileName(MaintenanceAttachment("u.pdf", "invoice.pdf")))
        assertEquals("Invoice.pdf", uploadFileName(MaintenanceAttachment("u.pdf", "Invoice")))
        assertEquals("u.jpg", uploadFileName(MaintenanceAttachment("u.jpg")))
        assertEquals("a_b.png", uploadFileName(MaintenanceAttachment("u.png", "a/b.png")))
        assertEquals("second-receipt.jpg", uploadFileName(MaintenanceAttachment("u.jpg", "second-receipt.png")))
        assertEquals("Oil change v2.0 receipt.pdf", uploadFileName(MaintenanceAttachment("u.pdf", "Oil change v2.0 receipt")))
        assertEquals("application/pdf", attachmentMimeType(MaintenanceAttachment("u.pdf")))
        assertEquals("application/octet-stream", attachmentMimeType(MaintenanceAttachment("u.docx")))
    }

    @Test
    fun `merge keeps edits made during the transfer`() {
        val before = record(attachments = listOf(MaintenanceAttachment("a.jpg"), MaintenanceAttachment("b.jpg")))
        val after = before
            .withUploadedAttachments(mapOf("a.jpg" to LubeLoggerServerFile("a.jpg", "/documents/1.jpg")))
            .withDownloadedAttachment(LubeLoggerServerFile("srv.pdf", "/documents/2.pdf"), "d.pdf")
        // Meanwhile the user renamed the record and removed b.jpg.
        val current = before.copy(description = "Oil + filter", attachments = listOf(MaintenanceAttachment("a.jpg")))

        val merged = mergeAttachmentSyncResult(current, before, after)

        assertEquals("Oil + filter", merged.description)
        assertEquals(
            listOf(MaintenanceAttachment("a.jpg", null, "/documents/1.jpg"), MaintenanceAttachment("d.pdf", "srv.pdf", "/documents/2.pdf")),
            merged.attachments,
        )
        assertEquals(listOf("/documents/1.jpg", "/documents/2.pdf"), merged.lubeLoggerFileLocations)
    }

    @Test
    fun `unlinking for a service-repair move marks every attachment for upload`() {
        val linked = record(
            attachments = listOf(MaintenanceAttachment("a.jpg", null, "/documents/1.jpg")),
            known = listOf("/documents/1.jpg"),
        )
        val unlinked = linked.unlinkedFromLubeLogger()
        assertNull(unlinked.lubeLoggerId)
        assertNull(unlinked.lubeLoggerRecordType)
        assertEquals(emptyList<String>(), unlinked.lubeLoggerFileLocations)
        assertEquals(listOf(MaintenanceAttachment("a.jpg")), planAttachmentSync(unlinked, emptyList()).toUpload)
    }

    @Test
    fun `pulling a server edit keeps the record's attachments`() {
        val existing = record(
            attachments = listOf(MaintenanceAttachment("a.jpg", null, "/documents/1.jpg")),
            known = listOf("/documents/1.jpg", "/documents/removed.pdf"),
        )
        val dto = LubeLoggerServiceRecordDto(id = 7, date = "2025-07-25", odometer = "1000", description = "Oil change", cost = "60")
        val pulled = dto.toMaintenanceRecord(localVehicleId = 1, existing = existing)!!
        assertEquals(existing.attachments, pulled.attachments)
        assertEquals(existing.lubeLoggerFileLocations, pulled.lubeLoggerFileLocations)
        assertEquals(60.0, pulled.cost, 0.0)
    }

    @Test
    fun `pushing a record keeps the server's files untouched`() {
        val serverFiles = listOf(file("old.pdf", "/documents/old.pdf"), file("Shop", "https://shop.example/x"))
        val remote = LubeLoggerServiceRecordDto(id = 7, date = "2025-07-25", odometer = "1000", description = "Oil change", files = serverFiles)
        val dto = record(attachments = listOf(MaintenanceAttachment("garage.jpg"))).toLubeLoggerDto(99, "imperial", remote)
        assertEquals(serverFiles, dto.files)
    }
}
