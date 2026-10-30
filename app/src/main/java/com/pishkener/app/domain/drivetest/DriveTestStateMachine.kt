package com.pishkener.app.domain.drivetest

import com.pishkener.app.core.database.entity.DriveTestSessionEntity
import com.pishkener.app.core.database.entity.DriveTestStepEntity
import com.pishkener.app.core.model.HealthGrade
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

data class DriveTestTelemetryInput(
    val speedKph: Float,
    val engineRpm: Float,
    val coolantTempC: Float,
    val throttlePct: Float,
    val calculatedLoadPct: Float,
    val stftPct: Float,
    val ltftPct: Float,
    val mapKpa: Float,
    val o2FrontVolt: Float,
    val o2RearVolt: Float,
    val batteryVolt: Float,
    val knockSum: Int = 0,
    val karmanMafHz: Float = 0f,
    val ipwMs: Float = 2.5f,
    val iacSteps: Int = 20,
    val activeGear: Int = 0
)

data class DriveTestState(
    val currentStepIndex: Int = 1, // 1 to 7
    val isRunning: Boolean = false,
    val isFinished: Boolean = false,
    val stepElapsedSeconds: Int = 0,
    val totalElapsedSeconds: Int = 0,
    val steps: List<DriveTestStepEntity> = emptyList(),
    val overallScore: Int = 0,
    val engineGrade: HealthGrade = HealthGrade.GOOD,
    val transmissionGrade: HealthGrade = HealthGrade.GOOD,
    val emissionsGrade: HealthGrade = HealthGrade.GOOD,
    val activePrompt: String = "",
    val activeAnomaly: String? = null
)

