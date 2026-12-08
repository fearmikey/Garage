package com.fearmikey.garage.ui.maintenance

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.fearmikey.garage.R
import com.fearmikey.garage.ui.util.label
import com.fearmikey.garage.data.schedule.CustomTaskNames
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.VehicleType
import com.fearmikey.garage.data.schedule.MaintenanceScheduleRules
import com.fearmikey.garage.ui.components.EmptyState
import com.fearmikey.garage.ui.theme.GarageTheme
import com.fearmikey.garage.ui.util.SampleData
import com.fearmikey.garage.ui.util.ThousandsSeparatorVisualTransformation
import com.fearmikey.garage.ui.util.UnitConverter
import com.fearmikey.garage.ui.util.UnitSystem
import com.fearmikey.garage.ui.util.formatTaskName
import com.fearmikey.garage.ui.util.localizedTaskName
import com.fearmikey.garage.ui.util.parseToDoubleOrNull
import com.fearmikey.garage.ui.util.parseToIntOrNull
import com.fearmikey.garage.ui.util.sanitizeMileageInput
import com.fearmikey.garage.ui.util.fromUtcDatePickerMillis
import com.fearmikey.garage.ui.util.toDisplayDate
import com.fearmikey.garage.ui.util.toUtcDatePickerMillis
import java.io.File
import com.fearmikey.garage.ui.components.ScrollToTopOnInsert

@Composable
fun MaintenanceTimelineScreen(
    autoOpenAddSheet: Boolean = false,
    onAddSheetConsumed: () -> Unit = {},
    viewModel: MaintenanceTimelineViewModel = hiltViewModel(),
) {
    val allRecords by viewModel.records.collectAsStateWithLifecycle()
    val filteredRecords by viewModel.filteredRecords.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val latestMileage by viewModel.latestMileage.collectAsStateWithLifecycle()
    val unitSystem by viewModel.unitSystem.collectAsStateWithLifecycle()
    val currencySymbol by viewModel.currencySymbol.collectAsStateWithLifecycle()
    val vehicleType by viewModel.vehicleType.collectAsStateWithLifecycle()
    var showAddSheet by remember { mutableStateOf(value = false) }
    var showOdometerDialog by remember { mutableStateOf(value = false) }
    var editingRecord by remember { mutableStateOf<MaintenanceRecord?>(null) }

    LaunchedEffect(autoOpenAddSheet) {
        if (autoOpenAddSheet) {
            showAddSheet = true
            onAddSheetConsumed()
        }
    }

    MaintenanceTimelineContent(
        records = filteredRecords,
        totalRecordCount = allRecords.size,
        unitSystem = unitSystem,
        currencySymbol = currencySymbol,
        receiptFileProvider = viewModel::receiptFileFor,
        onAddClicked = { editingRecord = null; showAddSheet = true },
        onAddOdometerClicked = { showOdometerDialog = true },
        onEditRecord = { record -> editingRecord = record; showAddSheet = true },
        onDeleteRecord = viewModel::deleteRecord,
        filterBar = {
            TimelineFilterBar(
                filter = filter,
                shownCount = filteredRecords.size,
                totalCount = allRecords.size,
                onQueryChanged = viewModel::onQueryChanged,
                onCategoryToggled = viewModel::onCategoryToggled,
                onDateRangeSelected = viewModel::onDateRangeSelected,
                onReceiptsOnlyToggled = viewModel::onReceiptsOnlyToggled,
                onHideAutoEntriesToggled = viewModel::onHideAutoEntriesToggled,
                onClearFilters = viewModel::clearFilters,
                modifier = Modifier.padding(top = 4.dp),
            )
        },
        onClearFilters = viewModel::clearFilters,
    )

    if (showOdometerDialog) {
        AddOdometerUpdateDialog(
            onDismiss = { showOdometerDialog = false },
            onSave = { record ->
                viewModel.saveRecord(record)
                showOdometerDialog = false
            },
            latestMileage = latestMileage,
            unitSystem = unitSystem,
        )
    }

    if (showAddSheet) {
        AddEditMaintenanceRecordSheet(
            unitSystem = unitSystem,
            vehicleType = vehicleType,
            currencySymbol = currencySymbol,
            latestMileage = latestMileage,
            initial = editingRecord,
            receiptFileProvider = viewModel::receiptFileFor,
            onDismiss = { showAddSheet = false; editingRecord = null },
            onSave = { record, pickedFiles, removedAttachments ->
                viewModel.saveRecord(record, pickedFiles, removedAttachments)
                showAddSheet = false
                editingRecord = null
            },
        )
    }
}

