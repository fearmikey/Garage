package com.fearmikey.garage.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.fearmikey.garage.data.importer.ImportPlan
import com.fearmikey.garage.data.local.GarageDatabase
import com.fearmikey.garage.data.local.dao.FuelDao
import com.fearmikey.garage.data.local.dao.MaintenanceDao
import com.fearmikey.garage.data.local.dao.VehicleDao
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.widget.WidgetRefresher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** File access and database writes for importing data exported by other apps (see data/importer). */
@Singleton
class DataImportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GarageDatabase,
    private val vehicleDao: VehicleDao,
    private val fuelDao: FuelDao,
    private val maintenanceDao: MaintenanceDao,
) {
    /** Reads a picked file. Exports from fuel apps are small; anything above [MAX_BYTES] is rejected. */
    suspend fun readFile(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        stream.use { input ->
            val bytes = input.readNBytesCompat(MAX_BYTES + 1)
            if (bytes.size > MAX_BYTES) throw IOException("File is larger than ${MAX_BYTES / 1_000_000} MB")
            bytes
        }
    }

    suspend fun existingFuel(vehicleId: Long): List<FuelRecord> = fuelDao.getRecordsForVehicle(vehicleId).first()

    suspend fun existingMaintenance(vehicleId: Long): List<MaintenanceRecord> =
        maintenanceDao.getRecordsForVehicleByDate(vehicleId).first()

    /**
     * Writes [plan] in one transaction. When [newVehicle] is given it is created first and every record is
     * attached to it. Returns the id of the vehicle the records went to.
     */
    suspend fun apply(plan: ImportPlan, vehicleId: Long, newVehicle: Vehicle?): Long {
        val targetId = database.withTransaction {
            val id = newVehicle?.let { vehicleDao.upsert(it) } ?: vehicleId
            plan.fuelRecords.forEach { fuelDao.upsert(it.copy(id = 0, vehicleId = id)) }
            plan.maintenanceRecords.forEach { maintenanceDao.upsert(it.copy(id = 0, vehicleId = id)) }
            id
        }
        WidgetRefresher.refresh(context)
        return targetId
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (total < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - total))
            if (read < 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_BYTES = 10_000_000
    }
}
