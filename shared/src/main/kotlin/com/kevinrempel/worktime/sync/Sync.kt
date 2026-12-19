package com.kevinrempel.worktime.sync

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BackupException
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.Contract
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.data.WorkRepository
import org.json.JSONObject

/*
 * Two-way sync between devices through a shared folder (e.g. a Nextcloud folder).
 *
 * Each device writes only its own file, worktime-sync-<device id>.json, with everything it knows,
 * and reads the files of the other devices. So two devices never write the same file and the
 * cloud never has to resolve a conflict. The data is split into records (one entry with its
 * breaks, one tag, one day's "What I did", ...). Every record carries the time it was last
 * changed or deleted; when two devices disagree, the newer version wins.
 */

/** An entry with its breaks: they are edited together, so they sync together. */
data class SessionRecord(val session: WorkSession, val breaks: List<BreakEntry>)

/** The "What I did" points of one day. */
data class TasksRecord(val date: String, val tasks: List<DayTask>)

/** What a device knows: all data, when each record changed ([meta]) and which were deleted when. */
data class SyncState(val data: BackupData, val meta: Map<String, Long>, val deleted: Map<String, Long>)

object SyncRecords {
    const val SETTINGS = "settings"
    fun place(id: Long) = "place:$id"
    fun tag(uid: String) = "tag:$uid"
    fun session(id: Long) = "session:$id"
    fun dayOff(date: String) = "dayoff:$date"
    fun tasks(date: String) = "tasks:$date"
    fun contract(id: Long) = "contract:$id"
    fun activity(id: Long) = "activity:$id"
    fun company(monthDay: String) = "company:$monthDay"

    /** Settings that belong to the phone, not to the data: they never sync. */
    fun sharedSettings(s: AppSettings): AppSettings = s.copy(statusNotification = true, samsungPill = false)

    /** [local] with the synced settings of [from]. */
    fun withSharedSettings(local: AppSettings, from: AppSettings): AppSettings =
        from.copy(statusNotification = local.statusNotification, samsungPill = local.samsungPill)

    /** All records of [d] by key. */
    fun of(d: BackupData): Map<String, Any> {
        val r = LinkedHashMap<String, Any>()
        r[SETTINGS] = sharedSettings(d.settings)
        d.places.forEach { r[place(it.id)] = it }
        d.tags.forEach { r[tag(it.uid)] = it }
        val breaks = d.breaks.groupBy { it.sessionId }
        d.sessions.forEach { s -> r[session(s.id)] = SessionRecord(s, breaks[s.id].orEmpty().sortedBy { it.id }) }
        d.daysOff.forEach { r[dayOff(it.date)] = it }
        d.tasks.groupBy { it.date }.forEach { (date, list) ->
            // Ids and positions say nothing a person changed; only the points in order count.
            r[tasks(date)] = TasksRecord(date, list.sortedBy { it.position }.mapIndexed { i, t -> t.copy(id = 0, position = i) })
        }
        d.contracts.forEach { r[contract(it.id)] = it }
        d.activities.forEach { r[activity(it.id)] = it }
        d.companyDays.forEach { r[company(it.monthDay)] = it }
        return r
    }

    /** Puts records back together into data. [base] gives what records don't hold (time, version, phone settings). */
    fun build(records: Map<String, Any>, base: BackupData): BackupData {
        val v = records.values
        val sessions = v.filterIsInstance<SessionRecord>().sortedBy { it.session.startTime }
        var taskId = 0L
        return BackupData(
            createdAt = base.createdAt,
            appVersion = base.appVersion,
            settings = (records[SETTINGS] as? AppSettings)?.let { withSharedSettings(base.settings, it) } ?: base.settings,
            places = v.filterIsInstance<Place>().sortedBy { it.id },
            tags = v.filterIsInstance<NfcTag>().sortedBy { it.uid },
            sessions = sessions.map { it.session },
            breaks = sessions.flatMap { it.breaks },
            daysOff = v.filterIsInstance<DayOff>().sortedBy { it.date },
            tasks = v.filterIsInstance<TasksRecord>().sortedBy { it.date }.flatMap { r -> r.tasks.map { it.copy(id = ++taskId) } },
            contracts = v.filterIsInstance<Contract>().sortedBy { it.validFrom },
            activities = v.filterIsInstance<Activity>().sortedBy { it.id },
            companyDays = v.filterIsInstance<CompanyDay>().sortedBy { it.monthDay },
        )
    }
}

object SyncMerge {
    private sealed interface Version { val time: Long }
    private data class Present(val record: Any, override val time: Long) : Version
    private data class Deleted(override val time: Long) : Version

    private fun version(records: Map<String, Any>, s: SyncState, key: String): Version? {
        val rec = records[key]
        val del = s.deleted[key]
        return when {
            rec != null && (del == null || (s.meta[key] ?: 0L) >= del) -> Present(rec, s.meta[key] ?: 0L)
            del != null -> Deleted(del)
            else -> null
        }
    }

