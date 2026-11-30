package com.fearmikey.garage.ui.vehicle

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedCard
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import com.fearmikey.garage.ui.components.BrandEmblem
import com.fearmikey.garage.ui.components.verticalScrollbar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import com.fearmikey.garage.ui.util.fromUtcDatePickerMillis
import com.fearmikey.garage.ui.util.toDisplayDate
import com.fearmikey.garage.ui.util.toUtcDatePickerMillis
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.fearmikey.garage.config.FlavorConfig
import com.fearmikey.garage.data.local.entity.Drivetrain
import com.fearmikey.garage.data.local.entity.VehicleType
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.res.stringResource
import com.fearmikey.garage.R
import com.fearmikey.garage.ui.theme.GarageTheme
import com.fearmikey.garage.ui.util.label
import com.fearmikey.garage.ui.vehicle.scan.CustomScannerActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditVehicleScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    viewModel: AddEditVehicleViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            viewModel.onVinScanned(result.contents)
        }
    }

    LaunchedEffect(uiState.saveComplete, uiState.deleteComplete) {
        if (uiState.saveComplete || uiState.deleteComplete) onDone()
    }

    var showUnsavedChangesDialog by remember { mutableStateOf(false) }
    val scanPrompt = stringResource(R.string.scan_vin_prompt)

    val handleBack = {
        if (viewModel.hasUnsavedChanges()) {
            showUnsavedChangesDialog = true
        } else {
            onBack()
        }
    }

    androidx.activity.compose.BackHandler(onBack = handleBack)

    if (showUnsavedChangesDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedChangesDialog = false },
            title = { Text(stringResource(R.string.common_unsaved_title)) },
            text = { Text(stringResource(R.string.common_unsaved_message)) },
            confirmButton = {
                Row {
                    TextButton(
                        onClick = {
                            showUnsavedChangesDialog = false
                            onBack()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(R.string.common_discard))
                    }
                    Button(
                        onClick = {
                            showUnsavedChangesDialog = false
                            viewModel.onSave()
                        },
                    ) {
                        Text(stringResource(R.string.common_save))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnsavedChangesDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    AddEditVehicleContent(
        uiState = uiState,
        onBack = handleBack,
        onVinChanged = viewModel::onVinChanged,
        onDecodeVinClicked = viewModel::onDecodeVinClicked,
        onScanVinClicked = {
            scanLauncher.launch(
                ScanOptions().apply {
                    setPrompt(scanPrompt)
                    setBeepEnabled(false)
                    setOrientationLocked(false)
                    captureActivity = CustomScannerActivity::class.java
                },
            )
        },
        onYearChanged = viewModel::onYearChanged,
        onMakeChanged = viewModel::onMakeChanged,
        onModelChanged = viewModel::onModelChanged,
        onTrimChanged = viewModel::onTrimChanged,
        onVehicleTypeChanged = viewModel::onVehicleTypeChanged,
        onDrivetrainChanged = viewModel::onDrivetrainChanged,
        onFuelTypeChanged = viewModel::onFuelTypeChanged,
        onPurchasedNewChanged = viewModel::onPurchasedNewChanged,
        onPurchasePriceChanged = viewModel::onPurchasePriceChanged,
        onPurchaseDateChanged = viewModel::onPurchaseDateChanged,
        onInitialMileageChanged = viewModel::onInitialMileageChanged,
        onThemeColorChanged = viewModel::onThemeColorChanged,
        onImagesPicked = viewModel::onImagesPicked,
        onReplaceImagePicked = viewModel::onReplaceImagePicked,
        onRemovePhoto = viewModel::onRemovePhoto,
        onImageOffsetYChanged = viewModel::onImageOffsetYChanged,
        onSave = viewModel::onSave,
        onDelete = viewModel::onDeleteVehicle,
    )
}

/** The cover photo never takes more than this share of the window height. */
private const val MAX_COVER_WINDOW_FRACTION = 0.4f

/** Full width at 21:9, cropped to [maxHeight] when that would be taller. */
private fun Modifier.coverPhotoSize(maxHeight: Dp): Modifier = fillMaxWidth().layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = minOf((width * 9f / 21f).toInt(), maxHeight.roundToPx())
        .coerceIn(constraints.minHeight, constraints.maxHeight)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEditVehicleContent(
    uiState: AddEditVehicleUiState,
    onBack: () -> Unit,
    onVinChanged: (String) -> Unit,
    onDecodeVinClicked: () -> Unit,
    onScanVinClicked: () -> Unit = {},
    onYearChanged: (String) -> Unit,
    onMakeChanged: (String) -> Unit,
    onModelChanged: (String) -> Unit,
    onTrimChanged: (String) -> Unit,
    onVehicleTypeChanged: (VehicleType) -> Unit = {},
    onDrivetrainChanged: (Drivetrain) -> Unit = {},
    onFuelTypeChanged: (String) -> Unit = {},
    onPurchasedNewChanged: (Boolean) -> Unit = {},
    onPurchasePriceChanged: (String) -> Unit = {},
    onPurchaseDateChanged: (Long?) -> Unit = {},
    onInitialMileageChanged: (String) -> Unit = {},
    onThemeColorChanged: (Int?) -> Unit = {},
    onImagesPicked: (List<Uri>) -> Unit = {},
    onReplaceImagePicked: (Int, Uri) -> Unit = { _, _ -> },
    onRemovePhoto: (Int) -> Unit = {},
    onImageOffsetYChanged: (Int, Float) -> Unit = { _, _ -> },
    onSave: () -> Unit,
    onDelete: () -> Unit = {},
) {
    val multiplePhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 3),
    ) { uris ->
        if (uris.isNotEmpty()) onImagesPicked(uris)
    }

    var replacingIndex by remember { mutableStateOf<Int?>(null) }
    val singlePhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val index = replacingIndex
        if ((uri != null) && (index != null)) {
            onReplaceImagePicked(index, uri)
        }
        replacingIndex = null
    }

    var showDeleteDialog by remember { mutableStateOf(value = false) }
    var photoIndexToDelete by remember { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (uiState.isEditing) R.string.vehicle_edit_title else R.string.vehicle_add_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (uiState.isEditing) {
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.vehicle_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val scrollState = rememberScrollState()
        // On short, wide windows (landscape phones, car head units) a full-width 21:9 cover would
        // fill the whole viewport, and dragging on a photo repositions it instead of scrolling.
        val maxCoverHeight = with(LocalDensity.current) {
            (LocalWindowInfo.current.containerSize.height * MAX_COVER_WINDOW_FRACTION).toDp()
        }
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .verticalScrollbar(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (uiState.photos.isNotEmpty()) {
                Column {
                    val pagerState = rememberPagerState { uiState.photos.size }
                    val currentPage = pagerState.currentPage.coerceIn(0, (uiState.photos.size - 1).coerceAtLeast(0))
                    val currentPhoto = uiState.photos.getOrNull(currentPage)
                    val currentPhotos by rememberUpdatedState(uiState.photos)

                    Box(
                        modifier = Modifier
                            .coverPhotoSize(maxCoverHeight)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .pointerInput(currentPage) {
                                var currentDragOffset = 0f
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        currentDragOffset = currentPhotos.getOrNull(currentPage)?.offsetY ?: 0f
                                    },
                                    onVerticalDrag = { _, dragAmount ->
                                        if (currentPage in currentPhotos.indices) {
                                            currentDragOffset += (dragAmount * 0.008f)
                                            onImageOffsetYChanged(currentPage, currentDragOffset.coerceIn(-1f, 1f))
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val photoItem = uiState.photos[page]
                            if (photoItem.file?.exists() == true) {
                                AsyncImage(
                                    model = photoItem.file,
                                    contentDescription = stringResource(R.string.vehicle_photo_cd, page + 1),
                                    contentScale = ContentScale.Crop,
                                    alignment = BiasAlignment(0f, photoItem.offsetY),
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        if (uiState.photos.size > 1) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 8.dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f),
                                        shape = CircleShape,
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                repeat(uiState.photos.size) { iteration ->
                                    val color = if (pagerState.currentPage == iteration) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(color, shape = CircleShape),
                                    )
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (uiState.photos.size > 1) {
                                    stringResource(R.string.vehicle_photo_position_multi, currentPage + 1, uiState.photos.size)
                                } else {
                                    stringResource(R.string.vehicle_photo_position_single)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (uiState.photos.size < 3) {
                                    IconButton(
                                        onClick = {
                                            multiplePhotoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                            )
                                        },
                                    ) {
                                        Icon(
                                            Icons.Filled.AddAPhoto,
                                            contentDescription = stringResource(R.string.vehicle_add_photo),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        replacingIndex = currentPage
                                        singlePhotoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                ) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = stringResource(R.string.vehicle_change_photo),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { photoIndexToDelete = currentPage },
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = stringResource(R.string.vehicle_remove_photo),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                        currentPhoto?.let { photo ->
                            Slider(
                                value = photo.offsetY,
                                onValueChange = { offsetY -> onImageOffsetYChanged(currentPage, offsetY) },
                                valueRange = -1f..1f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .coverPhotoSize(maxCoverHeight)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable {
                            multiplePhotoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.AddAPhoto, contentDescription = null, modifier = Modifier.size(32.dp))
                        Text(stringResource(R.string.vehicle_add_photos), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            var showColorPicker by remember { mutableStateOf(false) }

            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showColorPicker = true },
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val activeColor = uiState.themeColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(activeColor, CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.vehicle_theme_color),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (uiState.themeColor != null) {
                                stringResource(if (uiState.photos.isNotEmpty()) R.string.vehicle_color_extracted else R.string.vehicle_color_custom)
                            } else {
                                stringResource(R.string.vehicle_color_default)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { showColorPicker = true }) {
                        Text(stringResource(R.string.vehicle_color_customize))
                    }
                }
            }

            if (showColorPicker) {
                VehicleColorPickerDialog(
                    currentColor = uiState.themeColor,
                    onColorSelected = {
                        onThemeColorChanged(it)
                        showColorPicker = false
                    },
                    onDismissRequest = { showColorPicker = false },
                )
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                VehicleType.entries.forEachIndexed { index, type ->
                    SegmentedButton(
                        selected = uiState.vehicleType == type,
                        onClick = { onVehicleTypeChanged(type) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = VehicleType.entries.size),
                        icon = {
                            SegmentedButtonDefaults.Icon(active = uiState.vehicleType == type) {
                                Icon(
                                    imageVector = if (type == VehicleType.MOTORCYCLE) {
                                        Icons.Outlined.TwoWheeler
                                    } else {
                                        Icons.Outlined.DirectionsCar
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
                                )
                            }
                        },
                    ) {
                        Text(type.label())
                    }
                }
            }

            OutlinedTextField(
                value = uiState.vin,
                onValueChange = onVinChanged,
                label = { Text(stringResource(R.string.obd_vin)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                ),
                leadingIcon = {
                    if (FlavorConfig.isVinScannerSupported) {
                        IconButton(onClick = onScanVinClicked) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = stringResource(R.string.cd_scan_vin))
                        }
                    }
                },
                trailingIcon = {
                    if (uiState.isDecodingVin) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    } else {
                        TextButton(onClick = onDecodeVinClicked, enabled = uiState.vin.isNotBlank()) {
                            Text(stringResource(R.string.vehicle_decode))
                        }
                    }
                },
                supportingText = when {
                    uiState.vinDecodeError != null -> {
                        { Text(uiState.vinDecodeError, color = MaterialTheme.colorScheme.error) }
                    }
                    uiState.vinDecodeWarning != null -> {
                        { Text(uiState.vinDecodeWarning) }
                    }
                    else -> null
                },
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = uiState.year,
                onValueChange = onYearChanged,
                label = { Text(stringResource(R.string.vehicle_year)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = uiState.make,
                onValueChange = onMakeChanged,
                label = { Text(stringResource(R.string.vehicle_make)) },
                singleLine = true,
                trailingIcon = if (uiState.make.isNotBlank()) {
                    {
                        BrandEmblem(
                            make = uiState.make,
                            vehicleType = uiState.vehicleType,
                            size = 24.dp,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                } else null,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = uiState.model,
                onValueChange = onModelChanged,
                label = { Text(stringResource(R.string.vehicle_model)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = uiState.trim,
                onValueChange = onTrimChanged,
                label = { Text(stringResource(R.string.vehicle_trim)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            var drivetrainMenuExpanded by remember { mutableStateOf(value = false) }
            // FWD/RWD/AWD/4WD layouts only make sense for cars and trucks.
            if (uiState.vehicleType == VehicleType.CAR) ExposedDropdownMenuBox(
                expanded = drivetrainMenuExpanded,
                onExpandedChange = { drivetrainMenuExpanded = it },
            ) {
                OutlinedTextField(
                    value = uiState.drivetrain.label(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.vehicle_drivetrain)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = drivetrainMenuExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(
                    expanded = drivetrainMenuExpanded,
                    onDismissRequest = { drivetrainMenuExpanded = false },
                ) {
                    Drivetrain.entries.forEach { entry ->
                        DropdownMenuItem(
                            text = { Text(entry.label()) },
                            onClick = {
                                onDrivetrainChanged(entry)
                                drivetrainMenuExpanded = false
                            },
                        )
                    }
                }
            }

            var fuelTypeMenuExpanded by remember { mutableStateOf(false) }
            val fuelTypeOptions = remember {
                listOf(
                    "Gasoline",
                    "Diesel",
                    "Electric",
                    "Hybrid",
                    "Plug-in Hybrid (PHEV)",
                    "Flex Fuel (E85)",
                    "Compressed Natural Gas (CNG)",
                    "Liquefied Petroleum Gas (LPG)",
                    "Hydrogen",
                )
            }
            ExposedDropdownMenuBox(
                expanded = fuelTypeMenuExpanded,
                onExpandedChange = { fuelTypeMenuExpanded = it },
            ) {
                OutlinedTextField(
                    value = uiState.fuelType,
                    onValueChange = onFuelTypeChanged,
                    label = { Text(stringResource(R.string.specs_fuel_type)) },
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = fuelTypeMenuExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                )
                ExposedDropdownMenu(
                    expanded = fuelTypeMenuExpanded,
                    onDismissRequest = { fuelTypeMenuExpanded = false },
                ) {
                    fuelTypeOptions.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = {
                                onFuelTypeChanged(option)
                                fuelTypeMenuExpanded = false
                            },
                        )
                    }
                }
            }
            
            var conditionMenuExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = conditionMenuExpanded,
                onExpandedChange = { conditionMenuExpanded = it },
            ) {
                OutlinedTextField(
                    value = stringResource(if (uiState.purchasedNew) R.string.vehicle_condition_new else R.string.vehicle_condition_used),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.vehicle_purchased_condition)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = conditionMenuExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(
                    expanded = conditionMenuExpanded,
                    onDismissRequest = { conditionMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.vehicle_condition_new)) },
                        onClick = {
                            onPurchasedNewChanged(true)
                            conditionMenuExpanded = false
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.vehicle_condition_used)) },
                        onClick = {
                            onPurchasedNewChanged(false)
                            conditionMenuExpanded = false
                        },
                    )
                }
            }

            OutlinedTextField(
                value = uiState.purchasePrice,
                onValueChange = onPurchasePriceChanged,
                label = { Text(stringResource(R.string.vehicle_purchase_price)) },
                prefix = { Text(uiState.currencySymbol) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            var showPurchaseDatePicker by remember { mutableStateOf(false) }

            OutlinedTextField(
                value = uiState.purchaseDate?.toDisplayDate().orEmpty(),
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.vehicle_purchase_date)) },
                placeholder = { Text(stringResource(R.string.doc_select_date)) },
                trailingIcon = {
                    IconButton(onClick = { showPurchaseDatePicker = true }) {
                        Icon(Icons.Default.CalendarToday, contentDescription = stringResource(R.string.vehicle_select_purchase_date))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showPurchaseDatePicker = true },
            )

            if (showPurchaseDatePicker) {
                val datePickerState = rememberDatePickerState(
                    initialSelectedDateMillis = uiState.purchaseDate?.toUtcDatePickerMillis(),
                )
                DatePickerDialog(
                    onDismissRequest = { showPurchaseDatePicker = false },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                datePickerState.selectedDateMillis?.let { utcMillis ->
                                    onPurchaseDateChanged(utcMillis.fromUtcDatePickerMillis())
                                }
                                showPurchaseDatePicker = false
                            },
                        ) {
                            Text(stringResource(R.string.common_ok))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showPurchaseDatePicker = false }) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    },
                ) {
                    DatePicker(state = datePickerState)
                }
            }

            val initialLabel = stringResource(
                if (uiState.unitSystem == com.fearmikey.garage.ui.util.UnitSystem.METRIC) R.string.vehicle_initial_odometer_km else R.string.vehicle_initial_mileage_mi,
            )
            OutlinedTextField(
                value = uiState.initialMileage,
                onValueChange = onInitialMileageChanged,
                label = { Text(initialLabel) },
                singleLine = true,
                visualTransformation = com.fearmikey.garage.ui.util.ThousandsSeparatorVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = onSave,
                enabled = !uiState.isSaving && uiState.make.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(if (uiState.isSaving) R.string.common_saving else R.string.common_save))
            }

            if (uiState.isEditing) {
                OutlinedButton(
                    onClick = { showDeleteDialog = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(stringResource(R.string.vehicle_delete))
                }
            }
        }
    }

    if (showDeleteDialog) {
        val vehicleTitle = listOfNotNull(uiState.year.ifBlank { null }, uiState.make.ifBlank { null }, uiState.model.ifBlank { null })
            .joinToString(" ").ifBlank { stringResource(R.string.vehicle_this_vehicle) }
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.vehicle_delete_title)) },
            text = { Text(stringResource(R.string.vehicle_delete_message, vehicleTitle)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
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

    photoIndexToDelete?.let { index ->
        AlertDialog(
            onDismissRequest = { photoIndexToDelete = null },
            title = { Text(stringResource(R.string.photo_delete_title)) },
            text = { Text(stringResource(R.string.photo_delete_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        onRemovePhoto(index)
                        photoIndexToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { photoIndexToDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun VehicleColorPickerDialog(
    currentColor: Int?,
    onColorSelected: (Int?) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val presetColors = listOf(
        R.string.color_racing_red to 0xFFD32F2F.toInt(),
        R.string.color_sunset_orange to 0xFFE65100.toInt(),
        R.string.color_speed_yellow to 0xFFF9A825.toInt(),
        R.string.color_british_racing_green to 0xFF2E7D32.toInt(),
        R.string.color_electric_cyan to 0xFF00838F.toInt(),
        R.string.color_daytona_blue to 0xFF1976D2.toInt(),
        R.string.color_midnight_navy to 0xFF0D47A1.toInt(),
        R.string.color_midnight_purple to 0xFF7B1FA2.toInt(),
        R.string.color_silver_slate to 0xFF607D8B.toInt(),
        R.string.color_charcoal_graphite to 0xFF37474F.toInt(),
        R.string.color_bronze_brown to 0xFF6D4C41.toInt(),
        R.string.color_pure_black to 0xFF212121.toInt(),
    )

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.vehicle_color_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.vehicle_color_dialog_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                presetColors.chunked(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        row.forEach { (nameRes, colorInt) ->
                            val isSelected = currentColor == colorInt
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(colorInt))
                                    .clickable { onColorSelected(colorInt) }
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.5f),
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSelected) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = stringResource(nameRes),
                                        tint = if ((0.299f * Color(colorInt).red + 0.587f * Color(colorInt).green + 0.114f * Color(colorInt).blue) > 0.5f) Color.Black else Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onColorSelected(null) },
            ) {
                Text(stringResource(R.string.vehicle_color_reset))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun AddEditVehicleScreenPreview() {
    GarageTheme {
        AddEditVehicleContent(
            uiState = AddEditVehicleUiState(
                vin = "3TYCZ5AN0PT000001",
                year = "2023",
                make = "Toyota",
                model = "Tacoma",
                trim = "TRD Off-Road",
                isEditing = true,
            ),
            onBack = {},
            onVinChanged = {},
            onDecodeVinClicked = {},
            onYearChanged = {},
            onMakeChanged = {},
            onModelChanged = {},
            onTrimChanged = {},
            onSave = {},
        ) {}
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun AddEditMotorcyclePreview() {
    GarageTheme {
        AddEditVehicleContent(
            uiState = AddEditVehicleUiState(
                vehicleType = VehicleType.MOTORCYCLE,
                year = "2022",
                make = "Honda",
                model = "CB650R",
            ),
            onBack = {},
            onVinChanged = {},
            onDecodeVinClicked = {},
            onYearChanged = {},
            onMakeChanged = {},
            onModelChanged = {},
            onTrimChanged = {},
            onSave = {},
        )
    }
}
