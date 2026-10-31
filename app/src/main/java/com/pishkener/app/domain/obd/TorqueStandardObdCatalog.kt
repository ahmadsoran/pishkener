package com.pishkener.app.domain.obd

import com.pishkener.app.core.database.PishkenerDatabase
import com.pishkener.app.core.database.entity.CommandCategory
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.core.database.entity.VehicleEntity

data class StandardObdSupportResult(
    val vehicleId: Long,
    val carTitle: String,
    val isEcuConnected: Boolean,
    val isLibrarySupported: Boolean,
    val supportedPidsCount: Int,
    val totalLibraryPidsCount: Int,
    val supportedPidHexList: List<String>,
    val unsupportedPidHexList: List<String>,
    val hasEnhancedOemCommands: Boolean,
    val recommendsAiOnlineSearch: Boolean,
    val statusHeadline: String,
    val detailedMessage: String
)

/** Torque Pro–aligned SAE J1979 command catalog (from workspace `car_commands` extraction). */
object TorqueStandardObdCatalog {

    /** Universal Mode 01/03/04/07/09/0A and ELM327 init commands for `vehicle_commands`. */
    fun buildDefaultLibraryCommandsForVehicle(vehicleId: Long?): List<VehicleCommandEntity> {
        val isGen = (vehicleId == null)
        return listOf(
            // =========================================================================
            // 1. PROTOCOL & ELM327 SETUP COMMANDS (com.obd.api.protocol.*)
            // =========================================================================
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_reset_obd",
                name = "Reset OBD (ObdResetCommand)",
                description = "Torque Pro SAE J1979: Full ELM327 hardware reset (AT Z).",
                commandHex = "AT Z",
                timeoutMs = 1500,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_warmstart_obd",
                name = "Warmstart OBD (ObdWarmstartCommand)",
                description = "Torque Pro SAE J1979: Warm reset preserving user baud rate (AT WS).",
                commandHex = "AT WS",
                timeoutMs = 1200,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_echo_off",
                name = "Echo Off (EchoOffCommand)",
                description = "Torque Pro SAE J1979: Disable command echo (AT E0).",
                commandHex = "AT E0",
                timeoutMs = 800,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_line_feed_off",
                name = "Line Feed Off (LineFeedOffCommand)",
                description = "Torque Pro SAE J1979: Disable linefeeds (AT L0).",
                commandHex = "AT L0",
                timeoutMs = 800,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_spaces_off",
                name = "Spaces Off (SpacesOffCommand)",
                description = "Torque Pro SAE J1979: Strip hex spaces in ECU replies (ATS0).",
                commandHex = "ATS0",
                timeoutMs = 800,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_headers_off",
                name = "Headers Off (HeadersOffCommand)",
                description = "Torque Pro SAE J1979: Disable header bytes in standard replies (ATH0).",
                commandHex = "ATH0",
                timeoutMs = 800,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_select_protocol_auto",
                name = "Select Protocol AUTO (SelectProtocolCommand)",
                description = "Torque Pro SAE J1979: Automatic OBD-II protocol search (AT SP 0).",
                commandHex = "AT SP 0",
                timeoutMs = 1500,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_adaptive_timing",
                name = "Adaptive Timing Auto (AdaptiveTimingCommand)",
                description = "Torque Pro SAE J1979: Enable adaptive response timing (AT AT1).",
                commandHex = "AT AT1",
                timeoutMs = 800,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_describe_protocol",
                name = "Describe Protocol (DescribeProtocolCommand)",
                description = "Torque Pro SAE J1979: Read active OBD protocol name (AT DP).",
                commandHex = "AT DP",
                timeoutMs = 1000,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_pids_01_20",
                name = "Available PIDs 01-20 (AvailablePidsCommand_01_to_20)",
                description = "Torque Pro SAE J1979: 32-bit bitmask of ECU-supported Mode 01 PIDs 01..20.",
                commandHex = "0100",
                mode = "01",
                pid = "00",
                timeoutMs = 2000,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_pids_21_40",
                name = "Available PIDs 21-40 (AvailablePidsCommand_21_to_40)",
                description = "Torque Pro SAE J1979: 32-bit bitmask of ECU-supported Mode 01 PIDs 21..40.",
                commandHex = "0120",
                mode = "01",
                pid = "20",
                timeoutMs = 2000,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_pids_41_60",
                name = "Available PIDs 41-60 (AvailablePidsCommand_41_to_60)",
                description = "Torque Pro SAE J1979: 32-bit bitmask of ECU-supported Mode 01 PIDs 41..60.",
                commandHex = "0140",
                mode = "01",
                pid = "40",
                timeoutMs = 2000,
                isSupported = true
            ),

            // =========================================================================
            // 2. ENGINE METRICS (com.obd.api.engine.*)
            // =========================================================================
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "010C",
                name = "Engine RPM (RPMCommand)",
                description = "Torque Pro SAE J1979: Engine speed in revolutions per minute.",
                commandHex = "010C",
                mode = "01",
                pid = "0C",
                equation = "((A*256)+B)/4",
                unit = "RPM",
                minValue = 0f,
                maxValue = 8000f,
                warningThreshold = 6000f,
                dangerThreshold = 6800f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0104",
                name = "Calculated Engine Load (LoadCommand)",
                description = "Torque Pro SAE J1979: Calculated engine load percentage.",
                commandHex = "0104",
                mode = "01",
                pid = "04",
                equation = "(A*100)/255",
                unit = "%",
                minValue = 0f,
                maxValue = 100f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0105",
                name = "Engine Coolant Temp (CoolantTempCommand)",
                description = "Torque Pro SAE J1979: Engine coolant temperature in Celsius.",
                commandHex = "0105",
                mode = "01",
                pid = "05",
                equation = "A-40",
                unit = "°C",
                minValue = -40f,
                maxValue = 150f,
                warningThreshold = 105f,
                dangerThreshold = 115f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "010F",
                name = "Air Intake Temp (IntakeAirTemperatureCommand)",
                description = "Torque Pro SAE J1979: Intake manifold air temperature.",
                commandHex = "010F",
                mode = "01",
                pid = "0F",
                equation = "A-40",
                unit = "°C",
                minValue = -40f,
                maxValue = 120f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0110",
                name = "Mass Air Flow (MassAirFlowCommand)",
                description = "Torque Pro SAE J1979: Mass air flow sensor rate in grams/sec.",
                commandHex = "0110",
                mode = "01",
                pid = "10",
                equation = "((A*256)+B)/100",
                unit = "g/s",
                minValue = 0f,
                maxValue = 300f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0111",
                name = "Throttle Position (ThrottlePositionCommand)",
                description = "Torque Pro SAE J1979: Absolute throttle position percentage.",
                commandHex = "0111",
                mode = "01",
                pid = "11",
                equation = "(A*100)/255",
                unit = "%",
                minValue = 0f,
                maxValue = 100f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "011F",
                name = "Engine Runtime (RuntimeCommand)",
                description = "Torque Pro SAE J1979: Run time since engine start.",
                commandHex = "011F",
                mode = "01",
                pid = "1F",
                equation = "(A*256)+B",
                unit = "sec",
                minValue = 0f,
                maxValue = 65535f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0143",
                name = "Absolute Engine Load (AbsoluteLoadCommand)",
                description = "Torque Pro SAE J1979: Absolute load value.",
                commandHex = "0143",
                mode = "01",
                pid = "43",
                equation = "((A*256)+B)*100/255",
                unit = "%",
                minValue = 0f,
                maxValue = 200f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "015C",
                name = "Engine Oil Temp (OilTempCommand)",
                description = "Torque Pro SAE J1979: Engine oil temperature in Celsius.",
                commandHex = "015C",
                mode = "01",
                pid = "5C",
                equation = "A-40",
                unit = "°C",
                minValue = -40f,
                maxValue = 180f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0161",
                name = "Driver Demand Torque (DriversDemandTorqueCommand)",
                description = "Torque Pro SAE J1979: Driver's demand engine percent torque.",
                commandHex = "0161",
                mode = "01",
                pid = "61",
                equation = "A-125",
                unit = "%",
                minValue = -125f,
                maxValue = 125f,
                isSupported = true
            ),

