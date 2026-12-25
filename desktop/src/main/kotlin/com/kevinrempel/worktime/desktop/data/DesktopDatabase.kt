package com.kevinrempel.worktime.desktop.data

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.kevinrempel.worktime.data.Activity
import com.kevinrempel.worktime.data.BreakEntry
import com.kevinrempel.worktime.data.CompanyDay
import com.kevinrempel.worktime.data.DayOff
import com.kevinrempel.worktime.data.DayTask
import com.kevinrempel.worktime.data.HoursChange
import com.kevinrempel.worktime.data.NfcTag
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.WorkDao
import com.kevinrempel.worktime.data.WorkSession
import kotlinx.coroutines.Dispatchers
import java.io.File

/*
 * The desktop's SQLite database: the same tables and queries (shared/…/Database.kt) as the phone.
 * Its own version number, counted from 1. A change to the tables needs a migration here as well
 * as in app/…/AppDatabase.kt.
 */

@Database(
    entities = [
        Place::class, NfcTag::class, WorkSession::class, BreakEntry::class, DayOff::class,
        HoursChange::class, Activity::class, DayTask::class, CompanyDay::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DesktopDatabase : RoomDatabase() {
    abstract fun dao(): WorkDao

    /** Runs [block] in one write transaction; the DAO calls inside it use that transaction. */
    suspend fun transaction(block: suspend () -> Unit) {
        useWriterConnection { it.immediateTransaction { block() } }
    }

    companion object {
        fun open(file: File): DesktopDatabase =
            Room.databaseBuilder<DesktopDatabase>(name = file.absolutePath)
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
    }
}

/** A new database starts like a new phone: Office, Home office and Lab, and the three built-in activities. */
suspend fun DesktopDatabase.insertDefaultsIfEmpty() {
    val dao = dao()
    transaction {
        if (dao.allPlaces().isEmpty() && dao.allSessions().isEmpty()) dao.insertPlaces(Place.DEFAULTS)
        if (dao.allActivities().isEmpty() && dao.allTasks().isEmpty()) dao.insertActivities(Activity.DEFAULTS)
    }
}
