package com.fearmikey.garage.notification.lubelogger

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.fearmikey.garage.R
import com.fearmikey.garage.data.local.dao.LubeLoggerPendingDeleteDao
import com.fearmikey.garage.data.local.dao.VehicleRegistrationDao
import com.fearmikey.garage.data.local.entity.VehicleRegistrationInsurance
import com.fearmikey.garage.data.local.entity.ChargingRecord
import com.fearmikey.garage.data.local.entity.LubeLoggerPendingDelete
import com.fearmikey.garage.data.local.entity.LubeLoggerRecordType
import com.fearmikey.garage.data.local.entity.MaintenanceAttachment
import com.fearmikey.garage.data.remote.lubelogger.LubeLoggerServerFile
import com.fearmikey.garage.data.remote.lubelogger.attachmentMimeType
import com.fearmikey.garage.data.remote.lubelogger.filesWithUploads
import com.fearmikey.garage.data.remote.lubelogger.mergeAttachmentSyncResult
import com.fearmikey.garage.data.remote.lubelogger.planAttachmentSync
import com.fearmikey.garage.data.remote.lubelogger.toServerFileOrNull
import com.fearmikey.garage.data.remote.lubelogger.uploadFileName
import com.fearmikey.garage.data.remote.lubelogger.withDownloadedAttachment
import com.fearmikey.garage.data.remote.lubelogger.withUploadedAttachments
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.remote.lubelogger.LubeLoggerApiFactory
import com.fearmikey.garage.data.remote.lubelogger.LubeLoggerApiService
import com.fearmikey.garage.data.remote.lubelogger.LubeLoggerCredentialsManager
import com.fearmikey.garage.data.remote.lubelogger.LubeLoggerExtraFieldDto
import com.fearmikey.garage.data.remote.lubelogger.LubeLoggerOperationResponse
import com.fearmikey.garage.data.remote.lubelogger.LubeLoggerVehicleDto
import com.fearmikey.garage.data.remote.lubelogger.LubeLoggerVehicleImportDto
import com.fearmikey.garage.data.remote.lubelogger.cleanLegacyTaskSuffix
import com.fearmikey.garage.data.remote.lubelogger.createLubeLoggerOdometerDto
import com.fearmikey.garage.data.remote.lubelogger.describeLubeLoggerFailure
import com.fearmikey.garage.data.remote.lubelogger.describesSameWorkAs
import com.fearmikey.garage.data.remote.lubelogger.isPushable
import com.fearmikey.garage.data.remote.lubelogger.mergePurchaseInfo
import com.fearmikey.garage.data.remote.lubelogger.parseDateToEpochMillisOrNull
import com.fearmikey.garage.data.remote.lubelogger.purchaseInfo
import com.fearmikey.garage.data.remote.lubelogger.purchasePriceFormValue
import com.fearmikey.garage.data.remote.lubelogger.toLubeLoggerNoteDto
import com.fearmikey.garage.data.remote.lubelogger.toVehicleNote
import com.fearmikey.garage.data.remote.lubelogger.describeLubeLoggerHttpFailure
import com.fearmikey.garage.data.remote.lubelogger.estimateMileageAtDate
import com.fearmikey.garage.data.remote.lubelogger.flattenJsonToFormFields
import com.fearmikey.garage.data.remote.lubelogger.isOdometerCheckIn
import com.fearmikey.garage.data.remote.lubelogger.mergeVehicleSyncDetails
import com.fearmikey.garage.data.remote.lubelogger.parseLubeLoggerInt
import com.fearmikey.garage.data.remote.lubelogger.syncDetails
import com.fearmikey.garage.data.remote.lubelogger.syncFingerprint
import com.fearmikey.garage.data.remote.lubelogger.syncLubeLoggerRecords
import com.fearmikey.garage.data.remote.lubelogger.syncablePlate
import com.fearmikey.garage.data.remote.lubelogger.toChargingRecord
import com.fearmikey.garage.data.remote.lubelogger.toFuelRecord
import com.fearmikey.garage.data.remote.lubelogger.toLubeLoggerDto
import com.fearmikey.garage.data.remote.lubelogger.toLubeLoggerOdometerDto
import com.fearmikey.garage.data.remote.lubelogger.toLubeLoggerRepairDto
import com.fearmikey.garage.data.remote.lubelogger.toLubeLoggerUpgradeDto
import com.fearmikey.garage.data.remote.lubelogger.toMaintenanceRecord
import com.fearmikey.garage.data.remote.lubelogger.toModificationRecord
import com.fearmikey.garage.data.remote.lubelogger.toLubeLoggerSupplyDto
import com.fearmikey.garage.data.remote.lubelogger.toSupplyRecord
import com.fearmikey.garage.data.remote.lubelogger.toOdometerCheckIn
import com.fearmikey.garage.data.remote.lubelogger.withServerNotesIfBlank
import com.fearmikey.garage.data.remote.lubelogger.toUpdateDto
import com.fearmikey.garage.data.remote.lubelogger.withSyncDetails
import com.fearmikey.garage.data.repository.ChargingRepository
import com.fearmikey.garage.data.repository.FuelRepository
import com.fearmikey.garage.data.repository.ImageStorageManager
import com.fearmikey.garage.data.repository.KnowledgeRepository
import com.fearmikey.garage.data.repository.MaintenanceRepository
import com.fearmikey.garage.data.repository.ModificationRepository
import com.fearmikey.garage.data.repository.SupplyRepository
import com.fearmikey.garage.data.repository.VehicleRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import retrofit2.Response
import kotlin.math.abs

