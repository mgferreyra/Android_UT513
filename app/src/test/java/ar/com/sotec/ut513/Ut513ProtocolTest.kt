package ar.com.sotec.ut513

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mismas tramas reales que sotec_ut513/tests/sample_frames.py. */
class Ut513ProtocolTest {

    private fun p(hex: String) = Ut513Protocol.parse(Ut513Protocol.fromHex(hex))!!

    @Test fun mohm500() {
        val r = p("F7 00 00 00 7A 7D FD 7D 7D 00 00 06 AF F7 40 05 B7 DF D2 E1 0D 0A")
        assertEquals("13.8", r.display); assertEquals("MΩ", r.unit); assertEquals(500, r.testVoltage)
        assertEquals(13.8e6, r.valueOhm!!, 1.0); assertEquals("000:03", r.timer); assertTrue(r.measuring)
    }

    @Test fun mohm1000held() {
        val r = p("F7 00 00 00 70 7D FD 7D 7D 00 00 06 DF B7 40 57 D7 DF D2 E9 0D 0A")
        assertEquals("10.9", r.display); assertEquals(1000, r.testVoltage); assertEquals(7, r.elapsedS)
        assertTrue(r.held)
    }

    @Test fun gohm2500() {
        val r = p("FF FF E0 00 60 60 FD 7D 7D 00 00 06 FF E3 83 E5 B7 DF D2 E9 0D 0A")
        assertEquals("18.2", r.display); assertEquals("GΩ", r.unit); assertEquals(2500, r.testVoltage)
        assertEquals(11, r.elapsedS)
    }

    @Test fun idle5000() {
        val r = p("00 00 00 00 7D 7D FD 7D 7D 00 00 00 00 00 45 B7 D7 DF D2 29 0D 0A")
        assertEquals("", r.display); assertEquals(5000, r.testVoltage)
    }

    @Test fun overRange() {
        val r = p("FF FF E0 00 7D 60 FD 7D 7D 00 00 D7 D8 00 80 05 B7 DF D2 E1 0D 0A")
        assertEquals("OL", r.display); assertTrue(r.overRange); assertNull(r.valueOhm)
        assertEquals("000:10", r.timer)
    }

    @Test fun invalid() {
        assertNull(Ut513Protocol.parse(Ut513Protocol.fromHex("00 E4 C7 C7")))
    }
}
