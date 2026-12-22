package io.github.android_tv_pack.aurora

import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import io.github.android_tv_pack.aurora.core.Air
import io.github.android_tv_pack.aurora.core.Index
import io.github.android_tv_pack.aurora.core.Row
import io.github.android_tv_pack.aurora.core.Sky
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.concurrent.thread

class MainActivity : Activity() {
    companion object { /** on the screen now */ var shown = false; private set }
    private lateinit var prefs: Prefs; private lateinit var apps: Apps; private lateinit var weather: Weather; private lateinit var playing: Playing
    private lateinit var root: FrameLayout; private lateinit var scene: SceneView; private lateinit var air: WeatherView
    private lateinit var home: FrameLayout; private lateinit var clock: TextView; private lateinit var date: TextView; private lateinit var row: LinearLayout; private lateinit var hint: TextView
    private lateinit var page: FrameLayout; private lateinit var pageClock: TextView; private lateinit var scroll: ScrollView; private lateinit var grid: LinearLayout; private lateinit var inputs: LinearLayout; private lateinit var gear: View
    private lateinit var card: FrameLayout; private lateinit var cover: ImageView; private lateinit var song: TextView; private lateinit var by: TextView; private lateinit var bar: Bar; private lateinit var toggle: ImageView
    private lateinit var font: Typeface
    private val main = Handler(Looper.getMainLooper())
    private var scale = 1f
    private var pageOpen = false
    private var moving: String? = null
    private var swallow = false
    private var testMinute = -1; private var testAir: Air? = null

    /** the design is drawn on 1280 x 720 */
    private fun u(v: Number) = (v.toFloat() * scale + .5f).toInt()
    private fun at(x: Int, y: Int, w: Int, h: Int, g: Int = Gravity.TOP or Gravity.START) = FrameLayout.LayoutParams(if (w > 0) u(w) else w, if (h > 0) u(h) else h, g).apply { marginStart = u(x); if (g and Gravity.BOTTOM == Gravity.BOTTOM) bottomMargin = u(y) else topMargin = u(y) }
    private fun text(size: Number, weight: Int = 400, color: Int = Color.WHITE) = TextView(this).apply {
        typeface = font; fontVariationSettings = "'wght' $weight"; setTextSize(0, size.toFloat() * scale); setTextColor(color); includeFontPadding = false; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
    }
    private fun box(c: Int, r: Number = 14, line: Int = 0) = GradientDrawable().apply { setColor(c); cornerRadius = u(r).toFloat(); if (line != 0) setStroke(u(4), line) }
    private fun disc(c: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        scale = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) / 1280f; font = resources.getFont(R.font.onest)
        prefs = Prefs(this); apps = Apps(this); playing = Playing(this) { song() }; weather = Weather(prefs) { tick() }
        root = FrameLayout(this); scene = SceneView(this); air = WeatherView(this)
        root.addView(scene, -1, -1); root.addView(air, -1, -1); buildHome(); buildIndex(); buildPage(); style(); setContentView(root); window.setBackgroundDrawable(null)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        registerReceiver(packages, IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package") })
        prefs.updating = 0; Update.changed = { updated() }; if (Update.progress < 0) Update.drop(this)
        test(intent); apps.load { fillRow(0); fillPage() }
    }