    /**
     * Newer wins, per record. On a tie a deletion wins, and between two different versions the
     * same one is picked on every device (by their text), so all devices end up alike.
     */
    private fun newer(a: Version?, b: Version?): Version? = when {
        a == null -> b
        b == null -> a
        a.time != b.time -> if (a.time > b.time) a else b
        a is Deleted -> a
        b is Deleted -> b
        else -> if ((a as Present).record.toString() >= (b as Present).record.toString()) a else b
    }

    /** What both devices know together. The same for merge(a, b) and merge(b, a). */
    fun merge(a: SyncState, b: SyncState): SyncState {
        val ra = SyncRecords.of(a.data)
        val rb = SyncRecords.of(b.data)
        val keys = (ra.keys + rb.keys + a.deleted.keys + b.deleted.keys).toSortedSet()
        val records = LinkedHashMap<String, Any>()
        val meta = HashMap<String, Long>()
        val deleted = HashMap<String, Long>()
        for (k in keys) {
            when (val w = newer(version(ra, a, k), version(rb, b, k))) {
                is Present -> { records[k] = w.record; meta[k] = w.time }
                is Deleted -> deleted[k] = w.time
                null -> {}
            }
        }
        return SyncState(SyncRecords.build(records, a.data), meta, deleted)
    }
}

/** The file one device writes into the shared folder. */
object SyncCodec {
    const val FORMAT = "worktime-sync"
    const val VERSION = 1
    const val PREFIX = "worktime-sync-"

    data class DeviceFile(val deviceId: String, val deviceName: String, val writtenAt: Long, val state: SyncState)

    fun fileName(deviceId: String) = "$PREFIX$deviceId.json"

    fun encode(state: SyncState, deviceId: String, deviceName: String, now: Long): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("deviceId", deviceId)
            .put("deviceName", deviceName)
            .put("writtenAt", now)
            .put("data", JSONObject(BackupCodec.encode(state.data)))
            .put("meta", JSONObject().also { o -> state.meta.toSortedMap().forEach { (k, v) -> o.put(k, v) } })
            .put("deleted", JSONObject().also { o -> state.deleted.toSortedMap().forEach { (k, v) -> o.put(k, v) } })
        return root.toString(1)
    }

    fun decode(text: String): DeviceFile {
        val root = try { JSONObject(text) } catch (e: Exception) { throw BackupException("not a WorkTime sync file", e) }
        if (root.optString("format") != FORMAT) throw BackupException("not a WorkTime sync file")
        if (root.optInt("version", 0) > VERSION) throw BackupException("made by a newer WorkTime; update the app first")
        try {
            val data = BackupCodec.decode(root.getJSONObject("data").toString())
            fun times(name: String): Map<String, Long> = root.optJSONObject(name)?.let { o -> o.keys().asSequence().associateWith { o.getLong(it) } } ?: emptyMap()
            return DeviceFile(
                deviceId = root.getString("deviceId"),
                deviceName = root.optString("deviceName"),
                writtenAt = root.optLong("writtenAt"),
                state = SyncState(data, times("meta"), times("deleted")),
            )
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("damaged sync file", e)
        }
    }
}

/** The folder the devices share. Implemented with Android's document access and with plain files. Calls may block. */
interface SyncFolder {
    fun list(): List<String>
    fun read(name: String): String
    /** Creates or replaces the file. */
    fun write(name: String, text: String)
}

/** One sync run: read the other devices' files, merge, update this device, write this device's file. */
class SyncEngine(private val repo: WorkRepository, private val deviceId: String, private val deviceName: String) {

    data class Result(
        /** Names of the other devices found in the folder. */
        val devices: List<String>,
        /** True if something here changed because of another device. */
        val changedHere: Boolean,
        /** Sync files that couldn't be read (e.g. written by a newer app version). */
        val unreadable: List<String>,
    )

    val ownFile: String get() = SyncCodec.fileName(deviceId)

    /** Blocking file access: call from a background thread. */
    suspend fun sync(folder: SyncFolder, now: Long = System.currentTimeMillis()): Result {
        val others = mutableListOf<SyncCodec.DeviceFile>()
        val unreadable = mutableListOf<String>()
        for (name in folder.list()) {
            if (!name.startsWith(SyncCodec.PREFIX) || !name.endsWith(".json") || name == ownFile) continue
            runCatching { SyncCodec.decode(folder.read(name)) }
                .onSuccess { if (it.deviceId != deviceId) others += it }
                .onFailure { unreadable += name }
        }
        val (merged, changed) = repo.mergeSync(others.map { it.state })
        folder.write(ownFile, SyncCodec.encode(merged, deviceId, deviceName, now))
        return Result(others.map { it.deviceName.ifBlank { it.deviceId } }, changed, unreadable)
    }
}
