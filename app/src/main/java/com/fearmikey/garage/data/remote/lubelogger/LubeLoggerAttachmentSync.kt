package com.fearmikey.garage.data.remote.lubelogger

import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.google.gson.JsonObject

// ---------------------------------------------------------------------------------------------
// Attachment mirroring for maintenance records (LubeLogger service and repair records)
//
// A LubeLogger record's `files` list holds uploaded documents (location "/documents/<guid>.<ext>")
// and links (location = the URL). Garage mirrors documents both ways and never deletes or
// overwrites a file on either side:
// - server documents Garage hasn't seen yet are downloaded and appended to the record;
// - Garage attachments that aren't on the server yet are uploaded and appended to the record's
//   server `files`, keeping every existing entry (links stay links, untouched);
// - removing an attachment in Garage only removes the local copy. Its location stays in
//   MaintenanceRecord.lubeLoggerFileLocations, so it isn't downloaded again.
// The planning and bookkeeping below are pure functions; LubeLoggerSyncWorker does the I/O.
// ---------------------------------------------------------------------------------------------

/** An uploaded document in a LubeLogger record's `files` list. */
data class LubeLoggerServerFile(val name: String, val location: String)

/** What one sync pass has to transfer for a record. */
data class AttachmentSyncPlan(
    val toDownload: List<LubeLoggerServerFile>,
    val toUpload: List<MaintenanceAttachment>,
) {
    val isEmpty: Boolean get() = toDownload.isEmpty() && toUpload.isEmpty()
}

private const val FILE_NAME_KEY = "name"
private const val FILE_LOCATION_KEY = "location"
private const val FILE_PENDING_KEY = "isPending"

private fun JsonObject.stringField(key: String): String? =
    keySet().firstOrNull { it.equals(key, ignoreCase = true) }
        ?.let { get(it) }
        ?.takeIf { it.isJsonPrimitive }
        ?.asString

private fun JsonObject.booleanField(key: String): Boolean =
    keySet().firstOrNull { it.equals(key, ignoreCase = true) }
        ?.let { get(it) }
        ?.takeIf { it.isJsonPrimitive }
        ?.let { runCatching { it.asBoolean }.getOrNull() } == true

/** "documents/a.pdf" and "/documents/a.pdf" are the same server file. */
internal fun normalizeLubeLoggerLocation(location: String): String = "/" + location.trim().trimStart('/')

/** True for a server-stored document (LubeLogger's own rule); links and temp uploads are not. */
internal fun isLubeLoggerDocumentLocation(location: String): Boolean =
    normalizeLubeLoggerLocation(location).startsWith("/documents/")

/** Parses one `files` entry (or an upload response entry) into a document, or null for links. */
internal fun JsonObject.toServerFileOrNull(): LubeLoggerServerFile? {
    val location = stringField(FILE_LOCATION_KEY)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (!isLubeLoggerDocumentLocation(location) || booleanField(FILE_PENDING_KEY)) return null
    val name = stringField(FILE_NAME_KEY)?.trim()?.takeIf { it.isNotEmpty() }
        ?: location.substringAfterLast('/')
    return LubeLoggerServerFile(name = name, location = location)
}

/** The uploaded documents among a record's [files], without duplicates. */
fun serverDocuments(files: List<JsonObject>?): List<LubeLoggerServerFile> =
    files.orEmpty()
        .mapNotNull { it.toServerFileOrNull() }
        .distinctBy { normalizeLubeLoggerLocation(it.location) }

/**
 * Decides what to transfer for [record] given its server copy's [serverFiles]: server documents
 * the record has never mirrored are downloaded; attachments without a server copy are uploaded.
 */
fun planAttachmentSync(record: MaintenanceRecord, serverFiles: List<JsonObject>?): AttachmentSyncPlan {
    val known = (record.lubeLoggerFileLocations + record.attachments.mapNotNull { it.lubeLoggerLocation })
        .map(::normalizeLubeLoggerLocation)
        .toSet()
    return AttachmentSyncPlan(
        toDownload = serverDocuments(serverFiles).filter { normalizeLubeLoggerLocation(it.location) !in known },
        toUpload = record.attachments.filter { it.lubeLoggerLocation == null },
    )
}

