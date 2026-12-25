package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.SettingsSource
import com.kevinrempel.worktime.data.WorkDao
import com.kevinrempel.worktime.data.WorkSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

/** In-memory stand-in for the Room DAO, enough for the repository rules. */
class FakeDao : WorkDao {
    val tagsF = MutableStateFlow(listOf<NfcTag>())
    val sessionsF = MutableStateFlow(listOf<WorkSession>())
    val breaksF = MutableStateFlow(listOf<BreakEntry>())
    val daysOffF = MutableStateFlow(listOf<DayOff>())
    val placesF = MutableStateFlow(Place.DEFAULTS)
    val tasksF = MutableStateFlow(listOf<DayTask>())
    val activitiesF = MutableStateFlow(Activity.DEFAULTS)
    val hoursF = MutableStateFlow(listOf<HoursChange>())
    val companyF = MutableStateFlow(listOf<CompanyDay>())
    private var nextRowId = 1000L
    private var nextId = 100L

    override fun places(): Flow<List<Place>> = placesF.map { l -> l.sortedBy { it.sortOrder } }
    override suspend fun place(id: Long) = placesF.value.find { it.id == id }
    override suspend fun insertPlace(place: Place): Long {
        val p = if (place.id != 0L) place else place.copy(id = nextId++); placesF.value = placesF.value + p; return p.id
    }
    override suspend fun updatePlaces(places: List<Place>) {
        val byId = places.associateBy { it.id }
        placesF.value = placesF.value.map { byId[it.id] ?: it }
    }
    override suspend fun deletePlace(place: Place) { placesF.value = placesF.value.filter { it.id != place.id } }
    override suspend fun maxPlaceOrder() = placesF.value.maxOfOrNull { it.sortOrder } ?: -1
    override suspend fun placeUses(id: Long) =
        sessionsF.value.count { it.placeId == id || it.returnPlaceId == id } + tagsF.value.count { it.placeId == id }

    override fun tasks(): Flow<List<DayTask>> = tasksF.map { l -> l.sortedWith(compareBy({ it.date }, { it.position })) }
    override suspend fun deleteTasksOn(date: String) { tasksF.value = tasksF.value.filter { it.date != date } }
    override suspend fun insertTasks(items: List<DayTask>) { tasksF.value = tasksF.value + items.map { it.copy(id = nextRowId++) } }

    override fun hourChanges(): Flow<List<HoursChange>> = hoursF.map { l -> l.sortedBy { it.validFrom } }
    override suspend fun upsertHoursChange(c: HoursChange) {
        val item = if (c.id == 0L) c.copy(id = nextRowId++) else c
        hoursF.value = hoursF.value.filter { it.id != item.id } + item
    }
    override suspend fun deleteHoursChange(c: HoursChange) { hoursF.value = hoursF.value.filter { it.id != c.id } }
    override fun companyDays(): Flow<List<CompanyDay>> = companyF.map { l -> l.sortedBy { it.monthDay } }
    override suspend fun upsertCompanyDay(d: CompanyDay) { companyF.value = companyF.value.filter { it != d } + d }
    override suspend fun deleteCompanyDay(monthDay: String) { companyF.value = companyF.value.filter { it.monthDay != monthDay } }

    override fun activities(): Flow<List<Activity>> = activitiesF.map { l -> l.sortedBy { it.sortOrder } }
    override suspend fun insertActivity(a: Activity): Long {
        val id = if (a.id != 0L) a.id else (activitiesF.value.maxOfOrNull { it.id } ?: 0) + 1
        activitiesF.value = activitiesF.value + a.copy(id = id)
        return id
    }
    override suspend fun updateActivities(items: List<Activity>) {
        val byId = items.associateBy { it.id }
        activitiesF.value = activitiesF.value.map { byId[it.id] ?: it }
    }
    override suspend fun maxActivityOrder() = activitiesF.value.maxOfOrNull { it.sortOrder } ?: -1
    override suspend fun activityUses(id: Long) = tasksF.value.count { it.activityId == id }
    override suspend fun deleteActivity(a: Activity) { activitiesF.value = activitiesF.value.filter { it.id != a.id } }

    override suspend fun allPlaces() = places().first()
    override suspend fun allTags() = tagsF.value.sortedBy { it.name.lowercase() }
    override suspend fun allSessions() = sessions().first()
    override suspend fun allBreaks() = breaksF.value.sortedBy { it.startTime }
    override suspend fun allDaysOff() = daysOffF.value
    override suspend fun allTasks() = tasks().first()
    override suspend fun allActivities() = activities().first()
    override suspend fun allHourChanges() = hourChanges().first()
    override suspend fun allCompanyDays() = companyDays().first()

