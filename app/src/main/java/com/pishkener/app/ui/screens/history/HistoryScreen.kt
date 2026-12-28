package com.pishkener.app.ui.screens.history

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.SessionType
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ExportResultHost
import com.pishkener.app.ui.components.ScreenHeader
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.components.rememberFileExporter
import com.pishkener.app.ui.theme.LocalPishkenerColors
import kotlinx.coroutines.launch

private enum class LogFilter(val labelKey: String) {
    ALL("history.filter_all"),
    SCANS("history.filter_scans"),
    DRIVE_TESTS("history.filter_drive_tests")
}

@Composable
fun HistoryScreen(
    repository: PishkenerRepository,
    onNavigateToAiReport: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val allSessions by repository.getSessions().collectAsState(initial = emptyList())
    val availableLogs by repository.availableCarLogs.collectAsState()
    val exporter = rememberFileExporter()

    var selectedSessionId by remember { mutableStateOf<Long?>(null) }
    var filter by remember { mutableStateOf(LogFilter.ALL) }

    LaunchedEffect(allSessions) { repository.refreshAvailableCarLogs() }
    ExportResultHost(exporter)

    AnimatedContent(
        targetState = selectedSessionId,
        transitionSpec = { fadeIn().togetherWith(fadeOut()) },
        label = "historyTransition"
    ) { currentId ->
        if (currentId != null) {
            LogDetailsScreen(
                sessionId = currentId,
                repository = repository,
                onBack = { selectedSessionId = null },
                onAskAi = {
                    selectedSessionId = null
                    onNavigateToAiReport()
                }
            )
        } else {
            val filtered = remember(availableLogs, filter) {
                when (filter) {
                    LogFilter.ALL -> availableLogs
                    LogFilter.SCANS -> availableLogs.filter { it.sessionType == SessionType.QUICK_SCAN }
                    LogFilter.DRIVE_TESTS -> availableLogs.filter { it.sessionType == SessionType.DRIVE_TEST }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp)
            ) {
                ScreenHeader(
                    title = tr("history.title"),
                    subtitle = tr(
                        if (availableLogs.size == 1) "history.subtitle_one" else "history.subtitle_other",
                        "count" to availableLogs.size
                    ),
                    trailing = {
                        if (availableLogs.isNotEmpty()) {
                            IconButton(onClick = onNavigateToAiReport) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = tr("history.analyze_with_ai"), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    LogFilter.entries.forEach { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(tr(f.labelKey), fontSize = 11.5.sp) }
                        )
                    }
                }

                if (filtered.isEmpty()) {
                    DiagnosticCard {
                        Text(tr("history.empty_title"), style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            tr("history.empty_subtitle"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.sessionId }) { log ->
                            val badgeColor = when {
                                log.dtcCodes.isNotEmpty() -> sem.fault
                                log.sessionType == SessionType.DRIVE_TEST -> sem.live
                                else -> MaterialTheme.colorScheme.primary
                            }
                            DiagnosticCard(
                                padding = 12.dp,
                                modifier = Modifier.clickable { selectedSessionId = log.sessionId }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusPill(
                                                text = if (log.dtcCodes.isNotEmpty()) tr("history.dtc_badge", "count" to log.dtcCodes.size)
                                                else if (log.driveTestScore != null) tr("history.score_badge", "score" to log.driveTestScore)
                                                else log.sessionType.name.replace('_', ' '),
                                                color = badgeColor
                                            )
                                            Text(log.formattedDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Text("${log.vehicleYear} ${log.vehicleMake} ${log.vehicleModel}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(log.testTypeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { scope.launch { repository.deleteCarLog(log.sessionId) } }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = tr("common.delete"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
