package com.fearmikey.garage.data.sync

import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditSyncPolicyTest {
    @Test
    fun aNewLocalChangeSchedules() {
        assertTrue(EditSyncPolicy.shouldSchedule(OutboxSignature(1, 1), null))
        assertTrue(EditSyncPolicy.shouldSchedule(OutboxSignature(1, 2), OutboxSignature(1, 1))) // same row edited again
        assertTrue(EditSyncPolicy.shouldSchedule(OutboxSignature(1, 1), OutboxSignature(0, 0))) // edit after a sync emptied it
    }

    @Test
    fun syncWritesAndRetriesDoNotSchedule() {
        // Applying server data leaves the outbox empty or as it was.
        assertFalse(EditSyncPolicy.shouldSchedule(OutboxSignature(0, 0), OutboxSignature(3, 3)))
        // A failed sync leaves the same outbox: no new sync for every invalidation.
        assertFalse(EditSyncPolicy.shouldSchedule(OutboxSignature(3, 3), OutboxSignature(3, 3)))
    }

    @Test
    fun nothingRunningRestartsTheDelay() {
        assertEquals(ExistingWorkPolicy.REPLACE, EditSyncPolicy.workPolicy(emptyList()))
        assertEquals(ExistingWorkPolicy.REPLACE, EditSyncPolicy.workPolicy(listOf(State.ENQUEUED)))
        assertEquals(ExistingWorkPolicy.REPLACE, EditSyncPolicy.workPolicy(listOf(State.SUCCEEDED, State.FAILED)))
    }

    @Test
    fun aRunningSyncGetsOneFollowUpAndIsNeverCancelled() {
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, EditSyncPolicy.workPolicy(listOf(State.RUNNING)))
        assertNull(EditSyncPolicy.workPolicy(listOf(State.RUNNING, State.BLOCKED)))
        assertNull(EditSyncPolicy.workPolicy(listOf(State.RUNNING, State.ENQUEUED)))
    }

    @Test
    fun aSettingChangeSyncsOnlyWhenSettingsSyncIsOn() {
        val on = GarageSyncSettings(enabled = true, serverUrl = "https://g.lan", username = "mike")
        assertTrue(EditSyncPolicy.shouldSyncSettings(on))
        assertTrue(EditSyncPolicy.shouldSyncSettings(on.copy(serverSupportsSettings = true)))
        assertFalse(EditSyncPolicy.shouldSyncSettings(on.copy(serverSupportsSettings = false)))
        assertFalse(EditSyncPolicy.shouldSyncSettings(on.copy(syncSettings = false)))
        assertFalse(EditSyncPolicy.shouldSyncSettings(on.copy(enabled = false)))
        assertFalse(EditSyncPolicy.shouldSyncSettings(on.copy(username = "")))
    }
}
