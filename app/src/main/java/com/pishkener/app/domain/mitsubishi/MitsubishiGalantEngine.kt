package com.pishkener.app.domain.mitsubishi

import com.pishkener.app.core.model.PidDefinition

data class AnomalyVerdict(
    val hasAnomaly: Boolean,
    val severity: String,
    val title: String,
    val explanation: String,
    val recommendation: String
)

data class GalantActuatorCommand(
    val id: String,
    val title: String,
    val description: String,
    val hexCommand: String,
    val safetyWarning: String? = null
)

object MitsubishiGalantEngine {

    const val TARGET_HEADER_GALANT = "686AF1"
    const val TARGET_HEADER_GALANT_ALT = "686A11"
    const val ISO_INIT_BAUD = 10400

    // Mitsubishi MUT-II Service & Actuator Commands for 2000 Galant ES (4G64 SOHC Melco ECU)
    object Commands {
        // SAE J1979 Mode 04 Generic Clear
        const val CLEAR_DTC_GENERIC_MODE_04 = "04"

        // MUT-II Proprietary DTC Clear
        const val CLEAR_DTC_MUT2_ALL = "14 FF 00"
        const val CLEAR_DTC_MUT2_ACTIVE_STORED = "FA"
        const val CLEAR_DTC_MUT2_ACTIVE_ONLY = "F3"

        // ECU Learned Values & Fuel Trim Reset
        const val RESET_LEARNED_FUEL_TRIMS = "30 1C 00"

        // IAC Stepper Relearn & Nominal Home Calibration
        const val RESET_IAC_STEPPER_CALIBRATION = "30 08 20"

        // Bi-directional Actuator Tests (5-second ECU override)
        const val ACTUATOR_FUEL_PUMP_TEST = "30 01 01"
        const val ACTUATOR_COOLING_FAN_TEST = "30 04 01"
        const val ACTUATOR_EVAP_PURGE_SOLENOID = "30 06 01"
        const val ACTUATOR_LOCK_BASE_TIMING_5_DEG = "30 17 01"

        // Cylinder Cut-Off Tests for Misfire Isolation
        const val INJECTOR_CUT_CYL_1 = "DA"
        const val INJECTOR_CUT_CYL_2 = "DB"
        const val INJECTOR_CUT_CYL_3 = "DC"
        const val INJECTOR_CUT_CYL_4 = "DD"
    }

    val GALANT_ACTUATOR_TESTS = listOf(
        GalantActuatorCommand(
            id = "fuel_pump",
            title = "Fuel Pump Relay Priming",
            description = "Forces the fuel pump relay ON for 5 seconds to test fuel delivery without cranking.",
            hexCommand = Commands.ACTUATOR_FUEL_PUMP_TEST,
            safetyWarning = "Engine must be OFF with ignition key in ON position."
        ),
        GalantActuatorCommand(
            id = "cooling_fan",
            title = "Radiator & Condenser Fan Relay",
            description = "Energizes high/low speed engine cooling fan relays to verify motor and relay circuits.",
            hexCommand = Commands.ACTUATOR_COOLING_FAN_TEST,
            safetyWarning = "Keep hands and tools clear of the engine fan blades."
        ),
        GalantActuatorCommand(
            id = "evap_purge",
            title = "EVAP Purge Solenoid Pulse",
            description = "Rapidly clicks the evaporative purge solenoid on the intake manifold to check valve actuation.",
            hexCommand = Commands.ACTUATOR_EVAP_PURGE_SOLENOID
        ),
        GalantActuatorCommand(
            id = "timing_lock",
            title = "Base Timing Fixed Check (5° BTDC)",
            description = "Locks ECU spark advance to base 5° BTDC so base timing can be checked using a timing strobe light.",
            hexCommand = Commands.ACTUATOR_LOCK_BASE_TIMING_5_DEG,
            safetyWarning = "Engine must be idling at operating temperature."
        )
    )

    val GALANT_CYLINDER_CUT_TESTS = listOf(
        GalantActuatorCommand("cut_1", "Cut Cylinder 1 Injector", "Deactivates Injector #1 to detect power drop.", Commands.INJECTOR_CUT_CYL_1),
        GalantActuatorCommand("cut_2", "Cut Cylinder 2 Injector", "Deactivates Injector #2 to detect power drop.", Commands.INJECTOR_CUT_CYL_2),
        GalantActuatorCommand("cut_3", "Cut Cylinder 3 Injector", "Deactivates Injector #3 to detect power drop.", Commands.INJECTOR_CUT_CYL_3),
        GalantActuatorCommand("cut_4", "Cut Cylinder 4 Injector", "Deactivates Injector #4 to detect power drop.", Commands.INJECTOR_CUT_CYL_4)
    )

