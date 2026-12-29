package com.yashit.drivedeck

import com.yashit.drivedeck.core.SunsetCalc
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SunsetCalcTest {

    @Test
    fun delhiNoonIsDayAndMidnightIsNight() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata")
        val noon = Calendar.getInstance(ist).apply {
            set(2026, Calendar.JUNE, 21, 12, 30, 0)
        }.timeInMillis
        val midnight = Calendar.getInstance(ist).apply {
            set(2026, Calendar.JUNE, 21, 23, 30, 0)
        }.timeInMillis

        assertFalse(SunsetCalc.isAfterSunsetOrBeforeSunrise(28.6139, 77.2090, noon, ist))
        assertTrue(SunsetCalc.isAfterSunsetOrBeforeSunrise(28.6139, 77.2090, midnight, ist))
    }

    @Test
    fun computesValidSunTimesAcrossSeasons() {
        val winter = SunsetCalc.computeSunTimes(28.6139, 77.2090, 15)
        val summer = SunsetCalc.computeSunTimes(28.6139, 77.2090, 172)
        assertNotNull(winter)
        assertNotNull(summer)
        // Summer day length > winter day length in Northern Hemisphere
        val winterLen = winter!!.sunsetMinutesUtc - winter.sunriseMinutesUtc
        val summerLen = summer!!.sunsetMinutesUtc - summer.sunriseMinutesUtc
        assertTrue(summerLen > winterLen)
    }
}
