package com.pishkener.app.core.hardware

import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.sin

class MockObdTransport : ObdTransport {

    override val transportType: TransportType = TransportType.MOCK

    private val _connectionState = MutableStateFlow<ObdConnectionState>(ObdConnectionState.Disconnected)
    override val connectionState: StateFlow<ObdConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = _connectionState.value is ObdConnectionState.Connected

    // Dynamic vehicle state simulation
    private var simTimeSec = 0.0
    var simulatedScenario: SimulationScenario = SimulationScenario.IDLE_BASELINE
    var dtcsCleared = false

    enum class SimulationScenario {
        IDLE_BASELINE,
        ELECTRICAL_LOAD,
        CITY_DRIVE,
        HIGHWAY_CRUISE,
        WOT_PULL,
        DFCO_COAST,
        HOT_IDLE
    }

    override suspend fun connect(targetAddressOrParam: String): Result<Unit> = withContext(Dispatchers.IO) {
        _connectionState.value = ObdConnectionState.Connecting("Initializing ELM327 Simulator...")
        delay(300)
        _connectionState.value = ObdConnectionState.Connecting("Handshake ISO 9141-2 K-Line Pin 7...")
        delay(400)
        _connectionState.value = ObdConnectionState.Connected(
            transport = TransportType.MOCK,
            adapterName = "Galant 2000 ES Virtual ECU",
            protocolName = "ISO 9141-2 (MUT-II Enabled)"
        )
        Result.success(Unit)
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        _connectionState.value = ObdConnectionState.Disconnected
    }

