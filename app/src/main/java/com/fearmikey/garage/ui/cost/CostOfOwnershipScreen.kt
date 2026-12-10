package com.fearmikey.garage.ui.cost

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import com.fearmikey.garage.ui.components.verticalScrollbar
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AirlineSeatReclineNormal
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.fearmikey.garage.ui.util.label
import com.fearmikey.garage.R
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.ModificationCategory
import com.fearmikey.garage.ui.components.EmptyState
import com.fearmikey.garage.ui.components.SectionHeader
import com.fearmikey.garage.ui.theme.GarageTheme
import com.fearmikey.garage.ui.vehicle.icon
import com.fearmikey.garage.ui.util.UnitConverter
import com.fearmikey.garage.ui.util.UnitSystem
import com.fearmikey.garage.ui.util.toDisplayDate

@Composable
fun CostOfOwnershipScreen(
    viewModel: CostOfOwnershipViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    CostOfOwnershipContent(
        uiState = uiState,
        onTimeFilterSelected = viewModel::setTimeFilter,
        onIncludeModsToggled = viewModel::toggleIncludeMods,
        onIncludePurchaseToggled = viewModel::toggleIncludePurchase,
    )
}

@Composable
private fun CostOfOwnershipContent(
    uiState: CostOfOwnershipUiState,
    onTimeFilterSelected: (TimeFilter) -> Unit,
    onIncludeModsToggled: (Boolean) -> Unit,
    onIncludePurchaseToggled: (Boolean) -> Unit = {},
) {
    if (uiState.categories.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TimeFilterRow(
                selectedFilter = uiState.selectedTimeFilter,
                onFilterSelected = onTimeFilterSelected,
            )
            EmptyState(
                message = stringResource(R.string.cost_empty_message),
                icon = Icons.Outlined.Calculate,
            )
        }
    } else {
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(listState),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TotalCostCard(
                    uiState = uiState,
                    onIncludeModsToggled = onIncludeModsToggled,
                    onIncludePurchaseToggled = onIncludePurchaseToggled,
                )
            }

            item {
                TimeFilterRow(
                    selectedFilter = uiState.selectedTimeFilter,
                    onFilterSelected = onTimeFilterSelected,
                )
            }

            item {
                SectionHeader(title = stringResource(R.string.cost_category_breakdown))
            }

            items(uiState.categories, key = { it.key }) { category ->
                CategoryCostCard(
                    category = category,
                    unitSystem = uiState.unitSystem,
                    currencySymbol = uiState.currencySymbol,
                )
            }
        }
    }
}

