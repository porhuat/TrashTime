package com.porhuatdev.trashtime

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

fun Waste.label(context: Context): String = context.getString(
    when (this) {
        Waste.GARBAGE -> R.string.garbage
        Waste.RECYCLING -> R.string.recycling
        Waste.RECYCLING_FLAT -> R.string.recycling_flat
        Waste.RECYCLING_SOLID -> R.string.recycling_solid
        Waste.FOOD -> R.string.food
    }
)

val CITIES = listOf(
    "T" to R.string.taipei, "N" to R.string.new_taipei,
    "K" to R.string.keelung, "H" to R.string.taoyuan,
    "O" to R.string.hsinchu_city, "J" to R.string.hsinchu_county,
    "L" to R.string.miaoli, "B" to R.string.taichung,
    "C" to R.string.changhua, "M" to R.string.nantou,
    "P" to R.string.yunlin, "I" to R.string.chiayi_city,
    "Q" to R.string.chiayi_county, "D" to R.string.tainan,
    "E" to R.string.kaohsiung, "V" to R.string.pingtung,
    "Y" to R.string.yilan, "U" to R.string.hualien,
    "W" to R.string.taitung, "X" to R.string.penghu,
    "G" to R.string.kinmen, "Z" to R.string.lienchiang
)

// Says what is not certain about a stop.
fun missingText(context: Context, stop: Stop): String? {
    val parts = buildList {
        // Only the file of Yilan leaves this open.
        if (stop.city == "Y" && stop.recycling == 0) add(R.string.no_recycling_data)
        if (!stop.hasPlace) add(R.string.no_place) else if (stop.isRough) add(R.string.rough_place)
    }
    return if (parts.isEmpty()) null else parts.joinToString("\n") { context.getString(it) }
}

fun wasteText(context: Context, stop: Stop, date: LocalDate): String =
    stop.wasteOn(date).joinToString(" · ") { it.label(context) }

private fun locale(context: Context): Locale = context.resources.configuration.locales[0]

fun dayText(context: Context, date: LocalDate): String {
    val today = now().toLocalDate()
    return when (date) {
        today -> context.getString(R.string.today)
        today.plusDays(1) -> context.getString(R.string.tomorrow)
        else -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale(context)) +
            " ${date.monthValue}/${date.dayOfMonth}"
    }
}

// For example "Mon Thu". Starts on Monday.
fun weekdaysText(context: Context, days: Int): String = DayOfWeek.entries
    .filter { days and (1 shl (it.value % 7)) != 0 }
    .joinToString(" ") { it.getDisplayName(TextStyle.SHORT, locale(context)) }
