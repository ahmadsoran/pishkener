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

    /**
     * Initializes adapter + protocol lock and populates [ObdConnectionHealth] in a single pass
     * (no duplicate ATI/ATRV/ATDP/0100 round-trips after handshake).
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

        // 1. Handshake with adapter (try fast ATI before slow ATZ reset)
        val adapterOk = handshakeAdapter()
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

        // 2. Base speed/formatting flags (non-fatal if a clone rejects one)
        for (at in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATCAF1", "ATAL")) {
            sendCommandRaw(at, 650L)
        }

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

        val dpn = sendCommandRaw("ATDPN", 700L).getOrNull().orEmpty().replace("A", "").trim()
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
                lastError = "Adapter linked, waiting for ECU (turn ignition ON)"
            )
            return@withContext Result.success(partialHealth)
        }

        // 5. Tune adaptive timing & probe supported PIDs + CAN fast features
        if (isCanBus) {
            sendCommandRaw("ATAT2", 500L)
            sendCommandRaw("ATST14", 500L)
        } else {
            sendCommandRaw("ATAT1", 500L)
            sendCommandRaw("ATST28", 500L)
        }

        val discovered = mutableSetOf<String>()
        discovered.addAll(parseSupportedPidsBitmask(ecuLockResp, 0x00))
        if ("20" in discovered) {
            val r20 = sendCommandRaw("0120", 900L).getOrNull().orEmpty()
            if (isPositiveEcuResponse(r20)) discovered.addAll(parseSupportedPidsBitmask(r20, 0x20))
        }
        if ("40" in discovered) {
            val r40 = sendCommandRaw("0140", 900L).getOrNull().orEmpty()
            if (isPositiveEcuResponse(r40)) discovered.addAll(parseSupportedPidsBitmask(r40, 0x40))
        }
        supportedPids = discovered

        probeFastPollingCapabilities()

        steps.add(
            ConnectionStepResult(
                title = "ECU Lock & Fast Poll",
                status = StepStatus.PASSED,
                details = "${discovered.size} PIDs supported · Mode: $activePollModeLabel"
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
                supportedPidCount = discovered.size,
                diagnosticSteps = steps,
                lastError = null
            )
        )
    }

    private suspend fun handshakeAdapter(): Boolean {
        val ati = sendCommandRaw("ATI", 1_000L).getOrNull().orEmpty()
        if (ati.isNotBlank() && !isErrorResponse(ati) && ati != "?") {
            detectedAdapterVersion = ati.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "ELM327"
            return true
        }
        val atz = sendCommandRaw("ATZ", 2_500L).getOrNull().orEmpty()
        if (atz.isNotBlank() && !isErrorResponse(atz)) {
            detectedAdapterVersion = atz.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "ELM327"
            delay(180)
            return true
        }
        // Some cheap BLE/USB adapters return empty on first command after wake; retry ATI once.
        val retry = sendCommandRaw("ATI", 1_200L).getOrNull().orEmpty()
        if (retry.isNotBlank() && !isErrorResponse(retry) && retry != "?") {
            detectedAdapterVersion = retry.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "ELM327"
            return true
        }
        return false
    }

    private suspend fun probeFastPollingCapabilities() {
        // Test ELM327 1-reply count suffix ("010C1")
        val suffixTest = sendCommandRaw("010C1", 650L).getOrNull().orEmpty()
        supportsCountSuffix = !isErrorResponse(suffixTest) &&
            !suffixTest.contains("?") &&
            extractPidPayloadBytes(suffixTest, "01", "0C").size >= 2

        // Test CAN multi-PID batching ("010C0D1" or "010C0D")
        if (isCanBus) {
            val probeCmd = if (supportsCountSuffix) "010C0D1" else "010C0D"
            val multiTest = sendCommandRaw(probeCmd, 800L).getOrNull().orEmpty()
            val parsed = parseMultiPidPayload(multiTest, listOf(StandardPids.RPM, StandardPids.SPEED))
            supportsMultiPid = parsed.containsKey(StandardPids.RPM.pid) && parsed.containsKey(StandardPids.SPEED.pid)
        } else {
            supportsMultiPid = false
        }
    }

    private suspend fun applyProtocol(protocol: ObdProtocol, customHeader: String?) {
        currentProtocol = protocol
        if (protocol == ObdProtocol.AUTO || protocol.name.contains("CAN")) {
            sendCommandRaw("ATAT2", 600L)
            sendCommandRaw("ATST19", 600L)
        } else {
            sendCommandRaw("ATAT1", 600L)
            sendCommandRaw("ATST32", 600L)
        }

        for (initCmd in protocol.defaultInitCommands) {
            sendCommandRaw(initCmd, 1_200L)
        }

        if (protocol == ObdProtocol.ISO_9141_2 || protocol == ObdProtocol.ISO_14230_4_KWP_5BAUD) {
            sendCommandRaw("ATSI", 5_500L)
        }

        if (!customHeader.isNullOrBlank() && !customHeader.equals("AUTO", ignoreCase = true)) {
            sendCommandRaw("ATSH $customHeader", 800L)
        }
    }

    private fun ecuProbeTimeoutMs(protocol: ObdProtocol): Long = when (protocol) {
        ObdProtocol.AUTO -> 5_000L
        ObdProtocol.ISO_9141_2, ObdProtocol.ISO_14230_4_KWP_5BAUD -> 7_000L
        else -> 3_500L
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

    fun isPositiveEcuResponse(cleaned: String): Boolean {
        if (cleaned.isBlank() || isErrorResponse(cleaned) || cleaned == "?") return false
        if (cleaned.contains("41 00") || cleaned.contains("4100")) return true
        val bytes = parseHexBytes(cleaned)
        return bytes.size >= 2 && (bytes[0] == 0x41 || bytes[0] == 0x49)
    }

    suspend fun sendCommandRaw(command: String, timeoutMs: Long = 1_500L): Result<String> =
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
            .replace("SEARCHING...", "", ignoreCase = true)
            .replace("SEARCHING…", "", ignoreCase = true)
            .replace("STOPPED", "")
            .trim()
            .uppercase(Locale.US)
    }

    fun isErrorResponse(cleaned: String): Boolean {
        return cleaned.contains("NO DATA") ||
            cleaned.contains("UNABLE TO CONNECT") ||
            cleaned.contains("BUS BUSY") ||
            cleaned.contains("BUS INIT") ||
            cleaned.contains("CAN ERROR") ||
            cleaned.contains("FB ERROR") ||
            (cleaned.contains("ERROR") && !cleaned.contains("41"))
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
        if (isErrorResponse(cleaned) || cleaned.contains("?")) return emptyList()
        val bytes = parseHexBytes(cleaned)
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
            val resp = sendCommandRaw("ATRV", 900L).getOrNull().orEmpty()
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
            val resp = sendCommandRaw("ATI", 1_000L).getOrNull().orEmpty()
            if (resp.isNotBlank() && !isErrorResponse(resp) && resp != "?") resp else detectedAdapterVersion
        } catch (_: Exception) {
            detectedAdapterVersion
        }
    }

    suspend fun readProtocolDescription(): String {
        return try {
            val resp = sendCommandRaw("ATDP", 900L).getOrNull().orEmpty()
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

        val ati = sendCommandRaw("ATI", 1_200L).getOrNull().orEmpty()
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
        val ecuTest = sendCommandRaw("0100", 3_500L).getOrNull().orEmpty()
        val isEcuOk = isPositiveEcuResponse(ecuTest)
        if (isEcuOk && supportedPids.isEmpty()) {
            val discovered = parseSupportedPidsBitmask(ecuTest, 0x00).toMutableSet()
            if ("20" in discovered) {
                sendCommandRaw("0120", 900L).getOrNull()?.let { discovered.addAll(parseSupportedPidsBitmask(it, 0x20)) }
            }
            supportedPids = discovered
            probeFastPollingCapabilities()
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
            lastError = if (!isEcuOk) "ECU silent — turn ignition ON/RUN" else null
        )
    }
}
