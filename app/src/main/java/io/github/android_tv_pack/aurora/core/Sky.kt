package io.github.android_tv_pack.aurora.core

import kotlin.math.*

/** The sun of a place, and which pictures of a scene show it: no Android here, so that all of it is tested. */
object Sky {
    /** minutes after local midnight; [up] / [down] null = the sun does not rise or set that day ([high] tells which) */
    class Day(val up: Int?, val down: Int?, val high: Boolean)

    fun day(lat: Double, lon: Double, dayOfYear: Int, offsetMinutes: Int): Day {
        val g = 2 * PI / 365 * (dayOfYear - 1)
        val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val dec = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val la = Math.toRadians(lat)
        val c = (cos(Math.toRadians(90.833)) - sin(la) * sin(dec)) / (cos(la) * cos(dec))
        val noon = 720 - 4 * lon - eq + offsetMinutes
        if (c > 1) return Day(null, null, false)
        if (c < -1) return Day(null, null, true)
        val h = Math.toDegrees(acos(c)) * 4
        fun m(v: Double) = ((v.roundToInt() % 1440) + 1440) % 1440
        return Day(m(noon - h), m(noon + h), true)
    }

    fun light(d: Day, minute: Int) = if (d.up == null || d.down == null) d.high else (minute - d.up + 1440) % 1440 < (d.down - d.up + 1440) % 1440

    /** picture [from] with picture [to] laid over it, [part] of the way (0..1) */
    data class Mix(val from: String, val to: String, val part: Float)

    fun mix(d: Day, minute: Int): Mix {
        if (d.up == null || d.down == null) return if (d.high) Mix("day", "day", 0f) else Mix("night", "night", 0f)
        val length = (d.down - d.up + 1440) % 1440
        // a short day has short passages, so that they never overlap
        val inner = min(110, length / 2 - 1).coerceAtLeast(2); val edge = min(20, inner / 2)
        // and so has a short night
        val half = (1440 - length) / 2; val before = min(95, half).coerceAtLeast(2); val after = min(105, half).coerceAtLeast(2)
        val dawn = min(20, before / 3); val dusk = min(25, after / 3)
        val t = (minute - d.up + 1440 + 720) % 1440 - 720   // minutes since sunrise, -720..719
        val s = (minute - d.down + 1440 + 720) % 1440 - 720 // minutes since sunset
        fun p(v: Int, a: Int, b: Int) = ((v - a).toFloat() / (b - a)).coerceIn(0f, 1f)
        if (t in -before until inner && (t < 0 || (minute - d.up + 1440) % 1440 <= length / 2)) return when {
            t < -dawn -> Mix("night", "dawn", p(t, -before, -dawn))
            t < edge -> Mix("dawn", "dawn", 0f)
            else -> Mix("dawn", "day", p(t, edge, inner))
        }
        if (s in -inner until after) return when {
            s < -edge -> Mix("day", "dusk", p(s, -inner, -edge))
            s < dusk -> Mix("dusk", "dusk", 0f)
            else -> Mix("dusk", "night", p(s, dusk, after))
        }
        val light = (minute - d.up + 1440) % 1440 < length
        return if (light) Mix("day", "day", 0f) else Mix("night", "night", 0f)
    }

    /** the winter pictures in the winter months of places that have a winter */
    fun winter(lat: Double, month: Int) = if (lat >= 40) month == 12 || month <= 2 else if (lat <= -40) month in 6..8 else false
}

/** what Open-Meteo's weather codes (WMO 4677) mean for the picture and in words */
enum class Air(val words: String) {
    CLEAR("clear"), CLOUDS("partly cloudy"), GREY("cloudy"), MIST("fog"), RAIN("rain"), SNOW("snow"), STORM("thunderstorm");

    companion object {
        fun of(code: Int): Air = when (code) {
            0, 1 -> CLEAR
            2 -> CLOUDS
            3 -> GREY
            45, 48 -> MIST
            in 51..67, in 80..82 -> RAIN
            in 71..77, 85, 86 -> SNOW
            in 95..99 -> STORM
            else -> CLOUDS
        }
    }
}

/** The apps in the row: the user's own choice, or on a first start the ones most people open. */
object Row {
    const val MOST = 7
    private val known = listOf("com.google.android.youtube.tv", "com.netflix.ninja", "com.amazon.amazonvideo.livingroom", "com.disney.disneyplus", "com.apple.atve.androidtv.appletv", "com.plexapp.android", "com.spotify.tv.android", "org.jellyfin.androidtv", "org.xbmc.kodi", "io.github.android_tv_pack.aurus", "org.videolan.vlc", "tv.twitch.android.app", "com.google.android.youtube.tvmusic")

    fun first(installed: List<String>): List<String> {
        val a = known.filter { it in installed }
        return (a + installed.filter { it !in a && !it.startsWith("com.android.") }).take(MOST)
    }

    fun move(l: List<String>, id: String, by: Int): List<String> {
        val i = l.indexOf(id); val j = i + by
        if (i < 0 || j !in l.indices) return l
        return l.toMutableList().also { it.removeAt(i); it.add(j, id) }
    }
}
