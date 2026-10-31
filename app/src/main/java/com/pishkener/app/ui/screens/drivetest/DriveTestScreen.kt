package com.pishkener.app.ui.screens.drivetest

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.database.entity.DriveTestStepEntity
import com.pishkener.app.core.model.HealthGrade
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.drivetest.DriveTestState
import com.pishkener.app.domain.drivetest.DriveTestStatus
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.ui.components.ConnectionRequiredNotice
import com.pishkener.app.ui.components.PishkenerDialog
import com.pishkener.app.ui.components.ScreenHeader
import com.pishkener.app.ui.components.SectionLabel
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch
import java.util.Locale

private enum class StepVisual { PENDING, ACTIVE, PASSED, NOT_VERIFIED }

private fun formatClock(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

@Composable
fun DriveTestScreen(
    repository: PishkenerRepository,
    onNavigateToAiReport: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val machine = repository.driveTestMachine
    val state by machine.state.collectAsState()
    val sensors by repository.liveSensors.collectAsState()
    val connectionState by repository.connectionState.collectAsState()
    val saveError by repository.driveTestSaveError.collectAsState()
    val logs by repository.availableCarLogs.collectAsState()

    val isConnected = connectionState is ObdConnectionState.Connected
    val isConnecting = connectionState is ObdConnectionState.Connecting

    var showResetDialog by remember { mutableStateOf(false) }
    var showFinishDialog by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }

    // Keep the display awake while the countdown is running
    val view = LocalView.current
    DisposableEffect(state.isRunning) {
        view.keepScreenOn = state.isRunning
        onDispose { view.keepScreenOn = false }
    }

    // Haptic tick when the test auto-advances to the next step
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.currentStepIndex) {
        if (state.isRunning && state.completedStepCount > 0) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun metric(pid: String) = sensors[pid]?.value

    if (showResetDialog) {
        PishkenerDialog(
            onDismissRequest = { showResetDialog = false },
            icon = Icons.Default.RestartAlt,
            iconTint = ErrorRedDark,
            title = "Reset drive test?",
            actions = {
                OutlinedButton(onClick = { showResetDialog = false }) { Text("Keep test") }
                Button(
                    onClick = {
                        showResetDialog = false
                        scope.launch { repository.resetDriveTest() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRedDark, contentColor = Color.White)
                ) { Text("Reset") }
            },
            content = {
                Text(
                    text = if (state.isInProgress)
                        "Your progress (${state.completedStepCount} of ${state.steps.size} steps) will be discarded and nothing is added to the log history."
                    else "The finished test will be cleared from this screen. Its log stays in History.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        )
    }

    if (showFinishDialog) {
        PishkenerDialog(
            onDismissRequest = { showFinishDialog = false },
            icon = Icons.Default.Save,
            iconTint = CleanGreenDark,
            title = "Finish and save now?",
            actions = {
                OutlinedButton(onClick = { showFinishDialog = false }) { Text("Keep going") }
                Button(
                    onClick = {
                        showFinishDialog = false
                        repository.finishDriveTestEarly()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CleanGreenDark, contentColor = Color.White)
                ) { Text("Finish & save") }
            },
            content = {
                Text(
                    text = "${state.completedStepCount} of ${state.steps.size} steps are done. The test ends now, unfinished steps are marked skipped, and the log is saved to History.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                ScreenHeader(
                    title = "10-Minute Drive Test",
                    subtitle = "Guided road test · auto-advancing steps",
                    icon = Icons.Default.DirectionsCar,
                    trailing = {
                        val (label, color) = when (state.status) {
                            DriveTestStatus.IDLE -> "READY" to MaterialTheme.colorScheme.onSurfaceVariant
                            DriveTestStatus.RUNNING -> "LIVE" to CleanGreenDark
                            DriveTestStatus.PAUSED -> "PAUSED" to WarningAmberDark
                            DriveTestStatus.COMPLETED -> "COMPLETE" to MaterialTheme.colorScheme.primary
                        }
                        StatusPill(text = label, color = color)
                    }
                )
            }

            if (!isConnected && !state.isFinished) {
                item(key = "connection") {
                    ConnectionRequiredNotice(
                        isConnecting = isConnecting,
                        onConnect = { scope.launch { repository.connect() } },
                        message = if (state.isInProgress) "Link lost — the countdown is paused. Reconnect to resume."
                        else "Connect your OBD-II adapter to start the drive test."
                    )
                }
            }

            item(key = "hero") {
                HeroPanel(state = state, isConnected = isConnected)
            }

            item(key = "overall") {
                OverallProgress(state = state)
            }

            state.activeAnomaly?.takeIf { state.isInProgress }?.let { anomaly ->
                item(key = "anomaly") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(WarningAmberDark.copy(alpha = 0.14f))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = WarningAmberDark, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(anomaly, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            item(key = "telemetry") {
                TelemetryStrip(
                    speed = metric(StandardPids.SPEED.pid).takeIf { isConnected },
                    rpm = metric(StandardPids.RPM.pid).takeIf { isConnected },
                    coolant = metric(StandardPids.COOLANT_TEMP.pid).takeIf { isConnected },
                    stft = metric(StandardPids.STFT_B1.pid).takeIf { isConnected },
                    battery = metric(StandardPids.BATTERY_VOLTAGE.pid).takeIf { isConnected }
                )
            }

            if (state.isFinished) {
                item(key = "result") {
                    ResultPanel(
                        state = state,
                        saveError = saveError,
                        onRetrySave = { repository.retrySaveDriveTest() },
                        onAskAi = {
                            logs.firstOrNull { it.sessionId == state.scanSessionId }?.let {
                                repository.chatAssistant.setAttachedLogs(listOf(it))
                            }
                            onNavigateToAiReport()
                        }
                    )
                }
            }

            item(key = "stepsLabel") { SectionLabel("Test plan") }

            items(state.steps, key = { it.stepIndex }) { step ->
                val visual = when {
                    step.isAutoChecked && step.stepPassed -> StepVisual.PASSED
                    step.isAutoChecked -> StepVisual.NOT_VERIFIED
                    state.isInProgress && state.currentStepIndex == step.stepIndex -> StepVisual.ACTIVE
                    else -> StepVisual.PENDING
                }
                DriveStepCard(
                    step = step,
                    visual = visual,
                    remainingSeconds = if (visual == StepVisual.ACTIVE) state.stepRemainingSeconds else step.targetDurationSeconds,
                    goal = machine.getGoalForStep(step.stepIndex),
                    paused = state.isPaused,
                    skipped = state.isFinished && !step.isAutoChecked
                )
            }
        }

        actionError?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = ErrorRedDark,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        ControlBar(
            state = state,
            isConnected = isConnected,
            logSaveFailed = saveError != null,
            onStart = {
                scope.launch {
                    actionError = repository.startDriveTest().exceptionOrNull()?.message
                }
            },
            onPause = { repository.pauseDriveTest() },
            onResume = {
                scope.launch {
                    actionError = repository.resumeDriveTest().exceptionOrNull()?.message
                }
            },
            onFinish = { showFinishDialog = true },
            onReset = { showResetDialog = true },
            onRetrySave = { repository.retrySaveDriveTest() }
        )
    }
}

// -------------------------------------------------------------------------------------------------
// Hero countdown
// -------------------------------------------------------------------------------------------------

@Composable
private fun CountdownRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val animatedProgress by animateFloatAsState(progress, tween(900, easing = LinearEasing), label = "ringProgress")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier = modifier.size(176.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 14.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
            drawArc(color, -90f, 360f * animatedProgress, false, Offset(inset, inset), arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
private fun HeroPanel(
    state: DriveTestState,
    isConnected: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        AnimatedContent(
            targetState = state.status,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) },
            label = "heroContent"
        ) { status ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (status) {
                    DriveTestStatus.IDLE -> {
                        CountdownRing(progress = 1f, color = MaterialTheme.colorScheme.primary) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(formatClock(state.totalPlannedSeconds), fontSize = 40.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                                Text("total · ${state.steps.size} steps", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text("Ready when you are", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = if (isConnected) "Each step has its own countdown and moves on automatically. You can pause any time and pick up later."
                            else "Connect your adapter, then press Start. Progress is saved so you can resume after interruptions.",
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DriveTestStatus.RUNNING, DriveTestStatus.PAUSED -> {
                        val step = state.currentStep
                        val fraction = if (state.stepTargetSeconds == 0) 0f else state.stepRemainingSeconds / state.stepTargetSeconds.toFloat()
                        val ringColor by animateColorAsState(
                            when {
                                status == DriveTestStatus.PAUSED -> WarningAmberDark
                                state.stepRemainingSeconds <= 10 -> ErrorRedDark
                                else -> MaterialTheme.colorScheme.primary
                            },
                            label = "ringColor"
                        )
                        Text(
                            text = "STEP ${state.currentStepIndex} OF ${state.steps.size}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = step?.stepTitle.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        CountdownRing(
                            progress = fraction,
                            color = ringColor,
                            modifier = Modifier.semantics {
                                contentDescription = "${state.stepRemainingSeconds} seconds remaining in this step"
                            }
                        ) {
                            val pulse = rememberInfiniteTransition(label = "pulse")
                            val blink by pulse.animateFloat(
                                initialValue = 1f, targetValue = 0.35f,
                                animationSpec = infiniteRepeat(),
                                label = "blink"
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = formatClock(state.stepRemainingSeconds),
                                    fontSize = 44.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.alpha(if (status == DriveTestStatus.PAUSED) blink else 1f)
                                )
                                Text(
                                    text = if (status == DriveTestStatus.PAUSED) "PAUSED" else "remaining",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (status == DriveTestStatus.PAUSED) WarningAmberDark else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = state.activePrompt,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (status == DriveTestStatus.PAUSED && state.pauseReason != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = state.pauseReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = WarningAmberDark,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    DriveTestStatus.COMPLETED -> {
                        val scoreColor = when {
                            state.overallScore >= 80 -> CleanGreenDark
                            state.overallScore >= 60 -> WarningAmberDark
                            else -> ErrorRedDark
                        }
                        CountdownRing(progress = state.overallScore / 100f, color = scoreColor) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${state.overallScore}", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Text("health score", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (state.completedEarly) "Finished early" else "All steps complete",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${state.passedStepCount} of ${state.steps.size} verified · ${formatClock(state.totalElapsedSeconds)} driven",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun infiniteRepeat() = infiniteRepeatable<Float>(tween(700), RepeatMode.Reverse)

@Composable
private fun OverallProgress(state: DriveTestState, modifier: Modifier = Modifier) {
    val progress by animateFloatAsState(state.overallProgress, tween(600), label = "overallProgress")
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "Elapsed ${formatClock(state.totalElapsedSeconds)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (state.isFinished) "Done" else "up to ${formatClock(state.remainingPlannedSeconds)} left",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
private fun TelemetryStrip(
    speed: Float?, rpm: Float?, coolant: Float?, stft: Float?, battery: Float?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        MetricItem("Speed", speed?.let { "${it.toInt()}" } ?: "--", "km/h")
        MetricItem("RPM", rpm?.let { "${it.toInt()}" } ?: "--", "")
        MetricItem("ECT", coolant?.let { "${it.toInt()}" } ?: "--", "°C")
        MetricItem("STFT", stft?.let { String.format(Locale.US, "%+.1f", it) } ?: "--", "%")
        MetricItem("Batt", battery?.let { String.format(Locale.US, "%.1f", it) } ?: "--", "V")
    }
}

@Composable
fun MetricItem(label: String, value: String, unit: String = "", modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (unit.isNotEmpty()) {
            Text(text = unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// -------------------------------------------------------------------------------------------------
// Step card
// -------------------------------------------------------------------------------------------------

@Composable
private fun DriveStepCard(
    step: DriveTestStepEntity,
    visual: StepVisual,
    remainingSeconds: Int,
    goal: String,
    paused: Boolean,
    skipped: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = when {
        skipped -> MaterialTheme.colorScheme.onSurfaceVariant
        visual == StepVisual.PASSED -> CleanGreenDark
        visual == StepVisual.NOT_VERIFIED -> WarningAmberDark
        visual == StepVisual.ACTIVE -> if (paused) WarningAmberDark else MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }
    val animatedAccent by animateColorAsState(accent, tween(350), label = "stepAccent")
    val container by animateColorAsState(
        if (visual == StepVisual.ACTIVE) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        tween(350), label = "stepContainer"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .border(if (visual == StepVisual.ACTIVE) 2.dp else 1.dp, animatedAccent, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (visual == StepVisual.PENDING || skipped) MaterialTheme.colorScheme.surfaceVariant else animatedAccent),
            contentAlignment = Alignment.Center
        ) {
            when {
                visual == StepVisual.PASSED -> Icon(Icons.Default.Check, "Passed", tint = Color.White, modifier = Modifier.size(18.dp))
                visual == StepVisual.NOT_VERIFIED -> Icon(Icons.Default.Flag, "Not verified", tint = Color.White, modifier = Modifier.size(16.dp))
                else -> Text(
                    "${step.stepIndex}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (visual == StepVisual.ACTIVE) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = step.stepTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (visual == StepVisual.PENDING) FontWeight.Normal else FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = when {
                    skipped -> "Skipped"
                    visual == StepVisual.PASSED -> "Passed · ${step.actualElapsedSeconds}s"
                    visual == StepVisual.NOT_VERIFIED -> "Not verified in time · ${step.actualElapsedSeconds}s"
                    else -> goal
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (step.anomalyDetected && step.anomalyNotes != null) {
                Text(step.anomalyNotes, style = MaterialTheme.typography.labelSmall, color = WarningAmberDark)
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = formatClock(remainingSeconds),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = if (visual == StepVisual.ACTIVE) animatedAccent else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// -------------------------------------------------------------------------------------------------
// Results
// -------------------------------------------------------------------------------------------------

@Composable
private fun gradeColor(grade: HealthGrade): Color = when (grade) {
    HealthGrade.EXCELLENT -> CleanGreenDark
    HealthGrade.GOOD -> MaterialTheme.colorScheme.primary
    HealthGrade.NEEDS_ATTENTION -> WarningAmberDark
    HealthGrade.FAILED -> ErrorRedDark
}

@Composable
private fun ResultPanel(
    state: DriveTestState,
    saveError: String?,
    onRetrySave: () -> Unit,
    onAskAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Results")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill("Engine ${state.engineGrade.name.replace('_', ' ')}", gradeColor(state.engineGrade))
                StatusPill("Trans ${state.transmissionGrade.name.replace('_', ' ')}", gradeColor(state.transmissionGrade))
            }
            StatusPill("Emissions ${state.emissionsGrade.name.replace('_', ' ')}", gradeColor(state.emissionsGrade))

            when {
                saveError != null -> Text(
                    "Could not save the log: $saveError",
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorRedDark
                )
                state.logSaved -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Check, null, tint = CleanGreenDark, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Saved to History — find it under the History tab.", style = MaterialTheme.typography.bodySmall, color = CleanGreenDark)
                }
                else -> Text("Saving log to History…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Button(onClick = onAskAi, enabled = state.logSaved, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Ask AI Mechanic about this test")
            }
            if (saveError != null) {
                OutlinedButton(onClick = onRetrySave, modifier = Modifier.fillMaxWidth()) { Text("Retry saving log") }
            }
        }
    }
}

// -------------------------------------------------------------------------------------------------
// Bottom controls
// -------------------------------------------------------------------------------------------------

@Composable
private fun ControlBar(
    state: DriveTestState,
    isConnected: Boolean,
    logSaveFailed: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onReset: () -> Unit,
    onRetrySave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryFocus = remember { FocusRequester() }
    // Keyboard / D-pad users (car head units) land on the primary action whenever the mode changes
    LaunchedEffect(state.status, logSaveFailed) { runCatching { primaryFocus.requestFocus() } }

    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val primaryModifier = Modifier
                .weight(1f)
                .height(52.dp)
                .focusRequester(primaryFocus)

            when (state.status) {
                DriveTestStatus.IDLE -> {
                    Button(onClick = onStart, enabled = isConnected, modifier = primaryModifier) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isConnected) "Start 10-minute test" else "Connect to start", fontWeight = FontWeight.Bold)
                    }
                }

                DriveTestStatus.RUNNING -> {
                    Button(
                        onClick = onPause,
                        modifier = primaryModifier,
                        colors = ButtonDefaults.buttonColors(containerColor = WarningAmberDark, contentColor = Color.Black)
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pause", fontWeight = FontWeight.Bold)
                    }
                    FinishButton(onFinish)
                    ResetButton(onReset)
                }

                DriveTestStatus.PAUSED -> {
                    Button(onClick = onResume, enabled = isConnected, modifier = primaryModifier) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isConnected) "Resume" else "Reconnect to resume", fontWeight = FontWeight.Bold)
                    }
                    FinishButton(onFinish)
                    ResetButton(onReset)
                }

                DriveTestStatus.COMPLETED -> {
                    if (logSaveFailed) {
                        Button(onClick = onRetrySave, modifier = primaryModifier) {
                            Text("Retry saving log", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onReset, modifier = Modifier.height(52.dp)) { Text("Discard") }
                    } else {
                        Button(onClick = onReset, enabled = state.logSaved, modifier = primaryModifier) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Start a new test", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishButton(onFinish: () -> Unit) {
    OutlinedButton(onClick = onFinish, modifier = Modifier.height(52.dp)) {
        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Finish")
    }
}

@Composable
private fun ResetButton(onReset: () -> Unit) {
    IconButton(
        onClick = onReset,
        modifier = Modifier
            .size(52.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
    ) {
        Icon(Icons.Default.RestartAlt, contentDescription = "Reset drive test", tint = ErrorRedDark)
    }
}

