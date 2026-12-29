package com.yashit.drivedeck.core

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import com.yashit.drivedeck.data.MediaState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * NotificationListenerService enabling local-only reading of active MediaSessions
 * (CarLetter, Bluetooth Audio, Spotify, etc.). Does NOT read, store, or transmit notifications.
 */
class SongInfoListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instance = null
    }

    companion object {
        @Volatile
        var instance: SongInfoListenerService? = null
    }
}

/**
 * Bridges active Android MediaSessions into a crisp UI StateFlow + safe transport controls.
 * Falls back gracefully to media key events if song-info permission is not granted.
 */
class MediaControllerHub(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(MediaState(hasPermission = isNotificationAccessEnabled()))
    val state: StateFlow<MediaState> = _state.asStateFlow()

    private var activeController: MediaController? = null
    private var attached = false

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishFromActive()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishFromActive()
        override fun onSessionDestroyed() {
            activeController = null
            refreshActiveSession()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            val perm = isNotificationAccessEnabled()
            if (perm) {
                if (activeController == null) {
                    refreshActiveSession()
                } else {
                    publishFromActive()
                }
            } else {
                _state.value = _state.value.copy(
                    hasPermission = false,
                    sourceLabel = if (_state.value.sourceLabel == "No active player") "Song-info permission off" else _state.value.sourceLabel
                )
            }
            handler.postDelayed(this, 1000L)
        }
    }

    fun isNotificationAccessEnabled(): Boolean {
        return try {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val target = ComponentName(context, SongInfoListenerService::class.java).flattenToString()
            flat.contains(target) || flat.contains(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun start() {
        if (attached) return
        attached = true
        refreshActiveSession()
        handler.postDelayed(pollRunnable, 1000L)
    }

    fun stop() {
        attached = false
        handler.removeCallbacks(pollRunnable)
        detachController()
    }

    fun refreshActiveSession() {
        val perm = isNotificationAccessEnabled()
        if (!perm) {
            detachController()
            _state.value = MediaState(
                title = "No song info permission",
                artist = "Tap to allow in Settings — controls still work",
                sourceLabel = "Permission needed",
                hasPermission = false
            )
            return
        }

        try {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            val component = ComponentName(context, SongInfoListenerService::class.java)
            val controllers = msm.getActiveSessions(component)
            if (controllers.isNullOrEmpty()) {
                detachController()
                _state.value = MediaState(
                    title = "No music playing",
                    artist = "Open CarLetter or Bluetooth audio",
                    sourceLabel = "Waiting for player",
                    hasPermission = true
                )
                return
            }

            // Prefer actively playing controller, otherwise first available
            val chosen = controllers.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: controllers.first()

            if (activeController?.sessionToken != chosen.sessionToken) {
                detachController()
                activeController = chosen
                chosen.registerCallback(callback, handler)
            }
            publishFromActive()
        } catch (_: SecurityException) {
            detachController()
            _state.value = MediaState(
                title = "Song info locked",
                artist = "Enable DriveDeck in Notification Access",
                sourceLabel = "Permission needed",
                hasPermission = false
            )
        } catch (_: Throwable) {
            // Never crash on vendor MediaSession quirks
        }
    }

    private fun publishFromActive() {
        val ctrl = activeController ?: return
        val meta = runCatching { ctrl.metadata }.getOrNull()
        val pb = runCatching { ctrl.playbackState }.getOrNull()
        val pkg = ctrl.packageName
        val label = appLabelFor(pkg)
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Playing via $label"
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ?: label
        val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val isPlaying = pb?.state == PlaybackState.STATE_PLAYING
        val pos = if (pb != null) {
            var p = pb.position
            if (isPlaying && pb.lastPositionUpdateTime > 0) {
                val delta = SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime
                p += (delta * pb.playbackSpeed).toLong().coerceAtLeast(0L)
            }
            if (duration > 0) p.coerceIn(0L, duration) else p.coerceAtLeast(0L)
        } else 0L

        _state.value = MediaState(
            title = title,
            artist = artist,
            albumArt = art,
            sourcePackage = pkg,
            sourceLabel = label,
            isPlaying = isPlaying,
            positionMs = pos,
            durationMs = duration,
            hasPermission = true
        )
    }

    fun playPause() {
        val ctrl = activeController
        if (ctrl != null) {
            val isPlaying = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
            runCatching {
                if (isPlaying) ctrl.transportControls.pause() else ctrl.transportControls.play()
            }.onFailure { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        } else {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
    }

    fun next() {
        val ctrl = activeController
        if (ctrl != null) {
            runCatching { ctrl.transportControls.skipToNext() }
                .onFailure { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }
        } else {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }

    fun prev() {
        val ctrl = activeController
        if (ctrl != null) {
            runCatching { ctrl.transportControls.skipToPrevious() }
                .onFailure { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        } else {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    fun seekTo(positionMs: Long) {
        activeController?.let {
            runCatching { it.transportControls.seekTo(positionMs) }
        }
    }

    fun getMusicVolume(): Pair<Int, Int> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0 to 15
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) to am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    fun setMusicVolume(level: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, level.coerceIn(0, max), 0) }
    }

    private fun sendMediaKey(keyCode: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    private fun appLabelFor(pkg: String): String {
        if (pkg == "com.carletter.car") return "CarLetter"
        return try {
            val pm = context.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            pkg.substringAfterLast('.')
        }
    }

    private fun detachController() {
        activeController?.let { runCatching { it.unregisterCallback(callback) } }
        activeController = null
    }
}
