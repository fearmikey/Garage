package com.fearmikey.garage.ui.vehicle

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fearmikey.garage.R
import com.fearmikey.garage.data.local.entity.RecurringCost
import com.fearmikey.garage.data.local.entity.RecurringCostCategory
import com.fearmikey.garage.data.local.entity.RecurringCostInterval
import com.fearmikey.garage.ui.theme.GarageTheme
import com.fearmikey.garage.ui.util.fromUtcDatePickerMillis
import com.fearmikey.garage.ui.util.label
import com.fearmikey.garage.ui.util.parseToDoubleOrNull
import com.fearmikey.garage.ui.util.toDisplayDate
import com.fearmikey.garage.ui.util.toUtcDatePickerMillis

/** Icon for a recurring cost category (Documents tab and Cost of Ownership). */
internal fun RecurringCostCategory.icon(): ImageVector = when (this) {
    RecurringCostCategory.INSURANCE -> Icons.Default.Shield
    RecurringCostCategory.TAX -> Icons.Default.AccountBalance
    RecurringCostCategory.REGISTRATION -> Icons.Default.Badge
    RecurringCostCategory.LOAN_LEASE -> Icons.Default.CreditCard
    RecurringCostCategory.OTHER -> Icons.Default.EventRepeat
}

/** Read-only card for a [RecurringCost] on the Documents tab (issue #79). */
@Composable
internal fun RecurringCostCard(
    cost: RecurringCost,
    currencySymbol: String,
    onEdit: () -> Unit,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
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
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = cost.category.icon(),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cost.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = cost.category.label(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.common_edit_item, cost.name))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            InfoRow(
                icon = Icons.Default.Payments,
                label = stringResource(R.string.recurring_cost_amount),
                value = "%s%.2f · %s".format(currencySymbol, cost.amount, cost.interval.label()),
                isCopyable = false,
            )
            if (cost.interval != RecurringCostInterval.ANNUAL) {
                InfoRow(
                    icon = Icons.Default.EventRepeat,
                    label = stringResource(R.string.recurring_cost_per_year),
                    value = "%s%.2f".format(currencySymbol, cost.amount * 12 / cost.interval.months),
                    isCopyable = false,
                )
            }
            InfoRow(
                icon = Icons.Default.CalendarToday,
                label = stringResource(R.string.recurring_cost_first_payment),
                value = cost.startDate.toDisplayDate(),
                isCopyable = false,
            )
            cost.endDate?.let { end ->
                InfoRow(
                    icon = Icons.Default.EventBusy,
                    label = stringResource(R.string.recurring_cost_last_payment),
                    value = end.toDisplayDate(),
                    isCopyable = false,
                )
            }
            if (!cost.notes.isNullOrBlank()) {
                InfoRow(
                    icon = Icons.AutoMirrored.Filled.Notes,
                    label = stringResource(R.string.common_notes),
                    value = cost.notes,
                )
            }
        }
    }
}

private enum class PickerTarget { START, END }

