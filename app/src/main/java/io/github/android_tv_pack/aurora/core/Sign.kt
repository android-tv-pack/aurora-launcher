package io.github.android_tv_pack.aurora.core

import kotlin.math.sqrt

/** Finds the sign (the logo) in an app's coloured icon, as how much of each pixel belongs to it: 0..255. */
object Sign {
    private fun r(c: Int) = c shr 16 and 255
    private fun g(c: Int) = c shr 8 and 255
    private fun b(c: Int) = c and 255
    private fun far(x: Int, y: Int): Float { val p = (r(x) - r(y)).toFloat(); val q = (g(x) - g(y)).toFloat(); val s = (b(x) - b(y)).toFloat(); return sqrt(p * p + q * q + s * s) }

    /** [p] = ARGB pixels of a square picture, [s] wide */
    fun of(p: IntArray, s: Int): IntArray? {
        val solid = p.filter { it ushr 24 > 200 }; if (solid.size < p.size / 100) return null
        val most = solid.groupingBy { (r(it) shr 5 shl 6) or (g(it) shr 5 shl 3) or (b(it) shr 5) }.eachCount().maxByOrNull { it.value }!!.key
        val same = solid.filter { ((r(it) shr 5 shl 6) or (g(it) shr 5 shl 3) or (b(it) shr 5)) == most }
        val c = (same.sumOf { r(it) } / same.size shl 16) or (same.sumOf { g(it) } / same.size shl 8) or same.sumOf { b(it) } / same.size
        val hi = maxOf(r(c), g(c), b(c)); val lo = minOf(r(c), g(c), b(c)); val vivid = hi > 110 && hi - lo > hi * 2 / 5
        // a plate fills the picture: the sign is what differs from it. A plate with see-through corners in a strong colour is the sign itself.
        val full = solid.size > p.size * 93 / 100; val plate = full || solid.size > p.size / 2 && !vivid
        val out = if (plate) {
            val top = solid.map { far(it, c) }.sorted()[solid.size * 98 / 100]; if (top < 45) return null
            IntArray(p.size) { val k = ((far(p[it], c) - top * .15f) / (top * .45f)).coerceIn(0f, 1f); (k * (p[it] ushr 24)).toInt() }
        } else IntArray(p.size) { val k = 1 - ((far(p[it], c) - 110) / 110).coerceIn(0f, 1f); (k * (p[it] ushr 24)).toInt() }
        val n = out.count { it > 128 }; val e = bounds(out, s) ?: return null
        // too little, or nothing but a block: no sign to recognise an app by
        return if (n < p.size / 200 || n > (e[2] - e[0] + 1) * (e[3] - e[1] + 1) * 93 / 100) null else out
    }

    /** left, top, right, bottom of what is there */
    fun bounds(a: IntArray, s: Int): IntArray? {
        var l = s; var t = s; var r = -1; var b = -1
        for (y in 0 until s) for (x in 0 until s) if (a[y * s + x] > 60) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        return if (r < 0) null else intArrayOf(l, t, r, b)
    }
}
