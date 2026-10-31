package com.pishkener.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.pishkener.app.core.model.DtcCategory
import com.pishkener.app.core.model.DtcState
import com.pishkener.app.core.model.MessageRole
import com.pishkener.app.core.model.SessionType
import com.pishkener.app.core.model.Severity

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val make: String,                         // "Mitsubishi"
    val model: String,                        // "Galant"
    val year: Int,                            // 2000
    val trim: String,                         // "ES"
    val engineDisplacementLiters: Double,     // 2.4
    val engineCode: String,                   // "4G64 SOHC 16V"
    val vin: String? = null,
    val preferredProtocol: String? = "ISO 9141-2",
    val targetHeader: String? = "686AF1",
    val customInitCommands: String? = "ATSP3\nATIB10\nATSH 686AF1",
    val curbWeightKg: Double = 1420.0,
    val frontalAreaSqMeters: Double = 2.18,
    val dragCoefficient: Double = 0.31,
    val volumetricEfficiencyPct: Double = 82.0,
    val fuelType: String = "GASOLINE",
    val fuelTankCapacityLiters: Double = 64.0,
    val boostAdjustmentPsi: Double = 14.7,
    val isDefault: Boolean = true,
    val notes: String? = null,
    val createdEpochMs: Long = System.currentTimeMillis()
)

enum class CommandCategory {
    LIVE_PID,            // Live telemetry monitoring PID
    DTC_READ,            // Diagnostic trouble code reading (Mode 03, Mode 07, Mode 0A, OEM)
    DTC_CLEAR,           // Trouble code and MIL clearing (Mode 04, OEM Clear)
    ECU_RESET,           // Adaptive memory, idle relearn, fuel trim reset
    ACTUATOR_TEST,       // Bi-directional component actuation (relays, valves, fans)
    CYLINDER_CUT,        // Cylinder power balance injector/spark kill
    INITIALIZATION       // ELM327 initialization strings and AT headers
}

@Entity(
    tableName = "vehicle_commands",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["vehicleId"]),
        Index(value = ["category"]),
        Index(value = ["isGeneral"])
    ]
)
data class VehicleCommandEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long? = null,              // null if general OBD-II command
    val isGeneral: Boolean = false,           // true for standard SAE J1979 commands
    val category: CommandCategory,
    val commandKey: String,                   // e.g. "fuel_pump", "reset_fuel_trims", "010C"
    val name: String,                         // e.g. "Fuel Pump Relay Priming"
    val description: String,                  // Detailed description
    val commandHex: String,                   // e.g. "30 01 01", "04", "010C"
    val mode: String? = null,                 // e.g. "01", "30", "A0"
    val pid: String? = null,                  // e.g. "0C", "1C"
    val equation: String? = null,             // e.g. "((A*256)+B)/4"
    val unit: String? = null,                 // e.g. "RPM", "%", "°C"
    val minValue: Float? = null,
    val maxValue: Float? = null,
    val warningThreshold: Float? = null,
    val dangerThreshold: Float? = null,
    val safetyWarning: String? = null,        // e.g. "Engine must be OFF with ignition ON"
    val timeoutMs: Long = 2000,
    val isSupported: Boolean = true,          // if false, feature is disabled for this car profile
    val researchSource: String? = null,       // citation when command came from AI / leaked docs search
    val isAiUnverified: Boolean = false       // true = AI-sourced hex; treat as dangerous until validated
)

@Entity(
    tableName = "ecu_tuning_profiles",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["vehicleId"])]
)
data class EcuTuningProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val name: String,
    val profileType: String,
    val description: String,
    val commandStepsJson: String,
    val researchSource: String? = null,
    val isAiUnverified: Boolean = true,
    val safetyWarning: String? = null,
    val expectedEffect: String? = null,
    val createdEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "scan_sessions",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["vehicleId"]), Index(value = ["startTimeMs"])]
)
data class ScanSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val startTimeMs: Long = System.currentTimeMillis(),
    val endTimeMs: Long? = null,
    val sessionType: SessionType = SessionType.LIVE_MONITOR,
    val adapterName: String = "OBD-II Adapter",
    val adapterFirmware: String? = "ELM327",
    val protocolUsed: String? = "ISO 9141-2 (5 baud init)",
    val milActive: Boolean = false,
    val confirmedDtcCount: Int = 0,
    val pendingDtcCount: Int = 0,
    val permanentDtcCount: Int = 0,
    val distanceTraveledKm: Double = 0.0,
    val fuelConsumedLiters: Double = 0.0
)

