package com.pishkener.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.ConnectionStepResult
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.StepStatus
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch

@Composable
fun ObdConnectionHealthDialog(
    repository: PishkenerRepository,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val connState by repository.connectionState.collectAsState()
    val health by repository.connectionHealth.collectAsState()
    val driveTestState by repository.driveTestState.collectAsState()

    val isConnected = connState is ObdConnectionState.Connected
    val isConnecting = connState is ObdConnectionState.Connecting
    val isDriveTestRunning = driveTestState.isRunning

    var isRunningDiag by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }

    // Terminal state
    var terminalInput by remember { mutableStateOf("ATRV") }
    var terminalOutput by remember { mutableStateOf("Ready to send AT/OBD commands.") }
    var isSendingCmd by remember { mutableStateOf(false) }
    var pendingTerminalCommand by remember { mutableStateOf<String?>(null) }

    val primaryFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { primaryFocusRequester.requestFocus() }
    }

    fun sendTerminalCommand(cmd: String) {
        scope.launch {
            isSendingCmd = true
            val res = repository.sendRawAtCommand(cmd)
            isSendingCmd = false
            terminalOutput = if (res.isSuccess) {
                "> $cmd\n${res.getOrThrow()}"
            } else {
                "> $cmd\nERROR: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    pendingTerminalCommand?.let { cmd ->
        ObdCommandConfirmDialog(
            commandName = "Raw command",
            commandHex = cmd,
            enabled = isConnected && !isDriveTestRunning,
            description = "This command is not a read-only request and will be sent to the adapter/ECU as typed.",
            onConfirm = {
                pendingTerminalCommand = null
                sendTerminalCommand(cmd)
            },
            onDismiss = { pendingTerminalCommand = null }
        )
    }

    PishkenerDialog(
        title = "OBD Link & Device Inspector",
        subtitle = "Hardware connectivity & bus verification",
        icon = Icons.Default.Cable,
        maxHeightFraction = 0.88f,
        onDismissRequest = onDismiss,
        modifier = modifier,
        footer = {
            if (selectedTab == 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                isRunningDiag = true
                                repository.runConnectionDiagnostic()
                                isRunningDiag = false
                            }
                        },
                        enabled = !isRunningDiag && !isConnecting && !isDriveTestRunning,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(primaryFocusRequester),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        if (isRunningDiag) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Testing Bus...")
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Run Link Diagnostic")
                        }
                    }

                    if (isConnected) {
                        OutlinedButton(
                            onClick = { scope.launch { repository.disconnect() } },
                            enabled = !isDriveTestRunning,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Disconnect")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { scope.launch { repository.connect() } },
                            enabled = !isConnecting && !isRunningDiag
                        ) {
                            Text(if (isConnecting) "Connecting..." else "Connect")
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            }
        }
    ) {
        // Tabs: Link Health vs Command Terminal
        TabRow(
            selectedTabIndex = selectedTab,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Link Health", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("AT/OBD Terminal", fontWeight = FontWeight.SemiBold) }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        AnimatedContent(
            targetState = selectedTab,
            label = "InspectorTabContent"
        ) { tab ->
            if (tab == 0) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusMetricCard(
                            icon = Icons.Default.BatteryChargingFull,
                            label = "BATTERY (PIN 16)",
                            value = health.batteryVoltage,
                            accentColor = if (health.batteryVoltage != "--.-V" && !health.batteryVoltage.contains("Unknown")) CleanGreenDark else WarningAmberDark,
                            modifier = Modifier.weight(1f)
                        )
                        StatusMetricCard(
                            icon = Icons.Default.Speed,
                            label = "SPEED / BUS FPS",
                            value = if (health.queriesPerSecond > 0f) String.format("%.1f cmds/s", health.queriesPerSecond) else "Idle",
                            accentColor = if (health.queriesPerSecond > 0f) CleanGreenDark else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusMetricCard(
                            icon = Icons.Default.Cable,
                            label = "ADAPTER HARDWARE",
                            value = health.adapterVersion.ifBlank { "Not Connected" },
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        StatusMetricCard(
                            icon = Icons.Default.DirectionsCar,
                            label = "ACTIVE PROTOCOL",
                            value = health.protocolName.ifBlank { "None" },
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    SectionLabel(text = "5-POINT OBD CONNECTION CHECKLIST")
                    Spacer(modifier = Modifier.height(8.dp))

                    if (health.diagnosticSteps.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Tap 'Run Link Diagnostic' below to verify Bluetooth/WiFi/USB transport, ELM327 handshake, Pin 16 battery voltage, and ECU readiness.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 18.sp
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            health.diagnosticSteps.forEach { step ->
                                StepResultRow(step = step)
                            }
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (!isConnected) {
                        ConnectionRequiredNotice(
                            message = "Connect an OBD-II device first. Raw AT and OBD terminal commands are disabled while disconnected."
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    } else if (isDriveTestRunning) {
                        ConnectionRequiredNotice(
                            message = "Pause or finish the active 10-Minute Drive Test before sending manual AT/OBD terminal commands."
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    val canSendTerminal = isConnected && !isDriveTestRunning && !isSendingCmd

                    Text(
                        text = "Send direct AT or hex OBD queries to test adapter and ECU response:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("ATZ", "ATI", "ATRV", "ATDP", "0100", "010C").forEach { cmd ->
                            OutlinedButton(
                                onClick = { terminalInput = cmd },
                                enabled = canSendTerminal,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text(cmd, fontSize = 11.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF101418))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = terminalOutput,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = CleanGreenDark,
                            lineHeight = 18.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = terminalInput,
                            onValueChange = { terminalInput = it },
                            enabled = canSendTerminal,
                            placeholder = { Text("e.g. ATRV or 0100", fontSize = 13.sp) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                if (terminalInput.isNotBlank() && canSendTerminal) {
                                    val cmd = terminalInput.trim()
                                    if (isReadOnlyObdCommand(cmd)) {
                                        sendTerminalCommand(cmd)
                                    } else {
                                        pendingTerminalCommand = cmd
                                    }
                                }
                            },
                            enabled = terminalInput.isNotBlank() && canSendTerminal
                        ) {
                            if (isSendingCmd) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send Command",
                                    tint = if (terminalInput.isNotBlank() && canSendTerminal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatusMetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(220),
        label = "MetricAccent"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(10.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = animatedAccent, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = animatedAccent,
                maxLines = 1
            )
        }
    }
}

@Composable
fun StepResultRow(
    step: ConnectionStepResult,
    modifier: Modifier = Modifier
) {
    val (statusIcon, statusColor) = when (step.status) {
        StepStatus.PASSED -> Pair(Icons.Default.CheckCircle, CleanGreenDark)
        StepStatus.FAILED -> Pair(Icons.Default.Error, ErrorRedDark)
        StepStatus.RUNNING -> Pair(Icons.Default.PlayArrow, WarningAmberDark)
        StepStatus.PENDING -> Pair(Icons.Default.Refresh, MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(statusIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = step.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = step.details,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
        }
    }
}
