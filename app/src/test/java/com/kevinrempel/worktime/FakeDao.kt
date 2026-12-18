package com.kevinrempel.worktime

import com.kevinrempel.worktime.data.AppSettings
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.DayNote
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
    val notesF = MutableStateFlow(listOf<DayNote>())
    private var nextId = 100L

    override fun places(): Flow<List<Place>> = placesF.map { l -> l.sortedBy { it.sortOrder } }
    override suspend fun place(id: Long) = placesF.value.find { it.id == id }
    override suspend fun insertPlace(place: Place): Long {
        val p = place.copy(id = nextId++); placesF.value = placesF.value + p; return p.id
    }
    override suspend fun updatePlaces(places: List<Place>) {
        val byId = places.associateBy { it.id }
        placesF.value = placesF.value.map { byId[it.id] ?: it }
    }
    override suspend fun deletePlace(place: Place) { placesF.value = placesF.value.filter { it.id != place.id } }
    override suspend fun maxPlaceOrder() = placesF.value.maxOfOrNull { it.sortOrder } ?: -1
    override suspend fun placeUses(id: Long) =
        sessionsF.value.count { it.placeId == id || it.returnPlaceId == id } + tagsF.value.count { it.placeId == id }

    override fun notes(): Flow<List<DayNote>> = notesF
    override suspend fun upsertNote(note: DayNote) { notesF.value = notesF.value.filter { it.date != note.date } + note }
    override suspend fun deleteNote(date: String) { notesF.value = notesF.value.filter { it.date != date } }

    override fun tags(): Flow<List<NfcTag>> = tagsF
    override suspend fun tag(uid: String) = tagsF.value.find { it.uid == uid }
    override suspend fun upsertTag(tag: NfcTag) { tagsF.value = tagsF.value.filter { it.uid != tag.uid } + tag }
    override suspend fun deleteTag(tag: NfcTag) { tagsF.value = tagsF.value.filter { it.uid != tag.uid } }

    override fun sessions(): Flow<List<WorkSession>> = sessionsF.map { l -> l.sortedBy { it.startTime } }
    override suspend fun openSession() = sessionsF.value.filter { it.endTime == null }.maxByOrNull { it.startTime }
    override suspend fun lastClosedSession() = sessionsF.value.filter { it.endTime != null }.maxByOrNull { it.endTime!! }
    override suspend fun insertSession(session: WorkSession): Long {
        val s = session.copy(id = nextId++); sessionsF.value = sessionsF.value + s; return s.id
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
        val b = entry.copy(id = nextId++); breaksF.value = breaksF.value + b; return b.id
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