    // Complete 25-parameter MUT-II Register Mapping for 2000 Mitsubishi Galant ES
    val MUT_RPM = PidDefinition("A0", "00", "Engine Speed", "RPM", "A * 31.25", 0f, 8000f, "RPM", "MUT 00: Engine crankshaft speed", true)
    val MUT_TPS = PidDefinition("A0", "02", "Throttle Position", "TPS", "A * 100 / 255", 0f, 100f, "%", "MUT 02: Throttle angle", true)
    val MUT_TIMING = PidDefinition("A0", "04", "Ignition Timing", "Timing", "A - 61", -20f, 50f, "° BTDC", "MUT 04: Spark advance", true)
    val MUT_COOLANT = PidDefinition("A0", "06", "Engine Coolant Temp", "ECT", "A - 40", -40f, 140f, "°C", "MUT 06: Water temperature", true)
    val MUT_BARO = PidDefinition("A0", "07", "Barometric Pressure", "Baro", "A * 0.49", 60f, 115f, "kPa", "MUT 07: Atmospheric pressure in MAF", true)
    val MUT_ISC_STEPS = PidDefinition("A0", "08", "Idle Air Control Steps", "ISC Step", "A", 0f, 255f, "Steps", "MUT 08: Stepper motor position", true)
    val MUT_BATTERY_V = PidDefinition("A0", "0B", "Battery Voltage", "Batt V", "A * 0.073", 0f, 18f, "V", "MUT 0B: Direct ECU supply voltage", true)
    val MUT_SPEED = PidDefinition("A0", "0C", "Vehicle Speed", "Speed", "A * 2", 0f, 250f, "km/h", "MUT 0C: Output speed sensor", true)
    val MUT_KARMAN_MAF = PidDefinition("A0", "0D", "Karman Air Flow", "MAF Hz", "((A * 256) + B) * 6.25", 0f, 2500f, "Hz", "MUT 0D: Karman-Vortex frequency", true)
    val MUT_INTAKE_TEMP = PidDefinition("A0", "14", "Intake Air Temp", "IAT", "A - 40", -40f, 120f, "°C", "MUT 14: Intake air thermistor", true)
    val MUT_KNOCK_SUM = PidDefinition("A0", "1A", "Knock Sum", "Knock", "A", 0f, 35f, "Count", "MUT 1A: Acoustic detonation event counter", true)
    val MUT_OCTANE_LEVEL = PidDefinition("A0", "1C", "Learned Octane Rating", "Octane", "A * 100 / 255", 0f, 100f, "%", "MUT 1C: Learned fuel quality level", true)
    val MUT_RAW_KNOCK_V = PidDefinition("A0", "26", "Raw Knock Sensor Voltage", "Knock V", "A * 0.0195", 0f, 5.0f, "V", "MUT 26: Piezoelectric voltage", true)
    val MUT_IPW = PidDefinition("A0", "29", "Injector Pulse Width", "IPW", "((A * 256) + B) * 0.001", 0f, 35f, "ms", "MUT 29: Fuel injector open duration", true)
    val MUT_LOAD = PidDefinition("A0", "2A", "Calculated Engine Load", "Load", "A * 0.625", 0f, 160f, "%", "MUT 2A: Volumetric engine load", true)
    val MUT_O2_FRONT = PidDefinition("A0", "32", "Front Oxygen Sensor", "O2 Front", "A * 0.0195", 0f, 1.0f, "V", "MUT 32: Upstream O2 voltage", true)
    val MUT_O2_REAR = PidDefinition("A0", "34", "Rear Oxygen Sensor", "O2 Rear", "A * 0.0195", 0f, 1.0f, "V", "MUT 34: Downstream catalyst monitor O2", true)
    val MUT_STFT = PidDefinition("A0", "38", "Short Term Fuel Trim", "STFT", "(A - 128) * 100 / 128", -25f, 25f, "%", "MUT 38: Real-time closed loop trim", true)
    val MUT_LTFT_LOW = PidDefinition("A0", "3C", "LTFT Low (Idle)", "LTFT Low", "(A - 128) * 100 / 128", -25f, 25f, "%", "MUT 3C: Idle fuel adaptive cell", true)
    val MUT_LTFT_MID = PidDefinition("A0", "3D", "LTFT Mid (Cruise)", "LTFT Mid", "(A - 128) * 100 / 128", -25f, 25f, "%", "MUT 3D: Mid-throttle adaptive cell", true)
    val MUT_LTFT_HI = PidDefinition("A0", "3E", "LTFT High (Highway)", "LTFT Hi", "(A - 128) * 100 / 128", -25f, 25f, "%", "MUT 3E: High-speed adaptive cell", true)
    val MUT_ATF_TEMP = PidDefinition("A0", "60", "ATF Temperature", "ATF Temp", "A - 40", -40f, 160f, "°C", "MUT 60: INVECS-II transmission fluid temp", true)
    val MUT_TURBINE_RPM = PidDefinition("A0", "62", "Torque Converter Turbine RPM", "Turbine", "A * 31.25", 0f, 8000f, "RPM", "MUT 62: Transmission input speed", true)
    val MUT_ACTIVE_GEAR = PidDefinition("A0", "64", "Active Transmission Gear", "Gear", "A", 0f, 5f, "Gear", "MUT 64: Active forward gear (1-4)", true)
    val MUT_LOCKUP_PCT = PidDefinition("A0", "65", "Damper Clutch Lockup", "Lockup", "A * 100 / 255", 0f, 100f, "%", "MUT 65: Torque converter lockup percentage", true)

