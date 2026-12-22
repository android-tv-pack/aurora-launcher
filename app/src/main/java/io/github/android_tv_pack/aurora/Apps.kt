package io.github.android_tv_pack.aurora

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import io.github.android_tv_pack.aurora.core.Sign
import java.text.Collator
import java.util.concurrent.Executors

class App(val id: String, val name: String, val activity: ComponentName, val system: Boolean, val category: Int)
class Input(val id: String, val name: String)

/** What can be opened here, and its pictures (made off the main thread, at the size they are shown). */
class Apps(private val c: Context) {
    private val pm = c.packageManager
    private val work = Executors.newSingleThreadExecutor()
    private val art = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(24 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.allocationByteCount / 1024 }
    @Volatile var all: List<App> = emptyList(); private set
    @Volatile var inputs: List<Input> = emptyList(); private set

    fun load(done: () -> Unit) = work.execute {
        val seen = LinkedHashMap<String, App>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) for (r in try { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0) } catch (_: Exception) { emptyList() }) {
            val a = r.activityInfo; if (a.packageName == c.packageName || a.packageName in seen || !a.enabled || !a.exported) continue
            val f = a.applicationInfo.flags
            // of the phone-style entries only those the user installed: a TV's own parts are not meant to be opened
            if (cat == Intent.CATEGORY_LAUNCHER && f and ApplicationInfo.FLAG_SYSTEM != 0) continue
            seen[a.packageName] = App(a.packageName, a.applicationInfo.loadLabel(pm).toString().trim().ifEmpty { a.packageName }, ComponentName(a.packageName, a.name), f and ApplicationInfo.FLAG_SYSTEM != 0, a.applicationInfo.category)
        }
        val order = Collator.getInstance(); val l = seen.values.sortedWith { a, b -> order.compare(a.name, b.name) }
        val i = try {
            (c.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager)?.tvInputList.orEmpty().filter { it.isPassthroughInput && it.type != TvInputInfo.TYPE_TUNER && !it.isHidden(c) && it.parentId == null }
                .map { Input(it.id, (it.loadCustomLabel(c) ?: it.loadLabel(c)).toString()) }.sortedBy { it.name }
        } catch (_: Exception) { emptyList() }
        main.post { all = l; inputs = i; done() }
    }

    fun forget(id: String) { for (k in cache.snapshot().keys) if (k.startsWith("$id|")) cache.remove(k) }

    fun open(a: App) = start(Intent(Intent.ACTION_MAIN).addCategory(if (pm.getLeanbackLaunchIntentForPackage(a.id) != null) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER).setComponent(a.activity).addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    fun open(i: Input) = start(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(i.id)))
    /** a page of the TV's settings: without clearing, Android brings back whatever page was left open there */
    fun page(i: Intent) = start(i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
    fun start(i: Intent): Boolean = try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }

    /** [round]: the icon as a disc; else the TV banner filling w x h, or the icon in the middle of its own colour */
    fun picture(a: App, w: Int, h: Int, round: Boolean, corner: Float = 0f, to: (Bitmap) -> Unit) {
        val k = "${a.id}|$w|$h|$round"; cache.get(k)?.let { to(it); return }
        art.execute {
            val b = try { if (round) disc(a, w) else cut(banner(a, w, h), corner) } catch (_: Throwable) { null } ?: return@execute
            main.post { cache.put(k, b); to(b) }
        }
    }

    /** the app's sign in white on nothing, [box] of w x h large; to be put on any ground. Null when the icon has no clear sign. */
    fun sign(a: App, w: Int, h: Int, box: Float, to: (Bitmap?) -> Unit) {
        val k = "${a.id}|sign|$w|$h"; cache.get(k)?.let { to(it); return }
        art.execute {
            val b = try { sign(a)?.let { g ->
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { o ->
                    // wide signs may be wider, tall and square ones keep the same height
                    val q = minOf(h * box / g.height, minOf(h * box * 1.3f, w * .8f) / g.width); val x = g.width * q / 2; val y = g.height * q / 2
                    Canvas(o).drawBitmap(g, null, RectF(w / 2f - x, h / 2f - y, w / 2f + x, h / 2f + y), Paint(Paint.FILTER_BITMAP_FLAG))
                } } } catch (_: Throwable) { null }
            main.post { if (b != null) cache.put(k, b); to(b) }
        }
    }

    private fun sign(a: App): Bitmap? {
        val s = 216; val d = icon(a); val e = s / 4
        fun draw(l: Drawable, out: Int, g: Canvas) { l.setBounds(-out, -out, s + out, s + out); l.draw(g) }
        val m = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val g = Canvas(m)
        val own = if (android.os.Build.VERSION.SDK_INT >= 33) (d as? AdaptiveIconDrawable)?.monochrome else null
        if (own != null) draw(own, e, g) else if (d is AdaptiveIconDrawable) {
            d.foreground?.let { draw(it, e, g) }
            val p = IntArray(s * s); m.getPixels(p, 0, s, 0, 0, s, s)
            if (p.count { Color.alpha(it) > 200 } > p.size * 9 / 10) { m.eraseColor(0); d.background?.let { draw(it, e, g) }; d.foreground?.let { draw(it, e, g) } }
        } else draw(d, 0, g)
        val p = IntArray(s * s); m.getPixels(p, 0, s, 0, 0, s, s)
        val a2 = if (own != null) IntArray(p.size) { Color.alpha(p[it]) } else Sign.of(p, s) ?: return null
        val b = Sign.bounds(a2, s) ?: return null
        for (i in p.indices) p[i] = (a2[i] shl 24) or 0xFFFFFF
        m.setPixels(p, 0, s, 0, 0, s, s)
        return Bitmap.createBitmap(m, b[0], b[1], b[2] - b[0] + 1, b[3] - b[1] + 1)
    }

    private fun icon(a: App): Drawable = try { pm.getActivityIcon(a.activity) } catch (_: Exception) { pm.defaultActivityIcon }

    private fun disc(a: App, s: Int): Bitmap {
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val g = Canvas(b); val d = icon(a)
        val round = Path().apply { addOval(0f, 0f, s.toFloat(), s.toFloat(), Path.Direction.CW) }
        val m = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val mg = Canvas(m)
        if (d is AdaptiveIconDrawable) { val e = s / 4; for (l in listOf(d.background, d.foreground)) l?.run { setBounds(-e, -e, s + e, s + e); draw(mg) } }
        else {
            val small = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, s, s); d.draw(Canvas(small))
            val full = solid(small)
            if (full != null) { mg.drawColor(full); val e = s / 16; d.setBounds(e, e, s - e, s - e); d.draw(mg) }
            else { mg.drawColor(0xFF1B2838.toInt()); val e = (s * .19f).toInt(); d.setBounds(e, e, s - e, s - e); d.draw(mg) }
        }
        g.drawPath(round, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(m, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        return b
    }

    /** the edge colour of a picture that fills its square; null when its edges are see-through or of many colours */
    private fun solid(b: Bitmap): Int? {
        val n = b.width - 1; val q = n / 4
        val p = listOf(q to 2, n / 2 to 2, 3 * q to 2, q to n - 2, n / 2 to n - 2, 3 * q to n - 2, 2 to q, 2 to n / 2, 2 to 3 * q, n - 2 to q, n - 2 to n / 2, n - 2 to 3 * q).map { b.getPixel(it.first, it.second) }
        if (p.any { Color.alpha(it) < 250 }) return null
        fun mid(f: (Int) -> Int) = p.map(f).sorted()[p.size / 2]
        val r = mid(Color::red); val g = mid(Color::green); val bl = mid(Color::blue)
        return if (p.count { kotlin.math.abs(Color.red(it) - r) + kotlin.math.abs(Color.green(it) - g) + kotlin.math.abs(Color.blue(it) - bl) < 60 } >= 9) Color.rgb(r, g, bl) else null
    }

    /** corners are cut in the picture itself: a view that clips costs the TV's graphics chip much more */
    private fun cut(b: Bitmap, r: Float): Bitmap = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { o ->
        Canvas(o).drawRoundRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }) }

    private fun banner(a: App, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val g = Canvas(b)
        val d = try { pm.getActivityBanner(a.activity) } catch (_: Exception) { null } ?: try { pm.getApplicationBanner(a.id) } catch (_: Exception) { null }
        if (d != null && d.intrinsicWidth > 0 && d.intrinsicWidth.toFloat() / d.intrinsicHeight in 1.4f..2.2f) {
            g.drawColor(0xFF1B2838.toInt()); val k = maxOf(w.toFloat() / d.intrinsicWidth, h.toFloat() / d.intrinsicHeight); val x = (d.intrinsicWidth * k).toInt(); val y = (d.intrinsicHeight * k).toInt()
            d.setBounds((w - x) / 2, (h - y) / 2, (w - x) / 2 + x, (h - y) / 2 + y); d.draw(g)
        } else {
            val s = (h * .62f).toInt(); val i = disc(a, s); val c = IntArray(1); Bitmap.createScaledBitmap(i, 1, 1, true).getPixels(c, 0, 1, 0, 0, 1, 1)
            val v = FloatArray(3); Color.colorToHSV(c[0], v); v[1] = minOf(v[1], .55f); v[2] = .30f; g.drawColor(Color.HSVToColor(v))
            g.drawBitmap(i, (w - s) / 2f, (h - s) / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return b
    }
}
