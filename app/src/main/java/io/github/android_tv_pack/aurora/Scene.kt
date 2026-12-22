package io.github.android_tv_pack.aurora

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import io.github.android_tv_pack.aurora.core.Air
import io.github.android_tv_pack.aurora.core.Sky
import java.util.concurrent.Executors
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The background: two pictures of the same view mixed by the time of day, with the weather's tone and the dark bands under
 * the text, all worked into one picture off the main thread, so that a frame costs one bitmap. And a dark, soft copy for the pages.
 * It is alive: the view drifts slowly, the water ripples, mist passes the shore, and at night the stars twinkle.
 */
class SceneView(c: Context) : View(c) {
    private class Look(val from: String, val to: String, val part: Int, val tone: Int) { fun same(o: Look?) = o != null && from == o.from && to == o.to && part == o.part && tone == o.tone }
    private val work = Executors.newSingleThreadExecutor(); private val main = Handler(Looper.getMainLooper())
    private var clear: Bitmap? = null; private var soft: Bitmap? = null; private var look: Look? = null
    private val p = Paint(Paint.FILTER_BITMAP_FLAG); private val r = Rect()
    var blurred = false; set(v) { if (field != v) { field = v; pace() } }
    /** on screen, and moving wanted */
    var alive = false; set(v) { if (field != v) { field = v; pace() } }