    override suspend fun clearBreaks() { breaksF.value = emptyList() }
    override suspend fun clearSessions() { sessionsF.value = emptyList() }
    override suspend fun clearTags() { tagsF.value = emptyList() }
    override suspend fun clearPlaces() { placesF.value = emptyList() }
    override suspend fun clearDaysOff() { daysOffF.value = emptyList() }
    override suspend fun clearTasks() { tasksF.value = emptyList() }
    override suspend fun clearHourChanges() { hoursF.value = emptyList() }
    override suspend fun clearActivities() { activitiesF.value = emptyList() }
    override suspend fun clearCompanyDays() { companyF.value = emptyList() }
    override suspend fun insertPlaces(items: List<Place>) { placesF.value = placesF.value + items }
    override suspend fun insertTags(items: List<NfcTag>) { tagsF.value = tagsF.value + items }
    override suspend fun insertSessions(items: List<WorkSession>) { sessionsF.value = sessionsF.value + items }
    override suspend fun insertBreaks(items: List<BreakEntry>) { breaksF.value = breaksF.value + items }
    override suspend fun insertDaysOff(items: List<DayOff>) { daysOffF.value = daysOffF.value + items }
    override suspend fun insertHourChanges(items: List<HoursChange>) { hoursF.value = hoursF.value + items.map { it.copy(id = nextRowId++) } }
    override suspend fun insertCompanyDays(items: List<CompanyDay>) { companyF.value = (companyF.value + items).distinct() }
    override suspend fun insertActivities(items: List<Activity>) { activitiesF.value = activitiesF.value + items }

    override fun tags(): Flow<List<NfcTag>> = tagsF
    override suspend fun tag(uid: String) = tagsF.value.find { it.uid == uid }
    override suspend fun upsertTag(tag: NfcTag) { tagsF.value = tagsF.value.filter { it.uid != tag.uid } + tag }
    override suspend fun deleteTag(tag: NfcTag) { tagsF.value = tagsF.value.filter { it.uid != tag.uid } }

    override fun sessions(): Flow<List<WorkSession>> = sessionsF.map { l -> l.sortedBy { it.startTime } }
    override suspend fun openSession() = sessionsF.value.filter { it.endTime == null }.maxByOrNull { it.startTime }
    override suspend fun lastClosedSession() = sessionsF.value.filter { it.endTime != null }.maxByOrNull { it.endTime!! }
    override suspend fun insertSession(session: WorkSession): Long {
        val s = if (session.id != 0L) session else session.copy(id = nextId++); sessionsF.value = sessionsF.value + s; return s.id
    }
    override suspend fun updateSession(session: WorkSession) { sessionsF.value = sessionsF.value.map { if (it.id == session.id) session else it } }
    override suspend fun deleteSession(session: WorkSession) {
        sessionsF.value = sessionsF.value.filter { it.id != session.id }
        breaksF.value = breaksF.value.filter { it.sessionId != session.id }
    }

    override fun breaks(): Flow<List<BreakEntry>> = breaksF
    override suspend fun anyOpenBreak() = breaksF.value.filter { it.endTime == null }.maxByOrNull { it.startTime }
    override suspend fun openBreak(sessionId: Long) = breaksF.value.find { it.sessionId == sessionId && it.endTime == null }
    override suspend fun insertBreak(entry: BreakEntry): Long {
        val b = if (entry.id != 0L) entry else entry.copy(id = nextId++); breaksF.value = breaksF.value + b; return b.id
    }
    override suspend fun updateBreak(entry: BreakEntry) { breaksF.value = breaksF.value.map { if (it.id == entry.id) entry else it } }
    override suspend fun deleteBreak(entry: BreakEntry) { breaksF.value = breaksF.value.filter { it.id != entry.id } }

    override fun daysOff(): Flow<List<DayOff>> = daysOffF
    override suspend fun upsertDayOff(day: DayOff) { daysOffF.value = daysOffF.value.filter { it.date != day.date } + day }
    override suspend fun deleteDayOff(date: String) { daysOffF.value = daysOffF.value.filter { it.date != date } }
}

class FakeSettings(initial: AppSettings) : SettingsSource {
    private val s = MutableStateFlow(initial)
    override val state: StateFlow<AppSettings> = s
    override fun update(transform: (AppSettings) -> AppSettings) { s.value = transform(s.value) }
}
