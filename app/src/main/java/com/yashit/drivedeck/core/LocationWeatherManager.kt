package com.yashit.drivedeck.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.yashit.drivedeck.data.PrefsStore
import com.yashit.drivedeck.data.TripRecord
import com.yashit.drivedeck.data.WeatherData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

data class GeoState(
    val hasPermission: Boolean = false,
    val hasFix: Boolean = false,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val speedKmh: Float? = null, // null when no GPS fix / speed unavailable — NEVER fake!
    val bearingDeg: Float = 0f,
    val accuracyM: Float = 0f,
    val streetLabel: String = "Waiting for GPS",
    val lastFixMs: Long = 0L
)

/**
 * Pure Android LocationManager GPS tracker + optional Open-Meteo weather & Nominatim street label.
 * Zero Google Play Services dependency. Never logs location history.
 */
class LocationWeatherManager(
    private val context: Context,
    private val prefs: PrefsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private val _geo = MutableStateFlow(GeoState(hasPermission = hasLocationPermission()))
    val geo: StateFlow<GeoState> = _geo.asStateFlow()

    private val _weather = MutableStateFlow(loadCachedWeather())
    val weather: StateFlow<WeatherData?> = _weather.asStateFlow()

    private var listening = false
    private var lastLocationForDist: Location? = null
    private var lastGeocodeTimeMs = 0L
    private var lastWeatherTimeMs = 0L
    private var simulatedSpeedKmh: Float? = null

    // Real session trip tracking
    private var sessionStartMs: Long = System.currentTimeMillis()
    private var sessionDistKm: Double = 0.0
    private var sessionMaxSpeedKmh: Int = 0
    private var sessionMaxCoolantC: Int? = null
    private var sessionMinBatteryV: Double? = null
    private var driveTickerActive = false

    private val driveTicker = object : Runnable {
        override fun run() {
            val spd = currentSpeedKmh()
            if (spd != null && spd >= 2f) {
                prefs.todayDriveSeconds = prefs.todayDriveSeconds + 1L
            }
            handler.postDelayed(this, 1000L)
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            handleNewLocation(loc)
        }

        @Deprecated("API < 29 compat")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    var onLocationUpdatedForSunset: ((Double, Double) -> Unit)? = null

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        val granted = hasLocationPermission()
        _geo.value = _geo.value.copy(hasPermission = granted)
        if (!driveTickerActive) {
            driveTickerActive = true
            handler.postDelayed(driveTicker, 1000L)
        }
        if (!granted) {
            _geo.value = _geo.value.copy(streetLabel = "Location permission off")
            return
        }
        if (listening) return
        listening = true
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 1f, locationListener, Looper.getMainLooper())
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 5f, locationListener, Looper.getMainLooper())
            }
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            last?.let { handleNewLocation(it) }
        } catch (_: SecurityException) {
            _geo.value = _geo.value.copy(hasPermission = false, streetLabel = "Location denied")
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        listening = false
        driveTickerActive = false
        handler.removeCallbacks(driveTicker)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        try {
            lm?.removeUpdates(locationListener)
        } catch (_: Throwable) {
        }
    }

    fun setSimulatedSpeedKmh(speedKmh: Float?) {
        simulatedSpeedKmh = speedKmh
    }

    fun currentSpeedKmh(): Float? = simulatedSpeedKmh ?: _geo.value.speedKmh

    fun noteObdHealth(coolantC: Int?, batteryV: Double?) {
        if (coolantC != null && (sessionMaxCoolantC == null || coolantC > sessionMaxCoolantC!!)) {
            sessionMaxCoolantC = coolantC
        }
        if (batteryV != null && (sessionMinBatteryV == null || batteryV < sessionMinBatteryV!!)) {
            sessionMinBatteryV = batteryV
        }
    }

    fun persistTripSnapshotIfMeaningful() {
        val durSec = ((System.currentTimeMillis() - sessionStartMs) / 1000L).coerceAtLeast(0L)
        if (sessionDistKm < 0.1 && sessionMaxSpeedKmh < 5) return
        prefs.addTripRecord(
            TripRecord(
                id = System.currentTimeMillis(),
                startTimeMs = sessionStartMs,
                durationSec = durSec,
                distanceKm = sessionDistKm,
                maxSpeedKmh = sessionMaxSpeedKmh,
                maxCoolantC = sessionMaxCoolantC,
                minBatteryV = sessionMinBatteryV
            )
        )
        sessionStartMs = System.currentTimeMillis()
        sessionDistKm = 0.0
        sessionMaxSpeedKmh = 0
        sessionMaxCoolantC = null
        sessionMinBatteryV = null
    }

    private fun handleNewLocation(loc: Location) {
        val speedKmh = if (loc.hasSpeed()) (loc.speed * 3.6f).coerceAtLeast(0f) else null
        val prev = lastLocationForDist
        if (prev != null && loc.accuracy < 60f) {
            val distM = prev.distanceTo(loc)
            if (distM in 3f..5000f) {
                val km = distM / 1000.0
                sessionDistKm += km
                prefs.todayDistanceKm = prefs.todayDistanceKm + km
            }
        }
        lastLocationForDist = loc
        if (speedKmh != null && speedKmh.roundToInt() > sessionMaxSpeedKmh) {
            sessionMaxSpeedKmh = speedKmh.roundToInt()
        }

        val currentLabel = _geo.value.streetLabel.takeIf {
            it.isNotBlank() && !it.startsWith("Waiting") && !it.startsWith("Location")
        } ?: String.format("%.4f, %.4f", loc.latitude, loc.longitude)

        _geo.value = GeoState(
            hasPermission = true,
            hasFix = true,
            lat = loc.latitude,
            lon = loc.longitude,
            speedKmh = speedKmh,
            bearingDeg = if (loc.hasBearing()) loc.bearing else _geo.value.bearingDeg,
            accuracyM = loc.accuracy,
            streetLabel = currentLabel,
            lastFixMs = System.currentTimeMillis()
        )
        onLocationUpdatedForSunset?.invoke(loc.latitude, loc.longitude)

        val now = System.currentTimeMillis()
        if (prefs.onlineWeatherEnabled && now - lastWeatherTimeMs > 15 * 60_000L) {
            lastWeatherTimeMs = now
            fetchWeather(loc.latitude, loc.longitude)
        }
        if (prefs.onlineMapTilesEnabled && now - lastGeocodeTimeMs > 45_000L) {
            lastGeocodeTimeMs = now
            reverseGeocodeStreet(loc.latitude, loc.longitude)
        }
    }

    fun refreshWeatherNow() {
        if (!prefs.onlineWeatherEnabled) return
        val g = _geo.value
        if (!g.hasFix) return
        lastWeatherTimeMs = System.currentTimeMillis()
        fetchWeather(g.lat, g.lon)
    }

    private fun fetchWeather(lat: Double, lon: Double) {
        scope.launch {
            try {
                // Open-Meteo — free, no API key, no account, HTTPS. Documented in About/Privacy.
                val urlStr = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().readText()
                    val current = JSONObject(body).getJSONObject("current")
                    val temp = current.getDouble("temperature_2m")
                    val code = current.optInt("weather_code", -1)
                    val cond = weatherCodeToLabel(code)
                    val now = System.currentTimeMillis()
                    prefs.cachedWeatherTempC = temp.toFloat()
                    prefs.cachedWeatherCond = cond
                    prefs.cachedWeatherTs = now
                    _weather.value = WeatherData(temp, cond, now, isFromCache = false)
                }
                conn.disconnect()
            } catch (_: Throwable) {
                // Offline gracefully — keep cached or null
            }
        }
    }

    private fun reverseGeocodeStreet(lat: Double, lon: Double) {
        scope.launch {
            try {
                // Nominatim OpenStreetMap — documented in About/Privacy, user-agent set properly.
                val urlStr = "https://nominatim.openstreetmap.org/reverse?format=json&lat=$lat&lon=$lon&zoom=17"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "DriveDeck-PersonalHeadUnit/1.0")
                }
                if (conn.responseCode == 200) {
                    val json = JSONObject(conn.inputStream.bufferedReader().readText())
                    val addr = json.optJSONObject("address")
                    val street = addr?.optString("road")?.takeIf { it.isNotBlank() }
                        ?: addr?.optString("suburb")?.takeIf { it.isNotBlank() }
                        ?: addr?.optString("city")?.takeIf { it.isNotBlank() }
                        ?: json.optString("name").takeIf { it.isNotBlank() }
                    if (!street.isNullOrBlank()) {
                        _geo.value = _geo.value.copy(streetLabel = street)
                    }
                }
                conn.disconnect()
            } catch (_: Throwable) {
                // Keep coordinate or previous label offline
            }
        }
    }

    private fun loadCachedWeather(): WeatherData? {
        val t = prefs.cachedWeatherTempC
        if (t.isNaN()) return null
        val ts = prefs.cachedWeatherTs
        if (System.currentTimeMillis() - ts > 12 * 3600_000L) return null
        return WeatherData(t.toDouble(), prefs.cachedWeatherCond.ifBlank { "Cached" }, ts, isFromCache = true)
    }

    fun trimCache() {
        // Minimal memory footprint already
    }

    companion object {
        fun weatherCodeToLabel(code: Int): String = when (code) {
            0 -> "Clear"
            1, 2 -> "Partly cloudy"
            3 -> "Cloudy"
            45, 48 -> "Fog"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 66, 67 -> "Rain"
            71, 73, 75, 77 -> "Snow"
            80, 81, 82 -> "Showers"
            95, 96, 99 -> "Thunder"
            else -> "Outside"
        }
    }
}
