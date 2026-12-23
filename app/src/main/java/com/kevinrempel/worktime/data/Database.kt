package com.kevinrempel.worktime.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.MonthDay
import java.util.Locale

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
    val hasDefaultName: Boolean get() = defaultKey != null && DEFAULTS.any { it.defaultKey == defaultKey && it.name == name }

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

/** Stored by name. New values go at the end of the enum; no migration needed. */
enum class DayType {
    WORK, VACATION, SICK, HOLIDAY,
    /** A day off paid with overtime: keeps the normal target, so it costs overtime. */
    OVERTIME_OFF,
    /** A day the employer gives off (e.g. 24 Dec): no target, doesn't use vacation days. */
    COMPANY;

    /** Booked days off (vacation, overtime off). */
    val isBookedOff: Boolean get() = this == VACATION || this == OVERTIME_OFF
    /** The weekday's normal target applies. */
    val hasTarget: Boolean get() = this == WORK || this == OVERTIME_OFF
}

/**
 * A day whose type was chosen by hand. VACATION/SICK/HOLIDAY/COMPANY have a target of 0; OVERTIME_OFF keeps the target.
 * WORK is stored only to override an automatic day off ("I worked that day"): a public holiday or a company day.
 */
@Entity(tableName = "days_off")
data class DayOff(
    @PrimaryKey val date: String, // ISO yyyy-MM-dd
    val type: DayType,
)

/**
 * Working hours from [validFrom] (ISO yyyy-MM-dd) on, until the next change starts.
 * Before the first change the weekday hours from the settings apply. So changing your hours
 * from a date on leaves the overtime of earlier days as it was.
 * [vacationDays] per year from then on; null = as in the period before (in the end the setting).
 */
@Entity(tableName = "hour_changes")
data class HoursChange(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val validFrom: String,
    /** Seven numbers in minutes, Monday to Sunday, e.g. "480,480,480,480,0,0,0". */
    val targets: String,
    val vacationDays: Int? = null,
) {
    val from: LocalDate get() = LocalDate.parse(validFrom)
    val dailyTargetMinutes: List<Int> get() = parseTargets(targets)

    companion object {
        fun joinTargets(minutes: List<Int>): String = minutes.joinToString(",")
        fun parseTargets(s: String): List<Int> {
            val l = s.split(",").map { it.trim().toIntOrNull() ?: 0 }
            return List(7) { i -> l.getOrElse(i) { 0 } }
        }
    }
}

/**
 * A kind of work for the "What I did" points, e.g. Working, Meeting, Business travel.
 * [icon] and [color] use the same keys as places. [defaultKey] marks the built-in ones
 * (shown translated while their name is unchanged).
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

/** One "What I did" point of a day, with an optional time spent on it and its kind of work. */
@Entity(tableName = "day_tasks", indices = [Index("date")])
data class DayTask(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, // ISO yyyy-MM-dd
    val position: Int,
    val text: String,
    val minutes: Int? = null,
    val activityId: Long = Activity.WORK,
)

/**
 * A company day off that comes back every year, e.g. 24 December, as "MM-dd".
 * Counts on workdays only, and only while [AppSettings.companyDaysOff] is on; a public holiday wins.
 */
@Entity(tableName = "company_days")
data class CompanyDay(@PrimaryKey val monthDay: String) {
    val day: MonthDay get() = MonthDay.parse("--$monthDay")

    companion object {
        fun of(d: MonthDay) = CompanyDay(String.format(Locale.ROOT, "%02d-%02d", d.monthValue, d.dayOfMonth))
    }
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

    @Query("SELECT * FROM hour_changes ORDER BY validFrom")
    fun hourChanges(): Flow<List<HoursChange>>

    @Upsert
    suspend fun upsertHoursChange(c: HoursChange)

    @Delete
    suspend fun deleteHoursChange(c: HoursChange)

    @Query("SELECT * FROM company_days ORDER BY monthDay")
    fun companyDays(): Flow<List<CompanyDay>>

    @Upsert
    suspend fun upsertCompanyDay(d: CompanyDay)

    @Query("DELETE FROM company_days WHERE monthDay = :monthDay")
    suspend fun deleteCompanyDay(monthDay: String)

    @Query("SELECT * FROM activities ORDER BY sortOrder, id")
    fun activities(): Flow<List<Activity>>

