package com.fearmikey.garage.ui.maintenance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.fearmikey.garage.ui.components.verticalScrollbar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.fearmikey.garage.R
import com.fearmikey.garage.ui.util.label
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fearmikey.garage.data.local.entity.CustomMaintenanceRule
import com.fearmikey.garage.data.local.entity.IgnoredMaintenanceRule
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.schedule.MaintenanceRule
import com.fearmikey.garage.data.schedule.MaintenanceSuggestion
import com.fearmikey.garage.data.schedule.toMaintenanceRule
import com.fearmikey.garage.ui.components.EmptyState
import com.fearmikey.garage.ui.components.StatusChip
import com.fearmikey.garage.ui.theme.GarageTheme
import com.fearmikey.garage.ui.util.SampleData
import com.fearmikey.garage.ui.util.ThousandsSeparatorVisualTransformation
import com.fearmikey.garage.ui.util.UnitConverter
import com.fearmikey.garage.ui.util.UnitSystem
import com.fearmikey.garage.ui.util.formatTaskName
import com.fearmikey.garage.ui.util.scheduleNote
import com.fearmikey.garage.ui.util.sanitizeMileageInput
import com.fearmikey.garage.ui.util.toDisplayDate
import com.fearmikey.garage.ui.components.ScrollToTopOnInsert

@Composable
fun MaintenanceSuggestionsScreen(
    viewModel: MaintenanceSuggestionsViewModel = hiltViewModel(),
) {
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val customRules by viewModel.customRules.collectAsStateWithLifecycle()
    val ignoredRules by viewModel.ignoredRules.collectAsStateWithLifecycle()
    val latestMileage by viewModel.latestMileage.collectAsStateWithLifecycle()
    val unitSystem by viewModel.unitSystem.collectAsStateWithLifecycle()
    val vehicleType by viewModel.vehicleType.collectAsStateWithLifecycle()
    var logSheetRule by remember { mutableStateOf<MaintenanceRule?>(null) }
    var showAddRuleSheet by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<MaintenanceRule?>(null) }
    var showApplyTemplateSheet by remember { mutableStateOf(false) }

    MaintenanceSuggestionsContent(
        suggestions = suggestions,
        customRules = customRules,
        ignoredRules = ignoredRules,
        unitSystem = unitSystem,
        onLogNow = { logSheetRule = it.rule },
        onLogCustomRule = { logSheetRule = it.toMaintenanceRule() },
        onIgnoreRule = { viewModel.ignoreRule(it.rule.taskName) },
        onRestoreRule = { viewModel.unignoreRule(it.taskName) },
        onAddCustomRule = { showAddRuleSheet = true },
        onEditRule = {
            editingRule = it
            showAddRuleSheet = true
        },
        onDeleteCustomRule = viewModel::deleteCustomRule,
    )

    logSheetRule?.let { rule ->
        AddEditMaintenanceRecordSheet(
            unitSystem = unitSystem,
            vehicleType = vehicleType,
            latestMileage = latestMileage,
            receiptFileProvider = viewModel::receiptFileFor,
            onDismiss = { logSheetRule = null },
            onSave = { record, pickedFiles, removedAttachments ->
                viewModel.logMaintenance(record, pickedFiles, removedAttachments)
                logSheetRule = null
            },
            initial = prefilledLogRecord(
                rule = rule,
                description = formatTaskName(rule.taskName),
                latestMileage = latestMileage,
                now = System.currentTimeMillis(),
            ),
        )
    }

    if (showAddRuleSheet) {
        AddCustomMaintenanceRuleSheet(
            unitSystem = unitSystem,
            initialRule = editingRule,
            onDismiss = {
                showAddRuleSheet = false
                editingRule = null
            },
            onOpenApplyTemplate = {
                showAddRuleSheet = false
                editingRule = null
                showApplyTemplateSheet = true
            },
            onSave = { rule ->
                viewModel.saveCustomRule(rule)
                showAddRuleSheet = false
                editingRule = null
            },
        )
    }

    if (showApplyTemplateSheet) {
        ApplyTemplateSheet(
            unitSystem = unitSystem,
            vehicleType = vehicleType,
            onDismiss = { showApplyTemplateSheet = false },
            onApplyTemplate = { template ->
                viewModel.applyTemplate(template)
                showApplyTemplateSheet = false
            },
        )
    }
}

