package com.fearmikey.garage.data.sync

import android.util.Log
import com.fearmikey.garage.BuildConfig
import com.fearmikey.garage.data.local.GARAGE_DATABASE_VERSION
import com.fearmikey.garage.data.local.GarageDatabase
import com.fearmikey.garage.data.local.SyncSchema
import com.fearmikey.garage.data.repository.AppearanceRepository
import com.fearmikey.garage.data.repository.ImageStorageManager
import com.fearmikey.garage.ui.theme.AppearanceExport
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

    /**
     * First sync, and both this phone and the server have different data: waits for the user to
     * pick [FirstSyncChoice] in settings. Nothing was changed on either side.
     */
    data class FirstSyncChoiceNeeded(val serverRecords: Int) : GarageSyncResult
}

/** How the first sync combines this phone's data with a server that already has data. */
enum class FirstSyncChoice {
    /** Delete this phone's synced data and download the server's (after a local backup). */
    REPLACE,

    /** Keep both; records that are the same on both sides are linked instead of duplicated. */
    MERGE,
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
    private val appearanceRepository: AppearanceRepository,
    private val settingsSync: GarageSettingsSync,
) {
    private val mutex = Mutex()
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** Fingerprint of the appearance the server last accepted (per process: a resend after a restart is cheap). */
    @Volatile private var sentAppearance: String? = null

    private val engine = GarageSyncEngine({ database.openHelper.writableDatabase }, { block -> database.runInTransaction(Runnable { block() }) })

    fun pendingChanges(): Int = engine.pendingCount()

    fun outboxSignature(): OutboxSignature = engine.outboxSignature()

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

    /** Forgets the server cursor (the server address changed): the next sync is a first sync. */
    fun resetCursor() = engine.reset()

    /** True when this phone never finished a sync with the configured server. */
    fun neverSynced(): Boolean = engine.cursor() == null

    /**
     * @param firstSyncChoice the user's answer to [GarageSyncResult.FirstSyncChoiceNeeded]; only
     *   used when this is the first sync and both sides have data.
     * @param background a scheduled run: while the first-sync question waits for the user it
     *   returns at once instead of downloading the server's records again just to ask again.
     */
    suspend fun syncNow(firstSyncChoice: FirstSyncChoice? = null, background: Boolean = false): GarageSyncResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val s = preferences.current()
            if (!s.enabled || !s.configured) return@withLock GarageSyncResult.Failure("Vectura Garage Server sync is not set up.", retryable = false)
            if (background && s.firstSyncChoicePending && engine.cursor() == null) return@withLock GarageSyncResult.FirstSyncChoiceNeeded(0)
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
                cycle(s, api()!!, firstSyncChoice)
            } catch (e: MassDeleteRefusedException) {
                // The server's guard caught it (its rule can be stricter than ours): ask the user.
                Log.w(TAG, "Server refused ${e.deletes} deletions until confirmed")
                GarageSyncResult.DeletesNeedConfirmation(e.deletes)
            } catch (e: Exception) {
                Log.w(TAG, "Sync failed", e)
                failure(e)
            } finally {
                _running.value = false
            }
            when (result) {
                is GarageSyncResult.Failure -> preferences.recordFailure(result.message)
                is GarageSyncResult.DeletesNeedConfirmation -> preferences.recordFailure(
                    "${result.deletes} deletions are waiting. Confirm them in Vectura Garage Server sync settings.",
                )
                is GarageSyncResult.FirstSyncChoiceNeeded -> preferences.recordFailure(
                    "This phone and the server both have data. Choose how to combine them in Vectura Garage Server sync settings.",
                )
                is GarageSyncResult.Success -> Unit
            }
            preferences.setFirstSyncChoicePending(result is GarageSyncResult.FirstSyncChoiceNeeded)
            result
        }
    }

    private suspend fun cycle(s: GarageSyncSettings, api: GarageSyncApi, choice: FirstSyncChoice?): GarageSyncResult {
        val info = api.info()
        compatibilityProblem(info)?.let { return GarageSyncResult.Failure(it, retryable = false) }
        val skew = info.serverTime - System.currentTimeMillis()
        // Tables the server can't take yet stay queued here until it lists their feature.
        val excluded = unsupportedTables(info.features)
        var firstSync = engine.cursor() == null
        var pushedCount = 0

        // 0. First sync, and both sides have data: ask (docs/SYNC-DESIGN.md section 8).
        if (firstSync && !info.empty && !engine.isEmpty(excluded)) {
            val server = pullAll(api)
            val local = engine.collectAll(excluded).map { it.toMerge() }
            val serverMerge = server.records.map { it.toMerge() }
            when {
                // Only tombstones on the server, or only rows this phone pushed before (an
                // interrupted first sync): nothing to combine, push as usual.
                serverMerge.none { !it.deleted } || SyncMerge.serverKnown(local, serverMerge) -> Unit
                choice == FirstSyncChoice.REPLACE -> engine.wipeForReplace()
                // A phone restored from a synced phone's backup: same keys, merge without asking.
                choice == FirstSyncChoice.MERGE || SyncMerge.allKnown(local, serverMerge) -> {
                    pushedCount = merge(s, api, server, excluded)
                    firstSync = false
                }
                else -> return GarageSyncResult.FirstSyncChoiceNeeded(serverMerge.count { !it.deleted })
            }
        }

        // 1. Push.
        if (firstSync || engine.pendingCount() > 0) {
            val outboxTop = engine.maxOutboxSeq()
            val outgoing = if (firstSync) engine.collectAll(excluded) else engine.collectOutbox(excluded)
            val deletes = outgoing.count { it.deletedAt != null }
            if (!s.allowMassDelete && deletes >= MASS_DELETE_MIN && deletes > engine.liveRowCount(excluded)) {
                return GarageSyncResult.DeletesNeedConfirmation(deletes)
            }
            push(s, api, outgoing, outboxTop)
            if (firstSync) engine.clearOutboxUpTo(outboxTop, excluded)
            pushedCount += outgoing.size
        }
        if (s.allowMassDelete) preferences.setAllowMassDelete(false)

        // 2. Pull (records that come before their vehicle wait for it, see GarageSyncEngine.pull).
        val pull = engine.pull { since -> api.changes(since) }
        val pulled = pull.applied
        if (pull.orphans > 0) Log.w(TAG, "${pull.orphans} records belong to a vehicle this phone doesn't have; skipped")
        // Plus every file a row points to that this phone still lacks: retries failed downloads.
        downloadFiles(api, pull.files + engine.referencedFiles(excluded))
        if (FEATURE_APPEARANCE in info.features) sendAppearance(api)
        val settingsFeature = FEATURE_SETTINGS in info.features
        if (s.serverSupportsSettings != settingsFeature) preferences.setServerSupportsSettings(settingsFeature)
        if (settingsFeature && s.syncSettings) syncSettings(api, skew)
        preferences.recordSuccess(System.currentTimeMillis(), skew)
        return GarageSyncResult.Success(pushedCount, pulled)
    }

    /**
     * @param outboxTop the outbox's highest seq when [outgoing] was collected: what a record
     *   without its own outbox seq (a full push) counts as sent.
     */
    private fun push(s: GarageSyncSettings, api: GarageSyncApi, outgoing: List<OutgoingRecord>, outboxTop: Long) {
        uploadFiles(api, outgoing)
        for (batch in outgoing.chunked(PUSH_BATCH)) {
            val results = api.push(UUID.randomUUID().toString(), s.deviceName, batch, confirmDeletes = s.allowMassDelete)
            val sent = batch.associateBy { it.entity to it.uuid }
            // The server kept another version (newer edit elsewhere) or clamped our timestamp:
            // take its version so both sides agree, except where the user changed the row again
            // while this push was on its way (that newer edit stays queued for the next push).
            val adopt = results.filter { r -> !r.accepted || sent[r.entity to r.uuid]?.updatedAt != r.record.updatedAt }.map { it.record }
            if (adopt.isNotEmpty()) {
                val sentSeqs = batch.associate { (it.entity to it.uuid) to (it.outboxSeq ?: outboxTop) }
                downloadFiles(api, engine.apply(adopt, force = true, sentSeqs = sentSeqs).files)
            }
            engine.markPushed(batch)
        }
    }

    private class ServerSnapshot(val records: List<RemoteRecord>, val lastSeq: Long)

    /** Every record on the server (live and tombstones), newest version of each. */
    private fun pullAll(api: GarageSyncApi): ServerSnapshot {
        val byKey = LinkedHashMap<Pair<String, String>, RemoteRecord>()
        var cursor = 0L
        while (true) {
            val page = api.changes(cursor)
            for (r in page.records) byKey[r.entity to r.uuid] = r
            cursor = page.next
            if (!page.more) break
        }
        return ServerSnapshot(byKey.values.toList(), cursor)
    }

    /**
     * "Merge": links local rows to the server records they match ([SyncMerge]), applies the
     * server's data except where the local version is newer, then pushes what the server lacks.
     * Returns the number of records pushed.
     */
    private fun merge(s: GarageSyncSettings, api: GarageSyncApi, server: ServerSnapshot, excluded: Set<String>): Int {
        val outboxTop = engine.maxOutboxSeq()
        val plan = SyncMerge.plan(engine.collectAll(excluded).map { it.toMerge() }, server.records.map { it.toMerge() })
        Log.i(TAG, "First-sync merge: ${plan.matches.size} matched, ${plan.renames.size} re-keyed, ${server.records.size} on the server")
        engine.rekey(plan.renames)

        // Local versions the server's newer ones replace: sent first as losing pushes, so Garage
        // Server logs them as conflicts and they stay restorable from its Sync page.
        val losers = SyncMerge.losers(engine.collectAll(excluded), plan)
        if (losers.isNotEmpty()) push(s, api, losers, outboxTop)

        val incoming = server.records.filter { plan.match(it.entity, it.uuid)?.winner != MergeWinner.LOCAL }
        downloadFiles(api, engine.apply(incoming, force = true).files)

        val outgoing = SyncMerge.outgoing(engine.collectAll(excluded), server.records, plan)
        // Photos of matched records too: the server may lack this phone's copy of a shared file.
        uploadFiles(api, engine.collectAll(excluded))
        push(s, api, outgoing, outboxTop)
        engine.clearOutboxUpTo(outboxTop, excluded)
        engine.setCursor(server.lastSeq)
        return outgoing.size
    }

    private fun OutgoingRecord.toMerge() = MergeRecord(entity, uuid, updatedAt, deletedAt != null, fields)

    private fun RemoteRecord.toMerge() = MergeRecord(entity, uuid, deletedAt ?: updatedAt, deletedAt != null, fields)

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
        info.minApiVersion > CLIENT_API_VERSION -> "This Vectura Garage Server (${info.serverVersion}) needs a newer Vectura Garage app. Update the app."
        info.apiVersion < CLIENT_API_VERSION -> "This Vectura Garage Server (${info.serverVersion}) is too old for this app. Update the server."
        else -> null
    }

    private fun failure(e: Throwable): GarageSyncResult.Failure = when (e) {
        is SyncHttpException -> when (e.code) {
            401, 403 -> GarageSyncResult.Failure("Vectura Garage Server rejected the username or app password (HTTP ${e.code}).", retryable = false)
            404 -> GarageSyncResult.Failure("No Vectura Garage Server sync API at this address (HTTP 404). Check the URL and update the server.", retryable = false)
            // Nothing is lost (the changes stay queued), but sync can't go on until the limit is raised.
            413 -> GarageSyncResult.Failure("A photo or PDF is larger than the server accepts (HTTP 413). Raise the upload limit of the server or its reverse proxy.", retryable = true)
            429 -> GarageSyncResult.Failure("Too many failed sign-ins. Try again later.", retryable = true)
            else -> GarageSyncResult.Failure("Vectura Garage Server error (HTTP ${e.code}).", retryable = true)
        }
        is UnknownHostException -> GarageSyncResult.Failure("Server not found. Check the URL and your connection.", retryable = true)
        is ConnectException -> GarageSyncResult.Failure("Can't reach the server.", retryable = true)
        is SocketTimeoutException -> GarageSyncResult.Failure("The server took too long to respond.", retryable = true)
        is SSLException -> GarageSyncResult.Failure("Secure connection failed (SSL/certificate problem).", retryable = true)
        is IllegalArgumentException -> GarageSyncResult.Failure("The server address isn't a valid URL.", retryable = false)
        else -> GarageSyncResult.Failure(e.message ?: e.javaClass.simpleName, retryable = true)
    }

    /** The app's current colors for the server's web pages. Optional: a failure never fails the sync. */
    private suspend fun sendAppearance(api: GarageSyncApi) {
        try {
            val input = appearanceRepository.current()
            val fingerprint = AppearanceExport.fingerprint(input)
            if (fingerprint == sentAppearance) return
            api.putAppearance(AppearanceExport.toJson(input, BuildConfig.VERSION_NAME, System.currentTimeMillis()))
            sentAppearance = fingerprint
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Could not send the appearance", e)
        }
    }

    /** The shared app settings (units, currency, ...). Optional: a failure never fails the sync. */
    private suspend fun syncSettings(api: GarageSyncApi, skewMs: Long) {
        try {
            settingsSync.sync(api, skewMs)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Could not sync the settings", e)
        }
    }

    companion object {
        private const val TAG = "GarageSync"
        const val CLIENT_API_VERSION = 1
        const val FEATURE_APPEARANCE = "appearance"
        const val FEATURE_SETTINGS = "settings"

        /** Garage Server takes the `custom_tasks` table (issue #75). */
        const val FEATURE_CUSTOM_TASKS = "customTasks"

        /** Garage Server takes the `recurring_costs` table (issue #79). */
        const val FEATURE_RECURRING_COSTS = "recurringCosts"

        /** Synced tables that need a server feature, by table name. */
        private val TABLE_FEATURES = mapOf(
            SyncSchema.CUSTOM_TASKS to FEATURE_CUSTOM_TASKS,
            SyncSchema.RECURRING_COSTS to FEATURE_RECURRING_COSTS,
        )

        /** Synced tables a server with [features] doesn't support: not pushed, kept queued. */
        fun unsupportedTables(features: Collection<String>): Set<String> =
            TABLE_FEATURES.filterValues { it !in features }.keys
        private const val PUSH_BATCH = 500
        private const val MASS_DELETE_MIN = 20
    }
}
