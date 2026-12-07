package com.fearmikey.garage.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject

/**
 * The app's current look as `appearance.json`, so Garage Server can match it: the palette the user
 * picked, whether wallpaper (Material You) colors are on, and the RESOLVED light and dark color
 * schemes. Sending resolved colors means the server never has to reimplement Material's color
 * science (HCT) to follow wallpaper colors. Written into backup ZIPs and sent through sync.
 *
 * Format 1 (additive only; readers ignore unknown keys):
 * `{format, app, appVersion, generatedAt, paletteId, paletteName, dynamicColor, dynamicColorActive,
 *   amoledDark, vehicleTheming, themeMode, light: {role: "#RRGGBB"}, dark: {...}}`
 */
object AppearanceExport {
    const val FILE_NAME = "appearance.json"
    const val FORMAT = 1

    data class Input(
        val paletteId: String,
        /** The user's switch. */
        val dynamicColor: Boolean,
        /** True when wallpaper colors are actually in use (switch on and Android 12+). */
        val dynamicColorActive: Boolean,
        val amoledDark: Boolean,
        val vehicleTheming: Boolean,
        /** "system", "light" or "dark". */
        val themeMode: String,
        val light: ColorScheme,
        val dark: ColorScheme,
    )

    /** The roles exported per scheme, in Material 3 names (camelCase, as in [ColorScheme]). */
    fun roles(c: ColorScheme): List<Pair<String, Color>> = listOf(
        "primary" to c.primary,
        "onPrimary" to c.onPrimary,
        "primaryContainer" to c.primaryContainer,
        "onPrimaryContainer" to c.onPrimaryContainer,
        "inversePrimary" to c.inversePrimary,
        "secondary" to c.secondary,
        "onSecondary" to c.onSecondary,
        "secondaryContainer" to c.secondaryContainer,
        "onSecondaryContainer" to c.onSecondaryContainer,
        "tertiary" to c.tertiary,
        "onTertiary" to c.onTertiary,
        "tertiaryContainer" to c.tertiaryContainer,
        "onTertiaryContainer" to c.onTertiaryContainer,
        "background" to c.background,
        "onBackground" to c.onBackground,
        "surface" to c.surface,
        "onSurface" to c.onSurface,
        "surfaceVariant" to c.surfaceVariant,
        "onSurfaceVariant" to c.onSurfaceVariant,
        "surfaceDim" to c.surfaceDim,
        "surfaceBright" to c.surfaceBright,
        "surfaceContainerLowest" to c.surfaceContainerLowest,
        "surfaceContainerLow" to c.surfaceContainerLow,
        "surfaceContainer" to c.surfaceContainer,
        "surfaceContainerHigh" to c.surfaceContainerHigh,
        "surfaceContainerHighest" to c.surfaceContainerHighest,
        "inverseSurface" to c.inverseSurface,
        "inverseOnSurface" to c.inverseOnSurface,
        "outline" to c.outline,
        "outlineVariant" to c.outlineVariant,
        "error" to c.error,
        "onError" to c.onError,
        "errorContainer" to c.errorContainer,
        "onErrorContainer" to c.onErrorContainer,
    )

    /** `#RRGGBB` (alpha dropped: every Material role is opaque). */
    fun hex(c: Color): String = "#%06X".format(c.toArgb() and 0xFFFFFF)

    fun toJsonObject(input: Input, appVersion: String, generatedAt: Long): JsonObject = JsonObject().apply {
        addProperty("format", FORMAT)
        addProperty("app", "Garage")
        addProperty("appVersion", appVersion)
        addProperty("generatedAt", generatedAt)
        addProperty("paletteId", input.paletteId)
        addProperty("paletteName", AppThemePalette.fromId(input.paletteId).displayName)
        addProperty("dynamicColor", input.dynamicColor)
        addProperty("dynamicColorActive", input.dynamicColorActive)
        addProperty("amoledDark", input.amoledDark)
        addProperty("vehicleTheming", input.vehicleTheming)
        addProperty("themeMode", input.themeMode)
        add("light", scheme(input.light))
        add("dark", scheme(input.dark))
    }

    fun toJson(input: Input, appVersion: String, generatedAt: Long): String =
        GSON.toJson(toJsonObject(input, appVersion, generatedAt))

    /** Changes only when something the server shows changes (not the timestamp): used to skip re-sending. */
    fun fingerprint(input: Input): String = toJson(input, "", 0).hashCode().toString(16)

    private fun scheme(c: ColorScheme) = JsonObject().apply { for ((k, v) in roles(c)) addProperty(k, hex(v)) }

    private val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
}
