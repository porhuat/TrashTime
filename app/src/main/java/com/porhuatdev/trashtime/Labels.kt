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

// The environment office of each city. The cleaning teams belong to it, or it knows their number.
val PHONES = mapOf(
    "T" to "02-2720-8889", "N" to "02-2953-2111", "K" to "02-2465-1115", "H" to "03-338-6021",
    "O" to "03-538-8406", "J" to "03-551-9345", "L" to "037-558-558", "B" to "04-2227-6011",
    "C" to "04-711-5655", "M" to "049-223-7530", "P" to "05-534-0414", "I" to "05-225-1775",
    "Q" to "05-362-0800", "D" to "06-268-6751", "E" to "07-735-1500", "V" to "08-735-1911",
    "Y" to "03-990-7755", "U" to "03-823-7575", "W" to "089-221-999", "X" to "06-922-1778",
    "G" to "082-336-823", "Z" to "0836-26520"
)

fun Group.label(): Int = when (material) {
    Material.PAPER -> R.string.mat_paper
    Material.PAPER_CONTAINER -> R.string.mat_paper_container
    Material.PLASTIC -> R.string.mat_plastic
    Material.BAG -> R.string.mat_bag
    Material.GLASS -> R.string.mat_glass
    Material.METAL -> R.string.mat_metal
    Material.FOAM -> R.string.mat_foam
    Material.CLOTHES -> R.string.mat_clothes
    Material.ELECTRIC -> R.string.mat_electric
    null -> when (bin) {
        Bin.GARBAGE -> R.string.garbage
        Bin.FOOD -> R.string.food
        Bin.CREW -> R.string.bin_crew
        Bin.NOT_ON_TRUCK -> R.string.bin_not_on_truck
        else -> R.string.recycling
    }
}

// How to hand in this group.
fun Group.how(): Int = when (material) {
    Material.PAPER -> R.string.how_paper
    Material.PAPER_CONTAINER -> R.string.how_paper_container
    Material.PLASTIC -> R.string.how_plastic
    Material.BAG -> R.string.how_bag
    Material.GLASS -> R.string.how_glass
    Material.METAL -> R.string.how_metal
    Material.FOAM -> R.string.how_foam
    Material.CLOTHES -> R.string.how_clothes
    Material.ELECTRIC -> R.string.how_electric
    null -> when (bin) {
        Bin.FOOD -> R.string.how_food
        Bin.CREW -> R.string.how_crew
        Bin.NOT_ON_TRUCK -> R.string.how_not_on_truck
        else -> R.string.how_garbage
    }
}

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