    private var water: Bitmap? = null; private var stars = FloatArray(0); private var night = 0f
    private val mesh = FloatArray((COLS + 1) * (ROWS + 1) * 2); private val q = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG); private val to = RectF()
    private var time = 0f; private var last = 0L; private var odd = false; private var going = false
    private val puff: Bitmap by lazy { glow(256, 64, 0xB8DCE6F0.toInt()) }; 
    /** a star: a small hard point in a faint halo */
    private val spark: Bitmap by lazy { Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).drawCircle(16f, 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(16f, 16f, 16f, intArrayOf(-1, -1, 0x38DCE8FF, 0x0ADCE8FF, 0x00DCE8FF), floatArrayOf(0f, .16f, .30f, .6f, 1f), Shader.TileMode.CLAMP) }) } }
    private fun glow(w: Int, h: Int, c: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        Canvas(b).run { scale(1f, h / w.toFloat()); drawCircle(w / 2f, w / 2f, w / 2f, Paint().apply { shader = RadialGradient(w / 2f, w / 2f, w / 2f, c, c and 0xFFFFFF, Shader.TileMode.CLAMP) }) } }
    /** every second frame: slow movement needs no more, and the TV's chip has time left */
    private val beat = object : android.view.Choreographer.FrameCallback { override fun doFrame(t: Long) {
        if (!going) return
        android.view.Choreographer.getInstance().postFrameCallback(this); odd = !odd; if (odd) return
        time += ((t - last) / 1e9f).coerceIn(0f, .1f); last = t; if (time > 36000) time = 0f; invalidate()
    } }
    private fun pace() {
        val g = alive && !blurred; invalidate(); if (g == going) return
        going = g; val c = android.view.Choreographer.getInstance(); if (g) { last = System.nanoTime(); c.postFrameCallback(beat) } else c.removeFrameCallback(beat)
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); alive = false }

    fun show(mix: Sky.Mix, winter: Boolean, air: Air?) {
        val s = if (winter) "winter" else "summer"
        val tone = when (air) { Air.RAIN, Air.STORM -> 0x74263444; Air.GREY -> 0x402C3846; Air.MIST -> 0x2496A5B4; Air.SNOW -> 0x1A788AA0; else -> 0 }
        val l = Look("lake-$s-${mix.from}", "lake-$s-${mix.to}", (mix.part * 255).toInt(), tone); if (l.same(look)) return
        look = l
        work.execute {
            if (look !== l) return@execute
            try {
                val x = make(l, 1); Canvas(x).drawRect(0f, 0f, x.width.toFloat(), x.height.toFloat(), Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, x.height.toFloat(), intArrayOf(0x99061020.toInt(), 0x4D061020, 0x00061020, 0x4D040A14, 0xC7040A14.toInt()), floatArrayOf(0f, .30f, .50f, .70f, 1f), Shader.TileMode.CLAMP) })
                val dark = (if (l.from.endsWith("night")) 1 - l.part / 255f else 0f) + (if (l.to.endsWith("night")) l.part / 255f else 0f)
                val st = if (dark > .3f) starsOf(x) else FloatArray(0)
                val top = (x.height * SHORE).toInt(); val cut = Bitmap.createBitmap(x, 0, top, x.width, x.height - top); val wet = cut.copy(Bitmap.Config.HARDWARE, false)?.also { cut.recycle() } ?: cut
                val hard = x.copy(Bitmap.Config.HARDWARE, false)?.also { x.recycle() } ?: x
                val y = make(l, 16); Canvas(y).drawColor(0x99060F1C.toInt()); repeat(3) { box(y, 5) }
                main.post { if (look === l) { clear = hard; water = wet; stars = st; night = dark; soft = y; invalidate() } }
            } catch (e: Throwable) { Log.w("Aurora", "scene ${l.from}: ${e.javaClass.simpleName}"); main.post { if (look === l) look = null } }
        }
    }

    private fun make(l: Look, less: Int): Bitmap {
        fun read(n: String, own: Boolean) = context.assets.open("scenes/$n.jpg").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = less; inMutable = own }) }!!
        val x = read(l.from, true); val g = Canvas(x)
        if (l.to != l.from && l.part > 0) read(l.to, false).let { g.drawBitmap(it, 0f, 0f, Paint().apply { alpha = l.part }); it.recycle() }
        if (l.tone != 0) g.drawColor(l.tone)
        return x
    }

    private fun box(b: Bitmap, r: Int) {
        val w = b.width; val h = b.height; val s = IntArray(w * h); val d = IntArray(w * h); b.getPixels(s, 0, w, 0, 0, w, h)
        fun pass(from: IntArray, to: IntArray, n: Int, lines: Int, step: Int, line: Int) { for (l in 0 until lines) for (i in 0 until n) {
            var x = 0; var y = 0; var z = 0
            for (k in -r..r) { val v = from[l * line + (i + k).coerceIn(0, n - 1) * step]; x += v shr 16 and 255; y += v shr 8 and 255; z += v and 255 }
            val c = 2 * r + 1; to[l * line + i * step] = (255 shl 24) or (x / c shl 16) or (y / c shl 8) or z / c } }
        pass(s, d, w, h, 1, w); pass(d, s, h, w, w, 1); b.setPixels(s, 0, w, 0, 0, w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = r.set(0, 0, w, h)
    /** the stars that are in the picture: x, y (of 1), brightness; above the mountains only */
    private fun starsOf(b: Bitmap): FloatArray {
        val w = b.width; val h = b.height / 4; val p = IntArray(w * h); b.getPixels(p, 0, w, 0, 0, w, h); val out = ArrayList<FloatArray>()
        fun l(i: Int) = (p[i] shr 16 and 255) + (p[i] shr 8 and 255) + (p[i] and 255)
        for (y in 6 until h - 6 step 6) for (x in 6 until w - 6 step 6) {
            var m = 0; var at = 0; for (dy in 0 until 6) for (dx in 0 until 6) { val i = (y + dy) * w + x + dx; if (l(i) > m) { m = l(i); at = i } }
            val round = (l((y - 6) * w + x) + l((y + 6) * w + x) + l(y * w + x - 6) + l(y * w + x + 6)) / 4
            if (m - round > 55) out.add(floatArrayOf((at % w) / w.toFloat(), (at / w) / b.height.toFloat(), ((m - round) / 260f).coerceIn(.35f, 1f)))
        }
        return out.sortedByDescending { it[2] }.take(70).flatMap { it.toList() }.toFloatArray()
    }

    override fun onDraw(g: Canvas) {
        val b = if (blurred) soft else clear
        if (b == null) { g.drawColor(0xFF0B1626.toInt()); return }
        if (blurred || !alive) { g.drawBitmap(b, null, r, p); return }
        val w = width.toFloat(); val h = height.toFloat(); val t = time
        g.save(); val z = 1.045f + .015f * sin(t * .045f); g.scale(z, z, w / 2, h * .6f); g.translate(w * .018f * sin(t * .07f), 0f)
        g.drawBitmap(b, null, r, p)
        water?.let { ripple(w, h, t); g.drawBitmapMesh(it, COLS, ROWS, mesh, 0, null, 0, p) }
        // mist along the far shore: two banks, at their own pace
        q.colorFilter = null; val thin = if (night > .5f) 58 else 96
        for (i in 0..2) { var x = ((i * .62f + t * .011f) % 1.86f - .52f) * w; q.alpha = thin; to.set(x, h * .50f, x + w * .60f, h * .635f); g.drawBitmap(puff, null, to, q)
            x = ((i * .62f + 1.86f - t * .007f % 1.86f) % 1.86f - .6f) * w; q.alpha = thin * 3 / 4; to.set(x, h * .555f, x + w * .72f, h * .655f); g.drawBitmap(puff, null, to, q) }
        var i = 0
        while (i < stars.size) {
            val f = sin(t * (.7f + (i % 7) * .23f) + i * 1.7f); if (f > 0) { val s = w / 1920 * (4f + 5 * stars[i + 2]) * (.8f + .2f * f); q.alpha = (235 * f * night * stars[i + 2]).toInt(); val x = stars[i] * w; val y = stars[i + 1] * h; to.set(x - s, y - s, x + s, y + s); g.drawBitmap(spark, null, to, q) }
            i += 3
        }
        // a shooting star now and then
        val u = t % 47f - 20f
        if (night > .8f && u in 0f..0.9f) { val k = u / .9f; val n = (t / 47f).toInt(); val x = w * (.45f + (n * 37 % 40) / 100f - .17f * k); val y = h * (.05f + (n * 23 % 9) / 100f + .10f * k)
            q.color = -1; q.strokeCap = Paint.Cap.ROUND
            for (j in 0..7) { q.alpha = (200 * sin(k * 3.1416f) * (1 - j / 8f)).toInt(); q.strokeWidth = w / 1920 * (3f - j * .3f); g.drawLine(x + w * .006f * j, y - h * .0063f * j, x + w * .006f * (j + 1), y - h * .0063f * (j + 1), q) } }
        g.restore()
    }

    /** small far waves, larger near ones; still at the shore, so that the island stands firm */
    private fun ripple(w: Float, h: Float, t: Float) {
        val top = h * SHORE; val k = w / 1920; var n = 0
        for (j in 0..ROWS) {
            val v = j / ROWS.toFloat(); val e = ((v - .10f) / .5f).coerceIn(0f, 1f); val a = e * e * (3 - 2 * e); val deep = 34 * sqrt(v)
            for (i in 0..COLS) {
                val x = i / COLS.toFloat()
                val s = sin(deep * 2.1f - t * 1.5f + x * 5f); val c = sin(deep * 3.7f - t * 2.1f - x * 8f)
                mesh[n++] = x * w + k * a * (6.5f * s + 3.5f * c); mesh[n++] = top + v * (h - top) + k * a * 3.2f * c
            }
        }
    }

    private companion object { const val COLS = 14; const val ROWS = 54; const val SHORE = .6f }
}

/** Rain, snow or drifting mist over the scene. Draws nothing, and costs nothing, in other weather or behind a page. */
class WeatherView(c: Context) : View(c) {
    private class Drop(var x: Float, var y: Float, val z: Float, val p: Float)
    private var kind: Air? = null; private var drops: List<Drop> = emptyList(); private var last = 0L; private var moved = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val to = RectF()
    private var puff: Bitmap? = null; private var flake: Bitmap? = null
    var running = false; set(v) { if (field != v) { field = v; last = 0; invalidate() } }

    fun show(a: Air?) {
        val k = when (a) { Air.STORM, Air.RAIN -> Air.RAIN; Air.SNOW -> Air.SNOW; Air.MIST -> Air.MIST; else -> null }
        if (k == kind) return
        kind = k; val q = Random(5)
        drops = when (k) { Air.RAIN -> 120; Air.SNOW -> 110; else -> 0 }.let { n -> List(n) { Drop(q.nextFloat() * 1340, q.nextFloat() * 720, .35f + q.nextFloat() * .65f, q.nextFloat() * 6) } }
        fun soft(w: Int, h: Int, c: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
            Canvas(b).run { scale(1f, h / w.toFloat()); drawCircle(w / 2f, w / 2f, w / 2f, Paint().apply { shader = RadialGradient(w / 2f, w / 2f, w / 2f, c, c and 0xFFFFFF, Shader.TileMode.CLAMP) }) } }
        puff = if (k == Air.MIST) soft(256, 64, 0xB8E2E8F0.toInt()) else null; flake = if (k == Air.SNOW) soft(16, 16, -1) else null
        last = 0; invalidate()
    }

    override fun onDraw(g: Canvas) {
        val k = kind ?: return; if (!running) return
        val t = System.nanoTime(); val d = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.05f); last = t
        g.save(); g.scale(width / 1280f, height / 720f)
        when (k) {
            Air.RAIN -> for (q in drops) { q.y += 900 * q.z * d; q.x -= 90 * q.z * d; p.color = ((.36f * q.z * 255).toInt() shl 24) or 0xD7E4F2; p.strokeWidth = 1.4f * q.z; g.drawLine(q.x, q.y, q.x - 2.6f * q.z, q.y + 26 * q.z, p); wrap(q) }
            Air.SNOW -> for (q in drops) { q.y += 52 * q.z * d; q.x += kotlin.math.sin(t / 1.6e9 + q.p).toFloat() * 14 * d; p.color = -1; p.alpha = (230 * q.z).toInt(); val s = 4.4f * q.z; to.set(q.x - s, q.y - s, q.x + s, q.y + s); g.drawBitmap(flake!!, null, to, p); wrap(q) }
            else -> { moved = (moved + d * 9) % 2280f; p.color = -1; p.alpha = 210
                for (i in -3..2) { var x = i * 760 + moved % 760; to.set(x, 350f, x + 860, 520f); g.drawBitmap(puff!!, null, to, p); x = (i + 1) * 760 - (moved * .7f) % 760; to.set(x, 392f, x + 1000, 520f); g.drawBitmap(puff!!, null, to, p) } }
        }
        g.restore(); postInvalidateOnAnimation()
    }
    private fun wrap(q: Drop) { if (q.y > 730) { q.y = -24f; q.x = Random.nextFloat() * 1340 } }
}
