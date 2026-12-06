package com.fearmikey.garage.data.repository

import java.util.concurrent.TimeUnit

/** How often a reminder that stays overdue alerts again (Reminders settings). */
enum class OverdueRemindFrequency(val periodMillis: Long) {
    DAILY(TimeUnit.DAYS.toMillis(1)),
    WEEKLY(TimeUnit.DAYS.toMillis(7)),
    MONTHLY(TimeUnit.DAYS.toMillis(30)),
    ;

    companion object {
        val DEFAULT = DAILY

        fun fromString(value: String?): OverdueRemindFrequency =
            entries.firstOrNull { it.name == value } ?: DEFAULT
    }
}
