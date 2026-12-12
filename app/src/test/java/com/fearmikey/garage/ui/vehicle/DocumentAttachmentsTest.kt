package com.fearmikey.garage.ui.vehicle

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Standard Documents slots accept a photo or a PDF (issue #84). */
class DocumentAttachmentsTest {

    @Test
    fun `picker offers photos and PDFs`() {
        assertArrayEquals(arrayOf("image/*", "application/pdf"), DOCUMENT_SLOT_PICKER_TYPES)
    }

    @Test
    fun `stored PDF names are recognized`() {
        assertTrue(isPdfFilename("3f1c2a.pdf"))
        assertTrue(isPdfFilename("SCAN.PDF"))
        assertFalse(isPdfFilename("3f1c2a.jpg"))
        assertFalse(isPdfFilename("pdf.png"))
        assertFalse(isPdfFilename(null))
    }

    @Test
    fun `picked PDFs are recognized by MIME type or URI ending`() {
        assertTrue(isPdfPick("application/pdf", "content://com.android.providers.downloads.documents/document/42"))
        assertTrue(isPdfPick(null, "file:///sdcard/Download/receipt.pdf"))
        assertFalse(isPdfPick("image/jpeg", "content://media/external/images/media/7"))
        assertFalse(isPdfPick(null, "content://media/external/images/media/7"))
    }
}
