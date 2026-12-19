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
import android.content.res.Configuration
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kevinrempel.worktime.MainActivity
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.TimeCalc
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.repo
import com.kevinrempel.worktime.ui.PlaceColor
import com.kevinrempel.worktime.ui.placeName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Ongoing notification while signed in ("Time first" layout, option B in
 * mockup/notification-mockups.html, without buttons; tap opens the app).
 *
 *  - Title: today's worked time in hours ("3:42 h worked today"), or "On a break since 12:05".
 *  - Text: place, since when, time left or overtime.
 *  - Progress bar towards today's target, one segment per entry in its place color.
 *  - No running timer on the card. On Android 16 it asks to be a Live Update, which shows the
 *    worked time (h:mm) as a pill in the status bar.
 *
 * No sound or vibration, but the channel has default importance so it sits in the upper
 * (alerting) part of the shade instead of the silent section further down.
 * The title is refreshed about once a minute by a non-waking alarm, so it costs no battery
 * while the screen is off.
 */
object StatusNotification {
    private const val CHANNEL = "status_top"
    private const val OLD_CHANNEL = "status" // v2.4, low importance; importance can't be changed later
    private const val NOTIFICATION_ID = 2
    const val ACTION_REFRESH = "com.kevinrempel.worktime.STATUS_REFRESH"

    /** The Samsung workaround only means something on Samsung's One UI; elsewhere it is hidden and ignored. */
    val isSamsung: Boolean = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL)
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.ch_status), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = context.getString(R.string.ch_status_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun refreshIntent(context: Context) = PendingIntent.getBroadcast(
        context, 20,
        Intent(context, StatusRefreshReceiver::class.java).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(refreshIntent(context))
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /** Call after every change. Shows, updates or removes the notification. */
    suspend fun update(context: Context) {
        val app = context.applicationContext
        val snap = app.repo.snapshotNow()
        val open = snap.openSession
        if (open == null || !snap.settings.statusNotification || !allowed(app)) {
            cancel(app)
            return
        }
        val onBreak = snap.openBreak
        val now = System.currentTimeMillis()
        val today = TimeCalc.dateOf(open.startTime)
        val worked = snap.workedOn(today, now)
        val target = snap.targetOn(today)
        val place = snap.placeOf(open)
        val placeName = app.placeName(place)
        val dark = (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        fun color(p: Place) = PlaceColor.of(p.color).solidArgb(dark)

        // The pill text (worked time) is also shown under the title in Samsung's Now Bar,
        // so the title carries the place and what is left, not the time again.
        val left = when {
            target <= 0 -> app.getString(R.string.n_day_off)
            worked >= target -> "+${fmtDur(worked - target)} h"
            else -> app.getString(R.string.n_left, fmtDur(target - worked))
        }
        val title = if (onBreak != null) app.getString(R.string.n_break_since, fmtTime(onBreak.startTime)) else "$placeName · $left"
        val text = if (onBreak != null) "$placeName · " + app.getString(R.string.n_worked_today, fmtDur(worked))
        else app.getString(R.string.n_worked_today, fmtDur(worked))

        // Progress: one segment per entry today (minutes), then the rest of the target.
        val segments = mutableListOf<NotificationCompat.ProgressStyle.Segment>()
        var done = 0
        // Entries in a row at the same place become one piece (otherwise short entries show as dashes).
        val pieces = mutableListOf<Pair<Place, Int>>()
        for (s in snap.sessionsOn(today)) {
            val m = (snap.worked(s, now) / 60_000).toInt()
            if (m <= 0) continue
            val last = pieces.lastOrNull()
            if (last != null && last.first.id == s.placeId) pieces[pieces.lastIndex] = last.first to last.second + m
            else pieces += snap.placeOf(s) to m
            done += m
        }
        for ((p, m) in pieces) segments += NotificationCompat.ProgressStyle.Segment(m).setColor(color(p))
        val rest = (target / 60_000).toInt() - done
        if (rest > 0) segments += NotificationCompat.ProgressStyle.Segment(rest).setColor(color(place))
        if (segments.isEmpty()) segments += NotificationCompat.ProgressStyle.Segment(1).setColor(color(place))
        val style = NotificationCompat.ProgressStyle()
            .setProgressSegments(segments)
            .setProgress(done)
            .setStyledByProgress(true)

        val openApp = PendingIntent.getActivity(
            app, 23, Intent(app, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val n = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_worktime)
            .setColor(color(place))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(style)
            // No running timer on the card (Android would always show it next to the title).
            // The status bar pill shows this short text instead, refreshed every minute.
            .setShowWhen(false)
            .setUsesChronometer(false)
            .setShortCriticalText(if (onBreak != null) app.getString(R.string.n_pill_break) else fmtDur(worked))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setRequestPromotedOngoing(true)
            .setContentIntent(openApp)
            // One UI 8.5 only shows the status bar pill for a Live Update with this Samsung extra.
            // Undocumented; found by another app's developer in One UI's SystemUI. Other phones ignore it.
            .apply {
                if (snap.settings.samsungPill && isSamsung) addExtras(android.os.Bundle().apply { putBoolean("android.ongoingActivityNoti.automation", true) })
            }
            .build()
        NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, n)

        // Refresh at the next full minute of worked time (title and bar). A non-waking alarm:
        // while the screen is off it waits and fires when the phone wakes up.
        val am = app.getSystemService(AlarmManager::class.java)
        if (onBreak == null) am.set(AlarmManager.RTC, now + (60_000 - worked % 60_000), refreshIntent(app))
        else am.cancel(refreshIntent(app))
    }

    enum class LiveUpdate { NEEDS_ANDROID_16, TURNED_OFF, SHOWN, NOT_PROMOTED, WAITING }

    /** Whether the status bar pill (Live Update) can show, for the Settings screen. */
    fun liveUpdateState(context: Context): LiveUpdate {
        if (Build.VERSION.SDK_INT < 36) return LiveUpdate.NEEDS_ANDROID_16
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!nm.canPostPromotedNotifications()) return LiveUpdate.TURNED_OFF
        val active = nm.activeNotifications.firstOrNull { it.id == NOTIFICATION_ID } ?: return LiveUpdate.WAITING
        return if (active.notification.flags and android.app.Notification.FLAG_PROMOTED_ONGOING != 0) LiveUpdate.SHOWN
        else LiveUpdate.NOT_PROMOTED
    }

    fun promotionSettingsIntent(context: Context): Intent =
        Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS")
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)

    private fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

class StatusRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                StatusNotification.update(context)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Alarms and this notification don't survive a reboot or an app update, so set them up again. */
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                BreakAlarm.sync(context, context.repo.snapshotNow().openBreak?.startTime)
                StatusNotification.update(context)
            } finally {
                pending.finish()
            }
        }
    }
}
