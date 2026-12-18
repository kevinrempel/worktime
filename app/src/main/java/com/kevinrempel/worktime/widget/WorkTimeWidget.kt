package com.kevinrempel.worktime.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.kevinrempel.worktime.MainActivity
import com.kevinrempel.worktime.R
import com.kevinrempel.worktime.data.Snapshot
import com.kevinrempel.worktime.fmtDur
import com.kevinrempel.worktime.fmtTime
import com.kevinrempel.worktime.repo
import com.kevinrempel.worktime.ui.PlaceColor
import com.kevinrempel.worktime.ui.placeName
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
        if (action != ACTION_OUT && action != ACTION_PLACE) return
        val placeId = intent.getLongExtra(EXTRA_PLACE, -1)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_OUT -> context.repo.signOut()
                    ACTION_PLACE -> if (placeId > 0) context.repo.signInAt(placeId)
                }
                WidgetUpdater.updateNow(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_OUT = "com.kevinrempel.worktime.WIDGET_OUT"
        const val ACTION_PLACE = "com.kevinrempel.worktime.WIDGET_PLACE"
        const val EXTRA_PLACE = "place_id"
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
                onBreak != null -> context.getString(R.string.status_on_break, fmtTime(onBreak.startTime))
                open != null -> context.getString(R.string.status_at_since, context.placeName(snap.placeOf(open)), fmtTime(open.startTime))
                else -> context.getString(R.string.status_signed_out)
            },
        )
        // The Chronometer counts up by itself while working, so the widget stays current.
        views.setChronometer(R.id.widget_chrono, SystemClock.elapsedRealtime() - worked, null, open != null && onBreak == null)
        views.setTextViewText(R.id.widget_target, if (target > 0) context.getString(R.string.w_of_today, fmtDur(target)) else context.getString(R.string.widget_worked_today))
        views.setTextViewText(R.id.widget_out, context.getString(R.string.sign_out))
        views.setImageViewBitmap(R.id.widget_ring, ringBitmap(context, snap, today, now, target))

        views.setViewVisibility(R.id.widget_out, if (open != null) View.VISIBLE else View.GONE)

        fun broadcast(action: String, code: Int, placeId: Long = -1) = PendingIntent.getBroadcast(
            context, code, Intent(context, WorkTimeWidget::class.java).setAction(action).putExtra(WorkTimeWidget.EXTRA_PLACE, placeId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_out, broadcast(WorkTimeWidget.ACTION_OUT, 0))
        // Signed out: the first three places of the list (Settings › Places decides the order).
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val buttons = listOf(R.id.widget_place1, R.id.widget_place2, R.id.widget_place3)
        buttons.forEachIndexed { i, id ->
            val p = snap.activePlaces.getOrNull(i)
            views.setViewVisibility(id, if (open == null && p != null) View.VISIBLE else View.GONE)
            if (p == null) return@forEachIndexed
            val c = PlaceColor.of(p.color)
            views.setTextViewText(id, context.placeName(p))
            views.setTextColor(id, c.onTintArgb(dark))
            if (Build.VERSION.SDK_INT >= 31) views.setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(c.tintArgb(dark)))
            views.setOnClickPendingIntent(id, broadcast(WorkTimeWidget.ACTION_PLACE, 2 + i, p.id))
        }
        views.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        manager.updateAppWidget(ids, views)
    }

    /** Progress ring towards today's target, one arc per entry in the color of its place. */
    private fun ringBitmap(context: Context, snap: Snapshot, today: LocalDate, now: Long, target: Long): Bitmap {
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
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
            paint.color = PlaceColor.of(snap.placeOf(s).color).solidArgb(dark)
            c.drawArc(rect, -90f + start * 360f + 3f, len * 360f - 6f, false, paint)
        }
        return bmp
    }
}
