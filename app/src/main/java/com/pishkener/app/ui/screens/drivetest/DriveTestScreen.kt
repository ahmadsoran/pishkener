package com.pishkener.app.ui.screens.drivetest

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.database.entity.DriveTestStepEntity
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark

@Composable
fun DriveTestScreen(
    repository: PishkenerRepository,
    onNavigateToAiReport: () -> Unit
) {
    val testState by repository.driveTestMachine.state.collectAsState()
    val sensors by repository.liveSensors.collectAsState()
    var showCompletionDialog by remember { mutableStateOf(false) }

    val currentSpeed = sensors[StandardPids.SPEED.pid]?.value ?: 0f
    val currentRpm = sensors[StandardPids.RPM.pid]?.value ?: 0f
    val currentCoolant = sensors[StandardPids.COOLANT_TEMP.pid]?.value ?: 0f
    val currentStft = sensors[StandardPids.STFT_B1.pid]?.value ?: 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.DirectionsCar,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "10-Minute AI Dynamic Drive Test",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Automated road-test evaluating vehicle health under load",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Telemetry Summary Strip
        DiagnosticCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricItem("Speed", "${currentSpeed.toInt()} km/h")
                MetricItem("RPM", "${currentRpm.toInt()}")
                MetricItem("ECT", "${currentCoolant.toInt()}°C")
                MetricItem("STFT", "${String.format("%+.1f", currentStft)}%")
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Active Step Instruction Box
        DiagnosticCard {
            Text(
                text = "DRIVER INSTRUCTION",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = testState.activePrompt,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )

            testState.activeAnomaly?.let { anomaly ->
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = WarningAmberDark,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = anomaly,
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmberDark
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 7-Step Checklist
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(testState.steps) { step ->
                DriveTestStepRow(
                    step = step,
                    isActive = testState.isRunning && testState.currentStepIndex == step.stepIndex
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Bottom Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!testState.isRunning) {
                Button(
                    onClick = { repository.driveTestMachine.startTest() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (testState.isFinished) "Restart Test" else "Start 10-Min Test")
                }
            } else {
                Button(
                    onClick = { repository.driveTestMachine.pauseTest() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = WarningAmberDark)
                ) {
                    Icon(Icons.Default.Pause, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pause Test")
                }
            }

            OutlinedButton(
                onClick = { repository.driveTestMachine.resetTest() }
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Reset")
            }

            if (testState.isRunning) {
                FilledTonalButton(
                    onClick = {
                        repository.driveTestMachine.finishAndSaveTest()
                        showCompletionDialog = true
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CleanGreenDark, contentColor = Color.White)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save Log")
                }
            } else if (testState.isFinished) {
                FilledTonalButton(
                    onClick = { showCompletionDialog = true },
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CleanGreenDark, contentColor = Color.White)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Results")
                }
            }
        }
    }

    // Completion Results Dialog
    if (showCompletionDialog) {
        AlertDialog(
            onDismissRequest = { showCompletionDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = CleanGreenDark)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Dynamic Test Complete")
                }
            },
            text = {
                Column {
                    Text(
                        text = "Composite Vehicle Health Score: ${testState.overallScore}/100",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("• Engine Health: ${testState.engineGrade.name}")
                    Text("• Transmission: ${testState.transmissionGrade.name}")
                    Text("• Emissions Readiness: ${testState.emissionsGrade.name}")
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Would you like Gemini AI to analyze sensor correlations and generate a full repair guide?",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCompletionDialog = false
                        onNavigateToAiReport()
                    }
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Synthesize AI Diagnosis")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCompletionDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
fun MetricItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun DriveTestStepRow(
    step: DriveTestStepEntity,
    isActive: Boolean
) {
    val borderColor = when {
        step.isAutoChecked -> CleanGreenDark
        isActive -> MaterialTheme.colorScheme.primary
        step.anomalyDetected -> WarningAmberDark
        else -> MaterialTheme.colorScheme.outline
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isActive) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Checkmark or Step Number Badge
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            step.isAutoChecked -> CleanGreenDark
                            isActive -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (step.isAutoChecked) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Passed",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = "${step.stepIndex}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = step.stepTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isActive || step.isAutoChecked) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (step.anomalyDetected && step.anomalyNotes != null) {
                    Text(
                        text = step.anomalyNotes,
                        style = MaterialTheme.typography.labelSmall,
                        color = WarningAmberDark
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = "${step.targetDurationSeconds}s",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
