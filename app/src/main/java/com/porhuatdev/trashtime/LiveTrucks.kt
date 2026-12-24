package com.porhuatdev.trashtime

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime

data class LiveTruck(val car: String, val lat: Double, val lon: Double)

// Where the trucks are now. Only these cities publish it.
object LiveTrucks {
    private val addresses = mapOf(
        "N" to "https://data.ntpc.gov.tw/api/datasets/28ab4122-60e1-4065-98e5-abccb69aaca6/json?page=0&size=5000",
        "B" to "https://newdatacenter.taichung.gov.tw/api/v1/no-auth/resource.download?rid=c923ad20-2ec6-43b9-b3ab-54527e99f7bc",
        "D" to "https://soa.tainan.gov.tw/Api/Service/Get/2c8a70d5-06f2-4353-9e92-c40d33bcd969",
        "E" to "https://openapi.kcg.gov.tw/Api/Service/Get/aaf4ce4b-4ca8-43de-bfaf-6dc97e89cac0",
    )
    val cities: Set<String> get() = addresses.keys

    // Uses the network, so call it from a background thread.
    fun load(city: String): List<LiveTruck> {
        val connection = URL(addresses.getValue(city)).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/json")
        try {
            return parse(connection.inputStream.bufferedReader().readText(), now())
        } finally {
            connection.disconnect()
        }
    }

    // Each city uses its own names for the same things.
    fun parse(text: String, now: LocalDateTime): List<LiveTruck> {
        val list = if (text.trimStart().startsWith("[")) JSONArray(text)
        else JSONObject(text).getJSONArray("data")
        return (0 until list.length()).mapNotNull { i ->
            val item = list.getJSONObject(i)
            val lat = number(item, "latitude", "Y", "y") ?: return@mapNotNull null
            val lon = number(item, "longitude", "X", "x") ?: return@mapNotNull null
            if (lat !in 21.8..26.5 || lon !in 118.0..122.2) return@mapNotNull null
            val time = readTime(item.optString("time")) ?: return@mapNotNull null
            // A truck that has said nothing for 15 minutes is not shown.
            if (time < now.minusMinutes(15)) return@mapNotNull null
            LiveTruck(item.optString("car"), lat, lon)
        }.distinctBy { it.car }
    }

    private fun number(item: JSONObject, vararg names: String): Double? =
        names.firstNotNullOfOrNull { item.optString(it).trim().toDoubleOrNull() }

    // Reads "2026/12/5 20:58:01" and "20261205T205439".
    fun readTime(text: String): LocalDateTime? {
        var n = Regex("\\d+").findAll(text).map { it.value }.toList()
        if (n.size >= 2 && n[0].length == 8) {
            n = listOf(n[0].take(4), n[0].substring(4, 6), n[0].drop(6)) + n[1].chunked(2)
        }
        if (n.size < 5) return null
        val t = n.take(5).map { it.toInt() }
        return runCatching { LocalDateTime.of(t[0], t[1], t[2], t[3], t[4]) }.getOrNull()
    }
}
