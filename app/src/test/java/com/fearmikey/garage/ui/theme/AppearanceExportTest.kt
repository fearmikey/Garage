package com.fearmikey.garage.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceExportTest {

    private fun input(palette: AppThemePalette = AppThemePalette.GARAGE_BLUE, dynamic: Boolean = false) = AppearanceExport.Input(
        paletteId = palette.id,
        dynamicColor = dynamic,
        dynamicColorActive = dynamic,
        amoledDark = false,
        vehicleTheming = true,
        themeMode = "system",
        light = palette.lightColors,
        dark = palette.darkColors,
    )

    @Test
    fun `json has the palette, flags and both resolved schemes`() {
        val o = JsonParser.parseString(AppearanceExport.toJson(input(), "1.2.3", 1_700_000_000_000)).asJsonObject
        assertEquals(1, o["format"].asInt)
        assertEquals("Garage", o["app"].asString)
        assertEquals("1.2.3", o["appVersion"].asString)
        assertEquals(1_700_000_000_000, o["generatedAt"].asLong)
        assertEquals("default", o["paletteId"].asString)
        assertEquals("Vectura Blue", o["paletteName"].asString)
        assertFalse(o["dynamicColor"].asBoolean)
        assertFalse(o["dynamicColorActive"].asBoolean)
        assertTrue(o["vehicleTheming"].asBoolean)
        assertEquals("system", o["themeMode"].asString)

        val light = o.getAsJsonObject("light")
        val dark = o.getAsJsonObject("dark")
        assertEquals("#3D5AFE", light["primary"].asString)
        assertEquals("#FFFFFF", light["onPrimary"].asString)
        assertEquals("#DDE1FF", light["primaryContainer"].asString)
        assertEquals("#FFD7EE", light["tertiaryContainer"].asString)
        assertEquals("#B9C3FF", dark["primary"].asString)
        assertEquals("#1F3BBF", dark["primaryContainer"].asString)
        assertEquals("#5E3C52", dark["tertiaryContainer"].asString)
    }

    @Test
    fun `every role is exported as an opaque RRGGBB hex in both schemes`() {
        val o = JsonParser.parseString(AppearanceExport.toJson(input(AppThemePalette.RACING_GREEN), "", 0)).asJsonObject
        val expected = AppearanceExport.roles(AppThemePalette.RACING_GREEN.lightColors).map { it.first }
        assertTrue(expected.containsAll(listOf("primary", "onPrimary", "primaryContainer", "onPrimaryContainer", "secondary", "secondaryContainer", "tertiary", "tertiaryContainer", "surface", "surfaceContainerLow", "surfaceContainerHighest", "outlineVariant")))
        for (scheme in listOf("light", "dark")) {
            val s = o.getAsJsonObject(scheme)
            assertEquals(expected.toSet(), s.keySet())
            for (k in expected) assertTrue("$scheme.$k = ${s[k]}", s[k].asString.matches(Regex("#[0-9A-F]{6}")))
        }
    }

    @Test
    fun `hex drops alpha`() {
        assertEquals("#3D5AFE", AppearanceExport.hex(Color(0x803D5AFE)))
        assertEquals("#000000", AppearanceExport.hex(Color.Black))
    }

    @Test
    fun `fingerprint ignores the timestamp but follows the colors and flags`() {
        val a = AppearanceExport.fingerprint(input())
        assertEquals(a, AppearanceExport.fingerprint(input()))
        assertNotEquals(a, AppearanceExport.fingerprint(input(AppThemePalette.RACING_RED)))
        assertNotEquals(a, AppearanceExport.fingerprint(input(dynamic = true)))
    }

    @Test
    fun `unknown palette ids are reported as the palette actually used`() {
        val o = JsonParser.parseString(AppearanceExport.toJson(input().copy(paletteId = "gone"), "", 0)).asJsonObject
        assertEquals("Vectura Blue", o["paletteName"].asString)
    }
}
