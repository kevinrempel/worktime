package com.kevinrempel.worktime.desktop

import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BackupData
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.Contract
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.SettingsSource
import com.kevinrempel.worktime.data.SyncMeta
import com.kevinrempel.worktime.data.WorkDao
import com.kevinrempel.worktime.data.WorkSession
import com.kevinrempel.worktime.sync.SyncCodec
import com.kevinrempel.worktime.sync.SyncFolder
import com.kevinrempel.worktime.sync.SyncState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.util.Properties
import java.util.UUID

/** Where the desktop app keeps its files (XDG base directories, as on Debian). */
object Paths {
    private val home = System.getProperty("user.home")
    val dataDir: File = File(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "worktime")
    val configDir: File = File(System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.config", "worktime")
    val stateFile = File(dataDir, "state.json")
    val configFile = File(configDir, "desktop.properties")
}

/** Writes [text] to [file] so that a crash never leaves half a file: temp file, then rename. */
fun writeAtomically(file: File, text: String) {
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, file.name + ".part")
    tmp.writeText(text, Charsets.UTF_8)
    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/** Settings of this computer: sync folder, device id, mail password (readable only by the user). */
class DesktopConfig {
    private val props = Properties()

    init {
        if (Paths.configFile.exists()) Paths.configFile.inputStream().use { props.load(it) }
        if (props.getProperty("deviceId").isNullOrBlank()) set("deviceId", UUID.randomUUID().toString().take(8))
    }

    operator fun get(key: String): String? = props.getProperty(key)?.takeIf { it.isNotBlank() }

    fun set(key: String, value: String?) {
        if (value == null) props.remove(key) else props.setProperty(key, value)
        Paths.configDir.mkdirs()
        val text = java.io.StringWriter().also { props.store(it, "WorkTime desktop") }.toString()
        writeAtomically(Paths.configFile, text)
        // The file can hold the mail password: only the user may read it.
        runCatching {
            Files.setPosixFilePermissions(Paths.configFile.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))
        }
    }

    val deviceId: String get() = this["deviceId"]!!
    val deviceName: String get() = this["deviceName"] ?: runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrDefault("Desktop")
}

class DesktopSettings(initial: AppSettings) : SettingsSource {
    private val s = MutableStateFlow(initial)
    override val state: StateFlow<AppSettings> = s
    override fun update(transform: (AppSettings) -> AppSettings) = s.update(transform)
}

val DEFAULT_SETTINGS = AppSettings(
    dailyTargetMinutes = listOf(480, 480, 480, 480, 480, 0, 0),
    trackingStart = LocalDate.now(),
    startingBalanceMinutes = 0,
    csvGermanFormat = true,
)

/**
 * The database of the desktop app: everything in memory, saved as one JSON file
 * (the same format as a sync file). The data is small (a few thousand rows at most).
 */
class MemoryDao : WorkDao {
    private val places = MutableStateFlow(Place.DEFAULTS)
    private val tags = MutableStateFlow(listOf<NfcTag>())
    private val sessions = MutableStateFlow(listOf<WorkSession>())
    private val breaks = MutableStateFlow(listOf<BreakEntry>())
    private val daysOff = MutableStateFlow(listOf<DayOff>())
    private val tasks = MutableStateFlow(listOf<DayTask>())
    private val contracts = MutableStateFlow(listOf<Contract>())
    private val activities = MutableStateFlow(Activity.DEFAULTS)
    private val companyDays = MutableStateFlow(listOf<CompanyDay>())
    private val meta = MutableStateFlow(mapOf<String, SyncMeta>())
    private var nextId = 1_000L

    /** Fills the store from a saved state. */
    fun load(s: SyncState) {
        val d = s.data
        places.value = d.places; tags.value = d.tags; sessions.value = d.sessions; breaks.value = d.breaks
        daysOff.value = d.daysOff; tasks.value = d.tasks; contracts.value = d.contracts
        activities.value = d.activities; companyDays.value = d.companyDays
        meta.value = s.meta.mapValues { (k, t) -> SyncMeta(k, t, false) } + s.deleted.mapValues { (k, t) -> SyncMeta(k, t, true) }
    }

    private fun newId(): Long = synchronized(this) { nextId++ }

