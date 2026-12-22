package io.github.android_tv_pack.aurora

import io.github.android_tv_pack.aurora.core.Sign
import org.junit.Assert.*
import org.junit.Test

class SignTest {
    private val white = -1; private val red = 0xFFFF0000.toInt(); private val green = 0xFF1ED760.toInt(); private val black = 0xFF000000.toInt()
    private fun draw(f: (Int, Int) -> Int) = IntArray(100 * 100) { f(it % 100, it / 100) }
    private fun disc(x: Int, y: Int, r: Int) = (x - 50) * (x - 50) + (y - 50) * (y - 50) < r * r

    @Test fun aSignOnAPlate() { // red box with a white middle, on white: the middle is open
        val a = Sign.of(draw { x, y -> if (x in 20..79 && y in 30..69 && !disc(x, y, 8)) red else white }, 100)!!
        assertEquals(0, a[0]); assertEquals(255, a[50 * 100 + 25]); assertEquals(0, a[50 * 100 + 50]); assertArrayEquals(intArrayOf(20, 30, 79, 69), Sign.bounds(a, 100))
    }
    @Test fun aColouredDiscIsTheSign() {
        val a = Sign.of(draw { x, y -> if (!disc(x, y, 48)) 0 else if (y in 45..50 && x in 30..70) black else green }, 100)!!
        assertEquals(0, a[0]); assertEquals(255, a[20 * 100 + 50]); assertEquals(0, a[47 * 100 + 50])
    }
    @Test fun aWhiteSignOnNothing() { val a = Sign.of(draw { x, y -> if (disc(x, y, 20)) white else 0 }, 100)!!; assertEquals(255, a[50 * 100 + 50]); assertEquals(0, a[5]) }
    @Test fun aPlainBlockIsNoSign() = assertNull(Sign.of(draw { x, y -> if (x in 25..74 && y in 25..74) red else white }, 100))
    @Test fun oneColourHasNoSign() { assertNull(Sign.of(draw { _, _ -> green }, 100)); assertNull(Sign.of(draw { _, _ -> 0 }, 100)) }
}
