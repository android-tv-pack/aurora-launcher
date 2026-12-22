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
import kotlin.random.Random

/**
 * The background: two pictures of the same view mixed by the time of day, with the weather's tone and the dark bands under
 * the text, all worked into one picture off the main thread, so that a frame costs one bitmap. And a dark, soft copy for the pages.
 */
class SceneView(c: Context) : View(c) {
    private class Look(val from: String, val to: String, val part: Int, val tone: Int) { fun same(o: Look?) = o != null && from == o.from && to == o.to && part == o.part && tone == o.tone }
    private val work = Executors.newSingleThreadExecutor(); private val main = Handler(Looper.getMainLooper())
    private var clear: Bitmap? = null; private var soft: Bitmap? = null; private var look: Look? = null
    private val p = Paint(Paint.FILTER_BITMAP_FLAG); private val r = Rect()
    var blurred = false; set(v) { if (field != v) { field = v; invalidate() } }

    fun show(mix: Sky.Mix, winter: Boolean, air: Air?) {
        val s = if (winter) "winter" else "summer"
        val tone = when (air) { Air.RAIN, Air.STORM -> 0x74263444; Air.GREY -> 0x402C3846; Air.MIST -> 0x2496A5B4; Air.SNOW -> 0x1A788AA0; else -> 0 }
        val l = Look("lake-$s-${mix.from}", "lake-$s-${mix.to}", (mix.part * 255).toInt(), tone); if (l.same(look)) return
        look = l
        work.execute {
            if (look !== l) return@execute
            try {
                val x = make(l, 1); Canvas(x).drawRect(0f, 0f, x.width.toFloat(), x.height.toFloat(), Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, x.height.toFloat(), intArrayOf(0x99061020.toInt(), 0x4D061020, 0x00061020, 0x4D040A14, 0xC7040A14.toInt()), floatArrayOf(0f, .30f, .50f, .70f, 1f), Shader.TileMode.CLAMP) })
                val hard = x.copy(Bitmap.Config.HARDWARE, false)?.also { x.recycle() } ?: x
                val y = make(l, 16); Canvas(y).drawColor(0x99060F1C.toInt()); repeat(3) { box(y, 5) }
                main.post { if (look === l) { clear = hard; soft = y; invalidate() } }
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
    override fun onDraw(g: Canvas) { val b = if (blurred) soft else clear; if (b != null) g.drawBitmap(b, null, r, p) else g.drawColor(0xFF0B1626.toInt()) }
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