    @Insert
    suspend fun insertActivity(a: Activity): Long

    @Update
    suspend fun updateActivities(items: List<Activity>)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM activities")
    suspend fun maxActivityOrder(): Int

    @Query("SELECT COUNT(*) FROM day_tasks WHERE activityId = :id")
    suspend fun activityUses(id: Long): Int

    @Delete
    suspend fun deleteActivity(a: Activity)

    // ---- Restoring a backup: empty every table, then fill it with the backup's rows. ----

    @Query("DELETE FROM breaks") suspend fun clearBreaks()
    @Query("DELETE FROM sessions") suspend fun clearSessions()
    @Query("DELETE FROM tags") suspend fun clearTags()
    @Query("DELETE FROM places") suspend fun clearPlaces()
    @Query("DELETE FROM days_off") suspend fun clearDaysOff()
    @Query("DELETE FROM day_tasks") suspend fun clearTasks()
    @Query("DELETE FROM hour_changes") suspend fun clearHourChanges()
    @Query("DELETE FROM activities") suspend fun clearActivities()
    @Query("DELETE FROM company_days") suspend fun clearCompanyDays()

    @Insert suspend fun insertPlaces(items: List<Place>)
    @Insert suspend fun insertTags(items: List<NfcTag>)
    @Insert suspend fun insertSessions(items: List<WorkSession>)
    @Insert suspend fun insertBreaks(items: List<BreakEntry>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDaysOff(items: List<DayOff>)
    @Insert suspend fun insertHourChanges(items: List<HoursChange>)
    @Insert suspend fun insertActivities(items: List<Activity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCompanyDays(items: List<CompanyDay>)
}

@Database(
    entities = [
        Place::class, NfcTag::class, WorkSession::class, BreakEntry::class, DayOff::class,
        HoursChange::class, Activity::class, DayTask::class, CompanyDay::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): WorkDao
}

/** v1 -> v2: tags and entries get a place. Existing ones become Office. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tags ADD COLUMN place TEXT NOT NULL DEFAULT 'OFFICE'")
        db.execSQL("ALTER TABLE sessions ADD COLUMN place TEXT NOT NULL DEFAULT 'OFFICE'")
    }
}

/** Puts the three built-in places into an empty places table. */
fun insertDefaultPlaces(db: SupportSQLiteDatabase) {
    for (p in Place.DEFAULTS) {
        db.execSQL(
            "INSERT OR IGNORE INTO places (id, name, icon, color, sortOrder, archived, sideTrip, defaultKey) VALUES (?, ?, ?, ?, ?, 0, 0, ?)",
            arrayOf<Any?>(p.id, p.name, p.icon, p.color, p.sortOrder, p.defaultKey),
        )
    }
}

/** SQL of the v2 -> v3 migration, kept separate so a unit test can run it on a real SQLite file. */
object Migration2To3Sql {
    val statements = listOf(
        // Places become a table; the old enum values become rows 1-3.
        "CREATE TABLE IF NOT EXISTS `places` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, `color` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `sideTrip` INTEGER NOT NULL, `defaultKey` TEXT)",
        // Session notes move to the day's "What I did" list (one point per note).
        "CREATE TABLE IF NOT EXISTS `day_notes` (`date` TEXT NOT NULL, `text` TEXT NOT NULL, PRIMARY KEY(`date`))",
        "INSERT INTO day_notes (date, text) SELECT date(startTime / 1000, 'unixepoch', 'localtime'), group_concat(note, char(10)) " +
            "FROM (SELECT startTime, replace(trim(note), char(10), ' ') AS note FROM sessions WHERE trim(note) != '' ORDER BY startTime) " +
            "GROUP BY date(startTime / 1000, 'unixepoch', 'localtime')",
        // Tags: place name -> place id.
        "CREATE TABLE `tags_new` (`uid` TEXT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `placeId` INTEGER NOT NULL, PRIMARY KEY(`uid`))",
        "INSERT INTO tags_new (uid, name, createdAt, placeId) SELECT uid, name, createdAt, CASE place WHEN 'HOME' THEN 2 WHEN 'LAB' THEN 3 ELSE 1 END FROM tags",
        "DROP TABLE tags",
        "ALTER TABLE tags_new RENAME TO tags",
        // Sessions: same, plus returnPlaceId, minus note. Breaks are copied aside first so that
        // dropping the old sessions table can never take them with it (ON DELETE CASCADE).
        "CREATE TABLE `breaks_backup` AS SELECT * FROM breaks",
        "CREATE TABLE `sessions_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `startTime` INTEGER NOT NULL, `endTime` INTEGER, `tagIn` TEXT, `tagOut` TEXT, `placeId` INTEGER NOT NULL, `returnPlaceId` INTEGER)",
        "INSERT INTO sessions_new (id, startTime, endTime, tagIn, tagOut, placeId, returnPlaceId) SELECT id, startTime, endTime, tagIn, tagOut, CASE place WHEN 'HOME' THEN 2 WHEN 'LAB' THEN 3 ELSE 1 END, NULL FROM sessions",
        "DROP TABLE sessions",
        "ALTER TABLE sessions_new RENAME TO sessions",
        "CREATE INDEX IF NOT EXISTS `index_sessions_startTime` ON `sessions` (`startTime`)",
        "DELETE FROM breaks",
        "INSERT INTO breaks (id, sessionId, startTime, endTime) SELECT id, sessionId, startTime, endTime FROM breaks_backup",
        "DROP TABLE breaks_backup",
    )
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Migration2To3Sql.statements.forEachIndexed { i, sql ->
            db.execSQL(sql)
            if (i == 0) insertDefaultPlaces(db)
        }
    }
}

/** Puts the three built-in activities into an empty activities table. */
fun insertDefaultActivities(db: SupportSQLiteDatabase) {
    for (a in Activity.DEFAULTS) {
        db.execSQL(
            "INSERT OR IGNORE INTO activities (id, name, icon, color, sortOrder, archived, defaultKey) VALUES (?, ?, ?, ?, ?, 0, ?)",
            arrayOf<Any?>(a.id, a.name, a.icon, a.color, a.sortOrder, a.defaultKey),
        )
    }
}

/**
 * SQL of the v3 -> v4 migration: changes of working hours, activities, and "What I did" points
 * as rows of their own (with optional time). The notes are split into points in between
 * ([notesToTasks]), then the old table goes.
 */
object Migration3To4Sql {
    val create = listOf(
        "CREATE TABLE IF NOT EXISTS `hour_changes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `validFrom` TEXT NOT NULL, `targets` TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `activities` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, `color` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `defaultKey` TEXT)",
        "CREATE TABLE IF NOT EXISTS `day_tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, `position` INTEGER NOT NULL, `text` TEXT NOT NULL, `minutes` INTEGER, `activityId` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_day_tasks_date` ON `day_tasks` (`date`)",
    )
    const val DROP = "DROP TABLE day_notes"

