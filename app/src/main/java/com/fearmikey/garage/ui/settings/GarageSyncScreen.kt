package com.fearmikey.garage.ui.settings

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fearmikey.garage.R
import com.fearmikey.garage.data.sync.ConflictEntry
import com.fearmikey.garage.ui.components.verticalScrollbar
import java.time.LocalDate
import kotlin.math.abs

/** Settings › Data, Backup & Sync › Garage Server sync. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GarageSyncScreen(
    onBack: () -> Unit,
    viewModel: GarageSyncViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(ui.message) {
        ui.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() }
    }
    LaunchedEffect(running) { if (!running) viewModel.refreshPending() }

    val s = settings ?: return
    var url by rememberSaveable(s.serverUrl) { mutableStateOf(s.serverUrl) }
    var username by rememberSaveable(s.username) { mutableStateOf(s.username) }
    var password by rememberSaveable { mutableStateOf("") }
    var deviceName by rememberSaveable(s.deviceName) { mutableStateOf(s.deviceName) }
    // The first-sync question pops up once per visit; the list item below reopens it.
    var firstSyncDialogDismissed by rememberSaveable { mutableStateOf(false) }
    val replaceBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let(viewModel::replaceWithServer)
    }
    val choosing = s.enabled && s.firstSyncChoicePending
    if (choosing && !firstSyncDialogDismissed && !running && !ui.backingUp) {
        FirstSyncDialog(
            onReplace = {
                firstSyncDialogDismissed = true
                replaceBackupLauncher.launch("garage-backup-before-sync-${LocalDate.now()}.zip")
            },
            onMerge = { firstSyncDialogDismissed = true; viewModel.mergeWithServer() },
            onCancel = { firstSyncDialogDismissed = true; viewModel.cancelFirstSync() },
            onDismiss = { firstSyncDialogDismissed = true },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sync_entry_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val listState = rememberLazyListState()
        LazyColumn(state = listState, modifier = Modifier.padding(padding).verticalScrollbar(listState)) {
            item {
                Text(
                    stringResource(R.string.sync_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = url, onValueChange = { url = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.sync_server_url)) },
                        placeholder = { Text("https://garage.example.lan") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        supportingText = if (isInsecurePublicUrl(url)) ({ Text(stringResource(R.string.sync_http_warning)) }) else null,
                    )
                    OutlinedTextField(
                        value = username, onValueChange = { username = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.sync_username)) },
                    )
                    OutlinedTextField(
                        value = password, onValueChange = { password = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.sync_app_password)) },
                        placeholder = { if (s.configured) Text("••••••••") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = deviceName, onValueChange = { deviceName = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.sync_device_name)) },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.test(url, username, password) }, enabled = !ui.testing && url.isNotBlank()) {
                            if (ui.testing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.sync_test))
                        }
                        FilledTonalButton(onClick = { viewModel.save(url, username, password, deviceName); password = "" }, enabled = url.isNotBlank() && username.isNotBlank()) {
                            Text(stringResource(R.string.common_save))
                        }
                    }
                }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.sync_enable)) },
                    supportingContent = { Text(stringResource(R.string.sync_enable_summary)) },
                    trailingContent = { Switch(checked = s.enabled, onCheckedChange = viewModel::setEnabled) },
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.setEnabled(!s.enabled) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.sync_settings)) },
                    supportingContent = {
                        Column {
                            Text(stringResource(R.string.sync_settings_summary))
                            if (s.syncSettings && s.serverSupportsSettings == false) {
                                Text(stringResource(R.string.sync_settings_unsupported), color = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    },
                    trailingContent = { Switch(checked = s.syncSettings, onCheckedChange = viewModel::setSyncSettings) },
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.setSyncSettings(!s.syncSettings) },
                )
            }
            if (s.enabled) {
                item {
                    val status = when {
                        running -> stringResource(R.string.sync_status_running)
                        s.firstSyncChoicePending -> stringResource(R.string.sync_first_choose_summary)
                        s.lastError != null -> stringResource(R.string.sync_status_failed, s.lastError)
                        s.lastSuccessAt != null -> stringResource(R.string.sync_status_ok, formatTime(context, s.lastSuccessAt))
                        else -> stringResource(R.string.sync_status_never)
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.sync_now)) },
                        supportingContent = {
                            Column {
                                Text(status)
                                if (ui.pendingChanges > 0) Text(stringResource(R.string.sync_pending, ui.pendingChanges))
                                val skewMin = (abs(s.clockSkewMs) / 60_000).toInt()
                                if (skewMin >= 2) Text(stringResource(R.string.sync_clock_warning, skewMin), color = MaterialTheme.colorScheme.error)
                            }
                        },
                        leadingContent = {
                            if (running) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.CloudSync, contentDescription = null)
                        },
                        modifier = Modifier.fillMaxWidth().clickable(enabled = !running) { viewModel.syncNow() },
                    )
                }
                if (choosing || ui.backingUp) {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.sync_first_choose), color = MaterialTheme.colorScheme.primary) },
                            supportingContent = { Text(stringResource(if (ui.backingUp) R.string.sync_first_backing_up else R.string.sync_first_choose_summary)) },
                            leadingContent = {
                                if (ui.backingUp) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.SyncProblem, contentDescription = null)
                            },
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !running && !ui.backingUp) { firstSyncDialogDismissed = false },
                        )
                    }
                }
                if (ui.deletesWaiting > 0) {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.sync_deletes_confirm), color = MaterialTheme.colorScheme.error) },
                            supportingContent = { Text(stringResource(R.string.sync_deletes_confirm_summary)) },
                            leadingContent = { Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !running) { viewModel.syncNow(confirmDeletes = true) },
                        )
                    }
                }
            }
            if (s.configured) {
                item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                item { SettingsCategoryHeader(stringResource(R.string.sync_conflicts)) }
                val conflicts = ui.conflicts
                if (conflicts == null) {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.sync_conflicts_load)) },
                            leadingContent = {
                                if (ui.loadingConflicts) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.History, contentDescription = null)
                            },
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !ui.loadingConflicts) { viewModel.loadConflicts() },
                        )
                    }
                } else if (conflicts.isEmpty()) {
                    item { Text(stringResource(R.string.sync_conflicts_empty), modifier = Modifier.padding(16.dp)) }
                } else {
                    items(conflicts, key = { it.id }) { ConflictCard(it, context) }
                }
            }
        }
    }
}

/** First sync with a server that has other data: replace (after a backup), merge, or cancel. */
@Composable
private fun FirstSyncDialog(onReplace: () -> Unit, onMerge: () -> Unit, onCancel: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_first_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sync_first_message))
                Text(stringResource(R.string.sync_first_replace_summary), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.sync_first_merge_summary), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                TextButton(onClick = onReplace) { Text(stringResource(R.string.sync_first_replace)) }
                TextButton(onClick = onMerge) { Text(stringResource(R.string.sync_first_merge)) }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.sync_first_cancel)) }
            }
        },
    )
}

