package dev.abhibansal.freeisland

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.SystemClock
import android.view.KeyEvent

/** Follows the active media session and reports the song to the island as [Event.Media]. */
class MediaWatcher(
    private val context: Context,
    private val handler: Handler,
    private val prefs: Prefs,
    private val accentFor: (Live) -> Int?,
    private val on: (Event) -> Unit,
) {
    var controller: MediaController? = null
        private set

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> pickController(list.orEmpty()) }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = update()
        override fun onMetadataChanged(metadata: MediaMetadata?) = update()
        override fun onSessionDestroyed() { controller = null; update() }
    }

    fun setup() {
        val msm = context.getSystemService(MediaSessionManager::class.java)
        val comp = ComponentName(context, IslandListener::class.java)
        try {
            msm.removeOnActiveSessionsChangedListener(sessionsListener)
            msm.addOnActiveSessionsChangedListener(sessionsListener, comp, handler)
            pickController(msm.getActiveSessions(comp))
        } catch (_: SecurityException) {
            // No notification access yet; IslandListener calls onListenerReady once granted.
        }
    }

    private fun pickController(list: List<MediaController>) {
        val titled = list.filter { !it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() }
        val pick = titled.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: titled.firstOrNull() ?: list.firstOrNull()
        if (pick?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(mediaCallback)
            controller = pick
            pick?.registerCallback(mediaCallback, handler)
        }
        update()
    }

    fun update() {
        val c = controller
        val md = c?.metadata
        val st = c?.playbackState
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.description?.title
        // Apps keep idle sessions with no track (Google app, assistants); those are not music.
        if (!prefs.media || c == null || md == null || title.isNullOrBlank()) return on(Event.Media(null, show = false))
        val playing = st?.state == PlaybackState.STATE_PLAYING || st?.state == PlaybackState.STATE_BUFFERING
        val art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val icon = runCatching { context.packageManager.getApplicationIcon(c.packageName) }.getOrNull()
        val base = Live(
            key = Island.MEDIA_KEY,
            kind = Kind.MEDIA,
            pkg = c.packageName,
            icon = icon,
            title = title,
            text = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: md.description.subtitle,
            art = art,
            playing = playing,
            durationMs = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
            positionMs = st?.position ?: 0L,
            positionAt = st?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            speed = st?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            contentIntent = c.sessionActivity,
        )
        on(Event.Media(base.copy(accent = accentFor(base)), show = playing || prefs.keepPaused))
    }

    /** Runs a transport command ("prev", "next", "playpause") on the song in the island. */
    fun command(cmd: String) {
        val c = controller
        val t = c?.transportControls
        when (cmd) {
            "prev" -> t?.skipToPrevious()
            "next" -> t?.skipToNext()
            "playpause" -> if (t == null) {
                val am = context.getSystemService(AudioManager::class.java)
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            } else if (c.playbackState?.state == PlaybackState.STATE_PLAYING) t.pause() else t.play()
        }
    }

    fun release() {
        runCatching { context.getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsListener) }
        controller?.unregisterCallback(mediaCallback)
    }
}
