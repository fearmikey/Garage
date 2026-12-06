package com.fearmikey.garage.ui.settings.importer

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fearmikey.garage.R
import com.fearmikey.garage.data.importer.ImportDistanceUnit
import com.fearmikey.garage.data.importer.ImportField
import com.fearmikey.garage.data.importer.ImportSource
import com.fearmikey.garage.data.importer.ImportValues
import com.fearmikey.garage.data.importer.ImportVolumeUnit
import com.fearmikey.garage.ui.components.verticalScrollbar
import com.fearmikey.garage.ui.settings.SettingsCategoryHeader
import com.fearmikey.garage.ui.util.UnitConverter
import com.fearmikey.garage.ui.util.toDisplayDate

/** Settings > Data & sync > Import from other apps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataImportScreen(
    onBack: () -> Unit,
    viewModel: DataImportViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            viewModel.onFilePicked(uri, name)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(innerPadding)
                .verticalScrollbar(listState),
        ) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.import_intro), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            enabled = !state.isBusy,
                            onClick = { picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) },
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.import_choose_file))
                        }
                        if (state.isBusy) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
            }

            state.errorRes?.let { res ->
                item { Message(stringResource(res), isError = true) }
            }
            if (state.importedFuel != null) {
                item {
                    Message(stringResource(R.string.import_done, state.importedFuel ?: 0, state.importedMaintenance ?: 0), isError = false)
                }
            }

            val source = state.source
            if (source != null) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.import_detected, stringResource(source.labelRes()))) },
                        supportingContent = { state.fileName?.let { Text(stringResource(R.string.import_file, it)) } },
                    )
                }

                if (source == ImportSource.GENERIC_CSV) {
                    item { SettingsCategoryHeader(stringResource(R.string.import_header_columns)) }
                    item {
                        Text(
                            stringResource(R.string.import_required_hint),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    ImportField.entries.forEach { field ->
                        item(key = "map_${field.name}") {
                            val unused = stringResource(R.string.import_column_unused)
                            val options = listOf<Pair<Int?, String>>(null to unused) +
                                state.headers.mapIndexed { i, h -> i to h.ifBlank { "#${i + 1}" } }
                            Picker(
                                label = stringResource(field.labelRes()) + if (field.required) " *" else "",
                                selected = options.firstOrNull { it.first == state.mapping[field] }?.second ?: unused,
                                options = options.map { it.second },
                                onSelect = { index -> viewModel.setMapping(field, options[index].first) },
                            )
                        }
                    }
                    item {
                        val patterns = ImportValues.selectableDatePatterns
                        val current = state.mapping.datePattern
                        val options = (listOfNotNull(current) + patterns).distinct()
                        Picker(
                            label = stringResource(R.string.import_date_format),
                            selected = current ?: "",
                            options = options,
                            onSelect = { viewModel.setDatePattern(options[it]) },
                        )
                    }
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.import_decimal_comma)) },
                            trailingContent = { Switch(checked = state.decimalComma, onCheckedChange = viewModel::setDecimalComma) },
                        )
                    }
                }

                item { SettingsCategoryHeader(stringResource(R.string.import_header_units)) }
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        val fromFile = state.parsed?.distanceUnit != null && state.parsed?.volumeUnit != null
                        Text(
                            stringResource(if (fromFile) R.string.import_units_hint_from_file else R.string.import_units_hint_choose),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(8.dp))
                        Segments(
                            options = ImportDistanceUnit.entries,
                            selected = state.distanceUnit,
                            label = { stringResource(it.labelRes()) },
                            onSelect = viewModel::setDistanceUnit,
                        )
                        Spacer(Modifier.height(8.dp))
                        Segments(
                            options = ImportVolumeUnit.entries,
                            selected = state.volumeUnit,
                            label = { stringResource(it.labelRes()) },
                            onSelect = viewModel::setVolumeUnit,
                        )
                    }
                }

                item { SettingsCategoryHeader(stringResource(R.string.import_header_vehicle)) }
                item {
                    val newLabel = stringResource(R.string.import_new_vehicle)
                    val options = state.vehicles.map { v ->
                        v.id to listOf(v.year?.toString().orEmpty(), v.make, v.model).filter { it.isNotBlank() }.joinToString(" ")
                    } + (DataImportUiState.NEW_VEHICLE to newLabel)
                    Picker(
                        label = stringResource(R.string.import_header_vehicle),
                        selected = options.firstOrNull { it.first == state.vehicleId }?.second ?: newLabel,
                        options = options.map { it.second },
                        onSelect = { viewModel.selectVehicle(options[it].first) },
                    )
                }
                if (state.vehicleId == DataImportUiState.NEW_VEHICLE) {
                    item {
                        OutlinedTextField(
                            value = state.newVehicleName,
                            onValueChange = viewModel::setNewVehicleName,
                            label = { Text(stringResource(R.string.import_new_vehicle_name)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }

                if (state.parsed?.costs?.isNotEmpty() == true) {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.import_include_other_costs)) },
                            supportingContent = { Text(stringResource(R.string.import_include_other_costs_summary)) },
                            trailingContent = { Switch(checked = state.includeOtherCosts, onCheckedChange = viewModel::setIncludeOtherCosts) },
                        )
                    }
                }

                item { SettingsCategoryHeader(stringResource(R.string.import_header_preview)) }
                item { Preview(state) }
                item {
                    Button(
                        onClick = viewModel::runImport,
                        enabled = state.canImport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Text(stringResource(R.string.import_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun Preview(state: DataImportUiState) {
    val plan = state.plan
    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (plan == null) {
            Text(stringResource(R.string.import_required_hint), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Text(stringResource(R.string.import_preview_fuel, plan.fuelRecords.size))
        if (state.parsed?.costs?.isNotEmpty() == true) {
            Text(stringResource(R.string.import_preview_maintenance, plan.maintenanceRecords.size))
            if (plan.otherCostCount > 0) Text(stringResource(R.string.import_preview_other_costs, plan.otherCostCount))
        }
        if (plan.duplicateCount > 0) Text(stringResource(R.string.import_preview_duplicates, plan.duplicateCount))
        if (plan.skippedCount > 0) Text(stringResource(R.string.import_preview_skipped, plan.skippedCount))
        val dates = plan.fuelRecords.map { it.date } + plan.maintenanceRecords.map { it.date }
        if (dates.isNotEmpty()) {
            Text(stringResource(R.string.import_preview_range, dates.min().toDisplayDate(), dates.max().toDisplayDate()))
        }
        plan.fuelRecords.minByOrNull { it.date }?.let { first ->
            Text(
                stringResource(
                    R.string.import_preview_first,
                    first.date.toDisplayDate(),
                    UnitConverter.formatDistance(first.mileage, state.unitSystem),
                    UnitConverter.formatVolume(first.gallons, state.unitSystem),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (plan.isEmpty) {
            Text(stringResource(R.string.import_preview_nothing), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun Message(text: String, isError: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(text, modifier = Modifier.padding(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Picker(label: String, selected: String, options: List<String>, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelect(index)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Segments(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) {
                Text(label(option))
            }
        }
    }
}

private fun ImportSource.labelRes(): Int = when (this) {
    ImportSource.SPRITMONITOR_FUEL -> R.string.import_source_spritmonitor_fuel
    ImportSource.SPRITMONITOR_COSTS -> R.string.import_source_spritmonitor_costs
    ImportSource.FUELLY -> R.string.import_source_fuelly
    ImportSource.FUELIO -> R.string.import_source_fuelio
    ImportSource.GENERIC_CSV -> R.string.import_source_generic
}

private fun ImportField.labelRes(): Int = when (this) {
    ImportField.DATE -> R.string.import_field_date
    ImportField.ODOMETER -> R.string.import_field_odometer
    ImportField.QUANTITY -> R.string.import_field_quantity
    ImportField.TOTAL_COST -> R.string.import_field_total_cost
    ImportField.UNIT_PRICE -> R.string.import_field_unit_price
    ImportField.FULL_TANK -> R.string.import_field_full_tank
    ImportField.PARTIAL_FILL -> R.string.import_field_partial_fill
    ImportField.FUEL_GRADE -> R.string.import_field_fuel_grade
}

private fun ImportDistanceUnit.labelRes(): Int = when (this) {
    ImportDistanceUnit.KILOMETERS -> R.string.import_unit_km
    ImportDistanceUnit.MILES -> R.string.import_unit_mi
}

private fun ImportVolumeUnit.labelRes(): Int = when (this) {
    ImportVolumeUnit.LITERS -> R.string.import_unit_liters
    ImportVolumeUnit.US_GALLONS -> R.string.import_unit_us_gal
    ImportVolumeUnit.UK_GALLONS -> R.string.import_unit_uk_gal
}