@Composable
private fun MaintenanceTimelineContent(
    records: List<MaintenanceRecord>,
    unitSystem: UnitSystem,
    totalRecordCount: Int = records.size,
    currencySymbol: String = "$",
    receiptFileProvider: (String) -> File? = { null },
    onAddClicked: () -> Unit,
    onAddOdometerClicked: () -> Unit,
    onEditRecord: (MaintenanceRecord) -> Unit,
    onDeleteRecord: (MaintenanceRecord) -> Unit,
    filterBar: @Composable () -> Unit = {},
    onClearFilters: () -> Unit = {},
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End) {
                SmallFloatingActionButton(
                    onClick = onAddOdometerClicked,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Icon(Icons.Filled.Speed, contentDescription = stringResource(R.string.maint_cd_add_odometer))
                }
                FloatingActionButton(onClick = onAddClicked) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.maint_cd_add_record))
                }
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            if (totalRecordCount == 0) {
                EmptyState(message = stringResource(R.string.maint_empty))
            } else {
                filterBar()
            }
            if (totalRecordCount > 0 && records.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(R.string.maint_no_matches),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onClearFilters) { Text(stringResource(R.string.maint_clear_filters)) }
                }
            } else if (records.isNotEmpty()) {
                val listState = rememberLazyListState()
                ScrollToTopOnInsert(listState, records.firstOrNull()?.id)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.verticalScrollbar(listState),
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(records, key = { it.id }) { record ->
                        MaintenanceRecordRow(
                            record = record,
                            unitSystem = unitSystem,
                            currencySymbol = currencySymbol,
                            receiptFileProvider = receiptFileProvider,
                            onEdit = { onEditRecord(record) },
                            onDelete = { onDeleteRecord(record) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaintenanceRecordRow(
    record: MaintenanceRecord,
    unitSystem: UnitSystem,
    modifier: Modifier = Modifier,
    currencySymbol: String = "$",
    receiptFileProvider: (String) -> File? = { null },
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var showDeleteDialog by remember { mutableStateOf(value = false) }
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.maint_delete_title)) },
            text = { Text(stringResource(R.string.maint_delete_message)) },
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

    Card(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(record.category.label(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                // Descriptions auto-filled with a built-in task name were stored in English; show them translated.
                val title = if (record.description == ODOMETER_UPDATE_DESCRIPTION) {
                    stringResource(R.string.maint_odometer_update)
                } else {
                    formatTaskName(record.description).ifEmpty { record.description }
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${record.date.toDisplayDate()} · ${UnitConverter.formatDistance(record.mileage, unitSystem)} · %s%s".format(currencySymbol, "%.2f".format(record.cost)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (record.notes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    MaintenanceRecordNotes(notes = record.notes)
                }

                if (record.attachments.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    MaintenanceAttachmentChips(attachments = record.attachments, fileProvider = receiptFileProvider)
                }
            }
            Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.maint_cd_edit_record))
                }
                IconButton(onClick = { showDeleteDialog = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.maint_cd_delete_record))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddEditMaintenanceRecordSheet(
    onDismiss: () -> Unit,
    onSave: (record: MaintenanceRecord, pickedFiles: List<Uri>, removedAttachments: List<MaintenanceAttachment>) -> Unit,
    initial: MaintenanceRecord? = null,
    latestMileage: Double? = null,
    unitSystem: UnitSystem = UnitSystem.IMPERIAL,
    currencySymbol: String = "$",
    receiptFileProvider: (String) -> File? = { null },
    vehicleType: VehicleType = VehicleType.CAR,
    customTasksViewModel: CustomTasksViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val customTasks by customTasksViewModel.tasks.collectAsStateWithLifecycle()
    var showAddTaskDialog by remember { mutableStateOf(value = false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var mileage by remember {
        mutableStateOf(
            if ((initial != null) && (initial.id != 0L)) {
                if (initial.mileage > 0) {
                    UnitConverter.displayDistanceValue(initial.mileage, unitSystem).toString()
                } else ""
            } else {
                val defaultMileage = initial?.mileage?.takeIf { it > 0 } ?: latestMileage?.takeIf { it > 0 }
                defaultMileage?.let { UnitConverter.displayDistanceValue(it, unitSystem).toString() }.orEmpty()
            }
        )
    }
    var cost by remember { mutableStateOf(initial?.cost?.toString().orEmpty()) }
    var category by remember {
        // Records logged before a built-in task moved out of OTHER (e.g. air filters -> FILTERS)
        // are upgraded to the task's current category so its task picker/deferral options match.
        val legacyUpgrade = initial?.takeIf { it.category == MaintenanceCategory.OTHER }
            ?.taskName?.let(MaintenanceScheduleRules::categoryForTask)
        mutableStateOf(legacyUpgrade ?: initial?.category)
    }
    var categoryMenuExpanded by remember { mutableStateOf(value = false) }
    var taskName by remember { mutableStateOf(initial?.taskName) }
    var taskMenuExpanded by remember { mutableStateOf(value = false) }
    var date by remember { mutableLongStateOf(initial?.date ?: System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(value = false) }

    var isDeferred by remember { mutableStateOf(initial?.isDeferred == true) }
    var deferredMiles by remember {
        mutableStateOf(initial?.deferredMiles?.let { UnitConverter.displayDistanceValue(it, unitSystem).toString() }.orEmpty())
    }
    var deferredMonths by remember { mutableStateOf(initial?.deferredMonths?.toString().orEmpty()) }

    var keptAttachments by remember { mutableStateOf(initial?.attachments.orEmpty()) }
    var removedAttachments by remember { mutableStateOf(emptyList<MaintenanceAttachment>()) }
    var pickedFiles by remember { mutableStateOf(emptyList<Uri>()) }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) pickedFiles = (pickedFiles + uris).distinct()
    }

    // The known task names for the selected category, e.g. "Brake fluid flush" vs.
    // "Coolant flush" both under Fluids. Picking one of these (rather than "Other / custom")
    // is what lets MaintenanceScheduleEngine track each task's due date independently instead
    // of conflating every task in the same category.
    // Built-in tasks first, then the user's custom tasks for the category (issue #75).
    val taskOptions = remember(category, vehicleType, customTasks, initial?.taskName) {
        CustomTaskNames.options(category, vehicleType, customTasks, current = initial?.taskName).map { it.name }
    }
    // Display names for the options (task names are stored in English, see formatTaskName).
    val localContext = LocalContext.current
    val localizedTaskOptions = remember(taskOptions, localContext) {
        taskOptions.associateWith { localContext.localizedTaskName(it) }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.toUtcDatePickerMillis(),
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
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    val currentCategory = category
    if (showAddTaskDialog && currentCategory != null) {
        AddCustomTaskDialog(
            categoryLabel = currentCategory.label(),
            onDismiss = { showAddTaskDialog = false },
            onConfirm = { typed ->
                customTasksViewModel.add(currentCategory, typed)?.let { name ->
                    val previous = taskName
                    taskName = name
                    isDeferred = false // custom tasks are never deferrable
                    // Fill the description like picking a built-in task does, unless the user typed their own.
                    val known = description.isBlank() || description.equals(previous, ignoreCase = true) ||
                        taskOptions.any { it.equals(description, ignoreCase = true) || localizedTaskOptions[it].equals(description, ignoreCase = true) }
                    if (known) description = name
                }
                showAddTaskDialog = false
            },
        )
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
            Text(stringResource(R.string.maint_add_title), style = MaterialTheme.typography.titleLarge)

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = date.toDisplayDate(),
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text(stringResource(R.string.maint_date)) },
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
                        .clickable { showDatePicker = true },
                )
            }

            ExposedDropdownMenuBox(
                expanded = categoryMenuExpanded,
                onExpandedChange = { categoryMenuExpanded = it },
            ) {
                OutlinedTextField(
                    value = category?.label() ?: "",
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
                                taskName = null
                                categoryMenuExpanded = false
                            },
                        )
                    }
                }
            }

            // Shown for every category, so a custom task can be added even where no built-in task exists.
            if (category != null) {
                ExposedDropdownMenuBox(
                    expanded = taskMenuExpanded,
                    onExpandedChange = { taskMenuExpanded = it },
                ) {
                    OutlinedTextField(
                        value = taskName?.let { formatTaskName(it) } ?: stringResource(R.string.maint_task_other),
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text(stringResource(R.string.maint_specific_task)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = taskMenuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .focusProperties { canFocus = false },
                    )
                    ExposedDropdownMenu(
                        expanded = taskMenuExpanded,
                        onDismissRequest = { taskMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.maint_task_other)) },
                            onClick = {
                                taskName = null
                                taskMenuExpanded = false
                            },
                        )
                        taskOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(formatTaskName(option)) },
                                onClick = {
                                    taskName = option
                                    val isOptionDeferrable = MaintenanceScheduleRules.rules.any { it.category == category && it.taskName == option && it.isDeferrable }
                                    if (!isOptionDeferrable) {
                                        isDeferred = false
                                    }
                                    
                                    // Only auto-update the description if it's blank or currently matches another known task (or its deferred variant)
                                    val isKnownDescription = description.isBlank() || taskOptions.any { 
                                        it.equals(description, ignoreCase = true) || 
                                        localizedTaskOptions[it].equals(description, ignoreCase = true) || 
                                        it.replace("replacement", "inspection", ignoreCase = true)
                                          .replace("replace", "inspect", ignoreCase = true)
                                          .equals(description, ignoreCase = true)
                                    }
                                    
                                    if (isKnownDescription) {
                                        description = localizedTaskOptions[option] ?: option
                                        if (isDeferred && isOptionDeferrable) {
                                            description = description.replace("replacement", "inspection", ignoreCase = true)
                                                .replace("replace", "inspect", ignoreCase = true)
                                        }
                                    }
                                    taskMenuExpanded = false
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.maint_task_add_custom)) },
                            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                            onClick = {
                                taskMenuExpanded = false
                                showAddTaskDialog = true
                            },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.maint_description)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            MaintenanceNotesField(value = notes, onValueChange = { notes = it })
            OutlinedTextField(
                value = mileage,
                onValueChange = { mileage = sanitizeMileageInput(it) },
                label = { Text(stringResource(R.string.maint_mileage_unit, unitSystem.distanceUnit)) },
                singleLine = true,
                visualTransformation = ThousandsSeparatorVisualTransformation(),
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
                value = cost,
                onValueChange = { cost = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                label = { Text(stringResource(R.string.maint_cost_unit, currencySymbol)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { focusManager.clearFocus() },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            val isDeferrable = remember(category, taskName) {
                MaintenanceScheduleRules.rules.any { it.category == category && it.taskName == taskName && it.isDeferrable }
            }

            if (isDeferrable) {
                val toggleDeferred: (Boolean) -> Unit = { deferred ->
                    isDeferred = deferred
                    if (deferred) {
                        description = description.replace("replacement", "inspection", ignoreCase = true)
                            .replace("replace", "inspect", ignoreCase = true)
                    } else {
                        description = description.replace("inspection", "replacement", ignoreCase = true)
                            .replace("inspect", "replace", ignoreCase = true)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { toggleDeferred(!isDeferred) }
                        .padding(vertical = 4.dp),
                ) {
                    Checkbox(
                        checked = isDeferred,
                        onCheckedChange = toggleDeferred
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.maint_inspected_only))
                }

                if (isDeferred) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = deferredMiles,
                            onValueChange = { deferredMiles = sanitizeMileageInput(it) },
                            label = { Text(stringResource(R.string.maint_remind_in_distance, unitSystem.distanceUnit)) },
                            isError = deferredMiles.isBlank(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = deferredMonths,
                            onValueChange = { deferredMonths = sanitizeMileageInput(it) },
                            label = { Text(stringResource(R.string.maint_remind_in_months)) },
                            isError = deferredMonths.isBlank(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Receipts / invoices / other attachments
            MaintenanceAttachmentsEditor(
                kept = keptAttachments,
                picked = pickedFiles,
                fileProvider = receiptFileProvider,
                onPickFiles = { documentPickerLauncher.launch(ATTACHMENT_PICKER_TYPES) },
                onRemoveKept = { attachment ->
                    keptAttachments = keptAttachments - attachment
                    removedAttachments = removedAttachments + attachment
                },
                onRemovePicked = { uri -> pickedFiles = pickedFiles - uri },
            )

            val canSave = category != null && description.isNotBlank() && (!isDeferred || (deferredMiles.parseToIntOrNull() != null && deferredMonths.parseToIntOrNull() != null))

            Button(
                onClick = {
                    val inputMileage = mileage.parseToIntOrNull() ?: 0
                    val canonicalMileage = UnitConverter.canonicalMilesFromInput(inputMileage, unitSystem)
                    onSave(
                        MaintenanceRecord(
                            id = initial?.id ?: 0,
                            vehicleId = initial?.vehicleId ?: 0,
                            date = date,
                            mileage = canonicalMileage,
                            description = description,
                            cost = cost.parseToDoubleOrNull() ?: 0.0,
                            category = category!!,
                            taskName = taskName,
                            notes = notes.trimEnd(),
                            attachments = keptAttachments,
                            isDeferred = isDeferred,
                            deferredMiles = deferredMiles.parseToIntOrNull()?.let { UnitConverter.canonicalMilesFromInput(it, unitSystem) },
                            deferredMonths = deferredMonths.parseToIntOrNull(),
                            lubeLoggerId = initial?.lubeLoggerId,
                            lubeLoggerSyncHash = initial?.lubeLoggerSyncHash,
                            lubeLoggerRecordType = initial?.lubeLoggerRecordType,
                            lubeLoggerFileLocations = initial?.lubeLoggerFileLocations.orEmpty(),
                        ),
                        pickedFiles,
                        removedAttachments,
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

internal fun openReceiptFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val extension = file.extension.lowercase()
        val mimeType = when {
            extension == "pdf" -> "application/pdf"
            extension in MaintenanceAttachment.IMAGE_EXTENSIONS -> "image/*"
            // Any other file type LubeLogger can hold (documents, spreadsheets...).
            else -> android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "*/*"
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.maint_open_receipt)))
    } catch (_: Exception) {
        Toast.makeText(context, context.getString(R.string.maint_open_file_failed), Toast.LENGTH_SHORT).show()
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun MaintenanceTimelineScreenPreview() {
    GarageTheme {
        MaintenanceTimelineContent(
            records = SampleData.tacomaMaintenanceRecords,
            unitSystem = UnitSystem.IMPERIAL,
            onAddClicked = {},
            onAddOdometerClicked = {},
            onEditRecord = {},
            onDeleteRecord = {},
        )
    }
}

/**
 * Lightweight dialog for logging a mileage-only reading on the timeline. Saved as a $0
 * [MaintenanceRecord] (category OTHER, no taskName) so it feeds latestMileage without
 * fulfilling any scheduled maintenance rule.
 */
@Composable
internal fun AddOdometerUpdateDialog(
    onDismiss: () -> Unit,
    onSave: (record: MaintenanceRecord) -> Unit,
    latestMileage: Double? = null,
    unitSystem: UnitSystem = UnitSystem.IMPERIAL,
) {
    var mileage by remember {
        mutableStateOf(latestMileage?.takeIf { it > 0 }?.let { UnitConverter.displayDistanceValue(it, unitSystem).toString() }.orEmpty())
    }
    var date by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(value = false) }
    val focusManager = LocalFocusManager.current

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = date.toUtcDatePickerMillis())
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
                ) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        ) { DatePicker(state = datePickerState) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.maint_odometer_update)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = date.toDisplayDate(),
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text(stringResource(R.string.maint_date)) },
                        trailingIcon = {
                            IconButton(onClick = { showDatePicker = true }) {
                                Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.doc_select_date))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().focusProperties { canFocus = false },
                    )
                    Box(modifier = Modifier.matchParentSize().clickable { showDatePicker = true })
                }
                
                OutlinedTextField(
                    value = mileage,
                    onValueChange = { mileage = sanitizeMileageInput(it) },
                    label = { Text(stringResource(R.string.maint_mileage_unit, unitSystem.distanceUnit)) },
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
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedDistance = mileage.parseToIntOrNull() ?: 0
                    val baseMileage = UnitConverter.canonicalMilesFromInput(parsedDistance, unitSystem)
                    val record = MaintenanceRecord(
                        vehicleId = 0L, // will be replaced in viewModel
                        date = date,
                        mileage = baseMileage,
                        description = ODOMETER_UPDATE_DESCRIPTION,
                        cost = 0.0,
                        category = MaintenanceCategory.OTHER,
                    )
                    onSave(record)
                },
                enabled = mileage.isNotBlank()
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}
