package com.kevinrempel.worktime.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/* The Room database of the Android app and its migrations. The tables (entities) and the DAO
 * are in the shared code (shared/), which the desktop app uses too. */

@Database(
    entities = [
        Place::class, NfcTag::class, WorkSession::class, BreakEntry::class, DayOff::class,
        Contract::class, Activity::class, DayTask::class, CompanyDay::class, SyncMeta::class,
    ],
    version = 5,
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
 * SQL of the v3 -> v4 migration: contracts, activities, company days, and "What I did" points as
 * rows of their own (with optional time). The contract is created from the settings on the next
 * app start (they live outside the database), see WorkRepository.ensureContract.
 */
object Migration3To4Sql {
    val statements = listOf(
        "CREATE TABLE IF NOT EXISTS `contracts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `validFrom` TEXT NOT NULL, `validUntil` TEXT, `targets` TEXT NOT NULL, `vacationDays` REAL NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `activities` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, `color` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `defaultKey` TEXT)",
        "CREATE TABLE IF NOT EXISTS `company_days` (`monthDay` TEXT NOT NULL, PRIMARY KEY(`monthDay`))",
        "CREATE TABLE IF NOT EXISTS `day_tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, `position` INTEGER NOT NULL, `text` TEXT NOT NULL, `minutes` INTEGER, `activityId` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_day_tasks_date` ON `day_tasks` (`date`)",
        // Each line of a day's notes becomes one point (blank lines dropped, order kept).
        "INSERT INTO day_tasks (date, position, text, minutes, activityId) " +
            "WITH RECURSIVE split(date, pos, line, rest) AS (" +
            "SELECT date, 0, '', text || char(10) FROM day_notes " +
            "UNION ALL SELECT date, pos + 1, substr(rest, 1, instr(rest, char(10)) - 1), substr(rest, instr(rest, char(10)) + 1) FROM split WHERE rest != ''" +
            ") SELECT date, pos - 1, trim(line), NULL, 1 FROM split WHERE pos > 0 AND trim(line) != '' ORDER BY date, pos",
        "DROP TABLE day_notes",
    )
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Migration3To4Sql.statements.forEach { db.execSQL(it) }
        insertDefaultActivities(db)
    }
}

/** v4 -> v5: when each record was changed (for sync, filled on the next start) and calendar sources. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `sync_meta` (`key` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, PRIMARY KEY(`key`))")
        // Calendar import: which entries, points and vacation days came from calendar events.
        db.execSQL("ALTER TABLE sessions ADD COLUMN source TEXT")
        db.execSQL("ALTER TABLE day_tasks ADD COLUMN source TEXT")
        db.execSQL("ALTER TABLE days_off ADD COLUMN source TEXT")
    }
}
