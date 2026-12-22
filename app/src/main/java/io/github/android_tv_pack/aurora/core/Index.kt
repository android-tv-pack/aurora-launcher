package io.github.android_tv_pack.aurora.core

/** The Index home: apps by name, in groups, on one page without scrolling. */
object Index {
    enum class Group(val words: String) { WATCH("Watch"), LIVE("Live"), LISTEN("Listen"), GAMES("Games"), FILES("Your files"), MORE("More"), INPUTS("Inputs"), TV("TV") }
    /** the groups an app can be in */
    val forApps = Group.values().filter { it < Group.INPUTS }

    private val known = mapOf(
        Group.WATCH to listOf("com.google.android.youtube.tv", "com.netflix.ninja", "com.amazon.amazonvideo.livingroom", "com.disney.disneyplus", "com.apple.atve.androidtv.appletv", "com.plexapp.android", "org.jellyfin.androidtv", "tv.emby.embyatv", "com.wbd.stream", "com.hulu.livingroomplus", "ru.kinopoisk.tv", "com.stremio.one"),
        Group.LIVE to listOf("io.github.android_tv_pack.aurus", "tv.twitch.android.app", "com.google.android.youtube.tvunplugged", "com.google.android.tv", "ar.tvplayer.tv", "com.ott_play"),
        Group.LISTEN to listOf("com.spotify.tv.android", "com.google.android.youtube.tvmusic", "deezer.android.tv", "com.aspiro.tidal", "tunein.player"),
        Group.FILES to listOf("org.videolan.vlc", "org.xbmc.kodi", "com.mxtech.videoplayer.pro", "com.mxtech.videoplayer.ad"))
    private val order = known.values.flatten()
    private val hints = listOf(
        Group.LIVE to listOf("iptv", "livetv", "live tv", "channels"), Group.LISTEN to listOf("music", "radio", "podcast"),
        Group.FILES to listOf("videoplayer", "video player", "mediaplayer", "media player", "filemanager", "file manager", "torr", "explorer"), Group.WATCH to listOf("kino", "cinema", "movie", "film", "video"))

    /** [category] = Android's ApplicationInfo.category; null = a part of the TV that is shown only when the user adds it */
    fun groupOf(id: String, name: String, category: Int, system: Boolean): Group? {
        known.entries.firstOrNull { id in it.value }?.let { return it.key }
        if (system) return null
        val t = "$id $name".lowercase()
        hints.firstOrNull { h -> h.second.any { it in t } }?.let { return it.first }
        return when (category) { 0 -> Group.GAMES; 1 -> Group.LISTEN; 2 -> Group.WATCH; else -> Group.MORE }
    }

    /** the well-known ones first, the others as they came (by name) */
    fun sorted(ids: List<String>) = ids.sortedBy { order.indexOf(it).let { i -> if (i < 0) order.size else i } }

    /** a group in a column; [first] = false when it goes on from the column before */
    data class Part(val group: Group, val first: Boolean, val ids: List<String>)
    /** [row] = height of a line; [left] = apps there was no room for */
    class Plan(val row: Int, val columns: List<List<Part>>, val left: Int)

    const val HEAD = 45; const val GAP = 26; const val HEIGHT = 556; const val COLUMNS = 4
    private val rows = listOf(72, 62, 56)
    fun height(c: List<Part>, row: Int) = c.sumOf { HEAD + it.ids.size * row } + (c.size - 1) * GAP

    /** The largest lines with which all fits. When nothing does, the longest group gives up its last app, but one of [chosen] only when no other is left. */
    fun plan(groups: List<Pair<Group, List<String>>>, chosen: Set<String> = emptySet()): Plan {
        var g = groups.filter { it.second.isNotEmpty() }; var left = 0
        for (r in rows) spread(g, r)?.let { return Plan(r, it, 0) }
        while (true) {
            val from = g.filter { it.first < Group.INPUTS }.ifEmpty { return Plan(rows.last(), listOf(g.map { Part(it.first, true, it.second) }), left) }
            val x = from.filter { q -> q.second.any { it !in chosen } }.ifEmpty { from }.maxByOrNull { it.second.size }!!
            val out = x.second.lastOrNull { it !in chosen } ?: x.second.last()
            g = g.map { if (it.first == x.first) it.first to it.second - out else it }.filter { it.second.isNotEmpty() }; left++
            spread(g, rows.last())?.let { return Plan(rows.last(), it, left) }
        }
    }

    private fun spread(g: List<Pair<Group, List<String>>>, row: Int): List<List<Part>>? {
        val most = (HEIGHT - HEAD) / row
        val p = g.flatMap { (n, ids) -> ids.chunked(if (ids.size <= most) most else maxOf((ids.size + ids.size / most) / (ids.size / most + if (ids.size % most > 0) 1 else 0), 1).coerceAtMost(most)).mapIndexed { i, c -> Part(n, i == 0, c) } }
        var best: List<List<Part>>? = null; var least = Long.MAX_VALUE
        fun go(at: Int, cols: List<List<Part>>, cost: Long) {
            if (cost >= least) return
            if (at == p.size) { best = cols; least = cost; return }
            if (cols.size == COLUMNS) return
            for (e in at + 1..p.size) { val c = p.subList(at, e); val h = height(c, row); if (h > HEIGHT) break; go(e, cols + listOf(c), cost + h.toLong() * h) }
        }
        go(0, emptyList(), 0); return best
    }
}
