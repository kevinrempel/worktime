package com.kevinrempel.worktime.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * Where you work. Each tag belongs to one place; each entry records where it was.
 * [icon] and [color] are keys (see PlaceIcon / PlaceColor in the UI).
 * [defaultKey] marks the three built-in places (OFFICE, HOME, LAB): while their name is unchanged
 * it is shown translated.
 * [sideTrip]: scanning this place's tag again takes you back to where you came from
 * instead of signing you out (e.g. a meeting room).
 */
@Entity(tableName = "places")
data class Place(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val color: String,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    val sideTrip: Boolean = false,
    val defaultKey: String? = null,
) {
    /** The name as stored is still the built-in English one, so the UI may translate it. */
    val hasDefaultName: Boolean get() = defaultKey != null && (DEFAULTS + TRAVEL_PLACE).any { it.defaultKey == defaultKey && it.name == name }

    companion object {
        const val OFFICE = 1L
        const val HOME = 2L
        const val LAB = 3L

        /** The places a new install (and the v2 -> v3 migration) starts with. */
        val DEFAULTS = listOf(
            Place(OFFICE, "Office", "office", "blue", 0, defaultKey = "OFFICE"),
            Place(HOME, "Home office", "home", "peach", 1, defaultKey = "HOME"),
            Place(LAB, "Lab", "lab", "orchid", 2, defaultKey = "LAB"),
        )

        /** Made when the calendar import first needs it; the same id on every device. */
        const val TRAVEL = 4L
        val TRAVEL_PLACE = Place(TRAVEL, "Business travel", "train", "sky", 3, defaultKey = "TRAVEL")

        /** Stand-in for an entry whose place no longer exists (should not happen: used places can't be deleted). */
        fun missing(id: Long) = Place(id, "?", "office", "slate", Int.MAX_VALUE, archived = true)
    }
}

/** A registered NFC tag. [uid] is the hardware ID read from the tag, e.g. "04:A2:1B:...". */
@Entity(tableName = "tags")
data class NfcTag(
    @PrimaryKey val uid: String,
    val name: String,
    val createdAt: Long,
    val placeId: Long = Place.OFFICE,
)

/** One stretch between signing in and signing out. [endTime] is null while signed in. */
@Entity(tableName = "sessions", indices = [Index("startTime")])
data class WorkSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTime: Long,
    val endTime: Long? = null,
    /** UID of the tag used to sign in, null = signed in by hand. */
    val tagIn: String? = null,
    val tagOut: String? = null,
    val placeId: Long = Place.OFFICE,
    /** On a side trip: the place to go back to. */
    val returnPlaceId: Long? = null,
    /** Set for an entry made from a calendar event (business trip); null once edited by hand. */
    val source: String? = null,
)

@Entity(
    tableName = "breaks",
    foreignKeys = [ForeignKey(
        entity = WorkSession::class,
        parentColumns = ["id"],
        childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("sessionId")],
)
data class BreakEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startTime: Long,
    val endTime: Long? = null,
)

/** COMPANY = a day the employer gives off (e.g. 24 Dec): no target, doesn't use vacation days. */
enum class DayType { WORK, VACATION, SICK, HOLIDAY, COMPANY }

/**
 * A day whose type was chosen by hand. VACATION/SICK/HOLIDAY/COMPANY have a target of 0.
 * WORK is stored only to override an automatic day off ("I worked that day").
 */
@Entity(tableName = "days_off")
data class DayOff(
    @PrimaryKey val date: String, // ISO yyyy-MM-dd
    val type: DayType,
    /** Set for a vacation day taken from a calendar event. */
    val source: String? = null,
)

/**
 * A working contract for a period: target minutes per weekday and vacation days per year.
 * [validUntil] null = open-ended. Dates are ISO yyyy-MM-dd. Periods should not overlap; if they
 * do, the one that started later wins.
 */
