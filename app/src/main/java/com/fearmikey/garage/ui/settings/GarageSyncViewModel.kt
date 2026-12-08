package com.fearmikey.garage.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fearmikey.garage.R
import com.fearmikey.garage.data.repository.BackupRepository
import com.fearmikey.garage.data.repository.BackupResult
import com.fearmikey.garage.data.sync.ConflictEntry
import com.fearmikey.garage.data.sync.FirstSyncChoice
import com.fearmikey.garage.data.sync.GarageSyncPreferences
import com.fearmikey.garage.data.sync.GarageSyncRepository
import com.fearmikey.garage.data.sync.GarageSyncResult
import com.fearmikey.garage.data.sync.GarageSyncSettings
import com.fearmikey.garage.notification.GarageSyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Transient screen state (settings themselves come from [GarageSyncPreferences]). */
data class GarageSyncUiState(
    val testing: Boolean = false,
    val message: String? = null,
    val pendingChanges: Int = 0,
    val conflicts: List<ConflictEntry>? = null,
    val loadingConflicts: Boolean = false,
    val deletesWaiting: Int = 0,
    /** Writing the local backup before "Replace this phone's data". */
    val backingUp: Boolean = false,
)

@HiltViewModel
class GarageSyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: GarageSyncPreferences,
    private val repository: GarageSyncRepository,
    private val backupRepository: BackupRepository,
) : ViewModel() {

    val settings: StateFlow<GarageSyncSettings?> = preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val running: StateFlow<Boolean> = repository.running

    private val _ui = MutableStateFlow(GarageSyncUiState())
    val ui: StateFlow<GarageSyncUiState> = _ui.asStateFlow()

    init {
        refreshPending()
    }

    fun refreshPending() {
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { repository.pendingChanges() }
            _ui.update { it.copy(pendingChanges = n) }
        }
    }

    fun consumeMessage() = _ui.update { it.copy(message = null) }

    fun save(url: String, username: String, password: String, deviceName: String) {
        viewModelScope.launch {
            // A different server: its first sync asks again instead of pulling from the old cursor.
            if (preferences.saveConnection(url, username, password, deviceName)) {
                withContext(Dispatchers.IO) { repository.resetCursor() }
            }
            val s = preferences.current()
            GarageSyncScheduler.scheduleOrCancel(context, s.enabled && s.configured)
            _ui.update { it.copy(message = context.getString(R.string.sync_saved)) }
        }
    }

    fun test(url: String, username: String, password: String) {
        viewModelScope.launch {
            _ui.update { it.copy(testing = true) }
            val pw = password.ifEmpty { preferences.password() }
            val r = repository.testConnection(url, username, pw)
            _ui.update {
                it.copy(
                    testing = false,
                    message = when (r) {
                        is GarageSyncResult.Success -> context.getString(R.string.sync_test_ok)
                        is GarageSyncResult.Failure -> r.message
                        is GarageSyncResult.DeletesNeedConfirmation, is GarageSyncResult.FirstSyncChoiceNeeded -> null
                    },
                )
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val s = preferences.current()
            if (enabled && !s.configured) {
                _ui.update { it.copy(message = context.getString(R.string.sync_setup_first)) }
                return@launch
            }
            preferences.setEnabled(enabled)
            GarageSyncScheduler.scheduleOrCancel(context, enabled)
            if (enabled) syncNow()
        }
    }

    /** "Sync settings": turning it on syncs soon so this phone and the server line up. */
    fun setSyncSettings(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSyncSettings(enabled)
            val s = preferences.current()
            if (enabled && s.enabled && s.configured) GarageSyncScheduler.syncSoon(context)
        }
    }

    fun syncNow(confirmDeletes: Boolean = false, firstSyncChoice: FirstSyncChoice? = null) {
        viewModelScope.launch {
            if (confirmDeletes) preferences.setAllowMassDelete(true)
            val r = repository.syncNow(firstSyncChoice)
            _ui.update {
                it.copy(
                    deletesWaiting = (r as? GarageSyncResult.DeletesNeedConfirmation)?.deletes ?: 0,
                    message = (r as? GarageSyncResult.Failure)?.message,
                )
            }
            refreshPending()
            if (_ui.value.conflicts != null) loadConflicts()
        }
    }

    /** First sync, "Replace": writes a backup ZIP to [backupUri] first and only replaces if that worked. */
    fun replaceWithServer(backupUri: Uri) {
        viewModelScope.launch {
            _ui.update { it.copy(backingUp = true) }
            val backup = backupRepository.exportBackup(backupUri)
            _ui.update { it.copy(backingUp = false) }
            if (backup is BackupResult.Failure) {
                _ui.update { it.copy(message = context.getString(R.string.sync_first_backup_failed, backup.message)) }
                return@launch
            }
            syncNow(firstSyncChoice = FirstSyncChoice.REPLACE)
        }
    }

    /** First sync, "Merge": keeps both sides and links records that are the same. */
    fun mergeWithServer() = syncNow(firstSyncChoice = FirstSyncChoice.MERGE)

    /** First sync, "Cancel": turns sync off, nothing changes on either side. */
    fun cancelFirstSync() = setEnabled(false)

    fun loadConflicts() {
        viewModelScope.launch {
            _ui.update { it.copy(loadingConflicts = true) }
            val list = runCatching { repository.conflicts() }
            _ui.update {
                it.copy(
                    loadingConflicts = false,
                    conflicts = list.getOrNull() ?: it.conflicts,
                    message = list.exceptionOrNull()?.let { e -> e.message ?: e.javaClass.simpleName },
                )
            }
        }
    }
}
