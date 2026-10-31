package com.pishkener.app.ui.screens.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.drivetest.DriveTestStatus
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.ui.components.CarSupportCheckDialog
import com.pishkener.app.ui.components.ConnectionBanner
import com.pishkener.app.ui.components.ConnectionRequiredNotice
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ObdConnectionHealthDialog
import com.pishkener.app.ui.components.SimpleGauge
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.components.VehicleProfileDialog
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch

enum class DashboardPreset(val title: String) {
    DAILY_COMMUTE("Daily Commute"),
    TRACK_PERFORMANCE("Track & Power")
}

@Composable
fun DashboardScreen(
    repository: PishkenerRepository,
    onNavigateToHud: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val connState by repository.connectionState.collectAsState()
    val connHealth by repository.connectionHealth.collectAsState()
    val liveSensors by repository.liveSensors.collectAsState()
    val activeVehicle by repository.activeVehicle.collectAsState()
    val activeCommands by repository.getCommandsForActiveVehicle().collectAsState(initial = emptyList())
    val supportStatus by repository.standardObdSupportStatus.collectAsState()
    val driveTestState by repository.driveTestState.collectAsState()

    val isConnected = connState is ObdConnectionState.Connected

    var selectedPreset by remember { mutableIntStateOf(0) }
    var isHudMode by remember { mutableStateOf(false) }
    var showInspectorDialog by remember { mutableStateOf(false) }
    var showVehicleDialog by remember { mutableStateOf(false) }
    var showCarSupportDialog by remember { mutableStateOf(false) }

    if (showInspectorDialog) {
        ObdConnectionHealthDialog(
            repository = repository,
            onDismiss = { showInspectorDialog = false }
        )
    }

    if (showVehicleDialog) {
        VehicleProfileDialog(
            repository = repository,
            onDismiss = { showVehicleDialog = false }
        )
    }

    if (showCarSupportDialog) {
        CarSupportCheckDialog(
            repository = repository,
            onDismiss = { showCarSupportDialog = false }
        )
    }

    // Live sensor snapshots
    val speed = liveSensors[StandardPids.SPEED.pid]?.value ?: 0f
    val rpm = liveSensors[StandardPids.RPM.pid]?.value ?: 0f
    val coolant = liveSensors[StandardPids.COOLANT_TEMP.pid]?.value ?: 0f
    val throttle = liveSensors[StandardPids.THROTTLE_POS.pid]?.value ?: 0f
    val load = liveSensors[StandardPids.ENGINE_LOAD.pid]?.value ?: 0f
    val maf = liveSensors[StandardPids.MAF.pid]?.value ?: 0f
    val stft = liveSensors[StandardPids.STFT_B1.pid]?.value ?: 0f
    val ltft = liveSensors[StandardPids.LTFT_B1.pid]?.value ?: 0f
    val battery = liveSensors[StandardPids.BATTERY_VOLTAGE.pid]?.value ?: 0f
    val timing = liveSensors[StandardPids.TIMING_ADVANCE.pid]?.value ?: 0f
    val o2Front = liveSensors[StandardPids.O2_VOLT_FRONT.pid]?.value ?: 0f
    val intakeTemp = liveSensors[StandardPids.INTAKE_TEMP.pid]?.value ?: 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        ConnectionBanner(
            connectionState = connState,
            connectionHealth = connHealth,
            onConnectClick = { scope.launch { repository.connect() } },
            onDisconnectClick = { scope.launch { repository.disconnect() } },
            onInspectorClick = { showInspectorDialog = true }
        )

        // Active Car Profile Header Card (Prominent on top across full width)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                .clickable { showVehicleDialog = true }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.DirectionsCar,
                    contentDescription = "Car Profile",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = activeVehicle?.let { "${it.year} ${it.make} ${it.model} ${it.trim}" }
                            ?: "Select Vehicle Profile",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "CHANGE",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                val generalCount = activeCommands.count { it.isGeneral }
                val oemCount = activeCommands.count { !it.isGeneral }
                Text(
                    text = activeVehicle?.let {
                        val cmdInfo = if (oemCount > 0) "$generalCount Std + $oemCount OEM Cmds" else "$generalCount Std OBD-II Cmds"
                        "${it.engineCode} • ${it.engineDisplacementLiters}L • $cmdInfo"
                    } ?: "Tap to add your car or generate with AI",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Action Controls Row (Placed under the car profile card)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AssistChip(
                onClick = { showCarSupportDialog = true },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Filled.FactCheck,
                        contentDescription = "Check Car Support",
                        tint = if (supportStatus != null && !supportStatus!!.recommendsAiOnlineSearch) CleanGreenDark else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                },
                label = {
                    Text(
                        text = if (supportStatus != null && !supportStatus!!.recommendsAiOnlineSearch) "Support: Ready" else "Check Car Support",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.height(32.dp)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showInspectorDialog = true }) {
                    Icon(
                        Icons.Default.Cable,
                        contentDescription = "OBD Device Inspector",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onNavigateToHud,
                    enabled = isConnected
                ) {
                    Icon(
                        Icons.Default.Flip,
                        contentDescription = "Toggle Windshield HUD Mirror",
                        tint = if (isConnected) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline
                    )
                }
                IconButton(onClick = onNavigateToSettings) {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = "Settings & Adapter Config",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Active Drive Test Status Strip if a test is running or paused
        AnimatedVisibility(visible = driveTestState.isInProgress) {
            val activeStep = driveTestState.currentStep
            val isRunning = driveTestState.status == DriveTestStatus.RUNNING
            val pillColor = if (isRunning) CleanGreenDark else WarningAmberDark
            val remSec = driveTestState.stepRemainingSeconds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(pillColor.copy(alpha = 0.12f))
                    .border(1.dp, pillColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    StatusPill(
                        label = if (isRunning) "DRIVE TEST LIVE" else "TEST PAUSED",
                        color = pillColor,
                        pulsing = isRunning
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = activeStep?.let { "Step ${it.stepIndex}/7: ${it.stepTitle}" } ?: "10-Min Drive Test",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                Text(
                    text = String.format("%02d:%02d", remSec / 60, remSec % 60),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    color = pillColor
                )
            }
        }

        AnimatedContent(
            targetState = isHudMode,
            label = "DashboardHudSwitch",
            modifier = Modifier.fillMaxSize()
        ) { hudActive ->
            if (hudActive) {
                // Windshield Head-Up Display (Mirrored Mode)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer(scaleX = -1f)
                    ) {
                        Text(
                            text = if (isConnected) "${speed.toInt()}" else "--",
                            fontSize = 96.sp,
                            fontWeight = FontWeight.Bold,
                            color = CleanGreenDark
                        )
                        Text(
                            text = "KM/H",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(32.dp))
                        Text(
                            text = if (isConnected) "${rpm.toInt()} RPM" else "-- RPM",
                            fontSize = 48.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (isConnected) "COOLANT: ${coolant.toInt()} °C" else "COOLANT: -- °C",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Dashboard Preset Tabs
                    ScrollableTabRow(
                        selectedTabIndex = selectedPreset,
                        edgePadding = 16.dp,
                        containerColor = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.primary,
                        divider = {}
                    ) {
                        DashboardPreset.entries.forEachIndexed { index, preset ->
                            Tab(
                                selected = selectedPreset == index,
                                onClick = { selectedPreset = index },
                                text = {
                                    Text(
                                        text = preset.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selectedPreset == index) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (!isConnected) {
                        ConnectionRequiredNotice(
                            message = "Gauges are in standby (--). Connect your OBD-II device above to stream live ECU sensor data.",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    AnimatedContent(
                        targetState = DashboardPreset.entries[selectedPreset],
                        label = "DashboardPresetContent",
                        modifier = Modifier.fillMaxSize()
                    ) { preset ->
                        when (preset) {
                            DashboardPreset.DAILY_COMMUTE -> {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    contentPadding = PaddingValues(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Speed",
                                                    value = speed,
                                                    unit = "km/h",
                                                    min = StandardPids.SPEED.min,
                                                    max = StandardPids.SPEED.max,
                                                    warningThreshold = 120f,
                                                    dangerThreshold = 150f,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Engine RPM",
                                                    value = rpm,
                                                    unit = "rpm",
                                                    min = StandardPids.RPM.min,
                                                    max = StandardPids.RPM.max,
                                                    warningThreshold = 5000f,
                                                    dangerThreshold = 6000f,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Coolant Temp",
                                                    value = coolant,
                                                    unit = "°C",
                                                    min = StandardPids.COOLANT_TEMP.min,
                                                    max = StandardPids.COOLANT_TEMP.max,
                                                    warningThreshold = 102f,
                                                    dangerThreshold = 110f,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Battery Volt",
                                                    value = battery,
                                                    unit = "Volts",
                                                    min = StandardPids.BATTERY_VOLTAGE.min,
                                                    max = StandardPids.BATTERY_VOLTAGE.max,
                                                    warningThreshold = 14.8f,
                                                    dangerThreshold = 15.2f,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Throttle Pos",
                                                    value = throttle,
                                                    unit = "%",
                                                    min = StandardPids.THROTTLE_POS.min,
                                                    max = StandardPids.THROTTLE_POS.max,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Engine Load",
                                                    value = load,
                                                    unit = "%",
                                                    min = StandardPids.ENGINE_LOAD.min,
                                                    max = StandardPids.ENGINE_LOAD.max,
                                                    warningThreshold = 85f,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            DashboardPreset.TRACK_PERFORMANCE -> {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    contentPadding = PaddingValues(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Short Fuel Trim",
                                                    value = stft,
                                                    unit = "% (B1)",
                                                    min = StandardPids.STFT_B1.min,
                                                    max = StandardPids.STFT_B1.max,
                                                    warningThreshold = 10f,
                                                    dangerThreshold = 18f,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Long Fuel Trim",
                                                    value = ltft,
                                                    unit = "% (B1)",
                                                    min = StandardPids.LTFT_B1.min,
                                                    max = StandardPids.LTFT_B1.max,
                                                    warningThreshold = 10f,
                                                    dangerThreshold = 15f,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "MAF Airflow",
                                                    value = maf,
                                                    unit = "g/s",
                                                    min = StandardPids.MAF.min,
                                                    max = StandardPids.MAF.max,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Timing Advance",
                                                    value = timing,
                                                    unit = "° BTDC",
                                                    min = StandardPids.TIMING_ADVANCE.min,
                                                    max = StandardPids.TIMING_ADVANCE.max,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "O2 B1S1 Volt",
                                                    value = o2Front,
                                                    unit = "V",
                                                    min = StandardPids.O2_VOLT_FRONT.min,
                                                    max = StandardPids.O2_VOLT_FRONT.max,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        DiagnosticCard {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                SimpleGauge(
                                                    label = "Intake Air",
                                                    value = intakeTemp,
                                                    unit = "°C",
                                                    min = StandardPids.INTAKE_TEMP.min,
                                                    max = StandardPids.INTAKE_TEMP.max,
                                                    warningThreshold = 55f,
                                                    isLive = isConnected
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                        }
                    }
                }
            }
        }
    }
}
