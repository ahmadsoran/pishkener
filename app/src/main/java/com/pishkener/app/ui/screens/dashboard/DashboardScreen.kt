package com.pishkener.app.ui.screens.dashboard

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FactCheck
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.mitsubishi.MitsubishiGalantEngine
import com.pishkener.app.domain.pid.StandardPids
import com.pishkener.app.ui.components.CarSupportCheckDialog
import com.pishkener.app.ui.components.ConnectionBanner
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ObdConnectionHealthDialog
import com.pishkener.app.ui.components.SimpleGauge
import com.pishkener.app.ui.components.VehicleProfileDialog
import com.pishkener.app.ui.theme.CleanGreenDark
import kotlinx.coroutines.launch

enum class DashboardPreset(val title: String) {
    DAILY_COMMUTE("Daily Commute"),
    TRACK_PERFORMANCE("Track & Power"),
    GALANT_MUT2("Galant 2000 ES (MUT-II)")
}

@Composable
fun DashboardScreen(
    repository: PishkenerRepository,
    onNavigateToHud: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val activeVehicle by repository.activeVehicle.collectAsState()
    val connectionState by repository.connectionState.collectAsState()
    val connectionHealth by repository.connectionHealth.collectAsState()
    val sensors by repository.liveSensors.collectAsState()
    var selectedPresetIndex by remember { mutableIntStateOf(0) }
    var showInspectorDialog by remember { mutableStateOf(false) }
    var showVehicleDialog by remember { mutableStateOf(false) }
    var showCarSupportDialog by remember { mutableStateOf(false) }
    val presets = DashboardPreset.values()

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Connection Bar with live battery and fps
        ConnectionBanner(
            connectionState = connectionState,
            connectionHealth = connectionHealth,
            onConnectClick = {
                scope.launch { repository.connect() }
            },
            onDisconnectClick = {
                scope.launch { repository.disconnect() }
            },
            onInspectorClick = {
                showInspectorDialog = true
            }
        )

        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { showVehicleDialog = true }
            ) {
                Text(
                    text = "Live Vehicle Telemetry",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = activeVehicle?.let { "${it.year} ${it.make} ${it.model} ${it.trim}" }
                        ?: "Select Vehicle Profile",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            IconButton(onClick = { showVehicleDialog = true }) {
                Icon(Icons.Default.DirectionsCar, contentDescription = "Car Profiles", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { showInspectorDialog = true }) {
                Icon(Icons.Default.Cable, contentDescription = "OBD Link Inspector", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onNavigateToHud) {
                Icon(Icons.Default.Flip, contentDescription = "HUD Mode", tint = MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = onNavigateToSettings) {
                Icon(Icons.Default.Tune, contentDescription = "Settings", tint = MaterialTheme.colorScheme.onSurface)
            }
        }

        // Action Chip Row: Check Car Support + Get Car Commands with AI
        androidx.compose.foundation.lazy.LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                AssistChip(
                    onClick = { showCarSupportDialog = true },
                    leadingIcon = {
                        Icon(
                            Icons.Default.FactCheck,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = CleanGreenDark
                        )
                    },
                    label = {
                        Text(
                            text = "Check Car Support",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = CleanGreenDark.copy(alpha = 0.14f)
                    )
                )
            }

            item {
                AssistChip(
                    onClick = { showVehicleDialog = true },
                    leadingIcon = {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    label = {
                        Text(
                            text = "Get Car Commands with AI",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                )
            }

            item {
                AssistChip(
                    onClick = { showVehicleDialog = true },
                    label = {
                        Text(
                            text = activeVehicle?.let { "${it.engineCode} • ${it.engineDisplacementLiters}L" } ?: "Standard ECU",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
            }
        }

        // Preset Tab Selector
        ScrollableTabRow(
            selectedTabIndex = selectedPresetIndex,
            edgePadding = 16.dp,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            presets.forEachIndexed { index, preset ->
                Tab(
                    selected = selectedPresetIndex == index,
                    onClick = { selectedPresetIndex = index },
                    text = {
                        Text(
                            text = preset.title,
                            fontWeight = if (selectedPresetIndex == index) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Dials Grid based on selected preset
        when (presets[selectedPresetIndex]) {
            DashboardPreset.DAILY_COMMUTE -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Speed",
                                value = sensors[StandardPids.SPEED.pid]?.value ?: 0f,
                                unit = "km/h",
                                min = 0f,
                                max = 220f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "RPM",
                                value = sensors[StandardPids.RPM.pid]?.value ?: 0f,
                                unit = "RPM",
                                min = 0f,
                                max = 7000f,
                                dangerThreshold = 6000f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Coolant",
                                value = sensors[StandardPids.COOLANT_TEMP.pid]?.value ?: 0f,
                                unit = "°C",
                                min = 0f,
                                max = 130f,
                                warningThreshold = 100f,
                                dangerThreshold = 115f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Fuel Trim",
                                value = sensors[StandardPids.STFT_B1.pid]?.value ?: 0f,
                                unit = "%",
                                min = -25f,
                                max = 25f,
                                warningThreshold = 15f
                            )
                        }
                    }
                }
            }

            DashboardPreset.TRACK_PERFORMANCE -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Throttle",
                                value = sensors[StandardPids.THROTTLE_POS.pid]?.value ?: 0f,
                                unit = "%",
                                min = 0f,
                                max = 100f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Engine Load",
                                value = sensors[StandardPids.ENGINE_LOAD.pid]?.value ?: 0f,
                                unit = "%",
                                min = 0f,
                                max = 100f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "MAF Airflow",
                                value = sensors[StandardPids.MAF.pid]?.value ?: 0f,
                                unit = "g/s",
                                min = 0f,
                                max = 160f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Timing",
                                value = sensors[StandardPids.TIMING_ADVANCE.pid]?.value ?: 0f,
                                unit = "°",
                                min = -10f,
                                max = 45f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Front O2",
                                value = sensors[StandardPids.O2_VOLT_FRONT.pid]?.value ?: 0f,
                                unit = "V",
                                min = 0f,
                                max = 1.0f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Battery",
                                value = sensors[StandardPids.BATTERY_VOLTAGE.pid]?.value ?: 0f,
                                unit = "V",
                                min = 9f,
                                max = 16f
                            )
                        }
                    }
                }
            }

            DashboardPreset.GALANT_MUT2 -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Knock Sum",
                                value = sensors[MitsubishiGalantEngine.MUT_KNOCK_SUM.pid]?.value ?: 0f,
                                unit = "Count",
                                min = 0f,
                                max = 20f,
                                warningThreshold = 3f,
                                dangerThreshold = 6f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Karman MAF",
                                value = sensors[MitsubishiGalantEngine.MUT_KARMAN_MAF.pid]?.value ?: 0f,
                                unit = "Hz",
                                min = 0f,
                                max = 2000f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Octane Rating",
                                value = sensors[MitsubishiGalantEngine.MUT_OCTANE_LEVEL.pid]?.value ?: 0f,
                                unit = "%",
                                min = 50f,
                                max = 100f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "ATF Temp",
                                value = sensors[MitsubishiGalantEngine.MUT_ATF_TEMP.pid]?.value ?: 0f,
                                unit = "°C",
                                min = 20f,
                                max = 150f,
                                warningThreshold = 105f,
                                dangerThreshold = 115f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "ISC Stepper",
                                value = sensors[MitsubishiGalantEngine.MUT_ISC_STEPS.pid]?.value ?: 0f,
                                unit = "Steps",
                                min = 0f,
                                max = 255f
                            )
                        }
                    }
                    item {
                        DiagnosticCard {
                            SimpleGauge(
                                label = "Active Gear",
                                value = sensors[MitsubishiGalantEngine.MUT_ACTIVE_GEAR.pid]?.value ?: 0f,
                                unit = "Gear",
                                min = 0f,
                                max = 4f
                            )
                        }
                    }
                }
            }
        }
    }
}
