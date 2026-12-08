package com.fearmikey.garage.ui.maintenance.export

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.fearmikey.garage.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withTranslation
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fearmikey.garage.data.local.entity.ChargingRecord
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.ModificationRecord
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.local.entity.VehiclePartsInfo
import com.fearmikey.garage.data.local.entity.VehicleSpecs
import com.fearmikey.garage.data.repository.VehicleRecall
import com.fearmikey.garage.ui.util.UnitConverter
import com.fearmikey.garage.ui.util.UnitSystem
import com.fearmikey.garage.ui.util.labelRes
import com.fearmikey.garage.ui.util.localizedTaskName
import com.fearmikey.garage.ui.util.markdownToPlainText
import com.fearmikey.garage.ui.util.taskNameRes
import com.fearmikey.garage.ui.util.toDisplayDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Longest maintenance note the PDF report prints (plain text, characters). */
private const val PDF_NOTES_MAX_LENGTH = 400

private data class FuelEntryItem(
    val date: Long,
    val mileage: Double,
    val type: String,
    val details: String,
    val cost: Double,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaintenanceExportScreen(
    onBack: () -> Unit,
    viewModel: MaintenanceExportViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingFileName by remember { mutableStateOf("") }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val success = generatePdf(context, uri, uiState)
                if (success) {
                    viewModel.pdfExportNotifier.notifyPdfExported(uri, pendingFileName)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.export_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        val vehicle = uiState.vehicle
        if (vehicle == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header Banner Card
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.export_book_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.export_book_desc),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }

                // Summary Preview Card
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.export_summary_preview),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${vehicle.year ?: ""} ${vehicle.make} ${vehicle.model} ${vehicle.trim}".trim(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (vehicle.vin.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.export_vin, vehicle.vin),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(stringResource(R.string.export_total_investment), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "%s%.2f".format(uiState.currencySymbol, uiState.totalCareInvestment),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(stringResource(R.string.export_service_records), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = pluralStringResource(
                                    R.plurals.export_records_logged,
                                    uiState.maintenanceRecords.size,
                                    uiState.maintenanceRecords.size,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }

                        if (uiState.includeMods && uiState.modificationRecords.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(stringResource(R.string.export_upgrades_colon), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.export_mods_items,
                                        uiState.modificationRecords.size,
                                        uiState.modificationRecords.size,
                                        "%s%.2f".format(uiState.currencySymbol, uiState.totalModificationCost),
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        if (uiState.includeRecalls) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.export_recall_status), style = MaterialTheme.typography.bodyMedium)
                                if (uiState.isCheckingRecalls) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.export_checking), style = MaterialTheme.typography.bodySmall)
                                    }
                                } else if (uiState.openRecalls.isEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (uiState.recalls.isNotEmpty()) {
                                                stringResource(R.string.export_clear_serviced, uiState.recalls.size)
                                            } else {
                                                stringResource(R.string.export_clear)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Warning,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            stringResource(R.string.export_open_total, uiState.openRecalls.size, uiState.recalls.size),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Inclusions & Options Card
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.export_included_sections),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.export_upgrades), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.export_upgrades_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = uiState.includeMods,
                                onCheckedChange = viewModel::toggleIncludeMods,
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.export_parts), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.export_parts_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = uiState.includePartsSpecs,
                                onCheckedChange = viewModel::toggleIncludePartsSpecs,
                            )
                        }

                        HorizontalDivider()

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.export_recalls), style = MaterialTheme.typography.bodyLarge)
                                    Text(stringResource(R.string.export_recalls_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = uiState.includeRecalls,
                                    onCheckedChange = viewModel::toggleIncludeRecalls,
                                )
                            }

                            // Interactive Recall Campaign Checklist
                            AnimatedVisibility(visible = uiState.includeRecalls && uiState.recalls.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .padding(top = 12.dp)
                                        .fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    HorizontalDivider()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.export_select_open, uiState.recalls.size),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Row {
                                            TextButton(
                                                onClick = viewModel::markAllRecallsResolved,
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                            ) {
                                                Text(stringResource(R.string.export_all_serviced), style = MaterialTheme.typography.labelSmall)
                                            }
                                            TextButton(
                                                onClick = viewModel::markAllRecallsOpen,
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                            ) {
                                                Text(stringResource(R.string.export_all_open), style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }

                                    uiState.recalls.forEach { recall ->
                                        val isOpen = recall.campaignNumber in uiState.openRecallCampaignNumbers
                                        Card(
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isOpen) {
                                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                                },
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                                    .fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Checkbox(
                                                    checked = isOpen,
                                                    onCheckedChange = { checked ->
                                                        viewModel.toggleRecallCampaignOpen(recall.campaignNumber, checked)
                                                    },
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.recalls_campaign, recall.campaignNumber),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                        Text(
                                                            text = stringResource(if (isOpen) R.string.export_open_unaddressed else R.string.export_serviced_clear),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isOpen) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                                        )
                                                    }
                                                    Text(
                                                        text = stringResource(R.string.export_component, recall.component),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                    if (recall.summary.isNotBlank()) {
                                                        Text(
                                                            text = recall.summary,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.export_fuel), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.export_fuel_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = uiState.includeFuel,
                                onCheckedChange = viewModel::toggleIncludeFuel,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        val fileName = "${vehicle.year ?: ""}_${vehicle.make}_${vehicle.model}_Service_Book.pdf".trim().replace(" ", "_")
                        pendingFileName = fileName
                        createDocumentLauncher.launch(fileName)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(stringResource(R.string.export_generate))
                }
            }
        }
    }
}

