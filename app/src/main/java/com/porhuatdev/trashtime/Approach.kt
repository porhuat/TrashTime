package com.porhuatdev.trashtime

import java.time.Duration
import java.time.LocalDateTime

// How near the truck is, worked out from the timetable alone.
// share is 0 an hour before the truck comes and 1 when it is there. dots are the stops before it, on the same scale.
data class Approach(val share: Float, val minutes: Int, val stopsLeft: Int, val dots: List<Float>) {
    companion object {
        const val WINDOW = 60   // minutes

        // earlier holds the times of the same truck on that day, up to the stop of the user.
        fun of(pickup: Pickup, earlier: List<Int>, now: LocalDateTime): Approach? {
            val start = pickup.stop.start
            val seconds = Duration.between(pickup.date.atStartOfDay(), now).seconds
            val minute = seconds / 60f
            if (minute < start - WINDOW || now >= pickup.goneAt) return null
            fun place(m: Float) = ((m - (start - WINDOW)) / WINDOW).coerceIn(0f, 1f)
            val before = earlier.filter { it < start }.distinct()
            return Approach(
                share = place(minute),
                minutes = (start - minute).coerceAtLeast(0f).let { kotlin.math.ceil(it).toInt() },
                stopsLeft = if (before.isEmpty()) 0 else before.count { it > minute } + 1,
                dots = before.filter { it > start - WINDOW }.map { place(it.toFloat()) }
            )
        }

        fun earlier(city: List<Stop>, pickup: Pickup): List<Int> {
            val mine = pickup.stop
            return city.filter {
                it.line == mine.line && it.district == mine.district && it.start <= mine.start &&
                    it.days and bitOf(pickup.date) != 0
            }.map { it.start }.sorted()
        }
    }
}
