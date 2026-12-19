package com.kevinrempel.worktime

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.kevinrempel.worktime.backup.AutoBackup
import com.kevinrempel.worktime.backup.SickMail
import com.kevinrempel.worktime.backup.SyncManager
import com.kevinrempel.worktime.calendar.AndroidCalendar
import com.kevinrempel.worktime.data.AppDatabase
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kevinrempel.worktime.data.MIGRATION_1_2
import com.kevinrempel.worktime.data.MIGRATION_2_3
import com.kevinrempel.worktime.data.MIGRATION_3_4
import com.kevinrempel.worktime.data.MIGRATION_4_5
import com.kevinrempel.worktime.data.insertDefaultActivities
import com.kevinrempel.worktime.data.insertDefaultPlaces
import com.kevinrempel.worktime.data.SettingsStore
import com.kevinrempel.worktime.data.WorkRepository
import com.kevinrempel.worktime.notify.BreakAlarm
import com.kevinrempel.worktime.notify.StatusNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.kevinrempel.worktime.widget.WidgetUpdater

class WorkTimeApp : Application() {
    lateinit var repository: WorkRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = Room.databaseBuilder(this, AppDatabase::class.java, "worktime.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
            .addCallback(object : RoomDatabase.Callback() {
                // Fresh install: start with Office, Home office and Lab, and the three built-in activities.
                override fun onCreate(db: SupportSQLiteDatabase) {
                    insertDefaultPlaces(db)
                    insertDefaultActivities(db)
                }
            })
            .build()
        val app = this
        repository = WorkRepository(
            db.dao(), SettingsStore(this),
            onChanged = { openBreakStart ->
                WidgetUpdater.update(app)
                BreakAlarm.sync(app, openBreakStart)
                StatusNotification.update(app)
                AutoBackup.onDataChanged(app)
                SyncManager.onDataChanged(app)
            },
            transaction = { block -> db.withTransaction { block() } },
            onWorkAdded = { day -> SickMail.onWorkAdded(app, day) },
        )
        BreakAlarm.createChannel(this)
        StatusNotification.createChannel(this)
        // Bring the notification back in line on every start (e.g. after it was swiped away).
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            // First start after updating to 3.2 (or a new install): turn the weekday targets into a contract.
            repository.ensureContract()
            repository.ensureSyncMeta()
            StatusNotification.update(app)
            SyncManager.onAppStart(app)
            AndroidCalendar.onAppStart(app)
        }
        // Catch up on an automatic backup that is due or was interrupted.
        AutoBackup.onAppStart(this)
    }
}

val Context.repo: WorkRepository get() = (applicationContext as WorkTimeApp).repository
