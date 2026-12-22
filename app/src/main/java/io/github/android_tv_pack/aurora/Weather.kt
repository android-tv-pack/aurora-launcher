package io.github.android_tv_pack.aurora

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.github.android_tv_pack.aurora.core.Air
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** The weather now, from Open-Meteo (no account, no key). Only the coordinates of the city are sent, rounded to about a kilometre. */
class Weather(private val prefs: Prefs, private val changed: () -> Unit) {
    class Now(val celsius: Double, val air: Air, val snowLies: Boolean, val at: Long, val lat: Double, val lon: Double)
    private var last: Now? = null
    private var tried = 0L
    private var busy = false
    private val main = Handler(Looper.getMainLooper())

    /** null when there is none, it is switched off, of another city, or older than three hours */
    val now: Now? get() = last?.takeIf { prefs.weather && SystemClock.elapsedRealtime() - it.at < 3 * 3600_000L && prefs.place.let { p -> p.lat == it.lat && p.lon == it.lon } }

    fun words(n: Now) = (if (prefs.fahrenheit) n.celsius * 9 / 5 + 32 else n.celsius).roundToInt().let { "${if (it < 0) "\u2212" else ""}${kotlin.math.abs(it)}\u00b0 ${n.air.words}" }

    /** asks again after half an hour; after a failure, two minutes */
    fun refresh(force: Boolean = false) {
        if (!prefs.weather || busy) return
        val t = SystemClock.elapsedRealtime(); val p = prefs.place; val n = now
        if (!force && (if (n != null) t - n.at < 30 * 60_000L else tried > 0 && t - tried < 120_000L)) return
        busy = true; tried = t
        thread(name = "weather") {
            val r = try {
                val j = JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude=${"%.2f".format(Locale.US, p.lat)}&longitude=${"%.2f".format(Locale.US, p.lon)}&current=temperature_2m,weather_code,snow_depth")).getJSONObject("current")
                Now(j.getDouble("temperature_2m"), Air.of(j.getInt("weather_code")), j.optDouble("snow_depth", 0.0).let { !it.isNaN() && it > .02 }, SystemClock.elapsedRealtime(), p.lat, p.lon)
            } catch (e: Exception) { Log.w("Aurora", "weather: ${e.javaClass.simpleName}"); null }
            main.post { busy = false; if (r != null) { last = r; changed() } }
        }
    }

    companion object {
        fun get(u: String): String {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 12_000; c.readTimeout = 12_000; c.setRequestProperty("User-Agent", "Aurora/${BuildConfig.VERSION_NAME}")
            try { return c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
        }
        /** null = could not be asked */
        fun cities(q: String): List<Pair<String, Prefs.Place>>? = try {
            val a = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=6&language=${Locale.getDefault().language}&name=${URLEncoder.encode(q, "UTF-8")}")).optJSONArray("results")
            (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { o -> listOf(o.optString("admin1"), o.optString("country")).filter { it.isNotEmpty() && it != o.getString("name") }.joinToString(", ") to Prefs.Place(o.getString("name"), o.getDouble("latitude"), o.getDouble("longitude"), true) }
        } catch (e: Exception) { null }
    }
}
