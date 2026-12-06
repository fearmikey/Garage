package com.fearmikey.garage.ui.maintenance

import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fearmikey.garage.R
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import java.io.File

/** MIME types offered by the attachment picker. */
internal val ATTACHMENT_PICKER_TYPES = arrayOf("image/*", "application/pdf")

private fun MaintenanceAttachment.icon(): ImageVector = when {
    isPdf -> Icons.Filled.PictureAsPdf
    isImage -> Icons.Filled.Receipt
    else -> Icons.Filled.Description
}

/** The name to show for an attachment: its original name, else what kind of file it is. */
@Composable
internal fun attachmentLabel(attachment: MaintenanceAttachment): String = attachment.name ?: when {
    attachment.isPdf -> stringResource(R.string.maint_pdf_receipt)
    attachment.isImage -> stringResource(R.string.maint_receipt_image)
    else -> attachment.filename
}

/**
 * One chip per attachment on a timeline card. Images open in a preview dialog, everything else
 * (PDFs, documents synced from LubeLogger) in another app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MaintenanceAttachmentChips(
    attachments: List<MaintenanceAttachment>,
    fileProvider: (String) -> File?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val existing = remember(attachments) {
        attachments.mapNotNull { a -> fileProvider(a.filename)?.takeIf { it.exists() }?.let { a to it } }
    }
    if (existing.isEmpty()) return
    var preview by remember { mutableStateOf<Pair<MaintenanceAttachment, File>?>(null) }

    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        existing.forEach { (attachment, file) ->
            AssistChip(
                onClick = { if (attachment.isImage) preview = attachment to file else openReceiptFile(context, file) },
                label = { Text(attachmentLabel(attachment), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(attachment.icon(), contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
        }
    }

    preview?.let { (attachment, file) ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(attachmentLabel(attachment), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = file,
                        contentDescription = stringResource(R.string.maint_receipt_image),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { preview = null; openReceiptFile(context, file) }) {
                    Text(stringResource(R.string.maint_open_with_app))
                }
            },
            dismissButton = {
                TextButton(onClick = { preview = null }) { Text(stringResource(R.string.common_close)) }
            },
        )
    }
}

/**
 * The attachment list in the add/edit sheet: saved attachments ([kept]) and files picked in this
 * session ([picked]), each removable, plus a button that picks more (several at once).
 */
@Composable
internal fun MaintenanceAttachmentsEditor(
    kept: List<MaintenanceAttachment>,
    picked: List<Uri>,
    fileProvider: (String) -> File?,
    onPickFiles: () -> Unit,
    onRemoveKept: (MaintenanceAttachment) -> Unit,
    onRemovePicked: (Uri) -> Unit,
) {
    val context = LocalContext.current
    Text(
        stringResource(R.string.maint_receipt_invoice),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    )

    if (kept.isEmpty() && picked.isEmpty()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onPickFiles),
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.maint_attach_receipt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        kept.forEach { attachment ->
            val file = remember(attachment.filename) { fileProvider(attachment.filename)?.takeIf { it.exists() } }
            AttachmentEditorRow(
                label = attachmentLabel(attachment),
                icon = attachment.icon(),
                thumbnail = file?.takeIf { attachment.isImage },
                onOpen = file?.let { { openReceiptFile(context, it) } },
                onRemove = { onRemoveKept(attachment) },
            )
        }
        picked.forEach { uri ->
            val name = remember(uri) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull()
            }
            val isPdf = remember(uri) {
                (context.contentResolver.getType(uri) == "application/pdf") || uri.toString().endsWith(".pdf", ignoreCase = true)
            }
            AttachmentEditorRow(
                label = name ?: stringResource(if (isPdf) R.string.maint_pdf_receipt else R.string.maint_receipt_image),
                icon = if (isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.Receipt,
                thumbnail = uri.takeIf { !isPdf },
                onOpen = null,
                onRemove = { onRemovePicked(uri) },
            )
        }
        TextButton(onClick = onPickFiles) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.maint_add_attachment))
        }
    }
}

@Composable
private fun AttachmentEditorRow(
    label: String,
    icon: ImageVector,
    thumbnail: Any?,
    onOpen: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    AsyncImage(
                        model = thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.maint_remove_attachment),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
