package com.porhuatdev.trashtime

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.location.Location
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream

private const val NEAR_HOME = 1500   // meters
private const val HOST = "appassets.androidplatform.net"

// A bin for old clothes. isRough: the position in the data was wrong, so it is only near.
data class ClothesBin(val address: String, val district: String, val owner: String, val isRough: Boolean) {
    companion object {
        fun fromLine(line: String): ClothesBin? {
            val f = line.split('\t')
            return if (f.size < 7) null else ClothesBin(f[0], f[1], f[2], f[6] == "~")
        }
    }
}

// streets is false when no way along the streets was found. Then meters is a straight line.
data class Walk(val meters: Int, val streets: Boolean)

// The 3D map is a web page in assets/map. This class talks to it.
@SuppressLint("SetJavaScriptEnabled")
class TruckMap(private val activity: Activity) {
    // The stop that was tapped on the map.
    var chosen by mutableStateOf<Stop?>(null)
        private set

    // The stop nearest to the user, or to the middle of the map.
    var nearest by mutableStateOf<Stop?>(null)
        private set

    // The cities that the map shows now.
    @Volatile
    var inView: Set<String> = emptySet()
        private set

    // How far it is on foot to the chosen stop. Null while the position is not known.
    var walk by mutableStateOf<Walk?>(null)
        private set

    // The map shows the bins for old clothes, and this is the chosen one.
    var clothesBin by mutableStateOf<ClothesBin?>(null)
        private set

    // While this is on, the map follows the user and turns with the phone.
    var guiding by mutableStateOf(false)
        private set

    // Positions that were looked up from an address, by stop.
    private var found by mutableStateOf(mapOf<String, Pair<Double, Double>>())

    // The app has just been opened. The first position decides where the map starts.
    private var isArriving = true

    val view = WebView(activity)
    private var ready = false
    // The last call of each kind. The page gets them again each time it loads.
    private val calls = linkedMapOf<String, String>()

    init {
        // Without this, Android gives the web page a height of 0 and the map is empty.
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.webViewClient = Client()
        view.addJavascriptInterface(Bridge(), "Android")
        view.loadUrl("https://$HOST/map/index.html")
    }

    fun set(chinese: Boolean, night: Boolean, stops: List<Stop>, top: Int, bottom: Int) = run(
        "App.set(" + JSONObject()
            .put("lang", if (chinese) "zh" else "en")
            .put("night", night)
            .put("saved", JSONArray(stops.map { it.id }))
            .put("top", top)
            .put("bottom", bottom) + ")"
    )

    fun choose(stop: Stop?, move: Boolean) {
        isArriving = false
        if (clothesBin != null) showClothesBins(false)
        chosen = stop
        run("App.choose(" + JSONObject.quote(stop?.id ?: "") + ")")
        if (stop != null && stop.hasPlace && move) run("App.go(${stop.lat}, ${stop.lon})")
    }

    // Reads the timetables again.
    fun reload() {
        if (chosen != null) choose(null, move = false)
        refresh()
    }

    // Loads the page again. The chosen stop stays chosen.
    fun refresh() {
        // The page remembers its own place. Do not jump back to an older one.
        calls.remove("App.go")
        calls.remove("App.showMe")
        view.reload()
    }

    fun here(lat: Double, lon: Double) {
        run("App.here($lat, $lon)")
        if (!isArriving) return
        isArriving = false
        val place = chosen?.let { position(it) }
        if (place != null) {
            val meters = FloatArray(1)
            Location.distanceBetween(lat, lon, place.first, place.second, meters)
            if (meters[0] < NEAR_HOME) return
        }
        // The user is somewhere else, so show the trucks there and not those at home.
        if (chosen != null) choose(null, move = false)
        run("App.go($lat, $lon)")
    }

    // Starts at the saved stop, until the position of the user is known.
    fun startAt(stop: Stop) {
        if (!isArriving) return
        choose(stop, move = true)
        isArriving = true
    }

    // The app was away for a while, and the user can be in another place now.
    fun comeBack() {
        refresh()
        if (!guiding && clothesBin == null) isArriving = true
    }

