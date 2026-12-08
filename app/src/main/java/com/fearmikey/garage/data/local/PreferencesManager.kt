package com.fearmikey.garage.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fearmikey.garage.data.repository.OverdueRemindFrequency
import com.fearmikey.garage.data.sync.SettingsSync
import com.fearmikey.garage.obd.ObdAdapterConfig
import com.fearmikey.garage.obd.ObdAdapterType
import com.fearmikey.garage.ui.util.AppCurrency
import com.fearmikey.garage.ui.util.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "garage_preferences")

class PreferencesManager(private val context: Context) {

    companion object {
        val UNITS_KEY = stringPreferencesKey("units_type")
        val CURRENCY_KEY = stringPreferencesKey("currency_code")
        val THEME_KEY = stringPreferencesKey("theme_type")
        val AMOLED_DARK_KEY = booleanPreferencesKey("amoled_dark")
        val DYNAMIC_COLOR_KEY = booleanPreferencesKey("dynamic_color")
        val APP_PALETTE_KEY = stringPreferencesKey("app_palette")
        val VEHICLE_THEMING_ENABLED_KEY = booleanPreferencesKey("vehicle_theming_enabled")
        val ONBOARDING_COMPLETED_KEY = booleanPreferencesKey("onboarding_completed")
        val DEFAULT_VEHICLE_ID_KEY = longPreferencesKey("default_vehicle_id")
        val MAINTENANCE_MILEAGE_WINDOW_KEY = intPreferencesKey("maintenance_mileage_window")
        val MAINTENANCE_DAYS_WINDOW_KEY = intPreferencesKey("maintenance_days_window")
        val APP_OPEN_COUNT_KEY = intPreferencesKey("app_open_count")
        val BUY_ME_A_COFFEE_DONT_ASK_AGAIN_KEY = booleanPreferencesKey("buy_me_a_coffee_dont_ask_again")
        val BUY_ME_A_COFFEE_NEXT_PROMPT_OPEN_COUNT_KEY = intPreferencesKey("buy_me_a_coffee_next_prompt_open_count")
        val MODS_GRID_VIEW_KEY = booleanPreferencesKey("is_mods_grid_view")
        val INCLUDE_MODS_IN_COST_KEY = booleanPreferencesKey("include_mods_in_cost")
        val INCLUDE_PURCHASE_IN_COST_KEY = booleanPreferencesKey("include_purchase_in_cost")
        val AFFILIATE_LINKS_ENABLED_KEY = booleanPreferencesKey("affiliate_links_enabled")
        val DRIVERS_LICENSE_NUMBER_KEY = stringPreferencesKey("drivers_license_number")
        val DRIVERS_LICENSE_STATE_KEY = stringPreferencesKey("drivers_license_state")
        val DRIVERS_LICENSE_EXPIRATION_KEY = longPreferencesKey("drivers_license_expiration")
        val DRIVERS_LICENSE_NOTES_KEY = stringPreferencesKey("drivers_license_notes")
        val DRIVERS_LICENSE_IMAGE_FRONT_KEY = stringPreferencesKey("drivers_license_image_front")
        val DRIVERS_LICENSE_IMAGE_BACK_KEY = stringPreferencesKey("drivers_license_image_back")
        val DOCUMENT_EXPIRATION_REMINDERS_ENABLED_KEY = booleanPreferencesKey("document_expiration_reminders_enabled")
        val DOCUMENT_EXPIRATION_DAYS_WINDOW_KEY = intPreferencesKey("document_expiration_days_window")
        val OVERDUE_REMIND_FREQUENCY_KEY = stringPreferencesKey("overdue_remind_frequency")
        val SHOW_FUEL_TREND_GRAPH_KEY = booleanPreferencesKey("show_fuel_trend_graph")
        val SHOW_FLEET_OVERVIEW_KEY = booleanPreferencesKey("show_fleet_overview")
        /** True when the fill-up sheet was last used in "Trip distance" mode instead of "Odometer". */
        val FUEL_TRIP_DISTANCE_MODE_KEY = booleanPreferencesKey("fuel_trip_distance_mode")

        // Active Trip State
        val ACTIVE_TRIP_DISTANCE_KEY = doublePreferencesKey("active_trip_distance")
        val ACTIVE_TRIP_START_TIME_KEY = longPreferencesKey("active_trip_start_time")
        val ACTIVE_TRIP_IS_PAUSED_KEY = booleanPreferencesKey("active_trip_is_paused")
        val ACTIVE_TRIP_LAST_LAT_KEY = doublePreferencesKey("active_trip_last_lat")
        val ACTIVE_TRIP_LAST_LNG_KEY = doublePreferencesKey("active_trip_last_lng")
        val ACTIVE_TRIP_VEHICLE_ID_KEY = longPreferencesKey("active_trip_vehicle_id")
        val SAVED_OBD_DEVICE_ADDRESS_KEY = stringPreferencesKey("saved_obd_device_address")
        val SAVED_OBD_DEVICE_NAME_KEY = stringPreferencesKey("saved_obd_device_name")
        val SAVED_OBD_DEVICE_TYPE_KEY = stringPreferencesKey("saved_obd_device_type")
        val MILEAGE_REIMBURSEMENT_RATE_KEY = doublePreferencesKey("mileage_reimbursement_rate")
        val DEFAULT_HIDDEN_TABS_KEY = stringPreferencesKey("default_hidden_tabs")

        const val DEFAULT_MAINTENANCE_MILEAGE_WINDOW = 500
        const val DEFAULT_MAINTENANCE_DAYS_WINDOW = 10
        const val DEFAULT_DOCUMENT_EXPIRATION_DAYS_WINDOW = 30
        /** IRS 2026 standard business mileage rate ($/mi), used until the user sets their own. */
        const val DEFAULT_MILEAGE_REIMBURSEMENT_RATE = 0.725

        /**
         * Garage Server settings sync, per shared setting: when the user last changed it on this phone
         * (phone clock, ms; only the setters below write it) ...
         */
        fun settingsStampKey(syncKey: String) = longPreferencesKey("settings_sync_updated_at_$syncKey")

        /**
         * ... or the server's `updatedAt` of the value adopted from Garage Server (server clock,
         * [applySyncedSettings]). At most one of the two is set. Like the settings themselves, both
         * live only in this DataStore: backups (database + images) and restores never touch them,
         * and Android backup is off.
         */
        fun settingsServerStampKey(syncKey: String) = longPreferencesKey("settings_sync_server_at_$syncKey")

        /** The newest local change to any shared setting; the edit trigger watches it. */
        val SETTINGS_LOCAL_CHANGE_KEY = longPreferencesKey("settings_sync_local_change_at")

        private class Shared<T>(val key: Preferences.Key<T>, val default: T?)

        /** DataStore key and default behind each [SettingsSync] key. */
        private val SHARED: Map<String, Shared<*>> = mapOf(
            SettingsSync.UNITS to Shared(UNITS_KEY, "imperial"),
            SettingsSync.CURRENCY to Shared(CURRENCY_KEY, "USD"),
            SettingsSync.THEME to Shared(THEME_KEY, "system"),
            SettingsSync.INCLUDE_MODS to Shared(INCLUDE_MODS_IN_COST_KEY, false),
            SettingsSync.INCLUDE_PURCHASE to Shared(INCLUDE_PURCHASE_IN_COST_KEY, false),
            SettingsSync.MILEAGE_RATE to Shared(MILEAGE_REIMBURSEMENT_RATE_KEY, DEFAULT_MILEAGE_REIMBURSEMENT_RATE),
            SettingsSync.MAINTENANCE_MILEAGE to Shared(MAINTENANCE_MILEAGE_WINDOW_KEY, DEFAULT_MAINTENANCE_MILEAGE_WINDOW),
            SettingsSync.MAINTENANCE_DAYS to Shared(MAINTENANCE_DAYS_WINDOW_KEY, DEFAULT_MAINTENANCE_DAYS_WINDOW),
            SettingsSync.DOCUMENT_DAYS to Shared(DOCUMENT_EXPIRATION_DAYS_WINDOW_KEY, DEFAULT_DOCUMENT_EXPIRATION_DAYS_WINDOW),
            SettingsSync.HIDDEN_TABS to Shared(DEFAULT_HIDDEN_TABS_KEY, ""),
            SettingsSync.FUEL_TREND to Shared(SHOW_FUEL_TREND_GRAPH_KEY, true),
            SettingsSync.FLEET_OVERVIEW to Shared(SHOW_FLEET_OVERVIEW_KEY, false),
            SettingsSync.DEFAULT_VEHICLE to Shared(DEFAULT_VEHICLE_ID_KEY, null),
        )
    }

