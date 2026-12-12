package com.fearmikey.garage.data.sync

import com.fearmikey.garage.data.local.SyncSchema
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlin.math.abs

/** A record as the first-sync merge sees it: a local row or a server record, both in wire form. */
data class MergeRecord(
    val entity: String,
    val uuid: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val fields: JsonObject,
)

/** Which version a matched pair keeps. */
enum class MergeWinner {
    /** Same content: only the local key changes. */
    SAME,

    /** The local version is newer: it's pushed as an edit of the server record. */
    LOCAL,

    /** The server version is newer (or a tie): it overwrites the local row. */
    SERVER,
}

/** A local row and the server record that is the same thing. */
data class MergeMatch(val entity: String, val localUuid: String, val serverUuid: String, val winner: MergeWinner, val serverUpdatedAt: Long)

/**
 * What the first merge of a phone's data with a non-empty server does.
 *
 * @param renames local (entity, uuid) to the uuid the row takes on: the matched server record's,
 *   or for 1:1 / natural-key tables the key re-derived from the matched vehicle.
 * @param matches every local row that is the same as a server record (keyed by the server uuid).
 */
data class MergePlan(
    val renames: Map<Pair<String, String>, String>,
    val matches: List<MergeMatch>,
) {
    private val byServer = matches.associateBy { it.entity to it.serverUuid }

    fun match(entity: String, serverUuid: String): MergeMatch? = byServer[entity to serverUuid]
}

/**
 * Finds records a phone and a server have in common when they meet for the first time with
 * different data (owner decision: "Merge" must not create duplicates). Pure Kotlin so the rules
 * are unit-tested on the JVM.
 *
 * Rules, per entity, applied to live records only (server tombstones only match by uuid):
 * - the same uuid is always the same record (a phone restored from a backup of a synced phone);
 * - vehicles: the same VIN; without a VIN on one side, the same year + make + model (+ trim when
 *   both have one), and never when both have different VINs;
 * - records of a vehicle only match records of the matched server vehicle:
 *   fuel/charging by day + odometer + (cost or amount), service by day + odometer + task (or
 *   description) + cost, and the other tables by their natural fields (title, part, component...;
 *   recurring costs by name + category + start day + amount);
 *   records linked to the same LubeLogger record always match;
 * - 1:1 tables (specs, registration, parts) and natural-key tables (ignored rules, recalls) take
 *   the key derived from the server vehicle, so they line up with the server's copy by themselves;
 * - tables without a vehicle (custom task names) match across the whole server: custom tasks by
 *   category + name, case-insensitively.
 *
 * Each server record matches at most one local row (first come, in local order).
 */
object SyncMerge {
    private const val DAY_MS = 86_400_000L

    fun plan(local: List<MergeRecord>, server: List<MergeRecord>): MergePlan {
        val serverByUuid = server.associateBy { it.entity to it.uuid }
        val serverLive = server.filter { !it.deleted }.groupBy { it.entity }
        val used = HashSet<Pair<String, String>>()
        val renames = LinkedHashMap<Pair<String, String>, String>()
        val matches = ArrayList<MergeMatch>()
        // Local vehicle uuid -> server vehicle uuid (only for vehicles the server has).
        val vehicleMap = HashMap<String, String>()

        fun link(l: MergeRecord, s: MergeRecord) {
            used += s.entity to s.uuid
            if (l.uuid != s.uuid) renames[l.entity to l.uuid] = s.uuid
            matches += MergeMatch(l.entity, l.uuid, s.uuid, winner(l, s), s.updatedAt)
        }

        val liveLocal = local.filter { !it.deleted }

        // Vehicles: uuid, then VIN, then description (a VIN match beats an earlier loose match).
        val localVehicles = liveLocal.filter { it.entity == VEHICLES }
        val pending = ArrayList<MergeRecord>()
        for (l in localVehicles) {
            val s = serverByUuid[VEHICLES to l.uuid]
            if (s != null) {
                link(l, s)
                if (!s.deleted) vehicleMap[l.uuid] = s.uuid
            } else {
                pending += l
            }
        }
        val serverVehicles = serverLive[VEHICLES].orEmpty()
        for (pass in 0..1) {
            val it = pending.iterator()
            while (it.hasNext()) {
                val l = it.next()
                val s = serverVehicles.firstOrNull { s ->
                    (VEHICLES to s.uuid) !in used && if (pass == 0) sameVin(l.fields, s.fields) else sameDescription(l.fields, s.fields)
                } ?: continue
                link(l, s)
                vehicleMap[l.uuid] = s.uuid
                it.remove()
            }
        }

        // Everything that belongs to a vehicle, parents first.
        for (table in SyncSchema.TABLES) {
            if (table.name == VEHICLES) continue
            for (l in liveLocal.filter { it.entity == table.name }) {
                val localVehicle = l.fields.str(VEHICLE_UUID)
                val serverVehicle = localVehicle?.let { vehicleMap[it] }
                val key = when (table.key) {
                    SyncSchema.Key.Random -> l.uuid
                    // Derived keys start with the vehicle uuid: re-derive from the server vehicle.
                    else -> if (localVehicle != null && serverVehicle != null && l.uuid.startsWith(localVehicle)) {
                        serverVehicle + l.uuid.removePrefix(localVehicle)
                    } else {
                        l.uuid
                    }
                }
                val byKey = serverByUuid[table.name to key]?.takeIf { (it.entity to it.uuid) !in used }
                if (byKey != null) {
                    link(l, byKey)
                    continue
                }
                if (key != l.uuid) renames[table.name to l.uuid] = key
                val global = !table.hasVehicle
                if (table.key != SyncSchema.Key.Random || (!global && serverVehicle == null)) continue
                val s = serverLive[table.name].orEmpty().firstOrNull { s ->
                    (s.entity to s.uuid) !in used && (global || s.fields.str(VEHICLE_UUID) == serverVehicle) && sameRecord(table.name, l.fields, s.fields)
                } ?: continue
                link(l, s)
            }
        }
        return MergePlan(renames, matches)
    }

