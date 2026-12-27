package com.pishkener.app.ui.screens.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.export.ReportBuilder
import com.pishkener.app.data.LogFullDetails
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ExportFormat
import com.pishkener.app.ui.components.ExportResultHost
import com.pishkener.app.ui.components.SectionLabel
import com.pishkener.app.ui.components.SensorWaveformStrip
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.components.rememberFileExporter
import com.pishkener.app.ui.theme.LocalPishkenerColors
import com.pishkener.app.ui.theme.TabularNumberStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LogDetailsScreen(
    sessionId: Long,
    repository: PishkenerRepository,
    onBack: () -> Unit,
    onAskAi: () -> Unit = {}
) {
    BackHandler { onBack() }

    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val clipboard = LocalClipboardManager.current
    val exporter = rememberFileExporter()

    var details by remember(sessionId) { mutableStateOf<LogFullDetails?>(null) }
    var loading by remember(sessionId) { mutableStateOf(true) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(sessionId) {
        loading = true
        details = repository.getFullLogDetails(sessionId)
        loading = false
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    ExportResultHost(exporter)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp)
    ) {
        // Slim Header
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = details?.summary?.testTypeLabel ?: "Session Details",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            details?.let { d ->
                IconButton(onClick = {
                    clipboard.setText(AnnotatedString(d.summary.knowledgeReport))
                    copied = true
                }) {
                    Icon(
                        if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Copy report",
                        tint = if (copied) sem.live else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = {
                    scope.launch {
                        repository.deleteCarLog(sessionId)
                        onBack()
                    }
                }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = sem.fault, modifier = Modifier.size(19.dp))
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

        if (loading) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            }
        } else if (details == null) {
            DiagnosticCard(modifier = Modifier.padding(top = 16.dp)) {
                Text("Log not found.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            val d = details!!
            val points = d.telemetryPoints.reversed()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DiagnosticCard(padding = 14.dp) {
                    Text(d.summary.carDisplayTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("${d.summary.formattedDate} · ${d.summary.protocolUsed}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(d.summary.telemetrySummary, style = TabularNumberStyle.copy(fontSize = 12.sp), color = MaterialTheme.colorScheme.onSurface)
                }

                // Actions row
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            repository.chatAssistant.setAttachedLogs(listOf(d.summary))
                            onAskAi()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Analyze with AI")
                    }
                    OutlinedButton(
                        onClick = {
                            exporter.export(
                                format = ExportFormat.CSV,
                                suggestedName = "pishkener_log_$sessionId"
                            ) {
                                ReportBuilder.sessionTelemetryCsv(sessionId, repository.getAllTelemetry(sessionId))
                            }
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("CSV")
                    }
                }

                if (points.size >= 2) {
                    SectionLabel("Telemetry Trace")
                    DiagnosticCard(padding = 12.dp) {
                        Text("RPM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SensorWaveformStrip(points.map { it.engineRpm }, 0f, (points.maxOfOrNull { it.engineRpm } ?: 6000f).coerceAtLeast(3000f), height = 44.dp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Speed (km/h)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SensorWaveformStrip(points.map { it.speedKph }, 0f, (points.maxOfOrNull { it.speedKph } ?: 120f).coerceAtLeast(60f), height = 44.dp, lineColor = sem.live)
                    }
                }

                SectionLabel("Trouble Codes (${d.dtcs.size})")
                if (d.dtcs.isEmpty()) {
                    DiagnosticCard(padding = 12.dp) {
                        Text("No DTCs recorded in this session.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    d.dtcs.forEach { dtc ->
                        DiagnosticCard(padding = 12.dp, borderColor = sem.fault.copy(alpha = 0.4f)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(dtc.dtcCode, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = sem.fault)
                                StatusPill(text = dtc.state.name, color = sem.fault)
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(dtc.standardTitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                d.driveTest?.let { dt ->
                    SectionLabel("Drive Test (${dt.overallScore}/100)")
                    DiagnosticCard(padding = 12.dp) {
                        d.driveSteps.forEach { step ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${step.stepIndex}. ${step.stepTitle}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Text(
                                    text = when {
                                        step.anomalyDetected -> "Anomaly"
                                        step.stepPassed -> "Pass"
                                        else -> "Incomplete"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        step.anomalyDetected -> sem.caution
                                        step.stepPassed -> sem.live
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
