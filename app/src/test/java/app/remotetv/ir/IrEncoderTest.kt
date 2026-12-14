package app.remotetv.ir

import app.remotetv.data.Brand
import app.remotetv.data.RemoteKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IrEncoderTest {
    /** Reads a NEC/Samsung32 pattern back as the 32-bit value remotes are usually listed by (MSB-first). */
    private fun pulseDistanceValue(p: IntArray): Long {
        var v = 0L
        for (i in 0 until 32) {
            val space = p[2 + i * 2 + 1]
            v = (v shl 1) or (if (space > 1000) 1L else 0L)
        }
        return v
    }

    @Test fun lgPowerMatchesWellKnownNecValue() {
        val s = IrEncoder.encode(IrCodes.forBrand(Brand.LG).getValue(RemoteKey.POWER))
        assertEquals(38_000, s.frequencyHz)
        assertEquals(9000, s.pattern[0])
        assertEquals(4500, s.pattern[1])
        assertEquals(0x20DF10EFL, pulseDistanceValue(s.pattern))
    }

    @Test fun samsungPowerMatchesWellKnownValue() {
        val s = IrEncoder.encode(IrCodes.forBrand(Brand.SAMSUNG).getValue(RemoteKey.POWER))
        assertEquals(4500, s.pattern[0])
        assertEquals(4500, s.pattern[1])
        assertEquals(0xE0E040BFL, pulseDistanceValue(s.pattern))
    }

    @Test fun sonyPowerIsSirc12RepeatedThreeTimes() {
        val s = IrEncoder.encode(IrCodes.forBrand(Brand.SONY).getValue(RemoteKey.POWER))
        assertEquals(40_000, s.frequencyHz)
        val frame = 2 + 12 * 2
        assertEquals(frame * 3, s.pattern.size)
        // command 0x15 (7 bits) then address 1 (5 bits), LSB first; 1 = 1200us mark
        val bits = (0 until 12).joinToString("") { if (s.pattern[2 + it * 2] == 1200) "1" else "0" }
        assertEquals("1010100" + "10000", bits)
        // each frame lasts 45 ms
        assertEquals(45_000, s.pattern.copyOfRange(0, frame).sum())
    }

    @Test fun patternsStartWithMarkAndFitTransmitLimit() {
        for (brand in listOf(Brand.SAMSUNG, Brand.LG, Brand.SONY)) {
            for ((_, code) in IrCodes.forBrand(brand)) {
                val s = IrEncoder.encode(code)
                assertTrue(s.pattern.all { it > 0 })
                assertTrue("${s.durationUs}us is over ConsumerIrManager's 2s limit", s.durationUs < 2_000_000)
            }
        }
    }

    @Test fun everyRemoteButtonHasACodeForSamsungAndLg() {
        for (brand in listOf(Brand.SAMSUNG, Brand.LG)) {
            val missing = RemoteKey.entries.filter { it !in IrCodes.forBrand(brand) }
            assertEquals("$brand missing $missing", emptyList<RemoteKey>(), missing)
        }
    }
}