@Entity(
    tableName = "dtc_records",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"]), Index(value = ["dtcCode"])]
)
data class DTCRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val dtcCode: String,
    val category: DtcCategory,
    val state: DtcState,
    val standardTitle: String,
    val technicalExplanation: String,
    val severityLevel: Severity,
    val detectedEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "freeze_frames",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class FreezeFrameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val triggeringDtc: String,
    val engineRpm: Double,
    val vehicleSpeedKph: Double,
    val coolantTempC: Double,
    val calculatedLoadPct: Double,
    val shortTermFuelTrimB1: Double,
    val longTermFuelTrimB1: Double,
    val intakePressureKpa: Double,
    val rawPayloadHex: String,
    val capturedEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "drive_test_sessions",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class DriveTestSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val vehicleId: Long,
    val startTimeMs: Long = System.currentTimeMillis(),
    val endTimeMs: Long? = null,
    val isCompleted: Boolean = false,
    val overallScore: Int = 0,
    val completedStepsCount: Int = 0,
    val engineHealthGrade: String = "EXCELLENT",
    val transmissionHealthGrade: String = "GOOD",
    val emissionsReadinessGrade: String = "PASSED"
)

@Entity(
    tableName = "drive_test_steps",
    foreignKeys = [
        ForeignKey(
            entity = DriveTestSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["testSessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["testSessionId"])]
)
data class DriveTestStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val testSessionId: Long,
    val stepIndex: Int,
    val stepKey: String,
    val stepTitle: String,
    val targetDurationSeconds: Int,
    val actualElapsedSeconds: Int = 0,
    val isAutoChecked: Boolean = false,
    val checkmarkTimestampMs: Long? = null,
    val stepPassed: Boolean = false,
    val anomalyDetected: Boolean = false,
    val anomalyNotes: String? = null
)

@Entity(
    tableName = "telemetry_points",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sessionId", "timestampMs"]),
        Index(value = ["timestampMs"])
    ]
)
data class TelemetryPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestampMs: Long = System.currentTimeMillis(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val speedKph: Float,
    val engineRpm: Float,
    val coolantTempC: Float,
    val throttlePositionPct: Float,
    val calculatedLoadPct: Float,
    val mafAirflowGps: Float? = null,
    val mapPressureKpa: Float? = null,
    val timingAdvanceDeg: Float? = null,
    val stftB1: Float? = null,
    val ltftB1: Float? = null,
    val o2VoltageFront: Float? = null,
    val batteryVoltage: Float,
    val horsepowerEstimate: Float? = null,
    val torqueEstimateNm: Float? = null,
    val customPidsJson: String? = null
)

@Entity(
    tableName = "ai_reports",
    foreignKeys = [
        ForeignKey(
            entity = ScanSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class AIReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val generatedEpochMs: Long = System.currentTimeMillis(),
    val overallHealthScore: Int,
    val executiveSummary: String,
    val rootCauseMarkdown: String,
    val repairStepsJson: String,
    val estimatedCostUsdMin: Double,
    val estimatedCostUsdMax: Double,
    val difficultyRating: String,
    val partsRequiredJson: String
)

@Entity(
    tableName = "ai_chat_messages",
    indices = [
        Index(value = ["conversationId"]),
        Index(value = ["sessionId"]),
        Index(value = ["timestampMs"])
    ]
)
data class AIChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: String = "general",
    val sessionId: Long? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val role: MessageRole,
    val messageText: String,
    val referencedPidsJson: String? = null
)

/**
 * Single-row table holding the in-progress 10-minute drive test so it survives app restarts,
 * process death and Bluetooth drops. The row is deleted once the log is saved or the user resets.
 */
@Entity(tableName = "drive_test_progress")
data class DriveTestProgressEntity(
    @PrimaryKey val id: Int = 1,
    val snapshotJson: String,
    val updatedMs: Long = System.currentTimeMillis()
)