/** Bottom sheet for adding/editing a [RecurringCost]. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddEditRecurringCostSheet(
    initial: RecurringCost?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (RecurringCost) -> Unit,
    onDelete: (RecurringCost) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: RecurringCostCategory.INSURANCE) }
    var amount by remember { mutableStateOf(initial?.amount?.let { "%.2f".format(it) }.orEmpty()) }
    var interval by remember { mutableStateOf(initial?.interval ?: RecurringCostInterval.MONTHLY) }
    var startDate by remember { mutableStateOf(initial?.startDate) }
    var endDate by remember { mutableStateOf(initial?.endDate) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var datePickerFor by remember { mutableStateOf<PickerTarget?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val parsedAmount = amount.parseToDoubleOrNull()
    val endBeforeStart = (startDate != null) && (endDate != null) && (endDate!! < startDate!!)
    val canSave = name.isNotBlank() && (parsedAmount != null) && (parsedAmount > 0.0) && (startDate != null) && !endBeforeStart

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(if (initial == null) R.string.recurring_cost_add_title else R.string.recurring_cost_edit_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.recurring_cost_counted_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.recurring_cost_name_label)) },
                placeholder = { Text(stringResource(R.string.recurring_cost_name_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = stringResource(R.string.recurring_cost_category_label),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecurringCostCategory.entries.forEach { option ->
                    FilterChip(
                        selected = category == option,
                        onClick = { category = option },
                        label = { Text(option.label()) },
                    )
                }
            }

            OutlinedTextField(
                value = amount,
                onValueChange = { value -> amount = value.filter { it.isDigit() || it == '.' || it == ',' } },
                label = { Text(stringResource(R.string.recurring_cost_amount_label)) },
                prefix = { Text(currencySymbol) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = stringResource(R.string.recurring_cost_interval_label),
                style = MaterialTheme.typography.labelLarge,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val options = RecurringCostInterval.entries
                options.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = interval == option,
                        onClick = { interval = option },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    ) { Text(option.label()) }
                }
            }

            RecurringDateField(
                value = startDate,
                label = stringResource(R.string.recurring_cost_start_label),
                onPick = { datePickerFor = PickerTarget.START },
                onClear = null,
            )
            RecurringDateField(
                value = endDate,
                label = stringResource(R.string.recurring_cost_end_optional),
                onPick = { datePickerFor = PickerTarget.END },
                onClear = { endDate = null },
                error = if (endBeforeStart) stringResource(R.string.recurring_cost_end_before_start) else null,
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.common_notes)) },
                minLines = 2,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = {
                    val start = startDate ?: return@Button
                    val value = parsedAmount ?: return@Button
                    val cost = (initial ?: RecurringCost(vehicleId = 0L, name = "", amount = 0.0, startDate = start)).copy(
                        name = name.trim(),
                        category = category,
                        amount = value,
                        interval = interval,
                        startDate = start,
                        endDate = endDate,
                        notes = notes.trim().ifBlank { null },
                    )
                    onSave(cost)
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.recurring_cost_save)) }

            if (initial != null) {
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.recurring_cost_delete))
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    datePickerFor?.let { field ->
        val current = if (field == PickerTarget.START) startDate else endDate
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = (current ?: startDate)?.toUtcDatePickerMillis())
        DatePickerDialog(
            onDismissRequest = { datePickerFor = null },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { picked ->
                        val local = picked.fromUtcDatePickerMillis()
                        if (field == PickerTarget.START) startDate = local else endDate = local
                    }
                    datePickerFor = null
                }) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = { TextButton(onClick = { datePickerFor = null }) { Text(stringResource(R.string.common_cancel)) } },
        ) { DatePicker(state = datePickerState) }
    }

    if (showDeleteConfirm && (initial != null)) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.custom_doc_delete_title, initial.name)) },
            text = { Text(stringResource(R.string.recurring_cost_delete_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(initial)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

/** A read-only date field that opens the date picker when tapped. */
@Composable
private fun RecurringDateField(
    value: Long?,
    label: String,
    onPick: () -> Unit,
    onClear: (() -> Unit)?,
    error: String? = null,
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value?.toDisplayDate().orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            trailingIcon = {
                Row {
                    if ((value != null) && (onClear != null)) {
                        IconButton(onClick = onClear) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.recurring_cost_clear_end))
                        }
                    }
                    IconButton(onClick = onPick) {
                        Icon(Icons.Default.CalendarToday, contentDescription = stringResource(R.string.recurring_cost_select_date))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (value == null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(onClick = onPick),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun RecurringCostCardPreview() {
    GarageTheme {
        RecurringCostCard(
            cost = RecurringCost(
                id = 1,
                vehicleId = 1,
                name = "Car insurance",
                category = RecurringCostCategory.INSURANCE,
                amount = 84.50,
                interval = RecurringCostInterval.MONTHLY,
                startDate = System.currentTimeMillis() - 400L * 86_400_000L,
                notes = "Policy renews every March.",
            ),
            currencySymbol = "$",
            onEdit = {},
        )
    }
}
