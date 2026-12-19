package com.kevinrempel.worktime.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.kevinrempel.worktime.repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Reads the phone's calendars (Android's calendar store: Samsung Calendar, Google, Exchange, and
 * Nextcloud/CalDAV through DAVx⁵) and imports meetings, business trips and vacation.
 * Only calendars the user switched on are read; every calendar starts off.
 */
object AndroidCalendar {
    data class Cal(val id: Long, val name: String, val account: String, val color: Int)

    data class Status(
        val enabled: Boolean = false,
        val roles: Map<Long, CalendarRole> = emptyMap(),
        val lastImport: Long = 0,
        val lastChanges: Int = 0,
        val error: String? = null,
        val running: Boolean = false,
    )

    private const val RESUME_GAP_MS = 15 * 60_000L
    private const val PAST_DAYS = 60L
    private const val FUTURE_DAYS = 366L

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("calendar", Context.MODE_PRIVATE)

    fun hasPermission(c: Context) =
        ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun roles(c: Context): Map<Long, CalendarRole> = prefs(c).all.mapNotNull { (k, v) ->
        if (!k.startsWith("role_")) return@mapNotNull null
        val id = k.removePrefix("role_").toLongOrNull() ?: return@mapNotNull null
        val role = runCatching { CalendarRole.valueOf(v as String) }.getOrNull() ?: return@mapNotNull null
        if (role == CalendarRole.OFF) null else id to role
    }.toMap()

    private fun refresh(c: Context, running: Boolean = false) {
        val p = prefs(c)
        _status.value = Status(
            enabled = p.getBoolean("enabled", false),
            roles = roles(c),
            lastImport = p.getLong("last", 0),
            lastChanges = p.getInt("changes", 0),
            error = p.getString("error", null),
            running = running,
        )
    }

    /** All calendars on the phone, for choosing roles. Needs the calendar permission. */
    fun calendars(c: Context): List<Cal> {
        if (!hasPermission(c)) return emptyList()
        val out = mutableListOf<Cal>()
        c.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(
                CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_COLOR,
            ),
            null, null, CalendarContract.Calendars.ACCOUNT_NAME + ", " + CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
        )?.use { cur ->
            while (cur.moveToNext()) out += Cal(cur.getLong(0), cur.getString(1) ?: "?", cur.getString(2) ?: "", cur.getInt(3))
        }
        return out
    }

    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit { putBoolean("enabled", on); remove("error") }
        refresh(c)
        if (on) importAsync(c)
    }

    fun setRole(c: Context, calendarId: Long, role: CalendarRole) {
        prefs(c).edit { putString("role_$calendarId", role.name) }
        refresh(c)
        importAsync(c)
    }

    fun onAppStart(c: Context) {
        refresh(c)
        if (prefs(c).getBoolean("enabled", false)) importAsync(c)
    }

    fun onResume(c: Context) {
        if (prefs(c).getBoolean("enabled", false) && System.currentTimeMillis() - prefs(c).getLong("last", 0) > RESUME_GAP_MS) importAsync(c)
    }

    fun importAsync(c: Context) {
        val app = c.applicationContext
        scope.launch { importNow(app) }
    }

    /** Only events of the calendars with a role; declined and cancelled ones are skipped. */
    private fun events(c: Context, roles: Map<Long, CalendarRole>, from: LocalDate, to: LocalDate): List<CalendarEvent> {
        if (roles.isEmpty()) return emptyList()
        val begin = from.minusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val end = to.plusDays(2).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, begin); ContentUris.appendId(it, end)
        }.build()
        val ids = roles.keys.joinToString(",")
        val out = mutableListOf<CalendarEvent>()
        c.contentResolver.query(
            uri,
            arrayOf(
                CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.TITLE, CalendarContract.Instances.CALENDAR_ID,
                CalendarContract.Instances.SELF_ATTENDEE_STATUS, CalendarContract.Instances.STATUS,
            ),
            "${CalendarContract.Instances.CALENDAR_ID} IN ($ids)", null, null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                if (cur.getInt(6) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                if (!cur.isNull(7) && cur.getInt(7) == CalendarContract.Events.STATUS_CANCELED) continue
                val calId = cur.getLong(5)
                val role = roles[calId] ?: continue
                val b = cur.getLong(1)
                out += CalendarEvent(
                    key = "$calId:${cur.getLong(0)}:$b",
                    title = cur.getString(4).orEmpty(),
                    begin = b, end = cur.getLong(2), allDay = cur.getInt(3) == 1, role = role,
                )
            }
        }
        return out
    }

    private suspend fun importNow(c: Context) {
        mutex.withLock {
            if (!prefs(c).getBoolean("enabled", false)) return
            refresh(c, running = true)
            val result = runCatching {
                if (!hasPermission(c)) throw SecurityException("no permission to read the calendar")
                val repo = c.repo
                val snap = repo.snapshotNow()
                val today = LocalDate.now()
                val from = maxOf(snap.settings.trackingStart, today.minusDays(PAST_DAYS))
                val to = today.plusDays(FUTURE_DAYS)
                val plan = CalendarImport.plan(events(c, roles(c), from, to), snap, from, to, snap.settings.calendarIgnored.toSet())
                repo.applyCalendar(plan)
            }
            prefs(c).edit {
                result.onSuccess { n -> putLong("last", System.currentTimeMillis()); putInt("changes", n); remove("error") }
                result.onFailure { e -> putString("error", e.message ?: e.javaClass.simpleName) }
            }
            refresh(c)
        }
    }
}