    /** Each line of a day's notes becomes one point (blank lines dropped, order kept), all "Working". */
    fun notesToTasks(date: String, text: String): List<DayTask> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            .mapIndexed { i, line -> DayTask(date = date, position = i, text = line, activityId = Activity.WORK) }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Migration3To4Sql.create.forEach { db.execSQL(it) }
        insertDefaultActivities(db)
        val tasks = mutableListOf<DayTask>()
        db.query("SELECT date, text FROM day_notes ORDER BY date").use { c ->
            while (c.moveToNext()) tasks += Migration3To4Sql.notesToTasks(c.getString(0), c.getString(1) ?: "")
        }
        for (t in tasks) {
            db.execSQL(
                "INSERT INTO day_tasks (date, position, text, minutes, activityId) VALUES (?, ?, ?, NULL, ?)",
                arrayOf<Any?>(t.date, t.position, t.text, t.activityId),
            )
        }
        db.execSQL(Migration3To4Sql.DROP)
    }
}

/** SQL of the v4 -> v5 migration: recurring company days off. Must match Room's schema for [CompanyDay]. */
object Migration4To5Sql {
    const val CREATE = "CREATE TABLE IF NOT EXISTS `company_days` (`monthDay` TEXT NOT NULL, PRIMARY KEY(`monthDay`))"
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(Migration4To5Sql.CREATE)
    }
}

/** SQL of the v5 -> v6 migration: vacation days per change of hours (NULL = as before). */
object Migration5To6Sql {
    const val ADD = "ALTER TABLE hour_changes ADD COLUMN vacationDays INTEGER"
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(Migration5To6Sql.ADD)
    }
}
