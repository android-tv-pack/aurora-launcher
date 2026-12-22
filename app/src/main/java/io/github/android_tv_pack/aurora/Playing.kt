package io.github.android_tv_pack.aurora

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService

/** Android shows media sessions only to an app with this (empty) service allowed. */
class PlayingListener : NotificationListenerService()

/** What plays on the device, in whatever app. */
class Playing(private val c: Context, private val changed: () -> Unit) {
    private val m = c.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val me = ComponentName(c, PlayingListener::class.java)
    private var list: List<MediaController> = emptyList()
    private var on = false
    private val back = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(s: PlaybackState?) = changed()
        override fun onMetadataChanged(d: MediaMetadata?) = changed()
        override fun onSessionDestroyed() = changed()
    }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { take(it.orEmpty()) }

    val allowed: Boolean get() = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
    val now: MediaController? get() = list.filter { it.metadata != null && title(it).isNotEmpty() && it.playbackState?.state.let { s -> s != null && s != PlaybackState.STATE_NONE && s != PlaybackState.STATE_STOPPED && s != PlaybackState.STATE_ERROR } }.maxByOrNull { if (playing(it)) 1 else 0 }
    fun playing(c: MediaController) = c.playbackState?.state.let { it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING }
    fun title(c: MediaController): String = c.metadata?.let { it.getString(MediaMetadata.METADATA_KEY_TITLE) ?: it.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) }.orEmpty()
    fun by(c: MediaController): String = c.metadata?.let { it.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: it.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) }.orEmpty()
    fun cover(c: MediaController): Bitmap? = c.metadata?.let { it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: it.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: it.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) }

    private fun take(l: List<MediaController>) { list.forEach { it.unregisterCallback(back) }; list = l; l.forEach { it.registerCallback(back) }; changed() }
    fun start() { if (on || !allowed) return; try { m.addOnActiveSessionsChangedListener(sessions, me); on = true; take(m.getActiveSessions(me)) } catch (_: SecurityException) { on = false } }
    fun stop() { if (!on) return; on = false; m.removeOnActiveSessionsChangedListener(sessions); list.forEach { it.unregisterCallback(back) }; list = emptyList() }
}
