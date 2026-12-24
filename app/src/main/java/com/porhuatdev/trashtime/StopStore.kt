package com.porhuatdev.trashtime

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

data class Settings(val stops: List<Stop>, val remind: Boolean, val lead: Int, val skipped: Set<LocalDate>)

// The timetable has one file for each city, see Timetable.
// The choices are saved on this phone only.
object StopStore {
    private val cities = ConcurrentHashMap<String, List<Stop>>()

    // Goes up when something other than the screens changed the saved stops.
    val changed = mutableStateOf(0)

    fun forget(code: String) {
        cities.remove(code)
    }

    // Reads up to 36,000 lines, so call it from a background thread.
    fun city(context: Context, code: String): List<Stop> = cities.getOrPut(code) {
        Timetable.open(context, code).bufferedReader()
            .useLines { lines -> lines.mapNotNull(Stop::fromLine).toList() }
    }

    // The stops of all cities around this position.
    // A line of cities.tsv: code, south, west, north, east.
    fun around(context: Context, lat: Double, lon: Double): List<Stop> =
        context.assets.open("cities.tsv").bufferedReader().readLines()
            .map { it.split('\t') }
            .filter { f ->
                lat in f[1].toDouble() - 0.02..f[3].toDouble() + 0.02 &&
                    lon in f[2].toDouble() - 0.02..f[4].toDouble() + 0.02
            }
            .flatMap { city(context, it[0]) }

    private fun prefs(context: Context) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(context: Context): Settings {
        val prefs = prefs(context)
        val today = now().toLocalDate()
        return Settings(
            stops = (prefs.getString("stops", "") ?: "").lines().mapNotNull(Stop::fromLine),
            remind = prefs.getBoolean("remind", true),
            lead = prefs.getInt("lead", 10),
            // Dates in the past are no longer needed.
            skipped = (prefs.getStringSet("skipped", emptySet()) ?: emptySet())
                .map(LocalDate::parse).filter { it >= today }.toSet(),
        )
    }

    fun save(context: Context, settings: Settings) {
        prefs(context).edit()
            .putString("stops", settings.stops.joinToString("\n") { it.toLine() })
            .putBoolean("remind", settings.remind)
            .putInt("lead", settings.lead)
            .putStringSet("skipped", settings.skipped.map { it.toString() }.toSet())
            .apply()
    }
}
