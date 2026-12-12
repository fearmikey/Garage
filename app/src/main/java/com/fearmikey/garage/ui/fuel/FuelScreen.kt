package com.fearmikey.garage.ui.fuel

import kotlin.math.roundToInt
import java.util.Locale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.fearmikey.garage.R
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fearmikey.garage.data.fuel.BatteryHealthPoint
import com.fearmikey.garage.data.fuel.BatteryHealthSummary
import com.fearmikey.garage.data.local.entity.ChargerSpeed
import com.fearmikey.garage.data.local.entity.ChargerVendorType
import com.fearmikey.garage.data.fuel.ChargingCalculator
import com.fearmikey.garage.data.local.entity.ChargingRecord
import com.fearmikey.garage.data.local.entity.FuelGrade
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.ui.components.EmptyState
import com.fearmikey.garage.ui.components.TrendChart
import com.fearmikey.garage.ui.components.TrendFooter
import com.fearmikey.garage.ui.components.TrendPoint
import com.fearmikey.garage.ui.components.verticalScrollbar
import com.fearmikey.garage.ui.theme.FuelBestContainerDark
import com.fearmikey.garage.ui.theme.FuelBestContainerLight
import com.fearmikey.garage.ui.theme.FuelBestOnContainerDark
import com.fearmikey.garage.ui.theme.FuelBestOnContainerLight
import com.fearmikey.garage.ui.theme.FuelWorstContainerDark
import com.fearmikey.garage.ui.theme.FuelWorstContainerLight
import com.fearmikey.garage.ui.theme.FuelWorstOnContainerDark
import com.fearmikey.garage.ui.theme.FuelWorstOnContainerLight
import com.fearmikey.garage.ui.theme.GarageTheme
import com.fearmikey.garage.ui.util.SampleData
import com.fearmikey.garage.ui.util.ThousandsSeparatorVisualTransformation
import com.fearmikey.garage.ui.util.UnitConverter
import com.fearmikey.garage.ui.util.UnitSystem
import com.fearmikey.garage.ui.util.fromUtcDatePickerMillis
import com.fearmikey.garage.ui.util.parseToDoubleOrNull
import com.fearmikey.garage.ui.util.parseToIntOrNull
import com.fearmikey.garage.ui.util.sanitizeMileageInput
import com.fearmikey.garage.ui.util.toDisplayDate
import com.fearmikey.garage.ui.util.toUtcDatePickerMillis
import com.fearmikey.garage.ui.util.label
import com.fearmikey.garage.ui.util.fuelGradeLabel
import kotlin.math.abs
import com.fearmikey.garage.ui.components.ScrollToTopOnInsert

