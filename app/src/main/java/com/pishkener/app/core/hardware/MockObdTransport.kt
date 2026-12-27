package com.pishkener.app.core.hardware

import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import com.pishkener.app.domain.pid.StandardPids
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Virtual ELM327 CAN simulator for bench testing and previewing live gauges without hardware.
 * Supports AT init, supported-PID bitmasks, 1-byte response count suffix (e.g. 010C1),
 * and multi-PID CAN frames (e.g. 010C0D11041).
 */
class MockObdTransport : ObdTransport {

    override val transportType: TransportType = TransportType.MOCK

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = _connectionState.value is ObdConnectionState.Connected

    private var simTimeSec = 0.0
    private var dtcsCleared = false

    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        _connectionState.value = ObdConnectionState.Connecting("Starting Demo Simulator...", targetLabel = "Demo ECU")
        delay(200)
        _connectionState.value = ObdConnectionState.Connected(
            transport = TransportType.MOCK,
            adapterName = "Demo Simulator (CAN)",
            protocolName = "ISO 15765-4 CAN (11 bit, 500 kbaud)",
            isEcuResponding = true
        )
        Result.success(Unit)
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        _connectionState.value = ObdConnectionState.Disconnected
    }

    override suspend fun sendCommand(rawCommand: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(IllegalStateException("Simulator not connected"))

        val cmd = rawCommand.trim().uppercase().replace(" ", "")
        simTimeSec += 0.06
        delay(12)

        val response = when {
            cmd == "ATZ" -> "ELM327 v2.2"
            cmd == "ATI" -> "ELM327 v2.2 Demo"
            cmd == "ATRV" -> String.format("%.1fV", 13.9 + 0.15 * sin(simTimeSec * 0.4))
            cmd == "ATDP" -> "ISO 15765-4 (CAN 11/500)"
            cmd == "ATDPN" -> "A6"
            cmd.startsWith("AT") -> "OK"

            cmd == "0100" || cmd == "01001" -> "4100BE3EB811"
            cmd == "0120" || cmd == "01201" -> "41208005B011"
            cmd == "0140" || cmd == "01401" -> "414040000000"

            cmd == "03" -> if (dtcsCleared) "4300" else "43010171"
            cmd == "07" -> if (dtcsCleared) "4700" else "47010420"
            cmd == "0A" -> "4A00"
            cmd == "04" -> {
                dtcsCleared = true
                "44"
            }
            cmd.startsWith("0202") -> if (dtcsCleared) "4202000000" else "4202000171"
            cmd.startsWith("0902") -> "490201314847434D383236333341303034333532"

            cmd.startsWith("01") -> handleMode01(cmd)
            else -> "NO DATA"
        }

        Result.success(response)
    }

    private fun handleMode01(cmd: String): String {
        var body = cmd.removePrefix("01")
        // Strip optional ELM327 trailing response-frame count digit (odd length like "0C1" or "0C0D11041")
        if (body.length % 2 == 1 && body.last().isDigit()) {
            body = body.dropLast(1)
        }
        if (body.length < 2 || body.length % 2 != 0) return "?"

        val pids = body.chunked(2)
        val out = StringBuilder("41")
        for (pid in pids) {
            val encoded = encodePid(pid) ?: return "NO DATA"
            out.append(pid).append(encoded)
        }
        return out.toString()
    }

    private fun encodePid(pid: String): String? {
        val wave = (sin(simTimeSec * 0.55) + 1.0) / 2.0
        val micro = sin(simTimeSec * 2.1)
        return when (pid) {
            StandardPids.RPM.pid -> {
                val rpm = (900.0 + wave * 3600.0 + micro * 120.0).coerceIn(650.0, 6800.0)
                val raw = (rpm * 4.0).roundToInt()
                String.format("%04X", raw)
            }
            StandardPids.SPEED.pid -> {
                val kph = (wave * 112.0 + abs(micro) * 6.0).roundToInt().coerceIn(0, 220)
                String.format("%02X", kph)
            }
            StandardPids.THROTTLE_POS.pid -> {
                val tps = (12.0 + wave * 58.0 + micro * 4.0).coerceIn(0.0, 100.0)
                String.format("%02X", (tps * 255.0 / 100.0).roundToInt())
            }
            StandardPids.ENGINE_LOAD.pid -> {
                val load = (22.0 + wave * 56.0 + micro * 3.0).coerceIn(0.0, 100.0)
                String.format("%02X", (load * 255.0 / 100.0).roundToInt())
            }
            StandardPids.COOLANT_TEMP.pid -> {
                val tempC = (89.0 + sin(simTimeSec * 0.1) * 4.0).roundToInt()
                String.format("%02X", (tempC + 40).coerceIn(0, 255))
            }
            StandardPids.INTAKE_TEMP.pid -> {
                val tempC = (28.0 + wave * 10.0).roundToInt()
                String.format("%02X", (tempC + 40).coerceIn(0, 255))
            }
            StandardPids.MAP.pid -> {
                val kpa = (36.0 + wave * 64.0).roundToInt().coerceIn(20, 250)
                String.format("%02X", kpa)
            }
            StandardPids.MAF.pid -> {
                val gps = (4.5 + wave * 42.0 + micro * 1.5).coerceIn(1.0, 200.0)
                String.format("%04X", (gps * 100.0).roundToInt())
            }
            StandardPids.TIMING_ADVANCE.pid -> {
                val deg = (11.0 + wave * 20.0).coerceIn(-10.0, 45.0)
                String.format("%02X", ((deg + 64.0) * 2.0).roundToInt())
            }
            StandardPids.STFT_B1.pid -> {
                val pct = (2.0 + sin(simTimeSec * 1.4) * 5.5).coerceIn(-25.0, 25.0)
                String.format("%02X", ((pct * 128.0 / 100.0) + 128.0).roundToInt().coerceIn(0, 255))
            }
            StandardPids.LTFT_B1.pid -> {
                val pct = 6.2
                String.format("%02X", ((pct * 128.0 / 100.0) + 128.0).roundToInt().coerceIn(0, 255))
            }
            StandardPids.O2_VOLT_FRONT.pid -> {
                val v = (0.45 + sin(simTimeSec * 3.1) * 0.36).coerceIn(0.05, 0.95)
                String.format("%02XFF", (v / 0.005).roundToInt().coerceIn(0, 255))
            }
            StandardPids.O2_VOLT_REAR.pid -> {
                val v = (0.66 + sin(simTimeSec * 0.3) * 0.06).coerceIn(0.1, 0.9)
                String.format("%02XFF", (v / 0.005).roundToInt().coerceIn(0, 255))
            }
            StandardPids.BATTERY_VOLTAGE.pid -> {
                val mv = (13900.0 + sin(simTimeSec * 0.4) * 180.0).roundToInt()
                String.format("%04X", mv)
            }
            StandardPids.FUEL_LEVEL.pid -> String.format("%02X", (0.68 * 255.0).roundToInt())
            StandardPids.BAROMETRIC_PRESSURE.pid -> "65" // 101 kPa
            else -> null
        }
    }

    override suspend fun sendRaw(data: ByteArray): Result<Unit> = Result.success(Unit)
    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> = Result.success(0)
}
