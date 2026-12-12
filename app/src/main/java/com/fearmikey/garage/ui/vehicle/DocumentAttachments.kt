package com.fearmikey.garage.ui.vehicle

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fearmikey.garage.R
import com.fearmikey.garage.ui.maintenance.openReceiptFile
import java.io.File

/*
 * Standard Documents slots (registration front/back, insurance card, bill of sale) take a photo
 * or a PDF, like custom documents (issue #84). ImageStorageManager.copyPickedFileToInternalStorage
 * keeps a PDF's ".pdf" extension, so the stored file name tells the two apart.
 */

/** MIME types the standard Documents slots accept in the document picker. */
internal val DOCUMENT_SLOT_PICKER_TYPES = arrayOf("image/*", "application/pdf")

/** True when the stored attachment [filename] is a PDF. */
internal fun isPdfFilename(filename: String?): Boolean = filename?.endsWith(".pdf", ignoreCase = true) == true

/** True when a picked file is a PDF, judged by the provider's [mimeType] or the URI's ending. */
internal fun isPdfPick(mimeType: String?, uriString: String): Boolean =
    (mimeType == "application/pdf") || uriString.endsWith(".pdf", ignoreCase = true)

/** The "View PDF" chip custom documents use: opens [file] in the user's PDF viewer. */
@Composable
internal fun ViewPdfChip(file: File, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AssistChip(
        onClick = { openReceiptFile(context, file) },
        label = { Text(stringResource(R.string.custom_doc_view_pdf)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.PictureAsPdf,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        },
        modifier = modifier,
    )
}
