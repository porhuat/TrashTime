package com.porhuatdev.trashtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val SOURCE = "https://raw.githubusercontent.com/porhuat/TrashTime/data"
private const val DAY = 24 * 60 * 60 * 1000L
private const val JOB = 1
private const val CHANNEL_CHANGES = "changes"

// The app brings a timetable for each city. Newer ones come from GitHub, where a job makes them every week.
object Timetable {
    private data class Version(val date: String, val rows: Int, val sha256: String)

    private fun prefs(context: Context) = context.getSharedPreferences("timetable", Context.MODE_PRIVATE)
    private fun file(context: Context, code: String) = File(File(context.filesDir, "stops"), "$code.tsv")

    private fun versions(text: String): Map<String, Version> {
        val stops = JSONObject(text).getJSONObject("stops")
        return stops.keys().asSequence().associateWith { code ->
            val v = stops.getJSONObject(code)
            Version(v.getString("date"), v.getInt("rows"), v.getString("sha256"))
        }
    }

    private fun builtIn(context: Context) =
        versions(context.assets.open("version.json").bufferedReader().use { it.readText() })

    // The one from the internet, unless the app itself has brought a newer one since.
    private fun current(context: Context, code: String): Version {
        val own = builtIn(context).getValue(code)
        val saved = prefs(context).getString(code, null)?.split(' ') ?: return own
        if (saved.size != 3 || saved[0] < own.date || !file(context, code).exists()) return own
        return Version(saved[0], saved[1].toInt(), saved[2])
    }

    fun open(context: Context, code: String): InputStream =
        if (current(context, code) == builtIn(context)[code]) context.assets.open("stops/$code.tsv")
        else file(context, code).inputStream()

    fun date(context: Context, code: String): String = current(context, code).date

    fun isDue(context: Context): Boolean =
        System.currentTimeMillis() - prefs(context).getLong("checked", 0) > DAY * 3 / 4

    // The newest version of the app on GitHub, if it is newer than this one.
    fun newerApp(context: Context): String? {
        val newest = prefs(context).getString("app", "").orEmpty()
        return if (Follow.isNewer(newest, appVersion(context))) newest else null
    }

    // Gets newer timetables of these cities. Uses the network, so call it from a background thread.
    // Gives the cities that changed. Throws an exception when there is no answer.
    @Synchronized
    fun check(context: Context, codes: Set<String>): Set<String> {
        val text = String(download("$SOURCE/version.json"))
        val online = versions(text)
        val changed = codes.filter { code ->
            val new = online[code] ?: return@filter false
            val old = current(context, code)
            new.sha256 != old.sha256 && new.date > old.date && fetch(context, code, new, old)
        }.toSet()
        prefs(context).edit()
            .putString("app", JSONObject(text).optString("app"))
            .putLong("checked", System.currentTimeMillis())
            .apply()
        return changed
    }

    private fun fetch(context: Context, code: String, new: Version, old: Version): Boolean {
        val bytes = download("$SOURCE/stops/$code.tsv")
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        // Half a file, or one with most stops missing, must never replace a good one.
        val rows = String(bytes).lineSequence().mapNotNull { runCatching { Stop.fromLine(it) }.getOrNull() }.count()
        if (hash != new.sha256 || rows != new.rows || rows < old.rows * 0.6) return false
        val target = file(context, code)
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        part.writeBytes(bytes)
        if (!part.renameTo(target)) return false
        prefs(context).edit().putString(code, "${new.date} ${new.rows} ${new.sha256}").apply()
        StopStore.forget(code)
        return true
    }

    private fun download(address: String): ByteArray {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    // Brings the saved stops up to date with the timetable, and tells the user what changed.
    @Synchronized
    fun follow(phone: Context) {
        val context = Language.apply(phone)
        SameText.load(context)
        val prefs = prefs(context)
        val found = StopStore.load(context).stops.groupBy { it.city }.flatMap { (code, saved) ->
            val now = current(context, code).sha256 + saved.map { it.id }.sorted().hashCode()
            if (prefs.getString("followed $code", null) == now) emptyList()
            else Follow.changes(saved, StopStore.city(context, code))
        }
        if (found.isNotEmpty()) {
            // Load again: the user can have changed something in the meantime.
            val settings = StopStore.load(context)
            val new = found.associate { it.before.id to it.now }
            StopStore.save(context, settings.copy(stops = settings.stops.map { new[it.id] ?: it }))
            val gone = prefs.getStringSet("gone", emptySet()).orEmpty()
            val news = found.filter { Follow.matters(it) && !(it.now == null && it.before.id in gone) }
            prefs.edit().putStringSet("gone", gone + found.filter { it.now == null }.map { it.before.id }).apply()
            if (news.isNotEmpty()) tell(context, news.map { describe(context, it) })
            Reminders.refresh(context)
            StopStore.changed.value++
        }
        val edit = prefs.edit()
        StopStore.load(context).stops.groupBy { it.city }.forEach { (code, saved) ->
            edit.putString("followed $code", current(context, code).sha256 + saved.map { it.id }.sorted().hashCode())
        }
        edit.apply()
    }

    private fun describe(context: Context, change: Change): String {
        val old = change.before
        val now = change.now ?: return context.getString(R.string.stop_gone, old.name)
        return if (now.start != old.start) {
            context.getString(R.string.stop_moved, old.name, clock(old.start), clock(now.start))
        } else {
            context.getString(R.string.stop_days, old.name, weekdaysText(context, now.garbage), weekdaysText(context, now.recycling))
        }
    }

    // News stays in the app until the user has read it, because notifications can be off.
    fun news(context: Context): List<String> =
        prefs(context).getString("news", "").orEmpty().lines().filter { it.isNotEmpty() }

    fun newsRead(context: Context) = prefs(context).edit().remove("news").apply()

    private fun tell(context: Context, lines: List<String>) {
        prefs(context).edit().putString("news", (news(context) + lines).joinToString("\n")).apply()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_CHANGES, context.getString(R.string.channel_changes), NotificationManager.IMPORTANCE_HIGH
            )
        )
        manager.notify(
            CHANNEL_CHANGES.hashCode(),
            Notification.Builder(context, CHANNEL_CHANGES)
                .setSmallIcon(R.drawable.ic_truck)
                .setContentTitle(context.getString(R.string.stops_changed))
                .setContentText(lines.first())
                .setStyle(Notification.BigTextStyle().bigText(lines.joinToString("\n")))
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build()
        )
    }

    // Once a day, also for people who only wait for the reminder and never open the app.
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB) != null) return
        val job = JobInfo.Builder(JOB, ComponentName(context, TimetableJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(DAY)
            .setPersisted(true)
        // The reminders are more important than this. A problem here must not close the app.
        runCatching { jobs.schedule(job.build()) }
    }
}

class TimetableJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            runCatching {
                if (Timetable.isDue(this)) {
                    Timetable.check(this, StopStore.load(this).stops.map { it.city }.toSet())
                }
                Timetable.follow(this)
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

fun appVersion(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
