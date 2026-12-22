package io.github.android_tv_pack.aurora

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.github.android_tv_pack.aurora.core.Versions
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Aurora's own updates, from its releases on GitHub: looked for once a day, fetched and installed only when the user says so.
 * Android asks before it installs, and takes only a build signed with the same key.
 */
object Update {
    private const val RELEASES = "https://api.github.com/repos/android-tv-pack/aurora-launcher/releases?per_page=50"
    const val STATUS = "io.github.android_tv_pack.aurora.UPDATE_STATUS"
    private const val DAY = 24 * 3600_000L
    /** (a debug build can be pointed at a test list) */
    var source = RELEASES
    private val main = Handler(Looper.getMainLooper())

    // all of these change on the main thread only
    var found: Versions.Release? = null; private set
    var checking = false; private set
    /** -1 = nothing is being fetched; 100 = Android has it, and asks */
    var progress = -1; private set
    var note = ""; private set
    private var checked = false
    private var tried = 0L
    private var question: Intent? = null
    var changed: (() -> Unit)? = null

    fun words() = when {
        progress in 0..99 -> "Downloading: $progress%"
        progress >= 100 -> "Waiting for your OK"
        note.isNotEmpty() -> note
        checking -> "Looking for a new version"
        found != null -> "${found!!.name} is available"
        checked -> "Up to date"
        else -> "OK looks for a new version"
    }

    /** once a day, and an hour after a failure; [force] = the user asks */
    fun check(p: Prefs, force: Boolean = false) {
        if (checking || progress >= 0) return
        if (BuildConfig.APPLICATION_ID.endsWith(".dev")) { if (force) { note = "This is your own build: it has no updates"; changed?.invoke() }; return }
        val t = System.currentTimeMillis(); val up = SystemClock.elapsedRealtime()
        if (force) { if (tried > 0 && up - tried < 15_000) return } else if (tried > 0 && up - tried < 3600_000 || checked && t - p.updateAsked in 0 until DAY) return
        tried = up; checking = true; note = ""; changed?.invoke()
        thread(name = "update") {
            var why = ""
            val l = try { read(get(source).use { it.readBytes().decodeToString() }) } catch (e: Exception) { why = if (e.message == "HTTP 403" || e.message == "HTTP 429") "GitHub is busy: try again in an hour" else "GitHub could not be reached"; Log.w("Aurora", "update: ${e.javaClass.simpleName} ${e.message.orEmpty().take(40)}"); null }
            main.post { checking = false; if (l != null) { found = Versions.pick(l, BuildConfig.VERSION_NAME); checked = true; p.updateAsked = t } else if (force) note = why; changed?.invoke() }
        }
    }

    private fun get(u: String): java.io.InputStream {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 12_000; c.readTimeout = 30_000; c.setRequestProperty("User-Agent", "Aurora/${BuildConfig.VERSION_NAME}")
        if (c.responseCode != 200) { c.disconnect(); throw IOException("HTTP ${c.responseCode}") }
        length = c.contentLengthLong; return c.inputStream
    }
    @Volatile private var length = -1L

    private fun read(json: String): List<Versions.Release> {
        val a = JSONArray(json)
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("draft") }.map { o ->
            val f = o.optJSONArray("assets")?.let { s -> (0 until s.length()).map { s.getJSONObject(it) }.firstOrNull { it.optString("name") == "Aurora.apk" } }
            Versions.Release(o.optString("tag_name"), o.optBoolean("prerelease"), f?.optString("browser_download_url").orEmpty(), f?.optString("digest").orEmpty().removePrefix("sha256:").takeIf { it.length == 64 }.orEmpty(), if (o.isNull("body")) "" else Versions.plain(o.optString("body")))
        }
    }

    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()

    fun install(c: Context) {
        val r = found ?: return; if (progress >= 0) return
        val app = c.applicationContext; progress = 0; note = ""; changed?.invoke()
        thread(name = "update") {
            val file = File(app.cacheDir, "update.apk"); var id = -1; val pi = app.packageManager.packageInstaller
            try {
                val sum = MessageDigest.getInstance("SHA-256"); var got = 0L; var said = 0
                get(r.apk).use { i -> val all = length; file.outputStream().use { o ->
                    val b = ByteArray(1 shl 16)
                    while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); sum.update(b, 0, n); got += n; if (all > 0) { val q = (got * 99 / all).toInt(); if (q >= said + 5) { said = q; main.post { if (progress in 0..99) { progress = q; changed?.invoke() } } } } }
                    if (all > 0 && got != all) throw IOException("cut short")
                } }
                if (r.sha256.isNotEmpty() && sum.digest().joinToString("") { "%02x".format(it) } != r.sha256.lowercase()) throw IOException("not the file GitHub lists")
                id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName); setSize(got) })
                pi.openSession(id).use { s ->
                    s.openWrite("app", 0, got).use { o -> file.inputStream().use { it.copyTo(o) }; s.fsync(o) }
                    main.post { progress = 100; changed?.invoke() }
                    s.commit(PendingIntent.getBroadcast(app, 1, Intent(app, UpdateReceiver::class.java).setAction(STATUS), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender)
                }
            } catch (e: Exception) {
                Log.w("Aurora", "update: $e"); if (id >= 0) try { pi.abandonSession(id) } catch (_: Exception) {}
                main.post { progress = -1; note = "The download failed: try again"; changed?.invoke() }
            } finally { file.delete() }
        }
    }

    /** Android's question again, in case it was left with Home */
    fun ask(c: Context) { val q = question; if (q != null) try { c.startActivity(Intent(q)); return } catch (e: Exception) { Log.w("Aurora", "update: ${e.javaClass.simpleName}") }; drop(c) }
    fun drop(c: Context) {
        question = null; progress = -1; note = ""; val pi = c.packageManager.packageInstaller
        for (s in pi.mySessions) try { pi.abandonSession(s.sessionId) } catch (_: Exception) {}
        changed?.invoke()
    }

    internal fun status(c: Context, i: Intent) {
        val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION") val q = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            question = q; Prefs(c).updating = System.currentTimeMillis()
            try { c.startActivity(q.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Log.w("Aurora", "update: ${e.javaClass.simpleName}") }
        } else {
            question = null; progress = -1; if (s != PackageInstaller.STATUS_SUCCESS) Prefs(c).updating = 0
            note = if (s == PackageInstaller.STATUS_SUCCESS || s == PackageInstaller.STATUS_FAILURE_ABORTED) "" else "Android did not install it"
            Log.i("Aurora", "update: status $s ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}")
        }
        changed?.invoke()
    }
}

class UpdateReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Update.STATUS) Update.status(c.applicationContext, i) } }
