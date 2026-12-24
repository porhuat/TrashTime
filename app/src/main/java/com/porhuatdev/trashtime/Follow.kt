package com.porhuatdev.trashtime

// What a new timetable does to a saved stop. now is null when the stop is no longer in it.
data class Change(val before: Stop, val now: Stop?)

// Works out only what changed. It knows nothing about Android, so it is easy to test.
object Follow {
    private const val MAX_MOVE = 180   // minutes. A bigger jump is another round of the truck.

    // Finds each saved stop again in the new timetable of its city.
    fun changes(saved: List<Stop>, fresh: List<Stop>): List<Change> {
        val byId = fresh.associateBy { it.id }
        val taken = saved.mapNotNull { if (it.id in byId) it.id else null }.toMutableSet()
        return saved.mapNotNull { stop ->
            val same = byId[stop.id]
            if (same != null) return@mapNotNull if (same == stop) null else Change(stop, same)
            val moved = fresh
                .filter {
                    it.id !in taken && it.district == stop.district &&
                        SameText.of(it.name) == SameText.of(stop.name) && distance(it, stop) <= MAX_MOVE
                }
                // A stop with the same name can be on many lines and days. Take the one most like it.
                .minByOrNull { distance(it, stop) + (if (it.line == stop.line) 0 else 60) + (if (it.days == stop.days) 0 else 30) }
            if (moved != null) taken += moved.id
            Change(stop, moved)
        }
    }

    // Only a new time, new days or a missing stop matter to the user. A new name of the line does not.
    fun matters(change: Change): Boolean {
        val now = change.now ?: return true
        val old = change.before
        return now.start != old.start || now.garbage != old.garbage || now.recycling != old.recycling || now.food != old.food
    }

    private fun distance(a: Stop, b: Stop): Int = kotlin.math.abs(a.start - b.start)

    // "1.10" is newer than "1.9".
    fun isNewer(version: String, than: String): Boolean {
        fun parts(text: String) = text.split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(version)
        val b = parts(than)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}