suspend fun generatePdf(
    context: Context,
    uri: Uri,
    uiState: ExportUiState,
): Boolean {
    val vehicle = uiState.vehicle ?: return false
    return generatePdf(
        context = context,
        uri = uri,
        vehicle = vehicle,
        specs = uiState.specs,
        parts = uiState.parts,
        maintenanceRecords = uiState.maintenanceRecords,
        modificationRecords = uiState.modificationRecords,
        fuelRecords = uiState.fuelRecords,
        chargingRecords = uiState.chargingRecords,
        recalls = uiState.recalls,
        openRecallCampaignNumbers = uiState.openRecallCampaignNumbers,
        currencySymbol = uiState.currencySymbol,
        unitSystem = uiState.unitSystem,
        includeMods = uiState.includeMods,
        includePartsSpecs = uiState.includePartsSpecs,
        includeRecalls = uiState.includeRecalls,
        includeFuel = uiState.includeFuel,
        vehiclePhotoFile = uiState.vehiclePhotoFile,
    )
}

suspend fun generatePdf(
    context: Context,
    uri: Uri,
    vehicle: Vehicle,
    specs: VehicleSpecs? = null,
    parts: VehiclePartsInfo? = null,
    maintenanceRecords: List<MaintenanceRecord> = emptyList(),
    modificationRecords: List<ModificationRecord> = emptyList(),
    fuelRecords: List<FuelRecord> = emptyList(),
    chargingRecords: List<ChargingRecord> = emptyList(),
    recalls: List<VehicleRecall> = emptyList(),
    openRecallCampaignNumbers: Set<String> = emptySet(),
    currencySymbol: String = "$",
    unitSystem: UnitSystem = UnitSystem.IMPERIAL,
    includeMods: Boolean = true,
    includePartsSpecs: Boolean = true,
    includeRecalls: Boolean = true,
    includeFuel: Boolean = false,
    vehiclePhotoFile: File? = null,
): Boolean = withContext(Dispatchers.IO) {
    val document = PdfDocument()

    val pageWidth = 612 // 8.5" x 11" at 72 dpi
    val pageHeight = 792
    val marginLeft = 36f
    val marginRight = 576f
    val marginTop = 36f
    val marginBottom = 752f
    val printWidth = 540f

    val vehicleTitle = "${vehicle.year ?: ""} ${vehicle.make} ${vehicle.model} ${vehicle.trim}".trim()

    val colorSlate800 = Color.rgb(30, 41, 59)
    val colorBlue600 = Color.rgb(37, 99, 235)
    val colorSlate900 = Color.rgb(15, 23, 42)
    val colorSlate700 = Color.rgb(51, 65, 85)
    val colorSlate500 = Color.rgb(100, 116, 139)
    val colorSlate200 = Color.rgb(226, 232, 240)
    val colorSlate100 = Color.rgb(241, 245, 249)
    val colorSlate50 = Color.rgb(248, 250, 252)

    val fillPaint = Paint().apply { style = Paint.Style.FILL }
    val strokePaint = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 1f; color = colorSlate200 }

    val bannerTitlePaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 15f
        color = Color.WHITE
        isAntiAlias = true
    }
    val bannerSubtitlePaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        textSize = 9f
        color = Color.rgb(203, 213, 225)
        isAntiAlias = true
    }
    val bannerDatePaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textSize = 8.5f
        color = Color.rgb(203, 213, 225)
        isAntiAlias = true
        textAlign = Paint.Align.RIGHT
    }

    val sectionTitlePaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 11f
        color = colorSlate900
        isAntiAlias = true
    }
    val labelPaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 8.5f
        color = colorSlate500
        isAntiAlias = true
    }
    val valueBoldPaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 9.5f
        color = colorSlate900
        isAntiAlias = true
    }
    val valueNormalPaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textSize = 9f
        color = colorSlate700
        isAntiAlias = true
    }

    // The report is drawn in the app language; labels vary in length, so values are placed after the
    // measured label and fixed-width table cells are ellipsized instead of overlapping the next column.
    fun str(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)
    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        context.resources.getQuantityString(id, count, *args)
    fun fit(text: String, paint: TextPaint, width: Float): String =
        TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END).toString()
    fun drawLabeled(c: Canvas, label: String, value: String, x: Float, y: Float, valuePaint: TextPaint, maxWidth: Float) {
        c.drawText(fit(label, labelPaint, maxWidth * 0.6f), x, y, labelPaint)
        val valueX = x + minOf(labelPaint.measureText(label), maxWidth * 0.6f) + 5f
        c.drawText(fit(value, valuePaint, maxWidth - (valueX - x)), valueX, y, valuePaint)
    }
    /** Built-in task names (and descriptions auto-filled with one) are stored in English. */
    fun displayTask(text: String): String = if (taskNameRes(text) != null) context.localizedTaskName(text) else text
    fun recordText(record: MaintenanceRecord): String {
        val text = when {
            (!record.taskName.isNullOrBlank()) && record.description.isNotBlank() && (record.taskName != record.description) ->
                "${displayTask(record.taskName)}: ${record.description}"
            record.description.isNotBlank() -> displayTask(record.description)
            else -> displayTask(record.taskName.orEmpty())
        }
        // Receipts and other files stay in the app; the report notes how many back each entry.
        val attachmentCount = record.attachments.size
        val withAttachments = if (attachmentCount == 0) text else "$text · ${plural(R.plurals.pdf_attachments, attachmentCount, attachmentCount)}"
        // Markdown notes as plain text on their own line, capped so one entry can't outgrow a page.
        val notes = markdownToPlainText(record.notes, maxLength = PDF_NOTES_MAX_LENGTH)
        return if (notes.isEmpty()) withAttachments else "$withAttachments\n$notes"
    }
    val noSummary = str(R.string.pdf_no_summary)
    fun odometerHeader(): String = if (unitSystem == UnitSystem.METRIC) {
        str(R.string.pdf_col_odometer, unitSystem.distanceUnit.uppercase())
    } else {
        str(R.string.pdf_col_mileage)
    }

    // --- PASS 1: Calculate total pages ---
    var totalPages = 1
    var calcY = marginTop

    fun checkCalcOverflow(needed: Float) {
        if (calcY + needed > marginBottom) {
            totalPages++
            calcY = marginTop + 34f
        }
    }

    calcY += 56f + 12f // Cover banner
    calcY += 126f + 12f // Overview card
    calcY += 68f + 12f // Care investment card

    if (includeRecalls) {
        val openRecalls = recalls.filter { it.campaignNumber in openRecallCampaignNumbers }
        if (openRecalls.isEmpty()) {
            checkCalcOverflow(44f)
            calcY += 38f + 12f
        } else {
            checkCalcOverflow(60f)
            calcY += 16f
            val warnTextPaintCalc = TextPaint().apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                textSize = 8.5f
            }
            for (recall in openRecalls) {
                val summaryText = recall.summary.ifBlank { noSummary }
                val staticLayout = StaticLayout.Builder.obtain(summaryText, 0, summaryText.length, warnTextPaintCalc, 510)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.1f)
                    .setIncludePad(false)
                    .build()
                val itemHeight = maxOf(32f, staticLayout.height.toFloat() + 24f)
                checkCalcOverflow(itemHeight + 6f)
                calcY += itemHeight + 6f
            }
            calcY += 8f
        }
    }

    if (includePartsSpecs && parts != null && !parts.isEmpty()) {
        checkCalcOverflow(80f)
        calcY += 16f
        val partsItemsCount = listOfNotNull(
            parts.oilViscosity, parts.oilCapacity, parts.oilFilterPartNumber,
            parts.sparkPlugPartNumber, parts.sparkPlugGap, parts.tireSizeFront,
            parts.tireSizeRear, parts.tirePsiFront, parts.tirePsiRear,
            parts.wiperBladeSizeDriver, parts.wiperBladeSizePassenger, parts.wiperBladeSizeRear,
        ).count { it.isNotBlank() }

        if (partsItemsCount > 0) {
            val gridCols = 3
            var itemIdx = 0
            while (itemIdx < partsItemsCount) {
                checkCalcOverflow(20f)
                if ((itemIdx % gridCols == gridCols - 1) || (itemIdx == partsItemsCount - 1)) {
                    calcY += 24f
                }
                itemIdx++
            }
            calcY += 8f
        }
    }

    if (includeMods && modificationRecords.isNotEmpty()) {
        checkCalcOverflow(80f)
        calcY += 16f
        checkCalcOverflow(22f)
        calcY += 20f
        repeat(modificationRecords.size) {
            checkCalcOverflow(20f)
            calcY += 18f
        }
        calcY += 12f
    }

    if (includeFuel && (fuelRecords.isNotEmpty() || chargingRecords.isNotEmpty())) {
        checkCalcOverflow(80f)
        calcY += 16f
        checkCalcOverflow(22f)
        calcY += 20f
        val fuelCount = fuelRecords.size + chargingRecords.size
        repeat(fuelCount) {
            checkCalcOverflow(20f)
            calcY += 18f
        }
        calcY += 12f
    }

    checkCalcOverflow(80f)
    calcY += 16f
    checkCalcOverflow(20f)
    calcY += 20f

    if (maintenanceRecords.isEmpty()) {
        calcY += 24f
    } else {
        val bodyTextPaintCalc = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 8.5f
        }
        for (record in maintenanceRecords) {
            val taskText = recordText(record)

            val staticLayout = StaticLayout.Builder.obtain(taskText, 0, taskText.length, bodyTextPaintCalc, 260)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.1f)
                .setIncludePad(false)
                .build()

            val rowHeight = maxOf(18f, staticLayout.height.toFloat() + 6f)
            checkCalcOverflow(rowHeight)
            calcY += rowHeight
        }
    }

    // --- PASS 2: Render PDF pages ---
    var pageNumber = 1
    var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
    var page = document.startPage(pageInfo)
    var canvas = page.canvas

    var yPos = marginTop

    fun drawFooter(c: Canvas, pNum: Int) {
        val linePaint = Paint().apply { color = colorSlate200; strokeWidth = 0.8f }
        c.drawLine(marginLeft, 760f, marginRight, 760f, linePaint)

        val fText = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 8f
            color = colorSlate500
            isAntiAlias = true
        }
        c.drawText(str(R.string.pdf_footer), marginLeft, 772f, fText)

        val pText = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8f
            color = colorSlate500
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }
        c.drawText(str(R.string.pdf_page_of, pNum, totalPages), marginRight, 772f, pText)
    }

    fun drawSubpageHeader(c: Canvas) {
        fillPaint.color = colorSlate800
        c.drawRect(marginLeft, marginTop, marginRight, marginTop + 24f, fillPaint)

        val hText = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 9f
            color = Color.WHITE
            isAntiAlias = true
        }
        c.drawText(fit(str(R.string.pdf_header_continued_title, vehicleTitle), hText, printWidth - 90f), marginLeft + 8f, marginTop + 16f, hText)

        val cText = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 8f
            color = Color.rgb(203, 213, 225)
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }
        c.drawText(str(R.string.pdf_continued), marginRight - 8f, marginTop + 16f, cText)

        val lineP = Paint().apply { color = colorBlue600; strokeWidth = 2f }
        c.drawLine(marginLeft, marginTop + 25f, marginRight, marginTop + 25f, lineP)
    }

    fun checkPageOverflow(needed: Float): Boolean {
        if (yPos + needed > marginBottom) {
            drawFooter(canvas, pageNumber)
            document.finishPage(page)

            pageNumber++
            pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            page = document.startPage(pageInfo)
            canvas = page.canvas
            yPos = marginTop

            drawSubpageHeader(canvas)
            yPos += 34f
            return true
        }
        return false
    }

    // --- 1. COVER BANNER ---
    fillPaint.color = colorSlate800
    val bannerRect = RectF(marginLeft, yPos, marginRight, yPos + 54f)
    canvas.drawRoundRect(bannerRect, 6f, 6f, fillPaint)

    canvas.drawText(fit(str(R.string.pdf_banner_title), bannerTitlePaint, printWidth - 170f), marginLeft + 12f, yPos + 24f, bannerTitlePaint)
    canvas.drawText(fit(str(R.string.pdf_banner_subtitle), bannerSubtitlePaint, printWidth - 24f), marginLeft + 12f, yPos + 40f, bannerSubtitlePaint)
    val formattedToday = System.currentTimeMillis().toDisplayDate()
    canvas.drawText(str(R.string.pdf_generated, formattedToday), marginRight - 12f, yPos + 24f, bannerDatePaint)

    yPos += 56f
    val accentLinePaint = Paint().apply { color = colorBlue600; strokeWidth = 2.5f }
    canvas.drawLine(marginLeft, yPos, marginRight, yPos, accentLinePaint)
    yPos += 12f

    // --- 2. VEHICLE OVERVIEW CARD ---
    val cardTop = yPos
    val cardHeight = 126f
    val cardRect = RectF(marginLeft, cardTop, marginRight, cardTop + cardHeight)

    fillPaint.color = colorSlate50
    canvas.drawRoundRect(cardRect, 6f, 6f, fillPaint)
    strokePaint.color = colorSlate200
    canvas.drawRoundRect(cardRect, 6f, 6f, strokePaint)

    var contentX = marginLeft + 12f

    if (vehiclePhotoFile != null && vehiclePhotoFile.exists()) {
        try {
            val bitmap = BitmapFactory.decodeFile(vehiclePhotoFile.absolutePath)
            if (bitmap != null) {
                val imgFrame = RectF(marginLeft + 10f, cardTop + 10f, marginLeft + 140f, cardTop + 98f)
                canvas.drawRoundRect(imgFrame, 4f, 4f, strokePaint)
                val srcRect = Rect(0, 0, bitmap.width, bitmap.height)
                canvas.drawBitmap(bitmap, srcRect, imgFrame, null)
                bitmap.recycle()
                contentX = marginLeft + 150f
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    val titlePaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 13.5f
        color = colorSlate900
        isAntiAlias = true
    }
    canvas.drawText(vehicleTitle, contentX, cardTop + 24f, titlePaint)

    val allMileages = (listOfNotNull(vehicle.initialMileage) + maintenanceRecords.map { it.mileage } + fuelRecords.map { it.mileage } + chargingRecords.map { it.mileage })
        .filter { it > 0 }
    val maxMileage = allMileages.maxOrNull()
    val minMileage = allMileages.minOrNull()

    val distUnit = unitSystem.distanceUnit
    val notRecorded = str(R.string.pdf_not_recorded)
    val formattedMileage = maxMileage?.let { UnitConverter.formatDistance(it, unitSystem) } ?: notRecorded

    val col1X = contentX
    val col2X = contentX + (marginRight - contentX) / 2f + 10f
    val col1Width = col2X - col1X - 8f
    val col2Width = marginRight - 12f - col2X
    val isMetric = unitSystem == UnitSystem.METRIC

    drawLabeled(canvas, str(R.string.pdf_label_vin), vehicle.vin.ifBlank { str(R.string.pdf_not_specified) }, col1X, cardTop + 44f, valueBoldPaint, col1Width)

    val currentLabel = str(if (isMetric) R.string.pdf_label_current_odometer else R.string.pdf_label_current_mileage)
    drawLabeled(canvas, currentLabel, formattedMileage, col2X, cardTop + 44f, valueBoldPaint, col2Width)

    // FWD/RWD/AWD/4WD read the same in every language; only "Unknown" is translated (see EnumLabels).
    val drivetrainDisplay = if (vehicle.drivetrain == com.fearmikey.garage.data.local.entity.Drivetrain.UNKNOWN) {
        str(R.string.drivetrain_unknown)
    } else {
        vehicle.drivetrain.displayName
    }
    drawLabeled(canvas, str(R.string.pdf_label_drivetrain), drivetrainDisplay, col1X, cardTop + 62f, valueNormalPaint, col1Width)

    val transDisplay = listOfNotNull(specs?.transmissionStyle, specs?.transmissionSpeeds?.let { str(R.string.pdf_transmission_speeds, it) }).joinToString(" ")
        .ifBlank { str(R.string.pdf_standard) }
    drawLabeled(canvas, str(R.string.pdf_label_transmission), transDisplay, col2X, cardTop + 62f, valueNormalPaint, col2Width)

    val engineDisplay = listOfNotNull(specs?.displacementL?.let { "${it}L" }, specs?.engineCylinders?.let { str(R.string.pdf_engine_cylinders, it) }, specs?.engineHp?.let { "($it hp)" }).joinToString(" ")
        .ifBlank { str(R.string.pdf_standard_engine) }
    drawLabeled(canvas, str(R.string.pdf_label_engine), engineDisplay, col1X, cardTop + 80f, valueNormalPaint, col1Width)

    // The fuel type comes from the NHTSA decode (English) or the user; it's shown as stored.
    val fuelDisplay = specs?.fuelType ?: str(R.string.pdf_not_specified)
    drawLabeled(canvas, str(R.string.pdf_label_fuel_type), fuelDisplay, col2X, cardTop + 80f, valueNormalPaint, col2Width)

    val purchasedDisplay = str(if (vehicle.purchasedNew) R.string.vehicle_condition_new else R.string.vehicle_condition_used)
    drawLabeled(canvas, str(R.string.pdf_label_purchased), purchasedDisplay, col1X, cardTop + 98f, valueNormalPaint, col1Width)

    val initialLabel = str(if (isMetric) R.string.pdf_label_initial_odometer else R.string.pdf_label_initial_mileage)
    val initialDisplay = vehicle.initialMileage?.let { UnitConverter.formatDistance(it, unitSystem) } ?: notRecorded
    drawLabeled(canvas, initialLabel, initialDisplay, col2X, cardTop + 98f, valueNormalPaint, col2Width)

    if (specs != null && (specs.bodyClass != null || specs.manufacturer != null)) {
        val extraDisplay = listOfNotNull(specs.bodyClass, specs.manufacturer).joinToString(" • ")
        drawLabeled(canvas, str(R.string.pdf_label_specs), extraDisplay, col1X, cardTop + 116f, valueNormalPaint, marginRight - 12f - col1X)
    }

    yPos = cardTop + cardHeight + 12f

    // --- 3. TOTAL CARE INVESTMENT SUMMARY CARD ---
    val totalMaintCost = maintenanceRecords.sumOf { it.cost }
    val totalModCost = if (includeMods) modificationRecords.sumOf { it.cost } else 0.0
    val totalCareInvestment = totalMaintCost + totalModCost

    val summaryHeight = 68f
    val summaryRect = RectF(marginLeft, yPos, marginRight, yPos + summaryHeight)

    fillPaint.color = colorSlate50
    canvas.drawRoundRect(summaryRect, 6f, 6f, fillPaint)
    strokePaint.color = colorBlue600
    strokePaint.strokeWidth = 1.2f
    canvas.drawRoundRect(summaryRect, 6f, 6f, strokePaint)
    strokePaint.strokeWidth = 1f

    val summaryTitlePaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 9.5f
        color = colorBlue600
        isAntiAlias = true
    }
    canvas.drawText(str(R.string.pdf_summary_title), marginLeft + 12f, yPos + 18f, summaryTitlePaint)

    val metricWidth = (printWidth - 24f) / 4f
    val metricTextWidth = metricWidth - 6f
    val metricSubPaint = TextPaint(bannerSubtitlePaint).apply { color = colorSlate500 }

    var mX = marginLeft + 12f
    canvas.drawText(fit(str(R.string.pdf_total_investment), labelPaint, metricTextWidth), mX, yPos + 32f, labelPaint)
    val totalValPaint = TextPaint().apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 12.5f
        color = colorSlate900
        isAntiAlias = true
    }
    canvas.drawText("%s%.2f".format(currencySymbol, totalCareInvestment), mX, yPos + 48f, totalValPaint)

    mX += metricWidth
    canvas.drawText(fit(str(R.string.pdf_maintenance_care), labelPaint, metricTextWidth), mX, yPos + 32f, labelPaint)
    canvas.drawText("%s%.2f".format(currencySymbol, totalMaintCost), mX, yPos + 47f, valueBoldPaint)
    val recordsLogged = plural(R.plurals.pdf_records_logged, maintenanceRecords.size, maintenanceRecords.size)
    canvas.drawText(fit(recordsLogged, metricSubPaint, metricTextWidth), mX, yPos + 58f, metricSubPaint)

    mX += metricWidth
    canvas.drawText(fit(str(R.string.pdf_upgrades_mods), labelPaint, metricTextWidth), mX, yPos + 32f, labelPaint)
    canvas.drawText("%s%.2f".format(currencySymbol, totalModCost), mX, yPos + 47f, valueBoldPaint)
    val itemsInstalled = plural(R.plurals.pdf_installed_items, modificationRecords.size, modificationRecords.size)
    canvas.drawText(fit(itemsInstalled, metricSubPaint, metricTextWidth), mX, yPos + 58f, metricSubPaint)

    mX += metricWidth
    canvas.drawText(fit(str(R.string.pdf_logged_range), labelPaint, metricTextWidth), mX, yPos + 32f, labelPaint)
    val startStr = minMileage?.let { UnitConverter.formatDistance(it, unitSystem) } ?: "0 $distUnit"
    canvas.drawText(startStr, mX, yPos + 47f, valueBoldPaint)
    canvas.drawText(fit(str(R.string.pdf_range_to, formattedMileage), metricSubPaint, metricTextWidth), mX, yPos + 58f, metricSubPaint)

    yPos += summaryHeight + 12f

    // --- 4. SAFETY RECALLS STATUS ---
    if (includeRecalls) {
        val openRecalls = recalls.filter { it.campaignNumber in openRecallCampaignNumbers }

        if (openRecalls.isEmpty()) {
            checkPageOverflow(44f)
            val recallHeight = 38f
            val recallRect = RectF(marginLeft, yPos, marginRight, yPos + recallHeight)

            val clearBgPaint = Paint().apply { color = Color.rgb(236, 253, 245); style = Paint.Style.FILL }
            val clearStrokePaint = Paint().apply { color = Color.rgb(4, 120, 87); style = Paint.Style.STROKE; strokeWidth = 1f }

            canvas.drawRoundRect(recallRect, 6f, 6f, clearBgPaint)
            canvas.drawRoundRect(recallRect, 6f, 6f, clearStrokePaint)

            val clearTextPaint = TextPaint().apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 9.5f
                color = Color.rgb(4, 120, 87)
                isAntiAlias = true
            }
            canvas.drawText(fit(str(R.string.pdf_recalls_clear), clearTextPaint, printWidth - 24f), marginLeft + 12f, yPos + 16f, clearTextPaint)

            val subClearPaint = TextPaint().apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                textSize = 8.5f
                color = Color.rgb(6, 95, 70)
                isAntiAlias = true
            }
            val ymm = "${vehicle.year ?: ""} ${vehicle.make} ${vehicle.model}".trim()
            val detailMsg = if (recalls.isNotEmpty()) {
                plural(R.plurals.pdf_recalls_verified_count, recalls.size, ymm, recalls.size)
            } else {
                str(R.string.pdf_recalls_verified_none, ymm)
            }
            canvas.drawText(fit(detailMsg, subClearPaint, printWidth - 24f), marginLeft + 12f, yPos + 28f, subClearPaint)

            yPos += recallHeight + 12f
        } else {
            checkPageOverflow(60f)

            val openRecallsTitlePaint = TextPaint(sectionTitlePaint).apply { color = Color.rgb(185, 28, 28) }
            canvas.drawText(plural(R.plurals.pdf_recalls_open, openRecalls.size, openRecalls.size), marginLeft, yPos, openRecallsTitlePaint)
            yPos += 4f
            val lineP = Paint().apply { color = Color.rgb(185, 28, 28); strokeWidth = 1f }
            canvas.drawLine(marginLeft, yPos, marginRight, yPos, lineP)
            yPos += 12f

            val warnBgPaint = Paint().apply { color = Color.rgb(254, 242, 242); style = Paint.Style.FILL }
            val warnStrokePaint = Paint().apply { color = Color.rgb(185, 28, 28); style = Paint.Style.STROKE; strokeWidth = 1f }

            val warnTitlePaint = TextPaint().apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 9.5f
                color = Color.rgb(153, 27, 27)
                isAntiAlias = true
            }

            val warnTextPaint = TextPaint().apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                textSize = 8.5f
                color = Color.rgb(127, 29, 29)
                isAntiAlias = true
            }

            for (recall in openRecalls) {
                val titleStr = fit(str(R.string.pdf_recall_item, recall.campaignNumber, recall.component), warnTitlePaint, printWidth - 20f)
                val summaryText = recall.summary.ifBlank { noSummary }

                val staticLayout = StaticLayout.Builder.obtain(summaryText, 0, summaryText.length, warnTextPaint, 510)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.1f)
                    .setIncludePad(false)
                    .build()

                val itemHeight = maxOf(32f, staticLayout.height.toFloat() + 24f)

                checkPageOverflow(itemHeight + 6f)

                val itemRect = RectF(marginLeft, yPos, marginRight, yPos + itemHeight)
                canvas.drawRoundRect(itemRect, 4f, 4f, warnBgPaint)
                canvas.drawRoundRect(itemRect, 4f, 4f, warnStrokePaint)

                canvas.drawText(titleStr, marginLeft + 10f, yPos + 14f, warnTitlePaint)

                canvas.withTranslation(marginLeft + 18f, yPos + 20f) {
                    staticLayout.draw(this)
                }

                yPos += itemHeight + 6f
            }
            yPos += 8f
        }
    }

    // --- 5. PARTS & FLUID SPECIFICATIONS ---
    if (includePartsSpecs && parts != null && !parts.isEmpty()) {
        checkPageOverflow(80f)

        canvas.drawText(str(R.string.pdf_parts_title), marginLeft, yPos, sectionTitlePaint)
        yPos += 4f
        val lineP = Paint().apply { color = colorSlate200; strokeWidth = 1f }
        canvas.drawLine(marginLeft, yPos, marginRight, yPos, lineP)
        yPos += 12f

        val partsItems = buildList {
            parts.oilViscosity?.takeIf { it.isNotBlank() }?.let { add(str(R.string.parts_oil_viscosity) to it) }
            parts.oilCapacity?.takeIf { it.isNotBlank() }?.let { UnitConverter.formatOilCapacity(it, unitSystem)?.let { formatted -> add(str(R.string.parts_oil_capacity) to formatted) } }
            parts.oilFilterPartNumber?.takeIf { it.isNotBlank() }?.let { add(str(R.string.parts_oil_filter_num) to it) }
            parts.sparkPlugPartNumber?.takeIf { it.isNotBlank() }?.let { add(str(R.string.parts_spark_plug_num) to it) }
            parts.sparkPlugGap?.takeIf { it.isNotBlank() }?.let { UnitConverter.formatSparkPlugGap(it, unitSystem)?.let { formatted -> add(str(R.string.parts_spark_plug_gap) to formatted) } }
            parts.tireSizeFront?.takeIf { it.isNotBlank() }?.let { add(str(R.string.parts_front_tire_size) to it) }
            parts.tireSizeRear?.takeIf { it.isNotBlank() }?.let { add(str(R.string.parts_rear_tire_size) to it) }
            parts.tirePsiFront?.takeIf { it.isNotBlank() }?.let { UnitConverter.formatTirePressure(it, unitSystem)?.let { formatted -> add(str(R.string.parts_front_tire_psi) to formatted) } }
            parts.tirePsiRear?.takeIf { it.isNotBlank() }?.let { UnitConverter.formatTirePressure(it, unitSystem)?.let { formatted -> add(str(R.string.parts_rear_tire_psi) to formatted) } }
            parts.wiperBladeSizeDriver?.takeIf { it.isNotBlank() }?.let { UnitConverter.formatWiperSize(it, unitSystem)?.let { formatted -> add(str(R.string.parts_driver_wiper) to formatted) } }
            parts.wiperBladeSizePassenger?.takeIf { it.isNotBlank() }?.let { UnitConverter.formatWiperSize(it, unitSystem)?.let { formatted -> add(str(R.string.parts_passenger_wiper) to formatted) } }
            parts.wiperBladeSizeRear?.takeIf { it.isNotBlank() }?.let { UnitConverter.formatWiperSize(it, unitSystem)?.let { formatted -> add(str(R.string.parts_rear_wiper) to formatted) } }
        }

        if (partsItems.isNotEmpty()) {
            val gridCols = 3
            val colW = printWidth / gridCols
            var itemIdx = 0
            while (itemIdx < partsItems.size) {
                checkPageOverflow(20f)
                val cX = marginLeft + (itemIdx % gridCols) * colW
                val (lbl, valStr) = partsItems[itemIdx]

                canvas.drawText(fit(lbl.uppercase(), labelPaint, colW - 8f), cX, yPos, labelPaint)
                canvas.drawText(fit(valStr, valueBoldPaint, colW - 8f), cX, yPos + 12f, valueBoldPaint)

                if ((itemIdx % gridCols == gridCols - 1) || (itemIdx == partsItems.size - 1)) {
                    yPos += 24f
                }
                itemIdx++
            }
            yPos += 8f
        }
    }

    // --- 6. UPGRADES & MODIFICATIONS TABLE ---
    if (includeMods && modificationRecords.isNotEmpty()) {
        checkPageOverflow(80f)

        canvas.drawText(str(R.string.pdf_mods_title), marginLeft, yPos, sectionTitlePaint)
        yPos += 4f
        val lineP = Paint().apply { color = colorSlate200; strokeWidth = 1f }
        canvas.drawLine(marginLeft, yPos, marginRight, yPos, lineP)
        yPos += 12f

        checkPageOverflow(22f)
        fillPaint.color = colorSlate800
        canvas.drawRect(marginLeft, yPos, marginRight, yPos + 18f, fillPaint)

        val tblHeaderPaint = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.5f
            color = Color.WHITE
            isAntiAlias = true
        }
        canvas.drawText(fit(str(R.string.pdf_col_date), tblHeaderPaint, 58f), marginLeft + 8f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(str(R.string.pdf_col_item), tblHeaderPaint, 154f), marginLeft + 70f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(str(R.string.pdf_col_category), tblHeaderPaint, 86f), marginLeft + 230f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(str(R.string.pdf_col_description), tblHeaderPaint, 164f), marginLeft + 320f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(str(R.string.pdf_col_cost), tblHeaderPaint, 46f), marginRight - 48f, yPos + 12f, tblHeaderPaint)

        yPos += 20f

        for ((idx, mod) in modificationRecords.sortedByDescending { it.date }.withIndex()) {
            checkPageOverflow(20f)

            if (idx % 2 == 1) {
                fillPaint.color = colorSlate100
                canvas.drawRect(marginLeft, yPos - 2f, marginRight, yPos + 16f, fillPaint)
            }

            canvas.drawText(mod.date.toDisplayDate(), marginLeft + 8f, yPos + 10f, valueNormalPaint)
            canvas.drawText(fit(mod.title, valueBoldPaint, 154f), marginLeft + 70f, yPos + 10f, valueBoldPaint)
            canvas.drawText(fit(str(mod.category.labelRes), valueNormalPaint, 86f), marginLeft + 230f, yPos + 10f, valueNormalPaint)
            canvas.drawText(fit(mod.description, valueNormalPaint, 164f), marginLeft + 320f, yPos + 10f, valueNormalPaint)
            val costStr = "%s%.2f".format(currencySymbol, mod.cost)
            canvas.drawText(costStr, marginRight - 48f, yPos + 10f, valueBoldPaint)

            yPos += 18f
        }
        yPos += 12f
    }

    // --- 6.5. FUEL & CHARGING HISTORY LOG ---
    if (includeFuel && (fuelRecords.isNotEmpty() || chargingRecords.isNotEmpty())) {
        checkPageOverflow(80f)

        canvas.drawText(str(R.string.pdf_fuel_title), marginLeft, yPos, sectionTitlePaint)
        yPos += 4f
        val lineP = Paint().apply { color = colorSlate200; strokeWidth = 1f }
        canvas.drawLine(marginLeft, yPos, marginRight, yPos, lineP)
        yPos += 12f

        checkPageOverflow(22f)
        fillPaint.color = colorSlate800
        canvas.drawRect(marginLeft, yPos, marginRight, yPos + 18f, fillPaint)

        val tblHeaderPaint = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.5f
            color = Color.WHITE
            isAntiAlias = true
        }
        val odoHeader = odometerHeader()
        canvas.drawText(fit(str(R.string.pdf_col_date), tblHeaderPaint, 60f), marginLeft + 8f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(odoHeader, tblHeaderPaint, 62f), marginLeft + 72f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(str(R.string.pdf_col_type), tblHeaderPaint, 83f), marginLeft + 138f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(str(R.string.pdf_col_details), tblHeaderPaint, 240f), marginLeft + 225f, yPos + 12f, tblHeaderPaint)

        val rightHeaderPaint = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.5f
            color = Color.WHITE
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(str(R.string.pdf_col_cost), marginRight - 8f, yPos + 12f, rightHeaderPaint)
        yPos += 20f

        val fuelType = str(R.string.cost_fuel_fillup)
        val chargingType = str(R.string.cost_ev_charging)
        val combinedFuelEntries = buildList {
            fuelRecords.forEach { add(FuelEntryItem(it.date, it.mileage, fuelType, UnitConverter.formatVolume(it.gallons, unitSystem), it.totalCost)) }
            chargingRecords.forEach { add(FuelEntryItem(it.date, it.mileage, chargingType, "%.1f kWh".format(it.kwhAdded), it.totalCost)) }
        }.sortedByDescending { it.date }

        val rightCostPaint = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.5f
            color = colorSlate900
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }

        for ((idx, entry) in combinedFuelEntries.withIndex()) {
            checkPageOverflow(20f)
            if (idx % 2 == 1) {
                fillPaint.color = colorSlate100
                canvas.drawRect(marginLeft, yPos - 1f, marginRight, yPos + 16f, fillPaint)
            }
            canvas.drawText(entry.date.toDisplayDate(), marginLeft + 8f, yPos + 10f, valueNormalPaint)
            canvas.drawText(UnitConverter.formatDistance(entry.mileage, unitSystem), marginLeft + 72f, yPos + 10f, valueNormalPaint)
            canvas.drawText(fit(entry.type, valueNormalPaint, 83f), marginLeft + 138f, yPos + 10f, valueNormalPaint)
            canvas.drawText(fit(entry.details, valueNormalPaint, 240f), marginLeft + 225f, yPos + 10f, valueNormalPaint)
            val costStr = "%s%.2f".format(currencySymbol, entry.cost)
            canvas.drawText(costStr, marginRight - 8f, yPos + 10f, rightCostPaint)
            yPos += 18f
        }
        yPos += 12f
    }

    // --- 7. CONTINUOUS SERVICE HISTORY LOG ---
    checkPageOverflow(80f)

    canvas.drawText(str(R.string.pdf_service_title), marginLeft, yPos, sectionTitlePaint)
    yPos += 4f
    val lineP = Paint().apply { color = colorSlate200; strokeWidth = 1f }
    canvas.drawLine(marginLeft, yPos, marginRight, yPos, lineP)
    yPos += 12f

    fun drawMaintenanceTableHeader() {
        fillPaint.color = colorSlate800
        canvas.drawRect(marginLeft, yPos, marginRight, yPos + 18f, fillPaint)

        val tblHeaderPaint = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.5f
            color = Color.WHITE
            isAntiAlias = true
        }
        val odoHeader = odometerHeader()
        canvas.drawText(fit(str(R.string.pdf_col_date), tblHeaderPaint, 60f), marginLeft + 8f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(odoHeader, tblHeaderPaint, 62f), marginLeft + 72f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(str(R.string.pdf_col_category), tblHeaderPaint, 83f), marginLeft + 138f, yPos + 12f, tblHeaderPaint)
        canvas.drawText(fit(str(R.string.pdf_col_service), tblHeaderPaint, 240f), marginLeft + 225f, yPos + 12f, tblHeaderPaint)

        val rightHeaderPaint = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.5f
            color = Color.WHITE
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(str(R.string.pdf_col_cost), marginRight - 8f, yPos + 12f, rightHeaderPaint)
        yPos += 20f
    }

    drawMaintenanceTableHeader()

    if (maintenanceRecords.isEmpty()) {
        canvas.drawText(str(R.string.pdf_no_maintenance), marginLeft + 8f, yPos + 12f, valueNormalPaint)
        yPos += 24f
    } else {
        val bodyTextPaint = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 8.5f
            color = colorSlate700
            isAntiAlias = true
        }

        val rightCostPaint = TextPaint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 8.5f
            color = colorSlate900
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }

        val descWidth = 260

        for ((idx, record) in maintenanceRecords.sortedByDescending { it.date }.withIndex()) {
            val taskText = recordText(record)

            val staticLayout = StaticLayout.Builder.obtain(taskText, 0, taskText.length, bodyTextPaint, descWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.1f)
                .setIncludePad(false)
                .build()

            val rowHeight = maxOf(18f, staticLayout.height.toFloat() + 6f)

            if (yPos + rowHeight > marginBottom) {
                drawFooter(canvas, pageNumber)
                document.finishPage(page)

                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                yPos = marginTop

                drawSubpageHeader(canvas)
                yPos += 34f
                drawMaintenanceTableHeader()
            }

            if (idx % 2 == 1) {
                fillPaint.color = colorSlate100
                canvas.drawRect(marginLeft, yPos - 1f, marginRight, yPos + rowHeight - 1f, fillPaint)
            }

            canvas.drawText(record.date.toDisplayDate(), marginLeft + 8f, yPos + 11f, valueNormalPaint)
            val miStr = UnitConverter.formatDistance(record.mileage, unitSystem)
            canvas.drawText(miStr, marginLeft + 72f, yPos + 11f, valueNormalPaint)
            canvas.drawText(fit(str(record.category.labelRes), valueNormalPaint, 83f), marginLeft + 138f, yPos + 11f, valueNormalPaint)

            canvas.withTranslation(marginLeft + 225f, yPos + 3f) {
                staticLayout.draw(this)
            }

            val costStr = "%s%.2f".format(currencySymbol, record.cost)
            canvas.drawText(costStr, marginRight - 8f, yPos + 11f, rightCostPaint)

            yPos += rowHeight
        }
    }

    drawFooter(canvas, pageNumber)
    document.finishPage(page)

    var success = false
    try {
        context.contentResolver.openOutputStream(uri)?.use { output ->
            document.writeTo(output)
            success = true
        }
    } catch (e: Exception) {
        e.printStackTrace()
    } finally {
        document.close()
    }
    success
}
