package com.fearmikey.garage.data.sync

import com.fearmikey.garage.data.sync.SettingsSync.Adoption
import com.fearmikey.garage.data.sync.SettingsSync.Entry
import com.fearmikey.garage.data.sync.SettingsSync.Local
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSyncTest {
    private val noVehicles: (Long) -> String? = { null }
    private val vehicles = mapOf(7L to "uuid-7", 9L to "uuid-9")
    private val uuidOf: (Long) -> String? = { vehicles[it] }
    private val idOf: (String) -> Long? = { u -> vehicles.entries.firstOrNull { it.value == u }?.key }

    // --- Clock ---

    @Test
    fun `local stamps always move forward`() {
        assertEquals(5_000L, SettingsSync.nextStamp(0, 5_000))
        assertEquals(5_000L, SettingsSync.nextStamp(4_000, 5_000))
        assertEquals(9_001L, SettingsSync.nextStamp(9_000, 5_000))
    }

    @Test
    fun `edit stamps get the skew, adopted server stamps go back verbatim, never-changed sends zero`() {
        assertEquals(1_005_000L, Local("x", editedAt = 1_000_000).sentAt(5_000))
        assertEquals(995_000L, Local("x", editedAt = 1_000_000).sentAt(-5_000))
        assertEquals(777L, Local("x", serverAt = 777).sentAt(5_000))
        assertEquals(0L, Local("x").sentAt(5_000))
    }

    @Test
    fun `outgoing converts stamps to server time and drops unknown keys`() {
        val local = mapOf(
            SettingsSync.UNITS to Local("metric", editedAt = 1_000),
            SettingsSync.THEME to Local("dark"),
            SettingsSync.CURRENCY to Local("EUR", serverAt = 42),
            "app_palette" to Local("ocean", editedAt = 5),
        )
        assertEquals(
            mapOf(
                SettingsSync.UNITS to Entry("metric", 1_250),
                SettingsSync.THEME to Entry("dark", 0),
                SettingsSync.CURRENCY to Entry("EUR", 42),
            ),
            SettingsSync.outgoing(local, 250),
        )
    }

    // --- Encoding ---

    @Test
    fun `units map the app's stored form to the three wire values`() {
        assertEquals("imperial", SettingsSync.encode(SettingsSync.UNITS, "imperial", noVehicles))
        assertEquals("metric", SettingsSync.encode(SettingsSync.UNITS, "metric", noVehicles))
        assertEquals("metric", SettingsSync.encode(SettingsSync.UNITS, "METRIC", noVehicles))
        assertEquals("uk_mixed", SettingsSync.encode(SettingsSync.UNITS, "uk_mixed", noVehicles))
        assertEquals("uk_mixed", SettingsSync.encode(SettingsSync.UNITS, "UK_MIXED", noVehicles))
        assertEquals("imperial", SettingsSync.encode(SettingsSync.UNITS, null, noVehicles))
    }

    @Test
    fun `encodes every value type`() {
        assertEquals("EUR", SettingsSync.encode(SettingsSync.CURRENCY, "eur", noVehicles))
        assertEquals("dark", SettingsSync.encode(SettingsSync.THEME, "dark", noVehicles))
        assertNull(SettingsSync.encode(SettingsSync.THEME, "purple", noVehicles))
        assertEquals("true", SettingsSync.encode(SettingsSync.INCLUDE_MODS, true, noVehicles))
        assertEquals("false", SettingsSync.encode(SettingsSync.FLEET_OVERVIEW, false, noVehicles))
        assertEquals("500", SettingsSync.encode(SettingsSync.MAINTENANCE_MILEAGE, 500, noVehicles))
        assertEquals("0", SettingsSync.encode(SettingsSync.DOCUMENT_DAYS, 0, noVehicles))
        assertNull(SettingsSync.encode(SettingsSync.MAINTENANCE_DAYS, -1, noVehicles))
        assertEquals("0.725", SettingsSync.encode(SettingsSync.MILEAGE_RATE, 0.725, noVehicles))
        assertEquals("1", SettingsSync.encode(SettingsSync.MILEAGE_RATE, 1.0, noVehicles))
        assertEquals("0.67", SettingsSync.encode(SettingsSync.MILEAGE_RATE, 0.67, noVehicles))
        assertEquals("FUEL,MODS", SettingsSync.encode(SettingsSync.HIDDEN_TABS, "MODS,FUEL", noVehicles))
        assertEquals("", SettingsSync.encode(SettingsSync.HIDDEN_TABS, "", noVehicles))
        assertNull(SettingsSync.encode("app_palette", "ocean", noVehicles))
    }

    @Test
    fun `default vehicle goes out as its uuid, or empty for none or a missing vehicle`() {
        assertEquals("uuid-7", SettingsSync.encode(SettingsSync.DEFAULT_VEHICLE, 7L, uuidOf))
        assertEquals("", SettingsSync.encode(SettingsSync.DEFAULT_VEHICLE, null, uuidOf))
        assertEquals("", SettingsSync.encode(SettingsSync.DEFAULT_VEHICLE, 42L, uuidOf))
    }

    // --- Decoding ---

    @Test
    fun `decodes valid server values to DataStore types`() {
        assertEquals(SettingsSync.Raw("metric"), SettingsSync.decode(SettingsSync.UNITS, "Metric", idOf))
        assertEquals(SettingsSync.Raw("GBP"), SettingsSync.decode(SettingsSync.CURRENCY, "gbp", idOf))
        assertEquals(SettingsSync.Raw("light"), SettingsSync.decode(SettingsSync.THEME, "light", idOf))
        assertEquals(SettingsSync.Raw(true), SettingsSync.decode(SettingsSync.INCLUDE_PURCHASE, "true", idOf))
        assertEquals(SettingsSync.Raw(false), SettingsSync.decode(SettingsSync.FUEL_TREND, "FALSE", idOf))
        assertEquals(SettingsSync.Raw(1000), SettingsSync.decode(SettingsSync.MAINTENANCE_MILEAGE, "1000", idOf))
        assertEquals(SettingsSync.Raw(0.67), SettingsSync.decode(SettingsSync.MILEAGE_RATE, "0.67", idOf))
        assertEquals(SettingsSync.Raw(0.0), SettingsSync.decode(SettingsSync.MILEAGE_RATE, "0", idOf))
        assertEquals(SettingsSync.Raw("FUEL,TRIPS"), SettingsSync.decode(SettingsSync.HIDDEN_TABS, "TRIPS, FUEL", idOf))
    }

    @Test
    fun `invalid server values are ignored`() {
        assertNull(SettingsSync.decode(SettingsSync.UNITS, "furlongs", idOf))
        assertNull(SettingsSync.decode(SettingsSync.UNITS, "", idOf))
        assertNull(SettingsSync.decode(SettingsSync.CURRENCY, "XYZ", idOf))
        assertNull(SettingsSync.decode(SettingsSync.THEME, "amoled", idOf))
        assertNull(SettingsSync.decode(SettingsSync.INCLUDE_MODS, "yes", idOf))
        assertNull(SettingsSync.decode(SettingsSync.MAINTENANCE_DAYS, "-3", idOf))
        assertNull(SettingsSync.decode(SettingsSync.MAINTENANCE_DAYS, "2.5", idOf))
        assertNull(SettingsSync.decode(SettingsSync.MILEAGE_RATE, "-0.1", idOf))
        assertNull(SettingsSync.decode(SettingsSync.MILEAGE_RATE, "abc", idOf))
        assertNull(SettingsSync.decode("app_palette", "ocean", idOf))
    }

    @Test
    fun `hidden tabs drop unknown and non-hideable names`() {
        assertEquals(SettingsSync.Raw("FUEL"), SettingsSync.decode(SettingsSync.HIDDEN_TABS, "TIMELINE,FUEL,HOVERCRAFT", idOf))
        assertEquals(SettingsSync.Raw(""), SettingsSync.decode(SettingsSync.HIDDEN_TABS, "", idOf))
    }

    @Test
    fun `default vehicle maps uuid to local id, empty to none, unknown to retry`() {
        assertEquals(SettingsSync.Raw(9L), SettingsSync.decode(SettingsSync.DEFAULT_VEHICLE, "uuid-9", idOf))
        assertEquals(SettingsSync.Raw(null), SettingsSync.decode(SettingsSync.DEFAULT_VEHICLE, "", idOf))
        assertNull(SettingsSync.decode(SettingsSync.DEFAULT_VEHICLE, "uuid-unknown", idOf))
    }

    @Test
    fun `decimal is plain`() {
        assertEquals("0.0001", SettingsSync.decimal(1e-4))
        assertEquals("1000000", SettingsSync.decimal(1e6))
        assertEquals("0", SettingsSync.decimal(0.0))
    }

    // --- Merge ---

    private fun plan(
        local: Map<String, Local>,
        merged: Map<String, Entry>,
        skew: Long = 0,
        skip: Set<String> = emptySet(),
    ): List<Adoption> = SettingsSync.plan(local, SettingsSync.outgoing(local, skew), merged, skip)

    @Test
    fun `newer server value wins and keeps the server's stamp`() {
        val local = mapOf(SettingsSync.UNITS to Local("imperial", editedAt = 1_000))
        val merged = mapOf(SettingsSync.UNITS to Entry("metric", 2_500))
        assertEquals(listOf(Adoption(SettingsSync.UNITS, "metric", 2_500)), plan(local, merged, skew = 500))
    }

    @Test
    fun `skew decides between a local edit and a server value`() {
        // Edited at phone time 1_000; the server's value is from server time 1_300.
        val local = mapOf(SettingsSync.THEME to Local("dark", editedAt = 1_000))
        val merged = mapOf(SettingsSync.THEME to Entry("light", 1_300))
        // Phone clock 500 ms behind: the edit was at server time 1_500, newer; the server took it.
        assertEquals(emptyList<Adoption>(), plan(local, mapOf(SettingsSync.THEME to Entry("dark", 1_500)), skew = 500))
        // Phone clock 500 ms ahead: the edit was at server time 500, older; the server's wins.
        assertEquals(listOf(Adoption(SettingsSync.THEME, "light", 1_300)), plan(local, merged, skew = -500))
    }

    @Test
    fun `server that took the newer local value changes nothing`() {
        val local = mapOf(SettingsSync.THEME to Local("dark", editedAt = 3_000))
        val merged = mapOf(SettingsSync.THEME to Entry("dark", 3_200))
        assertEquals(emptyList<Adoption>(), plan(local, merged, skew = 200))
    }

    @Test
    fun `tie with a different value keeps the server's`() {
        val local = mapOf(SettingsSync.THEME to Local("dark", editedAt = 3_000))
        val merged = mapOf(SettingsSync.THEME to Entry("light", 3_000))
        assertEquals(listOf(Adoption(SettingsSync.THEME, "light", 3_000)), plan(local, merged))
    }

    @Test
    fun `never-changed local value takes any server value`() {
        val local = mapOf(SettingsSync.CURRENCY to Local("USD"))
        val merged = mapOf(SettingsSync.CURRENCY to Entry("EUR", 1_700_000_000_000))
        assertEquals(listOf(Adoption(SettingsSync.CURRENCY, "EUR", 1_700_000_000_000)), plan(local, merged))
    }

    @Test
    fun `both never changed and different keeps the server's at zero`() {
        val local = mapOf(SettingsSync.CURRENCY to Local("USD"))
        val merged = mapOf(SettingsSync.CURRENCY to Entry("EUR", 0))
        assertEquals(listOf(Adoption(SettingsSync.CURRENCY, "EUR", 0)), plan(local, merged))
    }

    @Test
    fun `server that clamped a future stamp hands its stamp back`() {
        val local = mapOf(SettingsSync.THEME to Local("dark", editedAt = 10_000))
        val merged = mapOf(SettingsSync.THEME to Entry("dark", 9_000))
        assertEquals(listOf(Adoption(SettingsSync.THEME, null, 9_000)), plan(local, merged))
    }

    @Test
    fun `server that adopted the never-changed local value changes nothing`() {
        val local = mapOf(SettingsSync.CURRENCY to Local("USD"))
        val merged = mapOf(SettingsSync.CURRENCY to Entry("USD", 0))
        assertEquals(emptyList<Adoption>(), plan(local, merged))
    }

    @Test
    fun `newer server stamp with the same value only moves the stamp`() {
        val local = mapOf(SettingsSync.INCLUDE_MODS to Local("true", editedAt = 100))
        val merged = mapOf(SettingsSync.INCLUDE_MODS to Entry("true", 900))
        assertEquals(listOf(Adoption(SettingsSync.INCLUDE_MODS, null, 900)), plan(local, merged))
    }

    @Test
    fun `adopted value goes back with the server's own stamp whatever the skew`() {
        val local = mapOf(SettingsSync.THEME to Local("dark", serverAt = 5_000))
        for (skew in listOf(0L, 29L, -1_234L, 3_600_000L)) {
            assertEquals(5_000L, SettingsSync.outgoing(local, skew).getValue(SettingsSync.THEME).updatedAt)
            assertEquals(emptyList<Adoption>(), plan(local, mapOf(SettingsSync.THEME to Entry("dark", 5_000)), skew))
        }
    }

    @Test
    fun `uk mixed round-trips and a newer server choice replaces it`() {
        val local = mapOf(SettingsSync.UNITS to Local(SettingsSync.encode(SettingsSync.UNITS, "uk_mixed", noVehicles)!!, editedAt = 100))
        assertEquals("uk_mixed", local.getValue(SettingsSync.UNITS).value)
        // Same value, newer stamp: only the stamp moves.
        assertEquals(listOf(Adoption(SettingsSync.UNITS, null, 900)), plan(local, mapOf(SettingsSync.UNITS to Entry("uk_mixed", 900))))
        // The user picked imperial on the server later: it wins.
        assertEquals(listOf(Adoption(SettingsSync.UNITS, "imperial", 900)), plan(local, mapOf(SettingsSync.UNITS to Entry("imperial", 900))))
        assertEquals(SettingsSync.Raw("uk_mixed"), SettingsSync.decode(SettingsSync.UNITS, "UK_MIXED", idOf))
    }

    @Test
    fun `unknown, invalid, rejected and ignored keys are left alone`() {
        val local = mapOf(
            SettingsSync.THEME to Local("dark"),
            SettingsSync.CURRENCY to Local("USD"),
            SettingsSync.MAINTENANCE_DAYS to Local("10"),
        )
        val merged = mapOf(
            "accent_override" to Entry("#ff0000", 9_000),
            SettingsSync.THEME to Entry("neon", 9_000),
            SettingsSync.CURRENCY to Entry("EUR", 9_000),
            SettingsSync.MAINTENANCE_DAYS to Entry("20", 9_000),
        )
        val result = plan(local, merged, skip = setOf(SettingsSync.CURRENCY))
        assertEquals(listOf(Adoption(SettingsSync.MAINTENANCE_DAYS, "20", 9_000)), result)
    }

    @Test
    fun `server value is canonicalized before comparing`() {
        val local = mapOf(SettingsSync.MILEAGE_RATE to Local("0.67", serverAt = 50), SettingsSync.HIDDEN_TABS to Local("FUEL,MODS", serverAt = 50))
        val merged = mapOf(SettingsSync.MILEAGE_RATE to Entry("0.670", 50), SettingsSync.HIDDEN_TABS to Entry("MODS,FUEL", 50))
        assertEquals(emptyList<Adoption>(), plan(local, merged))
    }

    @Test
    fun `key the phone didn't send counts as never changed`() {
        val merged = mapOf(SettingsSync.DEFAULT_VEHICLE to Entry("uuid-9", 10))
        assertEquals(listOf(Adoption(SettingsSync.DEFAULT_VEHICLE, "uuid-9", 10)), plan(emptyMap(), merged))
    }

    @Test
    fun `every contract key has a codec`() {
        assertEquals(13, SettingsSync.KEYS.size)
        val samples = mapOf(
            SettingsSync.UNITS to "metric", SettingsSync.CURRENCY to "EUR", SettingsSync.THEME to "dark",
            SettingsSync.INCLUDE_MODS to "true", SettingsSync.INCLUDE_PURCHASE to "false", SettingsSync.MILEAGE_RATE to "0.5",
            SettingsSync.MAINTENANCE_MILEAGE to "500", SettingsSync.MAINTENANCE_DAYS to "10", SettingsSync.DOCUMENT_DAYS to "30",
            SettingsSync.HIDDEN_TABS to "FUEL", SettingsSync.FUEL_TREND to "true", SettingsSync.FLEET_OVERVIEW to "false",
            SettingsSync.DEFAULT_VEHICLE to "uuid-7",
        )
        for (key in SettingsSync.KEYS) {
            val raw = SettingsSync.decode(key, samples.getValue(key), idOf)
            assertTrue(key, raw != null)
            assertEquals(key, samples.getValue(key), SettingsSync.encode(key, raw!!.value, uuidOf))
        }
    }
}
