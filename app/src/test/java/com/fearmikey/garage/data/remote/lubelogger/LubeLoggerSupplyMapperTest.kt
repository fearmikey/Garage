package com.fearmikey.garage.data.remote.lubelogger

import com.fearmikey.garage.data.local.entity.SupplyRecord
import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class LubeLoggerSupplyMapperTest {

    private val purchaseDate = Calendar.getInstance().apply {
        set(2025, Calendar.MARCH, 3, 12, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private val supply = SupplyRecord(
        id = 7,
        vehicleId = 3,
        description = " Oil filter ",
        partNumber = "PF48",
        supplier = "AutoZone",
        quantity = 2.0,
        cost = 17.98,
        date = purchaseDate,
        notes = "Box of two",
        lubeLoggerId = 42,
    )

    @Test
    fun `supply maps to LubeLogger dto with invariant numbers`() {
        val dto = supply.toLubeLoggerSupplyDto(lubeLoggerVehicleId = 9)

        assertEquals("42", dto.id)
        assertEquals("9", dto.vehicleId)
        assertEquals("2025-03-03", dto.date)
        assertEquals("Oil filter", dto.description)
        assertEquals("PF48", dto.partNumber)
        assertEquals("AutoZone", dto.partSupplier)
        assertEquals("2.00", dto.partQuantity)
        assertEquals("17.98", dto.cost)
        assertEquals("Box of two", dto.notes)
    }

    @Test
    fun `dto round trip keeps the fingerprint and the local id`() {
        val dto = supply.toLubeLoggerSupplyDto(lubeLoggerVehicleId = 9)
        val pulled = dto.toSupplyRecord(localVehicleId = 3, existing = supply)!!

        assertEquals(supply.id, pulled.id)
        assertEquals(42, pulled.lubeLoggerId)
        assertEquals(supply.syncFingerprint(), pulled.syncFingerprint())
    }

    @Test
    fun `server supply with string numbers and US date is parsed`() {
        val dto = LubeLoggerSupplyRecordDto(
            id = "15",
            date = "03/03/2025",
            description = "Coolant",
            partQuantity = "1.5",
            cost = "1,024.50",
        )

        val local = dto.toSupplyRecord(localVehicleId = 3)!!

        assertEquals(0L, local.id)
        assertEquals("Coolant", local.description)
        assertEquals("", local.partNumber)
        assertEquals(1.5, local.quantity, 0.0)
        assertEquals(1024.5, local.cost, 0.0)
        assertEquals("2025-03-03", formatDate(local.date))
    }

    @Test
    fun `supply without a usable id is skipped`() {
        assertNull(LubeLoggerSupplyRecordDto(id = null, description = "x").toSupplyRecord(1))
        assertNull(LubeLoggerSupplyRecordDto(id = "0", description = "x").toSupplyRecord(1))
    }

    @Test
    fun `quantity change alters the fingerprint`() {
        // LubeLogger lowers the quantity when a supply is used in a record; Garage must pull that.
        assertNotEquals(supply.syncFingerprint(), supply.copy(quantity = 1.0).syncFingerprint())
    }

    // --- Links (LubeLogger keeps them in `files`, next to uploaded documents) ------------------

    private fun file(name: String, location: String) =
        JsonObject().apply { addProperty("name", name); addProperty("location", location) }

    private val manual = file("Instructions.pdf", "/documents/abc.pdf")
    private val shopLink = file("Shop page", "https://example.com/pf48")

    @Test
    fun `link added in LubeLogger is pulled and changes the fingerprint`() {
        val server = supply.toLubeLoggerSupplyDto(9).copy(files = listOf(manual, shopLink))

        val pulled = server.toSupplyRecord(localVehicleId = 3, existing = supply)!!

        assertEquals("https://example.com/pf48", pulled.productUrl)
        assertNotEquals(supply.syncFingerprint(), pulled.syncFingerprint())
    }

    @Test
    fun `uploaded documents are not links`() {
        val server = supply.toLubeLoggerSupplyDto(9).copy(files = listOf(manual))
        assertEquals("", server.toSupplyRecord(3, supply)!!.productUrl)
    }

    @Test
    fun `supply without a link keeps the pre-link fingerprint`() {
        assertEquals("2025-03-03|Oil filter|PF48|AutoZone|2.00|17.98|Box of two", supply.syncFingerprint())
    }

    @Test
    fun `new link is added next to the server's documents`() {
        val server = LubeLoggerSupplyRecordDto(id = "42", files = listOf(manual))

        val dto = supply.copy(productUrl = " https://example.com/pf48 ").toLubeLoggerSupplyDto(9, server)

        assertEquals(2, dto.files!!.size)
        assertEquals(manual, dto.files!![0])
        assertEquals("https://example.com/pf48", dto.files!![1].get("location").asString)
        assertEquals("https://example.com/pf48", dto.toSupplyRecord(3)!!.productUrl)
    }

    @Test
    fun `changed link keeps its LubeLogger name and other files`() {
        val second = file("Forum thread", "https://example.com/forum")
        val server = LubeLoggerSupplyRecordDto(id = "42", files = listOf(manual, shopLink, second))

        val dto = supply.copy(productUrl = "https://example.com/new").toLubeLoggerSupplyDto(9, server)

        assertEquals(listOf(manual, file("Shop page", "https://example.com/new"), second), dto.files)
        // The server's own objects are never modified.
        assertEquals("https://example.com/pf48", shopLink.get("location").asString)
    }

    @Test
    fun `unchanged link and cleared link`() {
        val server = LubeLoggerSupplyRecordDto(id = "42", files = listOf(manual, shopLink))

        assertEquals(listOf(manual, shopLink), supply.copy(productUrl = "https://example.com/pf48").toLubeLoggerSupplyDto(9, server).files)
        assertEquals(listOf(manual), supply.toLubeLoggerSupplyDto(9, server).files)
        assertNull(supply.toLubeLoggerSupplyDto(9).files)
    }

    @Test
    fun `link removed in LubeLogger is removed from a synced supply only`() {
        val server = supply.toLubeLoggerSupplyDto(9)
        val withLink = supply.copy(productUrl = "https://example.com/pf48")

        assertEquals("", server.toSupplyRecord(3, existing = withLink)!!.productUrl)
        // Not synced yet: the server can't know the link, so linking the two keeps it.
        assertEquals("https://example.com/pf48", server.toSupplyRecord(3, existing = withLink.copy(lubeLoggerId = null))!!.productUrl)
    }
}
