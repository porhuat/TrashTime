package com.porhuatdev.trashtime

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.mutableStateOf
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.concurrent.thread

const val ACTION_PINNED = "com.porhuatdev.trashtime.PINNED"
private const val INK = 0xFF221A00.toInt()

class TrashWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = drawLater(context)

    // The user has made the widget larger or smaller.
    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: Bundle
    ) = drawLater(context)

    private fun drawLater(context: Context) {
        val done = goAsync()
        thread {
            try {
                drawAll(context)
            } finally {
                done.finish()
            }
        }
    }

    companion object {
        // Goes up when the user has put the widget on the Home screen from inside the app.
        val pinned = mutableStateOf(0)

        fun updateAll(context: Context) {
            thread { drawAll(context.applicationContext) }
        }

        // Asks Android to put the widget on the Home screen.
        fun pin(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return
            val done = PendingIntent.getBroadcast(
                context, 0, Intent(context, ReminderReceiver::class.java).setAction(ACTION_PINNED),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            manager.requestPinAppWidget(ComponentName(context, TrashWidget::class.java), null, done)
        }

        // Reads the timetable of a city, so call it from a background thread.
        fun drawAll(phone: Context) {
            val manager = AppWidgetManager.getInstance(phone)
            val ids = manager.getAppWidgetIds(ComponentName(phone, TrashWidget::class.java))
            if (ids.isEmpty()) return
            val context = Language.apply(phone)
            val settings = StopStore.load(context)
            val time = now()
            val next = Schedule.upcoming(settings.stops, time, settings.skipped).firstOrNull()
            val near = next != null && time >= next.startAt.minusMinutes(Approach.WINDOW.toLong())
            val approach = if (next != null && near) Approach.of(next, earlier(context, next), time) else null
            ids.forEach { id ->
                manager.updateAppWidget(id, draw(context, manager.getAppWidgetOptions(id), next, approach, time))
            }
            // In the last hour the truck moves every minute.
            if (next != null) {
                Reminders.drawAgain(
                    context,
                    if (near) time.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)
                    else next.startAt.minusMinutes(Approach.WINDOW.toLong())
                )
            }
        }

        // The times are kept, because the app can be started anew for each minute.
        private fun earlier(context: Context, pickup: Pickup): List<Int> {
            val prefs = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
            val key = pickup.stop.id + "|" + pickup.date
            if (prefs.getString("stop", null) != key) {
                val times = runCatching {
                    Approach.earlier(StopStore.city(context, pickup.stop.city), pickup)
                }.getOrDefault(emptyList())
                prefs.edit().putString("stop", key).putString("times", times.joinToString(",")).apply()
                return times
            }
            return prefs.getString("times", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }
        }

        private fun draw(
            context: Context, options: Bundle, next: Pickup?, approach: Approach?, time: LocalDateTime
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.trash_widget)
            views.setOnClickPendingIntent(android.R.id.background, openApp(context))

            // Yellow like the truck when it comes today, pale on other days.
            val today = next?.date == time.toLocalDate() || approach != null
            views.setInt(
                android.R.id.background, "setBackgroundResource",
                if (today) R.drawable.widget_today else R.drawable.widget_other
            )
            if (next == null) {
                views.setTextViewText(R.id.day, context.getString(R.string.app_name))
                views.setTextViewText(R.id.time, "--:--")
                views.setTextViewText(R.id.waste, context.getString(R.string.choose_stop))
                views.setTextViewText(R.id.place, "")
            } else {
                views.setTextViewText(R.id.day, dayText(context, next.date))
                views.setTextViewText(R.id.time, clock(next.stop.start))
                views.setTextViewText(R.id.waste, wasteText(context, next.stop, next.date))
                views.setTextViewText(R.id.place, next.stop.name)
            }
            views.setViewVisibility(R.id.way, if (approach == null) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.waste, View.VISIBLE)
            if (approach != null && next != null) {
                val state = if (approach.minutes == 0) context.getString(R.string.due_now)
                else context.getString(R.string.in_minutes, approach.minutes)
                views.setTextViewText(R.id.day, state)
                if (approach.minutes > 0) {
                    val left = if (approach.stopsLeft == 0) context.getString(R.string.first_stop)
                    else context.getString(R.string.stops_left, approach.stopsLeft)
                    views.setTextViewText(R.id.place, left + " · " + next.stop.name)
                }
                val wide = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceIn(140, 500)
                val high = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
                views.setImageViewBitmap(R.id.way, picture(context, approach, wide - 36))
                views.setContentDescription(R.id.way, state)
                // A low widget has no room for everything.
                if (high in 1..139) views.setViewVisibility(R.id.waste, View.GONE)
            }
            return views
        }

        // A road with the stops as dots. The truck drives to the ring at the end.
        private fun picture(context: Context, approach: Approach, width: Int): Bitmap {
            val dp = context.resources.displayMetrics.density
            val bitmap = Bitmap.createBitmap((width * dp).toInt(), (34 * dp).toInt(), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = INK
            paint.strokeCap = Paint.Cap.ROUND
            val truck = 30 * dp
            val road = 28 * dp
            val left = truck / 2
            val right = bitmap.width - 8 * dp
            val x = left + (right - left) * approach.share

            paint.strokeWidth = 4 * dp
            paint.alpha = 60
            canvas.drawLine(left, road, right, road, paint)
            paint.alpha = 255
            canvas.drawLine(left, road, x, road, paint)
            // Many stops close together would melt into one line.
            if (approach.dots.size <= 20) approach.dots.filter { it > approach.share }.forEach {
                canvas.drawCircle(left + (right - left) * it, road, 3 * dp, paint)
            }
            canvas.drawCircle(right, road, 6 * dp, paint)
            paint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(right, road, 3 * dp, paint)

            val icon = context.getDrawable(R.drawable.ic_truck)?.mutate() ?: return bitmap
            icon.setTint(INK)
            val start = (x - truck / 2).coerceAtMost(bitmap.width - truck).toInt()
            icon.setBounds(start, 0, (start + truck).toInt(), truck.toInt())
            canvas.save()
            canvas.translate(0f, -2 * dp)
            icon.draw(canvas)
            canvas.restore()
            return bitmap
        }
    }
}
