package io.github.android_tv_pack.aurora

import io.github.android_tv_pack.aurora.core.Versions
import org.junit.Assert.*
import org.junit.Test

class VersionsTest {
    private fun r(t: String, apk: String = "x") = Versions.Release(t, "beta" in t, apk)
    @Test fun order() {
        for ((a, b) in listOf("v0.2-beta" to "0.1-beta", "v0.1" to "0.1-beta", "v0.1-beta2" to "0.1-beta", "v0.10" to "0.9", "v1.0" to "0.99", "v0.1.1" to "0.1")) { assertTrue("$a $b", Versions.newer(a, b)); assertFalse("$b $a", Versions.newer(b, a)) }
        assertFalse(Versions.newer("v0.1-beta", "0.1-beta")); assertFalse(Versions.newer("nightly", "0.1")); assertFalse(Versions.newer("v99999999999.1", "0.1"))
    }
    @Test fun offered() {
        val l = listOf(r("v0.1"), r("v0.3-beta"), r("v0.2"), r("v0.4-beta", ""))
        assertEquals("v0.3-beta", Versions.pick(l, "0.1-beta")?.tag); assertEquals("v0.2", Versions.pick(l, "0.1")?.tag); assertNull(Versions.pick(l, "0.2")); assertNull(Versions.pick(emptyList(), "0.1-beta")); assertEquals("0.3 beta", r("v0.3-beta").name)
    }
    @Test fun notes() { assertEquals("New\nA thing here\nLink", Versions.plain("## New\n\n- A **thing** here\n* [Link](https://x.y)")); assertTrue(Versions.plain("word ".repeat(400)).length <= 602) }
}