@Entity(tableName = "contracts")
data class Contract(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "",
    val validFrom: String,
    val validUntil: String? = null,
    /** Seven numbers, Monday to Sunday, e.g. "480,480,480,480,0,0,0". */
    val targets: String,
    val vacationDays: Double = 0.0,
) {
    val from: LocalDate get() = LocalDate.parse(validFrom)
    val until: LocalDate? get() = validUntil?.let(LocalDate::parse)
    val dailyTargetMinutes: List<Int> get() = parseTargets(targets)
    val weeklyMinutes: Int get() = dailyTargetMinutes.sum()
    val workdaysPerWeek: Int get() = dailyTargetMinutes.count { it > 0 }

    fun covers(d: LocalDate): Boolean = !d.isBefore(from) && until.let { it == null || !d.isAfter(it) }
    fun targetMinutesFor(d: LocalDate): Int = dailyTargetMinutes[d.dayOfWeek.value - 1]
    /** True if the two periods share at least one day. */
    fun overlaps(o: Contract): Boolean {
        val endA = until ?: LocalDate.MAX
        val endB = o.until ?: LocalDate.MAX
        return !from.isAfter(endB) && !o.from.isAfter(endA)
    }

    companion object {
        fun joinTargets(minutes: List<Int>): String = minutes.joinToString(",")
        fun parseTargets(s: String): List<Int> =
            s.split(",").map { it.trim().toIntOrNull() ?: 0 }.let { if (it.size == 7) it else List(7) { i -> it.getOrElse(i) { 0 } } }
    }
}

/**
 * A kind of work for the "What I did" points, e.g. Working, Meeting, Business travel.
 * [defaultKey] marks the built-in ones (shown translated while their name is unchanged).
 */
@Entity(tableName = "activities")
data class Activity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val color: String,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    val defaultKey: String? = null,
) {
    val hasDefaultName: Boolean get() = defaultKey != null && DEFAULTS.any { it.defaultKey == defaultKey && it.name == name }

    companion object {
        const val WORK = 1L
        const val MEETING = 2L
        const val TRAVEL = 3L

        val DEFAULTS = listOf(
            Activity(WORK, "Working", "work", "lilac", 0, defaultKey = "WORK"),
            Activity(MEETING, "Meeting", "meeting", "rose", 1, defaultKey = "MEETING"),
            Activity(TRAVEL, "Business travel", "train", "sky", 2, defaultKey = "TRAVEL"),
        )

        fun missing(id: Long) = Activity(id, "?", "work", "slate", Int.MAX_VALUE, archived = true)
    }
}

/** One "What I did" point of a day, optionally with the time spent on it and its kind of work. */
@Entity(tableName = "day_tasks", indices = [Index("date")])
data class DayTask(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, // ISO yyyy-MM-dd
    val position: Int,
    val text: String,
    val minutes: Int? = null,
    val activityId: Long = Activity.WORK,
    /** Set for a point made from a calendar event (meeting, business trip); null once edited by hand. */
    val source: String? = null,
)

/** A day off the employer gives every year, as "MM-dd" (e.g. "12-24"). */
@Entity(tableName = "company_days")
data class CompanyDay(@PrimaryKey val monthDay: String)

/**
 * When a record (see SyncRecords for the keys, e.g. "session:123") was last changed or
 * [deleted] on this device. Sync keeps the newer version of every record.
 */
@Entity(tableName = "sync_meta")
data class SyncMeta(
    @PrimaryKey val key: String,
    val updatedAt: Long,
    val deleted: Boolean = false,
)

/**
 * New ids are random instead of counting up, so entries made on the phone and on the laptop
 * never get the same id. Built-in places and activities keep 1-3 on every device.
 */
object Ids {
    private val random = java.security.SecureRandom()
    fun next(): Long = (1L shl 40) + (random.nextLong() and Long.MAX_VALUE) % (Long.MAX_VALUE - (1L shl 40))
}

@Dao
interface WorkDao {
    @Query("SELECT * FROM places ORDER BY sortOrder, id")
    fun places(): Flow<List<Place>>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun place(id: Long): Place?

    @Insert
    suspend fun insertPlace(place: Place): Long

    @Update
    suspend fun updatePlaces(places: List<Place>)

    @Delete
    suspend fun deletePlace(place: Place)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM places")
    suspend fun maxPlaceOrder(): Int

    @Query("SELECT (SELECT COUNT(*) FROM sessions WHERE placeId = :id OR returnPlaceId = :id) + (SELECT COUNT(*) FROM tags WHERE placeId = :id)")
    suspend fun placeUses(id: Long): Int

    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE")
    fun tags(): Flow<List<NfcTag>>

    @Query("SELECT * FROM tags WHERE uid = :uid")
    suspend fun tag(uid: String): NfcTag?

    @Upsert
    suspend fun upsertTag(tag: NfcTag)

    @Delete
    suspend fun deleteTag(tag: NfcTag)

    @Query("SELECT * FROM sessions ORDER BY startTime")
    fun sessions(): Flow<List<WorkSession>>