@HiltWorker
class LubeLoggerSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val apiFactory: LubeLoggerApiFactory,
    private val credentialsManager: LubeLoggerCredentialsManager,
    private val vehicleRepository: VehicleRepository,
    private val fuelRepository: FuelRepository,
    private val chargingRepository: ChargingRepository,
    private val maintenanceRepository: MaintenanceRepository,
    private val modificationRepository: ModificationRepository,
    private val supplyRepository: SupplyRepository,
    private val knowledgeRepository: KnowledgeRepository,
    private val pendingDeleteDao: LubeLoggerPendingDeleteDao,
    private val registrationDao: VehicleRegistrationDao,
    private val imageStorageManager: ImageStorageManager,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!credentialsManager.isConfigured() || !credentialsManager.isSyncEnabled()) {
            return Result.success()
        }

        val api = apiFactory.createApiService()
            ?: return fail(applicationContext.getString(R.string.lubelogger_error_invalid_url), retry = false)

        // Several triggers (periodic, immediate, auto-backup, "Sync now") can start this worker at
        // the same time; running them concurrently pushes the same unsynced record more than once.
        return syncMutex.withLock {
            isRunning = true
            // Edits saved from here on are picked up by this run or the one queued behind it.
            followUpQueued.set(false)
            try {
                credentialsManager.markSyncStarted()
                sync(api)
            } finally {
                isRunning = false
            }
        }
    }

    /** Records a failed sync so Settings can show it, and returns the matching worker result. */
    private fun fail(message: String, retry: Boolean): Result {
        credentialsManager.markSyncFailed(message)
        val data = workDataOf(KEY_ERROR to message)
        // Retrying a manual "Sync now" leaves the button spinning for minutes; fail it right away
        // instead. Periodic syncs still retry with backoff.
        return if (retry && !tags.contains(TAG_MANUAL)) Result.retry() else Result.failure(data)
    }

    private suspend fun sync(api: LubeLoggerApiService): Result {
        try {
            // 1. Fetch remote vehicles to build/update mappings
            val vehiclesResponse = api.getVehicles()
            if (vehiclesResponse.code() == 401 || vehiclesResponse.code() == 403) {
                // Bad credentials won't fix themselves; retrying just hammers the server.
                Log.w(TAG, "LubeLogger rejected credentials (HTTP ${vehiclesResponse.code()})")
                return fail(describeLubeLoggerHttpFailure(vehiclesResponse.code()), retry = false)
            }
            if (!vehiclesResponse.isSuccessful) {
                return fail(describeLubeLoggerHttpFailure(vehiclesResponse.code()), retry = true)
            }

            var remoteVehicles = vehiclesResponse.body() ?: emptyList()
            var localVehicles = vehicleRepository.getAllVehicles().first()

            // A) PUSH LOCAL VEHICLES TO LUBELOGGER IF NOT MAPPED / NOT MATCHED
            for (local in localVehicles) {
                if (credentialsManager.getVehicleMapping(local.id) != null) continue

                // Check if any unmapped remote vehicle matches by unique VIN or License Plate
                val match = remoteVehicles.find { remote ->
                    val isRemoteMapped = localVehicles.any { credentialsManager.getVehicleMapping(it.id) == remote.id }
                    !isRemoteMapped && vehiclesMatch(local, remote)
                }

                if (match != null) {
                    credentialsManager.saveVehicleMapping(local.id, match.id)
                } else if (local.year != null && local.make.isNotBlank() && local.model.isNotBlank()) {
                    val localRegistration = registrationDao.getByVehicleId(local.id).first()
                    // The VIN goes in LubeLogger's "VIN" extra field, never the plate; "N/A" is the
                    // placeholder LubeLogger needs when the plate is unknown.
                    val plateToUse = localRegistration?.licensePlate?.trim()?.takeIf { it.isNotBlank() } ?: "N/A"
                    val vin = local.vin.trim().uppercase()
                    // The fuel type decides how LubeLogger reads fuel records (kWh vs. gallons/litres)
                    // and can't be changed back to Gasoline through the API, so set it up front.
                    val specs = vehicleRepository.getVehicleSpecsOnce(local.id)
                    val fuelType = when {
                        local.isPureEv(specs) -> "Electric"
                        specs?.fuelType?.contains("diesel", ignoreCase = true) == true -> "Diesel"
                        else -> "Gasoline"
                    }

                    val importDto = LubeLoggerVehicleImportDto(
                        year = local.year.toString(),
                        make = local.make,
                        model = local.model,
                        licensePlate = plateToUse,
                        fuelType = fuelType,
                        extraFields = if (vin.isNotBlank()) {
                            listOf(LubeLoggerExtraFieldDto(LubeLoggerVehicleDto.VIN_FIELD_NAME, vin, false, 0))
                        } else {
                            emptyList()
                        },
                    )
                    val createResp = api.addVehicle(importDto)
                    if (createResp.isSuccessful) {
                        createResp.body()?.additionalData?.recordId?.let { newRemoteId ->
                            credentialsManager.saveVehicleMapping(local.id, newRemoteId)
                        }
                    }
                }
            }

            // Refetch remote and local vehicles after auto-creation
            val updatedRemoteVehiclesResponse = api.getVehicles()
            if (updatedRemoteVehiclesResponse.isSuccessful) {
                remoteVehicles = updatedRemoteVehiclesResponse.body() ?: emptyList()
            }
            localVehicles = vehicleRepository.getAllVehicles().first()

            // B) PULL REMOTE VEHICLES FROM LUBELOGGER IF NOT IN GARAGE
            for (remote in remoteVehicles) {
                val isMapped = localVehicles.any { local ->
                    credentialsManager.getVehicleMapping(local.id) == remote.id
                }

                if (!isMapped && remote.year != null && !remote.make.isNullOrBlank() && !remote.model.isNullOrBlank()) {
                    val existingMatch = localVehicles.find { local ->
                        credentialsManager.getVehicleMapping(local.id) == null && vehiclesMatch(local, remote)
                    }

                    if (existingMatch != null) {
                        credentialsManager.saveVehicleMapping(existingMatch.id, remote.id)
                        continue
                    }

                    val remoteVin = remote.findVin().orEmpty()
                    val remoteTrim = remote.matchingExtraFields(
                        com.fearmikey.garage.data.remote.lubelogger.VehicleSyncDetails.TRIM_FIELD_NAME
                    ).firstOrNull()?.value?.trim().orEmpty()
                    val remotePlate = remote.syncablePlate(remoteVin.ifBlank { null })?.trim().orEmpty()
                    val remotePurchasedNew = remote.findPurchasedNew() ?: false
                    val remoteInitialMileage = remote.findPurchaseOdometer()

                    val newVehicle = Vehicle(
                        year = remote.year,
                        make = remote.make.orEmpty(),
                        model = remote.model.orEmpty(),
                        trim = remoteTrim,
                        vin = remoteVin,
                        purchasedNew = remotePurchasedNew,
                        initialMileage = remoteInitialMileage?.let {
                            com.fearmikey.garage.data.remote.lubelogger.fromLubeLoggerOdometer(it, credentialsManager.getUnitSystem().equals("metric", ignoreCase = true))
                        },
                    )
                    val newLocalId = vehicleRepository.saveVehicle(newVehicle)
                    credentialsManager.saveVehicleMapping(newLocalId, remote.id)

                    if (remotePlate.isNotBlank()) {
                        registrationDao.upsert(
                            VehicleRegistrationInsurance(
                                vehicleId = newLocalId,
                                licensePlate = remotePlate,
                            )
                        )
                    }
                }
            }

            // Refetch local vehicles to ensure all mapped vehicles participate in record sync
            localVehicles = vehicleRepository.getAllVehicles().first()

            val unitSystem = credentialsManager.getUnitSystem()

            for (mappedLocal in localVehicles) {
                val mappedId = credentialsManager.getVehicleMapping(mappedLocal.id) ?: continue
                val remoteVehicle = remoteVehicles.find { it.id == mappedId }

                // Two-way sync of VIN / purchase condition / purchase mileage.
                val local = remoteVehicle?.let { syncVehicleDetails(api, mappedLocal, it, unitSystem) } ?: mappedLocal

                remoteVehicle?.let { syncPurchaseInfo(api, local.id, mappedId, it) }
                syncVehicleImage(api, local, mappedId, remoteVehicle)

                cleanUpLegacyMaintenanceRecords(local.id)
                moveRecordsBetweenServiceAndRepair(api, local.id)

                val pendingDeletes = pendingDeleteDao.getPendingDeletesForVehicleSync(local.id)
                if (remoteVehicle?.isElectric == true || local.isPureEv()) {
                    syncChargingRecords(api, local.id, mappedId, unitSystem, pendingDeletes)
                } else {
                    syncGasRecords(api, local.id, mappedId, unitSystem, pendingDeletes)
                }
                syncServiceRecords(api, local.id, mappedId, unitSystem, pendingDeletes)
                syncRepairRecords(api, local.id, mappedId, unitSystem, pendingDeletes)
                syncServiceAttachments(api, local.id, mappedId, unitSystem)
                syncRepairAttachments(api, local.id, mappedId, unitSystem)
                syncUpgradeRecords(api, local.id, mappedId, unitSystem, pendingDeletes)
                syncSupplyRecords(api, local.id, mappedId, pendingDeletes)
                syncNotes(api, local.id, mappedId, pendingDeletes)
                syncOdometerRecords(api, local.id, mappedId, unitSystem, pendingDeletes)
            }
            credentialsManager.markSyncSucceeded()
            return Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // A newer sync request replaced this one; unsynced records are reconciled next run.
            credentialsManager.markSyncCancelled()
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "LubeLogger sync failed", e)
            return fail(describeLubeLoggerFailure(e), retry = true)
        }
    }

    // ---------------------------------------------------------------------
    // Per-type record sync (see LubeLoggerRecordSync.kt for the three-way merge)
    // ---------------------------------------------------------------------

    private suspend fun syncGasRecords(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        unitSystem: String,
        pendingDeletes: List<LubeLoggerPendingDelete>,
    ) {
        // Only sync when the server list loaded; an error must never look like "everything was deleted".
        val remoteRecords = api.getGasRecords(mappedId).bodyIfSuccessful()?.filter { (it.id ?: 0) > 0 } ?: return
        val localRecords = fuelRepository.getRecordsForVehicle(localVehicleId).first()

        syncLubeLoggerRecords(
            localRecords = localRecords,
            remoteRecords = remoteRecords,
            pendingDeletes = pendingDeletes.filter { it.type == LubeLoggerRecordType.FUEL },
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { it.id ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint(unitSystem) },
            getRemoteFingerprint = { it.toFuelRecord(localVehicleId, unitSystem)?.syncFingerprint(unitSystem).orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerDto(mappedId, unitSystem, remote) },
            toLocal = { dto, existing -> dto.toFuelRecord(localVehicleId, unitSystem, existing) },
            isSameReadingAs = { local, remote ->
                isSameFuelReading(local.mileage, local.date, remote.toFuelRecord(localVehicleId, unitSystem))
            },
            addLocal = { fuelRepository.saveRecord(it) },
            updateLocal = { fuelRepository.saveRecord(it) },
            deleteLocal = { fuelRepository.deleteRecordFromSync(it) },
            addRemote = { api.addGasRecord(mappedId, it).recordIdOrNull() },
            updateRemote = { api.updateGasRecord(it).isOperationSuccess },
            deleteRemote = { api.deleteGasRecord(it).isDeleted },
            onPendingDeleteProcessed = { pendingDeleteDao.delete(it.id) },
            withSyncState = { local, remoteId, hash -> local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash) },
            onDeletesSkipped = ::logSkippedDeletes,
        )
    }

    private suspend fun syncServiceRecords(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        unitSystem: String,
        pendingDeletes: List<LubeLoggerPendingDelete>,
    ) {
        val remoteRecords = api.getServiceRecords(mappedId).bodyIfSuccessful()?.filter { (it.id ?: 0) > 0 } ?: return
        val localRecords = maintenanceRepository.getRecordsForVehicle(localVehicleId).first()
            .filter { it.effectiveRecordType == LubeLoggerRecordType.SERVICE }

        syncLubeLoggerRecords(
            localRecords = localRecords,
            remoteRecords = remoteRecords,
            pendingDeletes = pendingDeletes.filter { it.type == LubeLoggerRecordType.SERVICE },
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { it.id ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint(unitSystem) },
            getRemoteFingerprint = { it.toMaintenanceRecord(localVehicleId, unitSystem)?.syncFingerprint(unitSystem).orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerDto(mappedId, unitSystem, remote) },
            toLocal = { dto, existing -> dto.toMaintenanceRecord(localVehicleId, unitSystem, existing) },
            isSameReadingAs = { local, remote ->
                isSameMaintJob(local, remote.toMaintenanceRecord(localVehicleId, unitSystem))
            },
            addLocal = { maintenanceRepository.saveRecord(it) },
            updateLocal = { maintenanceRepository.saveRecord(it) },
            deleteLocal = { maintenanceRepository.deleteRecordFromSync(it) },
            addRemote = { api.addServiceRecord(mappedId, it).recordIdOrNull() },
            updateRemote = { api.updateServiceRecord(it).isOperationSuccess },
            deleteRemote = { api.deleteServiceRecord(it).isDeleted },
            onPendingDeleteProcessed = { pendingDeleteDao.delete(it.id) },
            withSyncState = { local, remoteId, hash ->
                local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash, lubeLoggerRecordType = LubeLoggerRecordType.SERVICE)
            },
            onDeletesSkipped = ::logSkippedDeletes,
            mergeBeforeOverwrite = { local, remote -> local.withServerNotesIfBlank(remote.notes) },
            // Attachments are mirrored afterwards by syncServiceAttachments.
        )
    }

    private suspend fun syncRepairRecords(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        unitSystem: String,
        pendingDeletes: List<LubeLoggerPendingDelete>,
    ) {
        val remoteRecords = api.getRepairRecords(mappedId).bodyIfSuccessful()?.filter { (it.id ?: 0) > 0 } ?: return
        val localRecords = maintenanceRepository.getRecordsForVehicle(localVehicleId).first()
            .filter { it.effectiveRecordType == LubeLoggerRecordType.REPAIR }

        syncLubeLoggerRecords(
            localRecords = localRecords,
            remoteRecords = remoteRecords,
            pendingDeletes = pendingDeletes.filter { it.type == LubeLoggerRecordType.REPAIR },
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { it.id ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint(unitSystem) },
            getRemoteFingerprint = { it.toMaintenanceRecord(localVehicleId, unitSystem)?.syncFingerprint(unitSystem).orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerRepairDto(mappedId, unitSystem, remote) },
            toLocal = { dto, existing -> dto.toMaintenanceRecord(localVehicleId, unitSystem, existing) },
            isSameReadingAs = { local, remote ->
                isSameMaintJob(local, remote.toMaintenanceRecord(localVehicleId, unitSystem))
            },
            addLocal = { maintenanceRepository.saveRecord(it) },
            updateLocal = { maintenanceRepository.saveRecord(it) },
            deleteLocal = { maintenanceRepository.deleteRecordFromSync(it) },
            addRemote = { api.addRepairRecord(mappedId, it).recordIdOrNull() },
            updateRemote = { api.updateRepairRecord(it).isOperationSuccess },
            deleteRemote = { api.deleteRepairRecord(it).isDeleted },
            onPendingDeleteProcessed = { pendingDeleteDao.delete(it.id) },
            withSyncState = { local, remoteId, hash ->
                local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash, lubeLoggerRecordType = LubeLoggerRecordType.REPAIR)
            },
            onDeletesSkipped = ::logSkippedDeletes,
            mergeBeforeOverwrite = { local, remote -> local.withServerNotesIfBlank(remote.notes) },
            // Attachments are mirrored afterwards by syncRepairAttachments.
        )
    }

    private suspend fun syncUpgradeRecords(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        unitSystem: String,
        pendingDeletes: List<LubeLoggerPendingDelete>,
    ) {
        val remoteRecords = api.getUpgradeRecords(mappedId).bodyIfSuccessful()?.filter { (it.id ?: 0) > 0 } ?: return
        val localRecords = modificationRepository.getModsForVehicle(localVehicleId).first()

        val fuelRecords = fuelRepository.getRecordsForVehicle(localVehicleId).first().filter { it.mileage > 0 }
        val maintRecords = maintenanceRepository.getRecordsForVehicle(localVehicleId).first().filter { it.mileage > 0 }
        val chargingRecords = chargingRepository.getRecordsForVehicle(localVehicleId).first().filter { it.mileage > 0 }
        val initialMileage = vehicleRepository.getVehicleByIdOnce(localVehicleId)?.initialMileage

        val readings = buildList {
            fuelRecords.forEach { add(it.date to it.mileage) }
            maintRecords.forEach { add(it.date to it.mileage) }
            chargingRecords.forEach { add(it.date to it.mileage) }
        }

        syncLubeLoggerRecords(
            localRecords = localRecords,
            remoteRecords = remoteRecords,
            pendingDeletes = pendingDeletes.filter { it.type == LubeLoggerRecordType.UPGRADE },
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { it.id ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint() },
            getRemoteFingerprint = { it.toModificationRecord(localVehicleId)?.syncFingerprint().orEmpty() },
            toDto = { mod, remote ->
                val estimatedMileage = estimateMileageAtDate(
                    targetDate = mod.date,
                    readings = readings,
                    initialMileage = initialMileage,
                )
                mod.toLubeLoggerUpgradeDto(mappedId, estimatedMileage, unitSystem, remote)
            },
            toLocal = { dto, existing -> dto.toModificationRecord(localVehicleId, existing) },
            // Modifications have no mileage: link same-day records with the same title.
            isSameReadingAs = { local, remote ->
                val candidate = remote.toModificationRecord(localVehicleId)
                candidate != null && abs(local.date - candidate.date) < ONE_DAY_MILLIS &&
                    local.title.trim().equals(candidate.title.trim(), ignoreCase = true)
            },
            addLocal = { modificationRepository.saveMod(it) },
            updateLocal = { modificationRepository.saveMod(it) },
            deleteLocal = { modificationRepository.deleteModFromSync(it) },
            addRemote = { api.addUpgradeRecord(mappedId, it).recordIdOrNull() },
            updateRemote = { api.updateUpgradeRecord(it).isOperationSuccess },
            deleteRemote = { api.deleteUpgradeRecord(it).isDeleted },
            onPendingDeleteProcessed = { pendingDeleteDao.delete(it.id) },
            withSyncState = { local, remoteId, hash -> local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash) },
            onDeletesSkipped = ::logSkippedDeletes,
            onRemoteAdded = { record, newRemoteId ->
                uploadRecordAttachments(api, newRemoteId, entityType = 2, record.imageUris)
            },
        )
    }

    // ---------------------------------------------------------------------
    // Maintenance record attachments (see LubeLoggerAttachmentSync.kt)
    // ---------------------------------------------------------------------

    /** Mirrors files between Garage's service records and LubeLogger's (after the record sync). */
    private suspend fun syncServiceAttachments(api: LubeLoggerApiService, localVehicleId: Long, mappedId: Int, unitSystem: String) {
        val remoteRecords = api.getServiceRecords(mappedId).bodyIfSuccessful()?.filter { (it.id ?: 0) > 0 } ?: return
        syncMaintenanceAttachments(
            api = api,
            localVehicleId = localVehicleId,
            recordType = LubeLoggerRecordType.SERVICE,
            serverFiles = remoteRecords.associate { it.id!! to it.files },
        ) { local, files ->
            val remote = remoteRecords.firstOrNull { it.id == local.lubeLoggerId } ?: return@syncMaintenanceAttachments false
            api.updateServiceRecord(local.toLubeLoggerDto(mappedId, unitSystem, remote.copy(files = files))).isOperationSuccess
        }
    }

    /** Mirrors files between Garage's repair records and LubeLogger's (after the record sync). */
    private suspend fun syncRepairAttachments(api: LubeLoggerApiService, localVehicleId: Long, mappedId: Int, unitSystem: String) {
        val remoteRecords = api.getRepairRecords(mappedId).bodyIfSuccessful()?.filter { (it.id ?: 0) > 0 } ?: return
        syncMaintenanceAttachments(
            api = api,
            localVehicleId = localVehicleId,
            recordType = LubeLoggerRecordType.REPAIR,
            serverFiles = remoteRecords.associate { it.id!! to it.files },
        ) { local, files ->
            val remote = remoteRecords.firstOrNull { it.id == local.lubeLoggerId } ?: return@syncMaintenanceAttachments false
            api.updateRepairRecord(local.toLubeLoggerRepairDto(mappedId, unitSystem, remote.copy(files = files))).isOperationSuccess
        }
    }

    /**
     * For each linked record of [recordType]: downloads server documents Garage hasn't mirrored
     * yet, uploads Garage attachments the server doesn't have, and appends those to the server
     * record's files via [pushFiles] (which sends the record with the given `files` list). Nothing
     * is ever deleted or overwritten on either side. A failed transfer is retried next sync.
     */
    private suspend fun syncMaintenanceAttachments(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        recordType: LubeLoggerRecordType,
        serverFiles: Map<Int, List<com.google.gson.JsonObject>?>,
        pushFiles: suspend (MaintenanceRecord, List<com.google.gson.JsonObject>) -> Boolean,
    ) {
        val localRecords = maintenanceRepository.getRecordsForVehicle(localVehicleId).first()
            .filter { it.lubeLoggerRecordType == recordType && it.lubeLoggerId != null }
        for (local in localRecords) {
            val remoteId = local.lubeLoggerId ?: continue
            if (!serverFiles.containsKey(remoteId)) continue
            val files = serverFiles[remoteId]
            val plan = planAttachmentSync(local, files)
            if (plan.isEmpty) continue

            var updated = local
            for (file in plan.toDownload) {
                downloadAttachment(api, file)?.let { filename -> updated = updated.withDownloadedAttachment(file, filename) }
            }

            val uploaded = linkedMapOf<String, LubeLoggerServerFile>()
            for (attachment in plan.toUpload) {
                uploadAttachment(api, attachment)?.let { uploaded[attachment.filename] = it }
            }
            if (uploaded.isNotEmpty()) {
                if (pushFiles(updated, filesWithUploads(files, uploaded.values.toList()))) {
                    updated = updated.withUploadedAttachments(uploaded)
                } else {
                    Log.w(TAG, "Could not attach ${uploaded.size} uploaded file(s) to LubeLogger record $remoteId")
                }
            }

            if (updated != local) {
                // Re-read so an edit made while files transferred isn't lost; only the file
                // bookkeeping is taken from this pass.
                val current = maintenanceRepository.getRecordsForVehicle(localVehicleId).first().firstOrNull { it.id == local.id }
                if (current == null) {
                    // Deleted meanwhile: drop the files downloaded for it.
                    val before = local.attachments.map { it.filename }.toSet()
                    updated.attachments.filter { it.filename !in before }.forEach { imageStorageManager.deleteImage(it.filename) }
                    continue
                }
                val merged = mergeAttachmentSyncResult(current = current, before = local, after = updated)
                maintenanceRepository.saveRecord(merged)
            }
        }
    }

    /** Downloads a server document into app storage; returns its stored filename, or null. */
    private suspend fun downloadAttachment(api: LubeLoggerApiService, file: LubeLoggerServerFile): String? = try {
        val response = api.downloadFileStreaming(file.location)
        val body = response.body()
        if (!response.isSuccessful || body == null) {
            Log.w(TAG, "Attachment download failed (${file.location}): HTTP ${response.code()}")
            null
        } else {
            body.use { imageStorageManager.saveDownloadedFile(it.byteStream(), file.name.ifBlank { file.location }) }
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Attachment download failed (${file.location})", e)
        null
    }

    /** Uploads one stored attachment to the server's documents; returns the server file, or null. */
    private suspend fun uploadAttachment(api: LubeLoggerApiService, attachment: MaintenanceAttachment): LubeLoggerServerFile? = try {
        val file = imageStorageManager.imageFile(attachment.filename)
        if (!file.exists()) {
            null
        } else {
            val part = MultipartBody.Part.createFormData(
                "documents",
                uploadFileName(attachment),
                file.asRequestBody(attachmentMimeType(attachment).toMediaType()),
            )
            val response = api.uploadDocuments(listOf(part))
            val uploaded = if (response.isSuccessful) response.body().orEmpty().firstNotNullOfOrNull { it.toServerFileOrNull() } else null
            if (uploaded == null) {
                // 404: server older than the documents API; 400: e.g. extension not allowed there.
                Log.w(TAG, "Attachment upload failed (${attachment.filename}): HTTP ${response.code()}")
            }
            uploaded
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Attachment upload failed (${attachment.filename})", e)
        null
    }

    /**
     * Supplies tied to this vehicle (LubeLogger's shop-wide supplies, vehicleId 0, are left alone).
     * Servers older than the Supplies API answer 404, so the sync silently skips them.
     */
    private suspend fun syncSupplyRecords(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        pendingDeletes: List<LubeLoggerPendingDelete>,
    ) {
        val remoteRecords = api.getSupplyRecords(mappedId).bodyIfSuccessful()
            ?.filter { (parseLubeLoggerInt(it.id) ?: 0) > 0 } ?: return
        val localRecords = supplyRepository.getSuppliesForVehicle(localVehicleId).first()

        syncLubeLoggerRecords(
            localRecords = localRecords,
            remoteRecords = remoteRecords,
            pendingDeletes = pendingDeletes.filter { it.type == LubeLoggerRecordType.SUPPLY },
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { parseLubeLoggerInt(it.id) ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint() },
            getRemoteFingerprint = { it.toSupplyRecord(localVehicleId)?.syncFingerprint().orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerSupplyDto(mappedId, remote) },
            toLocal = { dto, existing -> dto.toSupplyRecord(localVehicleId, existing) },
            // Supplies have no mileage: link records with the same description and part number.
            isSameReadingAs = { local, remote ->
                val candidate = remote.toSupplyRecord(localVehicleId)
                candidate != null &&
                    local.description.trim().equals(candidate.description, ignoreCase = true) &&
                    local.partNumber.trim().equals(candidate.partNumber, ignoreCase = true)
            },
            addLocal = { supplyRepository.saveSupply(it) },
            updateLocal = { supplyRepository.saveSupply(it) },
            deleteLocal = { supplyRepository.deleteSupplyFromSync(it) },
            addRemote = { api.addSupplyRecord(mappedId, it).recordIdOrNull() },
            updateRemote = { api.updateSupplyRecord(it).isOperationSuccess },
            deleteRemote = { api.deleteSupplyRecord(it).isDeleted },
            onPendingDeleteProcessed = { pendingDeleteDao.delete(it.id) },
            withSyncState = { local, remoteId, hash -> local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash) },
            onDeletesSkipped = ::logSkippedDeletes,
        )
    }

    /**
     * Knowledge-base notes <-> LubeLogger vehicle notes. Servers without the Notes API answer
     * 404, so the sync skips them. LubeLogger requires a title and text, so notes missing either
     * stay local until they're filled in.
     */
    private suspend fun syncNotes(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        pendingDeletes: List<LubeLoggerPendingDelete>,
    ) {
        val remoteRecords = api.getNotes(mappedId).bodyIfSuccessful()
            ?.filter { (parseLubeLoggerInt(it.id) ?: 0) > 0 } ?: return
        val localRecords = knowledgeRepository.getVehicleNotes(localVehicleId).first()

        syncLubeLoggerRecords(
            localRecords = localRecords,
            remoteRecords = remoteRecords,
            pendingDeletes = pendingDeletes.filter { it.type == LubeLoggerRecordType.NOTE },
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { parseLubeLoggerInt(it.id) ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint() },
            getRemoteFingerprint = { it.toVehicleNote(localVehicleId)?.syncFingerprint().orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerNoteDto(mappedId, remote) },
            toLocal = { dto, existing -> dto.toVehicleNote(localVehicleId, existing) },
            // Notes have no date or mileage: link notes with the same title.
            isSameReadingAs = { local, remote ->
                local.title.isNotBlank() && local.title.trim().equals(remote.description?.trim(), ignoreCase = true)
            },
            addLocal = { knowledgeRepository.saveVehicleNoteFromSync(it) },
            updateLocal = { knowledgeRepository.saveVehicleNoteFromSync(it) },
            deleteLocal = { knowledgeRepository.deleteVehicleNoteFromSync(it) },
            addRemote = { dto -> if (dto.isPushable) api.addNote(mappedId, dto).recordIdOrNull() else null },
            updateRemote = { dto -> dto.isPushable && api.updateNote(dto).isOperationSuccess },
            deleteRemote = { api.deleteNote(it).isDeleted },
            onPendingDeleteProcessed = { pendingDeleteDao.delete(it.id) },
            withSyncState = { local, remoteId, hash -> local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash) },
            onDeletesSkipped = ::logSkippedDeletes,
        )
    }

    private suspend fun syncOdometerRecords(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        unitSystem: String,
        pendingDeletes: List<LubeLoggerPendingDelete>,
    ) {
        val remoteRecords = api.getOdometerRecords(mappedId).bodyIfSuccessful()
            ?.filter { (parseLubeLoggerInt(it.id) ?: 0) > 0 } ?: return
        val allMaintenance = maintenanceRepository.getRecordsForVehicle(localVehicleId).first()
        val localRecords = allMaintenance.filter { it.effectiveRecordType == LubeLoggerRecordType.ODOMETER }

        val fuelRecords = fuelRepository.getRecordsForVehicle(localVehicleId).first().filter { it.mileage > 0 }
        val chargingRecords = chargingRepository.getRecordsForVehicle(localVehicleId).first().filter { it.mileage > 0 }
        val serviceRepairRecords = allMaintenance.filterNot { it.isOdometerCheckIn }.filter { it.mileage > 0 }

        // Gather all non-check-in local readings (Fuel, Service/Repair, Charging)
        val nonCheckInReadings = mutableListOf<Triple<Double, Long, String>>() // (mileage, date, notes)
        fuelRecords.forEach { fuel ->
            nonCheckInReadings.add(Triple(fuel.mileage, fuel.date, "Fuel fill-up"))
        }
        serviceRepairRecords.forEach { maint ->
            val notes = maint.taskName?.ifBlank { null }
                ?: maint.description.ifBlank { null }
                ?: if (maint.category == MaintenanceCategory.REPAIR) "Repair" else "Service"
            nonCheckInReadings.add(Triple(maint.mileage, maint.date, notes))
        }
        chargingRecords.forEach { charge ->
            nonCheckInReadings.add(Triple(charge.mileage, charge.date, charge.vendor.ifBlank { "Charging" }))
        }

        syncLubeLoggerRecords(
            localRecords = localRecords,
            remoteRecords = remoteRecords,
            pendingDeletes = pendingDeletes.filter { it.type == LubeLoggerRecordType.ODOMETER },
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { parseLubeLoggerInt(it.id) ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint(unitSystem) },
            getRemoteFingerprint = { it.toOdometerCheckIn(localVehicleId, unitSystem)?.syncFingerprint(unitSystem).orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerOdometerDto(mappedId, unitSystem, remote) },
            toLocal = { dto, existing -> dto.toOdometerCheckIn(localVehicleId, unitSystem, existing) },
            isSameReadingAs = { local, remote ->
                isSameMaintReading(local.mileage, local.date, remote.toOdometerCheckIn(localVehicleId, unitSystem))
            },
            addLocal = { record ->
                if (nonCheckInReadings.none { (mileage, date, _) -> isSameReading(mileage, date, record.mileage, record.date) }) {
                    maintenanceRepository.saveRecord(record)
                }
            },
            updateLocal = { maintenanceRepository.saveRecord(it) },
            deleteLocal = { maintenanceRepository.deleteRecordFromSync(it) },
            addRemote = { api.addOdometerRecord(mappedId, it).recordIdOrNull() },
            updateRemote = { api.updateOdometerRecord(it).isOperationSuccess },
            deleteRemote = { api.deleteOdometerRecord(it).isDeleted },
            onPendingDeleteProcessed = { pendingDeleteDao.delete(it.id) },
            withSyncState = { local, remoteId, hash ->
                local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash, lubeLoggerRecordType = LubeLoggerRecordType.ODOMETER)
            },
            onDeletesSkipped = ::logSkippedDeletes,
        )

        // Ensure LubeLogger's odometer log includes every non-check-in local reading
        val updatedRemoteRecords = api.getOdometerRecords(mappedId).bodyIfSuccessful()
            ?.filter { (parseLubeLoggerInt(it.id) ?: 0) > 0 } ?: remoteRecords
        val remoteReadings = updatedRemoteRecords.mapNotNull { dto ->
            dto.toOdometerCheckIn(localVehicleId, unitSystem)
        }.toMutableList()

        for ((mileage, date, notes) in nonCheckInReadings) {
            val existsInRemote = remoteReadings.any { remote ->
                isSameReading(mileage, date, remote.mileage, remote.date)
            }
            if (!existsInRemote) {
                val dto = createLubeLoggerOdometerDto(
                    lubeLoggerVehicleId = mappedId,
                    dateMillis = date,
                    mileageMiles = mileage,
                    notes = notes,
                    lubeLoggerUnitSystem = unitSystem,
                )
                val newRemoteId = api.addOdometerRecord(mappedId, dto).recordIdOrNull()
                if (newRemoteId != null) {
                    val newCheckIn = dto.copy(id = newRemoteId.toString()).toOdometerCheckIn(localVehicleId, unitSystem)
                    if (newCheckIn != null) {
                        remoteReadings.add(newCheckIn)
                    }
                }
            }
        }

        repairOdometerChain(api, localVehicleId, mappedId, unitSystem)
    }

    /**
     * LubeLogger's "Distance Traveled" is the sum of (odometer - initialOdometer) over all odometer
     * records. When a record is added without an initialOdometer, LubeLogger fills it with whatever
     * record was added last -- so records pushed out of chronological order (or that once held a
     * bad value) produce negative distances. Rebuild the chain so each record starts where the
     * previous one (by date, then odometer) ended; the first starts at the purchase odometer.
     * Values are compared in the server's own units, so no conversion round-trip is involved.
     */
    private suspend fun repairOdometerChain(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        unitSystem: String,
    ) {
        val records = api.getOdometerRecords(mappedId).bodyIfSuccessful()
            ?.filter { (parseLubeLoggerInt(it.id) ?: 0) > 0 && (parseLubeLoggerInt(it.odometer) ?: 0) > 0 }
            ?: return
        if (records.isEmpty()) return

        val sorted = records.sortedWith(
            compareBy(
                { com.fearmikey.garage.data.remote.lubelogger.parseDateToEpochMillisOrNull(it.date) ?: Long.MAX_VALUE },
                { parseLubeLoggerInt(it.odometer) ?: 0 },
            )
        )

        val isMetric = unitSystem.equals("metric", ignoreCase = true)
        val firstOdometer = parseLubeLoggerInt(sorted.first().odometer) ?: 0
        val purchaseOdometer = vehicleRepository.getVehicleByIdOnce(localVehicleId)?.initialMileage
            ?.let { com.fearmikey.garage.data.remote.lubelogger.toLubeLoggerOdometer(it, isMetric) }
            ?.takeIf { it in 1..firstOdometer }

        var previous = purchaseOdometer ?: firstOdometer
        for (record in sorted) {
            val odometer = parseLubeLoggerInt(record.odometer) ?: continue
            val expectedInitial = previous.coerceAtMost(odometer)
            if (parseLubeLoggerInt(record.initialOdometer) != expectedInitial) {
                val fixed = record.copy(
                    vehicleId = record.vehicleId ?: mappedId.toString(),
                    initialOdometer = expectedInitial.toString(),
                    notes = record.notes.orEmpty(),
                )
                if (!api.updateOdometerRecord(fixed).isOperationSuccess) {
                    Log.w(TAG, "Could not repair initial odometer of LubeLogger record ${record.id}")
                }
            }
            previous = odometer
        }
    }

    private suspend fun syncChargingRecords(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        unitSystem: String,
        pendingDeletes: List<LubeLoggerPendingDelete>,
    ) {
        val remoteRecords = api.getGasRecords(mappedId).bodyIfSuccessful()?.filter { (it.id ?: 0) > 0 } ?: return
        val localRecords = chargingRepository.getRecordsForVehicle(localVehicleId).first()

        syncLubeLoggerRecords(
            localRecords = localRecords,
            remoteRecords = remoteRecords,
            pendingDeletes = pendingDeletes.filter { it.type == LubeLoggerRecordType.FUEL },
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { it.id ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint(unitSystem) },
            getRemoteFingerprint = { it.toChargingRecord(localVehicleId, unitSystem)?.syncFingerprint(unitSystem).orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerDto(mappedId, unitSystem, remote) },
            toLocal = { dto, existing -> dto.toChargingRecord(localVehicleId, unitSystem, existing) },
            isSameReadingAs = { local, remote ->
                isSameChargingReading(local.mileage, local.date, remote.toChargingRecord(localVehicleId, unitSystem))
            },
            addLocal = { chargingRepository.saveRecord(it) },
            updateLocal = { chargingRepository.saveRecord(it) },
            deleteLocal = { chargingRepository.deleteRecordFromSync(it) },
            addRemote = { api.addGasRecord(mappedId, it).recordIdOrNull() },
            updateRemote = { api.updateGasRecord(it).isOperationSuccess },
            deleteRemote = { api.deleteGasRecord(it).isDeleted },
            onPendingDeleteProcessed = { pendingDeleteDao.delete(it.id) },
            withSyncState = { local, remoteId, hash -> local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash) },
            onDeletesSkipped = ::logSkippedDeletes,
        )
    }

    /**
     * One-time cleanup of records pulled by older Garage versions, whose description had the task
     * name appended as " (task)". Runs only on records that have never been fingerprinted.
     */
    private suspend fun cleanUpLegacyMaintenanceRecords(localVehicleId: Long) {
        maintenanceRepository.getRecordsForVehicle(localVehicleId).first()
            .filter { it.lubeLoggerId != null && it.lubeLoggerSyncHash == null && !it.isOdometerCheckIn }
            .forEach { record ->
                val cleaned = record.cleanLegacyTaskSuffix()
                if (cleaned != record) maintenanceRepository.saveRecord(cleaned)
            }
    }

    /**
     * A record whose category changed between Repair and non-Repair lives in the wrong LubeLogger
     * list: delete it there and unlink it so the next step re-adds it to the right one.
     */
    private suspend fun moveRecordsBetweenServiceAndRepair(api: LubeLoggerApiService, localVehicleId: Long) {
        maintenanceRepository.getRecordsForVehicle(localVehicleId).first()
            .filter { it.lubeLoggerId != null && it.lubeLoggerRecordType != null }
            .filter { it.lubeLoggerRecordType != it.categoryRecordType }
            .forEach { record ->
                val oldId = record.lubeLoggerId ?: return@forEach
                // isDeleted also accepts 404: a record already gone from the old list must still be
                // unlinked, or it stays filed under the wrong type and looks deleted on the server.
                val deleted = when (record.lubeLoggerRecordType) {
                    LubeLoggerRecordType.SERVICE -> api.deleteServiceRecord(oldId).isDeleted
                    LubeLoggerRecordType.REPAIR -> api.deleteRepairRecord(oldId).isDeleted
                    LubeLoggerRecordType.ODOMETER -> api.deleteOdometerRecord(oldId).isDeleted
                    else -> false
                }
                if (deleted) {
                    // Unlinking also marks its attachments unsynced, so they're uploaded to the
                    // record that replaces it in the other list.
                    maintenanceRepository.saveRecord(record.unlinkedFromLubeLogger())
                }
            }
    }

    // ---------------------------------------------------------------------
    // Vehicle details and image
    // ---------------------------------------------------------------------

    /**
     * Checks if an unmapped Garage vehicle and an unmapped LubeLogger vehicle match the same
     * physical vehicle based on unique identifiers (VIN or License Plate).
     */
    private suspend fun vehiclesMatch(local: Vehicle, remote: LubeLoggerVehicleDto): Boolean {
        val localVin = local.vin.trim().uppercase()
        val remoteVin = remote.findVin()?.trim()?.uppercase().orEmpty()
        if (localVin.isNotBlank() && remoteVin.isNotBlank() && localVin == remoteVin) {
            return true
        }

        val localRegistration = registrationDao.getByVehicleId(local.id).first()
        val localPlate = localRegistration?.licensePlate?.trim().orEmpty()
        val remotePlate = remote.syncablePlate(remoteVin.ifBlank { null })?.trim().orEmpty()

        if (localPlate.isNotBlank() &&
            !localPlate.equals("N/A", ignoreCase = true) &&
            remotePlate.isNotBlank() &&
            !remotePlate.equals("N/A", ignoreCase = true) &&
            localPlate.equals(remotePlate, ignoreCase = true)
        ) {
            return true
        }

        val rawRemotePlate = remote.licensePlate?.trim().orEmpty()

        // Fallback: when we created the vehicle on LubeLogger, we might have used local.vin as the licensePlate
        // if localPlate was blank. If so, remote.licensePlate will equal local.vin.
        if (localVin.isNotBlank() && rawRemotePlate.isNotBlank() && localVin.equals(rawRemotePlate, ignoreCase = true)) {
            return true
        }

        // Final Fallback: Match on year/make/model.
        // If we are auto-matching unmapped vehicles, and the basic identifiers (VIN/Plate)
        // were stripped by LubeLogger or not provided, we trust year/make/model -- but never when
        // both sides carry a VIN or plate that differs: that's a second vehicle of the same model,
        // and linking it would overwrite one vehicle's VIN/plate with the other's.
        val vinsConflict = localVin.isNotBlank() && remoteVin.isNotBlank()
        val platesConflict = localPlate.isNotBlank() && !localPlate.equals("N/A", ignoreCase = true) &&
            remotePlate.isNotBlank() && !remotePlate.equals("N/A", ignoreCase = true)
        if (vinsConflict || platesConflict) return false
        if (local.year == remote.year &&
            local.make.trim().equals(remote.make?.trim(), ignoreCase = true) &&
            local.model.trim().equals(remote.model?.trim(), ignoreCase = true)
        ) {
            return true
        }

        return false
    }

    /**
     * Keeps VIN, purchase condition/mileage, year, make, model, trim and license plate identical
     * in Garage and LubeLogger, using the last synced values to decide which side changed.
     * Returns the possibly-updated Garage vehicle.
     */
    private suspend fun syncVehicleDetails(
        api: LubeLoggerApiService,
        local: Vehicle,
        remote: LubeLoggerVehicleDto,
        unitSystem: String,
    ): Vehicle {
        val registration = registrationDao.getByVehicleId(local.id).first()
        val remoteDetails = remote.syncDetails(unitSystem)
        val merged = mergeVehicleSyncDetails(
            local = local.syncDetails(plate = registration?.licensePlate.orEmpty()),
            remote = remoteDetails,
            base = credentialsManager.getVehicleDetailsSnapshot(local.id),
        )

        val updatedLocal = local.withSyncDetails(merged)
        if (updatedLocal != local) vehicleRepository.saveVehicle(updatedLocal)

        val mergedPlate = merged.plate
        if (mergedPlate != null && mergedPlate != registration?.licensePlate.orEmpty()) {
            registrationDao.upsert(
                registration?.copy(licensePlate = mergedPlate.ifBlank { null })
                    ?: VehicleRegistrationInsurance(vehicleId = local.id, licensePlate = mergedPlate.ifBlank { null }),
            )
        }

        val update = remote.toUpdateDto(merged, unitSystem)
        if (update != null) {
            val response = api.updateVehicle(update)
            if (response.body()?.success != true) {
                // Leave the snapshot alone so the change is retried next sync.
                Log.w(TAG, "LubeLogger rejected vehicle ${remote.id} update: ${response.code()} ${response.body()?.message}")
                return updatedLocal
            }
        }
        // A blank Garage plate never clears LubeLogger's (it's a required field there), so record
        // what the server actually kept; otherwise its plate would look "changed" next sync.
        val snapshot = if (merged.plate.isNullOrBlank()) merged.copy(plate = remoteDetails.plate ?: merged.plate) else merged
        credentialsManager.saveVehicleDetailsSnapshot(local.id, snapshot)
        return updatedLocal
    }

    /**
     * Keeps Garage's primary photo and the LubeLogger vehicle image in sync. Compared with the
     * last sync: a new Garage photo is uploaded, a new server image is downloaded (Garage wins if
     * both changed). Before the first sync, only missing images are filled in.
     */
    private suspend fun syncVehicleImage(api: LubeLoggerApiService, local: Vehicle, mappedId: Int, remoteVehicle: LubeLoggerVehicleDto?) {
        if (remoteVehicle == null) return
        val imageLocation = remoteVehicle.imageLocation?.takeIf { it.isNotBlank() && !it.contains("noimage.png") }
        val localImage = local.imageUri
        val snapshot = credentialsManager.getVehiclePhotoSnapshot(local.id)
        val localChanged = snapshot != null && localImage != snapshot.first
        val remoteChanged = snapshot != null && imageLocation != snapshot.second
        try {
            var finalLocal = localImage
            var finalRemote = imageLocation
            when {
                localImage != null && (localChanged || (snapshot == null && imageLocation == null)) -> {
                    // Garage photo is new (or the server has none yet): upload it.
                    if (!uploadVehicleImage(api, localImage, mappedId)) return
                    finalRemote = api.getVehicles().takeIf { it.isSuccessful }?.body()
                        ?.firstOrNull { it.id == mappedId }?.imageLocation ?: return
                }
                imageLocation != null && (remoteChanged || (snapshot == null && localImage == null)) -> {
                    // Server image is new (or Garage has none yet): download it as the primary photo.
                    val imgResp = api.downloadFile(imageLocation)
                    val bytes = if (imgResp.isSuccessful) imgResp.body()?.bytes() else null
                    if (bytes == null || bytes.isEmpty()) return
                    finalLocal = imageStorageManager.saveImageBytesToInternalStorage(bytes)
                    val current = vehicleRepository.getVehicleByIdOnce(local.id) ?: local
                    vehicleRepository.saveVehicle(current.copy(imageUri = finalLocal))
                    localImage?.let { imageStorageManager.deleteImage(it) }
                }
            }
            credentialsManager.saveVehiclePhotoSnapshot(local.id, finalLocal, finalRemote)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Vehicle image sync failed for vehicle $mappedId", e)
        }
    }

    /**
     * Two-way sync of purchase date and price (Garage keeps them with the bill of sale on the
     * Registration screen). LubeLogger's API can read them but only its web-UI SaveVehicle
     * endpoint can write them, which needs username/password auth; with an API key the server
     * values are pulled but Garage edits stay local. Older servers without the fields are skipped.
     */
    private suspend fun syncPurchaseInfo(
        api: LubeLoggerApiService,
        localVehicleId: Long,
        mappedId: Int,
        remote: LubeLoggerVehicleDto,
    ) {
        if (remote.purchaseDate == null && remote.purchasePrice == null) return
        try {
            val registration = registrationDao.getByVehicleId(localVehicleId).first()
            val local = registration.purchaseInfo()
            val remoteInfo = remote.purchaseInfo()
            val canPush = credentialsManager.usesBasicAuth()
            val merged = mergePurchaseInfo(local, remoteInfo, credentialsManager.getVehiclePurchaseSnapshot(localVehicleId), canPush)

            if (merged != local) {
                val date = parseDateToEpochMillisOrNull(merged.date)
                val price = merged.price.toDoubleOrNull()
                registrationDao.upsert(
                    registration?.copy(purchaseDate = date, purchasePrice = price)
                        ?: VehicleRegistrationInsurance(vehicleId = localVehicleId, purchaseDate = date, purchasePrice = price),
                )
            }

            var serverNow = remoteInfo
            if (merged != remoteInfo && canPush) {
                val saved = saveVehicleFields(
                    api, mappedId,
                    mapOf("purchaseDate" to merged.date, "purchasePrice" to purchasePriceFormValue(merged.price)),
                )
                if (saved) serverNow = merged
            }
            // Record what the server really holds, so an edit that couldn't be pushed stays a
            // pending Garage change instead of being overwritten by the old server value.
            credentialsManager.saveVehiclePurchaseSnapshot(localVehicleId, serverNow)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Purchase info sync failed for vehicle $mappedId", e)
        }
    }

    /**
     * Writes [overrides] to a LubeLogger vehicle through the web-UI SaveVehicle endpoint. That
     * endpoint replaces every vehicle field, so the full vehicle is read back in the server's
     * native culture and sent with only [overrides] changed. Needs username/password auth.
     */
    private suspend fun saveVehicleFields(api: LubeLoggerApiService, mappedId: Int, overrides: Map<String, String>): Boolean {
        if (!credentialsManager.usesBasicAuth()) return false
        val rawVehicle = api.getVehiclesRaw().takeIf { it.isSuccessful }?.body()
            ?.firstOrNull { runCatching { it.get("id")?.asInt }.getOrNull() == mappedId } ?: return false
        val fields = flattenJsonToFormFields(rawVehicle).toMutableMap()
        for ((key, value) in overrides) {
            fields.keys.removeAll { it.equals(key, ignoreCase = true) }
            fields[key] = value
        }
        val saveResp = api.saveVehicle(fields)
        if (saveResp.body()?.success != true) {
            Log.w(TAG, "LubeLogger rejected vehicle $mappedId update (${overrides.keys}): ${saveResp.code()} ${saveResp.body()?.message}")
            return false
        }
        return true
    }

    /** Returns true if LubeLogger accepted the new vehicle image. */
    private suspend fun uploadVehicleImage(api: LubeLoggerApiService, imageFilename: String, mappedId: Int): Boolean {
        if (!credentialsManager.usesBasicAuth()) {
            Log.i(TAG, "Skipping vehicle image upload: LubeLogger only allows it with username/password auth")
            return false
        }
        val file = imageStorageManager.imageFile(imageFilename)
        if (!file.exists() || imageStorageManager.isPdfFile(imageFilename)) return false

        val mimeType = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        val part = MultipartBody.Part.createFormData("file", file.name, file.asRequestBody(mimeType.toMediaType()))
        val tempLocation = api.uploadTempFile(part).takeIf { it.isSuccessful }?.body()
        if (tempLocation.isNullOrBlank()) return false

        return saveVehicleFields(api, mappedId, mapOf("imageLocation" to tempLocation))
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    /** The LubeLogger list a maintenance record belongs in, based on its Garage category. */
    private val MaintenanceRecord.categoryRecordType: LubeLoggerRecordType
        get() = when {
            isOdometerCheckIn -> LubeLoggerRecordType.ODOMETER
            category == MaintenanceCategory.REPAIR -> LubeLoggerRecordType.REPAIR
            else -> LubeLoggerRecordType.SERVICE
        }

    /** The list a record is currently synced to, or should be added to if it isn't yet. */
    private val MaintenanceRecord.effectiveRecordType: LubeLoggerRecordType
        get() = lubeLoggerRecordType ?: categoryRecordType

    private fun logSkippedDeletes(skipped: Int, linked: Int) {
        Log.w(TAG, "Safety limit: skipped $skipped of $linked server-side deletes (>50%); will retry next sync")
    }

    private suspend fun uploadRecordAttachments(
        api: LubeLoggerApiService,
        recordId: Int,
        entityType: Int,
        imageFilenames: List<String>,
    ) {
        for (filename in imageFilenames) {
            val file = imageStorageManager.imageFile(filename)
            if (!file.exists()) continue
            val mimeType = if (imageStorageManager.isPdfFile(filename)) "application/pdf"
            else when (file.extension.lowercase()) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                else -> "image/jpeg"
            }
            val part = MultipartBody.Part.createFormData("file", file.name, file.asRequestBody(mimeType.toMediaType()))
            val resp = api.uploadDocument(part, entityId = recordId, entityType = entityType)
            if (!resp.isSuccessful) {
                Log.w(TAG, "Document upload failed for record $recordId (type $entityType): ${resp.code()}")
            }
        }
    }

    private fun <T> Response<List<T>>.bodyIfSuccessful(): List<T>? = if (isSuccessful) body() else null

    private fun Response<LubeLoggerOperationResponse>.recordIdOrNull(): Int? {
        val id = if (isSuccessful && body()?.success == true) body()?.additionalData?.recordId?.takeIf { it > 0 } else null
        if (id == null) {
            // A rejected push was previously invisible (the sync still reported success), which
            // made "record never reached LubeLogger" reports impossible to diagnose.
            val reason = body()?.message ?: runCatching { errorBody()?.string() }.getOrNull()
            Log.w(TAG, "LubeLogger rejected ${raw().request.url.encodedPath}: HTTP ${code()} $reason")
        }
        return id
    }

    /** A delete succeeded, or the record was already gone from the server. */
    private val Response<LubeLoggerOperationResponse>.isDeleted: Boolean
        get() = (isSuccessful && body()?.success == true) || code() == 404

    private val Response<LubeLoggerOperationResponse>.isOperationSuccess: Boolean
        get() = isSuccessful && body()?.success == true

    private fun isSameMaintReading(mileage: Double, date: Long, other: MaintenanceRecord?) =
        other != null && isSameReading(mileage, date, other.mileage, other.date)

    /** Same reading *and* same job; see [describesSameWorkAs]. */
    private fun isSameMaintJob(local: MaintenanceRecord, other: MaintenanceRecord?) =
        other != null && isSameReading(local.mileage, local.date, other.mileage, other.date) &&
            local.describesSameWorkAs(other)

    private fun isSameFuelReading(mileage: Double, date: Long, other: com.fearmikey.garage.data.local.entity.FuelRecord?) =
        other != null && isSameReading(mileage, date, other.mileage, other.date)

    private fun isSameChargingReading(mileage: Double, date: Long, other: ChargingRecord?) =
        other != null && isSameReading(mileage, date, other.mileage, other.date)

    private fun isSameReading(mileageA: Double, dateA: Long, mileageB: Double, dateB: Long) =
        abs(mileageA - mileageB) <= 1.0 && abs(dateA - dateB) <= 36 * 3600 * 1000L

    companion object {
        /** Output-data key carrying a human-readable reason when the sync fails. */
        const val KEY_ERROR = "lubelogger_error"

        /** Tag on user-initiated syncs; they fail fast instead of retrying with backoff. */
        const val TAG_MANUAL = "lubelogger_manual_sync"

        /** Unique work name for "Sync now", so Settings can observe it. */
        const val MANUAL_WORK_NAME = "LubeLoggerManualSync"
        private const val TAG = "LubeLoggerSync"
        private const val ONE_DAY_MILLIS = 24 * 3600 * 1000L
        private val syncMutex = Mutex()

        /** True while a sync runs; AutoBackupManager then queues a follow-up instead of restarting it. */
        @Volatile
        var isRunning: Boolean = false
            private set

        /** Set once a follow-up sync is queued behind the running one; cleared when a sync starts. */
        val followUpQueued = java.util.concurrent.atomic.AtomicBoolean(false)
    }
}
