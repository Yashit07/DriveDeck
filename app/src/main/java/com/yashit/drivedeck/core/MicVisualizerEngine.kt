package com.yashit.drivedeck.core

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.sqrt

/**
 * STRICTLY opt-in, Music-screen-only local beat energy analyzer.
 *  - NEVER started automatically.
 *  - NEVER records to disk or sends anything over network.
 *  - Immediately stopped & released when leaving the Music screen.
 */
class MicVisualizerEngine(
    private val onEnergyLevel: (bass: Float, mid: Float, treble: Float) -> Unit
) {
    @Volatile
    private var running = false
    private var thread: Thread? = null
    private var audioRecord: AudioRecord? = null

    val isRunning: Boolean get() = running

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (_: Throwable) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { rec.release() }
            return false
        }
        audioRecord = rec
        running = true
        thread = Thread {
            val buf = ShortArray(512)
            try {
                rec.startRecording()
                while (running) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 16) {
                        var sumLow = 0.0
                        var sumMid = 0.0
                        var sumHigh = 0.0
                        var prev = buf[0].toInt()
                        var prev2 = prev
                        for (i in 0 until read) {
                            val s = buf[i].toDouble()
                            sumLow += s * s
                            val d1 = (buf[i].toInt() - prev).toDouble()
                            sumMid += d1 * d1
                            val d2 = (buf[i].toInt() - 2 * prev + prev2).toDouble()
                            sumHigh += d2 * d2
                            prev2 = prev
                            prev = buf[i].toInt()
                        }
                        val bass = (sqrt(sumLow / read) / 5000.0).toFloat().coerceIn(0f, 1f)
                        val mid = (sqrt(sumMid / read) / 4200.0).toFloat().coerceIn(0f, 1f)
                        val treble = (sqrt(sumHigh / read) / 5500.0).toFloat().coerceIn(0f, 1f)
                        onEnergyLevel(bass, mid, treble)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { rec.stop() }
                runCatching { rec.release() }
                if (audioRecord === rec) audioRecord = null
                running = false
            }
        }.apply {
            isDaemon = true
            name = "DriveDeck-MicEnergy"
            start()
        }
        return true
    }

    fun stop() {
        running = false
        thread?.join(300)
        thread = null
        audioRecord?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        audioRecord = null
    }
}