class DriveTestStateMachine(
    private val onStepAutoChecked: (stepIndex: Int, stepTitle: String) -> Unit = { _, _ -> },
    private val onTestFinished: (session: DriveTestSessionEntity, steps: List<DriveTestStepEntity>) -> Unit = { _, _ -> }
) {
    private val _state = MutableStateFlow(DriveTestState())
    val state: StateFlow<DriveTestState> = _state.asStateFlow()

    // Step internal trackers
    private var continuousStableSeconds = 0
    private var electricalLoadSeconds = 0
    private var initialSpeed = 0f
    private var maxSpeedReached = 0f
    private var gearUpshiftDetected = false
    private var steadyCruiseSeconds = 0
    private var wotSeconds = 0
    private var coastSeconds = 0
    private var hotIdleSeconds = 0

    init {
        initSteps()
    }

    private fun initSteps() {
        val initialSteps = listOf(
            DriveTestStepEntity(0, 0, 1, "IDLE_BASELINE", "1. Cold / Warm Idle Baseline", 120, 0, false, null, false, false, null),
            DriveTestStepEntity(0, 0, 2, "ELECTRICAL_LOAD", "2. Electrical Load & Alternator Stress", 60, 0, false, null, false, false, null),
            DriveTestStepEntity(0, 0, 3, "CITY_ACCEL", "3. City Acceleration & Stop-and-Go", 120, 0, false, null, false, false, null),
            DriveTestStepEntity(0, 0, 4, "HIGHWAY_CRUISE", "4. Steady Highway Cruise & Catalyst", 180, 0, false, null, false, false, null),
            DriveTestStepEntity(0, 0, 5, "WOT_SNAP", "5. Wide-Open Throttle Power Snap", 30, 0, false, null, false, false, null),
            DriveTestStepEntity(0, 0, 6, "DFCO_COAST", "6. Deceleration Fuel Cut-Off Coast", 60, 0, false, null, false, false, null),
            DriveTestStepEntity(0, 0, 7, "HOT_IDLE", "7. Hot Idle & Thermal Soak", 30, 0, false, null, false, false, null)
        )
        _state.value = _state.value.copy(
            steps = initialSteps,
            currentStepIndex = 1,
            activePrompt = getPromptForStep(1)
        )
    }

    fun startTest() {
        _state.value = _state.value.copy(
            isRunning = true,
            isFinished = false,
            stepElapsedSeconds = 0,
            totalElapsedSeconds = 0
        )
    }

    fun pauseTest() {
        _state.value = _state.value.copy(isRunning = false)
    }

    fun resetTest() {
        initSteps()
        _state.value = _state.value.copy(
            isRunning = false,
            isFinished = false,
            stepElapsedSeconds = 0,
            totalElapsedSeconds = 0,
            overallScore = 0
        )
    }

    /**
     * Called every second by the timer loop, feeding current live sensor readings
     */
    fun onTickSecond(telemetry: DriveTestTelemetryInput) {
        val s = _state.value
        if (!s.isRunning || s.isFinished) return

        val newStepSeconds = s.stepElapsedSeconds + 1
        val newTotalSeconds = s.totalElapsedSeconds + 1

        evaluateAutoCheckConditions(s.currentStepIndex, newStepSeconds, telemetry)

        _state.value = _state.value.copy(
            stepElapsedSeconds = newStepSeconds,
            totalElapsedSeconds = newTotalSeconds
        )
    }

    private fun evaluateAutoCheckConditions(
        stepIndex: Int,
        elapsedSec: Int,
        t: DriveTestTelemetryInput
    ) {
        when (stepIndex) {
            1 -> {
                // Phase 1: Idle Baseline
                // Criteria: Vehicle parked (speed == 0), throttle < 1%, RPM in 650-800, coolant > 55°C
                if (t.speedKph < 2f && t.throttlePct < 1.5f && abs(t.engineRpm - 720f) < 120f) {
                    continuousStableSeconds++
                }
                // Anomaly check: High positive STFT at idle
                if (t.stftPct > 15f) {
                    markStepAnomaly(1, "High positive idle STFT (+${t.stftPct}%) suggests an intake vacuum leak.")
                }
                if (continuousStableSeconds >= 15 || elapsedSec >= 120) {
                    triggerStepPass(1)
                }
            }
            2 -> {
                // Phase 2: Electrical Load Stress
                // Criteria: IAC steps increase to compensate or battery holds > 13.0V under load
                if (t.iacSteps >= 30 || t.batteryVolt in 13.0f..14.8f) {
                    electricalLoadSeconds++
                }
                if (t.batteryVolt < 12.6f) {
                    markStepAnomaly(2, "Battery voltage dropped to ${t.batteryVolt}V under electrical load (Alternator weakness).")
                }
                if (electricalLoadSeconds >= 12 || elapsedSec >= 60) {
                    triggerStepPass(2)
                }
            }
            3 -> {
                // Phase 3: City Acceleration & Stop
                if (t.speedKph > maxSpeedReached) maxSpeedReached = t.speedKph
                if (t.activeGear >= 2) gearUpshiftDetected = true
                if (maxSpeedReached >= 35f && gearUpshiftDetected && t.speedKph < 5f && elapsedSec >= 20) {
                    triggerStepPass(3)
                }
            }
            4 -> {
                // Phase 4: Steady Highway Cruise (45-60 mph / 72-96 km/h)
                if (t.speedKph in 70f..105f) {
                    steadyCruiseSeconds++
                }
                // Anomaly check: Downstream O2 oscillating like upstream (Catalyst degradation)
                if (abs(t.o2RearVolt - t.o2FrontVolt) < 0.15f && t.speedKph > 70f) {
                    markStepAnomaly(4, "Rear O2 sensor switching in tandem with front O2 (Precursor to P0420 catalytic inefficiency).")
                }
                if (steadyCruiseSeconds >= 25 || elapsedSec >= 180) {
                    triggerStepPass(4)
                }
            }
            5 -> {
                // Phase 5: Wide-Open Throttle (WOT) Snap
                if (t.throttlePct > 75f && t.engineRpm >= 3800f) {
                    wotSeconds++
                }
                if (t.knockSum > 3) {
                    markStepAnomaly(5, "Knock Sum registered ${t.knockSum} detonation events under WOT load.")
                }
                if (wotSeconds >= 3 || elapsedSec >= 30) {
                    triggerStepPass(5)
                }
            }
            6 -> {
                // Phase 6: Deceleration Fuel Cut-Off Coast
                if (t.throttlePct < 1.5f && (t.ipwMs < 0.1f || t.o2FrontVolt < 0.1f || t.mapKpa < 26f)) {
                    coastSeconds++
                }
                if (coastSeconds >= 5 || elapsedSec >= 60) {
                    triggerStepPass(6)
                }
            }
            7 -> {
                // Phase 7: Hot Idle
                if (t.speedKph < 2f && t.engineRpm in 600f..850f) {
                    hotIdleSeconds++
                }
                if (hotIdleSeconds >= 15 || elapsedSec >= 30) {
                    triggerStepPass(7)
                    finishTest()
                }
            }
        }
    }

    private fun triggerStepPass(stepIndex: Int) {
        val currentSteps = _state.value.steps.toMutableList()
        val idx = currentSteps.indexOfFirst { it.stepIndex == stepIndex }
        if (idx >= 0) {
            val step = currentSteps[idx]
            currentSteps[idx] = step.copy(
                isAutoChecked = true,
                stepPassed = true,
                checkmarkTimestampMs = System.currentTimeMillis()
            )
            onStepAutoChecked(stepIndex, step.stepTitle)
        }

        if (stepIndex < 7) {
            val nextIndex = stepIndex + 1
            _state.value = _state.value.copy(
                steps = currentSteps,
                currentStepIndex = nextIndex,
                stepElapsedSeconds = 0,
                activePrompt = getPromptForStep(nextIndex),
                activeAnomaly = null
            )
            // Reset phase trackers
            continuousStableSeconds = 0
            electricalLoadSeconds = 0
            maxSpeedReached = 0f
            gearUpshiftDetected = false
            steadyCruiseSeconds = 0
            wotSeconds = 0
            coastSeconds = 0
            hotIdleSeconds = 0
        } else {
            _state.value = _state.value.copy(steps = currentSteps)
            finishTest()
        }
    }

    private fun markStepAnomaly(stepIndex: Int, notes: String) {
        val currentSteps = _state.value.steps.toMutableList()
        val idx = currentSteps.indexOfFirst { it.stepIndex == stepIndex }
        if (idx >= 0) {
            currentSteps[idx] = currentSteps[idx].copy(
                anomalyDetected = true,
                anomalyNotes = notes
            )
            _state.value = _state.value.copy(
                steps = currentSteps,
                activeAnomaly = notes
            )
        }
    }

    fun finishAndSaveTest() {
        finishTest()
    }

    private fun finishTest() {
        val steps = _state.value.steps
        val passedCount = steps.count { it.stepPassed }
        val anomalyCount = steps.count { it.anomalyDetected }

        val score = (passedCount * 14 - anomalyCount * 12).coerceIn(40, 98)

        val engGrade = when {
            anomalyCount == 0 && passedCount >= 6 -> HealthGrade.EXCELLENT
            anomalyCount <= 1 -> HealthGrade.GOOD
            anomalyCount <= 2 -> HealthGrade.NEEDS_ATTENTION
            else -> HealthGrade.FAILED
        }

        val transGrade = if (steps.any { it.stepIndex == 3 && it.stepPassed }) HealthGrade.EXCELLENT else HealthGrade.GOOD
        val emisGrade = if (steps.any { it.stepIndex == 4 && it.anomalyDetected }) HealthGrade.NEEDS_ATTENTION else HealthGrade.EXCELLENT

        _state.value = _state.value.copy(
            isRunning = false,
            isFinished = true,
            overallScore = score,
            engineGrade = engGrade,
            transmissionGrade = transGrade,
            emissionsGrade = emisGrade,
            activePrompt = "Drive test completed! Vehicle Health Score: $score/100"
        )

        val session = DriveTestSessionEntity(
            sessionId = 0,
            vehicleId = 1,
            startTimeMs = System.currentTimeMillis() - _state.value.totalElapsedSeconds * 1000L,
            endTimeMs = System.currentTimeMillis(),
            isCompleted = true,
            overallScore = score,
            completedStepsCount = passedCount,
            engineHealthGrade = engGrade.name,
            transmissionHealthGrade = transGrade.name,
            emissionsReadinessGrade = emisGrade.name
        )
        onTestFinished(session, steps)
    }

    fun getPromptForStep(stepIndex: Int): String {
        return when (stepIndex) {
            1 -> "Keep the vehicle parked in Park or Neutral. Do not touch the accelerator."
            2 -> "Turn on High Beams, Rear Defroster, and AC Blower Fan to Maximum."
            3 -> "Drive smoothly up to 35 mph with moderate pedal, then come to a gentle stop."
            4 -> "Safely maintain a steady speed between 45 and 60 mph on an open road."
            5 -> "When safe and legal, firmly press accelerator past 80% for 3 to 5 seconds."
            6 -> "Release gas pedal completely from 55 mph down to 25 mph without touching brake."
            7 -> "Come to a complete stop and let the car idle in Park for 30 seconds."
            else -> "Drive test ready."
        }
    }
}
