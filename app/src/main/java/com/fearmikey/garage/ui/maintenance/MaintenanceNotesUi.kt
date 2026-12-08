package com.fearmikey.garage.ui.maintenance

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fearmikey.garage.R
import com.fearmikey.garage.ui.util.rememberSafeUriHandler
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.MarkdownTypography

/** Height of a record's notes in the timeline before "Show more". */
private val COLLAPSED_NOTES_HEIGHT = 72.dp

/**
 * A maintenance record's Markdown notes (issue #72) in a timeline card: clipped to a few lines with
 * a "Show more" toggle when longer. Links open in the browser.
 */
@Composable
internal fun MaintenanceRecordNotes(notes: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var fullHeight by remember { mutableIntStateOf(0) }
    var shownHeight by remember { mutableIntStateOf(0) }
    val overflows = fullHeight > shownHeight

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expanded) Modifier else Modifier.heightIn(max = COLLAPSED_NOTES_HEIGHT).clipToBounds())
                .onSizeChanged { shownHeight = it.height },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(align = Alignment.Top, unbounded = true)
                    .onSizeChanged { fullHeight = it.height },
            ) {
                CompositionLocalProvider(LocalUriHandler provides rememberSafeUriHandler()) {
                    Markdown(content = notes, typography = compactNotesTypography())
                }
            }
        }
        if (expanded || overflows) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.maint_notes_show_less else R.string.maint_notes_show_more))
            }
        }
    }
}

/** The multiline notes field of the add/edit sheet; the text is stored as raw Markdown. */
@Composable
internal fun MaintenanceNotesField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(R.string.common_notes)) },
        supportingText = { Text(stringResource(R.string.maint_notes_markdown_hint)) },
        minLines = 2,
        maxLines = 8,
        modifier = modifier.fillMaxWidth(),
    )
}

/** Card-sized Markdown styles: the renderer's defaults (display-size headings) are too big for a timeline row. */
@Composable
private fun compactNotesTypography(): MarkdownTypography {
    val type = MaterialTheme.typography
    return markdownTypography(
        h1 = type.titleMedium,
        h2 = type.titleSmall,
        h3 = type.titleSmall,
        h4 = type.labelLarge,
        h5 = type.labelLarge,
        h6 = type.labelLarge,
        text = type.bodyMedium,
        paragraph = type.bodyMedium,
        ordered = type.bodyMedium,
        bullet = type.bodyMedium,
        list = type.bodyMedium,
    )
}