    /**
     * What a merge pushes, from the local rows as they are after re-keying and applying the
     * server's data: rows the server doesn't have (base 0), matched rows whose local version is
     * newer (based on the server's version, so it isn't logged as a conflict), and local deletes
     * of records the server still has. Rows that came from the server are never sent back.
     */
    fun outgoing(local: List<OutgoingRecord>, server: List<RemoteRecord>, plan: MergePlan): List<OutgoingRecord> {
        val onServer = server.associateBy { it.entity to it.uuid }
        return local.mapNotNull { r ->
            val s = onServer[r.entity to r.uuid]
            val m = plan.match(r.entity, r.uuid)
            when {
                r.deletedAt != null -> s?.takeIf { it.deletedAt == null }?.let { r.copy(base = it.updatedAt) }
                m?.winner == MergeWinner.LOCAL -> r.copy(base = m.serverUpdatedAt)
                s != null -> null // matched or applied from the server: already the same there
                else -> r
            }
        }
    }

    /** True when every local live record's uuid is known to the server (nothing to ask about). */
    fun allKnown(local: List<MergeRecord>, server: List<MergeRecord>): Boolean {
        val keys = server.mapTo(HashSet()) { it.entity to it.uuid }
        return local.filter { !it.deleted }.all { (it.entity to it.uuid) in keys }
    }

    /**
     * True when every live server record is one of this phone's rows (by uuid): the server only has
     * what this phone pushed before (a first sync interrupted after some batches). Nothing to ask:
     * the first sync just goes on pushing. Asking instead offered "Replace", which would have
     * deleted the rows the interrupted push hadn't sent yet.
     */
    fun serverKnown(local: List<MergeRecord>, server: List<MergeRecord>): Boolean {
        val keys = local.filter { !it.deleted }.mapTo(HashSet()) { it.entity to it.uuid }
        return server.filter { !it.deleted }.all { (it.entity to it.uuid) in keys }
    }

    /**
     * The local versions a merge overwrites with the server's (matched rows whose server version
     * is newer, or deleted on the server), from the local rows after re-keying. Pushed before the
     * server's data is applied, stamped just older than the server's version so they always lose:
     * Garage Server then logs each as a conflict, and the phone's version stays restorable on the
     * Sync page instead of being silently replaced.
     */
    fun losers(local: List<OutgoingRecord>, plan: MergePlan): List<OutgoingRecord> = local.mapNotNull { r ->
        if (r.deletedAt != null) return@mapNotNull null
        val m = plan.match(r.entity, r.uuid)?.takeIf { it.winner == MergeWinner.SERVER } ?: return@mapNotNull null
        r.copy(updatedAt = minOf(r.updatedAt, m.serverUpdatedAt - 1).coerceAtLeast(0), base = 0, outboxSeq = null)
    }

    internal fun winner(l: MergeRecord, s: MergeRecord): MergeWinner = when {
        s.deleted -> if (l.updatedAt > s.updatedAt) MergeWinner.LOCAL else MergeWinner.SERVER
        sameContent(l.fields, s.fields) -> MergeWinner.SAME
        l.updatedAt > s.updatedAt -> MergeWinner.LOCAL
        else -> MergeWinner.SERVER
    }

    /** Field-by-field equality, ignoring the vehicle link (already matched) and null vs absent. */
    internal fun sameContent(a: JsonObject, b: JsonObject): Boolean {
        val keys = (a.keySet() + b.keySet()) - VEHICLE_UUID
        return keys.all { k -> sameValue(a.get(k), b.get(k)) }
    }

    private fun sameValue(x: JsonElement?, y: JsonElement?): Boolean {
        val xn = x == null || x.isJsonNull
        val yn = y == null || y.isJsonNull
        if (xn || yn) return xn && yn
        val xd = number(x!!)
        val yd = number(y!!)
        if (xd != null && yd != null) return abs(xd - yd) < 1e-9
        return x == y || (x.isJsonPrimitive && y.isJsonPrimitive && x.asString == y.asString)
    }

