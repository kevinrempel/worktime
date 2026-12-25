package com.kevinrempel.worktime

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kevinrempel.worktime.data.ALL_MIGRATIONS
import com.kevinrempel.worktime.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * Every database version the app was released with (schemas in app/schemas, v2 = WorkTime 2.9, the
 * oldest in this repo) is upgraded to the current one on real Android SQLite, the data checked, and
 * the result opened with Room itself (checks the layout against the generated code).
 * A new DB version: export its schema (build once, commit the new JSON) and add a step here.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val latest = 6
    private val day = LocalDate.of(2025, 3, 4)
    private fun ms(h: Int) = day.atTime(h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun SupportSQLiteDatabase.count(table: String, where: String = "1"): Int =
        query("SELECT COUNT(*) FROM $table WHERE $where").use { it.moveToFirst(); it.getInt(0) }

    private fun SupportSQLiteDatabase.string(sql: String): String? =
        query(sql).use { if (it.moveToFirst()) it.getString(0) else null }

    @Test
    fun everyStepMatchesTheNextSchema() {
        for (v in 2 until latest) {
            val name = "step-$v.db"
            helper.createDatabase(name, v).close()
            helper.runMigrationsAndValidate(name, v + 1, true, *ALL_MIGRATIONS).close()
        }
    }

    @Test
    fun fromV2_keepsEntriesBreaksTagsAndNotes() {
        val name = "from-v2.db"
        helper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO tags (uid, name, createdAt, place) VALUES ('t1', 'Desk', 1, 'HOME')")
            execSQL(
                "INSERT INTO sessions (id, startTime, endTime, tagIn, tagOut, note, place) VALUES (1, ?, ?, 't1', 't1', ?, 'HOME')",
                arrayOf<Any?>(ms(9), ms(12), "first point\ncontinued"),
            )
            execSQL("INSERT INTO sessions (id, startTime, endTime, tagIn, tagOut, note, place) VALUES (2, ?, ?, NULL, NULL, 'second point', 'LAB')", arrayOf<Any?>(ms(13), ms(17)))
            execSQL("INSERT INTO breaks (id, sessionId, startTime, endTime) VALUES (1, 1, ?, ?)", arrayOf<Any?>(ms(10), ms(11)))
            execSQL("INSERT INTO days_off (date, type) VALUES ('2025-08-04', 'VACATION')")
            close()
        }
        helper.runMigrationsAndValidate(name, latest, true, *ALL_MIGRATIONS).use { db ->
            assertEquals(2, db.count("sessions"))
            assertEquals("2", db.string("SELECT placeId FROM sessions WHERE id = 1"))
            assertEquals("3", db.string("SELECT placeId FROM sessions WHERE id = 2"))
            assertEquals(1, db.count("breaks", "sessionId = 1"))
            assertEquals("2", db.string("SELECT placeId FROM tags WHERE uid = 't1'"))
            assertEquals(1, db.count("days_off"))
            assertEquals(3, db.count("places"))
            assertEquals(3, db.count("activities"))
            // Each entry's note became one of the day's "What I did" points (its own line breaks joined by spaces).
            assertEquals(2, db.count("day_tasks", "date = '$day'"))
            assertEquals("first point continued", db.string("SELECT text FROM day_tasks WHERE position = 0"))
            assertEquals("second point", db.string("SELECT text FROM day_tasks WHERE position = 1"))
            assertEquals(0, db.count("company_days"))
        }
        openWithRoom(name) { sessions, _ ->
            assertEquals(2, sessions)
        }
    }

    @Test
    fun fromV4_addsCompanyDaysAndEmptyVacationDays() {
        val name = "from-v4.db"
        helper.createDatabase(name, 4).apply {
            execSQL("INSERT INTO hour_changes (id, validFrom, targets) VALUES (1, '2026-01-15', '360,360,360,360,360,0,0')")
            execSQL("INSERT INTO day_tasks (id, date, position, text, minutes, activityId) VALUES (1, '2026-03-02', 0, 'Report', 90, 1)")
            close()
        }
        helper.runMigrationsAndValidate(name, latest, true, *ALL_MIGRATIONS).use { db ->
            assertEquals(1, db.count("hour_changes", "vacationDays IS NULL"))
            assertEquals("Report", db.string("SELECT text FROM day_tasks"))
            assertEquals(0, db.count("company_days"))
        }
        openWithRoom(name) { _, hours ->
            assertEquals(1, hours.size)
            assertNull(hours.single())
        }
    }

    private fun openWithRoom(name: String, check: (sessions: Int, vacationDays: List<Int?>) -> Unit) {
        val db = Room.databaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java, name)
            .addMigrations(*ALL_MIGRATIONS).build()
        try {
            runBlocking { check(db.dao().allSessions().size, db.dao().allHourChanges().map { it.vacationDays }) }
        } finally {
            db.close()
        }
    }
}
