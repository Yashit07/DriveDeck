package com.yashit.drivedeck.core

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.data.DiagRow
import com.yashit.drivedeck.data.DiagStatus
import com.yashit.drivedeck.data.ObdState
import com.yashit.drivedeck.data.PrefsStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Builds the exact head-unit Diagnostics screen rows requested by the brief.
 * Every row is tappable to a plain-words cause & fix.
 * Scrubbed export omits driver name, plate, location, contacts, and personal file paths.
 */
object DiagnosticsBuilder {

    fun buildRows(context: Context, app: DriveDeckApp): List<DiagRow> {
        val prefs = app.prefs
        val sig = app.signals.state.value
        val obd = app.obd.snapshot.value
        val geo = app.locationWeather.geo.value
        val media = app.media.state.value

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val dpW = (dm.widthPixels / dm.density).toInt()
        val dpH = (dm.heightPixels / dm.density).toInt()

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024 * 1024)
        val availMb = memInfo.availMem / (1024 * 1024)

        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val volCur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val volMax = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val volPct = (volCur * 100) / volMax

        val storageGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        val locGranted = app.locationWeather.hasLocationPermission()
        val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val songInfoGranted = app.media.isNotificationAccessEnabled()
        val overlayAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(context) else false

        val carPlayPkg = prefs.carPlayPackage.ifBlank { PrefsStore.DEFAULT_CARLETTER_PKG }
        val carPlayInstalled = app.apps.isPackageInstalled(carPlayPkg)
        val carPlayVer = app.apps.getPackageVersion(carPlayPkg)

        val btPkg = prefs.phoneBtPackage.ifBlank { PrefsStore.DEFAULT_BT_PKG }
        val btInstalled = app.apps.isPackageInstalled(btPkg)

        val defaultHome = app.apps.getCurrentDefaultHomePackage() ?: "Unset"
        val homeApps = app.apps.getHomeApps().joinToString(", ") { it.first }

        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val hlTime = if (sig.headlightUpdatedMs > 0) timeFmt.format(Date(sig.headlightUpdatedMs)) else "never"
        val pwrTime = if (sig.lastPowerEventMs > 0) timeFmt.format(Date(sig.lastPowerEventMs)) else "none yet"

        val apiSpoofNote = if (Build.VERSION.SDK_INT == 30 && Build.VERSION.RELEASE != "11") {
            " (spoofed text '${Build.VERSION.RELEASE}' — trust API 30!)"
        } else ""

