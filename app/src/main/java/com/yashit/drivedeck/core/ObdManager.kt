package com.yashit.drivedeck.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.yashit.drivedeck.R
import com.yashit.drivedeck.data.DtcDictionary
import com.yashit.drivedeck.data.ObdSnapshot
import com.yashit.drivedeck.data.ObdState
import com.yashit.drivedeck.data.PrefsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

/**
 * Pluggable ELM327 data source — lets unit tests and debug verification inject a
 * FakeElm327Source without any real adapter, while production release builds only ever
 * read real ELM327 Bluetooth/Wi-Fi responses and never invent numbers.
 */
interface ObdDataSource {
    val label: String
    val isSimulated: Boolean
    @Throws(IOException::class)
    fun connect()
    @Throws(IOException::class)
    fun sendCommand(cmd: String): String
    fun disconnect()
}

/** Pure ELM327 protocol parsers — unit tested directly! */
object Elm327Parser {
    private fun extractBytes(raw: String, modePlus40: String, pid: String? = null): List<Int>? {
        val clean = raw.uppercase()
            .replace(">", " ")
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
        if (clean.contains("NO DATA") || clean.contains("UNABLE") || clean.contains("ERROR") || clean.contains("?")) {
            return null
        }
        val tokens = clean.split(Regex("\\s+")).filter { it.matches(Regex("[0-9A-F]{2}")) }
        val targetIdx = if (pid != null) {
            tokens.indices.firstOrNull { i ->
                tokens[i] == modePlus40 && i + 1 < tokens.size && tokens[i + 1] == pid
            } ?: return null
        } else {
            tokens.indexOf(modePlus40).takeIf { it >= 0 } ?: return null
        }
        val start = targetIdx + if (pid != null) 2 else 1
        return tokens.drop(start).map { it.toInt(16) }
    }

    fun parseRpm(raw: String): Int? {
        val b = extractBytes(raw, "41", "0C") ?: return null
        if (b.size < 2) return null
        return ((b[0] * 256) + b[1]) / 4
    }

    fun parseCoolantC(raw: String): Int? {
        val b = extractBytes(raw, "41", "05") ?: return null
        if (b.isEmpty()) return null
        return b[0] - 40
    }

    fun parseSpeedKmh(raw: String): Int? {
        val b = extractBytes(raw, "41", "0D") ?: return null
        if (b.isEmpty()) return null
        return b[0]
    }

    fun parseEngineLoadPct(raw: String): Int? {
        val b = extractBytes(raw, "41", "04") ?: return null
        if (b.isEmpty()) return null
        return ((b[0] * 100) / 255).coerceIn(0, 100)
    }

    fun parseFuelPct(raw: String): Int? {
        val b = extractBytes(raw, "41", "2F") ?: return null
        if (b.isEmpty()) return null
        return ((b[0] * 100) / 255).coerceIn(0, 100)
    }

    fun parseControlModuleVoltage(raw: String): Double? {
        val b = extractBytes(raw, "41", "42") ?: return null
        if (b.size < 2) return null
        val v = ((b[0] * 256) + b[1]) / 1000.0
        return if (v in 5.0..20.0) v else null
    }

    fun parseAtRv(raw: String): Double? {
        val match = Regex("(\\d{1,2}\\.\\d{1,2})\\s*V?", RegexOption.IGNORE_CASE).find(raw) ?: return null
        val v = match.groupValues[1].toDoubleOrNull() ?: return null
        return if (v in 5.0..20.0) v else null
    }

    fun parseDtcs(raw: String, modePlus40: String): List<String> {
        val b = extractBytes(raw, modePlus40, null) ?: return emptyList()
        val result = mutableListOf<String>()
        var i = 0
        // Some CAN responses prepend DTC count byte when odd length; skip safely if single leading count
        if (b.size % 2 == 1 && b.isNotEmpty()) i = 1
        while (i + 1 < b.size) {
            DtcDictionary.decodeTwoByteDtc(b[i], b[i + 1])?.let { code ->
                if (code !in result) result.add(code)
            }
            i += 2
        }
        return result
    }
}