    // Moves the map to the user, and to the chosen stop too if it is near.
    fun showMe() = run("App.showMe()")

    // Shows the bins for old clothes and picks the nearest one, or hides them.
    fun showClothesBins(on: Boolean) {
        if (!on) {
            clothesBin = null
            guide(false)
        }
        run("App.bins($on)")
    }

    fun guide(on: Boolean) {
        guiding = on
        view.keepScreenOn = on
        run("App.guide($on)")
    }

    fun facing(degrees: Float) = run("App.facing($degrees)")

    fun position(stop: Stop): Pair<Double, Double>? =
        if (stop.hasPlace) Pair(stop.lat, stop.lon) else found[stop.id]

    fun live(city: String, trucks: List<LiveTruck>) = run(
        "App.live(" + JSONObject.quote(city) + "," +
            JSONArray(trucks.map { JSONArray(listOf(it.car, it.lat, it.lon)) }) + "," +
            System.currentTimeMillis() + ")"
    )

    // Puts a stop without a position on the map.
    fun place(stop: Stop, lat: Double, lon: Double) {
        found = found + Pair(stop.id, Pair(lat, lon))
        run("App.place(" + JSONObject.quote(stop.id) + ", $lat, $lon)")
        run("App.go($lat, $lon)")
    }

    private fun run(script: String) {
        calls[script.substringBefore('(')] = script
        if (ready) view.evaluateJavascript(script, null)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun pick(line: String) {
            activity.runOnUiThread {
                isArriving = false
                chosen = Stop.fromLine(line)
            }
        }

        @JavascriptInterface
        fun bin(line: String) {
            activity.runOnUiThread { clothesBin = ClothesBin.fromLine(line) }
        }

        // The user moved the map by hand, or closed the stop.
        @JavascriptInterface
        fun stopGuide() {
            activity.runOnUiThread { guide(false) }
        }

        // Android took the graphics memory while the app was away. The map cannot get all of it back.
        @JavascriptInterface
        fun lost() {
            activity.runOnUiThread { refresh() }
        }

        // The user moves the map by hand, so do not move it any more.
        @JavascriptInterface
        fun touched() {
            activity.runOnUiThread { isArriving = false }
        }

        @JavascriptInterface
        fun nearest(line: String) {
            activity.runOnUiThread { nearest = Stop.fromLine(line) }
        }

        @JavascriptInterface
        fun walk(meters: Int, streets: Boolean) {
            activity.runOnUiThread { walk = if (meters < 0) null else Walk(meters, streets) }
        }

        @JavascriptInterface
        fun cities(codes: String) {
            inView = codes.toSet().map { it.toString() }.toSet()
        }
    }

    private inner class Client : WebViewClient() {
        // Gives the page its own files. Everything else comes from the internet.
        override fun shouldInterceptRequest(
            view: WebView, request: WebResourceRequest
        ): WebResourceResponse? {
            if (request.url.host != HOST) return null
            val path = request.url.path.orEmpty().removePrefix("/")
            val type = when (path.substringAfterLast('.')) {
                "html" -> "text/html"
                "js" -> "text/javascript"
                "css" -> "text/css"
                else -> "text/plain"
            }
            return try {
                WebResourceResponse(type, "utf-8", open(path))
            } catch (e: IOException) {
                WebResourceResponse(type, "utf-8", 404, "Not Found", emptyMap(), null)
            }
        }

        // A timetable can be a newer one than the app has brought.
        private fun open(path: String): InputStream =
            if (path.startsWith("stops/")) Timetable.open(activity, path.substringAfter('/').substringBefore('.'))
            else activity.assets.open(path)

        // The links of the map makers open in the browser.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.url.host == HOST) return false
            runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
            return true
        }

        override fun onPageStarted(view: WebView, url: String, icon: android.graphics.Bitmap?) {
            ready = false
        }

        override fun onPageFinished(view: WebView, url: String) {
            ready = true
            calls.values.forEach { view.evaluateJavascript(it, null) }
        }
    }
}
