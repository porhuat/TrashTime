package com.porhuatdev.trashtime

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews

class TrashWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, draw(context)) }
    }

    companion object {
        fun updateAll(context: Context) {
            AppWidgetManager.getInstance(context)
                .updateAppWidget(ComponentName(context, TrashWidget::class.java), draw(context))
        }

        private fun draw(phone: Context): RemoteViews {
            val context = Language.apply(phone)
            val settings = StopStore.load(context)
            val next = Schedule.upcoming(settings.stops, now(), settings.skipped).firstOrNull()
            val views = RemoteViews(context.packageName, R.layout.trash_widget)
            views.setOnClickPendingIntent(android.R.id.background, openApp(context))

            // Yellow like the truck when it comes today, pale on other days.
            val today = next?.date == now().toLocalDate()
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
            return views
        }
    }
}
