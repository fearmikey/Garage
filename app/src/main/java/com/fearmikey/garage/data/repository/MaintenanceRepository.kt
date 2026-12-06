package com.fearmikey.garage.data.repository

import android.net.Uri
import androidx.room.withTransaction
import com.fearmikey.garage.data.local.GarageDatabase
import com.fearmikey.garage.data.local.dao.IgnoredMaintenanceRuleDao
import com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao
import com.fearmikey.garage.data.local.dao.MaintenanceDao
import com.fearmikey.garage.data.local.entity.IgnoredMaintenanceRule
import com.fearmikey.garage.data.local.entity.LubeLoggerPendingDelete
import com.fearmikey.garage.data.local.entity.LubeLoggerRecordType
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class MaintenanceSortOrder { DATE, MILEAGE }

@Singleton
class MaintenanceRepository @Inject constructor(
    private val maintenanceDao: MaintenanceDao,
    private val ignoredMaintenanceRuleDao: IgnoredMaintenanceRuleDao? = null,
    private val imageStorageManager: ImageStorageManager? = null,
    private val pendingDeleteDao: LubeLoggerPendingDeleteDao? = null,
    private val database: GarageDatabase? = null,
) {
    fun getRecordsForVehicle(
        vehicleId: Long,
        sortOrder: MaintenanceSortOrder = MaintenanceSortOrder.DATE,
    ): Flow<List<MaintenanceRecord>> = when (sortOrder) {
        MaintenanceSortOrder.DATE -> maintenanceDao.getRecordsForVehicleByDate(vehicleId)
        MaintenanceSortOrder.MILEAGE -> maintenanceDao.getRecordsForVehicleByMileage(vehicleId)
    }

    fun getLatestMileageForVehicle(vehicleId: Long): Flow<Double?> =
        maintenanceDao.getLatestMileageForVehicle(vehicleId)

    fun getIgnoredRulesForVehicle(vehicleId: Long): Flow<List<IgnoredMaintenanceRule>> =
        ignoredMaintenanceRuleDao?.getIgnoredRulesForVehicle(vehicleId) ?: flowOf(emptyList())

    suspend fun ignoreRule(vehicleId: Long, taskName: String) {
        ignoredMaintenanceRuleDao?.ignoreRule(IgnoredMaintenanceRule(vehicleId = vehicleId, taskName = taskName))
    }

    suspend fun unignoreRule(vehicleId: Long, taskName: String) {
        ignoredMaintenanceRuleDao?.unignoreRule(vehicleId, taskName)
    }

    fun imageFileFor(filename: String): File? = imageStorageManager?.imageFile(filename)

    /**
     * Saves [record]. [newPickedFiles] (images or PDFs from the document picker) are copied into
     * app storage and appended to its attachments. [removedAttachments] are files the user
     * removed in the editor: they are deleted from storage once the record no longer lists them.
     */
    suspend fun saveRecord(
        record: MaintenanceRecord,
        newPickedFiles: List<Uri> = emptyList(),
        removedAttachments: List<MaintenanceAttachment> = emptyList(),
    ): Long {
        val storage = imageStorageManager
        val added = if (storage == null) emptyList() else newPickedFiles.mapNotNull { uri ->
            try {
                MaintenanceAttachment(
                    filename = storage.copyPickedFileToInternalStorage(uri),
                    name = storage.displayNameOf(uri),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // Unreadable pick (revoked grant, undecodable image): skip just that file.
            }
        }
        val finalRecord = if (added.isEmpty()) record else record.copy(attachments = record.attachments + added)
        val id = maintenanceDao.upsert(finalRecord)
        val kept = finalRecord.attachments.map { it.filename }.toSet()
        removedAttachments.filter { it.filename !in kept }.forEach { imageStorageManager?.deleteImage(it.filename) }
        return id
    }

    suspend fun deleteRecord(record: MaintenanceRecord) {
        if (database != null) {
            database.withTransaction {
                if (record.lubeLoggerId != null && record.lubeLoggerRecordType != null && pendingDeleteDao != null) {
                    pendingDeleteDao.insert(
                        LubeLoggerPendingDelete(
                            type = record.lubeLoggerRecordType,
                            lubeLoggerId = record.lubeLoggerId,
                            lubeLoggerVehicleId = record.vehicleId
                        )
                    )
                }
                maintenanceDao.delete(record)
            }
        } else {
            maintenanceDao.delete(record)
        }
        deleteAttachmentFiles(record)
    }

    /** Deletes a record that was already deleted in LubeLogger, without queuing a server delete. */
    suspend fun deleteRecordFromSync(record: MaintenanceRecord) {
        maintenanceDao.delete(record)
        deleteAttachmentFiles(record)
    }

    private fun deleteAttachmentFiles(record: MaintenanceRecord) {
        record.attachments.forEach { imageStorageManager?.deleteImage(it.filename) }
    }
}
