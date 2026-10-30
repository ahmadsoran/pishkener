package com.pishkener.app

import com.pishkener.app.domain.pid.PidEquationParser
import org.junit.Assert.assertEquals
import org.junit.Test

class PidEquationParserTest {

    private val parser = PidEquationParser()

    @Test
    fun testRpmEquation() {
        // Mode 01 PID 0C: ((A * 256) + B) / 4
        // If A = 0x1F (31), B = 0x40 (64) -> ((31 * 256) + 64) / 4 = 8000 / 4 = 2000.0
        val node = parser.parse("((A * 256) + B) / 4")
        val result = parser.evaluate(node, listOf(0x1F, 0x40))
        assertEquals(2000.0, result, 0.001)
    }

    @Test
    fun testCoolantTempEquation() {
        // Mode 01 PID 05: A - 40
        // A = 128 -> 88°C
        val node = parser.parse("A - 40")
        val result = parser.evaluate(node, listOf(128))
        assertEquals(88.0, result, 0.001)
    }

    @Test
    fun testBitmaskExtraction() {
        // {A:7} extracts bit 7
        // Byte 0x80 -> 128 (bit 7 is 1)
        val node = parser.parse("{A:7}")
        val res1 = parser.evaluate(node, listOf(0x80))
        assertEquals(1.0, res1, 0.001)

        val res2 = parser.evaluate(node, listOf(0x7F))
        assertEquals(0.0, res2, 0.001)
    }

    @Test
    fun testKarmanMafEquation() {
        // Mitsubishi MUT-II Karman MAF Hz: ((A * 256) + B) * 6.25
        // A = 0, B = 24 -> 24 * 6.25 = 150.0 Hz
        val node = parser.parse("((A * 256) + B) * 6.25")
        val result = parser.evaluate(node, listOf(0, 24))
        assertEquals(150.0, result, 0.001)
    }

    @Test
    fun testFuelTrimEquation() {
        // (A - 128) * 100 / 128
        // A = 152 -> (24 * 100) / 128 = 18.75%
        val node = parser.parse("(A - 128) * 100 / 128")
        val result = parser.evaluate(node, listOf(152))
        assertEquals(18.75, result, 0.001)
    }

    @Test
    fun testSensorReference() {
        val node = parser.parse("VAL{RPM} / 100")
        val result = parser.evaluate(node, emptyList()) { sensor ->
            if (sensor == "RPM") 3200.0 else 0.0
        }
        assertEquals(32.0, result, 0.001)
    }
}