    override suspend fun sendCommand(rawCommand: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(IllegalStateException("Simulator not connected"))

        val cmd = rawCommand.trim().uppercase().replace(" ", "")
        simTimeSec += 0.1

        // Realistic ECU processing delay (20ms)
        delay(20)

        val response = when {
            // ELM327 AT Commands
            cmd == "ATZ" -> "ELM327 v1.5"
            cmd == "ATE0" || cmd == "ATL0" || cmd == "ATS0" || cmd == "ATH0" || cmd == "ATH1" ||
                    cmd == "ATAT2" || cmd == "ATST19" || cmd == "ATSP3" || cmd == "ATIB10" ||
                    cmd == "ATSI" || cmd == "ATSP0" -> "OK"
            cmd.startsWith("ATSH") -> "OK"
            cmd == "ATRV" -> "13.8V"
            cmd == "ATI" -> "ELM327 v1.5 Pishkener"
            cmd == "ATDP" -> "ISO 9141-2"

            // Mode 01: Standard OBD-II Live Telemetry
            cmd == "0100" -> "41 00 BE 3E B8 11" // PIDs 01-20 supported
            cmd == "0120" -> "41 20 80 04 00 01" // PIDs 21-40 supported

            cmd == "010C" -> generateRpmResponse() // Engine RPM
            cmd == "010D" -> generateSpeedResponse() // Vehicle Speed
            cmd == "0105" -> "41 05 80" // Engine Coolant Temp (80h = 128 - 40 = 88°C)
            cmd == "0111" -> generateThrottleResponse() // Throttle Position
            cmd == "0104" -> generateLoadResponse() // Calculated Engine Load
            cmd == "0110" -> generateMafResponse() // Mass Air Flow g/s
            cmd == "010B" -> generateMapResponse() // Intake Manifold Pressure kPa
            cmd == "010E" -> "41 0E 68" // Timing advance (104/2 - 64 = -12 + ... = 12° BTDC)
            cmd == "0106" -> generateStftResponse() // STFT Bank 1
            cmd == "0107" -> "41 07 98" // LTFT Bank 1 (+18.7% lean drift)
            cmd == "0114" -> generateO2FrontResponse() // O2 Bank 1 Sensor 1
            cmd == "0115" -> "41 15 88" // O2 Bank 1 Sensor 2 (steady 0.68V)
            cmd == "0103" -> "41 03 02 00" // Fuel System Status: Closed Loop
            cmd == "010F" -> "41 0F 46" // Intake Air Temp: 30°C
            cmd == "012F" -> "41 2F B0" // Fuel Level: 69%
            cmd == "0133" -> "41 33 64" // Barometric Pressure: 100 kPa
            cmd == "0142" -> "41 42 35 E8" // Control Module Voltage: 13.8V

            // Mode 02: Freeze Frame
            cmd.startsWith("0202") -> {
                if (dtcsCleared) "42 02 00 00 00"
                else "42 02 00 01 71" // Triggered by P0171
            }

            // Mode 03: Confirmed Diagnostic Trouble Codes
            cmd == "03" -> {
                if (dtcsCleared) "43 00"
                else "43 01 71" // P0171 (System Too Lean Bank 1)
            }

            // Mode 07: Pending DTCs
            cmd == "07" -> {
                if (dtcsCleared) "47 00"
                else "47 04 20" // P0420 (Catalyst Efficiency Below Threshold)
            }

            // Mode 0A: Permanent DTCs
            cmd == "0A" -> "4A 00"

            // Mode 04: Clear Fault Codes
            cmd == "04" -> {
                dtcsCleared = true
                "44"
            }

            // Mode 06: On-Board Component Monitoring Test Results
            cmd == "0600" -> "46 01 01 00 20"
            cmd.startsWith("06") -> "46 01 01 80 00 00 00"

            // Mode 09: Vehicle Info (VIN)
            cmd == "0902" -> "49 02 01 34 41 33 41 41 34 36 47 31 59 45 31 32 33 34 35 36" // VIN: 4A3AA46G1YE123456

            // Mitsubishi Galant 2000 ES Custom MUT-II PIDs (A0xx or 21xx)
            cmd == "A01A" || cmd == "211A" -> generateKnockSumResponse() // MUT 1A: Knock Sum
            cmd == "A00D" || cmd == "210D" -> generateKarmanMafResponse() // MUT 0D: Karman Airflow Hz
            cmd == "A01C" || cmd == "211C" -> "61 1C EA" // MUT 1C: Octane Rating (234/255 = 92%)
            cmd == "A029" || cmd == "2129" -> generateIpwResponse() // MUT 29: Injector Pulse Width
            cmd == "A060" || cmd == "2160" -> "61 60 80" // MUT 60: ATF Temp (128 - 40 = 88°C)
            cmd == "A008" || cmd == "2108" -> generateIscStepsResponse() // MUT 08: ISC Stepper Steps
            cmd == "A000" || cmd == "2100" -> generateRpmResponse() // MUT 00: Engine RPM
            cmd == "A002" || cmd == "2102" -> generateThrottleResponse() // MUT 02: TPS
            cmd == "A004" || cmd == "2104" -> "61 04 49" // MUT 04: Timing Advance (73 - 61 = 12°)
            cmd == "A006" || cmd == "2106" -> "61 06 80" // MUT 06: Coolant (88°C)
            cmd == "A007" || cmd == "2107" -> "61 07 CC" // MUT 07: Barometric Pressure (204 * 0.49 = 100 kPa)
            cmd == "A00B" || cmd == "210B" -> "61 0B BE" // MUT 0B: Battery Voltage (190 * 0.073 = 13.87V)
            cmd == "A00C" || cmd == "210C" -> generateSpeedResponse() // MUT 0C: Vehicle Speed
            cmd == "A014" || cmd == "2114" -> "61 14 46" // MUT 14: Intake Air Temp (30°C)
            cmd == "A026" || cmd == "2126" -> "61 26 28" // MUT 26: Raw Knock Voltage (40 * 0.0195 = 0.78V)
            cmd == "A02A" || cmd == "212A" -> generateLoadResponse() // MUT 2A: Engine Load
            cmd == "A032" || cmd == "2132" -> generateO2FrontResponse() // MUT 32: Front O2
            cmd == "A034" || cmd == "2134" -> "61 34 22" // MUT 34: Rear O2 (0.66V)
            cmd == "A038" || cmd == "2138" -> generateStftResponse() // MUT 38: STFT
            cmd == "A03C" || cmd == "213C" -> "61 3C 90" // MUT 3C: LTFT Low
            cmd == "A03D" || cmd == "213D" -> "61 3D 88" // MUT 3D: LTFT Mid
            cmd == "A03E" || cmd == "213E" -> "61 3E 84" // MUT 3E: LTFT Hi
            cmd == "A062" || cmd == "2162" -> generateTurbineRpmResponse() // MUT 62: Turbine RPM
            cmd == "A064" || cmd == "2164" -> generateGearResponse() // MUT 64: Active AT Gear
            cmd == "A065" || cmd == "2165" -> generateLockupResponse() // MUT 65: Torque Converter Lockup

            else -> "NO DATA"
        }

        Result.success(response)
    }

    override suspend fun sendRaw(data: ByteArray): Result<Unit> = Result.success(Unit)
    override suspend fun readRaw(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Long): Result<Int> = Result.success(0)

