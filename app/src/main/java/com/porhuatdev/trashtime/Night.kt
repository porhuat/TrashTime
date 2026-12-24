package com.porhuatdev.trashtime

import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

// Sunrise and sunset in Taipei, right to a few minutes.
object Night {
    fun isNight(time: LocalDateTime): Boolean {
        val latitude = 25.03 * PI / 180
        val day = time.dayOfYear
        val tilt = -23.44 * PI / 180 * cos(2 * PI / 365 * (day + 10))
        val half = acos(
            sin(-0.833 * PI / 180) / (cos(latitude) * cos(tilt)) - tan(latitude) * tan(tilt)
        ) * 720 / PI
        val b = 2 * PI * (day - 81) / 364
        val noon = 714 - (9.87 * sin(2 * b) - 7.53 * cos(b) - 1.5 * sin(b))
        val minute = time.hour * 60 + time.minute
        return minute < noon - half || minute > noon + half
    }
}
