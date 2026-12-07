package com.fearmikey.garage.data.repository

import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import com.fearmikey.garage.BuildConfig
import com.fearmikey.garage.data.local.PreferencesManager
import com.fearmikey.garage.ui.theme.AppThemePalette
import com.fearmikey.garage.ui.theme.AppearanceExport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves the app's current color schemes the same way [com.fearmikey.garage.ui.theme.GarageTheme]
 * does (wallpaper colors on Android 12+ when enabled, otherwise the chosen palette), for
 * `appearance.json` in backups and for Garage Server sync.
 */
@Singleton
class AppearanceRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: PreferencesManager,
) {
    suspend fun current(): AppearanceExport.Input {
        val paletteId = preferences.appPalette.first()
        val dynamic = preferences.dynamicColor.first()
        val palette = AppThemePalette.fromId(paletteId)
        val wallpaper = dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val (light, dark) = if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicLightColorScheme(context) to dynamicDarkColorScheme(context)
        } else {
            palette.lightColors to palette.darkColors
        }
        return AppearanceExport.Input(
            paletteId = palette.id,
            dynamicColor = dynamic,
            dynamicColorActive = wallpaper,
            amoledDark = preferences.amoledDark.first(),
            vehicleTheming = preferences.vehicleThemingEnabled.first(),
            themeMode = preferences.themeType.first(),
            light = light,
            dark = dark,
        )
    }

    suspend fun currentJson(): String = AppearanceExport.toJson(current(), BuildConfig.VERSION_NAME, System.currentTimeMillis())
}