    private val packages = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { i.data?.schemeSpecificPart?.let { apps.forget(it) }; main.removeCallbacks(reload); main.postDelayed(reload, 700) } }
    private val reload = Runnable { apps.load { fillRow(); fillPage() } }
    private val ticks = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { weather.refresh(); tick(); Update.check(prefs) } }

    override fun onResume() { super.onResume(); panel?.again() }
    override fun onStart() {
        super.onStart(); shown = true; registerReceiver(ticks, IntentFilter().apply { addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) })
        playing.start(); song(); Update.check(prefs); weather.refresh(); tick(); style()
    }
    override fun onStop() { super.onStop(); shown = false; unregisterReceiver(ticks); playing.stop(); air.running = false; scene.alive = false; main.removeCallbacks(progress) }
    override fun onDestroy() { super.onDestroy(); Update.changed = null; unregisterReceiver(packages); main.removeCallbacksAndMessages(null) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); test(i); closeAll() }

    /** a build for tests can be shown any time and weather: --ei minute 780 --es air SNOW */
    private fun test(i: Intent) { if (BuildConfig.DEBUG) { i.getStringExtra("updates")?.let { Update.source = it; Update.check(prefs, true) }; testMinute = i.getIntExtra("minute", -1); testAir = i.getStringExtra("air")?.let { Air.valueOf(it) }; tick() } }

    // ---- time, light and weather

    private fun tick() {
        val c = Calendar.getInstance(); val p = prefs.place; val now = weather.now; val a = testAir ?: now?.air
        val m = if (testMinute >= 0) testMinute else c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val t = DateFormat.format(if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm", c).toString(); clock.text = t; pageClock.text = t; indexClock.text = t
        val d = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), c).toString(); val aw = if (now != null) weather.words(now) else ""
        date.text = if (aw.isEmpty()) d else "$d    $aw"; indexDate.text = d; indexAir.text = aw
        val snow = when (prefs.winter) { 1 -> true; 2 -> false; else -> a == Air.SNOW || now?.snowLies == true || Sky.winter(p.lat, c.get(Calendar.MONTH) + 1) }
        val w = if (prefs.weather || testAir != null) a else null
        val sun = Sky.day(p.lat, p.lon, c.get(Calendar.DAY_OF_YEAR), TimeZone.getDefault().getOffset(c.timeInMillis) / 60000)
        scene.show(Sky.mix(sun, m), snow, w); air.show(w); paper(when (prefs.paper) { 1 -> true; 2 -> false; else -> Sky.light(sun, m) })
    }

    // ---- Glance

    private fun buildHome() {
        home = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        clock = text(154, 300).apply { ellipsize = null; letterSpacing = -.045f }; date = text(26, 500)
        row = LinearLayout(this).apply { clipChildren = false; clipToPadding = false }; hint = text(21, 500).apply { visibility = View.GONE; background = box(0xE60B1626.toInt(), 22); setPadding(u(24), u(12), u(24), u(12)) }
        home.addView(clock); home.addView(date); home.addView(row, at(52, 28, 1176, 172, Gravity.BOTTOM or Gravity.START)); home.addView(hint, at(0, 214, -2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        root.addView(home, -1, -1); placeClock()
    }

    private fun placeClock() {
        val mid = prefs.middleClock
        clock.setTextSize(0, (if (mid) 116 else 154) * scale); val g = Gravity.TOP or if (mid) Gravity.CENTER_HORIZONTAL else Gravity.START
        clock.layoutParams = at(if (mid) 0 else 46, if (mid) 26 else 14, -2, -2, g); date.layoutParams = at(if (mid) 0 else 60, if (mid) 152 else 176, -2, -2, g)
    }

    private fun shown() = apps.all.filter { it.id !in prefs.hidden }
    private fun rowIds() = (prefs.row ?: Row.first(apps.all.map { it.id })).filter { id -> apps.all.any { it.id == id } }

    private fun fillRow(focus: Int = -1) {
        val had = row.hasFocus(); val i = if (focus >= 0) focus else (0 until row.childCount).firstOrNull { row.getChildAt(it).hasFocus() } ?: 0
        row.removeAllViews()
        for (id in rowIds()) { val a = apps.all.first { it.id == id }; val v = spot(a.name) { apps.open(a) }; v.tag = id; v.show(a); v.setOnLongClickListener { swallow = true; menu(a, true); true }; add(v) }
        add(spot("All apps") { openPage() }.apply { tag = "all"; image.setImageResource(R.drawable.ic_all); image.background = disc(0xCC26364A.toInt()); val p = u(28); image.setPadding(p, p, p, p); plain = true })
        // names get all the room there is
        val n = (row.childCount + 1) / 2; val w = minOf(168, 1176 / n); val out = -(w - 118) / 2
        for (k in 0 until row.childCount step 2) row.getChildAt(k).layoutParams.width = u(w)
        row.layoutParams = at(52 + out + 10, 28, 1176 - 2 * out - 20, 172, Gravity.BOTTOM or Gravity.START)
        fillIndex()
        if (!prefs.index && (had || currentFocus == null || focus >= 0 && !pageOpen && panel == null)) row.getChildAt(i.coerceIn(0, row.childCount - 1))?.requestFocus()
    }
    private fun add(v: View) { if (row.childCount > 0) row.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f)); row.addView(v, LinearLayout.LayoutParams(u(136), -1)) }

    private inner class Spot(name: String) : FrameLayout(this@MainActivity) {
        val image = ImageView(context); val label = text(20, 500); var plain = false
        private val ring = View(context).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x66081018); setStroke(u(4), Color.WHITE) }; alpha = 0f }
        init {
            clipChildren = false; clipToPadding = false; isFocusable = true; isClickable = true; defaultFocusHighlightEnabled = false; contentDescription = name
            addView(ring, at(0, 7, 118, 118, Gravity.TOP or Gravity.CENTER_HORIZONTAL)); addView(image, at(0, 15, 102, 102, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
            label.text = name; label.gravity = Gravity.CENTER_HORIZONTAL; addView(label, at(0, 140, -1, 30))
        }
        fun show(a: App) {
            if (!prefs.mono) { apps.picture(a, u(102), u(102), true) { image.setImageBitmap(it) }; return }
            plain = true; colours(isFocused); apps.sign(a, u(102), u(102), .46f) { if (it != null) image.setImageBitmap(it) else apps.picture(a, u(102), u(102), true) { b -> plain = false; image.colorFilter = grey; image.setImageBitmap(b) } }
        }
        private fun colours(on: Boolean) { image.background = disc(if (on) Color.WHITE else 0xCC26364A.toInt()); image.setColorFilter(if (on) 0xFF0E1722.toInt() else Color.WHITE) }
        override fun onFocusChanged(on: Boolean, d: Int, r: Rect?) {
            super.onFocusChanged(on, d, r); val k = if (on) 1.15f else 1f
            for (v in listOf(ring, image)) v.animate().scaleX(k).scaleY(k).translationY(if (on) -u(5).toFloat() else 0f).setDuration(150).start()
            ring.animate().alpha(if (on) 1f else 0f).setDuration(120).start(); label.fontVariationSettings = "'wght' ${if (on) 700 else 500}"
            if (plain) colours(on)
        }
    }
    private val grey = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    private fun spot(name: String, open: () -> Unit) = Spot(name).apply { setOnClickListener { if (moving == null) open() } }

    private fun moveBy(d: Int) {
        val id = moving ?: return; val l = Row.move(rowIds(), id, d); if (l == rowIds()) return
        prefs.row = l; fillRow(l.indexOf(id) * 2)
    }
    private fun endMove() { moving = null; hint.visibility = View.GONE }
    private fun say(t: String) { hint.text = t; hint.visibility = View.VISIBLE; main.removeCallbacks(quiet); main.postDelayed(quiet, 4000) }
    private val quiet = Runnable { if (moving == null) hint.visibility = View.GONE }

    // ---- the two home styles

    private val front: View get() = if (prefs.index) index else home
    /** shows the chosen style; the view of the lake and the weather rest while nobody sees them */
    private fun style() {
        val i = prefs.index; val on = !pageOpen
        home.visibility = if (!i && on) View.VISIBLE else View.GONE; index.visibility = if (i && on) View.VISIBLE else View.GONE; if (on) front.alpha = 1f
        scene.visibility = if (i && on) View.INVISIBLE else View.VISIBLE; scene.alive = prefs.moving && !i; air.visibility = if (i) View.INVISIBLE else View.VISIBLE; air.running = on && !i
    }
    private fun homeFocus(tag: Any?) { if (prefs.index) (lines.flatten().let { l -> l.firstOrNull { it.tag == tag } ?: l.firstOrNull() })?.requestFocus() else (tag?.let { row.findViewWithTag<View>(it) } ?: row.getChildAt(0))?.requestFocus() }

    // ---- Index

    private lateinit var index: FrameLayout; private lateinit var columnsBox: FrameLayout; private lateinit var indexClock: TextView; private lateinit var indexDate: TextView; private lateinit var indexAir: TextView
    private var lines: List<List<Line>> = emptyList()
    private var day = false; private var ink = 0xFFEEF3F7.toInt(); private var ground = 0xFF0F161D.toInt(); private var soft = 0xFF9FADB9.toInt(); private var rule = 0xFF2A3641.toInt()

    private fun buildIndex() {
        index = FrameLayout(this).apply { visibility = View.GONE }; indexClock = text(58, 600).apply { letterSpacing = -.03f; ellipsize = null }; indexDate = text(24, 400); indexAir = text(24, 400)
        val top = LinearLayout(this).apply { isBaselineAligned = true; addView(indexClock, -2, -2); addView(indexDate, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = u(22) }); addView(indexAir, -2, -2) }
        columnsBox = FrameLayout(this); index.addView(top, at(54, 42, 1174, -2)); index.addView(columnsBox, at(52, 142, 1176, 578)); root.addView(index, -1, -1); ink()
    }
    private fun paper(light: Boolean) {
        if (light == day) return
        day = light; ink = if (light) 0xFF13202C.toInt() else 0xFFEEF3F7.toInt(); ground = if (light) 0xFFE6EBEF.toInt() else 0xFF0F161D.toInt(); soft = if (light) 0xFF4D5C69.toInt() else 0xFF9FADB9.toInt(); rule = if (light) 0xFFC3CDD5.toInt() else 0xFF2A3641.toInt()
        ink(); fillIndex()
    }
    private fun ink() { index.setBackgroundColor(ground); indexClock.setTextColor(ink); indexDate.setTextColor(ink); indexAir.setTextColor(soft) }

    private fun groupOf(a: App): Index.Group? = prefs.groups[a.id].let { g -> if (g == "-") null else Index.forApps.firstOrNull { it.name == g } ?: Index.groupOf(a.id, a.name, a.category, a.system) }
    private var noRoom = 0

    private fun fillIndex() {
        if (apps.all.isEmpty()) return
        val had = (currentFocus as? Line)?.tag; val by = shown().groupBy { groupOf(it) }; val all = apps.all.associateBy { it.id }; val ins = apps.inputs.take(6).associateBy { "input:" + it.id }
        val plan = Index.plan(Index.forApps.map { g -> g to Index.sorted(by[g].orEmpty().map { it.id }) } + listOf(Index.Group.INPUTS to ins.keys.toList(), Index.Group.TV to listOf("all", "settings")), prefs.groups.keys)
        noRoom = plan.left; columnsBox.removeAllViews(); val out = ArrayList<List<Line>>()
        plan.columns.forEachIndexed { n, c ->
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; val l = ArrayList<Line>()
            c.forEachIndexed { k, part ->
                col.addView(text(20, 500, soft).apply { text = if (part.first) part.group.words else ""; contentDescription = part.group.words }, LinearLayout.LayoutParams(-1, u(26)).apply { marginStart = u(16); if (k > 0) topMargin = u(Index.GAP) })
                col.addView(View(this).apply { setBackgroundColor(rule) }, LinearLayout.LayoutParams(-1, maxOf(1, u(1))).apply { topMargin = u(10); bottomMargin = u(8) })
                for (id in part.ids) {
                    val a = all[id]; val i = ins[id]
                    val v = when { a != null -> Line(a.name, plan.row) { apps.open(a) }.apply { show(a); setOnLongClickListener { swallow = true; menu(a, false); true } }
                        i != null -> Line(i.name, plan.row) { apps.open(i) }.apply { sign(R.drawable.ic_input) }
                        id == "all" -> Line("All apps", plan.row) { openPage() }.apply { sign(R.drawable.ic_all) }
                        else -> Line("Settings", plan.row) { settings() }.apply { sign(R.drawable.ic_set) } }
                    v.tag = id; col.addView(v, LinearLayout.LayoutParams(-1, u(plan.row))); l.add(v)
                }
            }
            columnsBox.addView(col, at(n * 301, 0, 273, -2)); out.add(l)
        }
        lines = out
        if (prefs.index && !pageOpen && panel == null && (had != null || currentFocus == null || currentFocus?.isShown != true)) homeFocus(had)
    }

    private inner class Line(name: String, h: Int, open: () -> Unit) : LinearLayout(this@MainActivity) {
        private val image = ImageView(context); private val label = text(if (h > 65) 27 else 24, 500, ink); private var tint = true
        init {
            gravity = Gravity.CENTER_VERTICAL; setPadding(u(12), 0, u(12), 0); isFocusable = true; isClickable = true; defaultFocusHighlightEnabled = false; contentDescription = name
            addView(image, LayoutParams(u(42), u(34)).apply { marginEnd = u(14) }); label.text = name; addView(label, LayoutParams(0, -2, 1f))
            // a long name gets smaller letters before it is cut
            var s = if (h > 65) 27f else 24f; while (s > 19 && label.paint.measureText(name) > u(190)) { s -= 1; label.setTextSize(0, s * scale) }
            setOnClickListener { open() }
        }
        fun sign(r: Int) { image.setImageResource(r); image.setColorFilter(if (isFocused) ground else ink) }
        fun show(a: App) {
            fun disc(f: ColorFilter?) = apps.picture(a, u(34), u(34), true) { tint = false; image.colorFilter = f; image.setImageBitmap(it) }
            if (!prefs.mono) disc(null) else apps.sign(a, u(42), u(32), 1f) { if (it != null) { image.setImageBitmap(it); image.setColorFilter(if (isFocused) ground else ink) } else disc(grey) }
        }
        override fun onFocusChanged(on: Boolean, d: Int, r: Rect?) { super.onFocusChanged(on, d, r); background = if (on) box(ink, 12) else null; label.setTextColor(if (on) ground else ink); if (tint) image.setColorFilter(if (on) ground else ink) }
    }

    /** arrows stay in the column up and down, and go to the line at the same height left and right */
    private fun indexKey(k: Int): Boolean {
        val v = currentFocus as? Line ?: return false; val c = lines.indexOfFirst { v in it }; if (c < 0) return false; val i = lines[c].indexOf(v)
        val to = when (k) {
            KeyEvent.KEYCODE_DPAD_UP -> lines[c].getOrNull(i - 1); KeyEvent.KEYCODE_DPAD_DOWN -> lines[c].getOrNull(i + 1)
            KeyEvent.KEYCODE_DPAD_LEFT -> lines.getOrNull(c - 1)?.minByOrNull { kotlin.math.abs(it.top - v.top) }; KeyEvent.KEYCODE_DPAD_RIGHT -> lines.getOrNull(c + 1)?.minByOrNull { kotlin.math.abs(it.top - v.top) }
            else -> return false }
        to?.requestFocus(); return true
    }

    // ---- All apps

    private fun buildPage() {
        page = FrameLayout(this).apply { visibility = View.GONE; alpha = 0f }
        page.addView(text(32, 600).apply { text = "All apps" }, at(52, 28, -2, -2)); pageClock = text(32, 600); page.addView(pageClock, at(0, 28, -2, -2, Gravity.TOP or Gravity.END).apply { marginEnd = u(52) })
        gear = button("Aurora settings", R.drawable.ic_set) { settings() }; page.addView(gear, at(0, 18, -2, 52, Gravity.TOP or Gravity.END).apply { marginEnd = u(168) })
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false; setPadding(u(12), u(14), u(12), u(30)) }
        scroll = ScrollView(this).apply { clipToPadding = false; isVerticalScrollBarEnabled = false; isFocusable = false; addView(grid) }; page.addView(scroll)
        inputs = LinearLayout(this).apply { clipChildren = false }; page.addView(inputs, at(52, 26, 1176, 72, Gravity.BOTTOM or Gravity.START))
        card = FrameLayout(this).apply { background = box(0xD90B1626.toInt()); visibility = View.GONE }
        cover = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = box(0xFF22334A.toInt(), 10); clipToOutline = true }; card.addView(cover, at(20, 20, 272, 272))
        song = text(25, 600); card.addView(song, at(20, 306, 272, 34)); by = text(19, 400, 0xFFC4CED9.toInt()); card.addView(by, at(20, 340, 272, 26)); bar = Bar(this); card.addView(bar, at(20, 376, 272, 5))
        fun key(i: Int, n: String, x: Int, f: (android.media.session.MediaController) -> Unit) = ImageView(this).apply {
            setImageResource(i); contentDescription = n; val p = u(16); setPadding(p, p, p, p); isFocusable = true; defaultFocusHighlightEnabled = false; background = disc(0xFF22334A.toInt())
            setOnFocusChangeListener { _, on -> background = disc(if (on) Color.WHITE else 0xFF22334A.toInt()); setColorFilter(if (on) 0xFF0E1722.toInt() else Color.WHITE) }; setOnClickListener { playing.now?.let(f) }; card.addView(this, at(x, 398, 58, 58))
        }
        key(R.drawable.ic_prev, "Previous", 42) { it.transportControls.skipToPrevious() }; toggle = key(R.drawable.ic_pause, "Play or pause", 127) { if (playing.playing(it)) it.transportControls.pause() else it.transportControls.play() }; key(R.drawable.ic_next, "Next", 212) { it.transportControls.skipToNext() }
        page.addView(card, at(916, 98, 312, 474)); root.addView(page, -1, -1)
    }

    private fun button(name: String, icon: Int, act: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; isFocusable = true; isClickable = true; defaultFocusHighlightEnabled = false; background = box(0xEB26364A.toInt()); setPadding(u(20), 0, u(22), 0)
        val i = ImageView(context).apply { setImageResource(icon) }; val t = text(20, 500).apply { text = name }; addView(i, LinearLayout.LayoutParams(u(30), u(30)).apply { marginEnd = u(12) }); addView(t)
        setOnFocusChangeListener { _, on -> background = box(if (on) Color.WHITE else 0xEB26364A.toInt()); val c = if (on) 0xFF0E1722.toInt() else Color.WHITE; i.setColorFilter(c); t.setTextColor(c) }; setOnClickListener { act() }
    }

    private val DIM = 0xFFC9D3DE.toInt()
    private var columns = 0
    private fun fillPage() {
        val had = currentFocus?.takeIf { it is Tile }?.tag; val music = card.visibility == View.VISIBLE; val low = apps.inputs.isNotEmpty(); columns = if (music) 4 else 6
        val wide = if (music) 828 else 1176; val w = (wide - (columns - 1) * 16) / columns; val h = w * 9 / 16
        scroll.layoutParams = at(40, 84, wide + 24, if (low) 516 else 636); grid.removeAllViews(); var line: LinearLayout? = null
        shown().forEachIndexed { n, a ->
            if (n % columns == 0) { line = LinearLayout(this).apply { clipChildren = false; clipToPadding = false }; grid.addView(line, LinearLayout.LayoutParams(-1, u(h + 46))) }
            val t = Tile(a, w, h); line!!.addView(t, LinearLayout.LayoutParams(u(w), -1).apply { if (n % columns > 0) marginStart = u(16) })
        }
        inputs.removeAllViews(); inputs.visibility = if (low) View.VISIBLE else View.GONE
        for (i in apps.inputs.take(6)) inputs.addView(button(i.name, R.drawable.ic_input) { apps.open(i) }, LinearLayout.LayoutParams(0, -1, 1f).apply { if (inputs.childCount > 0) marginStart = u(16) })
        if (pageOpen && panel == null && (had != null || currentFocus == null)) (tile(had) ?: tile(null))?.requestFocus()
    }
    private fun tile(tag: Any?): View? { for (r in 0 until grid.childCount) { val l = grid.getChildAt(r) as ViewGroup; for (i in 0 until l.childCount) if (tag == null || l.getChildAt(i).tag == tag) return l.getChildAt(i) }; return null }

    private inner class Tile(a: App, w: Int, h: Int) : FrameLayout(this@MainActivity) {
        private val image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY }; private val label = text(18, 600, DIM).apply { text = a.name }
        private val ring = View(context).apply { background = box(0, 18, Color.WHITE); visibility = View.INVISIBLE }
        init {
            tag = a.id; clipChildren = false; clipToPadding = false; isFocusable = true; isClickable = true; defaultFocusHighlightEnabled = false; contentDescription = a.name
            addView(image, at(0, 0, w, h)); addView(ring, FrameLayout.LayoutParams(u(w + 14), u(h + 14)).apply { topMargin = -u(7); marginStart = -u(7) }); addView(label, at(2, h + 12, w - 4, 26))
            fun coloured(f: ColorFilter?) = apps.picture(a, u(w), u(h), false, u(14).toFloat()) { image.background = null; image.colorFilter = f; image.setImageBitmap(it) }
            if (prefs.mono) { image.background = box(0xE626364A.toInt()); apps.sign(a, u(w), u(h), .44f) { if (it != null) image.setImageBitmap(it) else coloured(grey) } } else coloured(null)
            setOnClickListener { apps.open(a) }; setOnLongClickListener { swallow = true; menu(a, false); true }
        }
        override fun onFocusChanged(on: Boolean, d: Int, r: Rect?) {
            super.onFocusChanged(on, d, r); ring.visibility = if (on) View.VISIBLE else View.INVISIBLE; label.setTextColor(if (on) Color.WHITE else DIM) // (another weight would lay the whole page out again)
            if (on) (parent as? View)?.let { slide(it.top - (scroll.height - it.height) / 2) }
        }
    }

    private var sliding: ValueAnimator? = null
    private fun slide(to: Int) {
        val y = to.coerceIn(0, maxOf(0, grid.height - scroll.height)); if (y == scroll.scrollY && sliding?.isRunning != true) return
        sliding?.cancel(); sliding = ValueAnimator.ofInt(scroll.scrollY, y).apply { duration = 170; addUpdateListener { scroll.scrollTo(0, it.animatedValue as Int) }; start() }
    }

    private fun openPage() {
        if (pageOpen) return
        pageOpen = true; air.running = false; scene.blurred = true; scene.visibility = View.VISIBLE; val f = front; f.animate().alpha(0f).setDuration(160).withEndAction { if (pageOpen) f.visibility = View.GONE }.start()
        page.visibility = View.VISIBLE; page.animate().alpha(1f).setDuration(180).withEndAction(null).start(); scroll.scrollTo(0, 0); (tile(null) ?: gear).requestFocus(); song()
    }
    private fun closePage() {
        if (!pageOpen) return
        pageOpen = false; scene.blurred = false; air.running = !prefs.index; val f = front; f.visibility = View.VISIBLE; f.animate().alpha(1f).setDuration(180).withEndAction { if (!pageOpen) style() }.start()
        homeFocus("all"); page.animate().alpha(0f).setDuration(140).withEndAction { if (!pageOpen) page.visibility = View.GONE }.start(); main.removeCallbacks(progress)
    }
    private fun closeAll() { while (panel != null) closePanel(); endMove(); closePage() }

    // ---- what plays

    private fun song() {
        val m = playing.now; val was = card.visibility == View.VISIBLE
        if (m == null) { if (was) { val f = card.hasFocus(); card.visibility = View.GONE; fillPage(); if (f && pageOpen) tile(null)?.requestFocus() }; return }
        song.text = playing.title(m); by.text = playing.by(m); playing.cover(m).let { if (it != null) cover.setImageBitmap(it) else cover.setImageDrawable(null) }; toggle.setImageResource(if (playing.playing(m)) R.drawable.ic_pause else R.drawable.ic_play)
        if (!was) { card.visibility = View.VISIBLE; fillPage() }
        main.removeCallbacks(progress); if (pageOpen) progress.run()
    }
    private val progress = object : Runnable { override fun run() {
        val m = playing.now ?: return; val s = m.playbackState; val all = m.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        val pos = (s?.position ?: 0) + if (s != null && s.state == PlaybackState.STATE_PLAYING) ((android.os.SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong() else 0
        bar.visibility = if (all > 0) View.VISIBLE else View.INVISIBLE; if (all > 0) bar.part = (pos.toFloat() / all).coerceIn(0f, 1f)
        if (playing.playing(m)) main.postDelayed(this, 1000)
    } }
    private class Bar(c: Context) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); var part = 0f; set(v) { field = v; invalidate() }
        override fun onDraw(g: Canvas) { val r = height / 2f; p.color = 0x42FFFFFF; g.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p); p.color = -1; g.drawRoundRect(0f, 0f, width * part, height.toFloat(), r, r, p) }
    }

    // ---- the panel at the right: an app's menu, the settings

    private class Item(val name: String, val value: String? = null, val act: (() -> Unit)?)
    private inner class Panel(val title: String, val back: View?, val items: () -> List<Item>) {
        val shade = View(this@MainActivity).apply { if (panels.isEmpty()) setBackgroundColor(0x73040A14) }
        val view = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF101B2A.toInt()); setPadding(u(28), u(40), u(28), u(20)); isClickable = true }
        val list = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
        fun fill(i: Int) {
            list.removeAllViews()
            for (x in items()) list.addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(u(18), u(13), u(18), u(13)); minimumHeight = u(58); isFocusable = true; defaultFocusHighlightEnabled = false
                val n = text(22, 500).apply { text = x.name; isSingleLine = false; maxLines = 4 }; val v = x.value?.let { s -> text(18, 400, 0xFFA9B7C6.toInt()).apply { text = s; isSingleLine = false; maxLines = 14 } }; addView(n, -1, -2); v?.let { addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = u(4) }) }
                setOnFocusChangeListener { _, on -> background = if (on) box(Color.WHITE, 12) else null; n.setTextColor(if (on) 0xFF0E1722.toInt() else Color.WHITE); v?.setTextColor(if (on) 0xFF43505E.toInt() else 0xFFA9B7C6.toInt()) }
                setOnClickListener { x.act?.invoke() }
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(4) })
            list.getChildAt(i.coerceIn(0, maxOf(0, list.childCount - 1)))?.requestFocus()
        }
        fun again() = fill((0 until list.childCount).firstOrNull { list.getChildAt(it).hasFocus() } ?: 0)
    }
    private val panels = ArrayList<Panel>(); private val panel: Panel? get() = panels.lastOrNull()

    private fun openPanel(title: String, items: () -> List<Item>) {
        val p = Panel(title, currentFocus, items); panels.add(p)
        p.view.addView(text(28, 600).apply { text = title; isSingleLine = false; maxLines = 2 }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(20); marginStart = u(18) })
        p.view.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(p.list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(p.shade, -1, -1); root.addView(p.view, FrameLayout.LayoutParams(u(460), -1, Gravity.END)); p.fill(0)
        if (panels.size == 1) { p.view.translationX = u(460).toFloat(); p.view.animate().translationX(0f).setDuration(170).start(); p.shade.alpha = 0f; p.shade.animate().alpha(1f).setDuration(170).start() } else panels[panels.size - 2].view.visibility = View.GONE
    }
    private fun closePanel() {
        val p = panel ?: return; panels.removeAt(panels.size - 1); panel?.view?.visibility = View.VISIBLE
        if (p.back?.isAttachedToWindow == true && p.back.isShown) p.back.requestFocus() else panel?.fill(0) ?: if (pageOpen) (tile(p.back?.tag) ?: tile(null))?.requestFocus() else homeFocus(p.back?.tag)
        root.removeView(p.view); root.removeView(p.shade); panel?.again()
    }

    private fun menu(a: App, inRow: Boolean) = openPanel(a.name) { buildList {
        val r = rowIds(); add(Item("Open") { closePanel(); apps.open(a) })
        if (prefs.index) {
            val g = groupOf(a); fun put(v: String) { prefs.groups += a.id to v; fillIndex() }
            add(Item(if (g == null) "Add to Index" else "Group", g?.words) { openPanel("Group for ${a.name}") { Index.forApps.map { n -> Item(n.words, if (n == g) "Now here" else null) { put(n.name); closePanel(); closePanel() } } } })
            if (g != null) add(Item("Remove from Index", "It stays in All apps") { put("-"); closePanel() })
        } else if (a.id in r) {
            if (inRow && r.size > 1) add(Item("Move") { closePanel(); prefs.row = rowIds(); moving = a.id; hint.text = "Left and Right move it. Press OK when it is in place."; hint.visibility = View.VISIBLE; main.removeCallbacks(quiet) })
            add(Item("Remove from the home row") { val i = r.indexOf(a.id); prefs.row = r - a.id; closePanel(); fillRow(if (inRow) i * 2 else -1) })
        } else if (r.size < Row.MOST) add(Item("Add to the home row") { prefs.row = r + a.id; closePanel(); fillRow() })
        else add(Item("Add to the home row", "The row is full (${Row.MOST} apps). Remove one first.", null))
        add(Item("Hide", "Bring it back in Aurora settings > Hidden apps") { prefs.hidden += a.id; if (a.id in r) prefs.row = r - a.id; closePanel(); fillRow(if (inRow) 0 else -1); fillPage(); if (pageOpen) tile(null)?.requestFocus() })
        add(Item("App info") { closePanel(); apps.page(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.id}"))) })
        if (!a.system) add(Item("Uninstall", "Android asks before it removes the app") { closePanel(); apps.start(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.id}"))) })
    } }

    private val UPDATE = "Aurora update"
    private fun updated() {
        ((gear as ViewGroup).getChildAt(1) as TextView).text = if (Update.found != null) "Aurora settings: update" else "Aurora settings"
        if (panel?.title == UPDATE || panel?.title == "Aurora settings") panel?.again()
    }
    private fun update() { if (Update.found == null) Update.check(prefs, true); openPanel(UPDATE) { buildList {
        val r = Update.found; val c = this@MainActivity
        when {
            Update.progress in 0..99 -> add(Item(Update.words(), "You can go on using Aurora", null))
            Update.progress >= 100 -> { add(Item("Show Android's question", Update.words()) { Update.ask(c) }); add(Item("Do not update now") { Update.drop(c) }) }
            r != null -> {
                add(Item("Update to ${r.name}", Update.note.ifEmpty { "When Android asks, go to Update and press OK." + if (Update.allowed(c)) "" else " The first time, it also asks you to allow Aurora to install apps: that is for its own updates only." }) { Update.install(c) })
                if (r.news.isNotEmpty()) add(Item("What is new", r.news, null))
            }
            else -> add(Item("Look again", Update.words()) { Update.check(prefs, true) })
        }
        add(Item("This version", BuildConfig.VERSION_NAME.replace("-", " "), null))
    } } }

    private fun settings() = openPanel("Aurora settings") { buildList {
        if (Update.found != null) add(Item(UPDATE, Update.words()) { update() })
        fun set(f: () -> Unit) { f(); placeClock(); tick(); weather.refresh(); panel?.again() }
        add(Item("Home style", if (prefs.index) "Index: your apps by name" else "Glance: the lake, the clock and a row of apps") { prefs.index = !prefs.index; style(); fillRow(); panel?.again() })
        if (prefs.index) add(Item("Index colours", when (prefs.paper) { 1 -> "Always light"; 2 -> "Always dark"; else -> "Light by day, dark at night" }) { set { prefs.paper = (prefs.paper + 1) % 3 } })
        if (prefs.index && noRoom > 0) add(Item("Apps in Index", "$noRoom more did not fit: they are in All apps. Hold OK on an app to remove it and make room.", null))
        if (!prefs.index) add(Item("Clock", if (prefs.middleClock) "In the centre" else "Large, at the left") { set { prefs.middleClock = !prefs.middleClock } })
        add(Item("App icons", if (prefs.mono) "Black and white" else "In colour") { prefs.mono = !prefs.mono; fillRow(); fillPage(); panel?.again() })
        if (!prefs.index) add(Item("Background", if (prefs.moving) "Moving: water, mist, stars" else "Still") { prefs.moving = !prefs.moving; style(); panel?.again() })
        add(Item("Home button", if (HomeKey.allowed(this@MainActivity)) "Opens Aurora. Hold it for the TV's own home screen" else "Opens the TV's own home screen. OK shows how to change it") { homeButton() })
        add(Item("Weather", if (prefs.weather) if (prefs.index) "On" else "On: beside the date and in the picture" else "Off") { set { prefs.weather = !prefs.weather } })
        if (prefs.weather) add(Item("Temperature", if (prefs.fahrenheit) "Fahrenheit" else "Celsius") { set { prefs.fahrenheit = !prefs.fahrenheit } })
        add(Item("City", prefs.place.let { if (it.own) it.name else "${it.name} (from the time zone)" }) { city() })
        if (!prefs.index) add(Item("Winter pictures", when (prefs.winter) { 1 -> "Always"; 2 -> "Never"; else -> "In winter, and when snow lies" }) { set { prefs.winter = (prefs.winter + 1) % 3 } })
        add(Item("Now playing", if (playing.allowed) "Allowed: cover and buttons show in All apps" else "Off: allow \"Aurora: now playing\" in the TV's settings") {
            if (!apps.page(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) openPanel("Now playing") { listOf(Item("This TV has no page for it", "It can be allowed from a computer, with adb: cmd notification allow_listener $packageName/$packageName.PlayingListener") { closePanel() }) } })
        if (prefs.hidden.any { h -> apps.all.any { it.id == h } }) add(Item("Hidden apps", "${prefs.hidden.count { h -> apps.all.any { it.id == h } }}") { openPanel("Hidden apps: OK shows one again") { apps.all.filter { it.id in prefs.hidden }.map { a -> Item(a.name) { prefs.hidden -= a.id; fillPage(); if (apps.all.any { it.id in prefs.hidden }) panel?.again() else closePanel() } }.ifEmpty { listOf(Item("None") { closePanel() }) } } })
        add(Item("TV settings") { apps.page(Intent(Settings.ACTION_SETTINGS)) })
        if (Update.found == null) add(Item(UPDATE, Update.words()) { update() })
        add(Item("About", "Aurora ${BuildConfig.VERSION_NAME}. Weather data by Open-Meteo.com. Typeface: Onest (OFL).", null))
    } }

    /** the switch is in the TV's settings, near the end of a long page: say where before going there */
    private fun homeButton() = openPanel("Home button") { buildList {
        val on = HomeKey.allowed(this@MainActivity); val cmd = "settings put secure enabled_accessibility_services $packageName/$packageName.HomeKey"
        val there = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS); val page = there.resolveActivity(packageManager).let { it != null && !it.packageName.endsWith("frameworkpackagestubs") } // (some TVs only have an empty page)
        if (on) add(Item("It is on", "Home opens Aurora. Hold Home for the TV's own home screen.") { closePanel() })
        if (page && HomeKey.blocked(this@MainActivity)) add(Item("First, once, from a computer", "Android keeps this switch off for apps installed from a file. This allows it:\nadb shell appops set $packageName ACCESS_RESTRICTED_SETTINGS allow", null))
        if (page) {
            add(Item(if (on) "Turn it off" else "Open Accessibility", if (on) "Accessibility > Aurora: Home button" else "1. Go down to \"Aurora: Home button\", near the end\n2. Turn it on and choose OK\n3. Press Home") { apps.page(there) })
            if (!on) add(Item("About the warning", "Android shows the same warning for every app that uses this switch. Aurora sees the Home key and which screen opens. It cannot read the screen, and it keeps and sends nothing.", null))
        } else if (!on) add(Item("This TV has no page for it", "It can be turned on from a computer, with adb shell: $cmd", null))
    } }

    private fun city() {
        var found: List<Pair<String, Prefs.Place>>? = emptyList(); var asked = ""
        openPanel("City") { buildList {
            add(Item("Search", asked.ifEmpty { null }) { ask { q -> asked = q; val p = panel; thread { val r = Weather.cities(q); main.post { found = r; if (panel === p) p?.fill(if (r.isNullOrEmpty()) 0 else 1) } } } })
            val f = found; if (f == null) add(Item("The search could not be reached", "Check the network and try again", null)) else if (f.isEmpty() && asked.isNotEmpty()) add(Item("No city found", null, null))
            f?.forEach { (where, p) -> add(Item(p.name, where) { prefs.place = p; closePanel(); weather.refresh(true); tick(); panel?.again() }) }
            if (prefs.place.own) add(Item("Use the time zone's city") { prefs.forgetPlace(); closePanel(); weather.refresh(true); tick(); panel?.again() })
        } }
    }
    private fun ask(done: (String) -> Unit) {
        val p = panel ?: return; val im = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val e = EditText(this).apply { typeface = font; setTextSize(0, 24 * scale); setTextColor(Color.WHITE); setHintTextColor(0xFFA9B7C6.toInt()); hint = "Name of the city"; isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI; background = box(0xFF22334A.toInt(), 12); setPadding(u(18), u(14), u(18), u(14)) }
        p.view.addView(e, 1, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(14) })
        e.setOnEditorActionListener { v, _, _ -> val q = v.text.toString().trim(); im.hideSoftInputFromWindow(v.windowToken, 0); p.list.getChildAt(0)?.requestFocus(); p.view.removeView(v); if (q.isNotEmpty()) done(q); true }
        e.requestFocus(); main.postDelayed({ im.showSoftInput(e, 0) }, 100)
    }

    // ---- keys

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val k = e.keyCode; val down = e.action == KeyEvent.ACTION_DOWN; val ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
        // the key that was held for a menu is still down: its repeats and its release are not for the menu
        if (swallow && ok) { if (!down) swallow = false; if (!down || e.repeatCount > 0) return true; swallow = false }
        if (moving != null) { if (down) when { k == KeyEvent.KEYCODE_DPAD_LEFT -> moveBy(-1); k == KeyEvent.KEYCODE_DPAD_RIGHT -> moveBy(1); ok || k == KeyEvent.KEYCODE_BACK -> { swallow = ok; endMove() } }; return true }
        if (down && e.repeatCount == 0 && panel == null) {
            if (k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_INFO) { settings(); return true }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN && !pageOpen && !prefs.index) { openPage(); return true }
        }
        if (down && panel == null && !pageOpen && prefs.index && indexKey(k)) return true
        return super.dispatchKeyEvent(e)
    }
    @Deprecated("") override fun onBackPressed() { if (panel != null) closePanel() else if (pageOpen) closePage() else if (!HomeKey.allowed(this)) moveTaskToBack(true) }
}
