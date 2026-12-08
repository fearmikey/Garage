package com.fearmikey.garage.ui.maintenance

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fearmikey.garage.R
import com.fearmikey.garage.data.local.entity.CustomTask
import com.fearmikey.garage.data.schedule.CustomTaskNames
import com.fearmikey.garage.ui.components.verticalScrollbar
import com.fearmikey.garage.ui.settings.SettingsCategoryHeader
import com.fearmikey.garage.ui.util.label

/**
 * Settings › Custom tasks (issue #75): the task names added from the service sheet, grouped by
 * category, with rename and delete. Neither touches records already saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomTasksScreen(
    onBack: () -> Unit,
    viewModel: CustomTasksViewModel = hiltViewModel(),
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<CustomTask?>(null) }
    var deleting by remember { mutableStateOf<CustomTask?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.custom_tasks_title)) },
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
                .fillMaxSize()
                .verticalScrollbar(listState),
        ) {
            item {
                Text(
                    text = stringResource(if (tasks.isEmpty()) R.string.custom_tasks_empty else R.string.custom_tasks_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            for ((category, group) in CustomTaskNames.grouped(tasks)) {
                item(key = "header-${category.name}") { SettingsCategoryHeader(category.label()) }
                items(group, key = { it.id }) { task ->
                    ListItem(
                        headlineContent = { Text(task.name) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { renaming = task }) {
                                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.custom_tasks_rename))
                                }
                                IconButton(onClick = { deleting = task }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.common_delete))
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    renaming?.let { task ->
        RenameCustomTaskDialog(
            task = task,
            isTaken = { viewModel.renameProblem(task, it) },
            onDismiss = { renaming = null },
            onConfirm = { name ->
                viewModel.rename(task, name)
                renaming = null
            },
        )
    }
    deleting?.let { task ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.custom_tasks_delete_title)) },
            text = { Text(stringResource(R.string.custom_tasks_delete_message, task.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(task)
                    deleting = null
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
}

@Composable
private fun RenameCustomTaskDialog(
    task: CustomTask,
    isTaken: (String) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable(task.id) { mutableStateOf(task.name) }
    val blank = CustomTaskNames.clean(name) == null
    val taken = !blank && isTaken(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.custom_tasks_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(CustomTaskNames.MAX_LENGTH) },
                label = { Text(stringResource(R.string.maint_task_name_label)) },
                singleLine = true,
                isError = taken,
                supportingText = if (taken) {
                    { Text(stringResource(R.string.custom_tasks_name_taken)) }
                } else {
                    null
                },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = !blank && !taken) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/**
 * The service sheet's "Add custom task" dialog. Typing a name the category already has is fine:
 * the existing task is picked instead of adding a duplicate.
 */
@Composable
internal fun AddCustomTaskDialog(
    categoryLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.maint_task_add_custom_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(CustomTaskNames.MAX_LENGTH) },
                label = { Text(stringResource(R.string.maint_task_name_label)) },
                singleLine = true,
                supportingText = { Text(stringResource(R.string.maint_task_add_custom_hint, categoryLabel)) },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = CustomTaskNames.clean(name) != null) {
                Text(stringResource(R.string.maint_task_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}