    /**
     * A shared setting as stored: [raw] with the default applied (null only for no default vehicle),
     * [editedAt] (phone clock) / [serverAt] (server clock), 0 when not set.
     */
    data class SharedSetting(val raw: Any?, val editedAt: Long, val serverAt: Long)

    /** A value from Garage Server: written only if the edit stamp is still [expectedEditedAt] (no local edit meanwhile). */
    data class SyncedSettingWrite(
        val syncKey: String,
        val writeValue: Boolean,
        val raw: Any?,
        val serverAt: Long,
        val expectedEditedAt: Long,
    )

    /**
     * Sets a shared setting from the UI and stamps it when the effective value changes (picking the
     * value that is already in use, e.g. the default during onboarding, doesn't count as a change).
     * The stamp always moves forward, so it beats a server time adopted earlier.
     */
    private fun <T> MutablePreferences.setShared(syncKey: String, key: Preferences.Key<T>, value: T?, default: T?) {
        val changed = (this[key] ?: default) != value
        if (value == null) remove(key) else this[key] = value
        if (changed) {
            val stampKey = settingsStampKey(syncKey)
            val now = SettingsSync.nextStamp(this[stampKey] ?: 0L, System.currentTimeMillis())
            this[stampKey] = now
            remove(settingsServerStampKey(syncKey))
            this[SETTINGS_LOCAL_CHANGE_KEY] = now
        }
    }

