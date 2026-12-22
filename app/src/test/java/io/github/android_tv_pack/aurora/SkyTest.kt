package io.github.android_tv_pack.aurora

import io.github.android_tv_pack.aurora.core.*
import org.junit.Assert.*
import org.junit.Test

class SkyTest {
    private fun near(want: Int, got: Int?) = assertTrue("$want / $got", got != null && kotlin.math.abs(want - got) <= 3)

    @Test fun sunOfKnownPlaces() {
        Sky.day(41.72, 44.78, 356, 240).let { near(8 * 60 + 25, it.up); near(17 * 60 + 33, it.down) }   // Tbilisi, 22 December
        Sky.day(51.51, -0.13, 172, 60).let { near(4 * 60 + 43, it.up); near(21 * 60 + 21, it.down) }     // London, 21 June
        Sky.day(-33.87, 151.21, 355, 660).let { near(5 * 60 + 41, it.up); near(20 * 60 + 5, it.down) }   // Sydney, 21 December
    }

    @Test fun placesWithoutSunriseHaveOneLight() {
        val n = Sky.day(69.65, 18.96, 356, 60); assertNull(n.up); assertEquals("night", Sky.mix(n, 720).from)
        val d = Sky.day(69.65, 18.96, 172, 120); assertNull(d.up); assertEquals("day", Sky.mix(d, 0).from)
    }

    @Test fun theDayGoesThroughItsLights() {
        val d = Sky.Day(505, 1053, true)
        assertEquals(Sky.Mix("night", "night", 0f), Sky.mix(d, 60)); assertEquals("dawn", Sky.mix(d, 505).from)
        assertEquals("day", Sky.mix(d, 780).from); assertEquals("dusk", Sky.mix(d, 1060).from); assertEquals("night", Sky.mix(d, 1400).from)
    }

    /** the light never jumps, on days of any length and in any time zone, also when the sun sets after midnight */
    @Test fun theLightNeverJumps() {
        val all = listOf("night", "dawn", "day", "dusk")
        fun w(m: Sky.Mix) = all.map { n -> (if (m.from == n) 1 - m.part else 0f) + (if (m.to == n) m.part else 0f) }
        for (d in listOf(Sky.Day(505, 1053, true), Sky.Day(240, 1290, true), Sky.Day(150, 20, true), Sky.Day(600, 840, true), Sky.Day(330, 1110, true)))
            for (m in 0 until 1440) {
                val a = w(Sky.mix(d, m)); val b = w(Sky.mix(d, (m + 1) % 1440)); val most = a.zip(b).maxOf { kotlin.math.abs(it.first - it.second) }
                assertTrue("${d.up}-${d.down} at $m: $most ${Sky.mix(d, m)}", most < .06f)
            }
    }

    @Test fun lightWhileTheSunIsUp() { val d = Sky.Day(505, 1053, true); assertFalse(Sky.light(d, 504)); assertTrue(Sky.light(d, 505)); assertFalse(Sky.light(d, 1053)); assertTrue(Sky.light(Sky.Day(150, 20, true), 10)); assertFalse(Sky.light(Sky.Day(null, null, false), 720)) }

    @Test fun winterWhereThereIsOne() { assertTrue(Sky.winter(41.7, 12)); assertFalse(Sky.winter(41.7, 3)); assertFalse(Sky.winter(25.2, 1)); assertTrue(Sky.winter(-45.0, 7)); assertFalse(Sky.winter(-45.0, 1)) }

    @Test fun weatherCodes() { assertEquals(Air.CLEAR, Air.of(0)); assertEquals(Air.MIST, Air.of(45)); assertEquals(Air.RAIN, Air.of(61)); assertEquals(Air.SNOW, Air.of(86)); assertEquals(Air.STORM, Air.of(95)) }

    @Test fun theRow() {
        assertEquals(Row.MOST, Row.first((1..20).map { "a.b$it" }).size)
        assertEquals(listOf("com.google.android.youtube.tv", "org.videolan.vlc", "a.b"), Row.first(listOf("a.b", "com.android.vending", "org.videolan.vlc", "com.google.android.youtube.tv")))
        assertEquals(listOf("b", "a", "c"), Row.move(listOf("a", "b", "c"), "a", 1)); assertEquals(listOf("a", "b"), Row.move(listOf("a", "b"), "a", -1)); assertEquals(listOf("a"), Row.move(listOf("a"), "x", 1))
    }
}
