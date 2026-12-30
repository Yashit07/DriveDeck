package com.yashit.drivedeck.data

import android.graphics.Color

enum class ThemeId(
    val label: String,
    val accentHex: String,
    val accentGlowHex: String,
    val accentSoftDarkHex: String,
    val accentSoftLightHex: String,
    val mapTintMatrixHue: Float // subtle tint factor reference
) {
    DEEP_NAVY("Slate Navy", "#A4B2CC", "#C4CFE2", "#232E45", "#E8EDF5", 220f),
    RACING_RED("Racing Red", "#E5252A", "#FF4B50", "#2A1215", "#FDE8E8", 0f),
    ICE_BLUE("Ice Blue", "#24B6FF", "#6ED2FF", "#0E2230", "#E0F2FE", 200f),
    AMBER("Amber", "#FF9F1C", "#FFC466", "#2B2010", "#FEF3C7", 36f),
    VIOLET("Violet", "#9B5DE5", "#C084FC", "#211630", "#F3E8FF", 270f),
    EMBER("Ember", "#FF5A1F", "#FF895C", "#2D1810", "#FFEDD5", 16f),
    GREEN("Green", "#10B981", "#34D399", "#0E261F", "#D1FAE5", 155f),
    CLASSIC("Classic", "#D8DEE9", "#FFFFFF", "#1E242E", "#E5E7EB", -1f);

    val accentColor: Int get() = Color.parseColor(accentHex)
    val accentGlowColor: Int get() = Color.parseColor(accentGlowHex)
    val accentSoftDarkColor: Int get() = Color.parseColor(accentSoftDarkHex)
    val accentSoftLightColor: Int get() = Color.parseColor(accentSoftLightHex)
}

enum class DayNightMode(val label: String) {
    AUTO_HEADLIGHT("Auto (Headlights)"),
    NIGHT("Always Night"),
    DAY("Always Day")
}

enum class HeadlightMode(val label: String) {
    LINKED("Linked (carletter_night_mode)"),
    SUNSET("Follow Sunset"),
    MANUAL("Manual Toggle")
}

enum class AnimationLevel(val label: String) {
    FULL("Full"),
    REDUCED("Reduced"),
    OFF("Off")
}

enum class CarBodyStyle(val label: String, val subtitle: String) {
    COMPACT_SUV("Compact SUV", "XUV300-style upright stance"),
    FULL_SUV("Full SUV", "Bold 3-row silhouette"),
    SPORT_SEDAN("Sport Sedan", "Low sculpted fastback"),
    HOT_HATCH("Hot Hatch", "Wide sporty hatchback"),
    COUPE_CROSSOVER("Coupe SUV", "Sloping roof crossover")
}

enum class CarPaintColor(val label: String, val bodyHex: String, val highlightHex: String, val shadowHex: String) {
    OBSIDIAN_BLACK("Obsidian Black", "#1C2026", "#4A5463", "#090B0E"),
    PEARL_WHITE("Pearl White", "#E6EAF0", "#FFFFFF", "#98A2B3"),
    RACING_RED("Racing Red", "#B81D24", "#EE4B52", "#520A0E"),
    NAPOLI_SILVER("Napoli Silver", "#949FAB", "#D4DCE6", "#454D57"),
    AQUAMARINE("Aquamarine", "#1D7F8C", "#57B8C4", "#0C3940"),
    SUNLIT_GOLD("Sunlit Gold", "#B5893D", "#E6C27A", "#573E14"),
    MIDNIGHT_BLUE("Midnight Blue", "#1D3B6E", "#4A74B5", "#0B1933"),
    FOREST_GREEN("Forest Green", "#1F4F3E", "#4A8770", "#0C2119");

    val bodyColor: Int get() = Color.parseColor(bodyHex)
    val highlightColor: Int get() = Color.parseColor(highlightHex)
    val shadowColor: Int get() = Color.parseColor(shadowHex)
}

enum class RimStyle(val label: String) {
    MACHINED_DUAL("Machined Dual-Tone"),
    SILVER_ALLOY("Silver Alloy"),
    GLOSS_BLACK("Gloss Black"),
    BRONZE_SPORT("Bronze Sport"),
    GUNMETAL("Gunmetal")
}

enum class BadgeStyle(val label: String) {
    CHROME_INITIAL("Driver Initial (Chrome)"),
    GENERIC_CREST("Generic Crest"),
    IMPORTED_LOGO("Imported Logo")
}

enum class SoundType(val label: String) {
    CHIME("Warm Chime"),
    SPOKEN_WELCOME("Spoken Welcome (Offline TTS)"),
    AIRLINE_GREETING("Airline Two-Tone"),
    CUSTOM_AUDIO("My Audio File (≤20s)")
}

