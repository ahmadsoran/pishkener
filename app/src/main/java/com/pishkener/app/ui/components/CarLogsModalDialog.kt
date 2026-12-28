package com.pishkener.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.CarLogSummary
import com.pishkener.app.core.model.SessionType
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch

@Composable
fun CarLogsModalDialog(
    availableLogs: List<CarLogSummary>,
    attachedLogs: List<CarLogSummary>,
    activeVehicleId: Long?,
    activeVehicleName: String,
    activeVehicleFullDetails: String = "",
    canSnapshotCurrentState: Boolean = true,
    onSnapshotCurrentState: suspend () -> CarLogSummary?,
    onDeleteLog: (Long) -> Unit,
    onApplySelection: (List<CarLogSummary>) -> Unit,
    onApplyAndAnalyzeNow: (List<CarLogSummary>) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var filterActiveCarOnly by remember { mutableStateOf(false) }
    var selectedIds by remember(attachedLogs, availableLogs) {
        val initial = attachedLogs.map { it.sessionId }.toSet()
        if (initial.isEmpty() && availableLogs.isNotEmpty()) {
            mutableStateOf(setOf(availableLogs.first().sessionId))
        } else {
            mutableStateOf(initial)
        }
    }

    val filteredLogs = remember(availableLogs, filterActiveCarOnly, activeVehicleId) {
        if (filterActiveCarOnly && activeVehicleId != null) {
            availableLogs.filter { it.vehicleId == activeVehicleId }
        } else {
            availableLogs
        }
    }

    val chosenLogs = availableLogs.filter { selectedIds.contains(it.sessionId) }
    val primaryFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { primaryFocusRequester.requestFocus() }
    }

    PishkenerDialog(
        title = tr("car_logs_dialog.title"),
        subtitle = tr("car_logs_dialog.subtitle"),
        icon = Icons.Default.History,
        maxHeightFraction = 0.88f,
        onDismissRequest = onDismiss,
        modifier = modifier,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text(tr("common.cancel"), maxLines = 1)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            onApplySelection(chosenLogs)
                            onDismiss()
                        }
                    ) {
                        Text(
                            text = if (chosenLogs.isEmpty()) tr("car_logs_dialog.detach")
                            else tr("car_logs_dialog.insert_count", "count" to chosenLogs.size),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = {
                            onApplyAndAnalyzeNow(chosenLogs)
                            onDismiss()
                        },
                        enabled = chosenLogs.isNotEmpty(),
                        modifier = Modifier.focusRequester(primaryFocusRequester),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(tr("car_logs_dialog.insert_ask_ai"), fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    ) {
        if (activeVehicleFullDetails.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CleanGreenDark.copy(alpha = 0.12f))
                    .border(1.dp, CleanGreenDark.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.DirectionsCar,
                    contentDescription = null,
                    tint = CleanGreenDark,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("car_logs_dialog.active_car_banner"),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = CleanGreenDark
                    )
                    Text(
                        text = activeVehicleFullDetails,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Filter & Snapshot Action Row
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = !filterActiveCarOnly,
                    onClick = { filterActiveCarOnly = false },
                    label = { Text(tr("car_logs_dialog.all_cars", "count" to availableLogs.size), fontSize = 11.sp, maxLines = 1) }
                )
            }
            if (activeVehicleId != null) {
                item {
                    FilterChip(
                        selected = filterActiveCarOnly,
                        onClick = { filterActiveCarOnly = true },
                        label = { Text(tr("car_logs_dialog.active_car", "name" to activeVehicleName), fontSize = 11.sp, maxLines = 1) }
                    )
                }
            }
            item {
                AssistChip(
                    onClick = {
                        if (canSnapshotCurrentState) {
                            scope.launch {
                                val created = onSnapshotCurrentState()
                                if (created != null) {
                                    selectedIds = selectedIds + created.sessionId
                                }
                            }
                        }
                    },
                    enabled = canSnapshotCurrentState,
                    leadingIcon = {
                        Icon(
                            Icons.Default.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = if (canSnapshotCurrentState) CleanGreenDark else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    label = {
                        Text(
                            text = tr(if (canSnapshotCurrentState) "car_logs_dialog.log_current_state" else "car_logs_dialog.log_state_offline"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
        }

        // Select All / Clear Row
        if (filteredLogs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("car_logs_dialog.selected_count", "selected" to selectedIds.size, "total" to filteredLogs.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Row {
                    TextButton(
                        onClick = { selectedIds = filteredLogs.map { it.sessionId }.toSet() }
                    ) {
                        Text(tr("car_logs_dialog.select_all"), fontSize = 11.sp)
                    }
                    TextButton(
                        onClick = { selectedIds = emptySet() }
                    ) {
                        Text(tr("common.clear"), fontSize = 11.sp)
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
        Spacer(modifier = Modifier.height(8.dp))

        if (filteredLogs.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp, horizontal = 12.dp)
            ) {
                Icon(
                    Icons.Default.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(42.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = tr("car_logs_dialog.empty_title"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = tr("car_logs_dialog.empty_subtitle"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        scope.launch {
                            val created = onSnapshotCurrentState()
                            if (created != null) {
                                selectedIds = selectedIds + created.sessionId
                            }
                        }
                    },
                    enabled = canSnapshotCurrentState
                ) {
                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr(if (canSnapshotCurrentState) "car_logs_dialog.record_current" else "car_logs_dialog.connect_to_record"))
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                filteredLogs.forEach { log ->
                    val isSelected = selectedIds.contains(log.sessionId)
                    CarLogItemCard(
                        log = log,
                        isSelected = isSelected,
                        onToggle = {
                            selectedIds = if (isSelected) {
                                selectedIds - log.sessionId
                            } else {
                                selectedIds + log.sessionId
                            }
                        },
                        onDelete = {
                            selectedIds = selectedIds - log.sessionId
                            onDeleteLog(log.sessionId)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CarLogItemCard(
    log: CarLogSummary,
    isSelected: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
        animationSpec = tween(200),
        label = "LogCardBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        },
        animationSpec = tween(200),
        label = "LogCardBg"
    )

    val badgeColor = when (log.sessionType) {
        SessionType.DRIVE_TEST -> CleanGreenDark
        SessionType.QUICK_SCAN -> WarningAmberDark
        else -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable { onToggle() }
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                Icons.Default.CalendarToday,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = log.formattedDate,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeColor.copy(alpha = 0.18f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = log.testTypeLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(26.dp)
            ) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = tr("car_logs_dialog.delete_log"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.DirectionsCar,
                contentDescription = null,
                tint = CleanGreenDark,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = log.carDisplayTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Text(
            text = tr("car_logs_dialog.protocol_adapter", "protocol" to log.protocolUsed, "adapter" to log.adapterName),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 21.dp, top = 2.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        if (log.driveTestScore != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0E1525))
                    .padding(8.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = tr("car_logs_dialog.drive_test_score", "score" to log.driveTestScore),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = CleanGreenDark
                        )
                        Text(
                            text = tr("car_logs_dialog.steps_passed", "passed" to (log.driveTestStepsPassed ?: 0), "total" to (log.driveTestTotalSteps ?: 7)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    log.driveTestGrades?.let { grades ->
                        Text(
                            text = grades,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    log.driveTestAnomalies.forEach { anomaly ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 3.dp)
                        ) {
                            Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = WarningAmberDark,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = anomaly,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = WarningAmberDark
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        Text(
            text = if (log.dtcCodes.isEmpty()) {
                tr("car_logs_dialog.dtcs_zero")
            } else {
                tr("car_logs_dialog.dtcs_count", "count" to log.dtcCodes.size, "codes" to log.dtcCodes.joinToString(", "))
            },
            style = MaterialTheme.typography.labelSmall,
            fontSize = 11.sp,
            color = if (log.dtcCodes.isEmpty()) CleanGreenDark else ErrorRedDark,
            fontWeight = FontWeight.SemiBold
        )

        Text(
            text = log.telemetrySummary,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
