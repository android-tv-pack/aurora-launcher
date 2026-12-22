package io.github.android_tv_pack.aurora

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Home opens Aurora; Home held opens the TV's own home screen. The TV's home screen also comes up without the key
 * (after a start, or when an app is left with Back): then Aurora takes its place, unless it was asked for by holding.
 */
class HomeKey : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var own: ComponentName? = null
    private var held = false
    private var asked = false
    private val opened = ArrayDeque<Long>()
    private val hold = Runnable { held = true; ownHome() }

    override fun onServiceConnected() {
        own = packageManager.resolveActivity(home(), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.let { ComponentName(it.packageName, it.name) }?.takeIf { it.packageName != packageName }
        val p = Prefs(this); val asked = p.updating
        // Android can connect this service again at any time: only a finished update counts, and a start of the TV counts once
        val updated = asked > 0 && try { packageManager.getPackageInfo(packageName, 0).lastUpdateTime >= asked } catch (_: Exception) { false }; if (updated) p.updating = 0
        val boot = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0); val started = SystemClock.elapsedRealtime() < 180_000 && boot != p.boot; if (started) p.boot = boot
        if (!MainActivity.shown && (updated || started)) aurora()   // after an update, and when the TV has just been started
    }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_HOME) return false
        if (e.action == KeyEvent.ACTION_DOWN) { if (e.repeatCount == 0) { held = false; main.removeCallbacks(hold); main.postDelayed(hold, 650) } }
        else { main.removeCallbacks(hold); if (!held && !e.isCanceled) { asked = false; aurora() } }
        return true
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val p = e.packageName?.toString() ?: return; val o = own ?: return
        if (p == o.packageName) { if (!asked && e.className == o.className) take() }
        else if (p == packageName) asked = false
    }
    override fun onInterrupt() {}

    /** never fights: after four times within ten seconds the TV's home screen stays */
    private fun take() {
        val t = SystemClock.elapsedRealtime(); while (opened.isNotEmpty() && t - opened.first() > 10_000) opened.removeFirst()
        if (opened.size >= 4) { Log.w("Aurora", "home: the TV's own screen keeps coming back, left alone"); return }
        opened.addLast(t); aurora()
    }
    private fun home() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    private fun aurora() = go(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
    private fun ownHome() { val o = own ?: return; asked = true; go(home().setComponent(o)) }
    private fun go(i: Intent) { try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Log.w("Aurora", "home: ${e.javaClass.simpleName}") } }

    companion object {
        /**
         * Android 13 and later keep this switch off for apps that were installed by opening a file. On a TV it then looks
         * as if it could be turned on, and stays off. Apps installed by a store, another app or adb are not affected.
         */
        fun blocked(c: Context): Boolean = android.os.Build.VERSION.SDK_INT >= 33 && !allowed(c) && try {
            c.packageManager.getInstallSourceInfo(c.packageName).packageSource.let { it == android.content.pm.PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE || it == android.content.pm.PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE }
        } catch (_: Exception) { false }

        fun allowed(c: Context): Boolean {
            val me = ComponentName(c, HomeKey::class.java)
            return Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
