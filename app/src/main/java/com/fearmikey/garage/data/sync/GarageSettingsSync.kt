package com.fearmikey.garage.data.sync

import android.util.Log
import com.fearmikey.garage.data.local.GarageDatabase
import com.fearmikey.garage.data.local.PreferencesManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Syncs the shared app settings with Garage Server (feature "settings"): one PUT per cycle with the
 * phone's values, then the server's merged answer is applied ([SettingsSync] holds the rules).
 * Runs after the pull, so a default vehicle added on another device is already here.
 */
@Singleton
class GarageSettingsSync @Inject constructor(
    private val preferencesManager: PreferencesManager,
    private val database: GarageDatabase,
) {
    /** @param skewMs server time minus phone time, measured at the start of this cycle. */
    suspend fun sync(api: GarageSyncApi, skewMs: Long) {
        val stored = preferencesManager.readSharedSettings()
        val local = stored.mapNotNull { (key, s) ->
            SettingsSync.encode(key, s.raw, ::vehicleUuid)?.let { key to SettingsSync.Local(it, s.editedAt, s.serverAt) }
        }.toMap()
        val sent = SettingsSync.outgoing(local, skewMs)
        val response = api.putSettings(sent)
        if (response.rejected.isNotEmpty() || response.ignored.isNotEmpty()) {
            Log.w(TAG, "Server rejected ${response.rejected}, ignored ${response.ignored}")
        }
        val plan = SettingsSync.plan(local, sent, response.settings, response.rejected + response.ignored)
        val writes = plan.mapNotNull { a ->
            val expected = stored[a.key]?.editedAt ?: 0L
            if (a.value == null) {
                return@mapNotNull PreferencesManager.SyncedSettingWrite(a.key, writeValue = false, raw = null, serverAt = a.serverAt, expectedEditedAt = expected)
            }
            // Null: invalid, or a default vehicle this phone doesn't have yet (tried again next sync).
            val raw = SettingsSync.decode(a.key, a.value, ::vehicleId) ?: return@mapNotNull null
            PreferencesManager.SyncedSettingWrite(a.key, writeValue = true, raw = raw.value, serverAt = a.serverAt, expectedEditedAt = expected)
        }
        preferencesManager.applySyncedSettings(writes)
        if (writes.isNotEmpty()) Log.i(TAG, "Settings from the server: ${writes.filter { it.writeValue }.map { it.syncKey }}")
    }

    private fun vehicleUuid(id: Long): String? =
        database.openHelper.readableDatabase.query("SELECT uuid FROM vehicles WHERE id = ?", arrayOf<Any?>(id)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun vehicleId(uuid: String): Long? =
        database.openHelper.readableDatabase.query("SELECT id FROM vehicles WHERE uuid = ? LIMIT 1", arrayOf<Any?>(uuid)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

    private companion object {
        const val TAG = "GarageSync"
    }
}
