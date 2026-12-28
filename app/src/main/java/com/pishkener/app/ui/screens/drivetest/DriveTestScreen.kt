package com.pishkener.app.ui.screens.drivetest

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.drivetest.DriveTestStatus
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.components.ConnectionRequiredNotice
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ScreenHeader
import com.pishkener.app.ui.components.SectionLabel
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.theme.LocalPishkenerColors
import com.pishkener.app.ui.theme.TabularNumberStyle
import kotlinx.coroutines.launch
import java.util.Locale

private fun formatTimer(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

@Composable
fun DriveTestScreen(
    repository: PishkenerRepository,
    onNavigateToAiReport: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val state by repository.driveTestState.collectAsState()
    val sensors by repository.liveSensors.collectAsState()
    val connState by repository.connectionState.collectAsState()
    val saveError by repository.driveTestSaveError.collectAsState()

    val isEcuLive = connState is ObdConnectionState.Connected && (connState as ObdConnectionState.Connected).isEcuResponding
    val activeStep = state.currentStep
    val isRunning = state.status == DriveTestStatus.RUNNING
    val isPaused = state.status == DriveTestStatus.PAUSED
    val isFinished = state.isFinished

    val rpm = sensors[StandardPids.RPM.pid]?.value?.toInt()
    val speed = sensors[StandardPids.SPEED.pid]?.value?.toInt()
    val ect = sensors[StandardPids.COOLANT_TEMP.pid]?.value?.toInt()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp)
    ) {
        ScreenHeader(
            title = tr("drive_test.title"),
            subtitle = tr("drive_test.subtitle"),
            trailing = {
                if (state.isInProgress || isFinished) {
                    TextButton(onClick = { scope.launch { repository.resetDriveTest() } }) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(tr("common.reset"))
                    }
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isEcuLive && !isFinished) {
                item {
                    ConnectionRequiredNotice(
                        isConnecting = connState is ObdConnectionState.Connecting,
                        onConnect = { scope.launch { repository.connect() } },
                        message = tr("drive_test.connect_notice")
                    )
                }
            }

            // Hero Cockpit Timer Card
            item {
                DiagnosticCard(padding = 16.dp, cornerRadius = 18.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val target = (activeStep?.targetDurationSeconds ?: 60).coerceAtLeast(1)
                        val prog = if (isFinished) 1f else (1f - state.stepRemainingSeconds.toFloat() / target).coerceIn(0f, 1f)
                        val ringColor = when {
                            isFinished -> sem.live
                            isRunning -> MaterialTheme.colorScheme.primary
                            isPaused -> sem.caution
                            else -> MaterialTheme.colorScheme.outline
                        }
                        val trackColor = MaterialTheme.colorScheme.surfaceVariant
                        Box(modifier = Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                                val sw = 7.dp.toPx()
                                val d = this.size.minDimension - sw
                                drawArc(trackColor, 0f, 360f, false, Offset(sw / 2, sw / 2), Size(d, d), style = Stroke(sw))
                                drawArc(ringColor, -90f, prog * 360f, false, Offset(sw / 2, sw / 2), Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
                            }
                            Text(
                                text = if (isFinished) "${state.overallScore}" else formatTimer(state.stepRemainingSeconds),
                                style = TabularNumberStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            StatusPill(
                                text = when {
                                    isFinished -> tr("drive_test.status_complete")
                                    isRunning -> tr("drive_test.status_live", "index" to (activeStep?.stepIndex ?: 1), "total" to state.steps.size)
                                    isPaused -> tr("drive_test.status_paused")
                                    else -> tr("drive_test.status_ready")
                                },
                                color = ringColor,
                                pulsing = isRunning
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (isFinished) tr("drive_test.score_label", "score" to state.overallScore)
                                else activeStep?.let { tr("drive_test.step_${it.stepIndex}_title") } ?: tr("drive_test.default_title"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = tr(
                                    "drive_test.telemetry_line",
                                    "rpm" to (rpm ?: "—"),
                                    "speed" to (speed ?: "—"),
                                    "coolant" to (ect?.let { "${it}°C" } ?: "—")
                                ),
                                style = TabularNumberStyle.copy(fontSize = 12.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    val overall = if (state.steps.isEmpty()) 0f else state.steps.count { it.isAutoChecked || it.stepPassed }.toFloat() / state.steps.size
                    LinearProgressIndicator(
                        progress = { overall },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50))
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            state.isIdle -> Button(
                                onClick = { scope.launch { repository.startDriveTest() } },
                                enabled = isEcuLive,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("drive_test.start"))
                            }
                            isRunning -> {
                                OutlinedButton(onClick = { repository.pauseDriveTest() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(tr("common.pause"))
                                }
                                Button(onClick = { repository.finishDriveTestEarly() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(tr("drive_test.finish"))
                                }
                            }
                            isPaused -> {
                                Button(onClick = { scope.launch { repository.resumeDriveTest() } }, enabled = isEcuLive, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(tr("common.resume"))
                                }
                                OutlinedButton(onClick = { repository.finishDriveTestEarly() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                                    Text(tr("drive_test.finish"))
                                }
                            }
                            isFinished -> Button(
                                onClick = onNavigateToAiReport,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("drive_test.analyze_ai"))
                            }
                        }
                    }

                    saveError?.let { err ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(err, style = MaterialTheme.typography.labelSmall, color = sem.fault)
                    }
                }
            }

            item { SectionLabel(tr("drive_test.checklist")) }

            items(state.steps, key = { it.stepIndex }) { step ->
                val isCurrent = activeStep?.stepIndex == step.stepIndex && state.isInProgress
                val badgeColor = when {
                    step.anomalyDetected -> sem.caution
                    step.stepPassed -> sem.live
                    isCurrent -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outline
                }
                DiagnosticCard(
                    padding = 12.dp,
                    borderColor = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                step.stepPassed -> Icon(Icons.Rounded.Check, contentDescription = null, tint = sem.live, modifier = Modifier.size(14.dp))
                                step.anomalyDetected -> Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = sem.caution, modifier = Modifier.size(14.dp))
                                else -> Text("${step.stepIndex}", style = TabularNumberStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = badgeColor)
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("drive_test.step_${step.stepIndex}_title"), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = step.anomalyNotes ?: tr(
                                    "drive_test.step_timing",
                                    "target" to step.targetDurationSeconds,
                                    "elapsed" to step.actualElapsedSeconds
                                ),
                                style = TabularNumberStyle.copy(fontSize = 11.sp),
                                color = if (step.anomalyDetected) sem.caution else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
