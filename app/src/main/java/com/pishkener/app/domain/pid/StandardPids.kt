package com.pishkener.app.domain.pid

import com.pishkener.app.core.model.PidDefinition

object StandardPids {

    val RPM = PidDefinition(
        mode = "01",
        pid = "0C",
        name = "Engine RPM",
        shortLabel = "RPM",
        equation = "((A * 256) + B) / 4",
        min = 0f,
        max = 8000f,
        unit = "RPM",
        description = "Rotational speed of engine crankshaft",
        responseBytes = 2
    )

    val SPEED = PidDefinition(
        mode = "01",
        pid = "0D",
        name = "Vehicle Speed",
        shortLabel = "Speed",
        equation = "A",
        min = 0f,
        max = 240f,
        unit = "km/h",
        description = "Vehicle ground speed reported by VSS",
        responseBytes = 1
    )

    val COOLANT_TEMP = PidDefinition(
        mode = "01",
        pid = "05",
        name = "Engine Coolant Temp",
        shortLabel = "ECT",
        equation = "A - 40",
        min = -40f,
        max = 140f,
        unit = "°C",
        description = "Coolant temperature measured by cylinder head thermistor",
        responseBytes = 1
    )

    val THROTTLE_POS = PidDefinition(
        mode = "01",
        pid = "11",
        name = "Throttle Position",
        shortLabel = "TPS",
        equation = "A * 100 / 255",
        min = 0f,
        max = 100f,
        unit = "%",
        description = "Throttle butterfly valve opening percentage",
        responseBytes = 1
    )

    val ENGINE_LOAD = PidDefinition(
        mode = "01",
        pid = "04",
        name = "Calculated Engine Load",
        shortLabel = "Load",
        equation = "A * 100 / 255",
        min = 0f,
        max = 100f,
        unit = "%",
        description = "Volumetric engine load based on airflow and RPM",
        responseBytes = 1
    )

    val MAF = PidDefinition(
        mode = "01",
        pid = "10",
        name = "Mass Air Flow",
        shortLabel = "MAF",
        equation = "((A * 256) + B) / 100",
        min = 0f,
        max = 250f,
        unit = "g/s",
        description = "Air mass entering intake manifold",
        responseBytes = 2
    )

    val MAP = PidDefinition(
        mode = "01",
        pid = "0B",
        name = "Intake Manifold Pressure",
        shortLabel = "MAP",
        equation = "A",
        min = 0f,
        max = 255f,
        unit = "kPa",
        description = "Absolute pressure inside the intake manifold",
        responseBytes = 1
    )

    val TIMING_ADVANCE = PidDefinition(
        mode = "01",
        pid = "0E",
        name = "Timing Advance",
        shortLabel = "Timing",
        equation = "(A / 2) - 64",
        min = -20f,
        max = 50f,
        unit = "° BTDC",
        description = "Ignition spark advance angle before top dead center",
        responseBytes = 1
    )

    val STFT_B1 = PidDefinition(
        mode = "01",
        pid = "06",
        name = "Short Term Fuel Trim Bank 1",
        shortLabel = "STFT",
        equation = "(A - 128) * 100 / 128",
        min = -30f,
        max = 30f,
        unit = "%",
        description = "Instantaneous closed-loop fuel injection correction",
        responseBytes = 1
    )

    val LTFT_B1 = PidDefinition(
        mode = "01",
        pid = "07",
        name = "Long Term Fuel Trim Bank 1",
        shortLabel = "LTFT",
        equation = "(A - 128) * 100 / 128",
        min = -30f,
        max = 30f,
        unit = "%",
        description = "Learned adaptive fuel trim stored in ECU memory",
        responseBytes = 1
    )

    val INTAKE_TEMP = PidDefinition(
        mode = "01",
        pid = "0F",
        name = "Intake Air Temp",
        shortLabel = "IAT",
        equation = "A - 40",
        min = -40f,
        max = 100f,
        unit = "°C",
        description = "Temperature of incoming charge air",
        responseBytes = 1
    )

    val O2_VOLT_FRONT = PidDefinition(
        mode = "01",
        pid = "14",
        name = "O2 Sensor Bank 1 Sensor 1",
        shortLabel = "O2 Front",
        equation = "A * 0.005",
        min = 0f,
        max = 1.2f,
        unit = "V",
        description = "Upstream lambda sensor cycling between lean and rich",
        responseBytes = 2
    )

    val O2_VOLT_REAR = PidDefinition(
        mode = "01",
        pid = "15",
        name = "O2 Sensor Bank 1 Sensor 2",
        shortLabel = "O2 Rear",
        equation = "A * 0.005",
        min = 0f,
        max = 1.2f,
        unit = "V",
        description = "Downstream post-catalytic converter monitor sensor",
        responseBytes = 2
    )

    val BATTERY_VOLTAGE = PidDefinition(
        mode = "01",
        pid = "42",
        name = "Control Module Voltage",
        shortLabel = "Batt V",
        equation = "((A * 256) + B) / 1000",
        min = 0f,
        max = 18f,
        unit = "V",
        description = "Direct vehicle battery charging voltage",
        responseBytes = 2
    )

    val FUEL_LEVEL = PidDefinition(
        mode = "01",
        pid = "2F",
        name = "Fuel Tank Level",
        shortLabel = "Fuel",
        equation = "A * 100 / 255",
        min = 0f,
        max = 100f,
        unit = "%",
        description = "Remaining fuel level in tank",
        responseBytes = 1
    )

    val BAROMETRIC_PRESSURE = PidDefinition(
        mode = "01",
        pid = "33",
        name = "Barometric Pressure",
        shortLabel = "Baro",
        equation = "A",
        min = 60f,
        max = 115f,
        unit = "kPa",
        description = "Atmospheric ambient pressure",
        responseBytes = 1
    )

    val ALL_STANDARD_PIDS = listOf(
        RPM, SPEED, COOLANT_TEMP, THROTTLE_POS, ENGINE_LOAD,
        MAF, MAP, TIMING_ADVANCE, STFT_B1, LTFT_B1, INTAKE_TEMP,
        O2_VOLT_FRONT, O2_VOLT_REAR, BATTERY_VOLTAGE, FUEL_LEVEL, BAROMETRIC_PRESSURE
    )

    val FAST_POLL_PIDS = listOf(RPM, SPEED, THROTTLE_POS, ENGINE_LOAD)
    val MEDIUM_POLL_PIDS = listOf(MAP, MAF, TIMING_ADVANCE, STFT_B1)
    val SLOW_POLL_PIDS = listOf(COOLANT_TEMP, INTAKE_TEMP, LTFT_B1, O2_VOLT_FRONT, O2_VOLT_REAR, FUEL_LEVEL, BAROMETRIC_PRESSURE)

    /** Torque-style dashboard rotation: gauges read these PIDs, not the full OEM catalog. */
    val GAUGE_POLL_PIDS = listOf(
        RPM, SPEED, COOLANT_TEMP, THROTTLE_POS, ENGINE_LOAD,
        MAF, MAP, STFT_B1, LTFT_B1, TIMING_ADVANCE, INTAKE_TEMP,
        O2_VOLT_FRONT, O2_VOLT_REAR, BATTERY_VOLTAGE
    )

    fun findByPid(pid: String): PidDefinition? {
        val clean = pid.uppercase().replace(" ", "")
        return ALL_STANDARD_PIDS.firstOrNull { it.pid == clean }
    }
}
