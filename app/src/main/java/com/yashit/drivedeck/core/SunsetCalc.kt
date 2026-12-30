package com.yashit.drivedeck.core

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure offline sunrise/sunset calculator (NOAA/Zenith 90.833° approximation).
 * Zero network dependency. Used as fallback headlight signal when carletter_night_mode is absent.
 */
object SunsetCalc {

    data class SunTimes(val sunriseMinutesUtc: Double, val sunsetMinutesUtc: Double)

    fun isAfterSunsetOrBeforeSunrise(
        lat: Double,
        lon: Double,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val sun = computeSunTimes(lat, lon, dayOfYear) ?: run {
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            return hour >= 18 || hour < 6
        }
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMillis }
        val utcMinutes = utcCal.get(Calendar.HOUR_OF_DAY) * 60.0 + utcCal.get(Calendar.MINUTE)
        val rise = normalizeMinutes(sun.sunriseMinutesUtc)
        val set = normalizeMinutes(sun.sunsetMinutesUtc)
        return if (rise < set) {
            utcMinutes < rise || utcMinutes >= set
        } else {
            // Wraps midnight UTC (e.g. India UTC+5:30 has rise ~00:30-01:30 UTC, set ~12:30-13:45 UTC)
            utcMinutes < rise && utcMinutes >= set
        }
    }

    fun computeSunTimes(lat: Double, lon: Double, dayOfYear: Int): SunTimes? {
        val clampedLat = lat.coerceIn(-89.0, 89.0)
        val gamma = 2.0 * Math.PI / 365.0 * (dayOfYear - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma)
            - 0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma))
        val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) -
            0.006758 * cos(2 * gamma) + 0.000907 * sin(2 * gamma) -
            0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)

        val latRad = Math.toRadians(clampedLat)
        val zenithRad = Math.toRadians(90.833)
        val cosHa = (cos(zenithRad) / (cos(latRad) * cos(decl))) - tan(latRad) * tan(decl)
        if (cosHa < -1.0 || cosHa > 1.0) return null
        val haDeg = Math.toDegrees(acos(cosHa))
        val sunriseUtc = 720.0 - 4.0 * (lon + haDeg) - eqTime
        val sunsetUtc = 720.0 - 4.0 * (lon - haDeg) - eqTime
        return SunTimes(sunriseUtc, sunsetUtc)
    }

    private fun normalizeMinutes(m: Double): Double {
        var x = m - 1440.0 * floor(m / 1440.0)
        if (x < 0) x += 1440.0
        return x
    }
}
