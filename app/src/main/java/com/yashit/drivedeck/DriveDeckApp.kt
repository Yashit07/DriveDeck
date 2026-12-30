package com.yashit.drivedeck

import android.app.Application
import android.os.Build
import android.os.SystemClock
import com.yashit.drivedeck.core.AppRepository
import com.yashit.drivedeck.core.AudioGreetingManager
import com.yashit.drivedeck.core.LocationWeatherManager
import com.yashit.drivedeck.core.MediaControllerHub
import com.yashit.drivedeck.core.ObdManager
import com.yashit.drivedeck.core.UpdateManager
import com.yashit.drivedeck.core.VehicleSignalMonitor
import com.yashit.drivedeck.data.PrefsStore
import org.osmdroid.config.Configuration
import java.io.File

/**
 * DriveDeck — Personal, 100% free head-unit launcher for Rockchip auto_rk_t20 (API 30).
 * No ads, no analytics, no accounts, no license checks, no Google Play Services.
 */
class DriveDeckApp : Application() {

    lateinit var prefs: PrefsStore
        private set
    lateinit var signals: VehicleSignalMonitor
        private set
    lateinit var audio: AudioGreetingManager
        private set
    lateinit var media: MediaControllerHub
        private set
    lateinit var locationWeather: LocationWeatherManager
        private set
    lateinit var obd: ObdManager
        private set
    lateinit var apps: AppRepository
        private set
    lateinit var updates: UpdateManager
        private set

    var processStartElapsedMs: Long = 0L
        private set

    override fun onCreate() {
        super.onCreate()
        processStartElapsedMs = SystemClock.elapsedRealtime()
        instance = this

        prefs = PrefsStore(this)
        signals = VehicleSignalMonitor(this, prefs)
        audio = AudioGreetingManager(this, prefs)
        media = MediaControllerHub(this)
        locationWeather = LocationWeatherManager(this, prefs)
        obd = ObdManager(this, prefs)
        apps = AppRepository(this, prefs)
        updates = UpdateManager(this, prefs)

        // Configure osmdroid cache strictly in app-private storage (zero storage permission needed)
        try {
            val osmConfig = Configuration.getInstance()
            osmConfig.userAgentValue = "DriveDeck/${BuildConfig.VERSION_NAME} (Personal HeadUnit)"
            val baseDir = File(filesDir, "osmdroid")
            val tileCache = File(cacheDir, "osmdroid_tiles")
            baseDir.mkdirs()
            tileCache.mkdirs()
            osmConfig.osmdroidBasePath = baseDir
            osmConfig.osmdroidTileCache = tileCache
            osmConfig.cacheMapTileCount = 128
            osmConfig.cacheMapTileOvershoot = 16
        } catch (_: Throwable) {
            // Never crash startup on tile cache setup failure
        }

        // Start passive signal observation (no background services, no overlays, no mic)
        signals.start()
        updates.startPeriodicChecks()
        if (prefs.obdAutoReconnect && !prefs.obdLastAddress.isNullOrBlank()) {
            obd.autoConnectIfConfigured()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        try {
            apps.trimIconCache()
            locationWeather.trimCache()
        } catch (_: Throwable) {
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_MODERATE) {
            try {
                apps.trimIconCache()
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        lateinit var instance: DriveDeckApp
            private set

        val isRealApi30OrLower: Boolean
            get() = Build.VERSION.SDK_INT <= 30
    }
}
