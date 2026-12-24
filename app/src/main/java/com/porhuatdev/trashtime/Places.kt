package com.porhuatdev.trashtime

import android.content.Context
import android.location.Geocoder
import java.util.Locale

// Looks up the position of a stop from its address, for stops whose data has no position.
// The phone does this itself. Each answer is kept, so an address is asked only once.
object Places {
    // Uses the network, so call it from a background thread.
    fun find(context: Context, stop: Stop): Pair<Double, Double>? {
        val prefs = context.getSharedPreferences("places", Context.MODE_PRIVATE)
        prefs.getString(stop.id, null)?.split(',')?.let { return it[0].toDouble() to it[1].toDouble() }
        if (!Geocoder.isPresent()) return null
        val address = CITY_NAMES.getValue(stop.city) + stop.district + stop.name
        @Suppress("DEPRECATION")
        val found = runCatching {
            Geocoder(context, Locale.TAIWAN).getFromLocationName(address, 1)?.firstOrNull()
        }.getOrNull() ?: return null
        prefs.edit().putString(stop.id, "${found.latitude},${found.longitude}").apply()
        return found.latitude to found.longitude
    }

    // Addresses are in Chinese, also when the app is in English.
    private val CITY_NAMES = mapOf(
        "T" to "臺北市", "N" to "新北市", "K" to "基隆市", "H" to "桃園市",
        "O" to "新竹市", "J" to "新竹縣", "L" to "苗栗縣", "B" to "臺中市",
        "C" to "彰化縣", "M" to "南投縣", "P" to "雲林縣", "I" to "嘉義市",
        "Q" to "嘉義縣", "D" to "臺南市", "E" to "高雄市", "V" to "屏東縣",
        "Y" to "宜蘭縣", "U" to "花蓮縣", "W" to "臺東縣", "X" to "澎湖縣",
        "G" to "金門縣", "Z" to "連江縣"
    )
}
