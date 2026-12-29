package com.pishkener.app.core.model

import kotlinx.serialization.Serializable

enum class SessionType {
    QUICK_SCAN,
    LIVE_MONITOR,
    DRIVE_TEST,
    EMISSIONS
}

enum class DtcCategory {
    POWERTRAIN,   // P0xxx, P1xxx, P2xxx, P3xxx
    CHASSIS,      // C0xxx, C1xxx
    BODY,         // B0xxx, B1xxx
    NETWORK       // U0xxx, U1xxx
}

enum class DtcState {
    CONFIRMED,
    PENDING,
    PERMANENT
}

enum class Severity {
    LOW,
    MEDIUM,
    CRITICAL,
    DRIVE_NOT_RECOMMENDED
}

enum class HealthGrade {
    EXCELLENT,
    GOOD,
    NEEDS_ATTENTION,
    FAILED
}

enum class TransportType {
    MOCK,
    BLUETOOTH_SPP,
    BLE_UART,
    USB_SERIAL,
    WIFI_TCP
}

enum class PollingProfile(
    val labelKey: String,
    val subtitleKey: String,
    val label: String,
    val subtitle: String,
    val fastDelayMs: Long,
    val liveTimeoutMs: Long,
    val allowMultiPid: Boolean
) {
    REALTIME("polling_profile.realtime_label", "polling_profile.realtime_subtitle", "Realtime", "Lowest latency · CAN multi-PID", 0L, 2_000L, true),
    BALANCED("polling_profile.balanced_label", "polling_profile.balanced_subtitle", "Balanced", "Smooth refresh · lower bus load", 25L, 2_500L, true),
    COMPATIBILITY("polling_profile.compatibility_label", "polling_profile.compatibility_subtitle", "Compat", "Single-PID for clone adapters", 60L, 3_500L, false)
}

enum class PollingFocus {
    DASHBOARD_DRIVE,
    DASHBOARD_FUEL_AIR,
    DASHBOARD_ALL,
    DRIVE_TEST,
    HUD,
    BACKGROUND
}

sealed interface ObdConnectionState {
    data object Disconnected : ObdConnectionState
    data class Connecting(val step: String, val targetLabel: String = "") : ObdConnectionState
    data class Connected(
        val transport: TransportType,
        val adapterName: String,
        val protocolName: String,
        val isEcuResponding: Boolean = true
    ) : ObdConnectionState
    data class Error(val message: String, val canRetry: Boolean = true) : ObdConnectionState
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM
}

enum class DifficultyLevel {
    DIY_EASY,
    DIY_INTERMEDIATE,
    PROFESSIONAL_SHOP
}

enum class UrgencyLevel {
    IMMEDIATE,
    NEXT_SERVICE,
    MONITOR
}

@Serializable
data class CostEstimate(
    val minUsd: Double,
    val maxUsd: Double
)

@Serializable
data class PartSpec(
    val partName: String,
    val oemPartNumber: String? = null,
    val estimatedPriceUsd: Double,
    val replacementUrgency: UrgencyLevel = UrgencyLevel.NEXT_SERVICE
)

@Serializable
data class RepairStep(
    val stepNumber: Int,
    val title: String,
    val instruction: String,
    val toolsRequired: List<String> = emptyList(),
    val torqueSpecs: String? = null,
    val estimatedMinutes: Int = 30
)

@Serializable
data class AIDiagnosisResponse(
    val overallHealthScore: Int,
    val executiveSummary: String,
    val rootCauseAnalysis: String,
    val confidenceScore: Double = 0.95,
    val primaryComponentFailure: String,
    val stepByStepRepairGuide: List<RepairStep> = emptyList(),
    val partsRequired: List<PartSpec> = emptyList(),
    val estimatedCostUsd: CostEstimate = CostEstimate(50.0, 150.0),
    val difficultyRating: DifficultyLevel = DifficultyLevel.DIY_INTERMEDIATE,
    val safetyWarnings: List<String> = emptyList()
)

data class PidDefinition(
    val mode: String,
    val pid: String,
    val name: String,
    val shortLabel: String,
    val equation: String,
    val min: Float,
    val max: Float,
    val unit: String,
    val description: String = "",
    val isCustom: Boolean = false,
    val responseBytes: Int = 1
)

data class LiveSensorValue(
    val pid: String,
    val label: String,
    val value: Float,
    val unit: String,
    val min: Float,
    val max: Float,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class StepStatus {
    PENDING,
    RUNNING,
    PASSED,
    FAILED
}

data class ConnectionStepResult(
    val title: String,
    val status: StepStatus,
    val details: String
)

data class ObdConnectionHealth(
    val isSocketConnected: Boolean = false,
    val adapterVersion: String = "Not Connected",
    val protocolName: String = "None",
    val batteryVoltage: String = "--.-V",
    val isEcuResponding: Boolean = false,
    val roundTripTimeMs: Long = 0L,
    val queriesPerSecond: Float = 0f,
    val pollModeLabel: String = "Idle",
    val supportedPidCount: Int = 0,
    val droppedFrames: Int = 0,
    val lastError: String? = null,
    val diagnosticSteps: List<ConnectionStepResult> = emptyList()
)

data class BluetoothDeviceInfo(
    val name: String,
    val address: String,
    val isLikelyObd: Boolean
)

data class CarLogSummary(
    val sessionId: Long,
    val vehicleId: Long,
    val vehicleYear: Int,
    val vehicleMake: String,
    val vehicleModel: String,
    val vehicleTrim: String,
    val vehicleEngine: String,
    val protocolUsed: String,
    val adapterName: String,
    val sessionType: SessionType,
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val formattedDate: String,
    val carDisplayTitle: String,
    val testTypeLabel: String,
    val dtcCodes: List<String> = emptyList(),
    val driveTestScore: Int? = null,
    val driveTestStepsPassed: Int? = null,
    val driveTestTotalSteps: Int? = null,
    val driveTestGrades: String? = null,
    val driveTestAnomalies: List<String> = emptyList(),
    val telemetryPointCount: Int = 0,
    val telemetrySummary: String = "",
    val knowledgeReport: String = ""
)


