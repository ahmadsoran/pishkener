package com.pishkener.app

import com.pishkener.app.core.hardware.MockObdTransport
import com.pishkener.app.domain.ai.AgenticTools
import com.pishkener.app.domain.obd.Elm327Engine
import com.pishkener.app.domain.pid.StandardPids
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdEngineAndSafetyTest {

    @Test
    fun parseSupportedPidsBitmaskDecodesStandardJ1979Mask() {
        val engine = Elm327Engine(MockObdTransport())
        val supported = engine.parseSupportedPidsBitmask("4100BE3EB811", 0x00)
        // BE = 10111110 -> 01, 03, 04, 05, 06, 07
        assertTrue("04" in supported)
        assertTrue("05" in supported)
        assertTrue("0C" in supported)
        assertTrue("0D" in supported)
        assertTrue("11" in supported)
        assertTrue("20" in supported)
        assertFalse("02" in supported)
        assertFalse("08" in supported)
    }

    @Test
    fun parseMultiPidPayloadHandlesCompactAndSpacedReplies() {
        val engine = Elm327Engine(MockObdTransport())
        val pids = listOf(StandardPids.RPM, StandardPids.SPEED, StandardPids.THROTTLE_POS, StandardPids.ENGINE_LOAD)

        val compact = engine.parseMultiPidPayload("410C0FA00D3C1133044A", pids)
        assertEquals(listOf(0x0F, 0xA0), compact["0C"])
        assertEquals(listOf(0x3C), compact["0D"])
        assertEquals(listOf(0x33), compact["11"])
        assertEquals(listOf(0x4A), compact["04"])

        val spaced = engine.parseMultiPidPayload("41 0C 0B B8 0D 28", pids)
        assertEquals(listOf(0x0B, 0xB8), spaced["0C"])
        assertEquals(listOf(0x28), spaced["0D"])
    }

    @Test
    fun commandBuildersFormatOptionalCountSuffix() {
        val engine = Elm327Engine(MockObdTransport())
        assertEquals("010C1", engine.buildSinglePidCommand(StandardPids.RPM, useCountSuffix = true))
        assertEquals("010C", engine.buildSinglePidCommand(StandardPids.RPM, useCountSuffix = false))
        assertEquals(
            "010C0D11041",
            engine.buildMultiPidCommand(listOf(StandardPids.RPM, StandardPids.SPEED, StandardPids.THROTTLE_POS, StandardPids.ENGINE_LOAD), useCountSuffix = true)
        )
    }

    @Test
    fun readOnlySafetyClassifierBlocksWritesAndHeaderChanges() {
        // Safe read-only
        assertTrue(AgenticTools.isReadOnlyObdCommand("010C"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("010C1"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("010C0D111"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("03"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("07"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("0A"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("0902"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("ATRV"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("ATI"))
        assertTrue(AgenticTools.isReadOnlyObdCommand("ATDP"))

        // Unsafe / state-changing -> MUST require confirmation
        assertFalse(AgenticTools.isReadOnlyObdCommand("04"))
        assertFalse(AgenticTools.isReadOnlyObdCommand("14FFFFFF"))
        assertFalse(AgenticTools.isReadOnlyObdCommand("ATSH7E0"))
        assertFalse(AgenticTools.isReadOnlyObdCommand("ATZ"))
        assertFalse(AgenticTools.isReadOnlyObdCommand("ATSP6"))
        assertFalse(AgenticTools.isReadOnlyObdCommand("2F010203"))
        assertFalse(AgenticTools.isReadOnlyObdCommand("3101FF00"))
        assertFalse(AgenticTools.isReadOnlyObdCommand(""))
    }

    @Test
    fun mockSimulatorSupportsInitAndMultiPidBatch() = runTest {
        val mock = MockObdTransport()
        val engine = Elm327Engine(mock)
        assertTrue(mock.connect("").isSuccess)

        val initRes = engine.initializeAdapter()
        assertTrue(initRes.isSuccess)
        val health = initRes.getOrThrow()
        assertTrue(health.isEcuResponding)
        assertTrue(health.supportedPidCount > 0)
        assertTrue(engine.supportsMultiPid)

        val multi = engine.sendCommandRaw(engine.buildMultiPidCommand(StandardPids.FAST_POLL_PIDS)).getOrThrow()
        val parsed = engine.parseMultiPidPayload(multi, StandardPids.FAST_POLL_PIDS)
        assertEquals(4, parsed.size)
        mock.disconnect()
    }
}