            // =========================================================================
            // 3. FUEL & TRIM METRICS (com.obd.api.fuel.*)
            // =========================================================================
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0106",
                name = "Short Term Fuel Trim B1 (FuelTrimCommand)",
                description = "Torque Pro SAE J1979: Short Term Fuel Trim Bank 1.",
                commandHex = "0106",
                mode = "01",
                pid = "06",
                equation = "((A-128)*100)/128",
                unit = "%",
                minValue = -25f,
                maxValue = 25f,
                warningThreshold = 12f,
                dangerThreshold = 20f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0107",
                name = "Long Term Fuel Trim B1 (FuelTrimCommand)",
                description = "Torque Pro SAE J1979: Long Term Fuel Trim Bank 1.",
                commandHex = "0107",
                mode = "01",
                pid = "07",
                equation = "((A-128)*100)/128",
                unit = "%",
                minValue = -25f,
                maxValue = 25f,
                warningThreshold = 12f,
                dangerThreshold = 20f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0108",
                name = "Short Term Fuel Trim B2 (FuelTrimCommand)",
                description = "Torque Pro SAE J1979: Short Term Fuel Trim Bank 2.",
                commandHex = "0108",
                mode = "01",
                pid = "08",
                equation = "((A-128)*100)/128",
                unit = "%",
                minValue = -25f,
                maxValue = 25f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0109",
                name = "Long Term Fuel Trim B2 (FuelTrimCommand)",
                description = "Torque Pro SAE J1979: Long Term Fuel Trim Bank 2.",
                commandHex = "0109",
                mode = "01",
                pid = "09",
                equation = "((A-128)*100)/128",
                unit = "%",
                minValue = -25f,
                maxValue = 25f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "012F",
                name = "Fuel Tank Level (FuelLevelCommand)",
                description = "Torque Pro SAE J1979: Fuel tank level input percentage.",
                commandHex = "012F",
                mode = "01",
                pid = "2F",
                equation = "(A*100)/255",
                unit = "%",
                minValue = 0f,
                maxValue = 100f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0134",
                name = "Wideband Air/Fuel Ratio (WidebandAirFuelRatioCommand)",
                description = "Torque Pro SAE J1979: Oxygen Sensor 1 Wideband AFR.",
                commandHex = "0134",
                mode = "01",
                pid = "34",
                equation = "(((A*256)+B)/32768)*14.7",
                unit = "AFR",
                minValue = 10f,
                maxValue = 20f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0144",
                name = "Commanded Air/Fuel Ratio (AirFuelRatioCommand)",
                description = "Torque Pro SAE J1979: Commanded equivalence ratio AFR.",
                commandHex = "0144",
                mode = "01",
                pid = "44",
                equation = "(((A*256)+B)/32768)*14.7",
                unit = "AFR",
                minValue = 10f,
                maxValue = 20f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "015E",
                name = "Fuel Consumption Rate (ConsumptionRateCommand)",
                description = "Torque Pro SAE J1979: Engine fuel rate in liters per hour.",
                commandHex = "015E",
                mode = "01",
                pid = "5E",
                equation = "((A*256)+B)*0.05",
                unit = "L/h",
                minValue = 0f,
                maxValue = 100f,
                isSupported = true
            ),

            // =========================================================================
            // 4. PRESSURE & TEMPERATURE METRICS (com.obd.api.pressure.*, temperature.*)
            // =========================================================================
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "010B",
                name = "Intake Manifold Pressure (IntakeManifoldPressureCommand)",
                description = "Torque Pro SAE J1979: Intake manifold absolute pressure (MAP).",
                commandHex = "010B",
                mode = "01",
                pid = "0B",
                equation = "A",
                unit = "kPa",
                minValue = 0f,
                maxValue = 255f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "010A",
                name = "Fuel Pressure (FuelPressureCommand)",
                description = "Torque Pro SAE J1979: Fuel gauge pressure (A * 3 kPa).",
                commandHex = "010A",
                mode = "01",
                pid = "0A",
                equation = "A*3",
                unit = "kPa",
                minValue = 0f,
                maxValue = 765f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0123",
                name = "Fuel Rail Gauge Pressure (FuelRailPressureCommand)",
                description = "Torque Pro SAE J1979: Fuel rail gauge pressure (((A*256)+B)*10 kPa).",
                commandHex = "0123",
                mode = "01",
                pid = "23",
                equation = "((A*256)+B)*10",
                unit = "kPa",
                minValue = 0f,
                maxValue = 655350f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0133",
                name = "Barometric Pressure (BarometricPressureCommand)",
                description = "Torque Pro SAE J1979: Absolute barometric pressure.",
                commandHex = "0133",
                mode = "01",
                pid = "33",
                equation = "A",
                unit = "kPa",
                minValue = 50f,
                maxValue = 120f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0146",
                name = "Ambient Air Temp (AmbientAirTemperatureCommand)",
                description = "Torque Pro SAE J1979: Outside ambient air temperature.",
                commandHex = "0146",
                mode = "01",
                pid = "46",
                equation = "A-40",
                unit = "°C",
                minValue = -40f,
                maxValue = 70f,
                isSupported = true
            ),

            // =========================================================================
            // 5. VEHICLE CONTROL & DTC COMMANDS (com.obd.api.control.*)
            // =========================================================================
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "010D",
                name = "Vehicle Speed (VehicleSpeedCommand)",
                description = "Torque Pro SAE J1979: Vehicle road speed in km/h.",
                commandHex = "010D",
                mode = "01",
                pid = "0D",
                equation = "A",
                unit = "km/h",
                minValue = 0f,
                maxValue = 260f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "010E",
                name = "Timing Advance (TimingAdvanceCommand)",
                description = "Torque Pro SAE J1979: Ignition timing advance for Cyl #1.",
                commandHex = "010E",
                mode = "01",
                pid = "0E",
                equation = "(A/2)-64",
                unit = "°",
                minValue = -64f,
                maxValue = 63.5f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0121",
                name = "Distance with MIL On (DistanceMILOnCommand)",
                description = "Torque Pro SAE J1979: Distance traveled with Check Engine Light on.",
                commandHex = "0121",
                mode = "01",
                pid = "21",
                equation = "(A*256)+B",
                unit = "km",
                minValue = 0f,
                maxValue = 65535f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0131",
                name = "Distance Since Codes Cleared (DistanceSinceCCCommand)",
                description = "Torque Pro SAE J1979: Distance traveled since trouble codes cleared.",
                commandHex = "0131",
                mode = "01",
                pid = "31",
                equation = "(A*256)+B",
                unit = "km",
                minValue = 0f,
                maxValue = 65535f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.LIVE_PID,
                commandKey = "0142",
                name = "Control Module Voltage (ModuleVoltageCommand)",
                description = "Torque Pro SAE J1979: ECU control module power supply voltage.",
                commandHex = "0142",
                mode = "01",
                pid = "42",
                equation = "((A*256)+B)/1000",
                unit = "V",
                minValue = 8f,
                maxValue = 16.5f,
                warningThreshold = 12.2f,
                dangerThreshold = 11.5f,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.DTC_READ,
                commandKey = "torque_trouble_codes",
                name = "Stored Trouble Codes (TroubleCodesCommand)",
                description = "Torque Pro SAE J1979: Read confirmed stored Diagnostic Trouble Codes (Mode 03).",
                commandHex = "03",
                mode = "03",
                timeoutMs = 3000,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.DTC_READ,
                commandKey = "torque_pending_trouble_codes",
                name = "Pending Trouble Codes (PendingTroubleCodesCommand)",
                description = "Torque Pro SAE J1979: Read pending DTCs from current/last drive cycle (Mode 07).",
                commandHex = "07",
                mode = "07",
                timeoutMs = 3000,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.DTC_READ,
                commandKey = "torque_permanent_trouble_codes",
                name = "Permanent Trouble Codes (PermanentTroubleCodesCommand)",
                description = "Torque Pro SAE J1979: Read permanent emissions DTCs (Mode 0A).",
                commandHex = "0A",
                mode = "0A",
                timeoutMs = 3000,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.DTC_CLEAR,
                commandKey = "torque_reset_trouble_codes",
                name = "Reset Trouble Codes (ResetTroubleCodesCommand)",
                description = "Torque Pro SAE J1979: Clear stored/pending DTCs, freeze frame, and MIL (Mode 04).",
                commandHex = "04",
                mode = "04",
                safetyWarning = "Ignition must be ON with Engine OFF.",
                timeoutMs = 3500,
                isSupported = true
            ),
            VehicleCommandEntity(
                vehicleId = vehicleId,
                isGeneral = isGen,
                category = CommandCategory.INITIALIZATION,
                commandKey = "torque_vin",
                name = "Read Vehicle Identification Number (VINCommand)",
                description = "Torque Pro SAE J1979: Read 17-character VIN via SAE J1979 Mode 09 PID 02.",
                commandHex = "0902",
                mode = "09",
                pid = "02",
                timeoutMs = 3000,
                isSupported = true
            )
        )
    }

    /**
     * Decodes a 32-bit hex response from `AvailablePidsCommand` (`01 00`, `01 20`, or `01 40`).
     * Per SAE J1979 and Torque Pro SAE J1979 `AvailablePidsCommand`:
     * After stripping the 2-byte response header (`41 00` / `41 20` / `41 40`), the next 4 bytes
     * (32 bits) form a bitmask where bit 31 (MSB of byte 0) indicates support for `basePidOffset + 1`,
     * down to bit 0 (LSB of byte 3) indicating support for `basePidOffset + 32`.
     */
    fun decodeSupportedPidsBitmask(
        elmEngine: Elm327Engine,
        rawResponse: String,
        basePidOffset: Int
    ): Set<String> {
        val bytes = elmEngine.parseHexBytes(rawResponse)
        if (bytes.size < 4) return emptySet()

        // Find the 41 XX header if present
        val headerIdx = (0..(bytes.size - 6)).firstOrNull { idx ->
            bytes[idx] == 0x41 && bytes[idx + 1] == basePidOffset
        }
        val maskBytes = if (headerIdx != null) {
            bytes.subList(headerIdx + 2, headerIdx + 6)
        } else if (bytes.size >= 6 && bytes[0] == 0x41) {
            bytes.subList(2, 6)
        } else {
            bytes.take(4)
        }

        if (maskBytes.size < 4) return emptySet()

        val supported = mutableSetOf<String>()
        for (byteIndex in 0 until 4) {
            val byteVal = maskBytes[byteIndex]
            for (bit in 0 until 8) {
                val isSet = ((byteVal shr (7 - bit)) and 0x01) == 1
                if (isSet) {
                    val pidNum = basePidOffset + (byteIndex * 8) + bit + 1
                    supported.add(String.format("%02X", pidNum))
                }
            }
        }
        return supported
    }

    /**
     * Probes the connected ECU using Torque Pro SAE J1979's `AvailablePidsCommand_01_to_20` (01 00),
     * `AvailablePidsCommand_21_to_40` (01 20), and `AvailablePidsCommand_41_to_60` (01 40),
     * updates the car profile's command support flags in SQLite, and reports whether
     * the Torque library supports the car or if Gemini AI online command discovery is needed.
     */
    suspend fun checkAndConfigureCarSupport(
        elmEngine: Elm327Engine,
        vehicle: VehicleEntity,
        db: PishkenerDatabase,
        isHardwareConnected: Boolean
    ): StandardObdSupportResult {
        val carTitle = "${vehicle.year} ${vehicle.make} ${vehicle.model} ${vehicle.trim} (${vehicle.engineCode})"
        val existingCommands = db.vehicleCommandDao().getCommandsForVehicleSync(vehicle.id)
        val hasEnhancedOem = existingCommands.any {
            !it.isGeneral && it.isSupported && it.commandHex.isNotBlank() && (
                it.category == CommandCategory.ECU_RESET ||
                    it.category == CommandCategory.ACTUATOR_TEST ||
                    it.category == CommandCategory.CYLINDER_CUT ||
                    (it.mode != null && it.mode !in setOf("01", "03", "04", "07", "09", "0A"))
                )
        }

        // Deduplicate Mode 01 live PIDs by PID hex (preferring vehicle-specific override over general)
        val libraryLiveCommands = existingCommands
            .filter { it.category == CommandCategory.LIVE_PID && (it.mode == "01" || it.commandHex.startsWith("01")) }
            .sortedBy { it.isGeneral }
            .distinctBy { (it.pid ?: it.commandHex.takeLast(2)).uppercase() }

        // If OBD hardware is not currently connected, evaluate profile support based on vehicle year/protocol & existing commands
        if (!isHardwareConnected) {
            val isPreObdOrProprietary = vehicle.year < 1996 ||
                vehicle.preferredProtocol?.contains("MUT", ignoreCase = true) == true ||
                vehicle.preferredProtocol?.contains("CONSULT", ignoreCase = true) == true ||
                vehicle.preferredProtocol?.contains("KWP1281", ignoreCase = true) == true

            val supportedCount = libraryLiveCommands.count { it.isSupported }
            val needsAi = !hasEnhancedOem || isPreObdOrProprietary

            return StandardObdSupportResult(
                vehicleId = vehicle.id,
                carTitle = carTitle,
                isEcuConnected = false,
                isLibrarySupported = !isPreObdOrProprietary && supportedCount > 0,
                supportedPidsCount = supportedCount,
                totalLibraryPidsCount = libraryLiveCommands.size,
                supportedPidHexList = libraryLiveCommands.filter { it.isSupported }.mapNotNull { it.pid },
                unsupportedPidHexList = libraryLiveCommands.filter { !it.isSupported }.mapNotNull { it.pid },
                hasEnhancedOemCommands = hasEnhancedOem,
                recommendsAiOnlineSearch = needsAi,
                statusHeadline = if (!hasEnhancedOem) {
                    "Standard Torque standard OBD-II Active ($supportedCount PIDs) • No OEM Resets/Actuators Yet"
                } else {
                    "Torque OBD-II + OEM Enhanced Profile Ready ($supportedCount Live PIDs)"
                },
                detailedMessage = if (!hasEnhancedOem) {
                    "Your profile for $carTitle is configured with ${libraryLiveCommands.size} universal SAE J1979 commands from Torque Pro SAE J1979. However, the standard library only covers generic Mode 01/03/04/07/09/0A commands and does NOT include manufacturer-specific PIDs, ECU resets, or bi-directional actuator tests for $carTitle. Connect your OBD-II adapter to run live `01 00`/`01 20`/`01 40` ECU bitmask verification, or use AI below to search online for your car's specific OEM commands."
                } else {
                    "Your profile for $carTitle includes both Torque Pro SAE J1979 universal commands and OEM-specific enhanced commands. Connect to your vehicle's OBD-II port and tap 'Check Car Support' to run live ECU bitmask verification (`01 00` / `01 20` / `01 40`)."
                }
            )
        }

        // Hardware IS connected: Run Torque AvailablePidsCommand_01_to_20 (01 00), 21_to_40 (01 20), 41_to_60 (01 40)
        val supportedSet = mutableSetOf<String>()

        val resp00 = elmEngine.sendCommandRaw("0100", 2000).getOrNull() ?: ""
        supportedSet.addAll(decodeSupportedPidsBitmask(elmEngine, resp00, 0x00))

        if (supportedSet.contains("20") || supportedSet.isNotEmpty()) {
            val resp20 = elmEngine.sendCommandRaw("0120", 2000).getOrNull() ?: ""
            supportedSet.addAll(decodeSupportedPidsBitmask(elmEngine, resp20, 0x20))
        }

        if (supportedSet.contains("40") || supportedSet.isNotEmpty()) {
            val resp40 = elmEngine.sendCommandRaw("0140", 2000).getOrNull() ?: ""
            supportedSet.addAll(decodeSupportedPidsBitmask(elmEngine, resp40, 0x40))
        }

        // Fallback direct probe on 010C (RPM) and 0105 (Coolant) if 0100 returned unexpected format
        if (supportedSet.isEmpty()) {
            val rpmProbe = elmEngine.sendCommandRaw("010C", 1500).getOrNull() ?: ""
            if (elmEngine.parseHexBytes(rpmProbe).size >= 2) supportedSet.add("0C")
            val ectProbe = elmEngine.sendCommandRaw("0105", 1500).getOrNull() ?: ""
            if (elmEngine.parseHexBytes(ectProbe).size >= 2) supportedSet.add("05")
        }

        // Update vehicle-specific commands in SQLite based on bitmask discovery
        val vehicleSpecificCmds = existingCommands.filter { it.vehicleId == vehicle.id }
        if (vehicleSpecificCmds.isNotEmpty() && supportedSet.isNotEmpty()) {
            val updated = vehicleSpecificCmds.map { cmd ->
                val pidUpper = cmd.pid?.uppercase()
                // Only adjust standard Mode 01 live PIDs; never disable AI OEM resets/actuators from ECU bitmask.
                if (cmd.category == CommandCategory.LIVE_PID && cmd.mode == "01" && pidUpper != null) {
                    cmd.copy(isSupported = supportedSet.contains(pidUpper))
                } else {
                    cmd
                }
            }
            db.vehicleCommandDao().insertCommands(updated)
        }

        val supportedList = libraryLiveCommands.mapNotNull { it.pid?.uppercase() }.filter { supportedSet.contains(it) }
        val unsupportedList = libraryLiveCommands.mapNotNull { it.pid?.uppercase() }.filterNot { supportedSet.contains(it) }
        val isSupported = supportedList.size >= 3
        val needsAi = !isSupported || unsupportedList.isNotEmpty() || !hasEnhancedOem

        val headline = when {
            !isSupported -> "Torque OBD-II Commands Not Supported by ECU — AI Online Search Recommended"
            !hasEnhancedOem -> "ECU Supports ${supportedList.size}/${libraryLiveCommands.size} Torque PIDs • Missing OEM Commands"
            else -> "ECU Verified: ${supportedList.size}/${libraryLiveCommands.size} Torque PIDs + OEM Commands Supported"
        }

        val detail = when {
            !isSupported -> "The ECU on $carTitle did not respond to standard Torque Pro SAE J1979 Mode 01 bitmask commands (`01 00`). This vehicle likely requires a manufacturer-specific protocol, custom initialization header, or non-standard PIDs. Use Gemini AI Online Search below to find and configure all supported commands for $carTitle."
            else -> "Live ECU bitmask scan (`01 00`, `01 20`, `01 40`) confirmed ${supportedList.size} supported Torque PIDs (${supportedList.joinToString(", ")}) and disabled ${unsupportedList.size} unsupported PIDs (${if (unsupportedList.isEmpty()) "None" else unsupportedList.joinToString(", ")}). ${if (!hasEnhancedOem) "Use Gemini AI Online Search to also unlock OEM-specific PIDs, ECU resets, and actuator tests." else ""}"
        }

        return StandardObdSupportResult(
            vehicleId = vehicle.id,
            carTitle = carTitle,
            isEcuConnected = true,
            isLibrarySupported = isSupported,
            supportedPidsCount = supportedList.size,
            totalLibraryPidsCount = libraryLiveCommands.size,
            supportedPidHexList = supportedList,
            unsupportedPidHexList = unsupportedList,
            hasEnhancedOemCommands = hasEnhancedOem,
            recommendsAiOnlineSearch = needsAi,
            statusHeadline = headline,
            detailedMessage = detail
        )
    }
}