/** [record] with a downloaded server file appended as an attachment stored as [filename]. */
fun MaintenanceRecord.withDownloadedAttachment(file: LubeLoggerServerFile, filename: String): MaintenanceRecord = copy(
    attachments = attachments + MaintenanceAttachment(filename = filename, name = file.name, lubeLoggerLocation = file.location),
    lubeLoggerFileLocations = (lubeLoggerFileLocations + file.location).distinct(),
)

/**
 * [record] after its attachments were uploaded: [uploaded] maps an attachment's stored filename to
 * the server file it became. Attachments not in the map stay unsynced for the next pass.
 */
fun MaintenanceRecord.withUploadedAttachments(uploaded: Map<String, LubeLoggerServerFile>): MaintenanceRecord {
    if (uploaded.isEmpty()) return this
    return copy(
        attachments = attachments.map { attachment ->
            uploaded[attachment.filename]?.let { attachment.copy(lubeLoggerLocation = it.location) } ?: attachment
        },
        lubeLoggerFileLocations = (lubeLoggerFileLocations + uploaded.values.map { it.location }).distinct(),
    )
}

/** The server record's [files] with [added] appended; every existing entry (links too) is kept. */
fun filesWithUploads(files: List<JsonObject>?, added: List<LubeLoggerServerFile>): List<JsonObject> =
    files.orEmpty() + added.map { file ->
        JsonObject().apply {
            addProperty(FILE_NAME_KEY, file.name)
            addProperty(FILE_LOCATION_KEY, file.location)
        }
    }

/**
 * The file name to upload [attachment] under. LubeLogger keeps the extension of the uploaded name
 * for its stored copy and shows the name in its web UI, so the name must end in the stored file's
 * real extension (a picked "photo.png" is stored re-encoded as JPEG and goes up as "photo.jpg").
 */
fun uploadFileName(attachment: MaintenanceAttachment): String {
    val ext = attachment.extension
    val name = attachment.name?.trim()?.takeIf { it.isNotEmpty() }?.replace('/', '_') ?: return attachment.filename
    if (ext.isEmpty() || name.endsWith(".$ext", ignoreCase = true)) return name
    val nameExt = name.substringAfterLast('.', "")
    val base = if (nameExt.isNotEmpty() && nameExt.length <= 5 && nameExt.all { it.isLetterOrDigit() }) name.substringBeforeLast('.') else name
    return "${base.ifEmpty { "file" }}.$ext"
}

/** MIME type for uploading a stored attachment. */
fun attachmentMimeType(attachment: MaintenanceAttachment): String = when (attachment.extension) {
    "pdf" -> "application/pdf"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "heic" -> "image/heic"
    "heif" -> "image/heif"
    "bmp" -> "image/bmp"
    "txt" -> "text/plain"
    else -> "application/octet-stream"
}

/**
 * Applies one pass's file bookkeeping ([before] -> [after]) to [current], the record as stored now
 * (the user may have edited it while files transferred). Attachments still in [current] take
 * their server location from [after]; newly downloaded ones are appended; attachments the user
 * removed meanwhile stay removed. Every other field comes from [current].
 */
fun mergeAttachmentSyncResult(current: MaintenanceRecord, before: MaintenanceRecord, after: MaintenanceRecord): MaintenanceRecord {
    val afterByFilename = after.attachments.associateBy { it.filename }
    val beforeFilenames = before.attachments.map { it.filename }.toSet()
    val currentFilenames = current.attachments.map { it.filename }.toSet()
    return current.copy(
        attachments = current.attachments.map { afterByFilename[it.filename] ?: it } +
            after.attachments.filter { it.filename !in beforeFilenames && it.filename !in currentFilenames },
        lubeLoggerFileLocations = (current.lubeLoggerFileLocations + after.lubeLoggerFileLocations).distinct(),
    )
}