    // Generator helpers for realistic sensor waveforms
    private fun generateRpmResponse(): String {
        val rpm = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE -> 720.0 + sin(simTimeSec * 2.0) * 25.0
            SimulationScenario.ELECTRICAL_LOAD -> 690.0 + sin(simTimeSec * 1.5) * 20.0
            SimulationScenario.CITY_DRIVE -> 1800.0 + sin(simTimeSec * 0.8) * 600.0
            SimulationScenario.HIGHWAY_CRUISE -> 2150.0 + sin(simTimeSec * 0.3) * 50.0
            SimulationScenario.WOT_PULL -> 4800.0 + sin(simTimeSec * 0.5) * 400.0
            SimulationScenario.DFCO_COAST -> 1600.0 - (simTimeSec % 10) * 40.0
            SimulationScenario.HOT_IDLE -> 750.0 + sin(simTimeSec * 1.0) * 15.0
        }
        val encoded = (rpm * 4.0).toInt().coerceIn(0, 65535)
        val a = (encoded shr 8) and 0xFF
        val b = encoded and 0xFF
        return String.format("41 0C %02X %02X", a, b)
    }

    private fun generateSpeedResponse(): String {
        val speed = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE, SimulationScenario.ELECTRICAL_LOAD, SimulationScenario.HOT_IDLE -> 0.0
            SimulationScenario.CITY_DRIVE -> 38.0 + sin(simTimeSec * 0.5) * 15.0
            SimulationScenario.HIGHWAY_CRUISE -> 88.0 + sin(simTimeSec * 0.2) * 3.0 // 55 mph steady
            SimulationScenario.WOT_PULL -> 95.0 + sin(simTimeSec * 0.4) * 15.0
            SimulationScenario.DFCO_COAST -> (70.0 - (simTimeSec % 15) * 3.0).coerceAtLeast(25.0)
        }
        val raw = speed.toInt().coerceIn(0, 255)
        return String.format("41 0D %02X", raw)
    }

    private fun generateThrottleResponse(): String {
        val tps = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE, SimulationScenario.HOT_IDLE -> 13.5
            SimulationScenario.ELECTRICAL_LOAD -> 14.2
            SimulationScenario.CITY_DRIVE -> 28.0 + sin(simTimeSec * 0.7) * 12.0
            SimulationScenario.HIGHWAY_CRUISE -> 24.0
            SimulationScenario.WOT_PULL -> 92.0
            SimulationScenario.DFCO_COAST -> 0.0
        }
        val raw = (tps * 255.0 / 100.0).toInt().coerceIn(0, 255)
        return String.format("41 11 %02X", raw)
    }

    private fun generateLoadResponse(): String {
        val loadPct = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE, SimulationScenario.HOT_IDLE -> 22.0
            SimulationScenario.ELECTRICAL_LOAD -> 34.0
            SimulationScenario.CITY_DRIVE -> 45.0
            SimulationScenario.HIGHWAY_CRUISE -> 38.0
            SimulationScenario.WOT_PULL -> 88.0
            SimulationScenario.DFCO_COAST -> 11.0
        }
        val raw = (loadPct * 255.0 / 100.0).toInt().coerceIn(0, 255)
        return String.format("41 04 %02X", raw)
    }

    private fun generateMafResponse(): String {
        val mafGps = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE -> 3.2
            SimulationScenario.ELECTRICAL_LOAD -> 4.5
            SimulationScenario.CITY_DRIVE -> 18.0
            SimulationScenario.HIGHWAY_CRUISE -> 24.5
            SimulationScenario.WOT_PULL -> 82.0
            SimulationScenario.DFCO_COAST -> 2.1
            SimulationScenario.HOT_IDLE -> 3.4
        }
        val raw = (mafGps * 100.0).toInt().coerceIn(0, 65535)
        val a = (raw shr 8) and 0xFF
        val b = raw and 0xFF
        return String.format("41 10 %02X %02X", a, b)
    }

    private fun generateMapResponse(): String {
        val mapKpa = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE -> 32.0
            SimulationScenario.ELECTRICAL_LOAD -> 42.0
            SimulationScenario.CITY_DRIVE -> 55.0
            SimulationScenario.HIGHWAY_CRUISE -> 48.0
            SimulationScenario.WOT_PULL -> 98.0
            SimulationScenario.DFCO_COAST -> 19.0 // High vacuum during DFCO
            SimulationScenario.HOT_IDLE -> 33.0
        }
        return String.format("41 0B %02X", mapKpa.toInt().coerceIn(0, 255))
    }

    private fun generateStftResponse(): String {
        val stftPct = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE -> 18.5 // High positive fuel trim indicating idle vacuum leak
            SimulationScenario.ELECTRICAL_LOAD -> 16.0
            SimulationScenario.CITY_DRIVE -> 11.0
            SimulationScenario.HIGHWAY_CRUISE -> 6.2 // Normalizes at higher airflow!
            SimulationScenario.WOT_PULL -> 0.0 // Open loop
            SimulationScenario.DFCO_COAST -> 0.0
            SimulationScenario.HOT_IDLE -> 19.2
        }
        val raw = ((stftPct + 100.0) * 128.0 / 100.0).toInt().coerceIn(0, 255)
        return String.format("41 06 %02X", raw)
    }

    private fun generateO2FrontResponse(): String {
        val v = if (simulatedScenario == SimulationScenario.DFCO_COAST) {
            0.04 // Full lean during decel fuel cut
        } else if (simulatedScenario == SimulationScenario.WOT_PULL) {
            0.88 // Full rich during power enrichment
        } else {
            0.5 + sin(simTimeSec * 4.0) * 0.38 // Oscillating 0.12V to 0.88V
        }
        val raw = (v / 0.005).toInt().coerceIn(0, 255)
        return String.format("41 14 %02X FF", raw)
    }

    private fun generateKnockSumResponse(): String {
        val count = when (simulatedScenario) {
            SimulationScenario.WOT_PULL -> 4 // Spikes on hard acceleration
            SimulationScenario.HOT_IDLE -> 1
            else -> 0
        }
        return String.format("61 1A %02X", count)
    }

    private fun generateKarmanMafResponse(): String {
        val hz = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE -> 37.5
            SimulationScenario.ELECTRICAL_LOAD -> 48.0
            SimulationScenario.CITY_DRIVE -> 320.0
            SimulationScenario.HIGHWAY_CRUISE -> 550.0
            SimulationScenario.WOT_PULL -> 1480.0
            SimulationScenario.DFCO_COAST -> 25.0
            SimulationScenario.HOT_IDLE -> 36.0
        }
        val raw = (hz / 6.25).toInt().coerceIn(0, 65535)
        val a = (raw shr 8) and 0xFF
        val b = raw and 0xFF
        return String.format("61 0D %02X %02X", a, b)
    }

    private fun generateIpwResponse(): String {
        val ms = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE -> 2.4
            SimulationScenario.ELECTRICAL_LOAD -> 2.9
            SimulationScenario.CITY_DRIVE -> 5.8
            SimulationScenario.HIGHWAY_CRUISE -> 4.8
            SimulationScenario.WOT_PULL -> 16.5
            SimulationScenario.DFCO_COAST -> 0.0 // Zero IPW during decel cut!
            SimulationScenario.HOT_IDLE -> 2.5
        }
        val raw = (ms / 0.001).toInt().coerceIn(0, 65535)
        val a = (raw shr 8) and 0xFF
        val b = raw and 0xFF
        return String.format("61 29 %02X %02X", a, b)
    }

    private fun generateIscStepsResponse(): String {
        val steps = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE -> 22
            SimulationScenario.ELECTRICAL_LOAD -> 42 // Steps up to compensate for alternator load!
            else -> 18
        }
        return String.format("61 08 %02X", steps)
    }

    private fun generateTurbineRpmResponse(): String {
        val speed = generateSpeedResponse()
        val isZero = speed.endsWith("00")
        val turbine = if (isZero) 0.0 else 2080.0
        val raw = (turbine / 31.25).toInt().coerceIn(0, 255)
        return String.format("61 62 %02X", raw)
    }

    private fun generateGearResponse(): String {
        val gear = when (simulatedScenario) {
            SimulationScenario.IDLE_BASELINE, SimulationScenario.ELECTRICAL_LOAD, SimulationScenario.HOT_IDLE -> 0 // P/N
            SimulationScenario.CITY_DRIVE -> 2
            SimulationScenario.HIGHWAY_CRUISE, SimulationScenario.DFCO_COAST -> 4
            SimulationScenario.WOT_PULL -> 3 // Downshift to 3rd
        }
        return String.format("61 64 %02X", gear)
    }

    private fun generateLockupResponse(): String {
        val lockupPct = if (simulatedScenario == SimulationScenario.HIGHWAY_CRUISE) 95.0 else 0.0
        val raw = (lockupPct * 255.0 / 100.0).toInt().coerceIn(0, 255)
        return String.format("61 65 %02X", raw)
    }
}