class FakeElm327Source(
    var rpm: Int = 1850,
    var coolantC: Int = 88,
    var batteryV: Double = 14.1,
    var fuelPct: Int? = 62,
    var speedKmh: Int = 0,
    var engineLoadPct: Int = 28,
    var storedDtcs: MutableList<String> = mutableListOf("P0401", "P2453"),
    var pendingDtcs: MutableList<String> = mutableListOf()
) : ObdDataSource {
    override val label: String = "Simulated ELM327"
    override val isSimulated: Boolean = true
    private var connected = false

    override fun connect() {
        connected = true
    }

    override fun sendCommand(cmd: String): String {
        if (!connected) throw IOException("Not connected")
        return when (cmd.trim().uppercase()) {
            "ATZ" -> "ELM327 v1.5 (SIM)"
            "ATE0", "ATL0", "ATS0", "ATSP0" -> "OK"
            "010C" -> {
                val v = rpm * 4
                String.format("41 0C %02X %02X", (v shr 8) and 0xFF, v and 0xFF)
            }
            "0105" -> String.format("41 05 %02X", (coolantC + 40).coerceIn(0, 255))
            "010D" -> String.format("41 0D %02X", speedKmh.coerceIn(0, 255))
            "0104" -> String.format("41 04 %02X", ((engineLoadPct * 255) / 100).coerceIn(0, 255))
            "012F" -> {
                val f = fuelPct ?: return "NO DATA"
                String.format("41 2F %02X", ((f * 255) / 100).coerceIn(0, 255))
            }
            "0142" -> {
                val mv = (batteryV * 1000).toInt()
                String.format("41 42 %02X %02X", (mv shr 8) and 0xFF, mv and 0xFF)
            }
            "ATRV" -> String.format("%.1fV", batteryV)
            "03" -> encodeDtcs("43", storedDtcs)
            "07" -> encodeDtcs("47", pendingDtcs)
            "04" -> {
                storedDtcs.clear()
                pendingDtcs.clear()
                "44"
            }
            else -> "NO DATA"
        }
    }

    private fun encodeDtcs(prefix: String, codes: List<String>): String {
        if (codes.isEmpty()) return "$prefix 00 00"
        val parts = mutableListOf(prefix)
        codes.forEach { c ->
            val typeBits = when (c[0]) { 'P' -> 0; 'C' -> 1; 'B' -> 2; else -> 3 }
            val d1 = c[1].digitToInt(16)
            val d2 = c[2].digitToInt(16)
            val d3 = c[3].digitToInt(16)
            val d4 = c[4].digitToInt(16)
            val b1 = (typeBits shl 6) or (d1 shl 4) or d2
            val b2 = (d3 shl 4) or d4
            parts.add(String.format("%02X", b1))
            parts.add(String.format("%02X", b2))
        }
        return parts.joinToString(" ")
    }

    override fun disconnect() {
        connected = false
    }
}

class Elm327BluetoothSource(private val device: BluetoothDevice) : ObdDataSource {
    override val label: String = "BT: ${device.name ?: device.address}"
    override val isSimulated: Boolean = false
    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    @Suppress("MissingPermission")
    override fun connect() {
        val uuid = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        val sock = device.createRfcommSocketToServiceRecord(uuid)
        runCatching { BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery() }
        sock.connect()
        socket = sock
        input = sock.inputStream
        output = sock.outputStream
    }

    override fun sendCommand(cmd: String): String =
        Elm327StreamHelper.exchange(input, output, cmd)

    override fun disconnect() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        socket = null
    }
}

class Elm327WifiSource(private val host: String, private val port: Int) : ObdDataSource {
    override val label: String = "Wi-Fi: $host:$port"
    override val isSimulated: Boolean = false
    private var socket: Socket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    override fun connect() {
        val sock = Socket()
        sock.connect(InetSocketAddress(host, port), 4500)
        sock.soTimeout = 3000
        socket = sock
        input = sock.getInputStream()
        output = sock.getOutputStream()
    }

    override fun sendCommand(cmd: String): String =
        Elm327StreamHelper.exchange(input, output, cmd)

    override fun disconnect() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        socket = null
    }
}

private object Elm327StreamHelper {
    fun exchange(input: InputStream?, output: OutputStream?, cmd: String): String {
        val ins = input ?: throw IOException("Stream closed")
        val outs = output ?: throw IOException("Stream closed")
        while (ins.available() > 0) ins.read()
        outs.write((cmd.trim() + "\r").toByteArray(Charsets.US_ASCII))
        outs.flush()
        val sb = StringBuilder()
        val deadline = System.currentTimeMillis() + 2600L
        while (System.currentTimeMillis() < deadline) {
            if (ins.available() > 0) {
                val ch = ins.read()
                if (ch < 0) break
                val c = ch.toChar()
                if (c == '>') break
                sb.append(c)
            } else {
                Thread.sleep(15)
            }
        }
        return sb.toString()
    }
}

