package com.fearmikey.garage.data.sync

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fearmikey.garage.data.local.SecurePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.garageServerSyncDataStore by preferencesDataStore(name = "garage_server_sync")

/** Garage Server sync settings as one snapshot. */
data class GarageSyncSettings(
    val enabled: Boolean = false,
    val serverUrl: String = "",
    val username: String = "",
    val deviceName: String = "",
    val lastSuccessAt: Long? = null,
    val lastAttemptAt: Long? = null,
    val lastError: String? = null,
    val clockSkewMs: Long = 0,
    val allowMassDelete: Boolean = false,
    /** The last sync stopped at the first-sync question (replace or merge). */
    val firstSyncChoicePending: Boolean = false,
    /** Sync the shared app settings (units, currency, theme, ...) when the server supports it. */
    val syncSettings: Boolean = true,
    /** Whether the server listed the "settings" feature at the last sync; null before the first one. */
    val serverSupportsSettings: Boolean? = null,
) {
    val configured: Boolean get() = serverUrl.isNotBlank() && username.isNotBlank()
}

/**
 * Settings for Garage Server two-way sync. The app password is kept in encrypted preferences like
 * the WebDAV password; the device id is per install (not in the database, so restoring a backup on
 * another phone doesn't impersonate this one).
 */
@Singleton
open class GarageSyncPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val store get() = context.garageServerSyncDataStore
    private val secure by lazy { SecurePreferences.open(context, SecurePreferences.GARAGE_SERVER_SYNC_SECURE_PREFS) }

    open val settings: Flow<GarageSyncSettings> = store.data.map { p ->
        GarageSyncSettings(
            enabled = p[ENABLED] ?: false,
            serverUrl = p[URL] ?: "",
            username = p[USERNAME] ?: "",
            deviceName = p[DEVICE_NAME] ?: defaultDeviceName(),
            lastSuccessAt = p[LAST_SUCCESS],
            lastAttemptAt = p[LAST_ATTEMPT],
            lastError = p[LAST_ERROR],
            clockSkewMs = p[CLOCK_SKEW] ?: 0,
            allowMassDelete = p[ALLOW_MASS_DELETE] ?: false,
            firstSyncChoicePending = p[FIRST_SYNC_CHOICE] ?: false,
            syncSettings = p[SYNC_SETTINGS] ?: true,
            serverSupportsSettings = p[SERVER_SETTINGS_FEATURE],
        )
    }

    open suspend fun current(): GarageSyncSettings = settings.first()

    open fun password(): String = secure.getString(PASSWORD, null).orEmpty()

    /** Returns true when the server address changed (the next sync is a first sync with it). */
    open suspend fun saveConnection(url: String, username: String, password: String, deviceName: String): Boolean {
        val old = current()
        val serverChanged = old.serverUrl.trim().trimEnd('/') != url.trim().trimEnd('/')
        store.edit { p ->
            p[URL] = url.trim()
            p[USERNAME] = username.trim()
            p[DEVICE_NAME] = deviceName.trim().ifBlank { defaultDeviceName() }
            if (serverChanged) {
                p.remove(LAST_SUCCESS); p.remove(LAST_ERROR); p.remove(FIRST_SYNC_CHOICE); p.remove(SERVER_SETTINGS_FEATURE)
            }
        }
        if (password.isNotEmpty()) secure.edit().putString(PASSWORD, password).apply()
        return serverChanged && old.serverUrl.isNotBlank()
    }

    open suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled; if (!enabled) it.remove(FIRST_SYNC_CHOICE) }
    }

    open suspend fun setFirstSyncChoicePending(pending: Boolean) {
        store.edit { if (pending) it[FIRST_SYNC_CHOICE] = true else it.remove(FIRST_SYNC_CHOICE) }
    }

    open suspend fun setSyncSettings(enabled: Boolean) {
        store.edit { it[SYNC_SETTINGS] = enabled }
    }

    open suspend fun setServerSupportsSettings(supported: Boolean) {
        store.edit { it[SERVER_SETTINGS_FEATURE] = supported }
    }

    open suspend fun setAllowMassDelete(allow: Boolean) {
        store.edit { it[ALLOW_MASS_DELETE] = allow }
    }

    open suspend fun recordAttempt(at: Long) {
        store.edit { it[LAST_ATTEMPT] = at }
    }

    open suspend fun recordSuccess(at: Long, clockSkewMs: Long) {
        store.edit { it[LAST_SUCCESS] = at; it.remove(LAST_ERROR); it[CLOCK_SKEW] = clockSkewMs }
    }

    open suspend fun recordFailure(message: String) {
        store.edit { it[LAST_ERROR] = message }
    }

    /** Random per install, created on first use. */
    open suspend fun deviceId(): String {
        store.data.first()[DEVICE_ID]?.let { return it }
        val id = UUID.randomUUID().toString()
        store.edit { if (it[DEVICE_ID] == null) it[DEVICE_ID] = id }
        return store.data.first()[DEVICE_ID] ?: id
    }

    companion object {
        private val ENABLED = booleanPreferencesKey("enabled")
        private val URL = stringPreferencesKey("server_url")
        private val USERNAME = stringPreferencesKey("username")
        private val DEVICE_ID = stringPreferencesKey("device_id")
        private val DEVICE_NAME = stringPreferencesKey("device_name")
        private val LAST_SUCCESS = longPreferencesKey("last_success")
        private val LAST_ATTEMPT = longPreferencesKey("last_attempt")
        private val LAST_ERROR = stringPreferencesKey("last_error")
        private val CLOCK_SKEW = longPreferencesKey("clock_skew_ms")
        private val ALLOW_MASS_DELETE = booleanPreferencesKey("allow_mass_delete")
        private val FIRST_SYNC_CHOICE = booleanPreferencesKey("first_sync_choice_pending")
        private val SYNC_SETTINGS = booleanPreferencesKey("sync_settings")
        private val SERVER_SETTINGS_FEATURE = booleanPreferencesKey("server_settings_feature")
        private const val PASSWORD = "app_password"

        fun defaultDeviceName(): String = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { !it.isNullOrBlank() }.distinct().joinToString(" ").replaceFirstChar { it.uppercase() }.ifBlank { "Android" }
    }
}
