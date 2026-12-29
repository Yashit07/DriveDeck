package com.yashit.drivedeck

import com.yashit.drivedeck.core.Elm327Parser
import com.yashit.drivedeck.core.FakeElm327Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Elm327ParserTest {

    @Test
    fun parsesStandardMode01Pids() {
        assertEquals(2150, Elm327Parser.parseRpm("41 0C 21 98\r\n>"))
        assertEquals(88, Elm327Parser.parseCoolantC("41 05 80"))
        assertEquals(65, Elm327Parser.parseSpeedKmh("41 0D 41"))
        assertEquals(50, Elm327Parser.parseEngineLoadPct("41 04 80"))
        assertEquals(60, Elm327Parser.parseFuelPct("41 2F 99"))
        assertEquals(14.1, Elm327Parser.parseControlModuleVoltage("41 42 37 14")!!, 0.01)
        assertEquals(13.8, Elm327Parser.parseAtRv("13.8V\r>")!!, 0.01)
    }

    @Test
    fun neverInventsNumbersOnMissingOrErrorResponses() {
        assertNull(Elm327Parser.parseRpm("NO DATA"))
        assertNull(Elm327Parser.parseCoolantC("UNABLE TO CONNECT"))
        assertNull(Elm327Parser.parseFuelPct("?"))
        assertNull(Elm327Parser.parseSpeedKmh("ERROR"))
        assertNull(Elm327Parser.parseControlModuleVoltage("41 42 00 00")) // out-of-range 0V
        assertNull(Elm327Parser.parseAtRv("NO DATA"))
    }

    @Test
    fun fakeElm327SourceRoundTripAndClear() {
        val fake = FakeElm327Source(
            rpm = 1850,
            coolantC = 91,
            batteryV = 14.2,
            fuelPct = null, // unsupported PID test
            speedKmh = 42,
            engineLoadPct = 34,
            storedDtcs = mutableListOf("P0401", "P2453"),
            pendingDtcs = mutableListOf("P0299")
        )
        fake.connect()
        assertEquals(1850, Elm327Parser.parseRpm(fake.sendCommand("010C")))
        assertEquals(91, Elm327Parser.parseCoolantC(fake.sendCommand("0105")))
        assertNull(Elm327Parser.parseFuelPct(fake.sendCommand("012F")))
        assertEquals(42, Elm327Parser.parseSpeedKmh(fake.sendCommand("010D")))
        assertEquals(14.2, Elm327Parser.parseAtRv(fake.sendCommand("ATRV"))!!, 0.05)

        val stored = Elm327Parser.parseDtcs(fake.sendCommand("03"), "43")
        assertEquals(listOf("P0401", "P2453"), stored)
        val pending = Elm327Parser.parseDtcs(fake.sendCommand("07"), "47")
        assertEquals(listOf("P0299"), pending)

        assertEquals("44", fake.sendCommand("04"))
        assertTrue(Elm327Parser.parseDtcs(fake.sendCommand("03"), "43").isEmpty())
        fake.disconnect()
    }
}
