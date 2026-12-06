package com.fearmikey.garage.data.local.entity

/**
 * One file (receipt, invoice, photo, PDF...) attached to a [MaintenanceRecord].
 *
 * Stored as JSON in [MaintenanceRecord.attachments] (see Converters).
 *
 * @property filename The file under
 *   [com.fearmikey.garage.data.repository.ImageStorageManager.imagesDir], e.g. "3f1c....pdf".
 *   It ships with the ZIP/WebDAV backup because the whole directory is backed up.
 * @property name The original file name to show (e.g. "invoice.pdf" as uploaded to LubeLogger),
 *   or null for files picked in Garage before names were kept.
 * @property lubeLoggerLocation The server path of the LubeLogger copy (e.g.
 *   "/documents/abc.pdf") once this file is mirrored there, or null while it only exists in
 *   Garage (the next sync uploads it).
 */
data class MaintenanceAttachment(
    val filename: String,
    val name: String? = null,
    val lubeLoggerLocation: String? = null,
) {
    val isPdf: Boolean get() = extension == "pdf"

    val isImage: Boolean get() = extension in IMAGE_EXTENSIONS

    /** Lower-case extension of the stored file, or "" when it has none. */
    val extension: String get() = filename.substringAfterLast('.', "").lowercase()

    companion object {
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

        /** The attachment list for a record that had only the pre-v39 single `receiptUri`. */
        fun fromLegacyReceipt(receiptUri: String?): List<MaintenanceAttachment> =
            receiptUri?.trim()?.takeIf { it.isNotEmpty() }?.let { listOf(MaintenanceAttachment(filename = it)) }.orEmpty()
    }
}
