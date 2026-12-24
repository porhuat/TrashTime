package com.porhuatdev.trashtime

import android.content.Context

// Makes 遊戲 and 游戲, 臺 and 台, and simplified and traditional letters the same for a search.
object SameText {
    private var pairs: Map<Char, Char> = emptyMap()

    fun load(context: Context) {
        if (pairs.isEmpty()) {
            read(context.assets.open("same.txt").bufferedReader().use { it.readText() })
        }
    }

    // The first line has the letters, the second line has what each one becomes.
    fun read(text: String) {
        val (from, to) = text.lines()
        pairs = from.zip(to).toMap()
    }

    fun of(text: String): String = buildString(text.length) {
        for (letter in text) append(pairs[letter] ?: letter.lowercaseChar())
    }
}
