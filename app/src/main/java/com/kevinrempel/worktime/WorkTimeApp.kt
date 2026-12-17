package com.kevinrempel.worktime

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.kevinrempel.worktime.data.AppDatabase
import com.kevinrempel.worktime.data.MIGRATION_1_2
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
            .addMigrations(MIGRATION_1_2)
            .build()
        val app = this
        repository = WorkRepository(db.dao(), SettingsStore(this), onChanged = { openBreakStart ->
            WidgetUpdater.update(app)
            BreakAlarm.sync(app, openBreakStart)
            StatusNotification.update(app)
        })
        BreakAlarm.createChannel(this)
        StatusNotification.createChannel(this)
        // Bring the notification back in line on every start (e.g. after it was swiped away).
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { StatusNotification.update(app) }
    }
}

val Context.repo: WorkRepository get() = (applicationContext as WorkTimeApp).repository
