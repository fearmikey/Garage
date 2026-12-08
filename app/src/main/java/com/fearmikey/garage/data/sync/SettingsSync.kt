package com.fearmikey.garage.data.sync

import com.fearmikey.garage.ui.util.AppCurrency
import com.fearmikey.garage.ui.util.UnitSystem
import com.fearmikey.garage.ui.vehicle.VehicleTab
import java.math.BigDecimal

/**
 * Pure rules for syncing the app settings that mean the same on the phone and on Garage Server
 * (`/api/sync/v1/settings`, feature "settings"). Unit-tested on the JVM (SettingsSyncTest).
 *
 * Wire format: every value is a string, each with an `updatedAt` in server time. Per key, the
 * newest `updatedAt` wins; ties keep the server's value; `updatedAt = 0` means "never changed on
 * this device". Per key the phone keeps one of two stamps ([Local]): when the user changed it here
 * (phone clock, stamped by [com.fearmikey.garage.data.local.PreferencesManager]'s setters, sent with
 * the current clock skew added), or the server's `updatedAt` of the value it adopted (server
 * clock, kept and sent back verbatim, so re-measured skew never makes an old value look new).
 */
object SettingsSync {
    const val UNITS = "units_type"
    const val CURRENCY = "currency_code"
    const val THEME = "theme_type"
    const val INCLUDE_MODS = "include_mods_in_cost"
    const val INCLUDE_PURCHASE = "include_purchase_in_cost"
    const val MILEAGE_RATE = "mileage_reimbursement_rate"
    const val MAINTENANCE_MILEAGE = "maintenance_mileage_window"
    const val MAINTENANCE_DAYS = "maintenance_days_window"
    const val DOCUMENT_DAYS = "document_expiration_days_window"
    const val HIDDEN_TABS = "default_hidden_tabs"
    const val FUEL_TREND = "show_fuel_trend_graph"
    const val FLEET_OVERVIEW = "show_fleet_overview"

    /** The vehicle's sync uuid on the wire; the phone stores its local id (default_vehicle_id). */
    const val DEFAULT_VEHICLE = "default_vehicle"

    val KEYS: List<String> = listOf(
        UNITS, CURRENCY, THEME, INCLUDE_MODS, INCLUDE_PURCHASE, MILEAGE_RATE, MAINTENANCE_MILEAGE,
        MAINTENANCE_DAYS, DOCUMENT_DAYS, HIDDEN_TABS, FUEL_TREND, FLEET_OVERVIEW, DEFAULT_VEHICLE,
    )

    private val BOOLEAN_KEYS = setOf(INCLUDE_MODS, INCLUDE_PURCHASE, FUEL_TREND, FLEET_OVERVIEW)
    private val INT_KEYS = setOf(MAINTENANCE_MILEAGE, MAINTENANCE_DAYS, DOCUMENT_DAYS)
    private val THEMES = setOf("system", "light", "dark")

    /** One setting on the wire (`updatedAt` in server time). */
    data class Entry(val value: String, val updatedAt: Long)

    /**
     * The phone's side of one setting in wire form. At most one stamp is set: [editedAt] (phone
     * clock) after a change on this phone, [serverAt] (server clock) after adopting the server's
     * value; both 0 = never changed.
     */
    data class Local(val value: String, val editedAt: Long = 0, val serverAt: Long = 0) {
        /** The stamp to send, in server time. */
        fun sentAt(skewMs: Long): Long = if (editedAt > 0) editedAt + skewMs else serverAt
    }

    /** A raw DataStore value to write; [value] null removes the key (no default vehicle). */
    data class Raw(val value: Any?)

    /**
     * What to write after the server answered: [value] (canonical wire form) replaces the local
     * value, or null when only the stamp changes (same value, newer stamp).
     * [serverAt] is the server's `updatedAt`, stored as is (never "now"); the edit stamp is cleared.
     */
    data class Adoption(val key: String, val value: String?, val serverAt: Long)

    // --- Clock ---

    /** The stamp for a change on this phone: now, but always after the previous one. */
    fun nextStamp(previous: Long, nowMs: Long): Long = maxOf(nowMs, previous + 1)

    // --- Values ---