    /** Every shared setting with its stamps. */
    suspend fun readSharedSettings(): Map<String, SharedSetting> {
        val p = context.dataStore.data.first()
        return SHARED.mapValues { (syncKey, shared) ->
            SharedSetting(p[shared.key] ?: shared.default, p[settingsStampKey(syncKey)] ?: 0L, p[settingsServerStampKey(syncKey)] ?: 0L)
        }
    }

    /** Writes values adopted from Garage Server with the server's stamps (never "now"); doesn't count as a local change. */
    suspend fun applySyncedSettings(writes: List<SyncedSettingWrite>) {
        if (writes.isEmpty()) return
        context.dataStore.edit { p ->
            for (w in writes) {
                val shared = SHARED[w.syncKey] ?: continue
                val stampKey = settingsStampKey(w.syncKey)
                if ((p[stampKey] ?: 0L) != w.expectedEditedAt) continue
                if (w.writeValue) {
                    @Suppress("UNCHECKED_CAST")
                    val key = shared.key as Preferences.Key<Any>
                    if (w.raw == null) p.remove(key) else p[key] = w.raw
                }
                p.remove(stampKey)
                val serverKey = settingsServerStampKey(w.syncKey)
                if (w.serverAt > 0) p[serverKey] = w.serverAt else p.remove(serverKey)
            }
        }
    }

    /** Changes whenever the user changes a shared setting (not when sync writes one). */
    val sharedSettingsLocalChange: Flow<Long> = context.dataStore.data
        .map { it[SETTINGS_LOCAL_CHANGE_KEY] ?: 0L }
        .distinctUntilChanged()

