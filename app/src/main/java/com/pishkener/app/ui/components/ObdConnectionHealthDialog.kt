package com.pishkener.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.StepStatus
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.TranslationManager
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.theme.LocalPishkenerColors
import com.pishkener.app.ui.theme.TabularNumberStyle
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ObdConnectionHealthDialog(
    repository: PishkenerRepository,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val clipboard = LocalClipboardManager.current
    val connState by repository.connectionState.collectAsState()
    val health by repository.connectionHealth.collectAsState()
    val driveTestState by repository.driveTestState.collectAsState()

    val isConnected = connState is ObdConnectionState.Connected
    val isConnecting = connState is ObdConnectionState.Connecting
    val isBusyDriveTest = driveTestState.isRunning

    var isRunningDiag by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }

    val readyText = tr("common.ready")
    var terminalInput by remember { mutableStateOf("ATRV") }
    var terminalOutput by remember { mutableStateOf(readyText) }
    var isSendingCmd by remember { mutableStateOf(false) }
    var pendingRaw by remember { mutableStateOf<String?>(null) }

    fun sendCmd(cmd: String) {
        scope.launch {
            isSendingCmd = true
            val res = repository.sendRawAtCommand(cmd)
            isSendingCmd = false
            terminalOutput = if (res.isSuccess) "> $cmd\n${res.getOrThrow()}"
            else "> $cmd\n${TranslationManager.t("obd_health.error_prefix", "message" to (res.exceptionOrNull()?.message ?: ""))}"
        }
    }

    pendingRaw?.let { cmd ->
        ObdCommandConfirmDialog(
            commandName = tr("obd_health.raw_command"),
            commandHex = cmd,
            enabled = isConnected && !isBusyDriveTest,
            description = tr("obd_health.raw_command_desc"),
            onConfirm = { pendingRaw = null; sendCmd(cmd) },
            onDismiss = { pendingRaw = null }
        )
    }

    PishkenerDialog(
        title = tr("obd_health.title"),
        subtitle = "${health.protocolName} · ${health.pollModeLabel}",
        icon = Icons.Rounded.Cable,
        maxHeightFraction = 0.86f,
        onDismissRequest = onDismiss,
        modifier = modifier,
        footer = {
            if (selectedTab == 0) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                isRunningDiag = true
                                repository.runConnectionDiagnostic()
                                isRunningDiag = false
                            }
                        },
                        enabled = !isRunningDiag && !isConnecting && !isBusyDriveTest,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (isRunningDiag) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("obd_health.testing"))
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("obd_health.check_link"))
                        }
                    }
                    when {
                        isConnecting -> OutlinedButton(onClick = { repository.cancelConnect() }, shape = RoundedCornerShape(10.dp)) { Text(tr("common.cancel")) }
                        isConnected -> OutlinedButton(onClick = { scope.launch { repository.disconnect() } }, shape = RoundedCornerShape(10.dp)) {
                            Text(tr("common.disconnect"), color = sem.fault)
                        }
                        else -> OutlinedButton(onClick = { scope.launch { repository.connect() } }, shape = RoundedCornerShape(10.dp)) { Text(tr("common.connect")) }
                    }
                }
            } else {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) { Text(tr("common.close")) }
            }
        }
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf(tr("obd_health.tab_health"), tr("obd_health.tab_at_monitor")).forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, 2),
                    label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        AnimatedContent(targetState = selectedTab, label = "inspectorTab") { tab ->
            if (tab == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricMiniCard(tr("obd_health.metric_battery"), health.batteryVoltage, Modifier.weight(1f))
                        MetricMiniCard(tr("obd_health.metric_rate"), if (health.queriesPerSecond > 0f) String.format(Locale.US, "%.1f q/s", health.queriesPerSecond) else tr("obd_health.metric_idle"), Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricMiniCard(tr("obd_health.metric_rtt"), if (health.roundTripTimeMs > 0L) "${health.roundTripTimeMs} ms" else "—", Modifier.weight(1f))
                        MetricMiniCard(tr("obd_health.metric_pids"), "${health.supportedPidCount}", Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricMiniCard(tr("obd_health.metric_mode"), health.pollModeLabel, Modifier.weight(1f))
                        MetricMiniCard(tr("obd_health.metric_drops"), "${health.droppedFrames}", Modifier.weight(1f))
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    SectionLabel(tr("obd_health.handshake_steps"))
                    if (health.diagnosticSteps.isEmpty()) {
                        Text(
                            tr("obd_health.handshake_hint"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        health.diagnosticSteps.forEach { step ->
                            val ok = step.status == StepStatus.PASSED
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (ok) sem.live else sem.fault,
                                    modifier = Modifier.size(16.dp).padding(top = 1.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(step.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                    Text(step.details, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            } else {
                LtrContent {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("ATI", "ATRV", "ATDP", "0100", "03").forEach { quick ->
                                OutlinedButton(
                                    onClick = { terminalInput = quick; sendCmd(quick) },
                                    enabled = isConnected && !isSendingCmd,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(quick, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = terminalInput,
                                onValueChange = { terminalInput = it.uppercase() },
                                placeholder = { Text(tr("obd_health.at_placeholder")) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    val cmd = terminalInput.trim()
                                    if (cmd.isNotBlank()) {
                                        if (isReadOnlyObdCommand(cmd)) sendCmd(cmd) else pendingRaw = cmd
                                    }
                                },
                                enabled = isConnected && !isSendingCmd && terminalInput.isNotBlank()
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = tr("common.send"), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(sem.codeBackground)
                                .padding(10.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                Text(
                                    text = terminalOutput,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = sem.codeText,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { clipboard.setText(AnnotatedString(terminalOutput)) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = tr("common.copy"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, letterSpacing = 0.7.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(2.dp))
        Text(value, style = TabularNumberStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}
