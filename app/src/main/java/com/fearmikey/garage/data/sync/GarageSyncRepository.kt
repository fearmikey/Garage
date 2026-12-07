package com.fearmikey.garage.data.sync

import android.util.Log
import com.fearmikey.garage.BuildConfig
import com.fearmikey.garage.data.local.GARAGE_DATABASE_VERSION
import com.fearmikey.garage.data.local.GarageDatabase
import com.fearmikey.garage.data.repository.ImageStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

sealed interface GarageSyncResult {
    data class Success(val pushed: Int, val pulled: Int) : GarageSyncResult

    /** [retryable] false: retrying can't help until the user changes something. */
    data class Failure(val message: String, val retryable: Boolean) : GarageSyncResult

    /** Many deletions are queued (e.g. a bad restore): waits for the user to confirm in settings. */
    data class DeletesNeedConfirmation(val deletes: Int) : GarageSyncResult
}

/**
 * Runs one Garage Server sync cycle (docs/SYNC-DESIGN.md section 6): check the server, upload
 * missing files, push the outbox (applying any version the server kept instead), pull every change
 * after the saved cursor, download missing files. One cycle at a time.
 */
@Singleton
class GarageSyncRepository @Inject constructor(
    private val database: GarageDatabase,
    private val preferences: GarageSyncPreferences,
    private val imageStorageManager: ImageStorageManager,
    private val baseClient: OkHttpClient,
) {
    private val mutex = Mutex()
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val engine = GarageSyncEngine({ database.openHelper.writableDatabase }, { block -> database.runInTransaction(Runnable { block() }) })

    fun pendingChanges(): Int = engine.pendingCount()

    suspend fun api(): GarageSyncApi? {
        val s = preferences.current()
        if (!s.configured) return null
        return GarageSyncApi(baseClient, s.serverUrl, s.username, preferences.password(), preferences.deviceId(), GARAGE_DATABASE_VERSION, BuildConfig.VERSION_NAME)
    }

    /** "Test connection": checks the URL, the app password and API compatibility without syncing. */
    suspend fun testConnection(url: String, username: String, password: String): GarageSyncResult = withContext(Dispatchers.IO) {
        try {
            val api = GarageSyncApi(baseClient, url, username, password, preferences.deviceId(), GARAGE_DATABASE_VERSION, BuildConfig.VERSION_NAME)
            compatibilityProblem(api.info())?.let { return@withContext GarageSyncResult.Failure(it, retryable = false) }
            GarageSyncResult.Success(0, 0)
        } catch (e: Exception) {
            failure(e)
        }
    }

    suspend fun conflicts(): List<ConflictEntry> = withContext(Dispatchers.IO) { api()?.conflicts().orEmpty() }

    suspend fun syncNow(): GarageSyncResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val s = preferences.current()
            if (!s.enabled || !s.configured) return@withLock GarageSyncResult.Failure("Garage Server sync is not set up.", retryable = false)
            if (engine.consumeClearedFlag()) {
                // "Delete all data" wiped this phone; syncing now would pull everything back.
                preferences.setEnabled(false)
                val msg = "Sync was turned off because all data on this phone was deleted. Turn it on again to download your data."
                preferences.recordFailure(msg)
                return@withLock GarageSyncResult.Failure(msg, retryable = false)
            }
            _running.value = true
            preferences.recordAttempt(System.currentTimeMillis())
            val result = try {
                cycle(s, api()!!)
            } catch (e: Exception) {
                Log.w(TAG, "Sync failed", e)
                failure(e)
            } finally {
                _running.value = false
            }
            when (result) {
                is GarageSyncResult.Failure -> preferences.recordFailure(result.message)
                is GarageSyncResult.DeletesNeedConfirmation -> preferences.recordFailure(
                    "${result.deletes} deletions are waiting. Confirm them in Garage Server sync settings.",
                )
                is GarageSyncResult.Success -> Unit
            }
            result
        }
    }

    private suspend fun cycle(s: GarageSyncSettings, api: GarageSyncApi): GarageSyncResult {
        val info = api.info()
        compatibilityProblem(info)?.let { return GarageSyncResult.Failure(it, retryable = false) }
        val skew = info.serverTime - System.currentTimeMillis()
        val firstSync = engine.cursor() == null

        // 1. Push.
        val outboxTop = engine.maxOutboxSeq()
        val outgoing = if (firstSync) engine.collectAll() else engine.collectOutbox()
        val deletes = outgoing.count { it.deletedAt != null }
        if (!s.allowMassDelete && deletes >= MASS_DELETE_MIN && deletes > engine.liveRowCount()) {
            return GarageSyncResult.DeletesNeedConfirmation(deletes)
        }
        uploadFiles(api, outgoing)
        for (batch in outgoing.chunked(PUSH_BATCH)) {
            val results = api.push(UUID.randomUUID().toString(), s.deviceName, batch)
            val sent = batch.associateBy { it.entity to it.uuid }
            // The server kept another version (newer edit elsewhere) or clamped our timestamp:
            // take its version so both sides agree.
            val adopt = results.filter { r -> !r.accepted || sent[r.entity to r.uuid]?.updatedAt != r.record.updatedAt }.map { it.record }
            if (adopt.isNotEmpty()) downloadFiles(api, engine.apply(adopt, force = true).files)
            engine.markPushed(batch)
        }
        if (firstSync) engine.clearOutboxUpTo(outboxTop)
        if (s.allowMassDelete) preferences.setAllowMassDelete(false)

        // 2. Pull.
        var cursor = engine.cursor() ?: 0
        var pulled = 0
        val files = HashSet<String>()
        while (true) {
            val page = api.changes(cursor)
            val r = engine.apply(page.records, force = false, newCursor = page.next)
            pulled += r.applied
            files += r.files
            cursor = page.next
            if (!page.more) break
        }
        engine.setCursor(cursor)
        downloadFiles(api, files)
        preferences.recordSuccess(System.currentTimeMillis(), skew)
        return GarageSyncResult.Success(outgoing.size, pulled)
    }

    private fun uploadFiles(api: GarageSyncApi, outgoing: List<OutgoingRecord>) {
        val names = outgoing.filter { it.deletedAt == null }.flatMap { SyncWire.referencedFiles(it.fields) }.toSet()
        val local = names.mapNotNull { n -> File(imageStorageManager.imagesDir, n).takeIf { it.isFile }?.let { n to it } }.toMap()
        if (local.isEmpty()) return
        val hashes = local.mapValues { (_, f) -> GarageSyncApi.sha256(f) }
        for (name in api.missingFiles(hashes)) {
            val f = local[name] ?: continue
            api.upload(name, hashes.getValue(name), f)
        }
    }

    private fun downloadFiles(api: GarageSyncApi, names: Set<String>) {
        val dir = imageStorageManager.imagesDir.apply { mkdirs() }
        for (n in names) {
            val target = File(dir, n)
            if (target.isFile) continue
            runCatching { api.download(n, target) }.onFailure { Log.w(TAG, "Could not download $n", it) }
        }
    }

    private fun compatibilityProblem(info: ServerInfo): String? = when {
        info.minApiVersion > CLIENT_API_VERSION -> "This Garage Server (${info.serverVersion}) needs a newer Garage app. Update the app."
        info.apiVersion < CLIENT_API_VERSION -> "This Garage Server (${info.serverVersion}) is too old for this app. Update the server."
        else -> null
    }

    private fun failure(e: Throwable): GarageSyncResult.Failure = when (e) {
        is SyncHttpException -> when (e.code) {
            401, 403 -> GarageSyncResult.Failure("Garage Server rejected the username or app password (HTTP ${e.code}).", retryable = false)
            404 -> GarageSyncResult.Failure("No Garage Server sync API at this address (HTTP 404). Check the URL and update the server.", retryable = false)
            429 -> GarageSyncResult.Failure("Too many failed sign-ins. Try again later.", retryable = true)
            else -> GarageSyncResult.Failure("Garage Server error (HTTP ${e.code}).", retryable = true)
        }
        is UnknownHostException -> GarageSyncResult.Failure("Server not found. Check the URL and your connection.", retryable = true)
        is ConnectException -> GarageSyncResult.Failure("Can't reach the server.", retryable = true)
        is SocketTimeoutException -> GarageSyncResult.Failure("The server took too long to respond.", retryable = true)
        is SSLException -> GarageSyncResult.Failure("Secure connection failed (SSL/certificate problem).", retryable = true)
        is IllegalArgumentException -> GarageSyncResult.Failure("The server address isn't a valid URL.", retryable = false)
        else -> GarageSyncResult.Failure(e.message ?: e.javaClass.simpleName, retryable = true)
    }

    companion object {
        private const val TAG = "GarageSync"
        const val CLIENT_API_VERSION = 1
        private const val PUSH_BATCH = 500
        private const val MASS_DELETE_MIN = 20
    }
}