    val unitsType: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[UNITS_KEY] ?: "imperial"
        }

    val unitSystem: Flow<UnitSystem> = unitsType.map { UnitSystem.fromString(it) }

    val currencyCode: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[CURRENCY_KEY] ?: "USD"
        }

    val appCurrency: Flow<AppCurrency> = currencyCode.map { AppCurrency.fromCode(it) }

    val themeType: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[THEME_KEY] ?: "system"
        }

    val amoledDark: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[AMOLED_DARK_KEY] ?: false
        }

    val dynamicColor: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[DYNAMIC_COLOR_KEY] ?: true
        }

    val appPalette: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[APP_PALETTE_KEY] ?: "default"
        }

    val vehicleThemingEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[VEHICLE_THEMING_ENABLED_KEY] ?: true
        }

    val onboardingCompleted: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[ONBOARDING_COMPLETED_KEY] ?: false
        }

    val appOpenCount: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[APP_OPEN_COUNT_KEY] ?: 0
        }

    val buyMeACoffeeDontAskAgain: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[BUY_ME_A_COFFEE_DONT_ASK_AGAIN_KEY] ?: false
        }

    val buyMeACoffeeNextPromptOpenCount: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[BUY_ME_A_COFFEE_NEXT_PROMPT_OPEN_COUNT_KEY] ?: 2
        }

    /**
     * The vehicle the user has explicitly chosen as their "default" (e.g. for the
     * home screen widget's Log Service/Log Fuel shortcuts). `null` means no explicit
     * choice has been made, and callers should fall back to some other default
     * (such as the first vehicle added).
     */
    val defaultVehicleId: Flow<Long?> = context.dataStore.data
        .map { preferences ->
            preferences[DEFAULT_VEHICLE_ID_KEY]
        }

    val maintenanceMileageWindow: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[MAINTENANCE_MILEAGE_WINDOW_KEY] ?: DEFAULT_MAINTENANCE_MILEAGE_WINDOW
        }

    val maintenanceDaysWindow: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[MAINTENANCE_DAYS_WINDOW_KEY] ?: DEFAULT_MAINTENANCE_DAYS_WINDOW
        }

    val isModsGridView: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[MODS_GRID_VIEW_KEY] ?: true
        }

    val includeModsInCost: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[INCLUDE_MODS_IN_COST_KEY] ?: false
        }

    val affiliateLinksEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[AFFILIATE_LINKS_ENABLED_KEY] ?: false
        }

    val showFuelTrendGraph: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[SHOW_FUEL_TREND_GRAPH_KEY] ?: true
        }

    val fuelTripDistanceMode: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[FUEL_TRIP_DISTANCE_MODE_KEY] ?: false
        }

    val showFleetOverview: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[SHOW_FLEET_OVERVIEW_KEY] ?: false
        }

    val documentExpirationRemindersEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[DOCUMENT_EXPIRATION_REMINDERS_ENABLED_KEY] ?: true
        }

    val documentExpirationDaysWindow: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[DOCUMENT_EXPIRATION_DAYS_WINDOW_KEY] ?: DEFAULT_DOCUMENT_EXPIRATION_DAYS_WINDOW
        }

    val overdueRemindFrequency: Flow<OverdueRemindFrequency> = context.dataStore.data
        .map { preferences ->
            OverdueRemindFrequency.fromString(preferences[OVERDUE_REMIND_FREQUENCY_KEY])
        }

    val driversLicenseNumber: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[DRIVERS_LICENSE_NUMBER_KEY]
        }

    val driversLicenseState: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[DRIVERS_LICENSE_STATE_KEY]
        }

    val driversLicenseExpiration: Flow<Long?> = context.dataStore.data
        .map { preferences ->
            preferences[DRIVERS_LICENSE_EXPIRATION_KEY]
        }

    val driversLicenseNotes: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[DRIVERS_LICENSE_NOTES_KEY]
        }

    val driversLicenseImageFront: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[DRIVERS_LICENSE_IMAGE_FRONT_KEY]
        }

    val driversLicenseImageBack: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[DRIVERS_LICENSE_IMAGE_BACK_KEY]
        }

    /** The user's preferred OBD2 adapter, or `null` if none saved. Missing type means Bluetooth Classic. */
    val savedObdAdapter: Flow<ObdAdapterConfig?> = context.dataStore.data
        .map { preferences ->
            val address = preferences[SAVED_OBD_DEVICE_ADDRESS_KEY]
            if (address.isNullOrBlank()) {
                null
            } else {
                val type = ObdAdapterType.fromName(preferences[SAVED_OBD_DEVICE_TYPE_KEY])
                ObdAdapterConfig(
                    type = type,
                    address = address,
                    name = preferences[SAVED_OBD_DEVICE_NAME_KEY]?.takeIf { it.isNotBlank() } ?: "OBD2 Adapter",
                )
            }
        }

    /** Persists the preferred OBD2 adapter, or clears it when [config] is null. */
    suspend fun setSavedObdAdapter(config: ObdAdapterConfig?) {
        context.dataStore.edit { preferences ->
            if (config != null && config.address.isNotBlank()) {
                preferences[SAVED_OBD_DEVICE_ADDRESS_KEY] = config.address
                preferences[SAVED_OBD_DEVICE_NAME_KEY] = config.name
                preferences[SAVED_OBD_DEVICE_TYPE_KEY] = config.type.name
            } else {
                preferences.remove(SAVED_OBD_DEVICE_ADDRESS_KEY)
                preferences.remove(SAVED_OBD_DEVICE_NAME_KEY)
                preferences.remove(SAVED_OBD_DEVICE_TYPE_KEY)
            }
        }
    }

    suspend fun incrementAppOpenCount(): Int {
        var newCount = 1
        context.dataStore.edit { preferences ->
            val current = preferences[APP_OPEN_COUNT_KEY] ?: 0
            newCount = current + 1
            preferences[APP_OPEN_COUNT_KEY] = newCount
        }
        return newCount
    }

    suspend fun setBuyMeACoffeeDontAskAgain(dontAskAgain: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[BUY_ME_A_COFFEE_DONT_ASK_AGAIN_KEY] = dontAskAgain
        }
    }

    suspend fun setBuyMeACoffeeNextPromptOpenCount(openCount: Int) {
        context.dataStore.edit { preferences ->
            preferences[BUY_ME_A_COFFEE_NEXT_PROMPT_OPEN_COUNT_KEY] = openCount
        }
    }

    suspend fun setUnitsType(units: String) {
        context.dataStore.edit { it.setShared(SettingsSync.UNITS, UNITS_KEY, units, "imperial") }
    }

    suspend fun setCurrencyCode(currencyCode: String) {
        context.dataStore.edit { it.setShared(SettingsSync.CURRENCY, CURRENCY_KEY, currencyCode, "USD") }
    }

    suspend fun setThemeType(theme: String) {
        context.dataStore.edit { it.setShared(SettingsSync.THEME, THEME_KEY, theme, "system") }
    }

    suspend fun setAmoledDark(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[AMOLED_DARK_KEY] = enabled
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[DYNAMIC_COLOR_KEY] = enabled
        }
    }

    suspend fun setAppPalette(palette: String) {
        context.dataStore.edit { preferences ->
            preferences[APP_PALETTE_KEY] = palette
        }
    }

    suspend fun setVehicleThemingEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[VEHICLE_THEMING_ENABLED_KEY] = enabled
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[ONBOARDING_COMPLETED_KEY] = completed
        }
    }

    suspend fun setDefaultVehicleId(vehicleId: Long?) {
        context.dataStore.edit { it.setShared(SettingsSync.DEFAULT_VEHICLE, DEFAULT_VEHICLE_ID_KEY, vehicleId, null) }
    }

    suspend fun setMaintenanceMileageWindow(miles: Int) {
        context.dataStore.edit { it.setShared(SettingsSync.MAINTENANCE_MILEAGE, MAINTENANCE_MILEAGE_WINDOW_KEY, miles, DEFAULT_MAINTENANCE_MILEAGE_WINDOW) }
    }

    suspend fun setMaintenanceDaysWindow(days: Int) {
        context.dataStore.edit { it.setShared(SettingsSync.MAINTENANCE_DAYS, MAINTENANCE_DAYS_WINDOW_KEY, days, DEFAULT_MAINTENANCE_DAYS_WINDOW) }
    }

    suspend fun setModsGridView(isGrid: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[MODS_GRID_VIEW_KEY] = isGrid
        }
    }

    suspend fun setIncludeModsInCost(includeMods: Boolean) {
        context.dataStore.edit { it.setShared(SettingsSync.INCLUDE_MODS, INCLUDE_MODS_IN_COST_KEY, includeMods, false) }
    }

    suspend fun setIncludePurchaseInCost(include: Boolean) {
        context.dataStore.edit { it.setShared(SettingsSync.INCLUDE_PURCHASE, INCLUDE_PURCHASE_IN_COST_KEY, include, false) }
    }

    suspend fun setAffiliateLinksEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[AFFILIATE_LINKS_ENABLED_KEY] = enabled
        }
    }

    suspend fun setShowFuelTrendGraph(enabled: Boolean) {
        context.dataStore.edit { it.setShared(SettingsSync.FUEL_TREND, SHOW_FUEL_TREND_GRAPH_KEY, enabled, true) }
    }

    suspend fun setFuelTripDistanceMode(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[FUEL_TRIP_DISTANCE_MODE_KEY] = enabled
        }
    }

    suspend fun setShowFleetOverview(enabled: Boolean) {
        context.dataStore.edit { it.setShared(SettingsSync.FLEET_OVERVIEW, SHOW_FLEET_OVERVIEW_KEY, enabled, false) }
    }

    suspend fun setDocumentExpirationRemindersEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[DOCUMENT_EXPIRATION_REMINDERS_ENABLED_KEY] = enabled
        }
    }

    suspend fun setDocumentExpirationDaysWindow(days: Int) {
        context.dataStore.edit { it.setShared(SettingsSync.DOCUMENT_DAYS, DOCUMENT_EXPIRATION_DAYS_WINDOW_KEY, days, DEFAULT_DOCUMENT_EXPIRATION_DAYS_WINDOW) }
    }

    suspend fun setOverdueRemindFrequency(frequency: OverdueRemindFrequency) {
        context.dataStore.edit { preferences ->
            preferences[OVERDUE_REMIND_FREQUENCY_KEY] = frequency.name
        }
    }

    suspend fun setDriversLicense(
        number: String?,
        state: String?,
        expiration: Long?,
        notes: String?,
        imageFront: String?,
        imageBack: String?,
    ) {
        context.dataStore.edit { preferences ->
            if (!number.isNullOrBlank()) preferences[DRIVERS_LICENSE_NUMBER_KEY] = number else preferences.remove(DRIVERS_LICENSE_NUMBER_KEY)
            if (!state.isNullOrBlank()) preferences[DRIVERS_LICENSE_STATE_KEY] = state else preferences.remove(DRIVERS_LICENSE_STATE_KEY)
            if (expiration != null) preferences[DRIVERS_LICENSE_EXPIRATION_KEY] = expiration else preferences.remove(DRIVERS_LICENSE_EXPIRATION_KEY)
            if (!notes.isNullOrBlank()) preferences[DRIVERS_LICENSE_NOTES_KEY] = notes else preferences.remove(DRIVERS_LICENSE_NOTES_KEY)
            if (!imageFront.isNullOrBlank()) preferences[DRIVERS_LICENSE_IMAGE_FRONT_KEY] = imageFront else preferences.remove(DRIVERS_LICENSE_IMAGE_FRONT_KEY)
            if (!imageBack.isNullOrBlank()) preferences[DRIVERS_LICENSE_IMAGE_BACK_KEY] = imageBack else preferences.remove(DRIVERS_LICENSE_IMAGE_BACK_KEY)
        }
    }

    val includePurchaseInCost: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[INCLUDE_PURCHASE_IN_COST_KEY] ?: false }

    val mileageReimbursementRate: Flow<Double> = context.dataStore.data
        .map { preferences -> preferences[MILEAGE_REIMBURSEMENT_RATE_KEY] ?: DEFAULT_MILEAGE_REIMBURSEMENT_RATE }

    val defaultHiddenTabs: Flow<String> = context.dataStore.data
        .map { preferences -> preferences[DEFAULT_HIDDEN_TABS_KEY] ?: "" }

    val activeTripDistance: Flow<Double> = context.dataStore.data
        .map { preferences -> preferences[ACTIVE_TRIP_DISTANCE_KEY] ?: 0.0 }

    val activeTripStartTime: Flow<Long> = context.dataStore.data
        .map { preferences -> preferences[ACTIVE_TRIP_START_TIME_KEY] ?: 0L }

    val activeTripIsPaused: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[ACTIVE_TRIP_IS_PAUSED_KEY] ?: false }

    val activeTripLastLat: Flow<Double?> = context.dataStore.data
        .map { preferences -> preferences[ACTIVE_TRIP_LAST_LAT_KEY] }

    val activeTripLastLng: Flow<Double?> = context.dataStore.data
        .map { preferences -> preferences[ACTIVE_TRIP_LAST_LNG_KEY] }

    val activeTripVehicleId: Flow<Long?> = context.dataStore.data
        .map { preferences -> preferences[ACTIVE_TRIP_VEHICLE_ID_KEY] }

    suspend fun setMileageReimbursementRate(rate: Double) {
        context.dataStore.edit { it.setShared(SettingsSync.MILEAGE_RATE, MILEAGE_REIMBURSEMENT_RATE_KEY, rate, DEFAULT_MILEAGE_REIMBURSEMENT_RATE) }
    }

    suspend fun setDefaultHiddenTabs(raw: String) {
        context.dataStore.edit { it.setShared(SettingsSync.HIDDEN_TABS, DEFAULT_HIDDEN_TABS_KEY, raw, "") }
    }

    suspend fun setActiveTripDistance(distance: Double) {
        context.dataStore.edit { preferences -> preferences[ACTIVE_TRIP_DISTANCE_KEY] = distance }
    }

    suspend fun setActiveTripStartTime(startTime: Long) {
        context.dataStore.edit { preferences -> preferences[ACTIVE_TRIP_START_TIME_KEY] = startTime }
    }

    suspend fun setActiveTripIsPaused(isPaused: Boolean) {
        context.dataStore.edit { preferences -> preferences[ACTIVE_TRIP_IS_PAUSED_KEY] = isPaused }
    }

    suspend fun setActiveTripLastLocation(lat: Double, lng: Double) {
        context.dataStore.edit { preferences ->
            preferences[ACTIVE_TRIP_LAST_LAT_KEY] = lat
            preferences[ACTIVE_TRIP_LAST_LNG_KEY] = lng
        }
    }

    suspend fun setActiveTripVehicleId(vehicleId: Long) {
        context.dataStore.edit { preferences -> preferences[ACTIVE_TRIP_VEHICLE_ID_KEY] = vehicleId }
    }

    suspend fun clearActiveTrip() {
        context.dataStore.edit { preferences ->
            preferences.remove(ACTIVE_TRIP_DISTANCE_KEY)
            preferences.remove(ACTIVE_TRIP_START_TIME_KEY)
            preferences.remove(ACTIVE_TRIP_IS_PAUSED_KEY)
            preferences.remove(ACTIVE_TRIP_LAST_LAT_KEY)
            preferences.remove(ACTIVE_TRIP_LAST_LNG_KEY)
            preferences.remove(ACTIVE_TRIP_VEHICLE_ID_KEY)
        }
    }

    fun getTabOrder(vehicleId: Long): Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[stringPreferencesKey("vehicle_tab_order_$vehicleId")] ?: ""
        }

    suspend fun setTabOrder(vehicleId: Long, rawOrder: String) {
        context.dataStore.edit { preferences ->
            preferences[stringPreferencesKey("vehicle_tab_order_$vehicleId")] = rawOrder
        }
    }
}
