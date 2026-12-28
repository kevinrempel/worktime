package com.kevinrempel.worktime.sync

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BackupCodec
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BackupException
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.data.WorkSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/*
 * Two-way sync between devices (the phone and the desktop app) through a shared folder, e.g. a
 * Nextcloud or Seafile folder.
 *
 * Each device writes only its own file, worktime-sync-<device id>.json, with everything it knows,
 * and reads the files of the other devices. So two devices never write the same file and the
 * cloud never has to resolve a conflict. The data is split into records (one entry with its
 * breaks, one tag, one day's "What I did", ...). Every record carries the time it was last
 * changed or deleted; when two devices disagree, the newer version wins.
 *
 * The change times come from [SyncTracker]: it compares the data with what it saw last time,
 * so the rest of the app doesn't need to know about sync at all.
 */

/** An entry with its breaks: they are edited together, so they sync together. */
data class SessionRecord(val session: WorkSession, val breaks: List<BreakEntry>)

/** The "What I did" points of one day. */
data class TasksRecord(val date: String, val tasks: List<DayTask>)

/**
 * What a device knows: all data, when each record changed ([meta]) and which were deleted when.
 * [base] says, per record or deletion, the change time of the version it was made on top of; so
 * two changes made without knowing of each other can be told apart from one after the other.
 */
data class SyncState(
    val data: BackupData,
    val meta: Map<String, Long>,
    val deleted: Map<String, Long>,
    val base: Map<String, Long> = emptyMap(),
)

/**
 * The same record was changed on two devices without either knowing of the other change.
 * The newer change was kept; [lost] is the other one. A record of null means "deleted".
 */
data class SyncConflict(
    val key: String,
    val kept: Any?, val keptTime: Long, val keptBy: String,
    val lost: Any?, val lostTime: Long, val lostBy: String,
)

object SyncRecords {
    const val SETTINGS = "settings"
    fun place(id: Long) = "place:$id"
    fun tag(uid: String) = "tag:$uid"
    fun session(id: Long) = "session:$id"
    fun dayOff(date: String) = "dayoff:$date"
    fun tasks(date: String) = "tasks:$date"
    fun hours(validFrom: String) = "hours:$validFrom"
    fun activity(id: Long) = "activity:$id"
    fun company(monthDay: String) = "company:$monthDay"

    /** Settings that belong to the phone, not to the data: they never sync. */
    fun sharedSettings(s: AppSettings): AppSettings = s.copy(statusNotification = true, samsungPill = false)

    /** [local] with the synced settings of [from]. */
    fun withSharedSettings(local: AppSettings, from: AppSettings): AppSettings =
        from.copy(statusNotification = local.statusNotification, samsungPill = local.samsungPill)

    /** All records of [d] by key. Ids that say nothing a person changed are left out (set to 0). */
    fun of(d: BackupData): Map<String, Any> {
        val r = LinkedHashMap<String, Any>()
        r[SETTINGS] = sharedSettings(d.settings)
        d.places.forEach { r[place(it.id)] = it }
        d.tags.forEach { r[tag(it.uid)] = it }
        val breaks = d.breaks.groupBy { it.sessionId }
        d.sessions.forEach { s -> r[session(s.id)] = SessionRecord(s, breaks[s.id].orEmpty().sortedBy { it.id }) }
        d.daysOff.forEach { r[dayOff(it.date)] = it }
        d.tasks.groupBy { it.date }.forEach { (date, list) ->
            r[tasks(date)] = TasksRecord(date, list.sortedBy { it.position }.mapIndexed { i, t -> t.copy(id = 0, position = i) })
        }
        d.hourChanges.forEach { r[hours(it.validFrom)] = it.copy(id = 0) }
        d.activities.forEach { r[activity(it.id)] = it }
        d.companyDays.forEach { r[company(it.monthDay)] = it }
        return r
    }

    /** Puts records back together into data. [base] gives what records don't hold (time, version, phone settings). */
    fun build(records: Map<String, Any>, base: BackupData): BackupData {
        val v = records.values
        val sessions = closeExtraOpen(v.filterIsInstance<SessionRecord>().sortedBy { it.session.startTime })
        return BackupData(
            createdAt = base.createdAt,
            appVersion = base.appVersion,
            settings = (records[SETTINGS] as? AppSettings)?.let { withSharedSettings(base.settings, it) } ?: base.settings,
            places = v.filterIsInstance<Place>().sortedWith(compareBy({ it.sortOrder }, { it.id })),
            tags = v.filterIsInstance<NfcTag>().sortedBy { it.name.lowercase() },
            sessions = sessions.map { it.session },
            breaks = sessions.flatMap { it.breaks },
            daysOff = v.filterIsInstance<DayOff>().sortedBy { it.date },
            tasks = v.filterIsInstance<TasksRecord>().sortedBy { it.date }.flatMap { it.tasks },
            activities = v.filterIsInstance<Activity>().sortedWith(compareBy({ it.sortOrder }, { it.id })),
            hourChanges = v.filterIsInstance<HoursChange>().sortedBy { it.validFrom },
            companyDays = v.filterIsInstance<CompanyDay>().sortedBy { it.monthDay },
        )
    }

