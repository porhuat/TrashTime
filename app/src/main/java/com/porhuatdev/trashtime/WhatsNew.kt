package com.porhuatdev.trashtime

import android.content.Context

// One version of the app, and what it brought.
data class Release(val version: String, val date: String, val added: List<String>, val fixed: List<String>)

// Reads assets/changes.txt. A version starts with "#", new things with "+" and repairs with "!".
// Each of those lines has Chinese and English, with "|" between them.
object WhatsNew {
    fun load(context: Context): List<Release> = parse(
        context.assets.open("changes.txt").bufferedReader().use { it.readText() }, Language.isChinese(context)
    )

    fun parse(text: String, chinese: Boolean): List<Release> {
        val list = mutableListOf<Release>()
        for (line in text.lines().filter { it.length > 2 }) {
            val f = line.drop(1).split('|').map { it.trim() }
            val said = if (chinese) f[0] else f[1]
            when (line[0]) {
                '#' -> list += Release(f[0], f[1], emptyList(), emptyList())
                '+' -> list[list.lastIndex] = list.last().let { it.copy(added = it.added + said) }
                '!' -> list[list.lastIndex] = list.last().let { it.copy(fixed = it.fixed + said) }
            }
        }
        return list
    }

    // True once after an update. Someone who has just installed the app has nothing to compare it with.
    fun isUnread(context: Context): Boolean {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val now = appVersion(context)
        val seen = prefs.getString("seen", null)
        val before = prefs.contains("stops")
        prefs.edit().putString("seen", now).apply()
        return seen != now && (seen != null || before)
    }
}
