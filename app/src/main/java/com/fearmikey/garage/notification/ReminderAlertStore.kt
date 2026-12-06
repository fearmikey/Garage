package com.fearmikey.garage.notification

import android.content.Context
import androidx.core.content.edit
import com.fearmikey.garage.data.repository.ReminderStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remembers, per reminder, when it last alerted, so [ReminderCheckWorker] alerts only for
 * newly due items or when the overdue re-remind period has passed.
 */
@Singleton
class ReminderAlertStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(key: String): ReminderAlertRecord? {
        val raw = prefs.getString(key, null) ?: return null
        val lastAlertAt = raw.substringBefore(SEPARATOR).toLongOrNull() ?: return null
        val status = ReminderStatus.entries.firstOrNull { it.name == raw.substringAfter(SEPARATOR) }
            ?: return null
        return ReminderAlertRecord(lastAlertAt, status)
    }

    fun put(key: String, record: ReminderAlertRecord) {
        prefs.edit { putString(key, "${record.lastAlertAt}$SEPARATOR${record.status.name}") }
    }

    fun remove(key: String) {
        prefs.edit { remove(key) }
    }

    /** Drops records for reminders that no longer exist (deleted vehicle, ignored rule, ...). */
    fun retainOnly(keys: Set<String>) {
        val stale = prefs.all.keys - keys
        if (stale.isNotEmpty()) prefs.edit { stale.forEach { remove(it) } }
    }

    private companion object {
        const val PREFS_NAME = "reminder_alert_state"
        const val SEPARATOR = '|'
    }
}