    val ALL_MUT_PIDS = listOf(
        MUT_RPM, MUT_TPS, MUT_TIMING, MUT_COOLANT, MUT_BARO, MUT_ISC_STEPS,
        MUT_BATTERY_V, MUT_SPEED, MUT_KARMAN_MAF, MUT_INTAKE_TEMP, MUT_KNOCK_SUM,
        MUT_OCTANE_LEVEL, MUT_RAW_KNOCK_V, MUT_IPW, MUT_LOAD, MUT_O2_FRONT,
        MUT_O2_REAR, MUT_STFT, MUT_LTFT_LOW, MUT_LTFT_MID, MUT_LTFT_HI,
        MUT_ATF_TEMP, MUT_TURBINE_RPM, MUT_ACTIVE_GEAR, MUT_LOCKUP_PCT
    )

    // Known Galant 2000 ES Failure Mode Signatures
    fun detectKarmanMafFailure(mafHz: Float, rpm: Float): AnomalyVerdict {
        if (rpm > 3500f && mafHz < 600f) {
            return AnomalyVerdict(
                hasAnomaly = true,
                severity = "CRITICAL",
                title = "Dirty / Failing Karman Vortex MAF Sensor",
                explanation = "Engine is running at $rpm RPM but Karman optical frequency is only $mafHz Hz. Optical mirror inside the sensor is likely contaminated with oil blowby or carbon.",
                recommendation = "Clean the optical vortex transmitter using MAF sensor cleaner spray. Inspect air box clamp and filter seal."
            )
        }
        return AnomalyVerdict(false, "NORMAL", "MAF Healthy", "Airflow tracking properly.", "")
    }

    fun detectIacMotorFailure(iscSteps: Int, rpm: Float): AnomalyVerdict {
        if (iscSteps >= 200 && rpm < 650f) {
            return AnomalyVerdict(
                hasAnomaly = true,
                severity = "HIGH",
                title = "Idle Air Control (IAC) Motor Coil Failure",
                explanation = "PCM is commanding maximum IAC valve opening ($iscSteps steps) yet engine RPM remains depressed ($rpm RPM). Indicates burned stepper motor coils (common 4G64 failure).",
                recommendation = "Test IAC valve resistance with a multimeter across Pin 1-2, 2-3, 4-5, 5-6 (spec: 28-33 Ω). Replace valve (Part #MD628166) to prevent frying ECU driver chip MD1805."
            )
        }
        return AnomalyVerdict(false, "NORMAL", "IAC Healthy", "Idle speed regulating normally.", "")
    }

    fun detectTransmissionOverheating(atfTempC: Float, engineRpm: Float, turbineRpm: Float, gear: Int): AnomalyVerdict {
        if (atfTempC > 115f) {
            return AnomalyVerdict(
                hasAnomaly = true,
                severity = "CRITICAL",
                title = "INVECS-II Automatic Transmission Overheating",
                explanation = "Transmission fluid temperature has reached $atfTempC°C (critical threshold is 110°C). Continued driving risks clutch plate glazing and valve body sticking.",
                recommendation = "Pull over and idle in Neutral to allow ATF cooler flow. Inspect transmission cooler lines and fluid color (replace if dark brown/burnt)."
            )
        }
        if (gear == 4 && engineRpm > 2500f && (engineRpm - turbineRpm) > 300f) {
            return AnomalyVerdict(
                hasAnomaly = true,
                severity = "MEDIUM",
                title = "Torque Converter Lockup Clutch Slippage",
                explanation = "In 4th gear, engine speed ($engineRpm RPM) exceeds turbine speed ($turbineRpm RPM) by over 300 RPM. Damper clutch is failing to lock up.",
                recommendation = "Inspect transmission lockup solenoid and perform complete ATF drain-and-fill with genuine Mitsubishi Diamond ATF SP-III."
            )
        }
        return AnomalyVerdict(false, "NORMAL", "Transmission Healthy", "ATF temperature and turbine lockup within normal range.", "")
    }

    fun detectDetonationRisk(knockSum: Int, octanePct: Float): AnomalyVerdict {
        if (knockSum > 3) {
            return AnomalyVerdict(
                hasAnomaly = true,
                severity = "HIGH",
                title = "Engine Knock Detonation Detected",
                explanation = "Acoustic sensor registered $knockSum knock counts. The PCM will retard ignition advance, sacrificing power and fuel economy.",
                recommendation = "Learned octane rating is currently $octanePct%. Refuel with higher-octane fuel (91+ AKI) and inspect spark plugs for carbon deposits."
            )
        }
        return AnomalyVerdict(false, "NORMAL", "No Knock Detonation", "Combustion chamber acoustic noise normal.", "")
    }
}
