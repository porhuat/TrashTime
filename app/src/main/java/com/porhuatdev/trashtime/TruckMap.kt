package com.porhuatdev.trashtime

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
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

private const val HOST = "appassets.androidplatform.net"

// The 3D map is a web page in assets/map. This class talks to it.
@SuppressLint("SetJavaScriptEnabled")
class TruckMap(private val activity: Activity) {
    // The stop that was tapped on the map.
    var chosen by mutableStateOf<Stop?>(null)
        private set

    // The cities that the map shows now.
    @Volatile
    var inView: Set<String> = emptySet()
        private set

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
        chosen = stop
        run("App.choose(" + JSONObject.quote(stop?.id ?: "") + ")")
        if (stop != null && stop.hasPlace && move) run("App.go(${stop.lat}, ${stop.lon})")
    }

    fun here(lat: Double, lon: Double) = run("App.here($lat, $lon)")

    fun live(city: String, trucks: List<LiveTruck>) = run(
        "App.live(" + JSONObject.quote(city) + "," +
            JSONArray(trucks.map { JSONArray(listOf(it.car, it.lat, it.lon)) }) + ")"
    )

    // Puts a stop without a position on the map.
    fun place(stop: Stop, lat: Double, lon: Double) {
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
            activity.runOnUiThread { chosen = Stop.fromLine(line) }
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
                WebResourceResponse(type, "utf-8", activity.assets.open(path))
            } catch (e: IOException) {
                WebResourceResponse(type, "utf-8", 404, "Not Found", emptyMap(), null)
            }
        }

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
