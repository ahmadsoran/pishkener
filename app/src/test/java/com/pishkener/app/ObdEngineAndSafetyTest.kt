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

    @Test
    fun busInitOkIsAcceptedWhileRealErrorsStayRejected() {
        val engine = Elm327Engine(MockObdTransport())

        // ISO 9141-2 / KWP2000 responses frequently include "BUS INIT: OK" or "BUS INIT: ...OK"
        val cleanedInit = engine.cleanResponse("BUS INIT: ...OK\r41 00 BE 3E B8 11>")
        assertFalse(engine.isErrorResponse(cleanedInit))
        assertTrue(engine.isPositiveEcuResponse(cleanedInit))
        assertEquals(listOf("04", "05", "06", "07").all { it in engine.parseSupportedPidsBitmask(cleanedInit, 0x00) }, true)

        val cleanedRpm = engine.cleanResponse("BUS INIT: OK\r41 0C 0F A0>")
        assertFalse(engine.isErrorResponse(cleanedRpm))
        assertEquals(listOf(0x0F, 0xA0), engine.extractPidPayloadBytes(cleanedRpm, "01", "0C"))

        // Calling isErrorResponse directly without cleanResponse should also accept BUS INIT: OK
        assertFalse(engine.isErrorResponse("BUS INIT: OK 41 00 BE 3E B8 11"))

        // True errors MUST still be rejected
        assertTrue(engine.isErrorResponse("BUS INIT: ERROR"))
        assertTrue(engine.isErrorResponse("BUS INIT: ...ERROR"))
        assertTrue(engine.isErrorResponse("BUS ERROR"))
        assertTrue(engine.isErrorResponse("NO DATA"))
        assertTrue(engine.isErrorResponse("UNABLE TO CONNECT"))
        assertTrue(engine.isErrorResponse("CAN ERROR"))
    }

    @Test
    fun parseDtcCodesHandlesIso9141AndCanSingleAndMultiFrame() {
        val engine = Elm327Engine(MockObdTransport())

        // ISO 9141-2 with BUS INIT: OK prefix and trailing zero padding
        assertEquals(
            listOf("P0171"),
            engine.parseDtcCodes("BUS INIT: OK\r43 01 71 00 00 00 00", 0x43, isCanHint = false)
        )

        // ISO 9141-2 with echoed 03 prefix
        assertEquals(
            listOf("P0171", "P0300"),
            engine.parseDtcCodes("03 43 01 71 03 00 00 00", 0x43, isCanHint = false)
        )

        // ISO 9141-2 with header+trailing checksum (7 bytes after 0x43)
        assertEquals(
            listOf("P0171"),
            engine.parseDtcCodes("48 6B 10 43 01 71 00 00 00 00 E6", 0x43, isCanHint = false)
        )

        // CAN single-frame with count byte
        assertEquals(
            listOf("P0171", "P0300"),
            engine.parseDtcCodes("43 02 01 71 03 00", 0x43, isCanHint = true)
        )

        // CAN 3 DTCs (count byte + 6 bytes = 7 bytes) and zero-padded 3 DTCs (even length)
        assertEquals(
            listOf("P0171", "P0300", "P0133"),
            engine.parseDtcCodes("43 03 01 71 03 00 01 33 00 00", 0x43, isCanHint = true)
        )

        // CAN multi-frame with ISO-TP length and frame indices
        assertEquals(
            listOf("P0171", "P0300", "P0133", "P0141"),
            engine.parseDtcCodes("00A 0: 43 04 01 71 03 00 1: 01 33 01 41 00 00", 0x43, isCanHint = true)
        )

        // Clean CAN reply
        assertEquals(
            emptyList<String>(),
            engine.parseDtcCodes("43 00", 0x43, isCanHint = true)
        )

        // Valid vs invalid DTC reply distinction
        assertTrue(engine.isValidDtcReply("NO DATA", 0x43))
        assertTrue(engine.isValidDtcReply("43 00", 0x43))
        assertTrue(engine.isValidDtcReply("BUS INIT: OK\r43 01 71 00 00 00 00", 0x43))
        assertFalse(engine.isValidDtcReply("", 0x43))
        assertFalse(engine.isValidDtcReply("UNABLE TO CONNECT", 0x43))
        assertFalse(engine.isValidDtcReply("BUS INIT: ERROR", 0x43))
        assertFalse(engine.isValidDtcReply("?", 0x4A))
    }

    @Test
    fun streamReaderExtendsDeadlineOnBusInitAndRespectsPrompt() = runTest {
        val bytes = "BUS INIT: ...OK\r41 00 BE 3E B8 11>".toByteArray(Charsets.US_ASCII)
        val stream = java.io.ByteArrayInputStream(bytes)
        val result = com.pishkener.app.core.hardware.ObdStreamReader.readUntilPrompt(stream, 500L, "0100")
        assertTrue(result.contains("41 00 BE 3E B8 11"))
        assertFalse(result.contains(">"))
    }

    @Test
    fun realtimePollingProfileKeepsSafeTimeoutCeilingAndZeroDelay() {
        val rt = com.pishkener.app.core.model.PollingProfile.REALTIME
        assertEquals(0L, rt.fastDelayMs)
        assertTrue(rt.liveTimeoutMs >= 1_500L)
    }

    @Test
    fun engineCapabilityDisableHelpersResetPollModeLabel() = runTest {
        val mock = MockObdTransport()
        val engine = Elm327Engine(mock)
        assertTrue(mock.connect("").isSuccess)
        assertTrue(engine.initializeAdapter().isSuccess)
        assertTrue(engine.supportsMultiPid)

        engine.disableMultiPid()
        assertFalse(engine.supportsMultiPid)

        engine.disableCountSuffix()
        assertFalse(engine.supportsCountSuffix)
        assertEquals("Standard", engine.activePollModeLabel)
        mock.disconnect()
    }
}
