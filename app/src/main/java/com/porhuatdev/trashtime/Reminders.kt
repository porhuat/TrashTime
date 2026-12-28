package com.porhuatdev.trashtime

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime
import kotlin.concurrent.thread

private const val ACTION_REMIND = "com.porhuatdev.trashtime.REMIND"
private const val ACTION_REFRESH = "com.porhuatdev.trashtime.REFRESH"
private const val ACTION_DRAW = "com.porhuatdev.trashtime.DRAW"
private const val EXTRA_AT = "at"
private const val CHANNEL = "truck"

// Only one reminder is set at a time. When it goes off, it sets the next one.
object Reminders {
    fun refresh(context: Context, after: LocalDateTime = now()) {
        val settings = StopStore.load(context)
        val alarms = context.getSystemService(AlarmManager::class.java)

        val next = if (settings.remind) {
            Schedule.nextReminder(settings.stops, settings.lead, after, settings.skipped)
        } else null
        if (next == null) {
            alarms.cancel(pending(context, ACTION_REMIND, null))
        } else {
            val intent = pending(context, ACTION_REMIND, next)
            if (alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(next), intent)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(next), intent)
            }
        }

        // Redraw the widget when the truck has gone, or at midnight, when "Tomorrow" becomes "Today".
        val midnight = after.toLocalDate().plusDays(1).atStartOfDay()
        val gone = Schedule.upcoming(settings.stops, after, settings.skipped).firstOrNull()?.goneAt
        val redraw = if (gone != null && gone < midnight) gone else midnight
        alarms.set(AlarmManager.RTC, millis(redraw), pending(context, ACTION_REFRESH, null))

        TrashWidget.updateAll(context)
    }

    // Draws the widget again at this time. It does not wake the phone, and it leaves the reminder alone.
    fun drawAgain(context: Context, at: LocalDateTime) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = pending(context, ACTION_DRAW, null)
        if (alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC, millis(at), intent)
        else alarms.set(AlarmManager.RTC, millis(at), intent)
    }

    private fun millis(at: LocalDateTime) = at.atZone(TAIPEI_ZONE).toInstant().toEpochMilli()

    private fun pending(context: Context, action: String, at: LocalDateTime?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(action)
        if (at != null) intent.putExtra(EXTRA_AT, at.toString())
        return PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun notify(phone: Context, at: LocalDateTime) {
        val context = Language.apply(phone)
        val settings = StopStore.load(context)
        if (!settings.remind) return
        val due = Schedule.dueAt(settings.stops, settings.lead, at, settings.skipped)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL, context.getString(R.string.channel), NotificationManager.IMPORTANCE_HIGH
            )
        )
        due.forEach { pickup ->
            val text = pickup.stop.name + "\n" + wasteText(context, pickup.stop, pickup.date)
            manager.notify(
                pickup.stop.id.hashCode(),
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_truck)
                    .setContentTitle(
                        context.getString(R.string.truck_at, clock(pickup.stop.start))
                    )
                    .setContentText(text.replace("\n", " · "))
                    .setStyle(Notification.BigTextStyle().bigText(text))
                    .setContentIntent(openApp(context))
                    .setAutoCancel(true)
                    .build()
            )
        }
    }
}

fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
    context, 0, Intent(context, MainActivity::class.java),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)

// Also runs after the phone restarts, because Android forgets all alarms then.
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_PINNED) TrashWidget.pinned.value++
        if (intent.action == ACTION_DRAW) {
            val done = goAsync()
            thread {
                try {
                    TrashWidget.drawAll(context)
                } finally {
                    done.finish()
                }
            }
            return
        }
        var after = now()
        if (intent.action == ACTION_REMIND) {
            val at = intent.getStringExtra(EXTRA_AT)?.let(LocalDateTime::parse) ?: return
            Reminders.notify(context, at)
            if (at > after) after = at
        }
        Reminders.refresh(context, after)
        Timetable.schedule(context)
    }
}
