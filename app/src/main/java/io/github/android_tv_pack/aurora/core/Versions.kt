package io.github.android_tv_pack.aurora.core

/** Which release to offer. Tags are "v0.2-beta", "v0.2-beta2", "v0.2", "v0.2.1". */
object Versions {
    /** [sha256] = what the file has to be, when GitHub says so */
    class Release(val tag: String, val pre: Boolean, val apk: String, val sha256: String = "", val news: String = "") { val name: String get() = tag.removePrefix("v").replace("-", " ") }

    /** numbers that compare in release order (a beta comes before its release); null when it is no version */
    fun of(s: String): List<Int>? {
        val g = Regex("^v?(\\d{1,6})\\.(\\d{1,6})(?:\\.(\\d{1,6}))?(-beta(\\d{0,6}))?$").find(s.trim())?.groupValues ?: return null
        return listOf(g[1].toInt(), g[2].toInt(), g[3].toIntOrNull() ?: 0, if (g[4].isEmpty()) 1 else 0, g[5].toIntOrNull() ?: 0)
    }
    fun newer(a: String, b: String): Boolean { val x = of(a) ?: return false; val y = of(b) ?: return false; for (i in x.indices) if (x[i] != y[i]) return x[i] > y[i]; return false }

    /** the newest one that is newer than [current]; betas only to a beta */
    fun pick(all: List<Release>, current: String): Release? {
        var best: Release? = null
        for (r in all) if (r.apk.isNotEmpty() && ("beta" in current || !r.pre && "beta" !in r.tag) && newer(r.tag, best?.tag ?: current)) best = r
        return best
    }

    /** release notes as plain lines */
    fun plain(s: String) = s.lines().map { it.replace(Regex("^\\s*(#+|[-*])\\s+"), "").replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1").replace("**", "").replace("`", "").trim() }.filter { it.isNotEmpty() }.joinToString("\n").let { if (it.length > 600) it.take(600).substringBeforeLast(' ') + " \u2026" else it }
}