@Composable
private fun MaintenanceSuggestionsContent(
    suggestions: List<MaintenanceSuggestion>,
    customRules: List<CustomMaintenanceRule>,
    ignoredRules: List<IgnoredMaintenanceRule>,
    unitSystem: UnitSystem,
    onLogNow: (MaintenanceSuggestion) -> Unit,
    onLogCustomRule: (CustomMaintenanceRule) -> Unit,
    onIgnoreRule: (MaintenanceSuggestion) -> Unit,
    onRestoreRule: (IgnoredMaintenanceRule) -> Unit,
    onAddCustomRule: () -> Unit,
    onEditRule: (MaintenanceRule) -> Unit,
    onDeleteCustomRule: (CustomMaintenanceRule) -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(onClick = onAddCustomRule) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.sugg_cd_add_rule))
            }
        },
    ) { innerPadding ->
        if (suggestions.isEmpty() && customRules.isEmpty() && ignoredRules.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.sugg_empty),
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            val listState = rememberLazyListState()
            ScrollToTopOnInsert(listState, customRules.firstOrNull()?.id to suggestions.firstOrNull()?.rule?.taskName)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .padding(innerPadding)
                    .verticalScrollbar(listState),
                contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (customRules.isNotEmpty()) {
                    item(key = "custom_rules_header") {
                        Text(
                            text = stringResource(R.string.sugg_custom_rules),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                        )
                    }
                    items(customRules, key = { "custom_${it.id}" }) { rule ->
                        CustomMaintenanceRuleRow(
                            rule = rule,
                            unitSystem = unitSystem,
                            onEdit = {
                                onEditRule(
                                    MaintenanceRule(
                                        taskName = rule.taskName,
                                        category = rule.category,
                                        intervalMiles = rule.intervalMiles,
                                        intervalMonths = rule.intervalMonths,
                                        notes = rule.notes,
                                        isCustom = true,
                                    )
                                )
                            },
                            onDelete = { onDeleteCustomRule(rule) },
                            onLogNow = { onLogCustomRule(rule) },
                        )
                    }
                }

                items(suggestions, key = { it.rule.taskName }) { suggestion ->
                    MaintenanceSuggestionRow(
                        suggestion = suggestion,
                        unitSystem = unitSystem,
                        onEdit = { onEditRule(suggestion.rule) },
                        onLogNow = { onLogNow(suggestion) },
                        onIgnore = { onIgnoreRule(suggestion) },
                    )
                }

                if (ignoredRules.isNotEmpty()) {
                    item(key = "ignored_rules_header") {
                        Text(
                            text = stringResource(R.string.sugg_ignored_tasks, ignoredRules.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(ignoredRules, key = { "ignored_${it.id}" }) { ignored ->
                        IgnoredRuleRow(
                            rule = ignored,
                            onRestore = { onRestoreRule(ignored) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomMaintenanceRuleRow(
    rule: CustomMaintenanceRule,
    unitSystem: UnitSystem,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onLogNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onEdit,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(rule.category.label(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(formatTaskName(rule.taskName), style = MaterialTheme.typography.titleMedium)

                    val interval = listOfNotNull(
                        rule.intervalMiles?.let { UnitConverter.formatDistance(it, unitSystem) },
                        rule.intervalMonths?.let { stringResource(R.string.sugg_months_short, it) },
                    ).joinToString(" / ")
                    Text(stringResource(R.string.template_every, interval), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    rule.notes?.let {
                        Text(scheduleNote(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.sugg_cd_edit_rule))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.sugg_cd_delete_rule))
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(onClick = onLogNow) {
                    Text(stringResource(R.string.sugg_log_now))
                }
            }
        }
    }
}

@Composable
private fun MaintenanceSuggestionRow(
    suggestion: MaintenanceSuggestion,
    unitSystem: UnitSystem,
    onEdit: () -> Unit,
    onLogNow: () -> Unit,
    onIgnore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onEdit,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        suggestion.rule.category.label(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(formatTaskName(suggestion.rule.taskName), style = MaterialTheme.typography.titleMedium)
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.sugg_cd_edit_rule))
                }
            }

            val details = listOfNotNull(
                suggestion.lastServiceMileage?.let { stringResource(R.string.sugg_last_done_at, UnitConverter.formatDistance(it, unitSystem)) },
                suggestion.nextDueMileage?.let { stringResource(R.string.sugg_due_at, UnitConverter.formatDistance(it, unitSystem)) },
                suggestion.nextDueDate?.let { stringResource(R.string.sugg_due_by, it.toDisplayDate()) },
            ).joinToString(" · ")
            Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            suggestion.rule.notes?.let {
                Text(scheduleNote(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusChip(status = suggestion.status)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onIgnore) {
                        Text(stringResource(R.string.sugg_ignore), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Button(onClick = onLogNow) {
                        Text(stringResource(R.string.sugg_log_now))
                    }
                }
            }
        }
    }
}

@Composable
private fun IgnoredRuleRow(
    rule: IgnoredMaintenanceRule,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(formatTaskName(rule.taskName), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.sugg_ignored_for_vehicle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onRestore) {
                Text(stringResource(R.string.sugg_restore))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCustomMaintenanceRuleSheet(
    onDismiss: () -> Unit,
    initialRule: MaintenanceRule? = null,
    unitSystem: UnitSystem = UnitSystem.IMPERIAL,
    onOpenApplyTemplate: () -> Unit = {},
    onSave: (CustomMaintenanceRule) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var taskName by remember(initialRule) { mutableStateOf(initialRule?.taskName ?: "") }
    var category by remember(initialRule) { mutableStateOf(initialRule?.category ?: MaintenanceCategory.OTHER) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var intervalMiles by remember(initialRule) { 
        mutableStateOf(initialRule?.intervalMiles?.let { UnitConverter.displayDistanceValue(it, unitSystem).toString() } ?: "") 
    }
    var intervalMonths by remember(initialRule) { mutableStateOf(initialRule?.intervalMonths?.toString() ?: "") }
    var notes by remember(initialRule) { mutableStateOf(initialRule?.notes ?: "") }

    val canSave = taskName.isNotBlank() && (intervalMiles.isNotBlank() || intervalMonths.isNotBlank())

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
            Text(stringResource(if (initialRule != null) R.string.sugg_edit_title else R.string.sugg_add_title), style = MaterialTheme.typography.titleLarge)

            if (initialRule == null) {
                Card(
                    onClick = onOpenApplyTemplate,
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sugg_presets),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.sugg_presets_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = taskName,
                onValueChange = { taskName = it },
                label = { Text(stringResource(R.string.sugg_task_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            ExposedDropdownMenuBox(
                expanded = categoryMenuExpanded,
                onExpandedChange = { categoryMenuExpanded = it },
            ) {
                OutlinedTextField(
                    value = category.label(),
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text(stringResource(R.string.mods_category_label)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryMenuExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        .focusProperties { canFocus = false },
                )
                ExposedDropdownMenu(
                    expanded = categoryMenuExpanded,
                    onDismissRequest = { categoryMenuExpanded = false },
                ) {
                    MaintenanceCategory.entries.forEach { entry ->
                        DropdownMenuItem(
                            text = { Text(entry.label()) },
                            onClick = {
                                category = entry
                                categoryMenuExpanded = false
                            },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = intervalMiles,
                onValueChange = { intervalMiles = sanitizeMileageInput(it) },
                label = { Text(stringResource(R.string.sugg_interval_distance, unitSystem.distanceUnit)) },
                singleLine = true,
                visualTransformation = ThousandsSeparatorVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = intervalMonths,
                onValueChange = { intervalMonths = it.filter(Char::isDigit) },
                label = { Text(stringResource(R.string.sugg_interval_months)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.common_notes)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { focusManager.clearFocus() },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = {
                    val inputMiles = intervalMiles.filter(Char::isDigit).toIntOrNull()
                    val canonicalIntervalMiles = inputMiles?.let { UnitConverter.canonicalMilesFromInput(it, unitSystem) }
                    onSave(
                        CustomMaintenanceRule(
                            vehicleId = 0,
                            taskName = taskName,
                            category = category,
                            intervalMiles = canonicalIntervalMiles,
                            intervalMonths = intervalMonths.toIntOrNull(),
                            notes = notes.ifBlank { null },
                        ),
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
private fun MaintenanceSuggestionsScreenPreview() {
    GarageTheme {
        MaintenanceSuggestionsContent(
            suggestions = SampleData.tacomaMaintenanceSuggestions,
            customRules = SampleData.tacomaCustomRules,
            ignoredRules = emptyList(),
            unitSystem = UnitSystem.IMPERIAL,
            onLogNow = {},
            onLogCustomRule = {},
            onIgnoreRule = {},
            onRestoreRule = {},
            onAddCustomRule = {},
            onEditRule = {},
            onDeleteCustomRule = {},
        )
    }
}