@Composable
fun FuelScreen(
    autoOpenAddSheet: Boolean = false,
    onAddSheetConsumed: () -> Unit = {},
    viewModel: FuelViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showAddFuelSheet by rememberSaveable { mutableStateOf(false) }
    var showAddChargingSheet by rememberSaveable { mutableStateOf(false) }
    var editingFuelRecord by remember { mutableStateOf<FuelRecord?>(null) }
    var editingChargingRecord by remember { mutableStateOf<ChargingRecord?>(null) }

    // Wait for the real state: before it loads, isPureEv is always false and EVs would get the fuel sheet.
    LaunchedEffect(autoOpenAddSheet, uiState.isLoaded) {
        if (autoOpenAddSheet && uiState.isLoaded) {
            if (uiState.isPureEv) {
                showAddChargingSheet = true
            } else {
                showAddFuelSheet = true
            }
            onAddSheetConsumed()
        }
    }

    FuelContent(
        uiState = uiState,
        onAddFuelClicked = { showAddFuelSheet = true },
        onAddChargingClicked = { showAddChargingSheet = true },
        onDeleteRecord = viewModel::deleteRecord,
        onDeleteChargingRecord = viewModel::deleteChargingRecord,
        onEditFuelRecord = { editingFuelRecord = it },
        onEditChargingRecord = { editingChargingRecord = it },
        onMarkMissed = viewModel::markMissedFuelUp,
    )

    editingFuelRecord?.let { record ->
        key(record.id) {
            AddEditFuelRecordSheet(
                initial = record,
                unitSystem = uiState.unitSystem,
                currencySymbol = uiState.currencySymbol,
                odometerReadings = uiState.odometerReadings,
                tripDistanceMode = uiState.fuelTripDistanceMode,
                onTripDistanceModeChange = viewModel::setFuelTripDistanceMode,
                onDismiss = { editingFuelRecord = null },
                onSave = { updated ->
                    viewModel.saveRecord(updated)
                    editingFuelRecord = null
                },
            )
        }
    }

    editingChargingRecord?.let { record ->
        key(record.id) {
            AddEditChargingRecordSheet(
                initial = record,
                unitSystem = uiState.unitSystem,
                currencySymbol = uiState.currencySymbol,
                onDismiss = { editingChargingRecord = null },
                onSave = { updated ->
                    viewModel.saveChargingRecord(updated)
                    editingChargingRecord = null
                },
            )
        }
    }

    if (showAddFuelSheet) {
        AddEditFuelRecordSheet(
            // Most people buy the same grade every time, so pre-select the last one used.
            defaultFuelGrade = uiState.records.maxByOrNull { it.date }?.fuelGrade,
            unitSystem = uiState.unitSystem,
            currencySymbol = uiState.currencySymbol,
            odometerReadings = uiState.odometerReadings,
            tripDistanceMode = uiState.fuelTripDistanceMode,
            onTripDistanceModeChange = viewModel::setFuelTripDistanceMode,
            onDismiss = { showAddFuelSheet = false },
            onSave = { record ->
                viewModel.saveRecord(record)
                showAddFuelSheet = false
            },
        )
    }

    if (showAddChargingSheet) {
        AddEditChargingRecordSheet(
            // Home electricity rates rarely change, so start from the last home charge's price.
            defaultPricePerKwh = ChargingCalculator.lastHomePricePerKwh(uiState.chargingRecords),
            unitSystem = uiState.unitSystem,
            currencySymbol = uiState.currencySymbol,
            onDismiss = { showAddChargingSheet = false },
            onSave = { record ->
                viewModel.saveChargingRecord(record)
                showAddChargingSheet = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FuelContent(
    uiState: FuelUiState,
    onAddFuelClicked: () -> Unit,
    onAddChargingClicked: () -> Unit,
    onDeleteRecord: (FuelRecord) -> Unit,
    onDeleteChargingRecord: (ChargingRecord) -> Unit,
    onEditFuelRecord: (FuelRecord) -> Unit = {},
    onEditChargingRecord: (ChargingRecord) -> Unit = {},
    onMarkMissed: (FuelRecord) -> Unit = {},
) {
    // 0 = Charging, 1 = Fuel
    var selectedEvTab by remember(uiState.isEvOrPhev, uiState.isPureEv) {
        mutableIntStateOf(if (uiState.isPureEv) 0 else if (uiState.isEvOrPhev && uiState.records.isEmpty() && uiState.chargingRecords.isNotEmpty()) 0 else 1)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (uiState.isEvOrPhev && !uiState.isPureEv) {
                // PHEV: can add either charging or fuel
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FloatingActionButton(onClick = onAddChargingClicked, containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                        Icon(Icons.Filled.EvStation, contentDescription = stringResource(R.string.fuel_cd_add_charging))
                    }
                    FloatingActionButton(onClick = onAddFuelClicked) {
                        Icon(Icons.Filled.LocalGasStation, contentDescription = stringResource(R.string.fuel_cd_add_fillup))
                    }
                }
            } else if (uiState.isPureEv) {
                FloatingActionButton(onClick = onAddChargingClicked) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.fuel_cd_add_charging))
                }
            } else {
                FloatingActionButton(onClick = onAddFuelClicked) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.fuel_cd_add_fillup))
                }
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            if (uiState.isEvOrPhev && !uiState.isPureEv) {
                // PHEV mode: Toggle between Charging and Fuel
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    SegmentedButton(
                        selected = selectedEvTab == 0,
                        onClick = { selectedEvTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) {
                        Text("⚡ ${stringResource(R.string.fuel_tab_charging)} (${uiState.chargingRecords.size})")
                    }
                    SegmentedButton(
                        selected = selectedEvTab == 1,
                        onClick = { selectedEvTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) {
                        Text("⛽ ${stringResource(R.string.fuel_tab_fuel)} (${uiState.records.size})")
                    }
                }
            }

            val showChargingView = uiState.isPureEv || (uiState.isEvOrPhev && (selectedEvTab == 0))

            if (showChargingView) {
                if (uiState.chargingRecords.isEmpty()) {
                    EmptyState(
                        message = stringResource(R.string.fuel_empty_charging),
                    )
                } else {
                    val listState = rememberLazyListState()
                    ScrollToTopOnInsert(listState, uiState.chargingRecords.firstOrNull()?.id)
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.verticalScrollbar(listState),
                        contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            ChargingSummaryCard(
                                averageWhPerMi = uiState.averageWhPerMi,
                                averageMpge = uiState.averageMpge,
                                totalSpent = uiState.totalChargingSpent,
                                unitSystem = uiState.unitSystem,
                                currencySymbol = uiState.currencySymbol,
                            )
                        }
                        if (uiState.chargingRecords.size >= 2) {
                            item(key = "charging-trend") {
                                ChargingTrendCard(
                                    entries = uiState.chargingEntries,
                                    records = uiState.chargingRecords,
                                    unitSystem = uiState.unitSystem,
                                    currencySymbol = uiState.currencySymbol,
                                    onEditRecord = onEditChargingRecord,
                                )
                            }
                        }
                        if (uiState.batteryHealth.history.isNotEmpty()) {
                            item {
                                BatteryHealthCard(
                                    summary = uiState.batteryHealth,
                                    unitSystem = uiState.unitSystem,
                                )
                            }
                        }
                        items(uiState.chargingRecords, key = { it.id }) { record ->
                            ChargingRecordRow(
                                record = record,
                                unitSystem = uiState.unitSystem,
                                currencySymbol = uiState.currencySymbol,
                                onEdit = { onEditChargingRecord(record) },
                                onDelete = { onDeleteChargingRecord(record) },
                            )
                        }
                    }
                }
            } else {
                if (uiState.records.isEmpty()) {
                    EmptyState(
                        message = stringResource(R.string.fuel_empty_fuel),
                    )
                } else {
                    val listState = rememberLazyListState()
                    ScrollToTopOnInsert(listState, uiState.records.firstOrNull()?.id)
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.verticalScrollbar(listState),
                        contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FuelSummaryCard(
                                averageMpg = uiState.averageMpg,
                                bestMpg = uiState.bestMpg,
                                worstMpg = uiState.worstMpg,
                                totalSpent = uiState.totalSpent,
                                unitSystem = uiState.unitSystem,
                                currencySymbol = uiState.currencySymbol,
                            )
                        }
                        if (uiState.records.size >= 2) {
                            item(key = "fuel-trend") {
                                FuelTrendCard(
                                    entries = uiState.fuelEntries,
                                    records = uiState.records,
                                    unitSystem = uiState.unitSystem,
                                    currencySymbol = uiState.currencySymbol,
                                    onEditRecord = onEditFuelRecord,
                                )
                            }
                        }
                        items(uiState.records, key = { it.id }) { record ->
                            FuelRecordRow(
                                record = record,
                                segmentMpg = uiState.mpgByRecordId[record.id],
                                isLikelyMissed = record.id in uiState.likelyMissedIds,
                                onMarkMissed = { onMarkMissed(record) },
                                unitSystem = uiState.unitSystem,
                                currencySymbol = uiState.currencySymbol,
                                bestMpg = uiState.bestMpg,
                                worstMpg = uiState.worstMpg,
                                onEdit = { onEditFuelRecord(record) },
                                onDelete = { onDeleteRecord(record) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChargingSummaryCard(
    averageWhPerMi: Double?,
    averageMpge: Double?,
    totalSpent: Double,
    unitSystem: UnitSystem,
    modifier: Modifier = Modifier,
    currencySymbol: String = "$",
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.fuel_charging_efficiency),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 12.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val (avgBg, avgFg) = averageMpgColors()

                MpgStatBox(
                    label = if (unitSystem == UnitSystem.METRIC) "Wh/km" else "Wh/mi",
                    value = UnitConverter.formatWhPerMi(averageWhPerMi, unitSystem),
                    containerColor = avgBg,
                    contentColor = avgFg,
                    modifier = Modifier.weight(1f),
                )
                MpgStatBox(
                    label = if (unitSystem == UnitSystem.METRIC) "kWh/100km" else "kWh/100mi",
                    value = UnitConverter.formatKwhPer100Km(averageWhPerMi, unitSystem),
                    containerColor = avgBg,
                    contentColor = avgFg,
                    modifier = Modifier.weight(1f),
                )
                MpgStatBox(
                    label = "MPGe",
                    value = UnitConverter.formatMpge(averageMpge),
                    containerColor = avgBg,
                    contentColor = avgFg,
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.fuel_total_charging_spent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "%s%.2f".format(currencySymbol, totalSpent),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun BatteryHealthCard(
    summary: BatteryHealthSummary,
    unitSystem: UnitSystem,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Filled.BatteryChargingFull,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.fuel_battery_health_card),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                summary.capacityRetentionPercent?.let { retention ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.fuel_health_percent, retention),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(stringResource(R.string.fuel_est_range_100), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = summary.currentRangeAt100?.let { UnitConverter.formatDistance(it, unitSystem) } ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.fuel_initial_range_100), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = summary.initialRangeAt100?.let { UnitConverter.formatDistance(it, unitSystem) } ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (summary.history.size >= 2) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                Text(
                    text = stringResource(R.string.fuel_soc_trend),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                val resources = LocalResources.current
                val points = remember(summary.history, unitSystem) {
                    summary.history.mapIndexed { index, point ->
                        TrendPoint(
                            id = index.toLong(),
                            date = point.date,
                            value = UnitConverter.displayDistanceValue(point.rangeAt100, unitSystem).toDouble(),
                            detail = resources.getString(
                                R.string.fuel_at_mileage,
                                UnitConverter.formatDistance(point.mileage, unitSystem),
                            ),
                        )
                    }
                }
                TrendChart(
                    points = points,
                    formatValue = { "%.0f %s".format(it, unitSystem.distanceUnit) },
                    interactive = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))
                TrendFooter(startDate = points.first().date, endDate = points.last().date)
            }
        }
    }
}

@Composable
private fun ChargingRecordRow(
    record: ChargingRecord,
    unitSystem: UnitSystem,
    currencySymbol: String,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit = {},
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.fuel_delete_charging_title)) },
            text = { Text(stringResource(R.string.fuel_delete_charging_msg)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    Card(modifier = modifier.fillMaxWidth(), onClick = onEdit) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "%.2f kWh".format(record.kwhAdded),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    AssistChip(
                        onClick = {},
                        enabled = false,
                        label = { Text(record.chargerSpeed.label()) },
                    )
                    AssistChip(
                        onClick = {},
                        enabled = false,
                        label = { Text(record.vendor.ifBlank { record.vendorType.label() }) },
                    )
                }
                Text(
                    "${record.date.toDisplayDate()} · ${UnitConverter.formatDistance(record.mileage, unitSystem)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(
                        R.string.fuel_total_line,
                        "%s%.2f".format(currencySymbol, record.totalCost),
                        "%d%% → %d%%".format(record.batteryPercentStart, record.batteryPercentEnd),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                record.estimatedRangeAt100?.let { range ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.fuel_est_range_chip, UnitConverter.formatDistance(range, unitSystem)),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            IconButton(onClick = { showDeleteDialog = true }) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.fuel_cd_delete_charging))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddEditChargingRecordSheet(
    onDismiss: () -> Unit,
    onSave: (ChargingRecord) -> Unit,
    initial: ChargingRecord? = null,
    unitSystem: UnitSystem = UnitSystem.IMPERIAL,
    currencySymbol: String = "$",
    /** Price per kWh pre-filled for a new charge (ignored when editing [initial]). */
    defaultPricePerKwh: Double? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mileage by remember {
        mutableStateOf(
            initial?.let { UnitConverter.displayDistanceValue(it.mileage, unitSystem).toString() }.orEmpty()
        )
    }
    var kwhAdded by remember { mutableStateOf(initial?.kwhAdded?.toString().orEmpty()) }
    var chargerSpeed by remember { mutableStateOf(initial?.chargerSpeed ?: ChargerSpeed.LEVEL_2) }
    var vendorType by remember { mutableStateOf(initial?.vendorType ?: ChargerVendorType.HOME) }
    var vendorName by remember { mutableStateOf(initial?.vendor.orEmpty()) }
    var percentStart by remember { mutableStateOf(initial?.batteryPercentStart?.toString() ?: "20") }
    var percentEnd by remember { mutableStateOf(initial?.batteryPercentEnd?.toString() ?: "80") }
    var totalCost by remember { mutableStateOf(initial?.totalCost?.toString().orEmpty()) }
    // Optional helper: typing a price per kWh fills in the total cost (price x kWh), and typing
    // a total updates the price. Only totalCost is stored.
    var pricePerKwh by remember {
        mutableStateOf(
            when {
                initial == null -> defaultPricePerKwh?.let(::formatPricePerKwh).orEmpty()
                (initial.kwhAdded > 0.0) && (initial.totalCost > 0.0) -> formatPricePerKwh(initial.totalCost / initial.kwhAdded)
                else -> ""
            }
        )
    }
    var estRange100 by remember {
        mutableStateOf(
            initial?.estimatedRangeAt100?.let { UnitConverter.displayDistanceValue(it, unitSystem).toString() }.orEmpty()
        )
    }
    var rangeAtEnd by remember { mutableStateOf("") }
    var date by remember { mutableLongStateOf(initial?.date ?: System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }

    val kwhValue = kwhAdded.parseToDoubleOrNull()
    val totalCostValue = totalCost.parseToDoubleOrNull()
    val canSave = (mileage.parseToIntOrNull() != null) &&
        (kwhValue != null) && (kwhValue > 0.0) &&
        (totalCostValue != null)

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.toUtcDatePickerMillis()
        )

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMillis ->
                            date = utcMillis.fromUtcDatePickerMillis()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(stringResource(R.string.common_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    val focusManager = LocalFocusManager.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        val sheetScrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(sheetScrollState)
                .verticalScrollbar(sheetScrollState),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (initial != null) stringResource(R.string.fuel_edit_charging) else stringResource(R.string.fuel_log_charging), style = MaterialTheme.typography.titleLarge)

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = date.toDisplayDate(),
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text(stringResource(R.string.doc_select_date)) },
                    trailingIcon = {
                        IconButton(onClick = { showDatePicker = true }) {
                            Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.doc_select_date))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties { canFocus = false },
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable { showDatePicker = true }
                )
            }

            OutlinedTextField(
                value = kwhAdded,
                onValueChange = {
                    kwhAdded = it.filter { c -> c.isDigit() || c == '.' || c == ',' }
                    val kwh = kwhAdded.parseToDoubleOrNull()
                    val price = pricePerKwh.parseToDoubleOrNull()
                    if ((kwh != null) && (kwh > 0.0) && (price != null)) {
                        totalCost = formatTotalCost(price * kwh)
                    }
                },
                label = { Text(stringResource(R.string.fuel_kwh_added)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.fuel_charger_speed), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChargerSpeed.entries.forEach { speed ->
                    FilterChip(
                        selected = chargerSpeed == speed,
                        onClick = { chargerSpeed = speed },
                        label = { Text(speed.label()) },
                    )
                }
            }

            Text(stringResource(R.string.fuel_location_vendor), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChargerVendorType.entries.forEach { type ->
                    FilterChip(
                        selected = vendorType == type,
                        onClick = { vendorType = type },
                        label = { Text(type.label()) },
                    )
                }
            }

            OutlinedTextField(
                value = vendorName,
                onValueChange = { vendorName = it },
                label = { Text(stringResource(R.string.fuel_vendor_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = percentStart,
                    onValueChange = { percentStart = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.fuel_battery_start)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = percentEnd,
                    onValueChange = { percentEnd = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.fuel_battery_end)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f),
                )
            }

            OutlinedTextField(
                value = pricePerKwh,
                onValueChange = {
                    pricePerKwh = it.filter { c -> c.isDigit() || c == '.' || c == ',' }
                    val price = pricePerKwh.parseToDoubleOrNull()
                    if ((kwhValue != null) && (kwhValue > 0.0) && (price != null)) {
                        totalCost = formatTotalCost(price * kwhValue)
                    }
                },
                label = { Text(stringResource(R.string.fuel_price_per_kwh, currencySymbol)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = totalCost,
                onValueChange = {
                    totalCost = it.filter { c -> c.isDigit() || c == '.' || c == ',' }
                    val cost = totalCost.parseToDoubleOrNull()
                    if ((kwhValue != null) && (kwhValue > 0.0) && (cost != null)) {
                        pricePerKwh = formatPricePerKwh(cost / kwhValue)
                    }
                },
                label = { Text(stringResource(R.string.fuel_total_cost)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = mileage,
                onValueChange = { mileage = sanitizeMileageInput(it) },
                label = { Text(stringResource(R.string.fuel_odometer_reading, unitSystem.distanceUnit)) },
                singleLine = true,
                visualTransformation = ThousandsSeparatorVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()

            Text(stringResource(R.string.fuel_battery_health_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = estRange100,
                    onValueChange = { estRange100 = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.fuel_est_range_soc, unitSystem.distanceUnit)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = rangeAtEnd,
                    onValueChange = { rangeAtEnd = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.fuel_est_range_end)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val endPct = percentEnd.toIntOrNull()
                        val endRng = rangeAtEnd.toIntOrNull()
                        if (endPct != null && endPct > 0 && endRng != null) {
                            val calc100 = (endRng / (endPct / 100.0)).toInt()
                            estRange100 = calc100.toString()
                        }
                    },
                    enabled = percentEnd.toIntOrNull() != null && rangeAtEnd.toIntOrNull() != null,
                ) {
                    Text(stringResource(R.string.fuel_auto_calculate))
                }
            }

            Button(
                onClick = {
                    val inputMileage = mileage.parseToIntOrNull() ?: 0
                    val canonicalMileage = UnitConverter.canonicalMilesFromInput(inputMileage, unitSystem)
                    val canonicalKwh = kwhValue ?: 0.0
                    val finalTotalCost = totalCostValue ?: 0.0
                    val inputEstRange = estRange100.parseToIntOrNull()
                    val canonicalEstRange = inputEstRange?.let { UnitConverter.canonicalMilesFromInput(it, unitSystem) }

                    onSave(
                        ChargingRecord(
                            id = initial?.id ?: 0,
                            vehicleId = initial?.vehicleId ?: 0,
                            date = date,
                            mileage = canonicalMileage,
                            kwhAdded = canonicalKwh,
                            chargerSpeed = chargerSpeed,
                            batteryPercentStart = percentStart.parseToIntOrNull() ?: 20,
                            batteryPercentEnd = percentEnd.parseToIntOrNull() ?: 80,
                            totalCost = finalTotalCost,
                            vendor = vendorName,
                            vendorType = vendorType,
                            estimatedRangeAt100 = canonicalEstRange?.roundToInt(),
                            lubeLoggerId = initial?.lubeLoggerId,
                            lubeLoggerSyncHash = initial?.lubeLoggerSyncHash,
                        )
                    )
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.fuel_save_charging))
            }
        }
    }
}

/** Formats a price per kWh for the input field: up to 3 decimals, no trailing zeros. */
internal fun formatPricePerKwh(value: Double): String =
    String.format(Locale.ROOT, "%.3f", value).trimEnd('0').trimEnd('.')

/** Formats a computed total cost for the input field with 2 decimals. */
internal fun formatTotalCost(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

@Composable
private fun bestMpgColors(): Pair<Color, Color> {
    return if (isSystemInDarkTheme()) {
        FuelBestContainerDark to FuelBestOnContainerDark
    } else {
        FuelBestContainerLight to FuelBestOnContainerLight
    }
}

@Composable
private fun worstMpgColors(): Pair<Color, Color> {
    return if (isSystemInDarkTheme()) {
        FuelWorstContainerDark to FuelWorstOnContainerDark
    } else {
        FuelWorstContainerLight to FuelWorstOnContainerLight
    }
}

@Composable
private fun averageMpgColors(): Pair<Color, Color> {
    return MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
}

@Composable
private fun FuelSummaryCard(
    averageMpg: Double?,
    bestMpg: Double?,
    worstMpg: Double?,
    totalSpent: Double,
    unitSystem: UnitSystem,
    modifier: Modifier = Modifier,
    currencySymbol: String = "$",
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.fuel_economy_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 12.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val (bestBg, bestFg) = bestMpgColors()
                val (avgBg, avgFg) = averageMpgColors()
                val (worstBg, worstFg) = worstMpgColors()

                MpgStatBox(
                    label = stringResource(R.string.fuel_best),
                    value = UnitConverter.formatFuelEconomy(bestMpg, unitSystem),
                    containerColor = bestBg,
                    contentColor = bestFg,
                    modifier = Modifier.weight(1f),
                )
                MpgStatBox(
                    label = stringResource(R.string.fuel_average),
                    value = UnitConverter.formatFuelEconomy(averageMpg, unitSystem),
                    containerColor = avgBg,
                    contentColor = avgFg,
                    modifier = Modifier.weight(1f),
                )
                MpgStatBox(
                    label = stringResource(R.string.fuel_worst),
                    value = UnitConverter.formatFuelEconomy(worstMpg, unitSystem),
                    containerColor = worstBg,
                    contentColor = worstFg,
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.fuel_total_spent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "%s%.2f".format(currencySymbol, totalSpent),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun MpgStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun FuelRecordRow(
    record: FuelRecord,
    segmentMpg: Double?,
    unitSystem: UnitSystem,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit = {},
    currencySymbol: String = "$",
    bestMpg: Double? = null,
    worstMpg: Double? = null,
    isLikelyMissed: Boolean = false,
    onMarkMissed: () -> Unit = {},
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.fuel_delete_fillup_title)) },
            text = { Text(stringResource(R.string.fuel_delete_fillup_msg)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false },
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    Card(modifier = modifier.fillMaxWidth(), onClick = onEdit) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        UnitConverter.formatVolume(record.gallons, unitSystem),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    fuelGradeLabel(record.fuelGrade)?.let { grade ->
                        AssistChip(onClick = {}, enabled = false, label = { Text(grade) })
                    }
                    if (!record.isFullTank) {
                        AssistChip(onClick = {}, enabled = false, label = { Text(stringResource(R.string.fuel_partial)) })
                    }
                }
                if (record.missedFuelUp) {
                    Text(
                        stringResource(R.string.fuel_missed_chip),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                Text(
                    "${record.date.toDisplayDate()} · ${UnitConverter.formatDistance(record.mileage, unitSystem)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(
                        R.string.fuel_total_line,
                        "%s%.2f".format(currencySymbol, record.totalCost),
                        UnitConverter.formatPricePerVolume(record.pricePerGallon, unitSystem, currencySymbol),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                segmentMpg?.let { mpg ->
                    val isBest = (bestMpg != null) && (worstMpg != null) && (bestMpg != worstMpg) && (abs(mpg - bestMpg) < 0.001)
                    val isWorst = (bestMpg != null) && (worstMpg != null) && (bestMpg != worstMpg) && (abs(mpg - worstMpg) < 0.001)
                    val (segmentBg, segmentFg) = when {
                        isBest -> bestMpgColors()
                        isWorst -> worstMpgColors()
                        else -> averageMpgColors()
                    }
                    Surface(
                        color = segmentBg,
                        contentColor = segmentFg,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.fuel_since_full_tank,
                                UnitConverter.formatFuelEconomy(mpg, unitSystem),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (isLikelyMissed && !record.missedFuelUp) {
                    LikelyMissedHint(onMarkMissed = onMarkMissed)
                }
            }
            IconButton(onClick = { showDeleteDialog = true }) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.fuel_cd_delete_fillup))
            }
        }
    }
}

/** Offer to mark a fill-up whose economy is far too high, which usually means one wasn't logged. */
@Composable
private fun LikelyMissedHint(onMarkMissed: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp)) {
            Text(stringResource(R.string.fuel_likely_missed), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onMarkMissed, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.fuel_mark_missed))
            }
        }
    }
}