enum class PillMetric(val label: String, val shortLabel: String) {
    DRIVE_TIME("Drive Time", "DRIVE"),
    DATE("Date", "DATE"),
    OUTSIDE_TEMP("Outside Temp", "TEMP"),
    RPM("Engine RPM", "RPM"),
    COOLANT("Coolant Temp", "COOLANT"),
    BATTERY("Battery Voltage", "BATTERY"),
    FUEL("Fuel Level", "FUEL"),
    OBD_SPEED("OBD Speed", "SPEED"),
    ENGINE_LOAD("Engine Load", "LOAD"),
    GPS_SPEED("GPS Speed", "GPS SPD"),
    WEATHER("Weather", "WEATHER")
}

enum class DockActionType {
    BUILTIN_NAV,
    BUILTIN_MUSIC,
    BUILTIN_PHONE,
    BUILTIN_APPS,
    BUILTIN_SETTINGS,
    BUILTIN_BRIGHTNESS,
    BUILTIN_ENGINE,
    BUILTIN_DIAG,
    BUILTIN_HOME_CHOOSER,
    APP_PACKAGE
}

data class DockSlot(
    val id: String,
    val label: String,
    val iconKey: String,
    val actionType: DockActionType,
    val targetPackage: String? = null,
    val targetActivity: String? = null
)

data class GlowPoint(
    val x: Float, // normalized 0..1 inside CarStudioView image bounds
    val y: Float
)

data class PhotoEditConfig(
    val zoom: Float = 1.0f,
    val panX: Float = 0f,       // normalized -0.5..0.5
    val panY: Float = 0f,
    val brightness: Float = 0f, // -100..100
    val contrast: Float = 1.0f, // 0.5..1.8
    val bgDarken: Float = 0.0f, // studio photo already pure black; radial navy blend handles seamlessly
    val bgBlurEdge: Float = 0.10f, // ~10% soft alpha feather mask on all 4 edges
    val floorReflection: Float = 0.0f, // photo already includes studio floor shadow
    val leftHeadlight: GlowPoint = GlowPoint(0.166f, 0.445f),
    val rightHeadlight: GlowPoint = GlowPoint(0.430f, 0.445f),
    val leftIndicator: GlowPoint = GlowPoint(0.151f, 0.530f),
    val rightIndicator: GlowPoint = GlowPoint(0.464f, 0.495f)
)

data class AccelBestRecord(
    val targetKmh: Int,
    val seconds: Double,
    val source: String, // "GPS" or "OBD"
    val timestampMs: Long
)

data class TripRecord(
    val id: Long,
    val startTimeMs: Long,
    val durationSec: Long,
    val distanceKm: Double,
    val maxSpeedKmh: Int,
    val maxCoolantC: Int?,
    val minBatteryV: Double?
)

data class DtcEntry(
    val code: String,
    val title: String,
    val explanation: String,
    val advice: String,
    val severity: String // "INFO", "CAUTION", "URGENT"
)

data class ObdSnapshot(
    val state: ObdState = ObdState.DISCONNECTED,
    val statusDetail: String = "No adapter connected",
    val connectionType: String = "None", // "Bluetooth", "Wi-Fi", "Simulated"
    val rpm: Int? = null,
    val coolantC: Int? = null,
    val batteryV: Double? = null,
    val fuelPct: Int? = null,
    val speedKmh: Int? = null,
    val engineLoadPct: Int? = null,
    val dtcCodes: List<String> = emptyList(),
    val pendingDtcCodes: List<String> = emptyList(),
    val lastUpdatedMs: Long = 0L,
    val unsupportedPids: Set<String> = emptySet(),
    val isSimulated: Boolean = false
)

enum class ObdState(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    SIMULATED("Simulated (Test)"),
    ERROR("Error")
}

data class WeatherData(
    val tempC: Double,
    val condition: String,
    val timestampMs: Long,
    val isFromCache: Boolean = false
)

data class SignalState(
    val headlightsOn: Boolean = false,
    val headlightSource: String = "Waiting for signal",
    val headlightRawValue: String = "—",
    val headlightUpdatedMs: Long = 0L,
    val blinkerLeftOn: Boolean = false,
    val blinkerRightOn: Boolean = false,
    val blinkerSource: String = "No live signal reachable (fallback only)",
    val blinkerDemoActive: Boolean = false,
    val keyOffState: String = "Active (listening for sleep/shutdown)",
    val lastPowerEvent: String = "None yet",
    val lastPowerEventMs: Long = 0L,
    val isColdBootPending: Boolean = false,
    val carLetterNightModeDetected: Boolean = false
)

data class DiagRow(
    val key: String,
    val label: String,
    val value: String,
    val status: DiagStatus,
    val cause: String,
    val fix: String,
    val actionId: String? = null
)

enum class DiagStatus { OK, WARN, ERROR, INFO }

data class AppEntry(
    val label: String,
    val packageName: String,
    val activityName: String,
    val isFavourite: Boolean = false,
    val isHidden: Boolean = false,
    val customOrder: Int = Int.MAX_VALUE
)

data class MediaState(
    val title: String = "No music playing",
    val artist: String = "Start CarLetter or Bluetooth audio",
    val albumArt: android.graphics.Bitmap? = null,
    val sourcePackage: String? = null,
    val sourceLabel: String = "No active player",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val hasPermission: Boolean = false
)
