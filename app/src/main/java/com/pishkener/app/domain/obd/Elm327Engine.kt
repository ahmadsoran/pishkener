package com.pishkener.app.domain.obd

import com.pishkener.app.core.hardware.ObdTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

class Elm327Engine(
    private val transport: ObdTransport
) {
    var detectedAdapterVersion: String = "Unknown"
        private set

    var currentProtocol: ObdProtocol = ObdProtocol.AUTO
        private set

    suspend fun initializeAdapter(
        targetProtocol: ObdProtocol = ObdProtocol.AUTO,
        customHeader: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            runElmBaseInit()

            val tryOrder = if (targetProtocol == ObdProtocol.AUTO) {
                listOf(ObdProtocol.AUTO)
            } else {
                listOf(targetProtocol, ObdProtocol.AUTO)
            }

            var lastError = "ECU did not respond to PID 0100"
            for (protocol in tryOrder) {
                applyProtocol(protocol, customHeader)
                val lockTest = sendCommandRaw("0100", ecuProbeTimeoutMs(protocol)).getOrNull().orEmpty()
                if (isPositiveEcuResponse(lockTest)) {
                    return@withContext Result.success(Unit)
                }
                lastError = lockTest.ifBlank { lastError }
            }
            Result.failure(IllegalStateException("ECU communication handshake failed: $lastError"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun runElmBaseInit() {
        val zResp = sendCommandRaw("ATZ", 3500).getOrNull().orEmpty()
        detectedAdapterVersion = zResp.lines().map { it.trim() }.firstOrNull { it.isNotBlank() }
            ?: detectedAdapterVersion.takeIf { it != "Unknown" } ?: "ELM327"
        delay(300)

        // Torque-style init; non-fatal if one line fails on clone adapters
        listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATCAF1", "ATAL", "ATAT1", "ATST32").forEach { at ->
            sendCommandRaw(at, 1500)
        }
    }

    private suspend fun applyProtocol(protocol: ObdProtocol, customHeader: String?) {
        currentProtocol = protocol
        if (protocol == ObdProtocol.AUTO || protocol == ObdProtocol.ISO_15765_4_CAN_11_500 ||
            protocol == ObdProtocol.ISO_15765_4_CAN_29_500 ||
            protocol == ObdProtocol.ISO_15765_4_CAN_11_250 ||
            protocol == ObdProtocol.ISO_15765_4_CAN_29_250
        ) {
            sendCommandRaw("ATAT2", 1500)
            sendCommandRaw("ATST19", 1500)
        } else {
            sendCommandRaw("ATAT1", 1500)
            sendCommandRaw("ATST32", 1500)
        }

        for (initCmd in protocol.defaultInitCommands) {
            sendCommandRaw(initCmd, 2500)
        }

        if (protocol == ObdProtocol.ISO_9141_2 || protocol == ObdProtocol.ISO_14230_4_KWP_5BAUD) {
            sendCommandRaw("ATSI", 8000)
        }

        if (!customHeader.isNullOrBlank() && !customHeader.equals("AUTO", ignoreCase = true)) {
            sendCommandRaw("ATSH $customHeader", 2000)
        }
    }

    private fun ecuProbeTimeoutMs(protocol: ObdProtocol): Long = when (protocol) {
        ObdProtocol.AUTO -> 12_000L
        ObdProtocol.ISO_9141_2, ObdProtocol.ISO_14230_4_KWP_5BAUD -> 15_000L
        else -> 8000L
    }

    fun isPositiveEcuResponse(cleaned: String): Boolean {
        if (cleaned.isBlank()) return false
        if (isErrorResponse(cleaned)) return false
        if (cleaned.contains("41 00") || cleaned.contains("4100")) return true
        val bytes = parseHexBytes(cleaned)
        return bytes.size >= 2 && (bytes[0] == 0x41 || bytes[0] == 0x49)
    }

    suspend fun sendCommandRaw(command: String, timeoutMs: Long = 2000): Result<String> {
        val result = transport.sendCommand(command, timeoutMs)
        return result.map { cleanResponse(it) }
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
                    val sub = token.substring(i, i + 2)
                    sub.toIntOrNull(16)?.let { bytes.add(it) }
                }
            }
        }
        return bytes
    }

    /** Strip mode/PID prefix (41 0C …) so equations use A,B,… like Torque. */
    fun extractPidPayloadBytes(cleaned: String, mode: String, pid: String): List<Int> {
        if (isErrorResponse(cleaned)) return emptyList()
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
        val raw = cleaned.replace("V", "", ignoreCase = true).trim()
        return raw.toFloatOrNull()
    }

    suspend fun readBatteryVoltage(): String {
        return try {
            val resp = sendCommandRaw("ATRV", 2000).getOrNull().orEmpty()
            when {
                resp.isBlank() -> "Unknown"
                isErrorResponse(resp) -> "Unknown"
                resp.contains("V") -> resp
                resp.toFloatOrNull() != null -> "$resp V"
                else -> "Unknown"
            }
        } catch (_: Exception) {
            "Unknown"
        }
    }

    suspend fun readAdapterInfo(): String {
        return try {
            val resp = sendCommandRaw("ATI", 2000).getOrNull().orEmpty()
            if (resp.isNotBlank() && !isErrorResponse(resp)) resp else detectedAdapterVersion
        } catch (_: Exception) {
            detectedAdapterVersion
        }
    }

    suspend fun readProtocolDescription(): String {
        return try {
            val resp = sendCommandRaw("ATDP", 2000).getOrNull().orEmpty()
            if (resp.isNotBlank() && !isErrorResponse(resp)) resp else currentProtocol.description
        } catch (_: Exception) {
            currentProtocol.description
        }
    }

    suspend fun runDiagnosticCheck(): com.pishkener.app.core.model.ObdConnectionHealth = withContext(Dispatchers.IO) {
        val steps = mutableListOf<com.pishkener.app.core.model.ConnectionStepResult>()
        var isEcuOk = false
        var voltage = "Unknown"
        var rttMs = 0L

        val socketOk = transport.isConnected
        if (!socketOk) {
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "Hardware Transport Link",
                    status = com.pishkener.app.core.model.StepStatus.FAILED,
                    details = "No physical or wireless connection to OBD-II adapter. Check Bluetooth pairing or cable."
                )
            )
            return@withContext com.pishkener.app.core.model.ObdConnectionHealth(
                isSocketConnected = false,
                adapterVersion = "Disconnected",
                diagnosticSteps = steps,
                lastError = "Physical/wireless link not established"
            )
        }
        steps.add(
            com.pishkener.app.core.model.ConnectionStepResult(
                title = "Hardware Transport Link",
                status = com.pishkener.app.core.model.StepStatus.PASSED,
                details = "Transport connected via ${transport.transportType.name}"
            )
        )

        // Do not ATZ during live session — it drops protocol lock (Torque uses ATI / ATWS for status)
        val t0 = System.currentTimeMillis()
        val ati = sendCommandRaw("ATI", 2500).getOrNull().orEmpty()
        rttMs = System.currentTimeMillis() - t0
        val version = if (ati.isNotBlank() && !isErrorResponse(ati)) {
            ati.lines().firstOrNull { it.isNotBlank() } ?: detectedAdapterVersion
        } else {
            detectedAdapterVersion
        }
        if (ati.isBlank() || isErrorResponse(ati)) {
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "ELM327 Adapter Identification",
                    status = com.pishkener.app.core.model.StepStatus.FAILED,
                    details = "Adapter did not answer ATI. Try disconnect/reconnect or power-cycle the OBD plug."
                )
            )
        } else {
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "ELM327 Adapter Identification",
                    status = com.pishkener.app.core.model.StepStatus.PASSED,
                    details = "Detected: $version (Ping: ${rttMs}ms)"
                )
            )
        }

        voltage = readBatteryVoltage()
        val numericV = voltage.replace("V", "", ignoreCase = true).trim().toFloatOrNull()
        if (numericV != null && numericV > 10.0f) {
            val stateDesc = if (numericV >= 13.2f) "Alternator Charging" else "Ignition ON / Engine OFF"
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "Vehicle Battery Voltage (OBD Pin 16)",
                    status = com.pishkener.app.core.model.StepStatus.PASSED,
                    details = "$voltage ($stateDesc)"
                )
            )
        } else {
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "Vehicle Battery Voltage (OBD Pin 16)",
                    status = com.pishkener.app.core.model.StepStatus.FAILED,
                    details = "Low or missing voltage: $voltage. Check adapter seating and ignition ON."
                )
            )
        }

        val protoName = readProtocolDescription()
        val ecuTest = sendCommandRaw("0100", 12_000).getOrNull().orEmpty()
        isEcuOk = isPositiveEcuResponse(ecuTest)

        steps.add(
            com.pishkener.app.core.model.ConnectionStepResult(
                title = "OBD-II Protocol Lock",
                status = if (isEcuOk) com.pishkener.app.core.model.StepStatus.PASSED else com.pishkener.app.core.model.StepStatus.FAILED,
                details = if (isEcuOk) {
                    "Active Protocol: $protoName"
                } else {
                    "Protocol reported as $protoName but ECU did not answer — try Automatic (ATSP0) with ignition ON."
                }
            )
        )

        if (isEcuOk) {
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "Vehicle ECU Communication",
                    status = com.pishkener.app.core.model.StepStatus.PASSED,
                    details = "ECU responded to PID 0100. Vehicle bus is active."
                )
            )
        } else {
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "Vehicle ECU Communication",
                    status = com.pishkener.app.core.model.StepStatus.FAILED,
                    details = "No reply from ECU (${ecuTest.ifBlank { "empty" }}). Turn ignition to ON/RUN."
                )
            )
        }

        com.pishkener.app.core.model.ObdConnectionHealth(
            isSocketConnected = socketOk,
            adapterVersion = version,
            protocolName = protoName,
            batteryVoltage = voltage,
            isEcuResponding = isEcuOk,
            roundTripTimeMs = rttMs,
            diagnosticSteps = steps,
            lastError = if (!isEcuOk) "ECU communication failed: verify ignition is ON" else null
        )
    }
}
