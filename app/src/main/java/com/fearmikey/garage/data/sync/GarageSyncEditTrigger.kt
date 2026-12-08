package com.fearmikey.garage.data.sync

import android.content.Context
import android.util.Log
import androidx.room.InvalidationTracker
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import com.fearmikey.garage.data.local.GarageDatabase
import com.fearmikey.garage.data.local.PreferencesManager
import com.fearmikey.garage.data.local.SyncSchema
import com.fearmikey.garage.notification.GarageSyncScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Syncs shortly after the user changes something (owner decision, Dec 7 2026): every write to a
 * synced table is checked against the outbox, and a new local change (re)starts a one-time sync
 * [GarageSyncScheduler.EDIT_DELAY_SECONDS] after the last one. In addition to the 15-minute job,
 * app start and "Sync now".
 *
 * The sync's own writes (applying server data) invalidate the same tables but never add to the
 * outbox, so they don't schedule anything; a sync that keeps failing doesn't either, because its
 * outbox doesn't change.
 *
 * Shared settings (units, currency, ...) aren't in the database: a change the user makes to one
 * (PreferencesManager.SETTINGS_LOCAL_CHANGE_KEY, which settings sync itself never writes) schedules
 * the same debounced sync when settings sync is on.
 */
@Singleton
class GarageSyncEditTrigger @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GarageDatabase,
    private val preferences: GarageSyncPreferences,
    private val repository: GarageSyncRepository,
    private val preferencesManager: PreferencesManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @Volatile
    private var lastScheduled: OutboxSignature? = null

    @Volatile
    private var started = false

    fun start() {
        if (started) return
        started = true
        try {
            database.invalidationTracker.addObserver(object : InvalidationTracker.Observer(SyncSchema.TABLE_NAMES.toTypedArray()) {
                override fun onInvalidated(tables: Set<String>) {
                    changes.tryEmit(Unit)
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "Could not watch for edits", e)
            return
        }
        scope.launch {
            // collectLatest + one-slot buffer: a burst of writes is checked once.
            changes.collectLatest { check() }
        }
        scope.launch {
            // drop(1): the value at start isn't a change.
            preferencesManager.sharedSettingsLocalChange.drop(1).collectLatest { checkSettings() }
        }
    }

    private suspend fun checkSettings() {
        if (!EditSyncPolicy.shouldSyncSettings(preferences.current())) return
        val policy = EditSyncPolicy.workPolicy(GarageSyncScheduler.editWorkStates(context)) ?: return
        GarageSyncScheduler.syncAfterEdit(context, policy)
    }

    private suspend fun check() {
        val s = preferences.current()
        if (!s.enabled || !s.configured) return
        val signature = repository.outboxSignature()
        val previous = lastScheduled
        if (!EditSyncPolicy.shouldSchedule(signature, previous)) {
            if (signature.count == 0) lastScheduled = signature
            return
        }
        val policy = EditSyncPolicy.workPolicy(GarageSyncScheduler.editWorkStates(context)) ?: return
        GarageSyncScheduler.syncAfterEdit(context, policy)
        lastScheduled = signature
    }

    private companion object {
        const val TAG = "GarageSync"
    }
}

/** What the outbox looks like: any local edit changes it (seq grows, or the count changes). */
data class OutboxSignature(val count: Int, val maxSeq: Long)

/** The pure decisions behind [GarageSyncEditTrigger], unit-tested on the JVM. */
object EditSyncPolicy {
    /** Schedule when there are unpushed changes that weren't there at the last scheduling. */
    fun shouldSchedule(now: OutboxSignature, lastScheduled: OutboxSignature?): Boolean =
        now.count > 0 && now != lastScheduled

    /** A shared setting changed: sync when sync and settings sync are on, unless the server is known not to support it. */
    fun shouldSyncSettings(s: GarageSyncSettings): Boolean =
        s.enabled && s.configured && s.syncSettings && s.serverSupportsSettings != false

    /**
     * How to enqueue the after-edit sync given the states of the work already queued under its
     * unique name:
     * - nothing running: [ExistingWorkPolicy.REPLACE], which restarts the delay (the debounce);
     * - a sync running and no follow-up yet: append one, so edits made during the sync go out
     *   (REPLACE would cancel the sync halfway);
     * - a sync running with a follow-up already waiting: nothing (null), it will push this edit too.
     */
    fun workPolicy(states: List<WorkInfo.State>): ExistingWorkPolicy? {
        val running = states.any { it == WorkInfo.State.RUNNING }
        if (!running) return ExistingWorkPolicy.REPLACE
        val followUp = states.any { it == WorkInfo.State.ENQUEUED || it == WorkInfo.State.BLOCKED }
        return if (followUp) null else ExistingWorkPolicy.APPEND_OR_REPLACE
    }
}
