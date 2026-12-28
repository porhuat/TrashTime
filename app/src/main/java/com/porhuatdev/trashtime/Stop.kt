package com.porhuatdev.trashtime

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

val TAIPEI_ZONE: ZoneId = ZoneId.of("Asia/Taipei")

fun now(): LocalDateTime = LocalDateTime.now(TAIPEI_ZONE)

enum class Waste { GARBAGE, RECYCLING, RECYCLING_FLAT, RECYCLING_SOLID, FOOD }

// One line of the timetable. start and end are minutes after midnight.
// garbage, recycling and food hold the weekdays as bits: bit 0 is Sunday, bit 6 is Saturday.
data class Stop(
    val city: String,
    val district: String,
    val line: String,
    val name: String,
    val village: String,
    val lat: Double,
    val lon: Double,
    val start: Int,
    val end: Int,
    val garbage: Int,
    val recycling: Int,
    val food: Int,
    val note: String,
    // The number plate, or two of them. Empty when the data does not say it.
    val car: String = "",
) {
    val id: String get() = "$city|$district|$line|$name|$start"
    val days: Int get() = garbage or recycling or food
    val isTaipei: Boolean get() = city == "T"

    // Some open data has no position, or a wrong one. Those stops are saved with 0, 0.
    val hasPlace: Boolean get() = lat != 0.0

    // The position was looked up from the address, and only the road was found.
    val isRough: Boolean get() = note == "~"

    fun wasteOn(date: LocalDate): List<Waste> {
        val bit = bitOf(date)
        return buildList {
            if (garbage and bit != 0) add(Waste.GARBAGE)
            if (food and bit != 0) add(Waste.FOOD)
            if (recycling and bit != 0) add(recyclingOn(date))
        }
    }

    // Taipei takes flat items (paper, clothes, bags) on Monday and Friday,
    // and solid items (bottles, cans, containers) on Tuesday, Thursday and Saturday.
    private fun recyclingOn(date: LocalDate): Waste = when {
        !isTaipei -> Waste.RECYCLING
        date.dayOfWeek.value == 1 || date.dayOfWeek.value == 5 -> Waste.RECYCLING_FLAT
        else -> Waste.RECYCLING_SOLID
    }

    fun toLine(): String = listOf(
        city, district, line, name, village, lat, lon, start, end, garbage, recycling, food, note, car
    ).joinToString("\t")

    companion object {
        fun fromLine(text: String): Stop? {
            val f = text.split('\t')
            if (f.size < 13) return null
            return Stop(
                f[0], f[1], f[2], f[3], f[4], f[5].toDouble(), f[6].toDouble(),
                f[7].toInt(), f[8].toInt(), f[9].toInt(), f[10].toInt(), f[11].toInt(), f[12],
                f.getOrElse(13) { "" }
            )
        }
    }
}

// java.time counts Monday as 1 and Sunday as 7.
fun bitOf(date: LocalDate): Int = 1 shl (date.dayOfWeek.value % 7)

fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

data class Pickup(val stop: Stop, val date: LocalDate) {
    val startAt: LocalDateTime get() = date.atStartOfDay().plusMinutes(stop.start.toLong())

    // Many stops have no end time. The truck counts as gone 5 minutes after it was due.
    val goneAt: LocalDateTime
        get() = date.atStartOfDay().plusMinutes(maxOf(stop.end, stop.start + 5).toLong())
}

// Works out dates only. It knows nothing about Android, so it is easy to test.
object Schedule {
    fun upcoming(
        stops: List<Stop>, after: LocalDateTime, skipped: Set<LocalDate>, days: Int = 14
    ): List<Pickup> = (0L..days).asSequence()
        .map { after.toLocalDate().plusDays(it) }
        .filter { it !in skipped }
        .flatMap { date -> stops.filter { it.days and bitOf(date) != 0 }.map { Pickup(it, date) } }
        .filter { it.goneAt > after }
        .sortedBy { it.startAt }
        .toList()

    // The next moment to remind, later than "after".
    fun nextReminder(
        stops: List<Stop>, lead: Int, after: LocalDateTime, skipped: Set<LocalDate>
    ): LocalDateTime? = upcoming(stops, after, skipped)
        .map { it.startAt.minusMinutes(lead.toLong()) }
        .filter { it > after }
        .minOrNull()

    // The pickups whose reminder belongs to this moment.
    fun dueAt(
        stops: List<Stop>, lead: Int, at: LocalDateTime, skipped: Set<LocalDate>
    ): List<Pickup> {
        val start = at.plusMinutes(lead.toLong())
        val date = start.toLocalDate()
        if (date in skipped) return emptyList()
        return stops.filter { it.days and bitOf(date) != 0 }
            .map { Pickup(it, date) }
            .filter { it.startAt == start }
    }
}