    @Query("SELECT * FROM sessions WHERE endTime IS NULL ORDER BY startTime DESC LIMIT 1")
    suspend fun openSession(): WorkSession?

    @Query("SELECT * FROM sessions WHERE endTime IS NOT NULL ORDER BY endTime DESC LIMIT 1")
    suspend fun lastClosedSession(): WorkSession?

    @Insert
    suspend fun insertSession(session: WorkSession): Long

    @Update
    suspend fun updateSession(session: WorkSession)

    @Delete
    suspend fun deleteSession(session: WorkSession)

    @Query("SELECT * FROM breaks ORDER BY startTime")
    fun breaks(): Flow<List<BreakEntry>>

    @Query("SELECT * FROM breaks WHERE endTime IS NULL ORDER BY startTime DESC LIMIT 1")
    suspend fun anyOpenBreak(): BreakEntry?

    @Query("SELECT * FROM breaks WHERE sessionId = :sessionId AND endTime IS NULL LIMIT 1")
    suspend fun openBreak(sessionId: Long): BreakEntry?

    @Insert
    suspend fun insertBreak(entry: BreakEntry): Long

    @Update
    suspend fun updateBreak(entry: BreakEntry)

    @Delete
    suspend fun deleteBreak(entry: BreakEntry)

    @Query("SELECT * FROM days_off")
    fun daysOff(): Flow<List<DayOff>>

    @Upsert
    suspend fun upsertDayOff(day: DayOff)

    @Query("DELETE FROM days_off WHERE date = :date")
    suspend fun deleteDayOff(date: String)

    @Query("SELECT * FROM day_tasks ORDER BY date, position")
    fun tasks(): Flow<List<DayTask>>

    @Query("DELETE FROM day_tasks WHERE date = :date")
    suspend fun deleteTasksOn(date: String)

    @Insert
    suspend fun insertTasks(items: List<DayTask>)

    @Query("SELECT * FROM contracts ORDER BY validFrom")
    fun contracts(): Flow<List<Contract>>

    @Insert
    suspend fun insertContract(c: Contract): Long

    @Update
    suspend fun updateContract(c: Contract)

    @Delete
    suspend fun deleteContract(c: Contract)

    @Query("SELECT * FROM activities ORDER BY sortOrder, id")
    fun activities(): Flow<List<Activity>>

    @Insert
    suspend fun insertActivity(a: Activity): Long

    @Update
    suspend fun updateActivities(items: List<Activity>)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM activities")
    suspend fun maxActivityOrder(): Int

    @Query("SELECT * FROM sync_meta")
    suspend fun allMeta(): List<SyncMeta>

    @Upsert
    suspend fun upsertMeta(items: List<SyncMeta>)

    @Query("DELETE FROM sync_meta")
    suspend fun clearMeta()

    @Query("SELECT * FROM company_days ORDER BY monthDay")
    fun companyDays(): Flow<List<CompanyDay>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCompanyDay(d: CompanyDay)

    @Query("DELETE FROM company_days WHERE monthDay = :monthDay")
    suspend fun deleteCompanyDay(monthDay: String)

    // ---- Restoring a backup: empty every table, then fill it with the backup's rows. ----

    @Query("DELETE FROM breaks")
    suspend fun clearBreaks()

    @Query("DELETE FROM sessions")
    suspend fun clearSessions()

    @Query("DELETE FROM tags")
    suspend fun clearTags()

    @Query("DELETE FROM places")
    suspend fun clearPlaces()

    @Query("DELETE FROM days_off")
    suspend fun clearDaysOff()

    @Query("DELETE FROM day_tasks")
    suspend fun clearTasks()

    @Query("DELETE FROM contracts")
    suspend fun clearContracts()

    @Query("DELETE FROM activities")
    suspend fun clearActivities()

    @Query("DELETE FROM company_days")
    suspend fun clearCompanyDays()

    @Insert
    suspend fun insertPlaces(items: List<Place>)

    @Insert
    suspend fun insertTags(items: List<NfcTag>)

    @Insert
    suspend fun insertSessions(items: List<WorkSession>)

    @Insert
    suspend fun insertBreaks(items: List<BreakEntry>)

    @Insert
    suspend fun insertDaysOff(items: List<DayOff>)

    @Insert
    suspend fun insertContracts(items: List<Contract>)

    @Insert
    suspend fun insertActivities(items: List<Activity>)

    @Insert
    suspend fun insertCompanyDays(items: List<CompanyDay>)
}