@Composable
private fun TotalCostCard(
    uiState: CostOfOwnershipUiState,
    onIncludeModsToggled: (Boolean) -> Unit,
    onIncludePurchaseToggled: (Boolean) -> Unit,
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.cost_total_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "%s%.2f".format(uiState.currencySymbol, uiState.totalCost),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Column(
                    horizontalAlignment = Alignment.Start,
                ) {
                    // Only offered once a purchase price has been entered in Documents.
                    if (uiState.purchasePrice != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onIncludePurchaseToggled(!uiState.includePurchaseInCost) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Checkbox(
                                checked = uiState.includePurchaseInCost,
                                onCheckedChange = null,
                            )
                            Text(
                                text = stringResource(R.string.cost_include_purchase),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onIncludeModsToggled(!uiState.includeModsInCost) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Checkbox(
                            checked = uiState.includeModsInCost,
                            onCheckedChange = null,
                        )
                        Text(
                            text = stringResource(R.string.cost_include_mods),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (uiState.purchasePrice != null && uiState.includePurchaseInCost && !uiState.purchaseCounted) {
                Text(
                    text = stringResource(R.string.cost_purchase_not_counted_in_period),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CostSubStat(
                    title = stringResource(if (uiState.includeModsInCost) R.string.cost_maintenance else R.string.cost_maintenance_repairs),
                    amount = uiState.maintenanceCost,
                    countText = pluralStringResource(R.plurals.cost_records, uiState.maintenanceRecordCount, uiState.maintenanceRecordCount),
                    icon = Icons.Default.Handyman,
                    currencySymbol = uiState.currencySymbol,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )

                CostSubStat(
                    title = stringResource(R.string.cost_fuel_spent),
                    amount = uiState.fuelCost,
                    countText = pluralStringResource(R.plurals.cost_fillups, uiState.fuelRecordCount, uiState.fuelRecordCount),
                    icon = Icons.Default.LocalGasStation,
                    currencySymbol = uiState.currencySymbol,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )

                if (uiState.includeModsInCost) {
                    CostSubStat(
                        title = stringResource(R.string.tab_mods),
                        amount = uiState.modCost,
                        countText = pluralStringResource(R.plurals.mods_count, uiState.modRecordCount, uiState.modRecordCount),
                        icon = Icons.Default.Build,
                        currencySymbol = uiState.currencySymbol,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }

            if (uiState.recurringPaymentCount > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                CostSubStat(
                    title = stringResource(R.string.recurring_costs_title),
                    amount = uiState.recurringCost,
                    countText = pluralStringResource(R.plurals.cost_payments, uiState.recurringPaymentCount, uiState.recurringPaymentCount),
                    icon = Icons.Default.EventRepeat,
                    currencySymbol = uiState.currencySymbol,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CostSubStat(
    title: String,
    amount: Double,
    countText: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    currencySymbol: String = "$",
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "%s%.2f".format(currencySymbol, amount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = countText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TimeFilterRow(
    selectedFilter: TimeFilter,
    onFilterSelected: (TimeFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TimeFilter.entries.forEach { filter ->
            val filterName = when (filter) {
                TimeFilter.ALL_TIME -> stringResource(R.string.time_filter_all_time)
                TimeFilter.THIS_YEAR -> stringResource(R.string.time_filter_this_year)
                TimeFilter.LAST_YEAR -> stringResource(R.string.time_filter_last_year)
                TimeFilter.PAST_12_MONTHS -> stringResource(R.string.time_filter_12_months)
                TimeFilter.PAST_6_MONTHS -> stringResource(R.string.time_filter_6_months)
            }
            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onFilterSelected(filter) },
                label = { Text(filterName) },
            )
        }
    }
}

@Composable
private fun CategoryCostCard(
    category: CategoryCostItem,
    unitSystem: UnitSystem,
    currencySymbol: String = "$",
) {
    var isExpanded by remember { mutableStateOf(false) }
    val icon = category.recurringCategory?.icon() ?: getCategoryIcon(category.key, category.category, category.modificationCategory)

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable { isExpanded = !isExpanded },
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = category.category?.label()
                            ?: category.titleRes?.let { stringResource(it) }
                            ?: category.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.cost_entries_share,
                            category.recordCount,
                            category.recordCount,
                            "%.1f".format(category.percentage),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = "%s%.2f".format(currencySymbol, category.totalCost),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(modifier = Modifier.width(4.dp))

                Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(if (isExpanded) R.string.cost_collapse else R.string.cost_expand),
                    tint = MaterialTheme.colorScheme.outline,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { (category.percentage / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    category.entries.forEach { entry ->
                        CostEntryRow(entry = entry, unitSystem = unitSystem, currencySymbol = currencySymbol)
                    }
                }
            }
        }
    }
}

@Composable
private fun CostEntryRow(
    entry: CostEntry,
    unitSystem: UnitSystem,
    currencySymbol: String = "$",
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.titleRes?.let { res ->
                    entry.titleArgRes?.let { stringResource(res, stringResource(it)) } ?: stringResource(res)
                } ?: entry.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            val dateText = if (entry.date > 0L) entry.date.toDisplayDate() else null
            val subtitleText = if (entry.mileage > 0) {
                if (dateText != null) "$dateText · ${UnitConverter.formatDistance(entry.mileage, unitSystem)}"
                else UnitConverter.formatDistance(entry.mileage, unitSystem)
            } else {
                dateText
            }
            if (!subtitleText.isNullOrBlank()) {
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            val detailText = entry.detail?.takeIf { it.isNotBlank() }
                ?: entry.detailRes?.let { stringResource(it) }
                ?: entry.modCategory?.label()
            if (detailText != null) {
                Text(
                    text = detailText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Text(
            text = "%s%.2f".format(currencySymbol, entry.cost),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun getCategoryIcon(
    key: String,
    category: MaintenanceCategory?,
    modificationCategory: ModificationCategory? = null,
): ImageVector {
    if (key == "FUEL") return Icons.Default.LocalGasStation
    if (key == "MODIFICATIONS") return Icons.Default.Build
    if (key == CostOfOwnershipViewModel.PURCHASE_KEY) return Icons.Default.Sell
    if (modificationCategory != null) {
        return when (modificationCategory) {
            ModificationCategory.PERFORMANCE -> Icons.Default.Speed
            ModificationCategory.SUSPENSION -> Icons.Default.Tune
            ModificationCategory.EXTERIOR -> Icons.Default.AutoAwesome
            ModificationCategory.INTERIOR -> Icons.Default.AirlineSeatReclineNormal
            ModificationCategory.LIGHTING -> Icons.Default.LightMode
            ModificationCategory.WHEELS_TIRES -> Icons.Default.Autorenew
            ModificationCategory.AUDIO_ELECTRICAL -> Icons.Default.Radio
            ModificationCategory.EXHAUST -> Icons.Default.Air
            ModificationCategory.OTHER -> Icons.Default.Build
        }
    }
    return when (category) {
        MaintenanceCategory.TIRES -> Icons.Default.Autorenew
        MaintenanceCategory.BRAKES -> Icons.Default.Handyman
        MaintenanceCategory.BATTERY -> Icons.Default.ElectricalServices
        MaintenanceCategory.FLUIDS -> Icons.Default.WaterDrop
        MaintenanceCategory.FILTERS -> Icons.Default.FilterAlt
        MaintenanceCategory.ENGINE -> Icons.Default.Settings
        MaintenanceCategory.DRIVETRAIN -> Icons.Default.Link
        MaintenanceCategory.SUSPENSION -> Icons.Default.Tune
        MaintenanceCategory.ELECTRICAL -> Icons.Default.Lightbulb
        MaintenanceCategory.HVAC -> Icons.Default.AcUnit
        MaintenanceCategory.BODY -> Icons.Default.DirectionsCar
        MaintenanceCategory.INSPECTION -> Icons.Default.Search
        MaintenanceCategory.REPAIR -> Icons.Default.BuildCircle
        MaintenanceCategory.OTHER, null -> Icons.Default.Build
    }
}

@Preview(showBackground = true)
@Composable
private fun CostOfOwnershipPreview() {
    GarageTheme {
        val sampleUiState = CostOfOwnershipUiState(
            totalCost = 809.42,
            maintenanceCost = 340.49,
            fuelCost = 218.93,
            modCost = 250.00,
            maintenanceRecordCount = 3,
            fuelRecordCount = 4,
            modRecordCount = 2,
            includeModsInCost = true,
            categories = listOf(
                CategoryCostItem(
                    key = "MODIFICATIONS",
                    title = "Modifications",
                    totalCost = 250.00,
                    percentage = 30.9f,
                    recordCount = 2,
                    entries = listOf(
                        CostEntry(10, System.currentTimeMillis() - 400000000, "Cat-back Exhaust", 180.00, 0.0, "Performance Exhaust"),
                        CostEntry(11, System.currentTimeMillis() - 800000000, "Cold Air Intake", 70.00, 0.0, "Air Intake Filter"),
                    ),
                ),
                CategoryCostItem(
                    key = "FUEL",
                    title = "Fuel",
                    totalCost = 218.93,
                    percentage = 39.1f,
                    recordCount = 4,
                    entries = listOf(
                        CostEntry(1, System.currentTimeMillis(), "Fuel Fill-Up", 62.48, 15230.0, "17.2 gal @ $3.63/gal"),
                        CostEntry(2, System.currentTimeMillis() - 864000000, "Fuel Fill-Up", 34.03, 14890.0, "9.4 gal @ $3.62/gal"),
                    ),
                ),
                CategoryCostItem(
                    key = "BRAKES",
                    title = "Brakes",
                    totalCost = 210.50,
                    percentage = 37.6f,
                    recordCount = 1,
                    entries = listOf(
                        CostEntry(3, System.currentTimeMillis() - 17280000000, "Front Brake Pads", 210.50, 8000.0, "Replaced front brake pads"),
                    ),
                    category = MaintenanceCategory.BRAKES,
                ),
                CategoryCostItem(
                    key = "FLUIDS",
                    title = "Fluids",
                    totalCost = 89.99,
                    percentage = 16.1f,
                    recordCount = 1,
                    entries = listOf(
                        CostEntry(4, System.currentTimeMillis() - 864000000, "Engine Oil Change", 89.99, 15230.0, "Full synthetic engine oil change + filter"),
                    ),
                    category = MaintenanceCategory.FLUIDS,
                ),
                CategoryCostItem(
                    key = "TIRES",
                    title = "Tires",
                    totalCost = 40.00,
                    percentage = 7.2f,
                    recordCount = 1,
                    entries = listOf(
                        CostEntry(5, System.currentTimeMillis() - 8208000000, "Rotation and Balance", 40.00, 12100.0, "Rotated tires, checked tread depth"),
                    ),
                    category = MaintenanceCategory.TIRES,
                ),
            ),
            purchasePrice = 25000.0,
            includePurchaseInCost = true,
            purchaseCounted = true,
            unitSystem = UnitSystem.IMPERIAL,
        )
        CostOfOwnershipContent(
            uiState = sampleUiState,
            onTimeFilterSelected = {},
            onIncludeModsToggled = {},
            onIncludePurchaseToggled = {},
        )
    }
}
