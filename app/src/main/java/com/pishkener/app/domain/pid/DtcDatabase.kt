package com.pishkener.app.domain.pid

import com.pishkener.app.core.model.DtcCategory
import com.pishkener.app.core.model.Severity

data class DtcDefinition(
    val code: String,
    val category: DtcCategory,
    val standardTitle: String,
    val technicalExplanation: String,
    val severityLevel: Severity,
    val commonCauses: List<String> = emptyList(),
    val commonSymptoms: List<String> = emptyList()
)

object DtcDatabase {

    private val DATABASE = listOf(
        DtcDefinition(
            code = "P0171",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "System Too Lean (Bank 1)",
            technicalExplanation = "ECU has added maximum positive fuel trim (+20% or more) because the front oxygen sensor detects excess unmetered air or inadequate fuel delivery in Bank 1.",
            severityLevel = Severity.MEDIUM,
            commonCauses = listOf("Intake manifold gasket vacuum leak", "Dirty or failing Karman-Vortex MAF sensor", "Low fuel pressure / clogged fuel filter", "Faulty PCV valve hose"),
            commonSymptoms = listOf("Stumbling upon throttle tip-in", "Rough erratic idle", "Decreased fuel economy")
        ),
        DtcDefinition(
            code = "P0172",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "System Too Rich (Bank 1)",
            technicalExplanation = "ECU has reached the negative fuel trim boundary (-20%) to compensate for excess fuel or insufficient charge air in Bank 1.",
            severityLevel = Severity.MEDIUM,
            commonCauses = listOf("Leaking fuel injector", "Failing fuel pressure regulator diaphragm", "Restricted air filter", "Contaminated engine oil with gasoline"),
            commonSymptoms = listOf("Black exhaust smoke", "Strong gasoline odor", "Fouled spark plugs")
        ),
        DtcDefinition(
            code = "P0300",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "Random / Multiple Cylinder Misfire Detected",
            technicalExplanation = "Crankshaft position sensor detected irregular rotational acceleration indicating combustion failure across multiple cylinders.",
            severityLevel = Severity.CRITICAL,
            commonCauses = listOf("Worn spark plugs or ignition wires", "Faulty waste-spark ignition pack (Galant 4G64)", "Low fuel pressure", "EGR valve stuck open"),
            commonSymptoms = listOf("Severe engine shudder under load", "Flashing Check Engine Light (Catalyst damage imminent)", "Loss of acceleration")
        ),
        DtcDefinition(
            code = "P0420",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "Catalytic Converter System Efficiency Below Threshold (Bank 1)",
            technicalExplanation = "Rear downstream oxygen sensor switching frequency mirrors the front upstream oxygen sensor, proving the catalytic converter is failing to store oxygen and reduce emissions.",
            severityLevel = Severity.LOW,
            commonCauses = listOf("Aged or chemically poisoned catalytic converter substrate", "Exhaust leak near rear O2 sensor", "Downstream O2 sensor circuit degradation"),
            commonSymptoms = listOf("Check Engine Light illumination with no immediate drivability symptom")
        ),
        DtcDefinition(
            code = "P0100",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "Mass or Volume Air Flow Circuit Malfunction",
            technicalExplanation = "Air flow sensor signal frequency or voltage is outside allowable operating limits (frequent on 2000 Galant with dirty Karman mirror or broken connector harness).",
            severityLevel = Severity.CRITICAL,
            commonCauses = listOf("Dirty optical Karman-Vortex sensor mirror", "Damaged wiring harness Pin 3/Pin 4", "ECU baro sensor failure"),
            commonSymptoms = listOf("Engine stalls immediately after starting", "Limp mode (RPM limited to 2500)", "Very rich exhaust")
        ),
        DtcDefinition(
            code = "P0505",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "Idle Air Control System Malfunction",
            technicalExplanation = "Actual engine idle speed deviates significantly from target RPM despite maximum stepper motor correction (notorious on Mitsubishi 4G64 with shorted IAC stepper coils).",
            severityLevel = Severity.MEDIUM,
            commonCauses = listOf("Burned stepper motor coil (normal resistance: 28-33 ohms)", "Carbon buildup around throttle bore and plunger", "Blown ECU driver chip (MD1805)"),
            commonSymptoms = listOf("Engine stalls when coming to a stop", "Stalls when Air Conditioning turns on", "Idle surges between 1000 and 1800 RPM")
        ),
        DtcDefinition(
            code = "P0325",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "Knock Sensor 1 Circuit Malfunction (Bank 1)",
            technicalExplanation = "Piezoelectric knock sensor circuit open, shorted, or sending out-of-range acoustic voltage.",
            severityLevel = Severity.MEDIUM,
            commonCauses = listOf("Cracked knock sensor housing (under intake manifold)", "Rodent damage to sub-harness", "Corroded terminal connector"),
            commonSymptoms = listOf("Sluggish acceleration", "Retarded spark timing under heavy load")
        ),
        DtcDefinition(
            code = "P0705",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "Transmission Range Sensor Circuit Malfunction (PRNDL Input)",
            technicalExplanation = "INVECS-II automatic transmission control module receives invalid or conflicting neutral safety switch positions.",
            severityLevel = Severity.MEDIUM,
            commonCauses = listOf("Misadjusted transmission range switch on shift lever", "Corroded transmission inhibitor switch"),
            commonSymptoms = listOf("No starter crank", "Fails to engage 4th gear overdrive")
        ),
        DtcDefinition(
            code = "P0740",
            category = DtcCategory.POWERTRAIN,
            standardTitle = "Torque Converter Clutch Circuit Malfunction",
            technicalExplanation = "PCM detected discrepancy between turbine speed sensor and engine RPM while torque converter lockup solenoid was commanded 100% active.",
            severityLevel = Severity.CRITICAL,
            commonCauses = listOf("Burnt torque converter friction lining", "Stuck TCC lockup solenoid valve", "Overheated transmission fluid"),
            commonSymptoms = listOf("Excess transmission temperature", "High engine RPM on highway cruise (failure to lock up)")
        )
    )

    fun lookup(dtcCode: String): DtcDefinition {
        val clean = dtcCode.uppercase().replace(" ", "").trim()
        val match = DATABASE.firstOrNull { it.code == clean }
        if (match != null) return match

        // Generic fallback decoder based on standard SAE J1979 prefix rules
        val category = when {
            clean.startsWith("P") -> DtcCategory.POWERTRAIN
            clean.startsWith("C") -> DtcCategory.CHASSIS
            clean.startsWith("B") -> DtcCategory.BODY
            clean.startsWith("U") -> DtcCategory.NETWORK
            else -> DtcCategory.POWERTRAIN
        }
        return DtcDefinition(
            code = clean,
            category = category,
            standardTitle = "Diagnostic Fault Code $clean",
            technicalExplanation = "Vehicle Electronic Control Module reported a fault condition registered in on-board diagnostic memory.",
            severityLevel = Severity.MEDIUM
        )
    }
}
