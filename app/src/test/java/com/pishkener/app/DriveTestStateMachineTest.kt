package com.pishkener.app

import com.pishkener.app.domain.drivetest.DriveTestSnapshot
import com.pishkener.app.domain.drivetest.DriveTestStateMachine
import com.pishkener.app.domain.drivetest.DriveTestStatus
import com.pishkener.app.domain.drivetest.DriveTestTelemetryInput
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveTestStateMachineTest {

    private fun idleTelemetry(
        rpm: Float = 750f,
        speed: Float = 0f,
        throttle: Float = 0.5f,
        battery: Float = 14.1f
    ) = DriveTestTelemetryInput(
        speedKph = speed,
        engineRpm = rpm,
        coolantTempC = 88f,
        throttlePct = throttle,
        calculatedLoadPct = 18f,
        stftPct = 1.2f,
        ltftPct = 0.8f,
        mapKpa = 32f,
        o2FrontVolt = 0.65f,
        o2RearVolt = 0.72f,
        batteryVolt = battery
    )

    @Test
    fun startPauseResumeAndCountdownPreserveProgress() {
        var latestSnapshot: DriveTestSnapshot? = null
        val machine = DriveTestStateMachine(
            onPersist = { snapshot -> latestSnapshot = snapshot }
        )

        assertEquals(DriveTestStatus.IDLE, machine.state.value.status)

        machine.startTest(scanSessionId = 42L, vehicleId = 7L)
        assertEquals(DriveTestStatus.RUNNING, machine.state.value.status)
        assertEquals(1, machine.state.value.currentStepIndex)
        assertEquals(120, machine.state.value.stepRemainingSeconds)
        assertNotNull(latestSnapshot)
        assertEquals(42L, latestSnapshot?.scanSessionId)

        // Tick 10 seconds with valid idle baseline (< 2 km/h, throttle < 1.5%, RPM 500..1050)
        repeat(10) {
            machine.onTickSecond(idleTelemetry())
        }

        assertEquals(1, machine.state.value.currentStepIndex)
        assertEquals(10, machine.state.value.stepElapsedSeconds)
        assertEquals(110, machine.state.value.stepRemainingSeconds)

        // Pause and verify ticks are ignored while paused
        machine.pauseTest("Driver paused")
        assertEquals(DriveTestStatus.PAUSED, machine.state.value.status)
        machine.onTickSecond(idleTelemetry())
        assertEquals(10, machine.state.value.stepElapsedSeconds)
        assertEquals(110, machine.state.value.stepRemainingSeconds)

        // Resume and tick 5 more seconds (15s total stable idle -> auto-advances to Step 2!)
        machine.resumeTest()
        assertEquals(DriveTestStatus.RUNNING, machine.state.value.status)
        repeat(5) {
            machine.onTickSecond(idleTelemetry())
        }

        assertEquals(2, machine.state.value.currentStepIndex)
        assertTrue(machine.state.value.steps[0].stepPassed)
        assertEquals(60, machine.state.value.stepRemainingSeconds)
    }

    @Test
    fun stepTimeoutAdvancesAutomaticallyWhenCountdownHitsZero() {
        val machine = DriveTestStateMachine()
        machine.startTest(scanSessionId = 10L, vehicleId = 1L)

        // Step 1 has 120s target duration; feed non-matching telemetry (moving at 25 km/h) for 120 seconds
        val nonMatching = idleTelemetry(rpm = 2200f, speed = 25f, throttle = 20f)
        repeat(120) {
            machine.onTickSecond(nonMatching)
        }

        // Should auto-advance to Step 2 (stepIndex = 2) even though criteria weren't met
        assertEquals(2, machine.state.value.currentStepIndex)
        assertTrue(machine.state.value.steps[0].isAutoChecked)
        assertFalse(machine.state.value.steps[0].stepPassed)
    }

    @Test
    fun snapshotSerializationAndRestoreRoundTrip() {
        var persistedJson: String? = null
        var cleared = false
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val machine1 = DriveTestStateMachine(
            onPersist = { snapshot -> persistedJson = json.encodeToString(snapshot) },
            onClearPersisted = { cleared = true }
        )

        machine1.startTest(scanSessionId = 99L, vehicleId = 3L)
        repeat(15) {
            machine1.onTickSecond(idleTelemetry())
        }
        assertEquals(2, machine1.state.value.currentStepIndex)
        assertNotNull(persistedJson)

        // Simulate app restart with a fresh state machine restoring from SQLite JSON
        val machine2 = DriveTestStateMachine()
        val decoded = json.decodeFromString<DriveTestSnapshot>(persistedJson!!)
        machine2.restore(decoded)

        // Running session restores as PAUSED so user can safely resume when ready
        assertEquals(DriveTestStatus.PAUSED, machine2.state.value.status)
        assertEquals(2, machine2.state.value.currentStepIndex)
        assertEquals(99L, machine2.state.value.scanSessionId)
        assertTrue(machine2.state.value.steps[0].stepPassed)

        // Manual reset clears state and invokes onClearPersisted
        machine1.resetTest()
        assertEquals(DriveTestStatus.IDLE, machine1.state.value.status)
        assertTrue(cleared)
    }

    private fun DriveTestStateMachine.stateIndex(m: DriveTestStateMachine): Int = m.state.value.currentStepIndex
}
