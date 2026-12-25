package com.kevinrempel.worktime.desktop.calendar

import com.kevinrempel.worktime.calendar.CalendarImport
import com.kevinrempel.worktime.calendar.CalendarRole
import com.kevinrempel.worktime.calendar.ImportState
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.desktop.data.DesktopPrefs
import com.kevinrempel.worktime.desktop.data.writeAtomically
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * Imports the calendars chosen in Thunderbird: at the start, when the window comes to the front,
 * and every [POLL_MS], but only when Thunderbird's calendar files changed (or the choice did).
 * Settings in [prefs] under "calendar.*"; what imports made in [stateFile].
 */
class CalendarSync(
    private val repo: WorkRepository,
    private val prefs: DesktopPrefs,
    private val scope: CoroutineScope,
    private val stateFile: File,
    /** Name of the place made for business trips ("Business travel", translated). */
    private val travelPlaceName: () -> String,
) {
    data class Status(
        val profile: File? = null,
        val calendars: List<TbCalendar> = emptyList(),
        val roles: Map<String, CalendarRole> = emptyMap(),
        val lastImport: Long = 0,
        /** Changes made by the last import that changed something. */
        val lastChanges: Int = 0,
        val error: String? = null,
        val running: Boolean = false,
        /** Series whose repeat rule isn't understood (skipped). */
        val unsupported: List<String> = emptyList(),
        val travelPlaceId: Long? = null,
    ) {
        val enabled: Boolean get() = roles.values.any { it != CalendarRole.OFF }
    }

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status
    private val mutex = Mutex()
    /** Modification times of the files read last time; equal = nothing to do. */
    private var lastSeen: List<Long>? = null

    /** The chosen profile, or the default Thunderbird profile with calendars. */
    val profile: File?
        get() = prefs[PROFILE]?.let(::File)?.takeIf { it.isDirectory } ?: Thunderbird.profiles().firstOrNull()

    private fun roles(): Map<String, CalendarRole> = prefs.keys(ROLE).mapNotNull { k ->
        val role = runCatching { CalendarRole.valueOf(prefs[k]!!) }.getOrNull() ?: return@mapNotNull null
        k.removePrefix(ROLE) to role
    }.toMap()

    private fun loadState() = ImportState.decode(if (stateFile.exists()) stateFile.readText() else null)

    private fun refresh(running: Boolean = false, unsupported: List<String> = _status.value.unsupported) {
        val p = profile
        _status.value = Status(
            profile = p,
            calendars = p?.let { runCatching { Thunderbird.calendars(it) }.getOrNull() }.orEmpty(),
            roles = roles(),
            lastImport = prefs.long(LAST),
            lastChanges = prefs.long(CHANGES).toInt(),
            error = prefs[ERROR],
            running = running,
            unsupported = unsupported,
            travelPlaceId = loadState().travelPlaceId,
        )
    }

    fun start() {
        refresh()
        scope.launch {
            while (isActive) {
                if (_status.value.enabled) importNow(force = false)
                delay(POLL_MS)
            }
        }
    }

    fun onFocus() {
        if (_status.value.enabled) scope.launch { importNow(force = false) }
    }

    fun setProfile(dir: File?) {
        prefs.edit { put(PROFILE, dir?.absolutePath) }
        lastSeen = null
        refresh()
    }

    fun setRole(calendarId: String, role: CalendarRole) {
        prefs.edit { put(ROLE + calendarId, if (role == CalendarRole.OFF) null else role.name) }
        refresh()
        scope.launch { importNow(force = true) }
    }

    /** Trips go to this place from now on (entries already made stay where they are). */
    fun setTravelPlace(id: Long) {
        stateFile.writeAtomically(loadState().copy(travelPlaceId = id).encode())
        refresh()
    }

    fun importNowAsync() {
        scope.launch { importNow(force = true) }
    }

    /** Reads the calendars and applies them. [force] = also when Thunderbird's files didn't change. */
    suspend fun importNow(force: Boolean) = mutex.withLock {
        val p = profile ?: run { fail("no Thunderbird profile with calendars found"); return@withLock }
        val roles = roles()
        if (roles.values.none { it != CalendarRole.OFF }) return@withLock
        val seen = listOf("cache.sqlite", "cache.sqlite-wal", "local.sqlite", "local.sqlite-wal")
            .map { File(p, "calendar-data/$it").lastModified() } + File(p, "prefs.js").lastModified()
        if (!force && seen == lastSeen) return@withLock
        refresh(running = true)
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val snap = repo.snapshotNow()
                val from = snap.settings.trackingStart
                val to = LocalDate.now().plusYears(1)
                val read = Thunderbird.read(p, Thunderbird.calendars(p), roles, from, to)
                val plan = CalendarImport.plan(read.events, snap, from, to)
                var applied: CalendarImport.Applied? = null
                repo.replaceAllWith { current ->
                    CalendarImport.apply(current, plan, loadState(), travelPlaceName()).also { applied = it }.data
                }
                stateFile.writeAtomically(applied!!.state.encode())
                read.unsupported to applied!!
            }
        }
        result.onSuccess { (unsupported, a) ->
            lastSeen = seen
            val changes = a.added + a.updated + a.removed
            prefs.edit {
                put(LAST, System.currentTimeMillis().toString())
                if (changes > 0) put(CHANGES, changes.toString())
                put(ERROR, null)
            }
            refresh(unsupported = unsupported)
        }.onFailure { e -> fail(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName) }
    }

    private fun fail(reason: String) {
        prefs.edit { put(ERROR, reason) }
        refresh()
    }

    private companion object {
        const val POLL_MS = 15 * 60_000L
        const val PROFILE = "calendar.profile"
        const val ROLE = "calendar.role."
        const val LAST = "calendar.last"
        const val CHANGES = "calendar.changes"
        const val ERROR = "calendar.error"
    }
}
