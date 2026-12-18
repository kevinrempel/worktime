package com.kevinrempel.worktime.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.kevinrempel.worktime.MainActivity
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.ScanResult
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.repo
import com.kevinrempel.worktime.ui.placeName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Shows a notification when a break has lasted [LIMIT_MS] (1 hour).
 * The alarm is set when a break starts and removed when it ends. It is inexact: battery saving
 * can delay it by a few minutes.
 */
object BreakAlarm {
    const val LIMIT_MS = 60 * 60_000L
    private const val CHANNEL = "breaks"
    private const val NOTIFICATION_ID = 1
    private const val EXTRA_START = "break_start"
    const val ACTION_FIRE = "com.kevinrempel.worktime.BREAK_ALARM"
    const val ACTION_END_BREAK = "com.kevinrempel.worktime.END_BREAK"
    const val ACTION_SIGN_OUT = "com.kevinrempel.worktime.SIGN_OUT_FROM_BREAK"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.ch_breaks), NotificationManager.IMPORTANCE_HIGH)
            .apply { description = context.getString(R.string.ch_breaks_desc) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun alarmIntent(context: Context, start: Long) = PendingIntent.getBroadcast(
        context, 10,
        Intent(context, BreakAlarmReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_START, start),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun prefs(context: Context) = context.getSharedPreferences("break_alarm", Context.MODE_PRIVATE)

    /** Call after every change: schedules for the open break, or cancels if there is none. */
    fun sync(context: Context, openBreakStart: Long?) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(context, openBreakStart ?: 0)
        if (openBreakStart == null) {
            am.cancel(pi)
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
            return
        }
        if (prefs(context).getLong("notified", -1) == openBreakStart) return // already shown for this break
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, openBreakStart + LIMIT_MS, pi)
    }

    internal fun show(context: Context, breakStart: Long, placeLabel: String) {
        prefs(context).edit { putLong("notified", breakStart) }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        fun action(action: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, BreakActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            context, 13, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val elapsed = System.currentTimeMillis() - breakStart
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_worktime)
            .setContentTitle(context.getString(R.string.n_break_title, fmtDur(elapsed)))
            .setContentText(context.getString(R.string.n_break_text, fmtTime(breakStart), placeLabel))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.end_break), action(ACTION_END_BREAK, 11))
            .addAction(0, context.getString(R.string.n_sign_out_at, fmtTime(breakStart)), action(ACTION_SIGN_OUT, 12))
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
    }

    internal fun dismiss(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    internal fun startOf(intent: Intent) = intent.getLongExtra(EXTRA_START, -1)
}

class BreakAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val expected = BreakAlarm.startOf(intent)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val snap = context.repo.snapshotNow()
                val b = snap.openBreak
                val s = snap.openSession
                // Only if that same break is still running.
                if (b != null && s != null && b.startTime == expected) {
                    BreakAlarm.show(context, b.startTime, context.placeName(snap.placeOf(s)))
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class BreakActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    BreakAlarm.ACTION_END_BREAK -> context.repo.endBreak()
                    BreakAlarm.ACTION_SIGN_OUT -> context.repo.signOut().let { r ->
                        if (r is ScanResult.SignedOut) com.kevinrempel.worktime.nfc.Feedback.toast(context, r)
                    }
                }
                BreakAlarm.dismiss(context)
            } finally {
                pending.finish()
            }
        }
    }
}
