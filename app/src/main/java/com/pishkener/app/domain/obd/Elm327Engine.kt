package com.pishkener.app.domain.obd

import com.pishkener.app.core.hardware.ObdTransport
import kotlinx.coroutines.Dispatchers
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
            // 1. Reset ELM327
            val zResp = sendCommandRaw("ATZ").getOrThrow()
            detectedAdapterVersion = if (zResp.isNotBlank()) zResp.lines().first() else "ELM327"

            // 2. Torque Pro fast handshake (see car_commands/elm327_at_commands.csv)
            sendCommandRaw("ATE0").getOrThrow() // Echo Off
            sendCommandRaw("ATL0").getOrThrow() // Linefeeds Off
            sendCommandRaw("ATS0").getOrThrow() // Spaces Off
            sendCommandRaw("ATH0").getOrThrow() // Headers Off (standard Mode 01)
            sendCommandRaw("ATAT2").getOrThrow() // Adaptive Timing (Aggressive)
            sendCommandRaw("ATST19").getOrThrow() // Timeout ~100ms

            // 3. Set protocol
            currentProtocol = targetProtocol
            for (initCmd in targetProtocol.defaultInitCommands) {
                sendCommandRaw(initCmd).getOrThrow()
            }

            // 4. Custom Header if requested
            if (!customHeader.isNullOrBlank()) {
                sendCommandRaw("ATSH $customHeader").getOrThrow()
            }

            // 5. Verify connectivity with standard OBD 0100
            val lockTest = sendCommandRaw("0100", 3000).getOrNull() ?: ""
            if (lockTest.contains("UNABLE TO CONNECT", ignoreCase = true) ||
                lockTest.contains("CAN ERROR", ignoreCase = true) ||
                lockTest.contains("BUS INIT: ...ERROR", ignoreCase = true)
            ) {
                return@withContext Result.failure(IllegalStateException("ECU communication handshake failed: $lockTest"))
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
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
            .replace("SEARCHING...", "")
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
                cleaned.contains("ERROR")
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

    suspend fun readBatteryVoltage(): String {

        return try {
            val resp = sendCommandRaw("ATRV", 1000).getOrNull() ?: ""
            if (resp.contains("V")) resp else if (resp.isNotBlank()) "$resp V" else "Unknown"
        } catch (_: Exception) {
            "Unknown"
        }
    }

    suspend fun readAdapterInfo(): String {
        return try {
            val resp = sendCommandRaw("ATI", 1000).getOrNull() ?: ""
            if (resp.isNotBlank()) resp else detectedAdapterVersion
        } catch (_: Exception) {
            detectedAdapterVersion
        }
    }

    suspend fun readProtocolDescription(): String {
        return try {
            val resp = sendCommandRaw("ATDP", 1000).getOrNull() ?: ""
            if (resp.isNotBlank()) resp else currentProtocol.description
        } catch (_: Exception) {
            currentProtocol.description
        }
    }

    suspend fun runDiagnosticCheck(): com.pishkener.app.core.model.ObdConnectionHealth = withContext(Dispatchers.IO) {
        val steps = mutableListOf<com.pishkener.app.core.model.ConnectionStepResult>()
        var isEcuOk = false
        var voltage = "--.-V"
        var rttMs = 0L

        // Step 1: Transport Link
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

        // Step 2: Adapter ELM327 Identification
        val t0 = System.currentTimeMillis()
        val atz = sendCommandRaw("ATZ", 2000).getOrNull()
        rttMs = System.currentTimeMillis() - t0
        val version = if (!atz.isNullOrBlank()) atz.lines().first() else detectedAdapterVersion
        if (atz.isNullOrBlank()) {
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "ELM327 Adapter Identification",
                    status = com.pishkener.app.core.model.StepStatus.FAILED,
                    details = "Adapter failed to respond to ATZ reset. Adapter may be frozen or unpowered."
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

        // Step 3: Vehicle Battery Sense (Pin 16)
        voltage = readBatteryVoltage()
        val numericV = voltage.replace("V", "").trim().toFloatOrNull()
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
                    status = if (numericV != null && numericV > 0f) com.pishkener.app.core.model.StepStatus.FAILED else com.pishkener.app.core.model.StepStatus.FAILED,
                    details = "Low or missing voltage: $voltage. Check if adapter is plugged firmly into OBD-II port."
                )
            )
        }

        // Step 4: Protocol & ECU Handshake
        val protoName = readProtocolDescription()
        steps.add(
            com.pishkener.app.core.model.ConnectionStepResult(
                title = "OBD-II Protocol Lock",
                status = com.pishkener.app.core.model.StepStatus.PASSED,
                details = "Active Protocol: $protoName"
            )
        )

        // Step 5: Live ECU Communication (Mode 01 PID 00 / 0C)
        val ecuTest = sendCommandRaw("0100", 2500).getOrNull() ?: ""
        if (ecuTest.contains("41 00") || ecuTest.contains("4100") || parseHexBytes(ecuTest).isNotEmpty()) {
            isEcuOk = true
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "Vehicle ECU Communication",
                    status = com.pishkener.app.core.model.StepStatus.PASSED,
                    details = "ECU responded successfully to PID 0100 query. Vehicle bus is active."
                )
            )
        } else {
            steps.add(
                com.pishkener.app.core.model.ConnectionStepResult(
                    title = "Vehicle ECU Communication",
                    status = com.pishkener.app.core.model.StepStatus.FAILED,
                    details = "No reply from ECU ($ecuTest). Please ensure ignition switch is turned to ON/RUN."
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

