package com.pishkener.app.domain.obd

import com.pishkener.app.core.hardware.ObdTransport
import com.pishkener.app.core.model.ConnectionStepResult
import com.pishkener.app.core.model.ObdConnectionHealth
import com.pishkener.app.core.model.PidDefinition
import com.pishkener.app.core.model.StepStatus
import com.pishkener.app.domain.pid.StandardPids
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

class Elm327Engine(
    private val transport: ObdTransport
) {
    private val busMutex = Mutex()

    companion object {
        private val SEARCHING_REGEX = Regex("SEARCHING\\.*", RegexOption.IGNORE_CASE)
        private val BUS_INIT_OK_REGEX = Regex("BUS\\s*INIT\\s*:\\s*[.\\s]*OK", RegexOption.IGNORE_CASE)
        private val FRAME_INDEX_REGEX = Regex("\\b[0-9A-F]:\\s*", RegexOption.IGNORE_CASE)
    }

    @Volatile
    var detectedAdapterVersion: String = "Unknown"
        private set

    @Volatile
    var currentProtocol: ObdProtocol = ObdProtocol.AUTO
        private set

    @Volatile
    var detectedProtocolName: String = "Automatic"
        private set

    @Volatile
    var isCanBus: Boolean = false
        private set

    @Volatile
    var supportsCountSuffix: Boolean = false
        private set

    @Volatile
    var supportsMultiPid: Boolean = false
        private set

    @Volatile
    var supportedPids: Set<String> = emptySet()
        private set

    @Volatile
    var lastCommandRttMs: Long = 0L
        private set

    val activePollModeLabel: String
        get() = when {
            supportsMultiPid -> "CAN Multi-PID"
            supportsCountSuffix -> if (isCanBus) "CAN Fast (1-reply)" else "Fast (1-reply)"
            else -> "Standard"
        }

    fun disableCountSuffix() {
        supportsCountSuffix = false
    }

    fun disableMultiPid() {
        supportsMultiPid = false
    }

    /**
     * Initializes adapter + protocol lock and populates [ObdConnectionHealth] in a single pass.
     * Uses safe ELM327 timeouts while keeping fast turnaround on healthy adapters (reader exits on '>').
     */
    suspend fun initializeAdapter(
        targetProtocol: ObdProtocol = ObdProtocol.AUTO,
        customHeader: String? = null
    ): Result<ObdConnectionHealth> = withContext(Dispatchers.IO) {
        val steps = mutableListOf<ConnectionStepResult>()
        if (!transport.isConnected) {
            return@withContext Result.failure(IllegalStateException("Hardware transport not connected"))
        }

        steps.add(
            ConnectionStepResult(
                title = "Transport Link",
                status = StepStatus.PASSED,
                details = "Opened ${transport.transportType.name.replace('_', ' ')}"
            )
        )

        // 1. Handshake with adapter (try fast ATI first; fall back to ATZ if needed)
        val (adapterOk, usedReset) = handshakeAdapter()
        if (!adapterOk) {
            steps.add(
                ConnectionStepResult(
                    title = "ELM327 Handshake",
                    status = StepStatus.FAILED,
                    details = "No valid ELM327 reply to ATI/ATZ. Check adapter power."
                )
            )
            return@withContext Result.failure(
                IllegalStateException("Connected device is not responding as an ELM327 adapter")
            )
        }
        steps.add(
            ConnectionStepResult(
                title = "ELM327 Handshake",
                status = StepStatus.PASSED,
                details = "$detectedAdapterVersion (${lastCommandRttMs} ms)"
            )
        )

        // 2. Base formatting flags (non-fatal if a clone rejects one)
        applyBaseElmFlags()

        // 3. Battery voltage
        val voltage = readBatteryVoltage()
        val numV = voltage.replace("V", "", ignoreCase = true).trim().toFloatOrNull()
        steps.add(
            ConnectionStepResult(
                title = "Battery Voltage (Pin 16)",
                status = if (numV != null && numV >= 10.0f) StepStatus.PASSED else StepStatus.FAILED,
                details = if (numV != null && numV >= 10.0f) {
                    "$voltage (${if (numV >= 13.2f) "Charging" else "Ignition ON / Ready"})"
                } else {
                    "Reading: $voltage — check OBD port power"
                }
            )
        )

        // 4. Protocol lock & PID 0100 probe
        val tryOrder = if (targetProtocol == ObdProtocol.AUTO) {
            listOf(ObdProtocol.AUTO)
        } else {
            listOf(targetProtocol, ObdProtocol.AUTO)
        }

        var ecuLockResp = ""
        var ecuResponding = false
        for (protocol in tryOrder) {
            applyProtocol(protocol, customHeader)
            val probeTimeout = ecuProbeTimeoutMs(protocol)
            ecuLockResp = sendCommandRaw("0100", probeTimeout).getOrNull().orEmpty()
            if (isPositiveEcuResponse(ecuLockResp)) {
                ecuResponding = true
                break
            }
        }

        // If ATI skipped ATZ and ECU didn't reply, clear any stale adapter state with ATZ and retry once.
        if (!ecuResponding && !usedReset) {
            val zResp = sendCommandRaw("ATZ", 3_500L).getOrNull().orEmpty()
            if (zResp.isNotBlank() && !isErrorResponse(zResp)) {
                detectedAdapterVersion = zResp.lines().firstOrNull { it.isNotBlank() }?.trim() ?: detectedAdapterVersion
                delay(300)
                applyBaseElmFlags()
                applyProtocol(targetProtocol, customHeader)
                ecuLockResp = sendCommandRaw("0100", ecuProbeTimeoutMs(targetProtocol)).getOrNull().orEmpty()
                ecuResponding = isPositiveEcuResponse(ecuLockResp)
            }
        }

        val dpn = sendCommandRaw("ATDPN", 1_500L).getOrNull().orEmpty().replace("A", "").trim()
        val protoDesc = readProtocolDescription()
        detectedProtocolName = protoDesc
        isCanBus = dpn in setOf("6", "7", "8", "9") || protoDesc.contains("CAN", ignoreCase = true)

        steps.add(
            ConnectionStepResult(
                title = "OBD-II Protocol",
                status = if (ecuResponding) StepStatus.PASSED else StepStatus.FAILED,
                details = if (ecuResponding) protoDesc else "No ECU reply on $protoDesc (${ecuLockResp.ifBlank { "timeout" }})"
            )
        )

        if (!ecuResponding) {
            supportedPids = emptySet()
            supportsCountSuffix = false
            supportsMultiPid = false
            val partialHealth = ObdConnectionHealth(
                isSocketConnected = true,
                adapterVersion = detectedAdapterVersion,
                protocolName = protoDesc,
                batteryVoltage = voltage,
                isEcuResponding = false,
                roundTripTimeMs = lastCommandRttMs,
                pollModeLabel = "Standby",
                supportedPidCount = 0,
                diagnosticSteps = steps,
                lastError = "Adapter linked, waiting for ECU (${ecuLockResp.ifBlank { "turn ignition ON" }})"
            )
            return@withContext Result.success(partialHealth)
        }

        // 5. Tune adaptive timing conservatively (safe across genuine ELM327 and clones)
        if (isCanBus) {
            sendCommandRaw("ATAT1", 1_500L)
            sendCommandRaw("ATST19", 1_500L)
        } else {
            sendCommandRaw("ATAT1", 1_500L)
            sendCommandRaw("ATST32", 1_500L)
        }

        discoverCapabilities(ecuLockResp)

        steps.add(
            ConnectionStepResult(
                title = "ECU Lock & Poll Mode",
                status = StepStatus.PASSED,
                details = "${supportedPids.size} PIDs supported · Mode: $activePollModeLabel"
            )
        )

        Result.success(
            ObdConnectionHealth(
                isSocketConnected = true,
                adapterVersion = detectedAdapterVersion,
                protocolName = protoDesc,
                batteryVoltage = voltage,
                isEcuResponding = true,
                roundTripTimeMs = lastCommandRttMs,
                pollModeLabel = activePollModeLabel,
                supportedPidCount = supportedPids.size,
                diagnosticSteps = steps,
                lastError = null
            )
        )
    }

    private suspend fun applyBaseElmFlags() {
        for (at in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATCAF1", "ATAL", "ATAT1", "ATST32")) {
            sendCommandRaw(at, 1_500L)
        }
    }

    private suspend fun discoverCapabilities(pid0100Response: String) {
        val discovered = mutableSetOf<String>()
        discovered.addAll(parseSupportedPidsBitmask(pid0100Response, 0x00))
        if ("20" in discovered) {
            val r20 = sendCommandRaw("0120", 2_500L).getOrNull().orEmpty()
            if (isPositiveEcuResponse(r20)) discovered.addAll(parseSupportedPidsBitmask(r20, 0x20))
        }
        if ("40" in discovered) {
            val r40 = sendCommandRaw("0140", 2_500L).getOrNull().orEmpty()
            if (isPositiveEcuResponse(r40)) discovered.addAll(parseSupportedPidsBitmask(r40, 0x40))
        }
        supportedPids = discovered
        probeFastPollingCapabilities()
    }

    /**
     * Re-attempts PID 0100 after ignition turns ON and refreshes protocol + supported PIDs.
     * Returns true when the ECU responds positively.
     */
    suspend fun probeAndActivateEcu(): Boolean = withContext(Dispatchers.IO) {
        if (!transport.isConnected) return@withContext false
        val resp = sendCommandRaw("0100", ecuProbeTimeoutMs(currentProtocol)).getOrNull().orEmpty()
        if (!isPositiveEcuResponse(resp)) return@withContext false

        val dpn = sendCommandRaw("ATDPN", 1_500L).getOrNull().orEmpty().replace("A", "").trim()
        val protoDesc = readProtocolDescription()
        detectedProtocolName = protoDesc
        isCanBus = dpn in setOf("6", "7", "8", "9") || protoDesc.contains("CAN", ignoreCase = true)

        if (isCanBus) {
            sendCommandRaw("ATAT1", 1_500L)
            sendCommandRaw("ATST19", 1_500L)
        } else {
            sendCommandRaw("ATAT1", 1_500L)
            sendCommandRaw("ATST32", 1_500L)
        }
        discoverCapabilities(resp)
        true
    }

    private suspend fun handshakeAdapter(): Pair<Boolean, Boolean> {
        val ati = sendCommandRaw("ATI", 2_000L).getOrNull().orEmpty()
        if (ati.isNotBlank() && !isErrorResponse(ati) && ati != "?") {
            detectedAdapterVersion = ati.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "ELM327"
            return true to false
        }
        val atz = sendCommandRaw("ATZ", 3_500L).getOrNull().orEmpty()
        if (atz.isNotBlank() && !isErrorResponse(atz)) {
            detectedAdapterVersion = atz.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "ELM327"
            delay(300)
            return true to true
        }
        // Some BLE/USB adapters return empty on first command after wake; retry ATI once.
        val retry = sendCommandRaw("ATI", 2_000L).getOrNull().orEmpty()
        if (retry.isNotBlank() && !isErrorResponse(retry) && retry != "?") {
            detectedAdapterVersion = retry.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "ELM327"
            return true to false
        }
        return false to true
    }

    private suspend fun probeFastPollingCapabilities() {
        // Test ELM327 1-reply count suffix ("010C1") only when RPM is supported or mask unknown.
        if (supportedPids.isEmpty() || "0C" in supportedPids) {
            val suffixTest = sendCommandRaw("010C1", 2_000L).getOrNull().orEmpty()
            val suffixBytes = extractPidPayloadBytes(suffixTest, "01", "0C")
            supportsCountSuffix = !isErrorResponse(suffixTest) &&
                !suffixTest.contains("?") &&
                suffixBytes.size >= 2
        } else {
            supportsCountSuffix = false
        }

        // Test CAN multi-PID batching ("010C0D1" or "010C0D")
        if (isCanBus) {
            val probeCmd = if (supportsCountSuffix) "010C0D1" else "010C0D"
            val multiTest = sendCommandRaw(probeCmd, 2_500L).getOrNull().orEmpty()
            val parsed = parseMultiPidPayload(multiTest, listOf(StandardPids.RPM, StandardPids.SPEED))
            supportsMultiPid = parsed.containsKey(StandardPids.RPM.pid) && parsed.containsKey(StandardPids.SPEED.pid)
        } else {
            supportsMultiPid = false
        }
    }

    private suspend fun applyProtocol(protocol: ObdProtocol, customHeader: String?) {
        currentProtocol = protocol
        sendCommandRaw("ATAT1", 1_500L)
        sendCommandRaw("ATST32", 1_500L)

        for (initCmd in protocol.defaultInitCommands) {
            sendCommandRaw(initCmd, 2_500L)
        }

        if (protocol == ObdProtocol.ISO_9141_2 || protocol == ObdProtocol.ISO_14230_4_KWP_5BAUD) {
            sendCommandRaw("ATSI", 8_000L)
        }

        if (!customHeader.isNullOrBlank() && !customHeader.equals("AUTO", ignoreCase = true)) {
            sendCommandRaw("ATSH $customHeader", 2_000L)
        }
    }

    private fun ecuProbeTimeoutMs(protocol: ObdProtocol): Long = when (protocol) {
        ObdProtocol.AUTO -> 12_000L
        ObdProtocol.ISO_9141_2, ObdProtocol.ISO_14230_4_KWP_5BAUD -> 15_000L
        else -> 8_000L
    }

    fun buildSinglePidCommand(pidDef: PidDefinition, useCountSuffix: Boolean = supportsCountSuffix): String {
        val base = "${pidDef.mode}${pidDef.pid}"
        return if (useCountSuffix && pidDef.mode == "01") "${base}1" else base
    }

    fun buildMultiPidCommand(pids: List<PidDefinition>, useCountSuffix: Boolean = supportsCountSuffix): String {
        val body = pids.joinToString("") { it.pid }
        return if (useCountSuffix) "01${body}1" else "01$body"
    }

    /**
     * Parses a Mode 01 multi-PID response (e.g. "410C0FA00D3C1133044A") into per-PID payload bytes.
     * Supports both spaced ("41 0C 0F A0 0D 3C") and compact ("410C0FA00D3C") ELM327 outputs.
     */
    fun parseMultiPidPayload(cleaned: String, requestedPids: List<PidDefinition>): Map<String, List<Int>> {
        if (cleaned.isBlank() || isErrorResponse(cleaned) || cleaned.contains("?")) return emptyMap()
        val bytes = parseHexBytes(cleaned)
        if (bytes.size < 3) return emptyMap()

        val startIdx = bytes.indexOfFirst { it == 0x41 }
        if (startIdx < 0) return emptyMap()

        val pidLookup = requestedPids.associateBy { it.pid.toIntOrNull(16) }
        val result = mutableMapOf<String, List<Int>>()
        var i = startIdx + 1

        while (i < bytes.size) {
            val pidByte = bytes[i]
            val def = pidLookup[pidByte] ?: break
            val dataStart = i + 1
            val dataEnd = dataStart + def.responseBytes
            if (dataEnd > bytes.size) break
            result[def.pid] = bytes.subList(dataStart, dataEnd)
            i = dataEnd
        }

        return result
    }

    /**
     * Parses SAE J1979 PID support bitmasks (e.g. 0100 -> 41 00 BE 3E B8 11 -> PIDs 01..20).
     */
    fun parseSupportedPidsBitmask(cleaned: String, basePid: Int): Set<String> {
        val modePidHex = String.format(Locale.US, "%02X", basePid)
        val payload = extractPidPayloadBytes(cleaned, "01", modePidHex)
        if (payload.size < 4) return emptySet()

        val out = mutableSetOf<String>()
        for (byteIdx in 0 until 4) {
            val b = payload[byteIdx]
            for (bit in 0 until 8) {
                if ((b and (1 shl (7 - bit))) != 0) {
                    val pidNum = basePid + byteIdx * 8 + bit + 1
                    out.add(String.format(Locale.US, "%02X", pidNum))
                }
            }
        }
        return out
    }

    /**
     * Parses SAE J1979 Mode 03 (0x43), Mode 07 (0x47), or Mode 0A (0x4A) DTC responses.
     * Supports ISO 9141-2/KWP2000 (no count byte), CAN single-frame (count byte),
     * CAN multi-frame ("00A 0: 43 04 ... 1: ..."), echoed command prefixes, and BUS INIT: OK.
     */
    fun parseDtcCodes(
        cleaned: String,
        expectedResponseModeByte: Int,
        isCanHint: Boolean = isCanBus
    ): List<String> {
        if (cleaned.isBlank() || isErrorResponse(cleaned) || cleaned.contains("?")) return emptyList()
        val normalized = cleanResponse(cleaned).replace(FRAME_INDEX_REGEX, " ")
        val bytes = parseHexBytes(normalized)
        if (bytes.size < 2) return emptyList()

        val modeIdx = bytes.indexOf(expectedResponseModeByte)
        if (modeIdx < 0) return emptyList()

        var payload = bytes.drop(modeIdx + 1)
        if (payload.isEmpty()) return emptyList()

        // CAN always includes a 1-byte DTC count after 43/47/4A.
        // Non-CAN (ISO 9141-2 / KWP2000) omits the count byte unless reply is a single 00 byte or odd-length non-checksum frame.
        val hasCountByte = isCanHint || payload.size == 1 || (payload.size % 2 == 1 && payload.size != 7)
        if (hasCountByte) {
            val declaredCount = payload[0]
            payload = payload.drop(1)
            if (declaredCount == 0 && payload.all { it == 0 }) return emptyList()
        }

        val codes = linkedSetOf<String>()
        for (i in 0 until payload.size - 1 step 2) {
            val b1 = payload[i]
            val b2 = payload[i + 1]
            if (b1 == 0 && b2 == 0) continue

            val prefix = when ((b1 and 0xC0) shr 6) {
                0 -> "P"
                1 -> "C"
                2 -> "B"
                3 -> "U"
                else -> "P"
            }
            codes.add(String.format(Locale.US, "%s%02X%02X", prefix, (b1 and 0x3F), b2))
        }
        return codes.toList()
    }

    /** Returns true when a Mode 03/07/0A reply confirms the ECU answered (even if 0 DTCs / NO DATA). */
    fun isValidDtcReply(cleaned: String, expectedResponseModeByte: Int): Boolean {
        val norm = cleanResponse(cleaned)
        if (norm.isBlank()) return false
        if (norm.contains("NO DATA")) return true
        if (isErrorResponse(norm) || norm.contains("?")) return false
        val bytes = parseHexBytes(norm.replace(FRAME_INDEX_REGEX, " "))
        return bytes.contains(expectedResponseModeByte)
    }

    fun isPositiveEcuResponse(cleaned: String): Boolean {
        val norm = cleanResponse(cleaned)
        if (norm.isBlank() || isErrorResponse(norm) || norm == "?") return false
        if (norm.contains("41 00") || norm.contains("4100")) return true
        val bytes = parseHexBytes(norm)
        return bytes.size >= 2 && (bytes[0] == 0x41 || bytes[0] == 0x49)
    }

    suspend fun sendCommandRaw(command: String, timeoutMs: Long = 2_000L): Result<String> =
        busMutex.withLock {
            val t0 = System.nanoTime()
            val result = transport.sendCommand(command, timeoutMs)
            lastCommandRttMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(0L)
            result.map { cleanResponse(it) }
        }

    fun cleanResponse(raw: String): String {
        return raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(">", "")
            .replace(SEARCHING_REGEX, "")
            .replace("SEARCHING…", "", ignoreCase = true)
            .replace(BUS_INIT_OK_REGEX, "")
            .replace("STOPPED", "")
            .trim()
            .uppercase(Locale.US)
    }

    fun isErrorResponse(cleaned: String): Boolean {
        val withoutBusInitOk = cleaned.uppercase(Locale.US).replace(BUS_INIT_OK_REGEX, "")
        return withoutBusInitOk.contains("NO DATA") ||
            withoutBusInitOk.contains("UNABLE TO CONNECT") ||
            withoutBusInitOk.contains("BUS BUSY") ||
            withoutBusInitOk.contains("BUS ERROR") ||
            withoutBusInitOk.contains("BUS INIT") ||
            withoutBusInitOk.contains("CAN ERROR") ||
            withoutBusInitOk.contains("FB ERROR") ||
            (withoutBusInitOk.contains("ERROR") &&
                !withoutBusInitOk.contains("41") &&
                !withoutBusInitOk.contains("43") &&
                !withoutBusInitOk.contains("47") &&
                !withoutBusInitOk.contains("4A"))
    }

    fun parseHexBytes(cleaned: String): List<Int> {
        if (isErrorResponse(cleaned)) return emptyList()
        val tokens = cleaned.split(" ", "\t").filter { it.isNotBlank() }
        val bytes = mutableListOf<Int>()
        for (token in tokens) {
            if (token.length == 2) {
                token.toIntOrNull(16)?.let { bytes.add(it) }
            } else if (token.length > 2 && token.length % 2 == 0) {
                for (i in 0 until token.length step 2) {
                    token.substring(i, i + 2).toIntOrNull(16)?.let { bytes.add(it) }
                }
            }
        }
        return bytes
    }

    /** Strip mode/PID prefix (41 0C …) so equations use A,B,… like Torque. */
    fun extractPidPayloadBytes(cleaned: String, mode: String, pid: String): List<Int> {
        val norm = cleanResponse(cleaned)
        if (isErrorResponse(norm) || norm.contains("?")) return emptyList()
        val bytes = parseHexBytes(norm)
        if (bytes.isEmpty()) return emptyList()
        val modeByte = mode.toIntOrNull(16)?.plus(0x40) ?: return bytes
        val pidByte = pid.toIntOrNull(16) ?: return emptyList()
        for (i in 0 until bytes.size - 1) {
            if (bytes[i] == modeByte && bytes[i + 1] == pidByte) {
                return bytes.drop(i + 2)
            }
        }
        if (bytes.size >= 2 && bytes[0] == modeByte) {
            return bytes.drop(2)
        }
        return bytes
    }

    fun parseAdapterVoltageVolts(cleaned: String): Float? {
        val match = Regex("([0-9]+(?:\\.[0-9]+)?)").find(cleaned) ?: return null
        return match.groupValues[1].toFloatOrNull()
    }

    suspend fun readBatteryVoltage(): String {
        return try {
            val resp = sendCommandRaw("ATRV", 2_000L).getOrNull().orEmpty()
            val v = parseAdapterVoltageVolts(resp)
            when {
                v != null -> String.format(Locale.US, "%.1fV", v)
                else -> "Unknown"
            }
        } catch (_: Exception) {
            "Unknown"
        }
    }

    suspend fun readAdapterInfo(): String {
        return try {
            val resp = sendCommandRaw("ATI", 2_000L).getOrNull().orEmpty()
            if (resp.isNotBlank() && !isErrorResponse(resp) && resp != "?") resp else detectedAdapterVersion
        } catch (_: Exception) {
            detectedAdapterVersion
        }
    }

    suspend fun readProtocolDescription(): String {
        return try {
            val resp = sendCommandRaw("ATDP", 2_000L).getOrNull().orEmpty()
            if (resp.isNotBlank() && !isErrorResponse(resp) && resp != "?") resp else currentProtocol.description
        } catch (_: Exception) {
            currentProtocol.description
        }
    }

    suspend fun runDiagnosticCheck(): ObdConnectionHealth = withContext(Dispatchers.IO) {
        val steps = mutableListOf<ConnectionStepResult>()
        if (!transport.isConnected) {
            steps.add(
                ConnectionStepResult(
                    title = "Hardware Transport Link",
                    status = StepStatus.FAILED,
                    details = "No active connection to OBD-II adapter."
                )
            )
            return@withContext ObdConnectionHealth(
                isSocketConnected = false,
                adapterVersion = "Disconnected",
                pollModeLabel = "Offline",
                diagnosticSteps = steps,
                lastError = "Adapter not connected"
            )
        }

        steps.add(
            ConnectionStepResult(
                title = "Hardware Transport Link",
                status = StepStatus.PASSED,
                details = "Connected via ${transport.transportType.name.replace('_', ' ')}"
            )
        )

        val ati = sendCommandRaw("ATI", 2_500L).getOrNull().orEmpty()
        val rttMs = lastCommandRttMs
        val version = if (ati.isNotBlank() && !isErrorResponse(ati) && ati != "?") {
            ati.lines().firstOrNull { it.isNotBlank() } ?: detectedAdapterVersion
        } else {
            detectedAdapterVersion
        }
        detectedAdapterVersion = version
        steps.add(
            ConnectionStepResult(
                title = "ELM327 Adapter ID",
                status = if (ati.isNotBlank() && !isErrorResponse(ati) && ati != "?") StepStatus.PASSED else StepStatus.FAILED,
                details = if (ati.isNotBlank() && !isErrorResponse(ati) && ati != "?") {
                    "$version (Ping ${rttMs} ms)"
                } else {
                    "Adapter did not answer ATI."
                }
            )
        )

        val voltage = readBatteryVoltage()
        val numericV = voltage.replace("V", "", ignoreCase = true).trim().toFloatOrNull()
        steps.add(
            ConnectionStepResult(
                title = "Battery Voltage (Pin 16)",
                status = if (numericV != null && numericV > 10.0f) StepStatus.PASSED else StepStatus.FAILED,
                details = if (numericV != null && numericV > 10.0f) {
                    "$voltage (${if (numericV >= 13.2f) "Alternator Charging" else "Ignition ON / Engine OFF"})"
                } else {
                    "Reading: $voltage — check adapter seating and ignition."
                }
            )
        )

        val protoName = readProtocolDescription()
        detectedProtocolName = protoName
        val ecuTest = sendCommandRaw("0100", 12_000L).getOrNull().orEmpty()
        val isEcuOk = isPositiveEcuResponse(ecuTest)
        if (isEcuOk) {
            val dpn = sendCommandRaw("ATDPN", 1_500L).getOrNull().orEmpty().replace("A", "").trim()
            isCanBus = dpn in setOf("6", "7", "8", "9") || protoName.contains("CAN", ignoreCase = true)
            if (supportedPids.isEmpty()) {
                discoverCapabilities(ecuTest)
            }
        }

        steps.add(
            ConnectionStepResult(
                title = "ECU Protocol Lock",
                status = if (isEcuOk) StepStatus.PASSED else StepStatus.FAILED,
                details = if (isEcuOk) "$protoName · ${supportedPids.size} PIDs · $activePollModeLabel"
                else "No ECU response (${ecuTest.ifBlank { "timeout" }}). Turn ignition to ON/RUN."
            )
        )

        ObdConnectionHealth(
            isSocketConnected = true,
            adapterVersion = version,
            protocolName = protoName,
            batteryVoltage = voltage,
            isEcuResponding = isEcuOk,
            roundTripTimeMs = rttMs,
            pollModeLabel = if (isEcuOk) activePollModeLabel else "Standby",
            supportedPidCount = supportedPids.size,
            diagnosticSteps = steps,
            lastError = if (!isEcuOk) "ECU silent (${ecuTest.ifBlank { "timeout" }}) — turn ignition ON/RUN" else null
        )
    }
}
