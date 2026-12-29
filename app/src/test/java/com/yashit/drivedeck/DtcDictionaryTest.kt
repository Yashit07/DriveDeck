package com.yashit.drivedeck

import com.yashit.drivedeck.data.DtcDictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcDictionaryTest {

    @Test
    fun decodesAllFourDtcCategories() {
        assertNull(DtcDictionary.decodeTwoByteDtc(0x00, 0x00))
        assertEquals("P0300", DtcDictionary.decodeTwoByteDtc(0x03, 0x00))
        assertEquals("P2453", DtcDictionary.decodeTwoByteDtc(0x24, 0x53))
        assertEquals("C0035", DtcDictionary.decodeTwoByteDtc(0x40, 0x35))
        assertEquals("B1000", DtcDictionary.decodeTwoByteDtc(0x90, 0x00))
        assertEquals("U0100", DtcDictionary.decodeTwoByteDtc(0xC1, 0x00))
    }

    @Test
    fun providesPlainWordsForDieselAndUnknownCodes() {
        val egr = DtcDictionary.lookup("p0401")
        assertEquals("P0401", egr.code)
        assertTrue(egr.explanation.lowercase().contains("exhaust") || egr.title.lowercase().contains("egr"))

        val dpf = DtcDictionary.lookup("P2463")
        assertEquals("URGENT", dpf.severity)

        val unknown = DtcDictionary.lookup("P1999")
        assertEquals("P1999", unknown.code)
        assertTrue(unknown.explanation.contains("offline dictionary"))
    }
}
