package com.porhuatdev.trashtime

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime

// Where something goes. The letter is the one used in assets/items.tsv.
enum class Bin(val letter: String) {
    GARBAGE("G"), FLAT("F"), SOLID("S"), FOOD("K"), CREW("C"), NOT_ON_TRUCK("X")
}

// Recycling has to be handed in apart by material.
enum class Material(val letter: String) {
    PAPER("P"), PAPER_CONTAINER("C"), PLASTIC("L"), BAG("B"), GLASS("G"),
    METAL("M"), FOAM("S"), CLOTHES("T"), ELECTRIC("E")
}

// A heading in the list: a material for recycling, or else the bin itself.
data class Group(val bin: Bin, val material: Material?)

// Something people throw out. exceptions holds the cities that do it differently.
data class Item(
    val bin: Bin,
    val chinese: String,
    val english: String,
    val chineseTip: String,
    val englishTip: String,
    val otherWords: List<String>,
    val exceptions: Map<String, Bin>,
    // Only for a kind of thing, such as "Paper": how the names of such things often end.
    val endings: List<String>,
    val material: Material?
) {
    val isKind: Boolean get() = endings.isNotEmpty()

    fun binIn(city: String?): Bin = exceptions[city] ?: bin

    // Flat and solid matter only for the day. The heading is the material.
    fun groupIn(city: String?): Group =
        if (material != null) Group(Bin.SOLID, material) else Group(binIn(city), null)

    companion object {
        fun fromLine(line: String): Item? {
            val f = line.split('\t')
            if (f.size < 9) return null
            return Item(
                binOf(f[0]) ?: return null, f[1], f[2], f[3], f[4],
                f[5].split(' ').filter { it.isNotEmpty() },
                f[6].split(',').filter { it.length == 3 }
                    .associate { it.take(1) to (binOf(it.takeLast(1)) ?: Bin.GARBAGE) },
                f[7].split(' ').filter { it.isNotEmpty() },
                Material.entries.firstOrNull { it.letter == f[8] }
            )
        }

        private fun binOf(letter: String): Bin? = Bin.entries.firstOrNull { it.letter == letter }
    }
}

object Items {
    fun load(context: Context): List<Item> {
        SameText.load(context)
        return context.assets.open("items.tsv").bufferedReader().useLines { lines ->
            lines.mapNotNull { Item.fromLine(it) }.toList()
        }
    }

    // Names come first, other words for the same thing after that.
    fun search(items: List<Item>, text: String): List<Item> {
        val query = SameText.of(text.trim())
        val things = items.filter { !it.isKind }
        if (query.isEmpty()) return things
        val ranked = things.map { it to rank(it, query) }.filter { it.second < NO_MATCH }
        val good = ranked.filter { it.second < WEAK }
        return good.ifEmpty { ranked }
            .sortedBy { it.second }
            .map { it.first }
    }

    // All groups that have something in them, in the order of the screen.
    fun groups(items: List<Item>, city: String?): List<Pair<Group, List<Item>>> {
        val order = Material.entries.map { Group(Bin.SOLID, it) } +
            listOf(Bin.FOOD, Bin.GARBAGE, Bin.CREW, Bin.NOT_ON_TRUCK).map { Group(it, null) }
        val byGroup = items.filter { !it.isKind }.groupBy { it.groupIn(city) }
        return order.mapNotNull { group -> byGroup[group]?.let { group to it } }
    }

    // For a thing that is not in the list: what it is made of. The best guess comes first.
    fun kinds(items: List<Item>, text: String): List<Item> {
        val query = SameText.of(text.trim())
        return items.filter { it.isKind }.sortedBy { kind -> if (kind.endings.any { query.endsWith(SameText.of(it)) }) 0 else 1 }
    }

    private const val WEAK = 8
    private const val NO_MATCH = 9

    private fun rank(item: Item, query: String): Int {
        val names = listOf(SameText.of(item.chinese), SameText.of(item.english))
        val words = item.otherWords.map { SameText.of(it) }
        return when {
            query in names || query in words -> 0
            names.any { it.startsWith(query) } -> 1
            names.any { query in it } -> 2
            words.any { query in it } -> 3
            // "喝完的奶茶杯" should still find "奶茶杯".
            (names[0].split('、') + words).any { it.length > 1 && it in query } -> 4
            // "藥物" has "藥" in it. Good only when nothing fits better.
            words.any { it in query } -> WEAK
            else -> NO_MATCH
        }
    }

    // The next time that one of these stops takes it.
    fun nextDay(bin: Bin, stops: List<Stop>, time: LocalDateTime, skipped: Set<LocalDate>): Pickup? =
        Schedule.upcoming(stops, time, skipped).firstOrNull { takes(bin, it.stop.wasteOn(it.date)) }

    private fun takes(bin: Bin, waste: List<Waste>): Boolean = when (bin) {
        Bin.GARBAGE -> Waste.GARBAGE in waste
        Bin.FOOD -> Waste.FOOD in waste
        Bin.FLAT -> Waste.RECYCLING in waste || Waste.RECYCLING_FLAT in waste
        Bin.SOLID -> Waste.RECYCLING in waste || Waste.RECYCLING_SOLID in waste
        Bin.CREW -> waste.any { it != Waste.GARBAGE && it != Waste.FOOD }
        Bin.NOT_ON_TRUCK -> false
    }
}
