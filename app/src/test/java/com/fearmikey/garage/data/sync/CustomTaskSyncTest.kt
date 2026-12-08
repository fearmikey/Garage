package com.fearmikey.garage.data.sync

import com.fearmikey.garage.data.local.SyncSchema
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Garage Server sync of custom task names (issue #75): wire mapping, first-sync merge, feature gate. */
class CustomTaskSyncTest {
    private fun json(s: String): JsonObject = JsonParser.parseString(s).asJsonObject

    private fun task(uuid: String, name: String, category: String, updatedAt: Long = 1_000, deleted: Boolean = false) =
        MergeRecord(SyncSchema.CUSTOM_TASKS, uuid, updatedAt, deleted, json("""{"name":"$name","category":"$category","createdAt":5}"""))

    @Test
    fun customTasksAreAGlobalSyncedTable() {
        val t = SyncSchema.table(SyncSchema.CUSTOM_TASKS)
        assertFalse(t.hasVehicle)
        assertEquals(SyncSchema.Key.Random, t.key)
        assertEquals(42, t.since)
        assertTrue(SyncSchema.CUSTOM_TASKS in SyncSchema.TABLE_NAMES)
        // The 39 -> 40 migration only touches the tables that existed then.
        assertFalse(SyncSchema.tablesAt(40).any { it.name == SyncSchema.CUSTOM_TASKS })
        assertFalse(SyncSchema.migration39To40().any { "custom_tasks" in it })
    }

    @Test
    fun wireFieldsCarryNameCategoryAndCreatedAtWithoutVehicle() {
        val row = mapOf<String, Any?>("id" to 3L, "name" to "Manual transmission flush", "category" to "FLUIDS", "createdAt" to 5L, "uuid" to "u-1", "updatedAt" to 9L)
        val f = SyncWire.fields(row, vehicleUuid = null)
        assertEquals(setOf("name", "category", "createdAt"), f.keySet())

        val columns = listOf(
            SyncWire.Column("id", "INTEGER", true, null, true),
            SyncWire.Column("name", "TEXT", true, null, false),
            SyncWire.Column("category", "TEXT", true, null, false),
            SyncWire.Column("createdAt", "INTEGER", true, "0", false),
            SyncWire.Column("uuid", "TEXT", true, "''", false),
            SyncWire.Column("updatedAt", "INTEGER", true, "0", false),
        )
        assertEquals(
            mapOf("name" to "Manual transmission flush", "category" to "FLUIDS", "createdAt" to 5L),
            SyncWire.columnValues(f, columns, forInsert = true),
        )
        // A record from the server with only a name still inserts (category NOT NULL, no default).
        assertEquals("", SyncWire.columnValues(json("""{"name":"x"}"""), columns, forInsert = true)["category"])
    }

    @Test
    fun firstSyncMergeMatchesCustomTasksByCategoryAndNameIgnoringCase() {
        val local = listOf(
            task("L1", "manual  Transmission flush", "FLUIDS"),
            task("L2", "Clutch fluid", "FLUIDS"),
            task("L3", "Headlight restore", "ELECTRICAL"),
        )
        val server = listOf(
            task("S1", "Manual transmission flush", "FLUIDS", updatedAt = 2_000),
            task("S3", "Headlight restore", "BODY"), // same name, other category: a different task
        )
        val plan = SyncMerge.plan(local, server)
        assertEquals("S1", plan.renames[SyncSchema.CUSTOM_TASKS to "L1"])
        assertEquals(MergeWinner.SERVER, plan.match(SyncSchema.CUSTOM_TASKS, "S1")!!.winner)
        assertNull(plan.renames[SyncSchema.CUSTOM_TASKS to "L2"])
        assertNull(plan.renames[SyncSchema.CUSTOM_TASKS to "L3"])
        assertNull(plan.match(SyncSchema.CUSTOM_TASKS, "S3"))
    }

    @Test
    fun eachServerTaskMatchesOneLocalTaskAndTombstonesDontMatchByName() {
        val plan = SyncMerge.plan(
            listOf(task("L1", "Fork seals", "SUSPENSION"), task("L2", "fork seals", "SUSPENSION"), task("L3", "Gone", "OTHER")),
            listOf(task("S1", "Fork seals", "SUSPENSION"), task("S2", "Gone", "OTHER", deleted = true)),
        )
        assertEquals("S1", plan.renames[SyncSchema.CUSTOM_TASKS to "L1"])
        assertNull(plan.renames[SyncSchema.CUSTOM_TASKS to "L2"])
        assertNull(plan.renames[SyncSchema.CUSTOM_TASKS to "L3"])
    }

    @Test
    fun customTasksOnlySyncWhenTheServerListsTheFeature() {
        assertEquals(setOf(SyncSchema.CUSTOM_TASKS), GarageSyncRepository.unsupportedTables(setOf("appearance", "settings")))
        assertEquals(emptySet<String>(), GarageSyncRepository.unsupportedTables(setOf("settings", GarageSyncRepository.FEATURE_CUSTOM_TASKS)))
        assertEquals("customTasks", GarageSyncRepository.FEATURE_CUSTOM_TASKS)
    }
}