/**
 * Read-only ELM327 OBD-II manager.
 *  - Never tunes, never writes parameters, never invents unread values.
 *  - Mode 04 clear codes strictly requires parked speed == 0 and explicit user confirmation.
 *  - Raises safe high-priority standard Android notifications (NOT forbidden overlays)
 *    on overheat or charging fault so warnings surface even over CarPlay/CarLetter.
 */
class ObdManager(
    private val context: Context,
    private val prefs: PrefsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _snapshot = MutableStateFlow(ObdSnapshot())
    val snapshot: StateFlow<ObdSnapshot> = _snapshot.asStateFlow()

    private var source: ObdDataSource? = null
    private var pollJob: Job? = null
    private var lastOverheatNotifyMs = 0L
    private var lastBatteryNotifyMs = 0L

    var onHealthSample: ((coolantC: Int?, batteryV: Double?) -> Unit)? = null

    init {
        createWarningChannel()
    }

    fun getPairedDevices(): List<BluetoothDevice> = try {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter != null && adapter.isEnabled) adapter.bondedDevices.toList() else emptyList()
    } catch (_: Throwable) {
        emptyList()
    }

    fun autoConnectIfConfigured() {
        val addr = prefs.obdLastAddress
        if (prefs.obdMode == "WIFI" && prefs.obdWifiHost.isNotBlank()) {
            connectWifi(prefs.obdWifiHost, prefs.obdWifiPort)
        } else if (!addr.isNullOrBlank()) {
            val dev = getPairedDevices().firstOrNull { it.address == addr }
            if (dev != null) connectBluetooth(dev)
        }
    }

    fun connectBluetooth(device: BluetoothDevice) {
        prefs.obdMode = "BLUETOOTH"
        prefs.obdLastAddress = device.address
        prefs.obdLastName = runCatching { device.name }.getOrNull() ?: device.address
        startWithSource(Elm327BluetoothSource(device))
    }

    fun connectWifi(host: String, port: Int) {
        prefs.obdMode = "WIFI"
        prefs.obdWifiHost = host
        prefs.obdWifiPort = port
        startWithSource(Elm327WifiSource(host, port))
    }

    fun connectSimulatedForTest(fake: FakeElm327Source) {
        startWithSource(fake)
    }

    fun disconnect() {
        pollJob?.cancel()
        pollJob = null
        runCatching { source?.disconnect() }
        source = null
        _snapshot.value = ObdSnapshot(state = ObdState.DISCONNECTED, statusDetail = "No adapter connected")
    }

    fun readDtcsNow(onResult: ((List<String>, List<String>) -> Unit)? = null) {
        val src = source ?: return
        scope.launch {
            try {
                val stored = Elm327Parser.parseDtcs(src.sendCommand("03"), "43")
                val pending = Elm327Parser.parseDtcs(src.sendCommand("07"), "47")
                _snapshot.value = _snapshot.value.copy(dtcCodes = stored, pendingDtcCodes = pending)
                onResult?.invoke(stored, pending)
            } catch (_: Throwable) {
                onResult?.invoke(emptyList(), emptyList())
            }
        }
    }

    /** Strictly guarded: refuses to clear if not parked. */
    fun clearDtcsIfParked(currentSpeedKmh: Float?, onResult: (Boolean, String) -> Unit) {
        if ((currentSpeedKmh ?: 0f) > 1f || (_snapshot.value.speedKmh ?: 0) > 1) {
            onResult(false, "Cannot clear fault codes while moving. Come to a complete stop first.")
            return
        }
        val src = source
        if (src == null) {
            onResult(false, "No OBD adapter connected.")
            return
        }
        scope.launch {
            try {
                val resp = src.sendCommand("04")
                if (resp.uppercase().contains("44") || resp.uppercase().contains("OK")) {
                    _snapshot.value = _snapshot.value.copy(dtcCodes = emptyList(), pendingDtcCodes = emptyList())
                    onResult(true, "Fault codes cleared (Mode 04 accepted). Re-scan after driving to verify.")
                } else {
                    onResult(false, "ECU did not confirm clear: ${resp.trim()}")
                }
            } catch (e: Throwable) {
                onResult(false, "Failed to clear codes: ${e.message}")
            }
        }
    }

    private fun startWithSource(newSource: ObdDataSource) {
        pollJob?.cancel()
        runCatching { source?.disconnect() }
        source = newSource
        _snapshot.value = ObdSnapshot(
            state = ObdState.CONNECTING,
            statusDetail = "Connecting to ${newSource.label}…",
            connectionType = newSource.label,
            isSimulated = newSource.isSimulated
        )
        pollJob = scope.launch {
            try {
                newSource.connect()
                newSource.sendCommand("ATZ")
                newSource.sendCommand("ATE0")
                newSource.sendCommand("ATL0")
                newSource.sendCommand("ATS0")
                newSource.sendCommand("ATSP0")

                val unsupported = mutableSetOf<String>()
                var dtcCounter = 0

                while (isActive) {
                    val rpm = Elm327Parser.parseRpm(newSource.sendCommand("010C"))
                    val coolant = Elm327Parser.parseCoolantC(newSource.sendCommand("0105"))
                    val speed = Elm327Parser.parseSpeedKmh(newSource.sendCommand("010D"))
                    val load = Elm327Parser.parseEngineLoadPct(newSource.sendCommand("0104"))
                    val fuel = Elm327Parser.parseFuelPct(newSource.sendCommand("012F")).also {
                        if (it == null) unsupported.add("FUEL") else unsupported.remove("FUEL")
                    }
                    val bat = Elm327Parser.parseControlModuleVoltage(newSource.sendCommand("0142"))
                        ?: Elm327Parser.parseAtRv(newSource.sendCommand("ATRV"))

                    var stored = _snapshot.value.dtcCodes
                    var pending = _snapshot.value.pendingDtcCodes
                    if (dtcCounter % 20 == 0) {
                        stored = Elm327Parser.parseDtcs(newSource.sendCommand("03"), "43")
                        pending = Elm327Parser.parseDtcs(newSource.sendCommand("07"), "47")
                    }
                    dtcCounter++

                    _snapshot.value = ObdSnapshot(
                        state = if (newSource.isSimulated) ObdState.SIMULATED else ObdState.CONNECTED,
                        statusDetail = if (newSource.isSimulated) "Simulated ELM327 active (test only)" else "Connected — reading live",
                        connectionType = newSource.label,
                        rpm = rpm,
                        coolantC = coolant,
                        batteryV = bat,
                        fuelPct = fuel,
                        speedKmh = speed,
                        engineLoadPct = load,
                        dtcCodes = stored,
                        pendingDtcCodes = pending,
                        lastUpdatedMs = System.currentTimeMillis(),
                        unsupportedPids = unsupported.toSet(),
                        isSimulated = newSource.isSimulated
                    )

                    onHealthSample?.invoke(coolant, bat)
                    evaluateHealthWarnings(coolant, bat, rpm)
                    delay(if (newSource.isSimulated) 250L else 600L)
                }
            } catch (e: Throwable) {
                _snapshot.value = ObdSnapshot(
                    state = ObdState.ERROR,
                    statusDetail = "Connection failed: ${e.message ?: "adapter unreachable"}",
                    connectionType = newSource.label,
                    isSimulated = newSource.isSimulated
                )
            } finally {
                runCatching { newSource.disconnect() }
            }
        }
    }

    private fun evaluateHealthWarnings(coolant: Int?, batteryV: Double?, rpm: Int?) {
        val now = System.currentTimeMillis()
        if (coolant != null && coolant >= prefs.overheatThresholdC && now - lastOverheatNotifyMs > 60_000L) {
            lastOverheatNotifyMs = now
            postWarningNotification(
                id = 9001,
                title = "Engine Overheat Warning ($coolant°C)",
                text = "Coolant exceeded ${prefs.overheatThresholdC}°C. Pull over safely and let the engine cool."
            )
        }
        val engineRunning = (rpm ?: 0) > 400
        if (batteryV != null && ((engineRunning && batteryV < prefs.lowBatteryThresholdV) || batteryV > 15.2) &&
            now - lastBatteryNotifyMs > 60_000L
        ) {
            lastBatteryNotifyMs = now
            val msg = if (batteryV > 15.2)
                "Over-voltage detected (${String.format("%.1f", batteryV)}V). Check alternator regulator."
            else
                "Not charging (${String.format("%.1f", batteryV)}V while running). Check alternator & belt."
            postWarningNotification(9002, "Battery / Charging Warning", msg)
        }
    }

    private fun createWarningChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val ch = NotificationChannel(
                WARN_CHANNEL_ID,
                "Engine Health Warnings",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Overheat and not-charging alerts while OBD is connected (no overlay used)."
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun postWarningNotification(id: Int, title: String, text: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val n = NotificationCompat.Builder(context, WARN_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_warning)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(id, n) }
    }

    companion object {
        const val WARN_CHANNEL_ID = "drivedeck_engine_warnings"
    }
}