/**
 * Whether the fill-up sheet can be saved. Odometer and a positive volume are required; the
 * total cost is optional (blank or 0 saves as 0), so free or unknown-cost fill-ups and imported
 * records with no cost can be logged and edited.
 */
internal fun canSaveFuelRecord(mileage: String, volume: String, totalCost: String): Boolean {
    val volumeValue = volume.parseToDoubleOrNull()
    val costValid = totalCost.isBlank() || ((totalCost.parseToDoubleOrNull() ?: -1.0) >= 0.0)
    return (mileage.parseToIntOrNull() != null) && (volumeValue != null) && (volumeValue > 0.0) && costValid
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddEditFuelRecordSheet(
    onDismiss: () -> Unit,
    onSave: (FuelRecord) -> Unit,
    initial: FuelRecord? = null,
    unitSystem: UnitSystem = UnitSystem.IMPERIAL,
    currencySymbol: String = "$",
    /** Grade pre-selected for a new fill-up (ignored when editing [initial]). */
    defaultFuelGrade: String? = null,
    /** The vehicle's odometer readings; trip distance mode adds to the latest earlier one. */
    odometerReadings: List<OdometerReading> = emptyList(),
    /** Distance entry mode to start in (true = trip distance), i.e. the last one chosen. */
    tripDistanceMode: Boolean = false,
    onTripDistanceModeChange: (Boolean) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mileage by remember {
        mutableStateOf(
            initial?.let { UnitConverter.displayDistanceValue(it.mileage, unitSystem).toString() }.orEmpty()
        )
    }
    val editingReading = initial?.let { OdometerReading(it.date, it.mileage, fuelRecordId = it.id) }
    var isTripMode by remember { mutableStateOf(tripDistanceMode) }
    // Editing in trip mode starts from the distance this record already covers since its base reading.
    var tripDistance by remember {
        mutableStateOf(
            initial?.let { record ->
                val base = tripBaseMileage(odometerReadings, record.date, editingReading) ?: return@let null
                val distance = UnitConverter.displayDistanceValue(record.mileage, unitSystem) -
                    UnitConverter.displayDistanceValue(base, unitSystem)
                distance.takeIf { it >= 0 }?.toString()
            }.orEmpty()
        )
    }
    var gallons by remember {
        mutableStateOf(
            initial?.let { "%.3f".format(UnitConverter.displayVolumeValue(it.gallons, unitSystem)) }.orEmpty()
        )
    }
    var totalCost by remember { mutableStateOf(initial?.totalCost?.toString().orEmpty()) }
    var isFullTank by remember { mutableStateOf(initial?.isFullTank ?: true) }
    var missedFuelUp by remember { mutableStateOf(initial?.missedFuelUp ?: false) }
    val startGrade = if (initial != null) initial.fuelGrade else defaultFuelGrade
    var selectedGrade by remember { mutableStateOf(FuelGrade.fromStored(startGrade)) }
    var isCustomGrade by remember { mutableStateOf(!startGrade.isNullOrBlank() && (FuelGrade.fromStored(startGrade) == null)) }
    var customGrade by remember { mutableStateOf(if (FuelGrade.fromStored(startGrade) == null) startGrade.orEmpty() else "") }
    var date by remember { mutableLongStateOf(initial?.date ?: System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }

    val tripBase = remember(odometerReadings, date) { tripBaseMileage(odometerReadings, date, editingReading) }
    val tripBaseDisplay = tripBase?.let { UnitConverter.displayDistanceValue(it, unitSystem) }
    // Trip mode needs an earlier reading; without one the sheet falls back to the odometer field.
    val useTripDistance = isTripMode && (tripBaseDisplay != null)
    val tripResult = tripResultDisplayOdometer(tripBaseDisplay, tripDistance)
    val effectiveMileage = if (useTripDistance) tripResult?.toString().orEmpty() else mileage

    val gallonsValue = gallons.parseToDoubleOrNull()
    val totalCostValue = totalCost.parseToDoubleOrNull()
    val canSave = canSaveFuelRecord(effectiveMileage, gallons, totalCost)

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.toUtcDatePickerMillis()
        )

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMillis ->
                            date = utcMillis.fromUtcDatePickerMillis()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(stringResource(R.string.common_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    val focusManager = LocalFocusManager.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        val sheetScrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(sheetScrollState)
                .verticalScrollbar(sheetScrollState),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (initial != null) stringResource(R.string.fuel_edit_fillup) else stringResource(R.string.fuel_log_fillup), style = MaterialTheme.typography.titleLarge)

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = date.toDisplayDate(),
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text(stringResource(R.string.doc_select_date)) },
                    trailingIcon = {
                        IconButton(onClick = { showDatePicker = true }) {
                            Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.doc_select_date))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties { canFocus = false },
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable { showDatePicker = true }
                )
            }

            OutlinedTextField(
                value = gallons,
                onValueChange = { gallons = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                label = { Text(if (unitSystem == UnitSystem.IMPERIAL) stringResource(R.string.fuel_gallons) else stringResource(R.string.fuel_liters)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = totalCost,
                onValueChange = { totalCost = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                label = { Text(stringResource(R.string.fuel_total_cost)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                supportingText = {
                    if ((gallonsValue != null) && (gallonsValue > 0.0) && (totalCostValue != null)) {
                        val unitLabel = unitSystem.volumeUnit
                        Text("%s%.3f / %s".format(currencySymbol, totalCostValue / gallonsValue, unitLabel))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !useTripDistance,
                    onClick = {
                        if (useTripDistance) {
                            // Carry the computed reading over so switching modes doesn't lose it.
                            tripResult?.let { mileage = it.toString() }
                            isTripMode = false
                            onTripDistanceModeChange(false)
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {},
                ) {
                    Text(stringResource(R.string.fuel_entry_mode_odometer), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = useTripDistance,
                    onClick = {
                        if (!useTripDistance) {
                            val typed = mileage.parseToIntOrNull()
                            if ((typed != null) && (tripBaseDisplay != null) && (typed >= tripBaseDisplay)) {
                                tripDistance = (typed - tripBaseDisplay).toString()
                            }
                            isTripMode = true
                            onTripDistanceModeChange(true)
                        }
                    },
                    enabled = tripBaseDisplay != null,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {},
                ) {
                    Text(stringResource(R.string.fuel_entry_mode_trip), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (tripBaseDisplay == null) {
                Text(
                    stringResource(R.string.fuel_trip_needs_earlier_reading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (useTripDistance) {
                OutlinedTextField(
                    value = tripDistance,
                    onValueChange = { tripDistance = sanitizeMileageInput(it) },
                    label = { Text(stringResource(R.string.fuel_trip_distance, unitSystem.distanceUnit)) },
                    singleLine = true,
                    visualTransformation = ThousandsSeparatorVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() },
                    ),
                    supportingText = {
                        val baseText = UnitConverter.formatDistance(
                            UnitConverter.canonicalMilesFromInput(tripBaseDisplay ?: 0, unitSystem),
                            unitSystem,
                        )
                        if (tripResult != null) {
                            val resultText = UnitConverter.formatDistance(
                                UnitConverter.canonicalMilesFromInput(tripResult, unitSystem),
                                unitSystem,
                            )
                            Text(stringResource(R.string.fuel_trip_resulting_odometer, resultText, baseText))
                        } else {
                            Text(stringResource(R.string.fuel_trip_last_reading, baseText))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OutlinedTextField(
                    value = mileage,
                    onValueChange = { mileage = sanitizeMileageInput(it) },
                    label = { Text(stringResource(R.string.fuel_odometer_reading, unitSystem.distanceUnit)) },
                    singleLine = true,
                    visualTransformation = ThousandsSeparatorVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Text(stringResource(R.string.fuel_grade_title), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FuelGrade.entries.forEach { grade ->
                    FilterChip(
                        selected = selectedGrade == grade,
                        // Tapping the selected chip again clears it: the grade is optional.
                        onClick = {
                            selectedGrade = if (selectedGrade == grade) null else grade
                            isCustomGrade = false
                        },
                        label = { Text(grade.label()) },
                    )
                }
                FilterChip(
                    selected = isCustomGrade,
                    onClick = {
                        isCustomGrade = !isCustomGrade
                        if (isCustomGrade) selectedGrade = null
                    },
                    label = { Text(stringResource(R.string.fuel_grade_other)) },
                )
            }
            if (isCustomGrade) {
                OutlinedTextField(
                    value = customGrade,
                    onValueChange = { customGrade = it.take(MAX_CUSTOM_GRADE_LENGTH) },
                    label = { Text(stringResource(R.string.fuel_grade_custom_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isFullTank = !isFullTank },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(stringResource(R.string.fuel_filled_full), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.fuel_full_tank_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = isFullTank, onCheckedChange = { isFullTank = it })
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { missedFuelUp = !missedFuelUp },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.fuel_missed_before), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.fuel_missed_before_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = missedFuelUp, onCheckedChange = { missedFuelUp = it })
            }

            Button(
                onClick = {
                    val inputMileage = effectiveMileage.parseToIntOrNull() ?: 0
                    val canonicalMileage = UnitConverter.canonicalMilesFromInput(inputMileage, unitSystem)
                    val inputGallons = gallonsValue ?: 0.0
                    val canonicalGallons = UnitConverter.canonicalGallonsFromInput(inputGallons, unitSystem)
                    val finalTotalCost = totalCostValue ?: 0.0
                    onSave(
                        FuelRecord(
                            id = initial?.id ?: 0,
                            vehicleId = initial?.vehicleId ?: 0,
                            date = date,
                            mileage = canonicalMileage,
                            gallons = canonicalGallons,
                            totalCost = finalTotalCost,
                            pricePerGallon = if (canonicalGallons > 0.0) finalTotalCost / canonicalGallons else 0.0,
                            isFullTank = isFullTank,
                            missedFuelUp = missedFuelUp,
                            lubeLoggerId = initial?.lubeLoggerId,
                            lubeLoggerSyncHash = initial?.lubeLoggerSyncHash,
                            fuelGrade = when {
                                isCustomGrade -> customGrade.trim().takeIf { it.isNotEmpty() }
                                else -> selectedGrade?.name
                            },
                        )
                    )
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.common_save))
            }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun FuelScreenPreview() {
    GarageTheme {
        FuelContent(
            uiState = FuelUiState(
                records = SampleData.tacomaFuelRecords,
                mpgByRecordId = SampleData.tacomaFuelMpgByRecordId,
                averageMpg = SampleData.tacomaAverageMpg,
                bestMpg = SampleData.tacomaBestMpg,
                worstMpg = SampleData.tacomaWorstMpg,
                totalSpent = SampleData.tacomaFuelRecords.sumOf { it.totalCost },
            ),
            onAddFuelClicked = {},
            onAddChargingClicked = {},
            onDeleteRecord = {},
            onDeleteChargingRecord = {},
        )
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun ChargingScreenPreview() {
    GarageTheme {
        FuelContent(
            uiState = FuelUiState(
                isEvOrPhev = true,
                isPureEv = true,
                chargingRecords = listOf(
                    ChargingRecord(
                        id = 1,
                        vehicleId = 1,
                        date = System.currentTimeMillis() - 86400000L * 5,
                        mileage = 12000.0,
                        kwhAdded = 48.5,
                        chargerSpeed = ChargerSpeed.LEVEL_2,
                        batteryPercentStart = 20,
                        batteryPercentEnd = 80,
                        totalCost = 6.30,
                        vendor = "Home",
                        vendorType = ChargerVendorType.HOME,
                        estimatedRangeAt100 = 295,
                    ),
                    ChargingRecord(
                        id = 2,
                        vehicleId = 1,
                        date = System.currentTimeMillis(),
                        mileage = 12220.0,
                        kwhAdded = 52.0,
                        chargerSpeed = ChargerSpeed.DC_FAST,
                        batteryPercentStart = 15,
                        batteryPercentEnd = 85,
                        totalCost = 14.20,
                        vendor = "Electrify America",
                        vendorType = ChargerVendorType.PUBLIC,
                        estimatedRangeAt100 = 290,
                    ),
                ),
                averageWhPerMi = 236.0,
                averageMpge = 142.8,
                totalChargingSpent = 20.50,
                batteryHealth = BatteryHealthSummary(
                    initialRangeAt100 = 295,
                    currentRangeAt100 = 290,
                    capacityRetentionPercent = 98.3,
                    degradationPercent = 1.7,
                    history = listOf(
                        BatteryHealthPoint(System.currentTimeMillis() - 86400000L * 5, 12000.0, 295),
                        BatteryHealthPoint(System.currentTimeMillis(), 12220.0, 290),
                    ),
                ),
            ),
            onAddFuelClicked = {},
            onAddChargingClicked = {},
            onDeleteRecord = {},
            onDeleteChargingRecord = {},
        )
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun FuelScreenEmptyPreview() {
    GarageTheme {
        FuelContent(
            uiState = FuelUiState(),
            onAddFuelClicked = {},
            onAddChargingClicked = {},
            onDeleteRecord = {},
            onDeleteChargingRecord = {},
        )
    }
}

/** Enough for labels like "Super Plus 98 E5"; keeps the list chip from wrapping. */
private const val MAX_CUSTOM_GRADE_LENGTH = 30
