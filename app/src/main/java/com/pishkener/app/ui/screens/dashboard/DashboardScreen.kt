package com.pishkener.app.ui.screens.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.PidDefinition
import com.pishkener.app.core.model.PollingFocus
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.drivetest.DriveTestStatus
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.components.ConnectionBanner
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ObdConnectionHealthDialog
import com.pishkener.app.ui.components.SensorWaveformStrip
import com.pishkener.app.ui.components.SimpleGauge
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.components.VehicleProfileDialog
import com.pishkener.app.ui.theme.LocalPishkenerColors
import com.pishkener.app.ui.theme.TabularNumberStyle
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private enum class DashboardPreset(val labelKey: String, val focus: PollingFocus) {
    DRIVE("dashboard.preset_drive", PollingFocus.DASHBOARD_DRIVE),
    FUEL_AIR("dashboard.preset_fuel_air", PollingFocus.DASHBOARD_FUEL_AIR),
    ALL("dashboard.preset_all", PollingFocus.DASHBOARD_ALL)
}

private data class TileSpec(
    val pid: PidDefinition,
    val warn: Float? = null,
    val danger: Float? = null,
    val bipolar: Boolean = false
)

@Composable
fun DashboardScreen(
    repository: PishkenerRepository,
    onNavigateToHud: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToDriveTest: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val connState by repository.connectionState.collectAsState()
    val connHealth by repository.connectionHealth.collectAsState()
    val liveSensors by repository.liveSensors.collectAsState()
    val waveforms by repository.sensorWaveforms.collectAsState()
    val activeVehicle by repository.activeVehicle.collectAsState()
    val driveTestState by repository.driveTestState.collectAsState()

    val isEcuLive = connState is ObdConnectionState.Connected && (connState as ObdConnectionState.Connected).isEcuResponding

    var selectedPresetIdx by remember { mutableIntStateOf(0) }
    val selectedPreset = DashboardPreset.entries[selectedPresetIdx]
    var showInspectorDialog by remember { mutableStateOf(false) }
    var showVehicleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(selectedPreset) {
        repository.setActivePollingFocus(selectedPreset.focus)
    }

    if (showInspectorDialog) {
        ObdConnectionHealthDialog(repository = repository, onDismiss = { showInspectorDialog = false })
    }
    if (showVehicleDialog) {
        VehicleProfileDialog(repository = repository, onDismiss = { showVehicleDialog = false })
    }

    val speed = liveSensors[StandardPids.SPEED.pid]?.value ?: 0f
    val rpm = liveSensors[StandardPids.RPM.pid]?.value ?: 0f

    val tiles = remember(selectedPreset) {
        when (selectedPreset) {
            DashboardPreset.DRIVE -> listOf(
                TileSpec(StandardPids.COOLANT_TEMP, warn = 102f, danger = 110f),
                TileSpec(StandardPids.BATTERY_VOLTAGE, warn = 14.9f, danger = 15.4f),
                TileSpec(StandardPids.THROTTLE_POS),
                TileSpec(StandardPids.ENGINE_LOAD, warn = 85f, danger = 95f)
            )
            DashboardPreset.FUEL_AIR -> listOf(
                TileSpec(StandardPids.STFT_B1, warn = 10f, danger = 18f, bipolar = true),
                TileSpec(StandardPids.LTFT_B1, warn = 10f, danger = 15f, bipolar = true),
                TileSpec(StandardPids.MAF),
                TileSpec(StandardPids.MAP),
                TileSpec(StandardPids.O2_VOLT_FRONT),
                TileSpec(StandardPids.TIMING_ADVANCE)
            )
            DashboardPreset.ALL -> listOf(
                TileSpec(StandardPids.COOLANT_TEMP, warn = 102f, danger = 110f),
                TileSpec(StandardPids.BATTERY_VOLTAGE),
                TileSpec(StandardPids.THROTTLE_POS),
                TileSpec(StandardPids.ENGINE_LOAD, warn = 85f),
                TileSpec(StandardPids.STFT_B1, warn = 10f, danger = 18f, bipolar = true),
                TileSpec(StandardPids.LTFT_B1, warn = 10f, danger = 15f, bipolar = true),
                TileSpec(StandardPids.MAF),
                TileSpec(StandardPids.MAP),
                TileSpec(StandardPids.TIMING_ADVANCE),
                TileSpec(StandardPids.INTAKE_TEMP, warn = 55f),
                TileSpec(StandardPids.O2_VOLT_FRONT),
                TileSpec(StandardPids.O2_VOLT_REAR),
                TileSpec(StandardPids.FUEL_LEVEL),
                TileSpec(StandardPids.BAROMETRIC_PRESSURE)
            )
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Compact Top Row: Vehicle selector pill + HUD + Settings
        item(span = { GridItemSpan(2) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable { showVehicleDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.DirectionsCar,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" } ?: tr("dashboard.select_vehicle"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = tr("dashboard.switch_vehicle"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onNavigateToHud) {
                        Icon(
                            Icons.Rounded.Flip,
                            contentDescription = tr("dashboard.windshield_hud"),
                            tint = if (isEcuLive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = tr("dashboard.settings"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }

        // 2. Single-line Live Link Strip
        item(span = { GridItemSpan(2) }) {
            ConnectionBanner(
                connectionState = connState,
                connectionHealth = connHealth,
                onConnectClick = { scope.launch { repository.connect() } },
                onDisconnectClick = { scope.launch { repository.disconnect() } },
                onCancelClick = { repository.cancelConnect() },
                onInspectorClick = { showInspectorDialog = true }
            )
        }

        // 3. Active Drive Test Strip (only while active)
        if (driveTestState.isInProgress) {
            item(span = { GridItemSpan(2) }) {
                val isRunning = driveTestState.status == DriveTestStatus.RUNNING
                val accent = if (isRunning) sem.live else sem.caution
                val remSec = driveTestState.stepRemainingSeconds
                DiagnosticCard(
                    borderColor = accent.copy(alpha = 0.45f),
                    padding = 10.dp,
                    modifier = Modifier.clickable { onNavigateToDriveTest() }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            StatusPill(label = tr(if (isRunning) "dashboard.live_test" else "dashboard.paused"), color = accent, pulsing = isRunning)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = driveTestState.currentStep?.let {
                                    tr("dashboard.step_label", "index" to it.stepIndex, "title" to tr("drive_test.step_${it.stepIndex}_title"))
                                } ?: tr("dashboard.drive_test"),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", remSec / 60, remSec % 60),
                            style = TabularNumberStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                            color = accent
                        )
                    }
                }
            }
        }

        // 4. Hero Instrument Cluster: Speed & RPM radial gauges side by side
        item(span = { GridItemSpan(2) }) {
            DiagnosticCard(padding = 12.dp, cornerRadius = 18.dp) {
                LtrContent {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SimpleGauge(
                            label = tr("dashboard.speed"),
                            value = speed,
                            unit = "km/h",
                            min = 0f,
                            max = 240f,
                            warningThreshold = 130f,
                            dangerThreshold = 160f,
                            isLive = isEcuLive,
                            size = 148.dp
                        )
                        SimpleGauge(
                            label = tr("dashboard.rpm"),
                            value = rpm,
                            unit = "rpm",
                            min = 0f,
                            max = 8000f,
                            warningThreshold = 5500f,
                            dangerThreshold = 6500f,
                            isLive = isEcuLive,
                            size = 148.dp
                        )
                    }
                }
                AnimatedVisibility(visible = isEcuLive) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = tr(
                                "dashboard.telemetry_meta",
                                "mode" to connHealth.pollModeLabel,
                                "rtt" to connHealth.roundTripTimeMs,
                                "pids" to connHealth.supportedPidCount
                            ),
                            style = TabularNumberStyle.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 5. Segmented Preset Switcher
        item(span = { GridItemSpan(2) }) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                DashboardPreset.entries.forEachIndexed { idx, preset ->
                    SegmentedButton(
                        selected = idx == selectedPresetIdx,
                        onClick = { selectedPresetIdx = idx },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = DashboardPreset.entries.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            activeContentColor = MaterialTheme.colorScheme.primary,
                            inactiveContainerColor = MaterialTheme.colorScheme.surface,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            activeBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            inactiveBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                        ),
                        label = {
                            Text(
                                text = tr(preset.labelKey),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (idx == selectedPresetIdx) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    )
                }
            }
        }

        // 6. Live Sparkline Telemetry Tiles
        items(tiles, key = { it.pid.pid }) { spec ->
            val reading = liveSensors[spec.pid.pid]
            val series = waveforms[spec.pid.pid].orEmpty()
            val hasData = isEcuLive && reading != null
            val rawVal = reading?.value ?: 0f
            val evalVal = if (spec.bipolar) abs(rawVal) else rawVal
            val accent: Color = when {
                !hasData -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                spec.danger != null && evalVal >= spec.danger -> sem.fault
                spec.warn != null && evalVal >= spec.warn -> sem.caution
                else -> MaterialTheme.colorScheme.primary
            }

            DiagnosticCard(padding = 12.dp, cornerRadius = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = spec.pid.shortLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = spec.pid.unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                val formatted = when {
                    !hasData -> "—"
                    spec.bipolar -> String.format(Locale.US, "%+.1f", rawVal)
                    spec.pid.max >= 100f && spec.pid.unit != "g/s" -> "${rawVal.toInt()}"
                    else -> String.format(Locale.US, "%.1f", rawVal)
                }
                Text(
                    text = formatted,
                    style = TabularNumberStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
                    color = if (hasData) {
                        if (accent == sem.fault || accent == sem.caution) accent else MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                LtrContent {
                    SensorWaveformStrip(
                        samples = if (hasData) series else emptyList(),
                        min = spec.pid.min,
                        max = spec.pid.max,
                        height = 28.dp,
                        lineColor = accent
                    )
                }
            }
        }

        item(span = { GridItemSpan(2) }) { Spacer(modifier = Modifier.height(8.dp)) }
    }
}
