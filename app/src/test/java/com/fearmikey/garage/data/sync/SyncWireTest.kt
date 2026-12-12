package com.fearmikey.garage.data.sync

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.fearmikey.garage.ui.settings.isInsecurePublicUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncWireTest {
    private val fuelColumns = listOf(
        SyncWire.Column("id", "INTEGER", true, null, true),
        SyncWire.Column("vehicleId", "INTEGER", true, null, false),
        SyncWire.Column("date", "INTEGER", true, null, false),
        SyncWire.Column("mileage", "REAL", true, null, false),
        SyncWire.Column("isFullTank", "INTEGER", true, null, false),
        SyncWire.Column("fuelGrade", "TEXT", false, "NULL", false),
        SyncWire.Column("lubeLoggerSyncHash", "TEXT", false, "NULL", false),
        SyncWire.Column("uuid", "TEXT", true, "''", false),
        SyncWire.Column("updatedAt", "INTEGER", true, "0", false),
    )

    @Test
    fun localIdsStayOnTheDeviceAndTheVehicleTravelsByUuid() {
        val f = SyncWire.fields(mapOf("id" to 7L, "vehicleId" to 3L, "uuid" to "u", "updatedAt" to 5L, "mileage" to 1200.5, "fuelGrade" to null), "veh-uuid")
        assertEquals(setOf("mileage", "fuelGrade", "vehicleUuid"), f.keySet())
        assertEquals("veh-uuid", f.get("vehicleUuid").asString)
        assertTrue(f.get("fuelGrade").isJsonNull)
    }

    @Test
    fun serverValuesBecomeSqlValuesByColumnType() {
        // The browser editor sends booleans and whole numbers; Room stores 0/1 and REALs.
        val fields = JsonParser.parseString("""{"date": 1700000000000, "mileage": 12000, "isFullTank": true, "fuelGrade": "E10", "vehicleUuid": "v"}""").asJsonObject
        val v = SyncWire.columnValues(fields, fuelColumns, forInsert = false)
        assertEquals(1_700_000_000_000L, v["date"])
        assertEquals(12000.0, v["mileage"])
        assertEquals(1L, v["isFullTank"])
        assertEquals("E10", v["fuelGrade"])
        assertFalse("vehicleId" in v || "id" in v || "uuid" in v)
    }

    @Test
    fun insertFillsMissingNotNullColumnsButUpdateLeavesThemAlone() {
        val fields = JsonParser.parseString("""{"mileage": 5}""").asJsonObject
        val insert = SyncWire.columnValues(fields, fuelColumns, forInsert = true)
        assertEquals(0L, insert["date"])
        assertEquals(0L, insert["isFullTank"])
        assertFalse("fuelGrade" in insert) // nullable: left to its default
        val update = SyncWire.columnValues(fields, fuelColumns, forInsert = false)
        assertEquals(setOf("mileage"), update.keys)
    }

    @Test
    fun nullForANotNullColumnUsesItsDefault() {
        val cols = listOf(SyncWire.Column("attachments", "TEXT", true, "'[]'", false))
        val v = SyncWire.columnValues(JsonParser.parseString("""{"attachments": null}""").asJsonObject, cols, forInsert = false)
        assertEquals("[]", v["attachments"])
    }

    @Test
    fun referencedFilesCoverPhotoColumnsAndAttachments() {
        val f = JsonObject().apply {
            addProperty("imageUri", "car.jpg")
            addProperty("imageUri2", "../etc/passwd")
            addProperty("registrationImageUri2", "reg-back.jpg")
            add("insuranceImageUri", com.google.gson.JsonNull.INSTANCE)
            addProperty("attachments", """[{"filename":"r1.pdf","name":"invoice.pdf"},{"filename":"p1.jpg"}]""")
            addProperty("description", "not-a-file.jpg")
        }
        assertEquals(setOf("car.jpg", "reg-back.jpg", "r1.pdf", "p1.jpg"), SyncWire.referencedFiles(f))
    }

    @Test
    fun standardDocumentPdfsAreSyncedFiles() {
        // Registration, insurance and bill of sale slots can hold a PDF (issue #84).
        val f = JsonObject().apply {
            addProperty("registrationImageUri", "reg-front.pdf")
            addProperty("registrationImageUri2", "reg-back.jpg")
            addProperty("insuranceImageUri", "insurance.pdf")
            addProperty("purchaseImageUri", "bill-of-sale.pdf")
        }
        assertEquals(
            setOf("reg-front.pdf", "reg-back.jpg", "insurance.pdf", "bill-of-sale.pdf"),
            SyncWire.referencedFiles(f),
        )
    }

    @Test
    fun parentsArePushedBeforeChildren() {
        assertTrue(SyncWire.tableOrder("vehicles") < SyncWire.tableOrder("fuel_records"))
        assertEquals(Int.MAX_VALUE, SyncWire.tableOrder("lubelogger_pending_deletes"))
    }

    @Test
    fun plainHttpWarningOnlyForPublicAddresses() {
        assertTrue(isInsecurePublicUrl("http://garage.example.com"))
        assertFalse(isInsecurePublicUrl("https://garage.example.com"))
        assertFalse(isInsecurePublicUrl("http://192.168.50.10:30808"))
        assertFalse(isInsecurePublicUrl("http://nas.tail1234.ts.net"))
        assertFalse(isInsecurePublicUrl("http://100.101.102.103:8080"))
        assertTrue(isInsecurePublicUrl("http://172.32.0.1"))
    }
}