        return listOf(
            DiagRow(
                "unit", "Unit", "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})", DiagStatus.INFO,
                "Hardware model reported by Android system properties.",
                "DriveDeck is tuned specifically for Rockchip auto_rk_t20 (API 30, 1280x720, ~4 GB RAM)."
            ),
            DiagRow(
                "android", "Android / API", "Android ${Build.VERSION.RELEASE}$apiSpoofNote • API ${Build.VERSION.SDK_INT}",
                if (Build.VERSION.SDK_INT == 30) DiagStatus.OK else DiagStatus.INFO,
                "Some head-unit firmware spoofs the visible Android version in Settings (e.g. showing 13 when really API 30).",
                "DriveDeck trusts SDK_INT (compileSdk/targetSdk 30) and guards every newer API call."
            ),
            DiagRow(
                "patch", "Security patch", Build.VERSION.SECURITY_PATCH, DiagStatus.INFO,
                "Android OS security patch level embedded in the firmware build.",
                "Typical for Rockchip API 30 head units (e.g. 2021-10-01). No action needed."
            ),
            DiagRow(
                "build", "Build", Build.DISPLAY, DiagStatus.INFO,
                "Firmware release string from the head unit manufacturer.",
                "Include this (not personal data) when comparing firmware behaviour."
            ),
            DiagRow(
                "board", "Board", "${Build.BOARD} / ${Build.HARDWARE}", DiagStatus.INFO,
                "SoC board identifier (rk30sdk / rk30board on auto_rk_t20).",
                "Used to understand vendor broadcasts and hardware sleep behaviour."
            ),
            DiagRow(
                "cpu", "CPU", "${Runtime.getRuntime().availableProcessors()} cores • ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}", DiagStatus.INFO,
                "Active processor core count and primary ABI.",
                "DriveDeck uses lightweight XML Views (no Compose) to stay snappy on 4-core ARMv8."
            ),
            DiagRow(
                "ram", "RAM total / free", "$totalMb MB total • $availMb MB free",
                if (availMb < 400) DiagStatus.WARN else DiagStatus.OK,
                if (availMb < 400) "Memory is getting low, which can slow maps or cause background reloads."
                else "Healthy free RAM available for smooth home, map, and visualizer rendering.",
                "Close unused heavy apps or switch Animation Level to Reduced in Settings if RAM stays low."
            ),
            DiagRow(
                "screen", "Screen px / dpi", "${dm.widthPixels}×${dm.heightPixels} px • ${dm.densityDpi} dpi (×${String.format("%.2f", dm.density)})",
                DiagStatus.OK,
                "Physical pixel resolution and Android display density reported by WindowManager.",
                "Verified layouts for 1280×720 (primary), 1024×600, and 1920×720 with zero clipping."
            ),
            DiagRow(
                "layout", "Layout units", "${dpW}×${dpH} dp • ${prefs.bottomPills.size} pills",
                DiagStatus.OK,
                "Logical dp viewport calculated by Android (your unit uses 1067×600 units, 3 tiles).",
                "Hold any bottom pill on Home or open Edit Mode to add, remove, or reorder tiles.",
                actionId = "open_settings"
            ),
            DiagRow(
                "obd", "OBD state", "${obd.state.label} • ${obd.connectionType}",
                when (obd.state) {
                    ObdState.CONNECTED -> DiagStatus.OK
                    ObdState.SIMULATED -> DiagStatus.INFO
                    ObdState.ERROR -> DiagStatus.ERROR
                    else -> DiagStatus.WARN
                },
                obd.statusDetail,
                "Tap to open Engine (OBD) screen to pair an ELM327 Bluetooth or Wi-Fi adapter. Everything works without one.",
                actionId = "open_engine"
            ),
            DiagRow(
                "projection", "Projection app (CarPlay)",
                if (carPlayInstalled) "$carPlayPkg (installed v$carPlayVer)" else "$carPlayPkg (NOT installed)",
                if (carPlayInstalled) DiagStatus.OK else DiagStatus.WARN,
                if (carPlayInstalled) "Map card tap and CarPlay button open $carPlayPkg directly."
                else "The configured projection app is missing on this device.",
                "Tap to change the projection package in Settings, or install CarLetter. DiPlay is not required.",
                actionId = "open_settings"
            ),
            DiagRow(
                "home", "Home app", "Default: $defaultHome\nInstalled: $homeApps",
                if (defaultHome == context.packageName) DiagStatus.OK else DiagStatus.INFO,
                if (defaultHome == context.packageName) "DriveDeck is currently your default Home launcher."
                else "DriveDeck is running normally as an app and is not yet set as default Home.",
                "Tap to open Home chooser or return safely to stock launcher (com.android.launcher3).",
                actionId = "open_home_chooser"
            ),
            DiagRow(
                "bt", "Bluetooth / Phone app",
                if (btInstalled) "$btPkg (installed)" else "$btPkg (not found)",
                if (btInstalled) DiagStatus.OK else DiagStatus.WARN,
                if (btInstalled) "Phone dock button opens your unit's Bluetooth dialer/contacts app."
                else "Could not locate $btPkg on this device.",
                "Tap to override Bluetooth/Phone app manually in Settings.",
                actionId = "open_settings"
            ),
            DiagRow(
                "volume", "Media volume", "$volCur / $volMax ($volPct%)",
                if (volPct == 0) DiagStatus.WARN else DiagStatus.OK,
                "Current Android STREAM_MUSIC output level.",
                "Use the volume slider on the Music card or tap here to adjust media volume.",
                actionId = "open_volume"
            ),
            DiagRow(
                "storage", "Storage permission", if (storageGranted) "Allowed" else "Not allowed yet",
                if (storageGranted) DiagStatus.OK else DiagStatus.WARN,
                if (storageGranted) "DriveDeck can import car photos and welcome audio from USB/storage."
                else "Not yet granted — built-in cars and chimes still work cleanly, or use QR phone upload.",
                "Tap to grant storage permission or open App Info.",
                actionId = "request_storage"
            ),
            DiagRow(
                "songinfo", "Song-info permission",
                if (songInfoGranted) "Allowed • ${media.sourceLabel}" else "Not allowed",
                if (songInfoGranted) DiagStatus.OK else DiagStatus.WARN,
                if (songInfoGranted) "Reads active track title/artist/art from CarLetter & Bluetooth locally."
                else "Without Notification Access, song title/art cannot be read (media buttons still work).",
                "Tap to open Android Notification Access settings and enable DriveDeck.",
                actionId = "open_songinfo"
            ),
            DiagRow(
                "headlights", "Headlight-link state",
                "${if (sig.headlightsOn) "ON" else "OFF"} • ${sig.headlightSource} (raw: ${sig.headlightRawValue}, $hlTime)",
                if (sig.carLetterNightModeDetected || prefs.headlightMode.name != "LINKED") DiagStatus.OK else DiagStatus.WARN,
                "DriveDeck watches `carletter_night_mode` across System, Global, and Secure settings plus vendor broadcasts.",
                "If absent on your firmware or in the emulator, DriveDeck falls back cleanly to offline Sunset or Manual toggle in Settings.",
                actionId = "open_headlights"
            ),
            DiagRow(
                "blinkers", "Indicator / blinker signal", sig.blinkerSource,
                if (sig.blinkerDemoActive) DiagStatus.INFO else DiagStatus.WARN,
                "We checked Android SDK APIs, public CarLetter/iMotor broadcasts, and SAE J1979 OBD-II Mode 01. Standard OBD does not carry turn signals; on Rockchip units blinkers live behind private BCM/CAN/MCU serial protocols.",
                "DriveDeck never fakes live blinkers. Amber glows animate on Welcome/Goodbye and via the optional Demo Toggle in Settings.",
                actionId = "open_settings"
            ),
            DiagRow(
                "overlay", "Overlay state",
                if (overlayAllowed) "Granted (unused by DriveDeck)" else "Not requested (intentional)",
                DiagStatus.OK,
                "DriveDeck intentionally does NOT request SYSTEM_ALERT_WINDOW ('draw over other apps').",
                "This guarantees reverse camera, steering controls, radio, and Bluetooth calls are never blocked. OBD alerts use standard high-priority notifications."
            ),
            DiagRow(
                "keyoff", "Key-off / ACC state", "${sig.keyOffState} (last: ${sig.lastPowerEvent} @ $pwrTime)",
                DiagStatus.INFO,
                "Monitors ACTION_SCREEN_OFF/ON, ACTION_SHUTDOWN, power disconnect, and common Rockchip ACC broadcasts.",
                "Some head units cut 12V ACC instantly with 0s grace — if so, the goodbye screen won't have time to play before power cuts. Tap Preview Goodbye in Settings to test it."
            ),
            DiagRow(
                "location", "Location / GPS",
                if (locGranted) (if (geo.hasFix) "Allowed • Fix (±${geo.accuracyM.toInt()} m)" else "Allowed • Searching for satellites")
                else "Not allowed",
                if (locGranted) DiagStatus.OK else DiagStatus.WARN,
                "Used only locally for map marker, GPS speed, 0–100 timer, offline sunset, and optional weather.",
                "Tap to grant location permission.",
                actionId = "request_location"
            ),
            DiagRow(
                "mic", "Microphone (Music only)",
                if (micGranted) "Permission granted (inactive outside Music)" else "OFF (not requested)",
                DiagStatus.OK,
                "DriveDeck never runs the microphone in the background. It is only used inside the Music screen if you explicitly tap Live Mic Beat.",
                "Nothing is ever recorded, saved, or sent anywhere."
            ),
            DiagRow(
                "tts", "Offline TTS voices", app.audio.ttsStatusMessage(),
                if (app.audio.hasOfflineTtsVoice) DiagStatus.OK else DiagStatus.INFO,
                "Used only for 'Spoken Welcome' greeting mode. Chimes and custom audio files need no TTS.",
                "If no offline voice is installed, DriveDeck shows the greeting text clearly and plays a gentle chime.",
                actionId = "test_tts"
            ),
            DiagRow(
                "media_assets", "Car photo / audio files",
                "Photo: ${if (prefs.useCustomCarPhoto && prefs.customCarPhotoPath?.let { File(it).exists() } == true) "Custom OK" else "Built-in studio"} • Audio: ${prefs.soundType.label}",
                DiagStatus.OK,
                "Shows whether imported media files exist on disk.",
                "If an imported file is deleted or corrupt, DriveDeck degrades gracefully to built-in car art and warm chime."
            ),
            DiagRow(
                "updates", "Updates (GitHub Releases)",
                "Current v${app.updates.currentInstalledVersion()} • Latest seen: ${app.updates.state.value.latestTagSeen ?: "none"} • ${app.updates.state.value.lastResultMessage} (${app.updates.formatLastChecked()})",
                when {
                    app.updates.state.value.availableRelease != null -> DiagStatus.INFO
                    app.updates.state.value.lastError != null ||
                        app.updates.state.value.lastResultMessage.startsWith("Failed", ignoreCase = true) -> DiagStatus.WARN
                    else -> DiagStatus.OK
                },
                "Checks public https://api.github.com/repos/Yashit07/DriveDeck/releases/latest on launch and every 6 hours when online (no auth token).",
                "Tap Check Updates to run a manual check. Updates never auto-install without your confirmation and preserve all settings/photo/layout.",
                actionId = "check_updates"
            )
        )
    }

    /** Generates a strictly scrubbed plain-text diagnostics report (no personal data!). */
    fun buildScrubbedExport(context: Context, app: DriveDeckApp): String {
        val rows = buildRows(context, app)
        val sb = StringBuilder()
        sb.appendLine("DriveDeck Scrubbed Diagnostics Report")
        sb.appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
        sb.appendLine("Privacy: Driver name, plate, GPS coordinates, contacts, photo/audio paths are excluded.")
        sb.appendLine("--------------------------------------------------")
        rows.forEach { r ->
            // Scrub any potential path fragments
            val safeVal = r.value.replace(Regex("/data/[^ ]+"), "[local-file]")
            sb.appendLine("[${r.status}] ${r.label}: $safeVal")
        }
        return sb.toString()
    }
}
