package com.yashit.drivedeck

import com.yashit.drivedeck.core.LocationWeatherManager
import com.yashit.drivedeck.data.ThemeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeAndWeatherTest {

    @Test
    fun eightThemesPresentAndDeepNavyIsFirst() {
        val all = ThemeId.values()
        assertEquals(8, all.size)
        assertEquals(ThemeId.DEEP_NAVY, all.first())
        val labels = all.map { it.label }.toSet()
        assertTrue(labels.contains("Slate Navy"))
        assertTrue(labels.contains("Racing Red"))
        assertTrue(labels.contains("Ice Blue"))
        assertTrue(labels.contains("Amber"))
        assertTrue(labels.contains("Violet"))
        assertTrue(labels.contains("Ember"))
        assertTrue(labels.contains("Green"))
        assertTrue(labels.contains("Classic"))
    }

    @Test
    fun weatherCodesMapToReadableLabels() {
        assertEquals("Clear", LocationWeatherManager.weatherCodeToLabel(0))
        assertEquals("Rain", LocationWeatherManager.weatherCodeToLabel(63))
        assertEquals("Thunder", LocationWeatherManager.weatherCodeToLabel(95))
        assertEquals("Outside", LocationWeatherManager.weatherCodeToLabel(999))
    }
}
