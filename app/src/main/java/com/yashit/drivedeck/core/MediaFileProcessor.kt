package com.yashit.drivedeck.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.yashit.drivedeck.data.PhotoEditConfig
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Safe media import & studio image processing.
 * Protects against corrupt files, OOM bitmaps, and oversized audio files.
 */
object MediaFileProcessor {

    fun importImageFromUri(context: Context, uri: Uri, prefix: String): File? {
        return try {
            val dir = File(context.filesDir, "media").apply { mkdirs() }
            val out = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val raw = input.readBytes()
                val bmp = decodeScaledBitmap(raw, 1280, 720) ?: return null
                FileOutputStream(out).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                }
                bmp.recycle()
            } ?: return null
            out
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeScaledFile(path: String?, maxW: Int = 1280, maxH: Int = 720): Bitmap? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (!f.exists() || f.length() == 0L) return null
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, maxW, maxH)
            opts.inJustDecodeBounds = false
            BitmapFactory.decodeFile(path, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeScaledBitmap(data: ByteArray, maxW: Int, maxH: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, maxW, maxH)
        opts.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    }

    private fun calcSampleSize(w: Int, h: Int, reqW: Int, reqH: Int): Int {
        var sample = 1
        while (w / sample > reqW * 2 || h / sample > reqH * 2) sample *= 2
        return sample
    }

    /** Renders brightness/contrast, zoom/pan, and a seamless ~9% 4-edge alpha feather mask (aspect preserved). */
    fun buildEditedCarBitmap(source: Bitmap, cfg: PhotoEditConfig, outW: Int = 1037, outH: Int = 575): Bitmap {
        // Keep exact source aspect ratio so zero black bars pad the bitmap edges
        val aspect = source.width.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val w = if (outW / aspect <= outH) outW else (outH * aspect).toInt().coerceAtLeast(1)
        val h = if (outW / aspect <= outH) (outW / aspect).toInt().coerceAtLeast(1) else outH

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val c = cfg.contrast.coerceIn(0.5f, 1.8f)
        val b = cfg.brightness.coerceIn(-100f, 100f)
        val t = 128f * (1f - c) + b
        paint.colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    c, 0f, 0f, 0f, t,
                    0f, c, 0f, 0f, t,
                    0f, 0f, c, 0f, t,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )

        val baseScale = (w.toFloat() / source.width.toFloat()) * cfg.zoom.coerceIn(0.6f, 2.5f)
        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postScale(baseScale, baseScale)
            postTranslate(w / 2f + cfg.panX * w, h / 2f + cfg.panY * h)
        }
        canvas.drawBitmap(source, matrix, paint)

        // Optional extra dark vignette
        if (cfg.bgDarken > 0.01f) {
            val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val alpha = (cfg.bgDarken.coerceIn(0f, 1f) * 210).toInt()
            vignettePaint.shader = RadialGradient(
                w / 2f, h * 0.52f, maxOf(w, h) * 0.58f,
                intArrayOf(Color.TRANSPARENT, Color.argb((alpha * 0.25f).toInt(), 0, 0, 0), Color.argb(alpha, 0, 0, 0)),
                floatArrayOf(0.42f, 0.74f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vignettePaint)
        }

        // Seamless ~8-12% alpha feather mask on ALL FOUR edges (top, bottom, left, right)
        // Guarantees zero hard rectangle edge against the navy cockpit background!
        val edgePct = cfg.bgBlurEdge.coerceIn(0.08f, 0.22f)
        val feather = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        val fw = w * edgePct
        val fh = h * edgePct
        // Left & Right horizontal fade
        feather.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.WHITE, Color.TRANSPARENT),
            floatArrayOf(0f, fw / w, 1f - fw / w, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), feather)
        // Top & Bottom vertical fade
        feather.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.WHITE, Color.TRANSPARENT),
            floatArrayOf(0f, fh / h, 1f - fh / h, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), feather)
        return bmp
    }

    data class AudioImportResult(
        val file: File,
        val durationMs: Int,
        val normalizeGain: Float
    )

    fun importAudioFromUri(context: Context, uri: Uri): AudioImportResult? {
        return try {
            val dir = File(context.filesDir, "media").apply { mkdirs() }
            val out = File(dir, "welcome_${System.currentTimeMillis()}.audio")
            context.contentResolver.openInputStream(uri)?.use { ins ->
                FileOutputStream(out).use { fos ->
                    ins.copyTo(fos)
                }
            } ?: return null

            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(out.absolutePath)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0
            retriever.release()
            if (durMs <= 100) {
                out.delete()
                return null
            }
            val normGain = computeSafeNormalizeGain(out.absolutePath)
            AudioImportResult(out, durMs.coerceAtMost(20_000), normGain)
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeSafeNormalizeGain(path: String): Float {
        return try {
            val ex = MediaExtractor()
            ex.setDataSource(path)
            var audioTrack = -1
            for (i in 0 until ex.trackCount) {
                val fmt = ex.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audioTrack = i
                    break
                }
            }
            if (audioTrack < 0) { ex.release(); return 0.9f }
            ex.selectTrack(audioTrack)
            val buf = ByteBuffer.allocate(8192)
            var peak = 1
            var reads = 0
            while (reads < 20) {
                val n = ex.readSampleData(buf, 0)
                if (n <= 0) break
                for (i in 0 until n - 1 step 4) {
                    val sample = ((buf.get(i + 1).toInt() shl 8) or (buf.get(i).toInt() and 0xFF)).toShort().toInt()
                    val a = abs(sample)
                    if (a > peak) peak = a
                }
                ex.advance()
                reads++
            }
            ex.release()
            // Conservative loudness scaling factor in [0.45..1.0]
            val ratio = (24000f / peak.toFloat()).coerceIn(0.45f, 1.0f)
            ratio
        } catch (_: Throwable) {
            0.9f
        }
    }
}