    /**
     * The phone's stored value (as read from DataStore, defaults applied) in wire form, or null
     * when it can't be sent. [uuidOf] maps a local vehicle id to its sync uuid.
     */
    fun encode(key: String, raw: Any?, uuidOf: (Long) -> String?): String? = when (key) {
        UNITS -> when (UnitSystem.fromString(raw as? String)) {
            UnitSystem.METRIC -> "metric"
            UnitSystem.UK_MIXED -> "uk_mixed"
            UnitSystem.IMPERIAL -> "imperial"
        }
        CURRENCY -> (raw as? String)?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        THEME -> (raw as? String)?.takeIf { it in THEMES }
        in BOOLEAN_KEYS -> (raw as? Boolean)?.toString()
        in INT_KEYS -> (raw as? Int)?.takeIf { it >= 0 }?.toString()
        MILEAGE_RATE -> (raw as? Double)?.let { decimal(it) }
        HIDDEN_TABS -> VehicleTab.serializeHidden(VehicleTab.parseHidden(raw as? String))
        DEFAULT_VEHICLE -> (raw as? Long)?.let { uuidOf(it) }?.takeIf { it.isNotBlank() } ?: ""
        else -> null
    }

    /**
     * A server value in canonical wire form (so it compares with [encode]'s output), or null when
     * it is invalid for this app (ignored). The default vehicle's uuid isn't checked here.
     */
    fun canonical(key: String, wire: String): String? {
        val v = wire.trim()
        return when (key) {
            UNITS -> v.lowercase().takeIf { it == "imperial" || it == "metric" || it == "uk_mixed" }
            CURRENCY -> v.uppercase().takeIf { code -> AppCurrency.SUPPORTED_CURRENCIES.any { it.code == code } }
            THEME -> v.lowercase().takeIf { it in THEMES }
            in BOOLEAN_KEYS -> v.lowercase().takeIf { it == "true" || it == "false" }
            in INT_KEYS -> v.toIntOrNull()?.takeIf { it >= 0 }?.toString()
            MILEAGE_RATE -> v.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 && it.toDouble().isFinite() }?.let { decimal(it.toDouble()) }
            // Unknown tab names (from a newer app) are dropped, the rest still applies.
            HIDDEN_TABS -> VehicleTab.serializeHidden(VehicleTab.parseHidden(v))
            DEFAULT_VEHICLE -> v.takeIf { it.none(Char::isWhitespace) }
            else -> null
        }
    }

    /**
     * A canonical wire value as the raw DataStore value, or null when it can't be applied yet:
     * a default vehicle this phone doesn't have (retried on the next sync). [idOf] maps a sync
     * uuid to the local vehicle id.
     */
    fun decode(key: String, wire: String, idOf: (String) -> Long?): Raw? {
        val v = canonical(key, wire) ?: return null
        return when (key) {
            UNITS, CURRENCY, THEME, HIDDEN_TABS -> Raw(v)
            in BOOLEAN_KEYS -> Raw(v.toBooleanStrict())
            in INT_KEYS -> Raw(v.toInt())
            MILEAGE_RATE -> Raw(v.toDouble())
            DEFAULT_VEHICLE -> if (v.isEmpty()) Raw(null) else idOf(v)?.let { Raw(it) }
            else -> null
        }
    }

    /** Plain decimal without exponent or trailing zeros: 0.725 -> "0.725", 1.0 -> "1". */
    fun decimal(d: Double): String = BigDecimal(d.toString()).stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }

    // --- Merge ---

    /** The PUT body: local values with their stamps in server time. */
    fun outgoing(local: Map<String, Local>, skewMs: Long): Map<String, Entry> =
        local.filterKeys { it in KEYS }.mapValues { (_, l) -> Entry(l.value, l.sentAt(skewMs)) }

    /**
     * What to take from the server's merged answer. Per known key: the server's version wins when
     * its `updatedAt` is newer than what was sent, or on a tie with a different value (ties keep
     * the server's). Invalid server values and keys the server [skip]ped (ignored or rejected:
     * the local value stays and is sent again next time) are left alone.
     */
    fun plan(
        local: Map<String, Local>,
        sent: Map<String, Entry>,
        merged: Map<String, Entry>,
        skip: Set<String>,
    ): List<Adoption> = merged.mapNotNull { (key, server) ->
        if (key !in KEYS || key in skip) return@mapNotNull null
        val value = canonical(key, server.value) ?: return@mapNotNull null
        val sentAt = sent[key]?.updatedAt ?: 0
        val mine = local[key]
        val serverWins = server.updatedAt > sentAt || (server.updatedAt == sentAt && value != mine?.value)
        // Same value with an older stamp: the server clamped a timestamp ahead of its clock. Take
        // its stamp, or the next PUT would win again against newer edits from other devices.
        val clamped = value == mine?.value && server.updatedAt < sentAt
        if (!serverWins && !clamped) return@mapNotNull null
        val newValue = value.takeIf { it != mine?.value }
        if (newValue == null && mine != null && mine.editedAt == 0L && mine.serverAt == server.updatedAt) return@mapNotNull null
        Adoption(key, newValue, server.updatedAt)
    }
}
