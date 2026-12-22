package io.github.android_tv_pack.aurora

import io.github.android_tv_pack.aurora.core.Index
import io.github.android_tv_pack.aurora.core.Index.Group.*
import org.junit.Assert.*
import org.junit.Test

class IndexTest {
    private fun n(p: String, k: Int) = (1..k).map { "$p$it" }
    private val tv = TV to listOf("all", "settings")

    @Test fun groupsOfApps() {
        assertEquals(WATCH, Index.groupOf("com.netflix.ninja", "Netflix", -1, true)); assertNull(Index.groupOf("com.maker.gallery", "Gallery", 3, true))
        assertEquals(LIVE, Index.groupOf("a.b", "My IPTV", 2, false)); assertEquals(LISTEN, Index.groupOf("a.b", "Tunes", 1, false)); assertEquals(GAMES, Index.groupOf("a.b", "Chess", 0, false)); assertEquals(MORE, Index.groupOf("a.b", "Notes", -1, false))
    }
    @Test fun theDesign() { // as drawn: large lines, a column each for Watch, and for the TV
        val p = Index.plan(listOf(WATCH to n("w", 6), LISTEN to n("l", 2), FILES to n("f", 2), LIVE to n("t", 1), INPUTS to n("i", 2), tv))
        assertEquals(72, p.row); assertEquals(0, p.left); assertEquals(4, p.columns.size); assertEquals(listOf(WATCH), p.columns[0].map { it.group })
    }
    @Test fun aLongGroupGoesOn() {
        val p = Index.plan(listOf(WATCH to n("w", 12), LISTEN to n("l", 2), tv)); assertEquals(0, p.left)
        val c = p.columns.flatten().filter { it.group == WATCH }; assertEquals(n("w", 12), c.flatMap { it.ids }); assertEquals(listOf(true) + List(c.size - 1) { false }, c.map { it.first })
    }
    /** whatever is installed: everything stays inside the page, in order, nothing twice, and the TV's own lines are always there */
    @Test fun alwaysFits() {
        for (a in 0..30 step 3) for (b in 0..12 step 2) for (c in 0..14 step 7) for (i in 0..4 step 2) {
            val g = listOf(WATCH to n("w", a), LIVE to n("t", b), LISTEN to n("l", b / 2), FILES to n("f", c / 2), MORE to n("m", c), INPUTS to n("i", i), tv); val p = Index.plan(g); val all = p.columns.flatten().flatMap { it.ids }; val of = "$a $b $c $i"
            assertTrue(of, p.columns.size <= 4 && p.columns.all { it.isNotEmpty() && Index.height(it, p.row) <= Index.HEIGHT })
            assertEquals(of, g.sumOf { it.second.size }, all.size + p.left); assertEquals(of, all.size, all.toSet().size); assertTrue(of, all.containsAll(n("i", i) + tv.second)); assertEquals(of, g.flatMap { it.second }.filter { it in all }, all)
        }
    }
    @Test fun theUsersOwnChoiceStays() { val p = Index.plan(listOf(WATCH to n("w", 40), tv), setOf("w40")); assertTrue(p.left > 0); assertTrue("w40" in p.columns.flatten().flatMap { it.ids }) }
}