@Composable
private fun ConflictCard(c: ConflictEntry, context: android.content.Context) {
    val deleted = stringResource(R.string.sync_conflict_deleted)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.title, style = MaterialTheme.typography.titleSmall)
            Text(formatTime(context, c.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(
                    R.string.sync_conflict_kept,
                    c.winnerDevice + if (c.winnerDeleted) " ($deleted)" else "",
                    c.loserDevice + if (c.loserDeleted) " ($deleted)" else "",
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!c.winnerDeleted && !c.loserDeleted) {
                for ((field, old, new) in c.changes.take(8)) {
                    Text("$field: $old → $new", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun formatTime(context: android.content.Context, ms: Long): String =
    DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)

/** Plain HTTP to something that isn't a private/LAN or Tailscale address. */
internal fun isInsecurePublicUrl(url: String): Boolean {
    val u = url.trim().lowercase()
    if (!u.startsWith("http://")) return false
    val host = u.removePrefix("http://").substringBefore('/').substringBefore(':')
    val private = host == "localhost" || host.endsWith(".lan") || host.endsWith(".local") || host.endsWith(".ts.net") ||
        host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("127.") ||
        Regex("172\\.(1[6-9]|2[0-9]|3[01])\\..*").matches(host) || Regex("100\\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\\..*").matches(host)
    return !private
}
