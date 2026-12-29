package com.yashit.drivedeck.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Self-contained one-time local-network HTTP server for phone-to-head-unit QR upload.
 *  - Runs ONLY while the QR Upload screen is open.
 *  - Uses a random 16-byte hex token.
 *  - Expires automatically after 1 successful upload OR 5 minutes.
 *  - Zero cloud, zero external dependencies.
 */
class QrUploadServer(
    private val context: Context,
    private val acceptAudio: Boolean = false,
    private val expiryMinutes: Int = 5,
    private val onUploadSaved: (File, isAudio: Boolean) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var thread: Thread? = null

    val token: String = generateToken()
    var port: Int = 0
        private set
    var expiresAtMs: Long = 0L
        private set
    var uploadUrl: String = ""
        private set

    fun start(): Boolean {
        if (running.get()) return true
        return try {
            val ip = findLocalIpv4() ?: "127.0.0.1"
            val ss = ServerSocket(0)
            ss.soTimeout = 1000
            serverSocket = ss
            port = ss.localPort
            expiresAtMs = System.currentTimeMillis() + expiryMinutes * 60_000L
            uploadUrl = "http://$ip:$port/upload/$token"
            running.set(true)

            thread = Thread {
                try {
                    while (running.get() && System.currentTimeMillis() < expiresAtMs) {
                        val client = try {
                            ss.accept()
                        } catch (_: java.net.SocketTimeoutException) {
                            continue
                        }
                        handleClient(client)
                    }
                } catch (_: Throwable) {
                } finally {
                    stop()
                }
            }.apply {
                isDaemon = true
                name = "DriveDeck-QrUpload"
                start()
            }
            onStatus("Waiting for phone on same Wi-Fi/hotspot…")
            true
        } catch (e: Throwable) {
            onStatus("Could not start local server: ${e.message}")
            false
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 15_000
            val input = BufferedInputStream(sock.getInputStream())
            val output = sock.getOutputStream()

            val headerBytes = readUntilHeaderEnd(input) ?: return
            val headerText = headerBytes.toString(Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            if (lines.isEmpty()) return
            val reqParts = lines[0].split(" ")
            if (reqParts.size < 2) return
            val method = reqParts[0]
            val path = reqParts[1].substringBefore("?")

            if (path != "/upload/$token") {
                sendHtml(output, "403 Forbidden", "<h2>Link expired or invalid</h2><p>Re-open QR Upload on DriveDeck.</p>")
                return
            }

            if (method == "GET") {
                val acceptAttr = if (acceptAudio) "audio/*,image/*" else "image/*"
                val label = if (acceptAudio) "Select car photo or welcome audio (≤20s)" else "Select your car studio photo"
                val html = """
                    <!DOCTYPE html>
                    <html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                    <title>DriveDeck Upload</title>
                    <style>
                    body{background:#050608;color:#f5f7fa;font-family:-apple-system,sans-serif;padding:24px;text-align:center;}
                    .card{background:#0e1117;border:1px solid #232a38;border-radius:20px;padding:24px;max-width:420px;margin:auto;}
                    input[type=file]{width:100%;margin:18px 0;color:#9aa6b8;}
                    button{background:#e5252a;color:#fff;border:0;border-radius:14px;padding:14px 24px;font-size:16px;font-weight:600;width:100%;}
                    p{color:#9aa6b8;font-size:13px;}
                    </style></head><body><div class="card">
                    <h2>DriveDeck One-Time Upload</h2>
                    <p>$label. Transfers directly over local Wi-Fi — no cloud, expires after upload.</p>
                    <form method="POST" action="/upload/$token" enctype="multipart/form-data">
                    <input type="file" name="file" accept="$acceptAttr" required>
                    <button type="submit">Send to Head Unit</button>
                    </form></div></body></html>
                """.trimIndent()
                sendHtml(output, "200 OK", html)
                return
            }

            if (method == "POST") {
                val headers = lines.drop(1).mapNotNull { l ->
                    val idx = l.indexOf(':')
                    if (idx > 0) l.substring(0, idx).trim().lowercase() to l.substring(idx + 1).trim() else null
                }.toMap()
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                if (contentLength <= 0 || contentLength > MAX_UPLOAD_BYTES) {
                    sendHtml(output, "413 Payload Too Large", "<h2>File too large (max 15 MB)</h2>")
                    return
                }
                val contentType = headers["content-type"] ?: ""
                val boundary = Regex("boundary=([^;]+)").find(contentType)?.groupValues?.get(1)?.trim('"')
                if (boundary.isNullOrBlank()) {
                    sendHtml(output, "400 Bad Request", "<h2>Unsupported upload format</h2>")
                    return
                }

                val body = readExact(input, contentLength)
                val extracted = extractMultipartFile(body, boundary)
                if (extracted == null) {
                    sendHtml(output, "400 Bad Request", "<h2>No file found in upload</h2>")
                    return
                }

                val (filename, fileBytes) = extracted
                val ext = filename.substringAfterLast('.', "").lowercase()
                val isAudio = ext in setOf("mp3", "m4a", "wav", "ogg", "opus")
                val safeExt = when {
                    isAudio && acceptAudio -> ext
                    ext in setOf("jpg", "jpeg", "png", "webp") -> ext
                    else -> "jpg"
                }
                val dir = File(context.filesDir, "media").apply { mkdirs() }
                val outFile = File(dir, "qr_${System.currentTimeMillis()}.$safeExt")
                outFile.writeBytes(fileBytes)

                sendHtml(
                    output,
                    "200 OK",
                    "<html><body style='background:#050608;color:#f5f7fa;font-family:sans-serif;text-align:center;padding:40px;'><h2>Sent to DriveDeck!</h2><p style='color:#9aa6b8;'>You can close this tab. This one-time link is now expired.</p></body></html>"
                )
                onStatus("Received $filename — link expired.")
                onUploadSaved(outFile, isAudio)
                stop()
            }
        }
    }

    private fun sendHtml(output: OutputStream, status: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.ISO_8859_1))
        output.write(bytes)
        output.flush()
    }

    private fun readUntilHeaderEnd(input: BufferedInputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var state = 0
        while (out.size() < 16384) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return out.toByteArray()
                else -> 0
            }
        }
        return null
    }

    private fun readExact(input: BufferedInputStream, len: Int): ByteArray {
        val out = ByteArray(len)
        var pos = 0
        while (pos < len) {
            val r = input.read(out, pos, len - pos)
            if (r < 0) break
            pos += r
        }
        return out
    }

    private fun extractMultipartFile(body: ByteArray, boundary: String): Pair<String, ByteArray>? {
        val latin = body.toString(Charsets.ISO_8859_1)
        val marker = "--$boundary"
        val start = latin.indexOf(marker)
        if (start < 0) return null
        val partHeaderEnd = latin.indexOf("\r\n\r\n", start)
        if (partHeaderEnd < 0) return null
        val partHeader = latin.substring(start, partHeaderEnd)
        val filename = Regex("filename=\"([^\"]+)\"").find(partHeader)?.groupValues?.get(1) ?: "upload.jpg"
        val dataStart = partHeaderEnd + 4
        val nextBoundary = latin.indexOf("\r\n$marker", dataStart)
        if (nextBoundary <= dataStart) return null
        val fileBytes = body.copyOfRange(dataStart, nextBoundary)
        return filename to fileBytes
    }

    companion object {
        private const val MAX_UPLOAD_BYTES = 15 * 1024 * 1024

        private fun generateToken(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun findLocalIpv4(): String? {
            return try {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
                for (iface in ifaces) {
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in iface.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return addr.hostAddress
                        }
                    }
                }
                null
            } catch (_: Throwable) {
                null
            }
        }

        fun renderQrBitmap(text: String, sizePx: Int = 360): Bitmap {
            val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
            return bmp
        }
    }
}