    /**
     * Signed in on two devices at once (e.g. offline): only the latest entry stays open, an earlier
     * open one ends where the next one starts, as if you had switched places.
     */
    private fun closeExtraOpen(sorted: List<SessionRecord>): List<SessionRecord> {
        val lastOpen = sorted.lastOrNull { it.session.endTime == null } ?: return sorted
        return sorted.mapIndexed { i, r ->
            if (r.session.endTime != null || r === lastOpen) return@mapIndexed r
            val end = sorted.getOrNull(i + 1)?.session?.startTime ?: lastOpen.session.startTime
            r.copy(
                session = r.session.copy(endTime = maxOf(r.session.startTime, end)),
                breaks = r.breaks.map { b -> if (b.endTime == null) b.copy(endTime = maxOf(b.startTime, end)) else b },
            )
        }
    }

    /** A short fingerprint of a record, to notice that it changed. */
    fun fingerprint(record: Any): Long {
        var h = -0x340d631b7bdddcdbL // FNV-1a, 64 bit
        for (c in record.toString()) {
            h = h xor c.code.toLong()
            h *= 0x100000001b3L
        }
        return h
    }
}

object SyncMerge {
    private sealed interface Version { val time: Long; val base: Long }
    private data class Present(val record: Any, override val time: Long, override val base: Long) : Version
    private data class Deleted(override val time: Long, override val base: Long) : Version

