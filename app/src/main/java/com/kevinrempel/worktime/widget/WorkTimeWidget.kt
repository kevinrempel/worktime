package com.kevinrempel.worktime.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.kevinrempel.worktime.MainActivity
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Place
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.min

class WorkTimeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdater.update(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in listOf(ACTION_OUT, ACTION_OFFICE, ACTION_HOME, ACTION_LAB)) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_OUT -> context.repo.signOut()
                    ACTION_OFFICE -> context.repo.signInAt(Place.OFFICE)
                    ACTION_HOME -> context.repo.signInAt(Place.HOME)
                    ACTION_LAB -> context.repo.signInAt(Place.LAB)
                }
                WidgetUpdater.updateNow(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_OUT = "com.kevinrempel.worktime.WIDGET_OUT"
        const val ACTION_OFFICE = "com.kevinrempel.worktime.WIDGET_OFFICE"
        const val ACTION_HOME = "com.kevinrempel.worktime.WIDGET_HOME"
        const val ACTION_LAB = "com.kevinrempel.worktime.WIDGET_LAB"
    }
}

object WidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun update(context: Context) {
        val app = context.applicationContext
        scope.launch { updateNow(app) }
    }

    suspend fun updateNow(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, WorkTimeWidget::class.java))
        if (ids.isEmpty()) return

        val snap = context.repo.snapshotNow()
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val open = snap.openSession
        val onBreak = snap.openBreak
        val worked = snap.workedOn(today, now)
        val target = snap.targetOn(today)

        val views = RemoteViews(context.packageName, R.layout.widget)
        views.setTextViewText(
            R.id.widget_status,
            when {
                onBreak != null -> "On break since ${fmtTime(onBreak.startTime)}"
                open != null -> "${open.place.label} since ${fmtTime(open.startTime)}"
                else -> "Signed out"
            },
        )
        // The Chronometer counts up by itself while working, so the widget stays current.
        views.setChronometer(R.id.widget_chrono, SystemClock.elapsedRealtime() - worked, null, open != null && onBreak == null)
        views.setTextViewText(R.id.widget_target, if (target > 0) "of ${fmtDur(target)} h today" else "worked today")
        views.setImageViewBitmap(R.id.widget_ring, ringBitmap(context, snap, today, now, target))

        views.setViewVisibility(R.id.widget_out, if (open != null) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_office, if (open == null) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_home, if (open == null) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_lab, if (open == null) View.VISIBLE else View.GONE)

        fun broadcast(action: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, WorkTimeWidget::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_out, broadcast(WorkTimeWidget.ACTION_OUT, 0))
        views.setOnClickPendingIntent(R.id.widget_office, broadcast(WorkTimeWidget.ACTION_OFFICE, 2))
        views.setOnClickPendingIntent(R.id.widget_home, broadcast(WorkTimeWidget.ACTION_HOME, 3))
        views.setOnClickPendingIntent(R.id.widget_lab, broadcast(WorkTimeWidget.ACTION_LAB, 4))
        views.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        manager.updateAppWidget(ids, views)
    }

    /** Progress ring towards today's target, one arc per entry in the color of its place. */
    private fun ringBitmap(context: Context, snap: Snapshot, today: LocalDate, now: Long, target: Long): Bitmap {
        val size = 220
        val stroke = 26f
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rect = RectF(stroke / 2 + 2, stroke / 2 + 2, size - stroke / 2 - 2, size - stroke / 2 - 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
        paint.color = ContextCompat.getColor(context, R.color.widget_track)
        c.drawArc(rect, 0f, 360f, false, paint)
        val total = maxOf(target, 1L).toFloat()
        var acc = 0f
        for (s in snap.sessionsOn(today)) {
            val w = snap.worked(s, now).toFloat()
            if (w <= 0f) continue
            val start = min(acc / total, 1f)
            val len = min(w / total, 1f - start)
            acc += w
            if (len <= 0.01f) continue
            paint.color = ContextCompat.getColor(context, when (s.place) {
                Place.OFFICE -> R.color.place_office
                Place.HOME -> R.color.place_home
                Place.LAB -> R.color.place_lab
            })
            c.drawArc(rect, -90f + start * 360f + 3f, len * 360f - 6f, false, paint)
        }
        return bmp
    }
}
