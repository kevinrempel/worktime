package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.Contract
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.SyncMeta
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.SettingsSource
import com.kevinrempel.worktime.data.WorkDao
import com.kevinrempel.worktime.data.WorkSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
    val contractsF = MutableStateFlow(listOf<Contract>())
    val activitiesF = MutableStateFlow(Activity.DEFAULTS)
    val companyDaysF = MutableStateFlow(listOf<CompanyDay>())
    val metaF = MutableStateFlow(mapOf<String, SyncMeta>())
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
    override suspend fun insertTasks(items: List<DayTask>) {
        tasksF.value = tasksF.value + items.map { if (it.id == 0L) it.copy(id = nextId++) else it }
        bump(items.map { it.id })
    }

    override fun contracts(): Flow<List<Contract>> = contractsF.map { l -> l.sortedBy { it.validFrom } }
    override suspend fun insertContract(c: Contract): Long {
        val n = if (c.id != 0L) c else c.copy(id = nextId++); contractsF.value = contractsF.value + n; return n.id
    }
    override suspend fun updateContract(c: Contract) { contractsF.value = contractsF.value.map { if (it.id == c.id) c else it } }
    override suspend fun deleteContract(c: Contract) { contractsF.value = contractsF.value.filter { it.id != c.id } }

    override fun activities(): Flow<List<Activity>> = activitiesF.map { l -> l.sortedBy { it.sortOrder } }
    override suspend fun insertActivity(a: Activity): Long {
        val n = if (a.id != 0L) a else a.copy(id = nextId++); activitiesF.value = activitiesF.value + n; return n.id
    }
    override suspend fun updateActivities(items: List<Activity>) {
        val byId = items.associateBy { it.id }
        activitiesF.value = activitiesF.value.map { byId[it.id] ?: it }
    }
    override suspend fun maxActivityOrder() = activitiesF.value.maxOfOrNull { it.sortOrder } ?: -1

    override fun companyDays(): Flow<List<CompanyDay>> = companyDaysF
    override suspend fun insertCompanyDay(d: CompanyDay) { if (companyDaysF.value.none { it.monthDay == d.monthDay }) companyDaysF.value = companyDaysF.value + d }
    override suspend fun deleteCompanyDay(monthDay: String) { companyDaysF.value = companyDaysF.value.filter { it.monthDay != monthDay } }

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

    override suspend fun clearBreaks() { breaksF.value = emptyList() }
    override suspend fun clearSessions() { sessionsF.value = emptyList(); breaksF.value = emptyList() }
    override suspend fun clearTags() { tagsF.value = emptyList() }
    override suspend fun clearPlaces() { placesF.value = emptyList() }
    override suspend fun clearDaysOff() { daysOffF.value = emptyList() }
    override suspend fun clearTasks() { tasksF.value = emptyList() }
    override suspend fun clearContracts() { contractsF.value = emptyList() }
    override suspend fun clearActivities() { activitiesF.value = emptyList() }
    override suspend fun clearCompanyDays() { companyDaysF.value = emptyList() }
    // Like AUTOINCREMENT: ids handed out later never clash with restored ones.
    private fun bump(ids: List<Long>) { nextId = maxOf(nextId, (ids.maxOrNull() ?: 0L) + 1) }
    override suspend fun insertPlaces(items: List<Place>) { placesF.value = placesF.value + items; bump(items.map { it.id }) }
    override suspend fun insertTags(items: List<NfcTag>) { tagsF.value = tagsF.value + items }
    override suspend fun insertSessions(items: List<WorkSession>) { sessionsF.value = sessionsF.value + items; bump(items.map { it.id }) }
    override suspend fun insertBreaks(items: List<BreakEntry>) {
        val ids = sessionsF.value.map { it.id }.toSet()
        // Like the foreign key in Room: a break must belong to an entry.
        require(items.all { it.sessionId in ids }) { "FOREIGN KEY constraint failed" }
        breaksF.value = breaksF.value + items
        bump(items.map { it.id })
    }
    override suspend fun insertDaysOff(items: List<DayOff>) { daysOffF.value = daysOffF.value + items }
    override suspend fun insertContracts(items: List<Contract>) { contractsF.value = contractsF.value + items; bump(items.map { it.id }) }
    override suspend fun insertActivities(items: List<Activity>) { activitiesF.value = activitiesF.value + items; bump(items.map { it.id }) }
    override suspend fun insertCompanyDays(items: List<CompanyDay>) { companyDaysF.value = companyDaysF.value + items }

    override suspend fun allMeta(): List<SyncMeta> = metaF.value.values.toList()
    override suspend fun upsertMeta(items: List<SyncMeta>) { metaF.value = metaF.value + items.associateBy { it.key } }
    override suspend fun clearMeta() { metaF.value = emptyMap() }
}


class FakeSettings(initial: AppSettings) : SettingsSource {
    private val s = MutableStateFlow(initial)
    override val state: StateFlow<AppSettings> = s
    override fun update(transform: (AppSettings) -> AppSettings) { s.value = transform(s.value) }
}
