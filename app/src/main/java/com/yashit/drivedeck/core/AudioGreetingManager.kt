package com.yashit.drivedeck.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import com.yashit.drivedeck.R
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.data.SoundType
import java.io.File
import java.util.Locale

/**
 * Plays welcome/goodbye sounds OVER music without requesting audio focus (never pauses music!).
 * Supports synthesized warm chime, airline two-tone, offline TTS (with honest missing-voice check),
 * and user-imported audio up to 20s with trim, fade-in/out, and peak loudness normalization.
 */
class AudioGreetingManager(
    private val context: Context,
    private val prefs: PrefsStore
) {
    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsVoiceAvailable = false
    private var ttsInitAttempted = false
    private var fadeRunnable: Runnable? = null

    val isTtsReady: Boolean get() = ttsReady
    val hasOfflineTtsVoice: Boolean get() = ttsVoiceAvailable

    fun ensureTtsInitialized(onReady: ((available: Boolean, statusMsg: String) -> Unit)? = null) {
        if (ttsInitAttempted) {
            onReady?.invoke(ttsVoiceAvailable, ttsStatusMessage())
            return
        }
        ttsInitAttempted = true
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val res = tts?.setLanguage(Locale.getDefault()) ?: TextToSpeech.LANG_NOT_SUPPORTED
                    ttsReady = true
                    ttsVoiceAvailable = res != TextToSpeech.LANG_MISSING_DATA &&
                        res != TextToSpeech.LANG_NOT_SUPPORTED
                } else {
                    ttsReady = false
                    ttsVoiceAvailable = false
                }
                handler.post { onReady?.invoke(ttsVoiceAvailable, ttsStatusMessage()) }
            }
        } catch (_: Throwable) {
            ttsReady = false
            ttsVoiceAvailable = false
            onReady?.invoke(false, "Text-to-speech engine unavailable on this unit.")
        }
    }

    fun ttsStatusMessage(): String = when {
        !ttsInitAttempted -> "TTS not checked yet (tap Test to check offline voices)."
        !ttsReady -> "No TTS engine installed on this head unit. Greeting will display as text."
        !ttsVoiceAvailable -> "TTS voice data missing for ${Locale.getDefault().displayLanguage}. Greeting will display as text."
        else -> "Offline TTS ready (${Locale.getDefault().displayLanguage})."
    }

    /** Returns null if allowed to play, or a plain-words reason if muted/skipped. */
    fun checkPlaybackGuard(): String? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (prefs.muteGreetingDuringCall && am != null) {
            val mode = am.mode
            if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE) {
                return "Muted during active phone call."
            }
        }
        if (prefs.muteGreetingDuringMedia && am != null && am.isMusicActive) {
            return "Muted because media is playing."
        }
        return null
    }

    fun shouldGreetForStart(isColdBoot: Boolean): Boolean {
        if (!prefs.welcomeEnabled) return false
        if (isColdBoot && !prefs.greetOnColdBoot) return false
        if (!isColdBoot && !prefs.greetOnWake) return false
        val gapMs = prefs.greetingMinGapMin * 60_000L
        val elapsed = System.currentTimeMillis() - prefs.lastGreetingTimeMs
        if (gapMs > 0 && prefs.lastGreetingTimeMs > 0 && elapsed < gapMs) return false
        return true
    }

    fun markGreetingPlayed() {
        prefs.lastGreetingTimeMs = System.currentTimeMillis()
    }

    /**
     * Plays configured welcome sound without pausing background music.
     * Callback receives optional plain-words notice if TTS voice is missing or custom audio fell back.
     */
    fun playWelcome(
        overrideType: SoundType? = null,
        bypassMuteGuard: Boolean = false,
        onNotice: ((String) -> Unit)? = null
    ) {
        if (!bypassMuteGuard) {
            checkPlaybackGuard()?.let {
                onNotice?.invoke(it)
                return
            }
        }
        stop()
        val type = overrideType ?: prefs.soundType
        val vol = prefs.greetingVolume.coerceIn(0f, 1f)
        if (vol <= 0.01f) return

        when (type) {
            SoundType.CHIME -> playRawRes(R.raw.welcome_chime, vol)
            SoundType.AIRLINE_GREETING -> playRawRes(R.raw.airline_greeting, vol)
            SoundType.SPOKEN_WELCOME -> playSpoken(prefs.greetingText, vol, onNotice)
            SoundType.CUSTOM_AUDIO -> {
                val path = prefs.customAudioPath
                if (path.isNullOrBlank() || !File(path).exists()) {
                    onNotice?.invoke("Custom audio file missing — playing default chime instead.")
                    playRawRes(R.raw.welcome_chime, vol)
                } else {
                    playCustomAudio(
                        path = path,
                        baseVol = (vol * prefs.customAudioNormalizeGain).coerceIn(0f, 1f),
                        trimStartMs = prefs.customAudioTrimStartMs,
                        trimEndMs = prefs.customAudioTrimEndMs,
                        fadeMs = prefs.customAudioFadeMs,
                        onError = {
                            onNotice?.invoke("Custom audio could not be decoded — playing default chime.")
                            playRawRes(R.raw.welcome_chime, vol)
                        }
                    )
                }
            }
        }
    }

    fun playGoodbye(onNotice: ((String) -> Unit)? = null) {
        if (checkPlaybackGuard() != null) return
        stop()
        val vol = (prefs.greetingVolume * 0.72f).coerceIn(0f, 1f)
        if (vol <= 0.01f) return
        playRawRes(R.raw.goodbye_chime, vol)
    }

    private fun playSpoken(text: String, vol: Float, onNotice: ((String) -> Unit)?) {
        // Gentle chime lead-in without stealing focus, then offline TTS
        ensureTtsInitialized { available, msg ->
            if (!available) {
                onNotice?.invoke("$msg Showing text: \"$text\"")
                playRawRes(R.raw.welcome_chime, vol * 0.7f)
                return@ensureTtsInitialized
            }
            try {
                val attrs = sonificationAttributes()
                tts?.setAudioAttributes(attrs)
                val params = android.os.Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, vol)
                }
                val speakText = text.ifBlank { "Welcome back, ${prefs.driverName}" }
                tts?.speak(speakText, TextToSpeech.QUEUE_FLUSH, params, "drivedeck_welcome")
            } catch (_: Throwable) {
                onNotice?.invoke("Offline TTS failed — showing text instead.")
                playRawRes(R.raw.welcome_chime, vol * 0.7f)
            }
        }
    }

    private fun playRawRes(resId: Int, vol: Float) {
        try {
            val afd = context.resources.openRawResourceFd(resId) ?: return
            val mp = MediaPlayer()
            mp.setAudioAttributes(sonificationAttributes())
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setVolume(vol, vol)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { releasePlayer(it) }
            mp.setOnErrorListener { player, _, _ ->
                releasePlayer(player)
                true
            }
            mediaPlayer = mp
            mp.prepareAsync()
        } catch (_: Throwable) {
            stop()
        }
    }

    private fun playCustomAudio(
        path: String,
        baseVol: Float,
        trimStartMs: Int,
        trimEndMs: Int,
        fadeMs: Int,
        onError: () -> Unit
    ) {
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(sonificationAttributes())
            mp.setDataSource(path)
            mp.setVolume(if (fadeMs > 0) 0.05f else baseVol, if (fadeMs > 0) 0.05f else baseVol)
            mp.setOnPreparedListener { player ->
                val maxDur = player.duration.coerceAtMost(20_000)
                val start = trimStartMs.coerceIn(0, (maxDur - 300).coerceAtLeast(0))
                val end = trimEndMs.coerceIn(start + 300, maxDur.coerceAtLeast(start + 300))
                if (start > 0) player.seekTo(start)
                player.start()
                startFadeEnvelope(player, baseVol, end - start, fadeMs)
            }
            mp.setOnCompletionListener { releasePlayer(it) }
            mp.setOnErrorListener { player, _, _ ->
                releasePlayer(player)
                onError()
                true
            }
            mediaPlayer = mp
            mp.prepareAsync()
        } catch (_: Throwable) {
            stop()
            onError()
        }
    }

    private fun startFadeEnvelope(player: MediaPlayer, targetVol: Float, playLenMs: Int, fadeMs: Int) {
        val startAt = System.currentTimeMillis()
        val safeFade = fadeMs.coerceAtMost(playLenMs / 2)
        val tick = object : Runnable {
            override fun run() {
                if (mediaPlayer !== player) return
                val elapsed = (System.currentTimeMillis() - startAt).toInt()
                if (elapsed >= playLenMs) {
                    releasePlayer(player)
                    return
                }
                val gain = when {
                    safeFade > 0 && elapsed < safeFade -> elapsed.toFloat() / safeFade
                    safeFade > 0 && elapsed > playLenMs - safeFade ->
                        ((playLenMs - elapsed).toFloat() / safeFade).coerceAtLeast(0f)
                    else -> 1f
                }
                val v = (targetVol * gain).coerceIn(0f, 1f)
                runCatching { player.setVolume(v, v) }
                handler.postDelayed(this, 40L)
            }
        }
        fadeRunnable = tick
        handler.post(tick)
    }

    private fun sonificationAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    private fun releasePlayer(mp: MediaPlayer) {
        fadeRunnable?.let { handler.removeCallbacks(it) }
        fadeRunnable = null
        runCatching {
            if (mp.isPlaying) mp.stop()
            mp.release()
        }
        if (mediaPlayer === mp) mediaPlayer = null
    }

    fun stop() {
        fadeRunnable?.let { handler.removeCallbacks(it) }
        fadeRunnable = null
        mediaPlayer?.let { releasePlayer(it) }
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }
}
