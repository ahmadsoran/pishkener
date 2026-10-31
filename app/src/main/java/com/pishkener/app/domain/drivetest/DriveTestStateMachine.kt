package com.pishkener.app.domain.drivetest

import com.pishkener.app.core.database.entity.DriveTestSessionEntity
import com.pishkener.app.core.database.entity.DriveTestStepEntity
import com.pishkener.app.core.model.HealthGrade
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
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

enum class DriveTestStatus { IDLE, RUNNING, PAUSED, COMPLETED }

data class DriveTestState(
    val status: DriveTestStatus = DriveTestStatus.IDLE,
    val currentStepIndex: Int = 1, // 1..7
    val stepElapsedSeconds: Int = 0,
    val totalElapsedSeconds: Int = 0,
    val steps: List<DriveTestStepEntity> = emptyList(),
    val overallScore: Int = 0,
    val engineGrade: HealthGrade = HealthGrade.GOOD,
    val transmissionGrade: HealthGrade = HealthGrade.GOOD,
    val emissionsGrade: HealthGrade = HealthGrade.GOOD,
    val activePrompt: String = "",
    val activeAnomaly: String? = null,
    /** Why the test is paused (connection lost, app restart, user). Null when running or idle. */
    val pauseReason: String? = null,
    /** True once the finished test has been written to the SQLite log history. */
    val logSaved: Boolean = false,
    val completedEarly: Boolean = false,
    val startedAtMs: Long = 0L,
    /** Scan session that receives telemetry while the test runs (0 = none yet). */
    val scanSessionId: Long = 0L,
    val vehicleId: Long = 0L
) {
    val isRunning: Boolean get() = status == DriveTestStatus.RUNNING
    val isPaused: Boolean get() = status == DriveTestStatus.PAUSED
    val isFinished: Boolean get() = status == DriveTestStatus.COMPLETED
    val isIdle: Boolean get() = status == DriveTestStatus.IDLE
    /** Running or paused: a test is in progress and must not be silently discarded. */
    val isInProgress: Boolean get() = isRunning || isPaused

    val currentStep: DriveTestStepEntity? get() = steps.firstOrNull { it.stepIndex == currentStepIndex }
    val stepTargetSeconds: Int get() = currentStep?.targetDurationSeconds ?: 0
    val stepRemainingSeconds: Int get() = (stepTargetSeconds - stepElapsedSeconds).coerceAtLeast(0)

    val totalPlannedSeconds: Int get() = steps.sumOf { it.targetDurationSeconds }
    val completedStepCount: Int get() = steps.count { it.isAutoChecked }
    val passedStepCount: Int get() = steps.count { it.stepPassed }

    /** 0f..1f overall progress through the planned 10 minutes. */
    val overallProgress: Float
        get() {
            val planned = totalPlannedSeconds
            if (planned == 0) return 0f
            if (isFinished) return 1f
            val done = steps.filter { it.isAutoChecked }.sumOf { it.targetDurationSeconds } +
                if (isInProgress) stepElapsedSeconds.coerceAtMost(stepTargetSeconds) else 0
            return (done.toFloat() / planned).coerceIn(0f, 1f)
        }

    /** Upper bound of the time still needed if every remaining step runs its full countdown. */
    val remainingPlannedSeconds: Int
        get() {
            if (isFinished) return 0
            val future = steps.filter { !it.isAutoChecked && it.stepIndex != currentStepIndex }.sumOf { it.targetDurationSeconds }
            return future + if (isIdle) stepTargetSeconds else stepRemainingSeconds
        }
}

@Serializable
data class DriveStepSnapshot(
    val index: Int,
    val key: String,
    val title: String,
    val targetSeconds: Int,
    val elapsedSeconds: Int = 0,
    val completed: Boolean = false,
    val passed: Boolean = false,
    val completedAtMs: Long? = null,
    val anomaly: Boolean = false,
    val anomalyNotes: String? = null
)