    private fun version(records: Map<String, Any>, s: SyncState, key: String): Version? {
        val rec = records[key]
        val del = s.deleted[key]
        val base = s.base[key] ?: 0L
        return when {
            rec != null && (del == null || (s.meta[key] ?: 0L) >= del) -> Present(rec, s.meta[key] ?: 0L, base)
            del != null -> Deleted(del, base)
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

    private fun same(a: Version, b: Version) = when {
        a is Deleted && b is Deleted -> true
        a is Present && b is Present -> a.record == b.record
        else -> false
    }

    /** Neither change was made on top of the other: both devices changed the record on their own. */
    private fun conflict(a: Version?, b: Version?): Boolean =
        a != null && b != null && !same(a, b) && a.base < b.time && b.base < a.time

    /**
     * What both devices know together. The same records for merge(a, b) and merge(b, a); [a] gives
     * the phone settings. Records both changed on their own are added to [conflicts], named
     * [aName] and [bName].
     */
    fun merge(
        a: SyncState, b: SyncState,
        aName: String = "", bName: String = "",
        conflicts: MutableList<SyncConflict>? = null,
    ): SyncState {
        val ra = SyncRecords.of(a.data)
        val rb = SyncRecords.of(b.data)
        val keys = (ra.keys + rb.keys + a.deleted.keys + b.deleted.keys).toSortedSet()
        val records = LinkedHashMap<String, Any>()
        val meta = HashMap<String, Long>()
        val deleted = HashMap<String, Long>()
        val base = HashMap<String, Long>()
        for (k in keys) {
            val va = version(ra, a, k)
            val vb = version(rb, b, k)
            val w = newer(va, vb)
            if (conflicts != null && conflict(va, vb)) {
                val (lost, lostBy) = if (w === va) vb!! to bName else va!! to aName
                conflicts += SyncConflict(
                    k,
                    (w as? Present)?.record, w!!.time, if (w === va) aName else bName,
                    (lost as? Present)?.record, lost.time, lostBy,
                )
            }
            when (w) {
                is Present -> { records[k] = w.record; meta[k] = w.time; base[k] = w.base }
                is Deleted -> { deleted[k] = w.time; base[k] = w.base }
                null -> {}
            }
        }
        return SyncState(SyncRecords.build(records, a.data), meta, deleted, base)
    }
}

/**
 * What this device knows about its own records: a fingerprint, the change time and the base
 * (see [SyncState.base]) of each, and when records were deleted. Kept in a small file on the
 * device, never in the shared folder.
 */
class SyncMeta(
    val records: MutableMap<String, Entry> = HashMap(),
    val deleted: MutableMap<String, Long> = HashMap(),
    val deletedBase: MutableMap<String, Long> = HashMap(),
) {
    data class Entry(val fingerprint: Long, val time: Long, val base: Long = 0)

    fun state(data: BackupData) = SyncState(
        data,
        records.mapValues { it.value.time },
        HashMap(deleted),
        records.mapValues { it.value.base } + deletedBase,
    )

    fun encode(): String {
        val r = JSONObject()
        records.toSortedMap().forEach { (k, e) -> r.put(k, JSONObject().put("f", e.fingerprint).put("t", e.time).put("b", e.base)) }
        val d = JSONObject()
        deleted.toSortedMap().forEach { (k, t) -> d.put(k, JSONObject().put("t", t).put("b", deletedBase[k] ?: 0L)) }
        return JSONObject().put("records", r).put("deleted", d).toString()
    }

    companion object {
        fun decode(text: String): SyncMeta {
            val root = JSONObject(text)
            val m = SyncMeta()
            root.optJSONObject("records")?.let { r ->
                r.keys().forEach { k -> r.getJSONObject(k).let { m.records[k] = Entry(it.getLong("f"), it.getLong("t"), it.optLong("b")) } }
            }
            root.optJSONObject("deleted")?.let { d ->
                d.keys().forEach { k -> d.getJSONObject(k).let { m.deleted[k] = it.getLong("t"); m.deletedBase[k] = it.optLong("b") } }
            }
            return m
        }
    }
}

/**
 * Notices what changed on this device and when: compares the data with the fingerprints it saw
 * last time. Run it after every change (the app does it on every new snapshot) and before each sync.
 * [load] returns the saved state (null the first time), [save] keeps it.
 */
class SyncTracker(private val load: () -> String?, private val save: (String) -> Unit) {
    private val mutex = Mutex()
    private var meta: SyncMeta? = null
    private var saved = false

    private fun current(): SyncMeta = meta ?: run {
        val text = load()
        saved = text != null
        (text?.let { runCatching { SyncMeta.decode(it) }.getOrNull() } ?: SyncMeta()).also { meta = it }
    }

    /** Runs [block] with the tracker's state; nothing else changes it meanwhile. */
    suspend fun <T> locked(block: suspend (SyncMeta) -> T): T = mutex.withLock { block(current()) }

    /** Notes the changes in [data] since last time. Returns true if something changed. Call inside [locked]. */
    fun stamp(meta: SyncMeta, data: BackupData, now: Long): Boolean {
        // A new install that has nothing of its own yet: its built-in places, activities and settings
        // must not win over another device's data, so they count as older than everything.
        val fresh = !saved && data.sessions.isEmpty() && data.daysOff.isEmpty() && data.tasks.isEmpty()
        val time = if (fresh) 0L else now
        var changed = false
        val records = SyncRecords.of(data)
        for ((k, rec) in records) {
            val f = SyncRecords.fingerprint(rec)
            val old = meta.records[k]
            if (old?.fingerprint != f) {
                // Made on top of the version this device had (or of its deletion).
                meta.records[k] = SyncMeta.Entry(f, time, old?.time ?: meta.deleted[k] ?: 0L)
                meta.deleted.remove(k)
                meta.deletedBase.remove(k)
                changed = true
            }
        }
        for (k in meta.records.keys - records.keys) {
            meta.deletedBase[k] = meta.records.remove(k)!!.time
            meta.deleted[k] = now
            changed = true
        }
        if (changed || !saved) persist(meta)
        return changed
    }

    /** Takes over the merged state as this device's own. Call inside [locked]. */
    fun adopt(meta: SyncMeta, merged: SyncState) {
        meta.records.clear()
        meta.deleted.clear()
        meta.deletedBase.clear()
        SyncRecords.of(merged.data).forEach { (k, rec) ->
            meta.records[k] = SyncMeta.Entry(SyncRecords.fingerprint(rec), merged.meta[k] ?: 0L, merged.base[k] ?: 0L)
        }
        meta.deleted.putAll(merged.deleted)
        merged.deleted.keys.forEach { k -> meta.deletedBase[k] = merged.base[k] ?: 0L }
        persist(meta)
    }

    private fun persist(meta: SyncMeta) {
        save(meta.encode())
        saved = true
    }
}

/** The file one device writes into the shared folder. */
object SyncCodec {
    const val FORMAT = "worktime-sync"
    const val VERSION = 1
    const val PREFIX = "worktime-sync-"

    data class DeviceFile(val deviceId: String, val deviceName: String, val writtenAt: Long, val state: SyncState)

    fun fileName(deviceId: String) = "$PREFIX$deviceId.json"

    /** True if [file] already holds what [state] from [deviceName] would write: only the write time differs. */
    fun sameContent(file: DeviceFile, state: SyncState, deviceName: String): Boolean =
        file.deviceName == deviceName && content(file.state) == content(state)

    private fun content(s: SyncState) = encode(s.copy(data = s.data.copy(createdAt = 0)), "", "", 0)

    fun encode(state: SyncState, deviceId: String, deviceName: String, now: Long): String =
        JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("deviceId", deviceId)
            .put("deviceName", deviceName)
            .put("writtenAt", now)
            .put("data", JSONObject(BackupCodec.encode(state.data)))
            .put("meta", JSONObject().also { o -> state.meta.toSortedMap().forEach { (k, v) -> o.put(k, v) } })
            .put("deleted", JSONObject().also { o -> state.deleted.toSortedMap().forEach { (k, v) -> o.put(k, v) } })
            .put("base", JSONObject().also { o -> state.base.toSortedMap().forEach { (k, v) -> o.put(k, v) } })
            .toString(1)

    fun decode(text: String): DeviceFile {
        val root = try { JSONObject(text) } catch (e: Exception) { throw BackupException("not a WorkTime sync file", e) }
        if (root.optString("format") != FORMAT) throw BackupException("not a WorkTime sync file")
        if (root.optInt("version", 0) > VERSION) throw BackupException("made by a newer WorkTime; update the app first")
        try {
            val data = BackupCodec.decode(root.getJSONObject("data").toString())
            fun times(name: String): Map<String, Long> =
                root.optJSONObject(name)?.let { o -> o.keys().asSequence().associateWith { o.getLong(it) } } ?: emptyMap()
            return DeviceFile(
                deviceId = root.getString("deviceId"),
                deviceName = root.optString("deviceName"),
                writtenAt = root.optLong("writtenAt"),
                state = SyncState(data, times("meta"), times("deleted"), times("base")),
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

/**
 * A change that sync replaced because the same record was changed on another device at the
 * same time (see [SyncConflict]). [kept] and [lost] are the record as a small backup file (null =
 * deleted), so the lost version can be taken back later.
 */
data class ConflictNote(
    val key: String,
    val detectedAt: Long,
    val keptBy: String, val keptTime: Long, val kept: String?,
    val lostBy: String, val lostTime: Long, val lost: String?,
    /** The user has seen it in the list. */
    val seen: Boolean = false,
) {
    val keptRecord: Any? get() = kept?.let { RecordCodec.decode(key, it) }
    val lostRecord: Any? get() = lost?.let { RecordCodec.decode(key, it) }
}

/** One record as a backup file holding only that record. */
object RecordCodec {
    fun encode(key: String, record: Any, settings: com.kevinrempel.worktime.data.AppSettings): String =
        BackupCodec.encode(
            SyncRecords.build(
                mapOf(key to record),
                BackupData(0, "", settings, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
            ),
        )

    fun decode(key: String, text: String): Any? = SyncRecords.of(BackupCodec.decode(text))[key]
}

/** The changes sync replaced, newest first, kept on this device until dismissed. */
class ConflictLog(private val load: () -> String?, private val save: (String) -> Unit) {
    private var notes: List<ConflictNote>? = null

    @Synchronized
    fun all(): List<ConflictNote> = notes ?: (load()?.let { runCatching { decode(it) }.getOrNull() } ?: emptyList()).also { notes = it }

    /** Adds new conflicts; one already noted (same record and versions) is not added again. Returns how many were new. */
    @Synchronized
    fun add(found: List<SyncConflict>, settings: com.kevinrempel.worktime.data.AppSettings, now: Long): Int {
        val old = all()
        val fresh = found.filter { c -> old.none { it.key == c.key && it.keptTime == c.keptTime && it.lostTime == c.lostTime } }
            .map { c ->
                ConflictNote(
                    c.key, now,
                    c.keptBy, c.keptTime, c.kept?.let { RecordCodec.encode(c.key, it, settings) },
                    c.lostBy, c.lostTime, c.lost?.let { RecordCodec.encode(c.key, it, settings) },
                )
            }
        if (fresh.isNotEmpty()) store((fresh + old).take(MAX))
        return fresh.size
    }

    @Synchronized
    fun remove(note: ConflictNote) = store(all().filter { !(it.key == note.key && it.detectedAt == note.detectedAt) })

    @Synchronized
    fun clear() = store(emptyList())

    @Synchronized
    fun markSeen() = store(all().map { it.copy(seen = true) })

    private fun store(l: List<ConflictNote>) {
        notes = l
        save(encode(l))
    }

    companion object {
        const val MAX = 50

        fun encode(l: List<ConflictNote>): String = org.json.JSONArray(l.map { n ->
            JSONObject().put("key", n.key).put("detectedAt", n.detectedAt)
                .put("keptBy", n.keptBy).put("keptTime", n.keptTime).put("kept", n.kept ?: JSONObject.NULL)
                .put("lostBy", n.lostBy).put("lostTime", n.lostTime).put("lost", n.lost ?: JSONObject.NULL)
                .put("seen", n.seen)
        }).toString()

        fun decode(text: String): List<ConflictNote> {
            val a = org.json.JSONArray(text)
            return (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                fun str(k: String) = if (o.isNull(k)) null else o.getString(k)
                ConflictNote(
                    o.getString("key"), o.getLong("detectedAt"),
                    o.getString("keptBy"), o.getLong("keptTime"), str("kept"),
                    o.getString("lostBy"), o.getLong("lostTime"), str("lost"),
                    o.optBoolean("seen"),
                )
            }
        }
    }
}

/** One sync run: read the other devices' files, merge, update this device, write this device's file. */
class SyncEngine(
    private val repo: WorkRepository,
    private val tracker: SyncTracker,
    private val deviceId: String,
    private val deviceName: String,
    private val appVersion: String = "",
    private val conflicts: ConflictLog? = null,
) {
    data class Result(
        /** Names of the other devices found in the folder. */
        val devices: List<String>,
        /** True if something here changed because of another device. */
        val changedHere: Boolean,
        /** Sync files that couldn't be read (e.g. written by a newer app version). */
        val unreadable: List<String>,
        /** How many records were changed on two devices at once (new ones only). */
        val newConflicts: Int = 0,
    )

    val ownFile: String get() = SyncCodec.fileName(deviceId)

    /** Blocking file access: call from a background thread. */
    suspend fun sync(folder: SyncFolder, now: Long = System.currentTimeMillis()): Result {
        val others = mutableListOf<SyncCodec.DeviceFile>()
        val unreadable = mutableListOf<String>()
        val names = folder.list()
        for (name in names) {
            if (!name.startsWith(SyncCodec.PREFIX) || !name.endsWith(".json") || name == ownFile) continue
            runCatching { SyncCodec.decode(folder.read(name)) }
                .onSuccess { if (it.deviceId != deviceId) others += it }
                .onFailure { unreadable += name }
        }
        var merged: SyncState? = null
        val found = mutableListOf<SyncConflict>()
        val changed = tracker.locked { meta ->
            val replaced = repo.replaceAllWith { current ->
                tracker.stamp(meta, current, now)
                val m = others.fold(meta.state(current)) { acc, o ->
                    SyncMerge.merge(acc, o.state, deviceName, o.deviceName.ifBlank { o.deviceId }, found)
                }
                merged = m
                val before = SyncRecords.of(current).mapValues { SyncRecords.fingerprint(it.value) }
                val after = SyncRecords.of(m.data).mapValues { SyncRecords.fingerprint(it.value) }
                if (before == after) null else m.data
            }
            tracker.adopt(meta, merged!!)
            replaced
        }
        val newConflicts = conflicts?.add(found, merged!!.data.settings, now) ?: 0
        val own = merged!!.let { it.copy(data = it.data.copy(createdAt = now, appVersion = appVersion)) }
        // Only when something in it changed: storage apps like Nextcloud keep every upload as a new version.
        val old = if (ownFile in names) runCatching { SyncCodec.decode(folder.read(ownFile)) }.getOrNull() else null
        if (old == null || !SyncCodec.sameContent(old, own, deviceName)) folder.write(ownFile, SyncCodec.encode(own, deviceId, deviceName, now))
        return Result(others.map { it.deviceName.ifBlank { it.deviceId } }, changed, unreadable, newConflicts)
    }

    /**
     * Puts the replaced version of [note] back, as a new change on this device: it goes to the
     * other devices with the next sync. Returns false if the version can't be read.
     */
    suspend fun takeBack(note: ConflictNote): Boolean {
        val lost = runCatching { note.lostRecord }.getOrElse { return false }
        if (lost == null && note.lost != null) return false
        repo.replaceAllWith { current ->
            val records = LinkedHashMap(SyncRecords.of(current))
            if (lost == null) records.remove(note.key) else records[note.key] = lost
            SyncRecords.build(records, current)
        }
        conflicts?.remove(note)
        return true
    }
}
