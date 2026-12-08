package com.fearmikey.garage.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.TorqueSpec
import com.fearmikey.garage.data.local.entity.Vehicle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * MIGRATION_39_40 on Android's SQLite through Room (which validates the v40 schema on open), then
 * the sync triggers driven by the real generated DAO code (Upsert, Update, REPLACE insert, Delete).
 */
@RunWith(AndroidJUnit4::class)
class SyncMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "migration-test-39-40.db"

    @Before
    fun setUp() {
        context.deleteDatabase(dbName)
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(dbName), null).use { db ->
            MaintenanceAttachmentsMigrationTest.V38_SCHEMA.forEach(db::execSQL)
            MaintenanceAttachmentsMigrationTest.V38_DATA.forEach(db::execSQL)
            db.execSQL("INSERT INTO vehicle_specs (vehicleId, customSpecs) VALUES (1, '[]')")
            db.execSQL("INSERT INTO torque_specs (id, vehicleId, component, notes) VALUES (5, 1, 'Lug nuts', '')")
            db.version = 38
        }
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun migratesBackfillsAndTracksDaoWrites() = runBlocking {
        val room = Room.databaseBuilder(context, GarageDatabase::class.java, dbName)
            .addMigrations(*ALL_MANUAL_MIGRATIONS)
            .addCallback(SyncDatabaseCallback)
            .build()
        try {
            val db = room.openHelper.writableDatabase
            assertEquals(GARAGE_DATABASE_VERSION, db.version)
            val civic = room.vehicleDao().getVehicleByIdOnce(1)!!
            assertEquals(36, civic.uuid.length)
            assertEquals(civic.uuid, db.str("SELECT uuid FROM vehicle_specs WHERE vehicleId = 1"))
            assertEquals(0L, db.long("SELECT COUNT(*) FROM maintenance_records WHERE uuid = ''"))
            assertEquals(0L, db.long("SELECT COUNT(*) FROM sync_outbox"))

            // New vehicle through @Upsert: key + stamp + outbox.
            val id = room.vehicleDao().upsert(Vehicle(make = "Mazda", model = "MX-5"))
            val mazda = room.vehicleDao().getVehicleByIdOnce(id)!!
            assertEquals(36, mazda.uuid.length)
            assertNotEquals(civic.uuid, mazda.uuid)
            assertTrue(mazda.updatedAt > 0)

            // @Update with a stale object keeps the uuid and raises updatedAt.
            room.vehicleDao().update(mazda.copy(trim = "RF", updatedAt = 0))
            val edited = room.vehicleDao().getVehicleByIdOnce(id)!!
            assertEquals(mazda.uuid, edited.uuid)
            assertTrue(edited.updatedAt > mazda.updatedAt)

            // REPLACE insert of a freshly built entity keeps the row's identity.
            val torqueUuid = db.str("SELECT uuid FROM torque_specs WHERE id = 5")
            room.knowledgeDao().insertTorqueSpec(TorqueSpec(id = 5, vehicleId = 1, component = "Lug nuts", torqueNm = 108f, torqueFtLbs = 80f, notes = ""))
            assertEquals(torqueUuid, db.str("SELECT uuid FROM torque_specs WHERE id = 5"))
            assertEquals(0L, db.long("SELECT COUNT(*) FROM sync_tombstones"))

            room.fuelDao().upsert(FuelRecord(vehicleId = id, date = 1, mileage = 10.0, gallons = 1.0, totalCost = 3.0, pricePerGallon = 3.0))
            assertEquals(3L, db.long("SELECT COUNT(*) FROM sync_outbox"))

            // Deleting a vehicle tombstones it and its cascaded fuel record.
            room.vehicleDao().delete(edited)
            assertEquals(listOf("fuel_records", "vehicles"), db.strings("SELECT tbl FROM sync_tombstones ORDER BY tbl"))
        } finally {
            room.close()
        }
    }

    private fun SupportSQLiteDatabase.long(sql: String): Long = query(sql).use { it.moveToFirst(); it.getLong(0) }
    private fun SupportSQLiteDatabase.str(sql: String): String = query(sql).use { it.moveToFirst(); it.getString(0) }
    private fun SupportSQLiteDatabase.strings(sql: String): List<String> =
        query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
}