/** Everything required to continue a drive test exactly where it stopped. Stored as JSON in SQLite. */
@Serializable
data class DriveTestSnapshot(
    val status: String,
    val currentStepIndex: Int,
    val stepElapsedSeconds: Int,
    val totalElapsedSeconds: Int,
    val startedAtMs: Long,
    val scanSessionId: Long,
    val vehicleId: Long,
    val logSaved: Boolean,
    val completedEarly: Boolean,
    val pauseReason: String? = null,
    val overallScore: Int = 0,
    val engineGrade: String = HealthGrade.GOOD.name,
    val transmissionGrade: String = HealthGrade.GOOD.name,
    val emissionsGrade: String = HealthGrade.GOOD.name,
    val steps: List<DriveStepSnapshot>,
    val stableSeconds: Int = 0,
    val electricalLoadSeconds: Int = 0,
    val maxSpeedReached: Float = 0f,
    val gearUpshiftDetected: Boolean = false,
    val steadyCruiseSeconds: Int = 0,
    val wotSeconds: Int = 0,
    val coastSeconds: Int = 0,
    val hotIdleSeconds: Int = 0
)

class DriveTestStateMachine(
    private val onPersist: (DriveTestSnapshot) -> Unit = {},
    private val onClearPersisted: () -> Unit = {},
    private val onTestFinished: (session: DriveTestSessionEntity, steps: List<DriveTestStepEntity>) -> Unit = { _, _ -> }
) {
    private val lock = Any()
    private val _state = MutableStateFlow(DriveTestState())
    val state: StateFlow<DriveTestState> = _state.asStateFlow()

    // Step internal trackers (persisted in the snapshot so pause/resume and restarts keep progress)
    private var stableSeconds = 0
    private var electricalLoadSeconds = 0
    private var maxSpeedReached = 0f
    private var gearUpshiftDetected = false
    private var steadyCruiseSeconds = 0
    private var wotSeconds = 0
    private var coastSeconds = 0
    private var hotIdleSeconds = 0

    init {
        _state.value = freshState()
    }

    private fun freshSteps(): List<DriveTestStepEntity> = listOf(
        DriveTestStepEntity(0, 0, 1, "IDLE_BASELINE", "Idle Baseline", 120),
        DriveTestStepEntity(0, 0, 2, "ELECTRICAL_LOAD", "Electrical Load & Alternator", 60),
        DriveTestStepEntity(0, 0, 3, "CITY_ACCEL", "City Acceleration & Stop", 120),
        DriveTestStepEntity(0, 0, 4, "HIGHWAY_CRUISE", "Steady Cruise & Catalyst", 180),
        DriveTestStepEntity(0, 0, 5, "WOT_SNAP", "Wide-Open Throttle Snap", 30),
        DriveTestStepEntity(0, 0, 6, "DFCO_COAST", "Decel Fuel Cut-Off Coast", 60),
        DriveTestStepEntity(0, 0, 7, "HOT_IDLE", "Hot Idle & Thermal Soak", 30)
    )

    private fun freshState() = DriveTestState(
        steps = freshSteps(),
        currentStepIndex = 1,
        activePrompt = getPromptForStep(1)
    )

    private fun resetTrackers() {
        stableSeconds = 0
        electricalLoadSeconds = 0
        maxSpeedReached = 0f
        gearUpshiftDetected = false
        steadyCruiseSeconds = 0
        wotSeconds = 0
        coastSeconds = 0
        hotIdleSeconds = 0
    }

    /** Begins a brand-new test. [scanSessionId] receives telemetry recorded while the test runs. */
    fun startTest(scanSessionId: Long, vehicleId: Long) = synchronized(lock) {
        if (_state.value.isInProgress) return@synchronized
        resetTrackers()
        _state.value = freshState().copy(
            status = DriveTestStatus.RUNNING,
            startedAtMs = System.currentTimeMillis(),
            scanSessionId = scanSessionId,
            vehicleId = vehicleId
        )
        persist()
    }

    fun pauseTest(reason: String? = null) = synchronized(lock) {
        if (!_state.value.isRunning) return@synchronized
        _state.value = _state.value.copy(
            status = DriveTestStatus.PAUSED,
            pauseReason = reason ?: "Paused by you"
        )
        persist()
    }

    fun resumeTest() = synchronized(lock) {
        if (!_state.value.isPaused) return@synchronized
        _state.value = _state.value.copy(status = DriveTestStatus.RUNNING, pauseReason = null)
        persist()
    }

    /** Manual reset: discards progress (and its persisted copy) and returns to a clean idle state. */
    fun resetTest() = synchronized(lock) {
        resetTrackers()
        _state.value = freshState()
        onClearPersisted()
    }

    /** Ends the test now, scoring only the steps that were completed. */
    fun finishEarly() = synchronized(lock) {
        if (!_state.value.isInProgress) return@synchronized
        finishTest(early = true)
    }

    /** Called by the repository after the finished test was written to SQLite. */
    fun markLogSaved() = synchronized(lock) {
        _state.value = _state.value.copy(logSaved = true)
        onClearPersisted()
    }

    fun attachScanSession(scanSessionId: Long) = synchronized(lock) {
        _state.value = _state.value.copy(scanSessionId = scanSessionId)
        if (_state.value.status != DriveTestStatus.IDLE && !_state.value.logSaved) persist()
    }

    /** Restores a persisted test. A test that was running when the app died comes back paused. */
    fun restore(snapshot: DriveTestSnapshot) = synchronized(lock) {
        val savedStatus = runCatching { DriveTestStatus.valueOf(snapshot.status) }.getOrDefault(DriveTestStatus.IDLE)
        if (savedStatus == DriveTestStatus.IDLE) return@synchronized
        stableSeconds = snapshot.stableSeconds
        electricalLoadSeconds = snapshot.electricalLoadSeconds
        maxSpeedReached = snapshot.maxSpeedReached
        gearUpshiftDetected = snapshot.gearUpshiftDetected
        steadyCruiseSeconds = snapshot.steadyCruiseSeconds
        wotSeconds = snapshot.wotSeconds
        coastSeconds = snapshot.coastSeconds
        hotIdleSeconds = snapshot.hotIdleSeconds

        val steps = snapshot.steps.map {
            DriveTestStepEntity(
                id = 0, testSessionId = 0, stepIndex = it.index, stepKey = it.key, stepTitle = it.title,
                targetDurationSeconds = it.targetSeconds, actualElapsedSeconds = it.elapsedSeconds,
                isAutoChecked = it.completed, checkmarkTimestampMs = it.completedAtMs, stepPassed = it.passed,
                anomalyDetected = it.anomaly, anomalyNotes = it.anomalyNotes
            )
        }.ifEmpty { freshSteps() }

        val restoredStatus = if (savedStatus == DriveTestStatus.RUNNING) DriveTestStatus.PAUSED else savedStatus
        _state.value = DriveTestState(
            status = restoredStatus,
            currentStepIndex = snapshot.currentStepIndex.coerceIn(1, 7),
            stepElapsedSeconds = snapshot.stepElapsedSeconds,
            totalElapsedSeconds = snapshot.totalElapsedSeconds,
            steps = steps,
            overallScore = snapshot.overallScore,
            engineGrade = gradeOf(snapshot.engineGrade),
            transmissionGrade = gradeOf(snapshot.transmissionGrade),
            emissionsGrade = gradeOf(snapshot.emissionsGrade),
            activePrompt = if (restoredStatus == DriveTestStatus.COMPLETED) {
                "Drive test completed! Vehicle Health Score: ${snapshot.overallScore}/100"
            } else getPromptForStep(snapshot.currentStepIndex.coerceIn(1, 7)),
            activeAnomaly = steps.firstOrNull { it.stepIndex == snapshot.currentStepIndex }?.anomalyNotes,
            pauseReason = if (savedStatus == DriveTestStatus.RUNNING) "Restored after app restart" else snapshot.pauseReason,
            logSaved = snapshot.logSaved,
            completedEarly = snapshot.completedEarly,
            startedAtMs = snapshot.startedAtMs,
            scanSessionId = snapshot.scanSessionId,
            vehicleId = snapshot.vehicleId
        )
        persist()
    }

    private fun gradeOf(name: String) = runCatching { HealthGrade.valueOf(name) }.getOrDefault(HealthGrade.GOOD)

    /** Called once per second by the telemetry loop while the adapter is connected. */
    fun onTickSecond(telemetry: DriveTestTelemetryInput) = synchronized(lock) {
        val s = _state.value
        if (!s.isRunning) return@synchronized

        val stepElapsed = s.stepElapsedSeconds + 1
        val updatedSteps = s.steps.map {
            if (it.stepIndex == s.currentStepIndex) it.copy(actualElapsedSeconds = stepElapsed) else it
        }
        _state.value = s.copy(
            stepElapsedSeconds = stepElapsed,
            totalElapsedSeconds = s.totalElapsedSeconds + 1,
            steps = updatedSteps
        )

        val criteriaMet = evaluateStep(s.currentStepIndex, stepElapsed, telemetry)
        val target = updatedSteps.first { it.stepIndex == s.currentStepIndex }.targetDurationSeconds
        when {
            criteriaMet -> completeStep(s.currentStepIndex, passed = true)
            stepElapsed >= target -> completeStep(s.currentStepIndex, passed = false)
            else -> persist()
        }
    }

    /** Returns true when the step's pass criteria have been satisfied. */
    private fun evaluateStep(stepIndex: Int, elapsedSec: Int, t: DriveTestTelemetryInput): Boolean {
        when (stepIndex) {
            1 -> {
                // Parked, throttle closed, RPM in a sane idle band for 15 consecutive seconds
                if (t.speedKph < 2f && t.throttlePct < 1.5f && t.engineRpm in 500f..1050f) stableSeconds++ else stableSeconds = 0
                if (t.stftPct > 15f) {
                    markStepAnomaly(1, "High positive idle STFT (+${"%.1f".format(t.stftPct)}%) suggests an intake vacuum leak.")
                }
                return stableSeconds >= 15
            }
            2 -> {
                if (t.iacSteps >= 30 || t.batteryVolt in 13.0f..14.8f) electricalLoadSeconds++
                if (t.batteryVolt > 1f && t.batteryVolt < 12.6f) {
                    markStepAnomaly(2, "Battery voltage dropped to ${"%.1f".format(t.batteryVolt)}V under electrical load (alternator weakness).")
                }
                return electricalLoadSeconds >= 12
            }
            3 -> {
                if (t.speedKph > maxSpeedReached) maxSpeedReached = t.speedKph
                if (t.activeGear >= 2) gearUpshiftDetected = true
                return maxSpeedReached >= 35f && t.speedKph < 5f && elapsedSec >= 20
            }
            4 -> {
                if (t.speedKph in 70f..105f) steadyCruiseSeconds++
                if (t.o2FrontVolt > 0.05f && t.o2RearVolt > 0.05f && abs(t.o2RearVolt - t.o2FrontVolt) < 0.15f && t.speedKph > 70f) {
                    markStepAnomaly(4, "Rear O2 sensor switching in tandem with front O2 (precursor to P0420 catalytic inefficiency).")
                }
                return steadyCruiseSeconds >= 25
            }
            5 -> {
                if (t.throttlePct > 75f && t.engineRpm >= 3800f) wotSeconds++
                if (t.knockSum > 3) markStepAnomaly(5, "Knock sum registered ${t.knockSum} detonation events under WOT load.")
                return wotSeconds >= 3
            }
            6 -> {
                if (t.throttlePct < 1.5f && t.speedKph > 20f && (t.ipwMs < 0.1f || t.o2FrontVolt < 0.1f || t.mapKpa < 26f)) coastSeconds++
                return coastSeconds >= 5
            }
            7 -> {
                if (t.speedKph < 2f && t.engineRpm in 500f..1050f) hotIdleSeconds++
                return hotIdleSeconds >= 15
            }
        }
        return false
    }

    private fun completeStep(stepIndex: Int, passed: Boolean) {
        val now = System.currentTimeMillis()
        val steps = _state.value.steps.map {
            if (it.stepIndex == stepIndex) it.copy(isAutoChecked = true, stepPassed = passed, checkmarkTimestampMs = now) else it
        }
        if (stepIndex < 7) {
            val next = stepIndex + 1
            resetTrackers()
            _state.value = _state.value.copy(
                steps = steps,
                currentStepIndex = next,
                stepElapsedSeconds = 0,
                activePrompt = getPromptForStep(next),
                activeAnomaly = null
            )
            persist()
        } else {
            _state.value = _state.value.copy(steps = steps)
            finishTest(early = false)
        }
    }

    private fun markStepAnomaly(stepIndex: Int, notes: String) {
        val steps = _state.value.steps.map {
            if (it.stepIndex == stepIndex) it.copy(anomalyDetected = true, anomalyNotes = notes) else it
        }
        _state.value = _state.value.copy(steps = steps, activeAnomaly = notes)
    }

    private fun finishTest(early: Boolean) {
        val current = _state.value
        val steps = current.steps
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

        _state.value = current.copy(
            status = DriveTestStatus.COMPLETED,
            overallScore = score,
            engineGrade = engGrade,
            transmissionGrade = transGrade,
            emissionsGrade = emisGrade,
            completedEarly = early,
            pauseReason = null,
            activePrompt = "Drive test completed! Vehicle Health Score: $score/100"
        )
        persist() // keep the finished test safe in SQLite until its log is written

        val now = System.currentTimeMillis()
        val session = DriveTestSessionEntity(
            sessionId = current.scanSessionId,
            vehicleId = current.vehicleId,
            startTimeMs = current.startedAtMs.takeIf { it > 0 } ?: (now - current.totalElapsedSeconds * 1000L),
            endTimeMs = now,
            isCompleted = !early,
            overallScore = score,
            completedStepsCount = passedCount,
            engineHealthGrade = engGrade.name,
            transmissionHealthGrade = transGrade.name,
            emissionsReadinessGrade = emisGrade.name
        )
        onTestFinished(session, steps)
    }

    /** Re-emits the finished-test callback, used to retry a failed SQLite save. */
    fun retrySave() = synchronized(lock) {
        val s = _state.value
        if (!s.isFinished || s.logSaved) return@synchronized
        val now = System.currentTimeMillis()
        val session = DriveTestSessionEntity(
            sessionId = s.scanSessionId,
            vehicleId = s.vehicleId,
            startTimeMs = s.startedAtMs.takeIf { it > 0 } ?: (now - s.totalElapsedSeconds * 1000L),
            endTimeMs = now,
            isCompleted = !s.completedEarly,
            overallScore = s.overallScore,
            completedStepsCount = s.passedStepCount,
            engineHealthGrade = s.engineGrade.name,
            transmissionHealthGrade = s.transmissionGrade.name,
            emissionsReadinessGrade = s.emissionsGrade.name
        )
        onTestFinished(session, s.steps)
    }

    private fun persist() {
        val s = _state.value
        onPersist(
            DriveTestSnapshot(
                status = s.status.name,
                currentStepIndex = s.currentStepIndex,
                stepElapsedSeconds = s.stepElapsedSeconds,
                totalElapsedSeconds = s.totalElapsedSeconds,
                startedAtMs = s.startedAtMs,
                scanSessionId = s.scanSessionId,
                vehicleId = s.vehicleId,
                logSaved = s.logSaved,
                completedEarly = s.completedEarly,
                pauseReason = s.pauseReason,
                overallScore = s.overallScore,
                engineGrade = s.engineGrade.name,
                transmissionGrade = s.transmissionGrade.name,
                emissionsGrade = s.emissionsGrade.name,
                steps = s.steps.map {
                    DriveStepSnapshot(
                        index = it.stepIndex, key = it.stepKey, title = it.stepTitle,
                        targetSeconds = it.targetDurationSeconds, elapsedSeconds = it.actualElapsedSeconds,
                        completed = it.isAutoChecked, passed = it.stepPassed, completedAtMs = it.checkmarkTimestampMs,
                        anomaly = it.anomalyDetected, anomalyNotes = it.anomalyNotes
                    )
                },
                stableSeconds = stableSeconds,
                electricalLoadSeconds = electricalLoadSeconds,
                maxSpeedReached = maxSpeedReached,
                gearUpshiftDetected = gearUpshiftDetected,
                steadyCruiseSeconds = steadyCruiseSeconds,
                wotSeconds = wotSeconds,
                coastSeconds = coastSeconds,
                hotIdleSeconds = hotIdleSeconds
            )
        )
    }

    fun getPromptForStep(stepIndex: Int): String = when (stepIndex) {
        1 -> "Keep the vehicle parked in Park or Neutral. Do not touch the accelerator."
        2 -> "Turn on High Beams, Rear Defroster, and AC Blower Fan to Maximum."
        3 -> "Drive smoothly up to 35 mph (55 km/h) with moderate pedal, then come to a gentle stop."
        4 -> "Safely maintain a steady speed between 45 and 60 mph (72-96 km/h) on an open road."
        5 -> "When safe and legal, firmly press the accelerator past 80% for 3 to 5 seconds."
        6 -> "Release the gas pedal completely from 55 mph down to 25 mph without touching the brake."
        7 -> "Come to a complete stop and let the car idle in Park for 30 seconds."
        else -> "Drive test ready."
    }

    fun getGoalForStep(stepIndex: Int): String = when (stepIndex) {
        1 -> "Stable idle for 15 s"
        2 -> "Hold voltage for 12 s under load"
        3 -> "Reach 35 km/h, then stop"
        4 -> "Cruise 70-105 km/h for 25 s"
        5 -> "Throttle >75% above 3800 RPM for 3 s"
        6 -> "Coast with fuel cut for 5 s"
        7 -> "Stable idle for 15 s"
        else -> ""
    }
}
