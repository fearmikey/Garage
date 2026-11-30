package com.fearmikey.garage.ui.util

import android.annotation.SuppressLint
import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/**
 * The app's own language, independent of the system language.
 *
 * Android 13+ has this built in ([LocaleManager]); the system stores the choice, restarts the
 * activity and localizes every context. Android 10-12 have no such setting, so there the choice
 * is kept in SharedPreferences and applied by hand:
 *  - every Activity wraps its base context ([wrap], from `attachBaseContext`), and
 *  - [applyToApplication] localizes the application resources, which notifications, workers,
 *    widgets and services read (from `Application.onCreate` / `onConfigurationChanged`, because
 *    a system configuration change resets them).
 */
object AppLanguage {

    private const val PREFS_NAME = "app_language"
    private const val KEY_TAG = "tag"

    /** True once the application resources were switched away from the system language. */
    @Volatile
    private var applicationOverridden = false

    /** Bare language code of the app's own language ("de", "zh"), or "" when following the system. */
    fun current(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return storedTag(context).substringBefore('-')
        }
        return try {
            val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (locales == null || locales.isEmpty) "" else locales.get(0)?.language ?: ""
        } catch (_: Throwable) {
            // Compose Preview has no LocaleManager.
            ""
        }
    }

    /** Sets the app language from a BCP 47 tag ("de", "zh-CN"); "" returns to the system default. */
    fun set(context: Context, languageTag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                    LocaleList.forLanguageTags(languageTag)
            } catch (_: Throwable) {
                // Ignore in preview / unsupported.
            }
            return
        }
        if (languageTag == storedTag(context)) return
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit { putString(KEY_TAG, languageTag) }
        applyToApplication(context)
        context.findActivity()?.recreate()
    }

    /**
     * Android 10-12: returns [base] localized to the chosen language, for
     * `Activity.attachBaseContext`. Returns [base] itself on Android 13+ or when following the
     * system language.
     */
    @SuppressLint("AppBundleLocaleChanges") // Garage ships as a universal APK, never as language splits.
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val locale = storedLocale(base) ?: return base
        val override = Configuration().apply { setLocales(LocaleList(locale)) }
        return base.createConfigurationContext(override)
    }

    /**
     * Android 10-12: switches the application resources and the default [Locale] (used for date
     * and number formatting) to the chosen language, or back to the system languages. No-op on
     * Android 13+ and when the app has always followed the system language.
     */
    @SuppressLint("AppBundleLocaleChanges") // See wrap().
    @Suppress("DEPRECATION") // Resources.updateConfiguration: the only way to relocalize app-level resources in place.
    fun applyToApplication(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        val chosen = storedLocale(context)
        if (chosen == null && !applicationOverridden) return
        try {
            val locales = chosen?.let { LocaleList(it) } ?: Resources.getSystem().configuration.locales
            val resources = context.applicationContext.resources
            if (resources.configuration.locales != locales) {
                val config = Configuration(resources.configuration).apply { setLocales(locales) }
                resources.updateConfiguration(config, resources.displayMetrics)
            }
            // Like the framework does: the resources' best-matching locale leads the defaults.
            LocaleList.setDefault(resources.configuration.locales)
            applicationOverridden = chosen != null
        } catch (_: Throwable) {
            // Keep the system language rather than fail app start.
        }
    }

    private fun storedTag(context: Context): String = try {
        // applicationContext is still null while the Application itself is being attached.
        (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TAG, "")
            .orEmpty()
    } catch (_: Throwable) {
        ""
    }

    private fun storedLocale(context: Context): Locale? =
        storedTag(context).takeIf { it.isNotEmpty() }?.let(Locale::forLanguageTag)

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