    override fun places(): Flow<List<Place>> = places.map { l -> l.sortedWith(compareBy({ it.sortOrder }, { it.id })) }
    override suspend fun place(id: Long) = places.value.find { it.id == id }
    override suspend fun insertPlace(place: Place): Long {
        val p = if (place.id != 0L) place else place.copy(id = newId()); places.update { it + p }; return p.id
    }
    override suspend fun updatePlaces(places: List<Place>) {
        val byId = places.associateBy { it.id }
        this.places.update { l -> l.map { byId[it.id] ?: it } }
    }
    override suspend fun deletePlace(place: Place) = places.update { l -> l.filter { it.id != place.id } }
    override suspend fun maxPlaceOrder() = places.value.maxOfOrNull { it.sortOrder } ?: -1
    override suspend fun placeUses(id: Long) =
        sessions.value.count { it.placeId == id || it.returnPlaceId == id } + tags.value.count { it.placeId == id }

    override fun tags(): Flow<List<NfcTag>> = tags.map { l -> l.sortedBy { it.name.lowercase() } }
    override suspend fun tag(uid: String) = tags.value.find { it.uid == uid }
    override suspend fun upsertTag(tag: NfcTag) = tags.update { l -> l.filter { it.uid != tag.uid } + tag }
    override suspend fun deleteTag(tag: NfcTag) = tags.update { l -> l.filter { it.uid != tag.uid } }

    override fun sessions(): Flow<List<WorkSession>> = sessions.map { l -> l.sortedBy { it.startTime } }
    override suspend fun openSession() = sessions.value.filter { it.endTime == null }.maxByOrNull { it.startTime }
    override suspend fun lastClosedSession() = sessions.value.filter { it.endTime != null }.maxByOrNull { it.endTime!! }
    override suspend fun insertSession(session: WorkSession): Long {
        val s = if (session.id != 0L) session else session.copy(id = newId()); sessions.update { it + s }; return s.id
    }
    override suspend fun updateSession(session: WorkSession) = sessions.update { l -> l.map { if (it.id == session.id) session else it } }
    override suspend fun deleteSession(session: WorkSession) {
        sessions.update { l -> l.filter { it.id != session.id } }
        breaks.update { l -> l.filter { it.sessionId != session.id } } // like ON DELETE CASCADE
    }

    override fun breaks(): Flow<List<BreakEntry>> = breaks.map { l -> l.sortedBy { it.startTime } }
    override suspend fun anyOpenBreak() = breaks.value.filter { it.endTime == null }.maxByOrNull { it.startTime }
    override suspend fun openBreak(sessionId: Long) = breaks.value.find { it.sessionId == sessionId && it.endTime == null }
    override suspend fun insertBreak(entry: BreakEntry): Long {
        val b = if (entry.id != 0L) entry else entry.copy(id = newId()); breaks.update { it + b }; return b.id
    }
    override suspend fun updateBreak(entry: BreakEntry) = breaks.update { l -> l.map { if (it.id == entry.id) entry else it } }
    override suspend fun deleteBreak(entry: BreakEntry) = breaks.update { l -> l.filter { it.id != entry.id } }

    override fun daysOff(): Flow<List<DayOff>> = daysOff
    override suspend fun upsertDayOff(day: DayOff) = daysOff.update { l -> l.filter { it.date != day.date } + day }
    override suspend fun deleteDayOff(date: String) = daysOff.update { l -> l.filter { it.date != date } }

    override fun tasks(): Flow<List<DayTask>> = tasks.map { l -> l.sortedWith(compareBy({ it.date }, { it.position })) }
    override suspend fun deleteTasksOn(date: String) = tasks.update { l -> l.filter { it.date != date } }
    override suspend fun insertTasks(items: List<DayTask>) = tasks.update { l -> l + items.map { if (it.id == 0L) it.copy(id = newId()) else it } }

    override fun contracts(): Flow<List<Contract>> = contracts.map { l -> l.sortedBy { it.validFrom } }
    override suspend fun insertContract(c: Contract): Long {
        val n = if (c.id != 0L) c else c.copy(id = newId()); contracts.update { it + n }; return n.id
    }
    override suspend fun updateContract(c: Contract) = contracts.update { l -> l.map { if (it.id == c.id) c else it } }
    override suspend fun deleteContract(c: Contract) = contracts.update { l -> l.filter { it.id != c.id } }

