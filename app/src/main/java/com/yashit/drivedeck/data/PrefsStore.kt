package com.yashit.drivedeck.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only persistence store. Never uploads, never logs personal fields.
 * Pre-filled with Yashit's Mahindra XUV300 W6 Diesel defaults — every value editable.
 */
class PrefsStore(private val context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Setup state
    var setupCompleted: Boolean
        get() = sp.getBoolean("setup_completed", false)
        set(v) = sp.edit().putBoolean("setup_completed", v).apply()

    // Identity & Car (pre-filled defaults per brief)
    var driverName: String
        get() = sp.getString("driver_name", "Yashit") ?: "Yashit"
        set(v) = sp.edit().putString("driver_name", v.trim().ifEmpty { "Driver" }).apply()

    var carName: String
        get() = sp.getString("car_name", "Mahindra XUV300") ?: "Mahindra XUV300"
        set(v) = sp.edit().putString("car_name", v.trim().ifEmpty { "My Car" }).apply()

    var carSmallLine: String
        get() = sp.getString("car_small_line", "W6 Diesel") ?: "W6 Diesel"
        set(v) = sp.edit().putString("car_small_line", v.trim()).apply()

    var homeTitleOverride: String
        get() = sp.getString("home_title_override", "MAHINDRA XUV 300") ?: "MAHINDRA XUV 300"
        set(v) = sp.edit().putString("home_title_override", v.trim()).apply()

    var homeSmallLineOverride: String
        get() = sp.getString("home_small_line_override", "W6") ?: "W6"
        set(v) = sp.edit().putString("home_small_line_override", v.trim()).apply()

    var greetingText: String
        get() = sp.getString("greeting_text", "Welcome back, Yashit") ?: "Welcome back, Yashit"
        set(v) = sp.edit().putString("greeting_text", v.trim()).apply()

    var plateText: String
        get() = sp.getString("plate_text", "XUV 300") ?: "XUV 300"
        set(v) = sp.edit().putString("plate_text", v.trim().take(14)).apply()

    // Car artwork & photo
    var bundledPhotoSeededV121: Boolean
        get() = sp.getBoolean("bundled_photo_seeded_v121", false)
        set(v) = sp.edit().putBoolean("bundled_photo_seeded_v121", v).apply()

    var useCustomCarPhoto: Boolean
        get() = sp.getBoolean("use_custom_car_photo", true)
        set(v) = sp.edit().putBoolean("use_custom_car_photo", v).apply()

    var customCarPhotoPath: String?
        get() = sp.getString("custom_car_photo_path", null)
        set(v) = sp.edit().putString("custom_car_photo_path", v).apply()

    var carBodyStyle: CarBodyStyle
        get() = runCatching { CarBodyStyle.valueOf(sp.getString("car_body_style", "") ?: "") }
            .getOrDefault(CarBodyStyle.COMPACT_SUV)
        set(v) = sp.edit().putString("car_body_style", v.name).apply()

    var carPaintColor: CarPaintColor
        get() = runCatching { CarPaintColor.valueOf(sp.getString("car_paint_color", "") ?: "") }
            .getOrDefault(CarPaintColor.OBSIDIAN_BLACK)
        set(v) = sp.edit().putString("car_paint_color", v.name).apply()

    var rimStyle: RimStyle
        get() = runCatching { RimStyle.valueOf(sp.getString("rim_style", "") ?: "") }
            .getOrDefault(RimStyle.MACHINED_DUAL)
        set(v) = sp.edit().putString("rim_style", v.name).apply()

    var photoEditConfig: PhotoEditConfig
        get() {
            val raw = sp.getString("photo_edit_config", null) ?: return PhotoEditConfig()
            return try {
                val o = JSONObject(raw)
                PhotoEditConfig(
                    zoom = o.optDouble("zoom", 1.0).toFloat(),
                    panX = o.optDouble("panX", 0.0).toFloat(),
                    panY = o.optDouble("panY", 0.0).toFloat(),
                    brightness = o.optDouble("brightness", 0.0).toFloat(),
                    contrast = o.optDouble("contrast", 1.0).toFloat(),
                    bgDarken = o.optDouble("bgDarken", 0.0).toFloat(),
                    bgBlurEdge = o.optDouble("bgBlurEdge", 0.10).toFloat(),
                    floorReflection = o.optDouble("floorReflection", 0.0).toFloat(),
                    leftHeadlight = GlowPoint(
                        o.optDouble("lhX", 0.166).toFloat(),
                        o.optDouble("lhY", 0.445).toFloat()
                    ),
                    rightHeadlight = GlowPoint(
                        o.optDouble("rhX", 0.430).toFloat(),
                        o.optDouble("rhY", 0.445).toFloat()
                    ),
                    leftIndicator = GlowPoint(
                        o.optDouble("liX", 0.151).toFloat(),
                        o.optDouble("liY", 0.530).toFloat()
                    ),
                    rightIndicator = GlowPoint(
                        o.optDouble("riX", 0.464).toFloat(),
                        o.optDouble("riY", 0.495).toFloat()
                    )
                )
            } catch (_: Exception) {
                PhotoEditConfig()
            }
        }
        set(cfg) {
            val o = JSONObject().apply {
                put("zoom", cfg.zoom.toDouble())
                put("panX", cfg.panX.toDouble())
                put("panY", cfg.panY.toDouble())
                put("brightness", cfg.brightness.toDouble())
                put("contrast", cfg.contrast.toDouble())
                put("bgDarken", cfg.bgDarken.toDouble())
                put("bgBlurEdge", cfg.bgBlurEdge.toDouble())
                put("floorReflection", cfg.floorReflection.toDouble())
                put("lhX", cfg.leftHeadlight.x.toDouble())
                put("lhY", cfg.leftHeadlight.y.toDouble())
                put("rhX", cfg.rightHeadlight.x.toDouble())
                put("rhY", cfg.rightHeadlight.y.toDouble())
                put("liX", cfg.leftIndicator.x.toDouble())
                put("liY", cfg.leftIndicator.y.toDouble())
                put("riX", cfg.rightIndicator.x.toDouble())
                put("riY", cfg.rightIndicator.y.toDouble())
            }
            sp.edit().putString("photo_edit_config", o.toString()).apply()
        }

    // Badge
    var badgeStyle: BadgeStyle
        get() = runCatching { BadgeStyle.valueOf(sp.getString("badge_style", "") ?: "") }
            .getOrDefault(BadgeStyle.CHROME_INITIAL)
        set(v) = sp.edit().putString("badge_style", v.name).apply()

    var customLogoPath: String?
        get() = sp.getString("custom_logo_path", null)
        set(v) = sp.edit().putString("custom_logo_path", v).apply()

    // Welcome & Goodbye Audio / Behaviour
    var welcomeEnabled: Boolean
        get() = sp.getBoolean("welcome_enabled", true)
        set(v) = sp.edit().putBoolean("welcome_enabled", v).apply()

    var goodbyeEnabled: Boolean
        get() = sp.getBoolean("goodbye_enabled", true)
        set(v) = sp.edit().putBoolean("goodbye_enabled", v).apply()

    var soundType: SoundType
        get() = runCatching { SoundType.valueOf(sp.getString("sound_type", "") ?: "") }
            .getOrDefault(SoundType.CHIME)
        set(v) = sp.edit().putString("sound_type", v.name).apply()

    var customAudioPath: String?
        get() = sp.getString("custom_audio_path", null)
        set(v) = sp.edit().putString("custom_audio_path", v).apply()

    var customAudioTrimStartMs: Int
        get() = sp.getInt("custom_audio_trim_start_ms", 0)
        set(v) = sp.edit().putInt("custom_audio_trim_start_ms", v.coerceAtLeast(0)).apply()

    var customAudioTrimEndMs: Int
        get() = sp.getInt("custom_audio_trim_end_ms", 20000)
        set(v) = sp.edit().putInt("custom_audio_trim_end_ms", v.coerceIn(500, 20000)).apply()

    var customAudioFadeMs: Int
        get() = sp.getInt("custom_audio_fade_ms", 450)
        set(v) = sp.edit().putInt("custom_audio_fade_ms", v.coerceIn(0, 3000)).apply()

    var customAudioNormalizeGain: Float
        get() = sp.getFloat("custom_audio_norm_gain", 1.0f)
        set(v) = sp.edit().putFloat("custom_audio_norm_gain", v.coerceIn(0.2f, 1.0f)).apply()

    var greetingVolume: Float
        get() = sp.getFloat("greeting_volume", 0.85f)
        set(v) = sp.edit().putFloat("greeting_volume", v.coerceIn(0f, 1f)).apply()

    var greetingDelaySec: Int
        get() = sp.getInt("greeting_delay_sec", 0)
        set(v) = sp.edit().putInt("greeting_delay_sec", v.coerceIn(0, 15)).apply()

    var greetOnColdBoot: Boolean
        get() = sp.getBoolean("greet_on_cold_boot", true)
        set(v) = sp.edit().putBoolean("greet_on_cold_boot", v).apply()

    var greetOnWake: Boolean
        get() = sp.getBoolean("greet_on_wake", true)
        set(v) = sp.edit().putBoolean("greet_on_wake", v).apply()

    var greetingMinGapMin: Int
        get() = sp.getInt("greeting_min_gap_min", 10)
        set(v) = sp.edit().putInt("greeting_min_gap_min", v.coerceIn(0, 180)).apply()

    var muteGreetingDuringCall: Boolean
        get() = sp.getBoolean("mute_greeting_call", true)
        set(v) = sp.edit().putBoolean("mute_greeting_call", v).apply()

    var muteGreetingDuringMedia: Boolean
        get() = sp.getBoolean("mute_greeting_media", false)
        set(v) = sp.edit().putBoolean("mute_greeting_media", v).apply()

    var lastGreetingTimeMs: Long
        get() = sp.getLong("last_greeting_time_ms", 0L)
        set(v) = sp.edit().putLong("last_greeting_time_ms", v).apply()

    var lastBootElapsedMs: Long
        get() = sp.getLong("last_boot_elapsed_ms", -1L)
        set(v) = sp.edit().putLong("last_boot_elapsed_ms", v).apply()

    var lastBootWallMs: Long
        get() = sp.getLong("last_boot_wall_ms", 0L)
        set(v) = sp.edit().putLong("last_boot_wall_ms", v).apply()

    // Theme, Display, Clock, Animations
    var themeId: ThemeId
        get() = runCatching { ThemeId.valueOf(sp.getString("theme_id", "") ?: "") }
            .getOrDefault(ThemeId.DEEP_NAVY)
        set(v) = sp.edit().putString("theme_id", v.name).apply()

    var dayNightMode: DayNightMode
        get() = runCatching { DayNightMode.valueOf(sp.getString("day_night_mode", "") ?: "") }
            .getOrDefault(DayNightMode.NIGHT)
        set(v) = sp.edit().putString("day_night_mode", v.name).apply()

    var animationLevel: AnimationLevel
        get() = runCatching { AnimationLevel.valueOf(sp.getString("animation_level", "") ?: "") }
            .getOrDefault(AnimationLevel.FULL)
        set(v) = sp.edit().putString("animation_level", v.name).apply()

    var use24HourClock: Boolean
        get() = sp.getBoolean("use_24h_clock", false)
        set(v) = sp.edit().putBoolean("use_24h_clock", v).apply()

    var useKmh: Boolean
        get() = sp.getBoolean("use_kmh", true)
        set(v) = sp.edit().putBoolean("use_kmh", v).apply()

    var screenDimLevel: Float
        get() = sp.getFloat("screen_dim_level", 1.0f)
        set(v) = sp.edit().putFloat("screen_dim_level", v.coerceIn(0.25f, 1.0f)).apply()

    // Headlights & Blinkers
    var headlightMode: HeadlightMode
        get() = runCatching { HeadlightMode.valueOf(sp.getString("headlight_mode", "") ?: "") }
            .getOrDefault(HeadlightMode.LINKED)
        set(v) = sp.edit().putString("headlight_mode", v.name).apply()

    var manualHeadlightsOn: Boolean
        get() = sp.getBoolean("manual_headlights_on", false)
        set(v) = sp.edit().putBoolean("manual_headlights_on", v).apply()

    var indicatorDemoEnabled: Boolean
        get() = sp.getBoolean("indicator_demo_enabled", false)
        set(v) = sp.edit().putBoolean("indicator_demo_enabled", v).apply()

    // Projection / Bluetooth / Nav app targets
    var carPlayPackage: String
        get() = sp.getString("carplay_package", DEFAULT_CARLETTER_PKG) ?: DEFAULT_CARLETTER_PKG
        set(v) = sp.edit().putString("carplay_package", v.trim()).apply()

    var androidAutoPackage: String
        get() = sp.getString("android_auto_package", DEFAULT_CARLETTER_PKG) ?: DEFAULT_CARLETTER_PKG
        set(v) = sp.edit().putString("android_auto_package", v.trim()).apply()

    var phoneBtPackage: String
        get() = sp.getString("phone_bt_package", DEFAULT_BT_PKG) ?: DEFAULT_BT_PKG
        set(v) = sp.edit().putString("phone_bt_package", v.trim()).apply()

    var phoneBtActivity: String
        get() = sp.getString("phone_bt_activity", DEFAULT_BT_ACTIVITY) ?: DEFAULT_BT_ACTIVITY
        set(v) = sp.edit().putString("phone_bt_activity", v.trim()).apply()

    var navPackage: String
        get() = sp.getString("nav_package", DEFAULT_CARLETTER_PKG) ?: DEFAULT_CARLETTER_PKG
        set(v) = sp.edit().putString("nav_package", v.trim()).apply()

    var musicDockPackage: String
        get() = sp.getString("music_dock_package", DEFAULT_BT_MUSIC_PKG) ?: DEFAULT_BT_MUSIC_PKG
        set(v) = sp.edit().putString("music_dock_package", v.trim()).apply()

    var mapCardPackage: String
        get() = sp.getString("map_card_package", DEFAULT_CARLETTER_PKG) ?: DEFAULT_CARLETTER_PKG
        set(v) = sp.edit().putString("map_card_package", v.trim()).apply()

    var musicCardPackage: String
        get() = sp.getString("music_card_package", "") ?: ""
        set(v) = sp.edit().putString("music_card_package", v.trim()).apply()

    fun getPillPackage(index: Int): String =
        sp.getString("pill_pkg_$index", "") ?: ""

    fun setPillPackage(index: Int, pkg: String) {
        sp.edit().putString("pill_pkg_$index", pkg.trim()).apply()
    }

    var musicSourcePreference: String
        get() = sp.getString("music_source_pref", "") ?: ""
        set(v) = sp.edit().putString("music_source_pref", v.trim()).apply()

    var musicVisualizerAmbient: Boolean
        get() = sp.getBoolean("music_vis_ambient", true)
        set(v) = sp.edit().putBoolean("music_vis_ambient", v).apply()

    // Network-gated features (documented in About/Privacy)
    var onlineMapTilesEnabled: Boolean
        get() = sp.getBoolean("online_map_tiles_enabled", true)
        set(v) = sp.edit().putBoolean("online_map_tiles_enabled", v).apply()

    var onlineWeatherEnabled: Boolean
        get() = sp.getBoolean("online_weather_enabled", true)
        set(v) = sp.edit().putBoolean("online_weather_enabled", v).apply()

    // Driving lock
    var drivingLockEnabled: Boolean
        get() = sp.getBoolean("driving_lock_enabled", true)
        set(v) = sp.edit().putBoolean("driving_lock_enabled", v).apply()

    // Drawer prefs
    var drawerLargeIcons: Boolean
        get() = sp.getBoolean("drawer_large_icons", true)
        set(v) = sp.edit().putBoolean("drawer_large_icons", v).apply()

    var drawerFavourites: Set<String>
        get() = sp.getStringSet("drawer_favourites", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("drawer_favourites", v).apply()

    var drawerHidden: Set<String>
        get() = sp.getStringSet("drawer_hidden", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("drawer_hidden", v).apply()

    var drawerOrder: List<String>
        get() = readStringList("drawer_order")
        set(v) = writeStringList("drawer_order", v)

    // Bottom Pills (3 by default: Drive Time, Date, Outside Temp)
    var bottomPills: List<PillMetric>
        get() {
            val raw = sp.getString("bottom_pills", null)
            if (raw.isNullOrBlank()) return DEFAULT_PILLS
            return try {
                val arr = JSONArray(raw)
                val list = mutableListOf<PillMetric>()
                for (i in 0 until arr.length()) {
                    runCatching { PillMetric.valueOf(arr.getString(i)) }.getOrNull()?.let { list.add(it) }
                }
                if (list.isEmpty()) DEFAULT_PILLS else list
            } catch (_: Exception) {
                DEFAULT_PILLS
            }
        }
        set(v) {
            val arr = JSONArray()
            v.forEach { arr.put(it.name) }
            sp.edit().putString("bottom_pills", arr.toString()).apply()
        }

    // Left Dock Slots
    var dockSlots: List<DockSlot>
        get() {
            val raw = sp.getString("dock_slots", null)
            if (raw.isNullOrBlank()) return defaultDockSlots()
            return try {
                val arr = JSONArray(raw)
                val list = mutableListOf<DockSlot>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val actionStr = o.getString("action")
                    if (actionStr == "BUILTIN_SPORT") continue
                    val action = runCatching { DockActionType.valueOf(actionStr) }
                        .getOrDefault(DockActionType.BUILTIN_APPS)
                    list.add(
                        DockSlot(
                            id = o.optString("id", "slot_$i"),
                            label = o.optString("label", "App"),
                            iconKey = o.optString("icon", "ic_apps"),
                            actionType = action,
                            targetPackage = o.optString("pkg").takeIf { it.isNotBlank() },
                            targetActivity = o.optString("act").takeIf { it.isNotBlank() }
                        )
                    )
                }
                if (list.isEmpty()) defaultDockSlots() else list
            } catch (_: Exception) {
                defaultDockSlots()
            }
        }
        set(v) {
            val arr = JSONArray()
            v.forEach { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id)
                    put("label", s.label)
                    put("icon", s.iconKey)
                    put("action", s.actionType.name)
                    if (!s.targetPackage.isNullOrBlank()) put("pkg", s.targetPackage)
                    if (!s.targetActivity.isNullOrBlank()) put("act", s.targetActivity)
                })
            }
            sp.edit().putString("dock_slots", arr.toString()).apply()
        }

    // OBD settings
    var obdMode: String
        get() = sp.getString("obd_mode", "BLUETOOTH") ?: "BLUETOOTH" // BLUETOOTH or WIFI
        set(v) = sp.edit().putString("obd_mode", v).apply()

    var obdLastAddress: String?
        get() = sp.getString("obd_last_address", null)
        set(v) = sp.edit().putString("obd_last_address", v).apply()

    var obdLastName: String?
        get() = sp.getString("obd_last_name", null)
        set(v) = sp.edit().putString("obd_last_name", v).apply()

    var obdWifiHost: String
        get() = sp.getString("obd_wifi_host", "192.168.0.10") ?: "192.168.0.10"
        set(v) = sp.edit().putString("obd_wifi_host", v.trim()).apply()

    var obdWifiPort: Int
        get() = sp.getInt("obd_wifi_port", 35000)
        set(v) = sp.edit().putInt("obd_wifi_port", v.coerceIn(1, 65535)).apply()

    var obdAutoReconnect: Boolean
        get() = sp.getBoolean("obd_auto_reconnect", true)
        set(v) = sp.edit().putBoolean("obd_auto_reconnect", v).apply()

    var overheatThresholdC: Int
        get() = sp.getInt("overheat_threshold_c", 105)
        set(v) = sp.edit().putInt("overheat_threshold_c", v.coerceIn(90, 125)).apply()

    var lowBatteryThresholdV: Float
        get() = sp.getFloat("low_battery_threshold_v", 12.2f)
        set(v) = sp.edit().putFloat("low_battery_threshold_v", v.coerceIn(10.5f, 13.5f)).apply()

    // Cached weather
    var cachedWeatherTempC: Float
        get() = sp.getFloat("cached_weather_temp", Float.NaN)
        set(v) = sp.edit().putFloat("cached_weather_temp", v).apply()

    // In-app GitHub Releases updater preferences & cache
    var autoUpdateCheckEnabled: Boolean
        get() = sp.getBoolean("auto_update_check_enabled", true)
        set(v) = sp.edit().putBoolean("auto_update_check_enabled", v).apply()

    var lastUpdateCheckMs: Long
        get() = sp.getLong("last_update_check_ms", 0L)
        set(v) = sp.edit().putLong("last_update_check_ms", v).apply()

    var lastUpdateLatestTag: String?
        get() = sp.getString("last_update_latest_tag", null)
        set(v) = sp.edit().putString("last_update_latest_tag", v).apply()

    var lastUpdateNotes: String?
        get() = sp.getString("last_update_notes", null)
        set(v) = sp.edit().putString("last_update_notes", v).apply()

    var lastUpdateApkUrl: String?
        get() = sp.getString("last_update_apk_url", null)
        set(v) = sp.edit().putString("last_update_apk_url", v).apply()

    var lastUpdateApkName: String
        get() = sp.getString("last_update_apk_name", "app-release.apk") ?: "app-release.apk"
        set(v) = sp.edit().putString("last_update_apk_name", v).apply()

    var lastUpdateApkSizeBytes: Long
        get() = sp.getLong("last_update_apk_size", 0L)
        set(v) = sp.edit().putLong("last_update_apk_size", v).apply()

    var lastUpdateStatusText: String
        get() = sp.getString("last_update_status_text", "") ?: ""
        set(v) = sp.edit().putString("last_update_status_text", v).apply()

    var lastSeenInstalledVersionName: String?
        get() = sp.getString("last_seen_installed_version", null)
        set(v) = sp.edit().putString("last_seen_installed_version", v).apply()

    var cachedWeatherCond: String
        get() = sp.getString("cached_weather_cond", "") ?: ""
        set(v) = sp.edit().putString("cached_weather_cond", v).apply()

    var cachedWeatherTs: Long
        get() = sp.getLong("cached_weather_ts", 0L)
        set(v) = sp.edit().putLong("cached_weather_ts", v).apply()

    // Today's real drive time / distance (never faked)
    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    var todayDriveSeconds: Long
        get() {
            if (sp.getString("today_date_key", "") != todayKey()) return 0L
            return sp.getLong("today_drive_seconds", 0L)
        }
        set(v) = sp.edit()
            .putString("today_date_key", todayKey())
            .putLong("today_drive_seconds", v.coerceAtLeast(0L))
            .apply()

    var todayDistanceKm: Double
        get() {
            if (sp.getString("today_date_key", "") != todayKey()) return 0.0
            return sp.getFloat("today_distance_km", 0f).toDouble()
        }
        set(v) = sp.edit()
            .putString("today_date_key", todayKey())
            .putFloat("today_distance_km", v.coerceAtLeast(0.0).toFloat())
            .apply()

    // Best timed acceleration runs (0-60 / 0-80 / 0-100)
    fun getBestAccel(targetKmh: Int): AccelBestRecord? {
        val raw = sp.getString("best_accel_$targetKmh", null) ?: return null
        return try {
            val o = JSONObject(raw)
            AccelBestRecord(
                targetKmh = targetKmh,
                seconds = o.getDouble("seconds"),
                source = o.optString("source", "GPS"),
                timestampMs = o.optLong("ts", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun recordAccelRunIfBest(targetKmh: Int, seconds: Double, source: String): Boolean {
        val prev = getBestAccel(targetKmh)
        if (prev == null || seconds < prev.seconds) {
            val o = JSONObject().apply {
                put("seconds", seconds)
                put("source", source)
                put("ts", System.currentTimeMillis())
            }
            sp.edit().putString("best_accel_$targetKmh", o.toString()).apply()
            return true
        }
        return false
    }

    fun clearAccelBests() {
        sp.edit()
            .remove("best_accel_60")
            .remove("best_accel_80")
            .remove("best_accel_100")
            .apply()
    }

    // Trip log (capped at 50 recent real trips)
    fun getTripLog(): List<TripRecord> {
        val raw = sp.getString("trip_log", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<TripRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    TripRecord(
                        id = o.optLong("id", 0L),
                        startTimeMs = o.optLong("start", 0L),
                        durationSec = o.optLong("dur", 0L),
                        distanceKm = o.optDouble("dist", 0.0),
                        maxSpeedKmh = o.optInt("maxSpd", 0),
                        maxCoolantC = if (o.has("maxCool")) o.getInt("maxCool") else null,
                        minBatteryV = if (o.has("minBat")) o.getDouble("minBat") else null
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addTripRecord(trip: TripRecord) {
        val existing = getTripLog().toMutableList()
        existing.add(0, trip)
        val trimmed = existing.take(50)
        val arr = JSONArray()
        trimmed.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("start", t.startTimeMs)
                put("dur", t.durationSec)
                put("dist", t.distanceKm)
                put("maxSpd", t.maxSpeedKmh)
                t.maxCoolantC?.let { put("maxCool", it) }
                t.minBatteryV?.let { put("minBat", it) }
            })
        }
        sp.edit().putString("trip_log", arr.toString()).apply()
    }

    // Separate safe reset actions — NEVER deletes photo/audio files unless explicitly requested
    fun resetLayoutOnly() {
        sp.edit()
            .remove("bottom_pills")
            .remove("dock_slots")
            .remove("drawer_order")
            .remove("drawer_favourites")
            .remove("drawer_hidden")
            .remove("drawer_large_icons")
            .remove("pill_pkg_0")
            .remove("pill_pkg_1")
            .remove("pill_pkg_2")
            .remove("pill_pkg_3")
            .apply()
    }

    fun resetAppearanceOnly() {
        sp.edit()
            .remove("theme_id")
            .remove("day_night_mode")
            .remove("animation_level")
            .remove("use_24h_clock")
            .remove("screen_dim_level")
            .remove("car_body_style")
            .remove("car_paint_color")
            .remove("rim_style")
            .remove("badge_style")
            .apply()
    }

    fun resetAllSettings(deleteImportedMedia: Boolean = false) {
        val photoPath = customCarPhotoPath
        val logoPath = customLogoPath
        val audioPath = customAudioPath
        sp.edit().clear().apply()
        if (deleteImportedMedia) {
            listOfNotNull(photoPath, logoPath, audioPath).forEach { path ->
                runCatching { File(path).delete() }
            }
        } else {
            // Preserve references to imported media files so user never loses them unintentionally
            sp.edit().apply {
                if (photoPath != null && File(photoPath).exists()) putString("custom_car_photo_path", photoPath)
                if (logoPath != null && File(logoPath).exists()) putString("custom_logo_path", logoPath)
                if (audioPath != null && File(audioPath).exists()) putString("custom_audio_path", audioPath)
            }.apply()
        }
    }

    fun exportAllAsJson(): JSONObject {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("exportedAtMs", System.currentTimeMillis())
        val map = sp.all
        val data = JSONObject()
        for ((k, v) in map) {
            when (v) {
                is Boolean, is Int, is Long, is Float, is Double, is String -> data.put(k, v)
                is Set<*> -> {
                    val arr = JSONArray()
                    v.forEach { arr.put(it.toString()) }
                    data.put(k, arr)
                }
            }
        }
        root.put("prefs", data)
        return root
    }

    /** Returns list of warning messages for any referenced media files that are missing on this device. */
    fun importAllFromJson(root: JSONObject): List<String> {
        val warnings = mutableListOf<String>()
        val data = root.optJSONObject("prefs") ?: return listOf("Backup file missing 'prefs' object.")
        val editor = sp.edit()
        val keys = data.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = data.get(k)
            when (v) {
                is Boolean -> editor.putBoolean(k, v)
                is Int -> editor.putInt(k, v)
                is Long -> editor.putLong(k, v)
                is Double -> {
                    if (k in FLOAT_KEYS) editor.putFloat(k, v.toFloat())
                    else editor.putLong(k, v.toLong())
                }
                is String -> editor.putString(k, v)
                is JSONArray -> {
                    val set = mutableSetOf<String>()
                    for (i in 0 until v.length()) set.add(v.getString(i))
                    editor.putStringSet(k, set)
                }
            }
        }
        editor.apply()

        listOf(
            "Car photo" to customCarPhotoPath,
            "Custom badge logo" to customLogoPath,
            "Custom welcome audio" to customAudioPath
        ).forEach { (label, path) ->
            if (!path.isNullOrBlank() && !File(path).exists()) {
                warnings.add("$label file not found locally ($path). Fallback asset will be used.")
            }
        }
        return warnings
    }

    private fun readStringList(key: String): List<String> {
        val raw = sp.getString(key, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeStringList(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        sp.edit().putString(key, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "drivedeck_prefs"
        const val DEFAULT_CARLETTER_PKG = "com.carletter.car"
        const val DEFAULT_BT_PKG = "com.imotor.contacts"
        const val DEFAULT_BT_ACTIVITY = "com.imotor.contacts/.ui.MainActivity"
        const val DEFAULT_BT_MUSIC_PKG = "com.imotor.music"
        const val STOCK_LAUNCHER_PKG = "com.android.launcher3"
        const val STOCK_SETTINGS_PKG = "com.android.settings"

        val DEFAULT_PILLS = listOf(
            PillMetric.DRIVE_TIME,
            PillMetric.DATE,
            PillMetric.OUTSIDE_TEMP
        )

        private val FLOAT_KEYS = setOf(
            "custom_audio_norm_gain", "greeting_volume", "screen_dim_level",
            "low_battery_threshold_v", "cached_weather_temp", "today_distance_km"
        )

        fun defaultDockSlots(): List<DockSlot> = listOf(
            DockSlot("nav", "Navigation", "ic_compass", DockActionType.BUILTIN_NAV, DEFAULT_CARLETTER_PKG),
            DockSlot("music", "Music", "ic_music", DockActionType.BUILTIN_MUSIC, DEFAULT_BT_MUSIC_PKG),
            DockSlot("phone", "Phone", "ic_phone", DockActionType.BUILTIN_PHONE, DEFAULT_BT_PKG, DEFAULT_BT_ACTIVITY),
            DockSlot("apps", "Apps", "ic_apps", DockActionType.BUILTIN_APPS),
            DockSlot("settings", "Settings", "ic_settings", DockActionType.BUILTIN_SETTINGS)
        )
    }
}
