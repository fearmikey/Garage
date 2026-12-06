package com.fearmikey.garage.data.local

import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The data side of the v38 -> v39 migration (receiptUri -> attachments) and its converters. */
class MaintenanceAttachmentConversionTest {
    private val converters = Converters()

    @Test
    fun `legacy receipt becomes a single attachment`() {
        val json = legacyReceiptToAttachmentsJson("3f1c.pdf")
        assertEquals(listOf(MaintenanceAttachment(filename = "3f1c.pdf")), converters.toMaintenanceAttachments(json))
    }

    @Test
    fun `no receipt or a blank one keeps the empty default`() {
        assertNull(legacyReceiptToAttachmentsJson(null))
        assertNull(legacyReceiptToAttachmentsJson(""))
        assertNull(legacyReceiptToAttachmentsJson("   "))
    }

    @Test
    fun `legacy receipt filename is trimmed`() {
        assertEquals(listOf(MaintenanceAttachment(filename = "a.jpg")), MaintenanceAttachment.fromLegacyReceipt(" a.jpg "))
    }

    @Test
    fun `attachments round trip through the converter`() {
        val attachments = listOf(
            MaintenanceAttachment(filename = "a.jpg"),
            MaintenanceAttachment(filename = "b.pdf", name = "Invoice März.pdf", lubeLoggerLocation = "/documents/b.pdf"),
        )
        assertEquals(attachments, converters.toMaintenanceAttachments(converters.fromMaintenanceAttachments(attachments)))
    }

    @Test
    fun `column default and broken JSON read as no attachments`() {
        assertEquals(emptyList<MaintenanceAttachment>(), converters.toMaintenanceAttachments("[]"))
        assertEquals(emptyList<MaintenanceAttachment>(), converters.toMaintenanceAttachments(null))
        assertEquals(emptyList<MaintenanceAttachment>(), converters.toMaintenanceAttachments("{not json"))
    }

    @Test
    fun `entries without a filename are dropped`() {
        val json = """[{"name":"orphan"},{"filename":""},{"filename":"ok.png"}]"""
        assertEquals(listOf(MaintenanceAttachment(filename = "ok.png")), converters.toMaintenanceAttachments(json))
    }

    @Test
    fun `string lists round trip`() {
        val values = listOf("/documents/a.pdf", "/documents/b.jpg")
        assertEquals(values, converters.toStringList(converters.fromStringList(values)))
        assertEquals(emptyList<String>(), converters.toStringList("[]"))
        assertEquals(emptyList<String>(), converters.toStringList("garbage"))
    }

    @Test
    fun `file type helpers`() {
        assertEquals(true, MaintenanceAttachment("x.PDF").isPdf)
        assertEquals(true, MaintenanceAttachment("x.jpeg").isImage)
        assertEquals(false, MaintenanceAttachment("x.docx").isImage)
        assertEquals("", MaintenanceAttachment("noext").extension)
    }
}