    override fun activities(): Flow<List<Activity>> = activities.map { l -> l.sortedWith(compareBy({ it.sortOrder }, { it.id })) }
    override suspend fun insertActivity(a: Activity): Long {
        val n = if (a.id != 0L) a else a.copy(id = newId()); activities.update { it + n }; return n.id
    }
    override suspend fun updateActivities(items: List<Activity>) {
        val byId = items.associateBy { it.id }
        activities.update { l -> l.map { byId[it.id] ?: it } }
    }
    override suspend fun maxActivityOrder() = activities.value.maxOfOrNull { it.sortOrder } ?: -1

    override suspend fun allMeta(): List<SyncMeta> = meta.value.values.toList()
    override suspend fun upsertMeta(items: List<SyncMeta>) = meta.update { it + items.associateBy { m -> m.key } }
    override suspend fun clearMeta() { meta.value = emptyMap() }

    override fun companyDays(): Flow<List<CompanyDay>> = companyDays.map { l -> l.sortedBy { it.monthDay } }
    override suspend fun insertCompanyDay(d: CompanyDay) = companyDays.update { l -> if (l.any { it.monthDay == d.monthDay }) l else l + d }
    override suspend fun deleteCompanyDay(monthDay: String) = companyDays.update { l -> l.filter { it.monthDay != monthDay } }

    override suspend fun clearBreaks() { breaks.value = emptyList() }
    override suspend fun clearSessions() { sessions.value = emptyList(); breaks.value = emptyList() }
    override suspend fun clearTags() { tags.value = emptyList() }
    override suspend fun clearPlaces() { places.value = emptyList() }
    override suspend fun clearDaysOff() { daysOff.value = emptyList() }
    override suspend fun clearTasks() { tasks.value = emptyList() }
    override suspend fun clearContracts() { contracts.value = emptyList() }
    override suspend fun clearActivities() { activities.value = emptyList() }
    override suspend fun clearCompanyDays() { companyDays.value = emptyList() }
    override suspend fun insertPlaces(items: List<Place>) = places.update { it + items }
    override suspend fun insertTags(items: List<NfcTag>) = tags.update { it + items }
    override suspend fun insertSessions(items: List<WorkSession>) = sessions.update { it + items }
    override suspend fun insertBreaks(items: List<BreakEntry>) = breaks.update { it + items }
    override suspend fun insertDaysOff(items: List<DayOff>) = daysOff.update { it + items }
    override suspend fun insertContracts(items: List<Contract>) = contracts.update { it + items }
    override suspend fun insertActivities(items: List<Activity>) = activities.update { it + items }
    override suspend fun insertCompanyDays(items: List<CompanyDay>) = companyDays.update { it + items }
}

/** Reads the saved state, or null on the first start. */
fun loadState(): SyncState? =
    if (!Paths.stateFile.exists()) null else SyncCodec.decode(Paths.stateFile.readText(Charsets.UTF_8)).state

fun saveState(state: SyncState, config: DesktopConfig) =
    writeAtomically(Paths.stateFile, SyncCodec.encode(state, config.deviceId, config.deviceName, System.currentTimeMillis()))

/** A sync folder on disk, e.g. ~/Nextcloud/WorkTime kept in sync by the Nextcloud desktop client. */
class FileSyncFolder(private val dir: File) : SyncFolder {
    override fun list(): List<String> {
        if (!dir.isDirectory) throw java.io.FileNotFoundException("folder not found: $dir")
        return dir.list()?.toList().orEmpty()
    }
    override fun read(name: String): String = File(dir, name).readText(Charsets.UTF_8)
    // ".part" files are skipped by the Nextcloud client, so only the finished file is uploaded.
    override fun write(name: String, text: String) = writeAtomically(File(dir, name), text)
}

/** Empty data with the built-in places and activities, for the first start. */
fun emptyData(settings: AppSettings) = BackupData(
    createdAt = 0, appVersion = "", settings = settings, places = Place.DEFAULTS, tags = emptyList(), sessions = emptyList(),
    breaks = emptyList(), daysOff = emptyList(), tasks = emptyList(), contracts = emptyList(), activities = Activity.DEFAULTS,
    companyDays = emptyList(),
)