    private fun number(e: JsonElement): Double? {
        if (!e.isJsonPrimitive) return null
        val p = e.asJsonPrimitive
        return when {
            p.isNumber -> p.asDouble
            p.isBoolean -> if (p.asBoolean) 1.0 else 0.0
            else -> null
        }
    }

    // Vehicles

    internal fun vin(f: JsonObject): String? =
        f.str("vin")?.uppercase()?.filter { it.isLetterOrDigit() }?.takeIf { it.length >= 6 }

    internal fun sameVin(a: JsonObject, b: JsonObject): Boolean {
        val va = vin(a) ?: return false
        return va == vin(b)
    }

    internal fun sameDescription(a: JsonObject, b: JsonObject): Boolean {
        val va = vin(a)
        val vb = vin(b)
        if (va != null && vb != null) return false // both have VINs and they differ (else pass 0 matched)
        val makeA = norm(a.str("make")) ?: return false
        val modelA = norm(a.str("model")) ?: return false
        if (makeA != norm(b.str("make")) || modelA != norm(b.str("model"))) return false
        if (a.num("year") != b.num("year")) return false
        val trimA = norm(a.str("trim"))
        val trimB = norm(b.str("trim"))
        return trimA == null || trimB == null || trimA == trimB
    }

    // Records of a vehicle

    internal fun sameRecord(entity: String, a: JsonObject, b: JsonObject): Boolean {
        val llA = a.str("lubeLoggerId")?.takeIf { it != "0" }
        val llB = b.str("lubeLoggerId")?.takeIf { it != "0" }
        if (llA != null && llB != null) return llA == llB
        return when (entity) {
            "fuel_records" -> sameDay(a, b, "date") && near(a, b, "mileage", 0.05) &&
                (nearMoney(a, b, "totalCost") || near(a, b, "gallons", 0.0005))
            "charging_records" -> sameDay(a, b, "date") && near(a, b, "mileage", 0.05) &&
                (nearMoney(a, b, "totalCost") || near(a, b, "kwhAdded", 0.0005))
            "maintenance_records" -> sameDay(a, b, "date") && near(a, b, "mileage", 0.05) && nearMoney(a, b, "cost") &&
                (norm(a.str("taskName")) ?: norm(a.str("description"))) == (norm(b.str("taskName")) ?: norm(b.str("description")))
            "modification_records" -> sameDay(a, b, "date") && sameText(a, b, "title")
            "supply_records" -> sameDay(a, b, "date") && sameText(a, b, "description") && norm(a.str("partNumber")) == norm(b.str("partNumber"))
            "trip_records" -> sameDay(a, b, "startDate") && near(a, b, "startOdometer", 0.05)
            "custom_documents" -> sameText(a, b, "title") && norm(a.str("referenceNumber")) == norm(b.str("referenceNumber"))
            "custom_maintenance_rules" -> sameText(a, b, "taskName")
            "torque_specs" -> sameText(a, b, "component")
            "vehicle_notes" -> sameText(a, b, "title") && norm(a.str("content")) == norm(b.str("content"))
            SyncSchema.CUSTOM_TASKS -> sameText(a, b, "name") && a.str("category") == b.str("category")
            SyncSchema.RECURRING_COSTS -> sameText(a, b, "name") && a.str("category") == b.str("category") &&
                sameDay(a, b, "startDate") && nearMoney(a, b, "amount")
            // A table this version doesn't know: only identical content counts.
            else -> sameContent(a, b)
        }
    }

    private fun sameDay(a: JsonObject, b: JsonObject, k: String): Boolean {
        val x = a.num(k) ?: return false
        val y = b.num(k) ?: return false
        return Math.floorDiv(x.toLong(), DAY_MS) == Math.floorDiv(y.toLong(), DAY_MS)
    }

    private fun near(a: JsonObject, b: JsonObject, k: String, tolerance: Double): Boolean {
        val x = a.num(k) ?: return false
        val y = b.num(k) ?: return false
        return abs(x - y) <= tolerance
    }

    /** Money is equal to the cent; two blank (null or 0) amounts are equal too. */
    private fun nearMoney(a: JsonObject, b: JsonObject, k: String): Boolean {
        val x = a.num(k) ?: 0.0
        val y = b.num(k) ?: 0.0
        return abs(x - y) < 0.005
    }

    private fun sameText(a: JsonObject, b: JsonObject, k: String): Boolean {
        val x = norm(a.str(k)) ?: return false
        return x == norm(b.str(k))
    }

    internal fun norm(s: String?): String? = s?.trim()?.lowercase()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }

    private fun JsonObject.str(k: String): String? = get(k)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.num(k: String): Double? = get(k)?.takeIf { it.isJsonPrimitive }?.let { p ->
        if (p.asJsonPrimitive.isNumber) p.asDouble else p.asString.toDoubleOrNull()
    }

    private const val VEHICLES = "vehicles"
    private const val VEHICLE_UUID = "vehicleUuid"
}
