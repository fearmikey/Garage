package com.fearmikey.garage.data.sync

import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/** [GarageSyncApi.putSettings] against a fake server (the JDK's built-in HTTP server, no extra dependency). */
class GarageSyncApiSettingsTest {
    private lateinit var server: HttpServer
    private var method = ""
    private var path = ""
    private var requestBody = ""
    private var device: String? = null
    private var auth: String? = null
    private var responseCode = 200
    private var responseBody = ""

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            method = ex.requestMethod
            path = ex.requestURI.path
            device = ex.requestHeaders.getFirst("X-Garage-Device")
            auth = ex.requestHeaders.getFirst("Authorization")
            requestBody = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val bytes = responseBody.toByteArray()
            ex.sendResponseHeaders(responseCode, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private fun api() = GarageSyncApi(
        OkHttpClient(), "http://127.0.0.1:${server.address.port}/", "mike", "app-pw",
        "00000000-0000-0000-0000-000000000001", 41, "test",
    )

    @Test
    fun `puts the settings and parses the merged answer`() {
        responseBody = """
            {"settings": {
                "units_type": {"value": "metric", "updatedAt": 1700000000000},
                "theme_type": {"value": "dark", "updatedAt": 0},
                "broken": {"value": "x"},
                "also_broken": {"updatedAt": 5}
             },
             "ignored": ["app_palette"], "rejected": ["currency_code"]}
        """.trimIndent()
        val result = api().putSettings(
            linkedMapOf(
                SettingsSync.UNITS to SettingsSync.Entry("imperial", 1_600_000_000_000),
                SettingsSync.CURRENCY to SettingsSync.Entry("XYZ", 0),
            ),
        )

        assertEquals("PUT", method)
        assertEquals("/api/sync/v1/settings", path)
        assertEquals("00000000-0000-0000-0000-000000000001", device)
        assertTrue(auth!!.startsWith("Basic "))
        val sent = JsonParser.parseString(requestBody).asJsonObject.getAsJsonObject("settings")
        assertEquals("imperial", sent.getAsJsonObject("units_type").get("value").asString)
        assertEquals(1_600_000_000_000L, sent.getAsJsonObject("units_type").get("updatedAt").asLong)
        assertEquals(0L, sent.getAsJsonObject("currency_code").get("updatedAt").asLong)

        assertEquals(
            mapOf(
                "units_type" to SettingsSync.Entry("metric", 1_700_000_000_000),
                "theme_type" to SettingsSync.Entry("dark", 0),
            ),
            result.settings,
        )
        assertEquals(setOf("app_palette"), result.ignored)
        assertEquals(setOf("currency_code"), result.rejected)
    }

    @Test(expected = SyncHttpException::class)
    fun `an HTTP error throws`() {
        responseCode = 404
        responseBody = "not found"
        api().putSettings(emptyMap())
    }

    @Test
    fun `answer without ignored or rejected parses`() {
        val r = GarageSyncApi.parseSettings("""{"settings": {}}""")
        assertEquals(emptyMap<String, SettingsSync.Entry>(), r.settings)
        assertEquals(emptySet<String>(), r.ignored + r.rejected)
    }
}
