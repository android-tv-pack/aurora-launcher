package io.github.android_tv_pack.aurora

import android.content.Context
import java.util.Locale
import java.util.TimeZone

class Prefs(private val c: Context) {
    private val p = c.getSharedPreferences("aurora", Context.MODE_PRIVATE)
    var row: List<String>?
        get() = p.getString("row", null)?.split("\n")?.filter { it.isNotEmpty() }
        set(v) = p.edit().putString("row", v?.joinToString("\n")).apply()
    var hidden: Set<String>
        get() = p.getString("hidden", "")!!.split("\n").filter { it.isNotEmpty() }.toSet()
        set(v) = p.edit().putString("hidden", v.joinToString("\n")).apply()
    /** the home style: Index (apps by name) or Glance (the view) */
    var index: Boolean get() = p.getBoolean("index", false); set(v) = p.edit().putBoolean("index", v).apply()
    /** 0 = light by day and dark at night, 1 = light, 2 = dark */
    var paper: Int get() = p.getInt("paper", 0); set(v) = p.edit().putInt("paper", v).apply()
    /** the user's own groups in Index: app to group; "-" = not in Index */
    var groups: Map<String, String>
        get() = p.getString("groups", "")!!.split("\n").mapNotNull { l -> l.split("\t").takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        set(v) = p.edit().putString("groups", v.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
    var middleClock: Boolean get() = p.getBoolean("middleClock", false); set(v) = p.edit().putBoolean("middleClock", v).apply()
    /** app icons in one colour, drawn from the app's own icon */
    var mono: Boolean get() = p.getBoolean("mono", false); set(v) = p.edit().putBoolean("mono", v).apply()
    var moving: Boolean get() = p.getBoolean("moving", true); set(v) = p.edit().putBoolean("moving", v).apply()
    var weather: Boolean get() = p.getBoolean("weather", true); set(v) = p.edit().putBoolean("weather", v).apply()
    /** 0 = by the calendar and the weather, 1 = always, 2 = never */
    var winter: Int get() = p.getInt("winter", 0); set(v) = p.edit().putInt("winter", v).apply()
    /** many TVs outside the US are set to US English: the time zone has to agree */
    var fahrenheit: Boolean
        get() = p.getBoolean("fahrenheit", Locale.getDefault().country == "US" && TimeZone.getDefault().id.let { it.startsWith("America/") || it.startsWith("US/") || it == "Pacific/Honolulu" })
        set(v) = p.edit().putBoolean("fahrenheit", v).apply()

    var updateAsked: Long get() = p.getLong("updateAsked", 0); set(v) = p.edit().putLong("updateAsked", v).apply()
    /** when Android was given an update: after it, Aurora opens again. Written at once, as the update ends this process. */
    var updating: Long get() = p.getLong("updating", 0); set(v) { p.edit().putLong("updating", v).commit() }

    /** the start of the TV (counted by Android) after which Aurora has opened by itself */
    var boot: Int get() = p.getInt("boot", -1); set(v) = p.edit().putInt("boot", v).apply()

    class Place(val name: String, val lat: Double, val lon: Double, val own: Boolean)
    private var zone: Pair<String, Place>? = null
    /** the city the user chose; else the main city of the time zone, so that nothing has to be asked or looked up */
    var place: Place
        get() {
            val n = p.getString("city", null)
            if (n != null) return Place(n, p.getString("lat", "0")!!.toDouble(), p.getString("lon", "0")!!.toDouble(), true)
            val id = TimeZone.getDefault().id
            zone?.let { if (it.first == id) return it.second }
            val l = try { c.assets.open("zones.tsv").bufferedReader().useLines { s -> s.map { it.split("\t") }.firstOrNull { it[0] == id } } } catch (_: Exception) { null }
            val name = id.substringAfterLast('/').replace('_', ' ')
            val r = if (l != null) Place(name, l[1].toDouble(), l[2].toDouble(), false) else Place(name, 40.0, TimeZone.getDefault().rawOffset / 240000.0, false)
            zone = id to r; return r
        }
        set(v) = p.edit().putString("city", v.name).putString("lat", v.lat.toString()).putString("lon", v.lon.toString()).apply()
    fun forgetPlace() = p.edit().remove("city").remove("lat").remove("lon").apply()
}
