package com.pishkener.app.ui.screens.diagnostics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.database.entity.CommandCategory
import com.pishkener.app.core.database.entity.DTCRecordEntity
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.core.model.DtcState
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.pid.DtcDatabase
import com.pishkener.app.ui.components.AiCommandProvenanceBlock
import com.pishkener.app.ui.components.ObdCommandConfirmDialog
import com.pishkener.app.ui.components.isReadOnlyObdCommand
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.ui.components.ConnectionRequiredNotice
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.VehicleProfileDialog
import com.pishkener.app.ui.theme.AutomotiveBlueDark
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TerminalLogEntry(
    val timestamp: String,
    val command: String,
    val response: String,
    val isError: Boolean = false
)

@Composable
fun DiagnosticsScreen(repository: PishkenerRepository) {
    val scope = rememberCoroutineScope()
    var selectedTabIndex by remember { mutableIntStateOf(0) }

    val activeVehicle by repository.activeVehicle.collectAsState()
    val connectionState by repository.connectionState.collectAsState()
    val driveTest by repository.driveTestMachine.state.collectAsState()
    val isConnected = connectionState is ObdConnectionState.Connected
    // Live ECU actions need a link and must never interleave with a running drive test
    val actionsEnabled = isConnected && !driveTest.isInProgress
    val vehicleCommands by repository.getOemCommandsForActiveVehicle().collectAsState(initial = emptyList())

    val vehicleTabTitle = activeVehicle?.let { "${it.make} ${it.model}" } ?: "Vehicle Controls"
    val tabs = listOf("DTC Codes", vehicleTabTitle, "OBD Write / Terminal")

    var showProfileDialog by remember { mutableStateOf(false) }

    // DTC State
    var isScanning by remember { mutableStateOf(false) }
    var detectedDtcs by remember { mutableStateOf<List<DTCRecordEntity>>(emptyList()) }
    var scanCompleted by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var actionFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var isFeedbackError by remember { mutableStateOf(false) }

    // Dynamic Vehicle Execution State
    var isExecutingCmd by remember { mutableStateOf(false) }
    var executingCmdName by remember { mutableStateOf<String?>(null) }

    var pendingVehicleCommand by remember { mutableStateOf<VehicleCommandEntity?>(null) }
    var pendingRawCommand by remember { mutableStateOf<String?>(null) }

    // Terminal State
    var rawInputText by remember { mutableStateOf("") }
    var isSendingRaw by remember { mutableStateOf(false) }
    val terminalLogs = remember { mutableStateListOf<TerminalLogEntry>() }

    if (showProfileDialog) {
        VehicleProfileDialog(
            repository = repository,
            onDismiss = { showProfileDialog = false }
        )
    }

    fun runVehicleCommand(cmd: VehicleCommandEntity) {
        scope.launch {
            isExecutingCmd = true
            executingCmdName = cmd.name
            val res = if (cmd.category == CommandCategory.ECU_RESET || cmd.category == CommandCategory.DTC_CLEAR) {
                repository.executeVehicleResetCommand(cmd)
            } else {
                repository.executeVehicleActuatorCommand(cmd)
            }
            isExecutingCmd = false
            executingCmdName = null
            if (res.isSuccess) {
                if (cmd.category == CommandCategory.DTC_CLEAR) {
                    detectedDtcs = emptyList()
                }
                actionFeedbackMessage = res.getOrNull()
                isFeedbackError = false
            } else {
                actionFeedbackMessage = res.exceptionOrNull()?.message ?: "Execution failed"
                isFeedbackError = true
            }
        }
    }

    fun runRawCommand(trimmed: String) {
        scope.launch {
            isSendingRaw = true
            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val res = repository.sendRawObdCommand(trimmed)
            isSendingRaw = false
            if (res.isSuccess) {
                terminalLogs.add(0, TerminalLogEntry(timeStr, trimmed, res.getOrNull() ?: ""))
            } else {
                terminalLogs.add(0, TerminalLogEntry(timeStr, trimmed, res.exceptionOrNull()?.message ?: "ERROR", isError = true))
            }
            rawInputText = ""
        }
    }

    pendingVehicleCommand?.let { cmd ->
        ObdCommandConfirmDialog(
            commandName = cmd.name,
            commandHex = cmd.commandHex,
            vehicleName = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" },
            description = cmd.description,
            safetyWarning = cmd.safetyWarning,
            researchSource = cmd.researchSource,
            isAiUnverified = cmd.isAiUnverified,
            confirmLabel = when (cmd.category) {
                CommandCategory.ECU_RESET, CommandCategory.DTC_CLEAR -> "Run Reset"
                CommandCategory.DTC_READ -> "Query ECU"
                CommandCategory.INITIALIZATION -> "Send AT setup"
                else -> "Run Test"
            },
            onConfirm = {
                pendingVehicleCommand = null
                runVehicleCommand(cmd)
            },
            onDismiss = { pendingVehicleCommand = null }
        )
    }

    pendingRawCommand?.let { raw ->
        ObdCommandConfirmDialog(
            commandName = "Raw OBD command",
            commandHex = raw,
            vehicleName = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" },
            description = "You typed this command in the OBD write terminal. It will be transmitted to the ECU exactly as shown.",
            safetyWarning = if (isReadOnlyObdCommand(raw)) null
                else "This is not a read-only request. Writing or resetting ECU data with the wrong command can change settings or clear learned values.",
            onConfirm = {
                pendingRawCommand = null
                runRawCommand(raw)
            },
            onDismiss = { pendingRawCommand = null }
        )
    }

    // Clear Confirmation Dialog
    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = ErrorRedDark) },
            title = {
                Text(
                    text = "Clear Diagnostic Trouble Codes?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = "This will send SAE J1979 Mode 04 to erase confirmed DTCs, freeze-frame snapshots, and reset the Check Engine Light (MIL).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(WarningAmberDark.copy(alpha = 0.15f))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "CRITICAL: Engine must be OFF with the ignition key turned to ON/RUN. Many ECUs reject clearing while the engine is running.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        scope.launch {
                            val res = repository.clearDiagnosticCodesGeneric()
                            if (res.isSuccess) {
                                detectedDtcs = emptyList()
                                actionFeedbackMessage = res.getOrNull() ?: "DTCs cleared successfully."
                                isFeedbackError = false
                            } else {
                                actionFeedbackMessage = res.exceptionOrNull()?.message ?: "Failed to clear DTCs"
                                isFeedbackError = true
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRedDark)
                ) {
                    Text("Clear Codes (Mode 04)")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Tab Row
        TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = {
                        Text(
                            text = title,
                            fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                )
            }
        }

        if (!isConnected) {
            ConnectionRequiredNotice(
                isConnecting = connectionState is ObdConnectionState.Connecting,
                onConnect = { scope.launch { repository.connect() } },
                message = "Not connected — scanning, clearing and ECU commands are disabled.",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        } else if (driveTest.isInProgress) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(WarningAmberDark.copy(alpha = 0.12f))
                    .padding(12.dp)
            ) {
                Text(
                    text = "A drive test is in progress. ECU commands are disabled until you finish or reset it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Action Feedback Banner
        actionFeedbackMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isFeedbackError) ErrorRedDark.copy(alpha = 0.2f) else CleanGreenDark.copy(alpha = 0.2f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (isFeedbackError) Icons.Default.Warning else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (isFeedbackError) ErrorRedDark else CleanGreenDark,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { actionFeedbackMessage = null }) {
                        Text("Dismiss", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        when (selectedTabIndex) {
            0 -> {
                DtcTabContent(
                    actionsEnabled = actionsEnabled,
                    isScanning = isScanning,
                    scanCompleted = scanCompleted,
                    detectedDtcs = detectedDtcs,
                    onScan = {
                        scope.launch {
                            isScanning = true
                            detectedDtcs = repository.scanDiagnosticTroubleCodes()
                            isScanning = false
                            scanCompleted = true
                            actionFeedbackMessage = "Scan complete: found ${detectedDtcs.size} DTC(s)."
                            isFeedbackError = false
                        }
                    },
                    onClearRequest = {
                        showClearConfirmDialog = true
                    }
                )
            }

            1 -> {
                VehicleControlsTabContent(
                    vehicle = activeVehicle,
                    commands = vehicleCommands,
                    actionsEnabled = actionsEnabled,
                    profileSwitchEnabled = !driveTest.isInProgress,
                    isExecuting = isExecutingCmd,
                    executingName = executingCmdName,
                    onSwitchProfile = { showProfileDialog = true },
                    onExecuteCommand = { cmd -> pendingVehicleCommand = cmd }
                )
            }

            2 -> {
                ObdWriteTerminalTabContent(
                    actionsEnabled = actionsEnabled,
                    inputText = rawInputText,
                    onInputTextChange = { rawInputText = it },
                    isSending = isSendingRaw,
                    logs = terminalLogs,
                    onSendCommand = { cmdToSend ->
                        val trimmed = cmdToSend.trim().uppercase(Locale.US)
                        if (trimmed.isNotBlank()) pendingRawCommand = trimmed
                    },
                    onClearLogs = { terminalLogs.clear() }
                )
            }
        }
    }
}

@Composable
fun DtcTabContent(
    actionsEnabled: Boolean,
    isScanning: Boolean,
    scanCompleted: Boolean,
    detectedDtcs: List<DTCRecordEntity>,
    onScan: () -> Unit,
    onClearRequest: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Top Action Card
        DiagnosticCard {
            Text(
                text = "On-Board Diagnostics (DTC)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "SAE J1979 Mode 03 (Active) / Mode 07 (Pending) / Mode 0A",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = onScan,
                    enabled = actionsEnabled && !isScanning,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan Codes")
                }

                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = onClearRequest,
                    enabled = actionsEnabled && !isScanning,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRedDark)
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp), tint = ErrorRedDark)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear (04)")
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (detectedDtcs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        if (scanCompleted) Icons.Default.CheckCircle else Icons.Default.Search,
                        contentDescription = null,
                        tint = if (scanCompleted) CleanGreenDark else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (scanCompleted) "No Fault Codes Stored" else "Tap 'Scan Codes' to query ECU",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (scanCompleted) "Check Engine Light (MIL) is OFF. Powertrain emissions healthy." else "Reads confirmed, pending, and permanent fault memories from ECU.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(detectedDtcs) { dtc ->
                    DtcCardItem(dtc = dtc)
                }
            }
        }
    }
}

@Composable
fun VehicleControlsTabContent(
    vehicle: VehicleEntity?,
    commands: List<VehicleCommandEntity>,
    actionsEnabled: Boolean,
    profileSwitchEnabled: Boolean,
    isExecuting: Boolean,
    executingName: String?,
    onSwitchProfile: () -> Unit,
    onExecuteCommand: (VehicleCommandEntity) -> Unit
) {

    val moduleInitCommands = remember(commands) {
        commands.filter { it.category == CommandCategory.INITIALIZATION }
    }
    val moduleDtcCommands = remember(commands) {
        commands.filter { it.category == CommandCategory.DTC_READ && !it.isGeneral }
    }
    val resetCommands = remember(commands) {
        commands.filter { it.category == CommandCategory.ECU_RESET || (it.category == CommandCategory.DTC_CLEAR && !it.isGeneral) }
    }
    val actuatorCommands = remember(commands) {
        commands.filter { it.category == CommandCategory.ACTUATOR_TEST }
    }
    val cylinderCutCommands = remember(commands) {
        commands.filter { it.category == CommandCategory.CYLINDER_CUT }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Vehicle Profile Summary Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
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
                        text = vehicle?.let { "${it.year} ${it.make} ${it.model} ${it.trim}" }
                            ?: "No Vehicle Selected",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = buildString {
                            vehicle?.engineCode?.let { append("$it • ") }
                            append("Protocol: ${vehicle?.preferredProtocol ?: "AUTO"}")
                            vehicle?.targetHeader?.let { append(" • Header: $it") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedButton(
                onClick = onSwitchProfile,
                enabled = profileSwitchEnabled,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Profiles", style = MaterialTheme.typography.labelSmall)
            }
        }

        if (isExecuting) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Executing $executingName on ECU...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (moduleInitCommands.isNotEmpty() || moduleDtcCommands.isNotEmpty()) {
            DiagnosticCard {
                Text(
                    text = "MANUFACTURER MODULE DIAGNOSTICS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "SRS/airbag, ABS, BCM, transmission, and other ECUs from AI deep search. Run AT header/setup rows before module DTC queries on the same module.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                moduleInitCommands.forEachIndexed { idx, cmd ->
                    if (idx > 0) Spacer(modifier = Modifier.height(12.dp))
                    OemCommandRow(
                        cmd = cmd,
                        actionsEnabled = actionsEnabled,
                        isExecuting = isExecuting,
                        actionLabel = "Send",
                        onExecute = onExecuteCommand
                    )
                }
                if (moduleInitCommands.isNotEmpty() && moduleDtcCommands.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                }
                moduleDtcCommands.forEachIndexed { idx, cmd ->
                    if (idx > 0) Spacer(modifier = Modifier.height(12.dp))
                    OemCommandRow(
                        cmd = cmd,
                        actionsEnabled = actionsEnabled,
                        isExecuting = isExecuting,
                        actionLabel = "Query",
                        onExecute = onExecuteCommand
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // ECU Adaptive Memory & Trouble Code Resets Card
        DiagnosticCard {
            Text(
                text = "ECU ADAPTIVE MEMORY & SPECIAL RESETS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Manufacturer-specific routines to clear learned fuel mappings, throttle/idle offsets, and recalibrate sensors.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (resetCommands.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "No OEM reset commands saved yet. Open Garage → Discover OEM commands (AI) to add executable routines for this car.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                resetCommands.forEachIndexed { idx, cmd ->
                    if (idx > 0) Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cmd.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text(cmd.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            AiCommandProvenanceBlock(cmd)
                            cmd.safetyWarning?.let { warn ->
                                Spacer(modifier = Modifier.height(2.dp))
                                Text("⚠️ $warn", style = MaterialTheme.typography.labelSmall, color = WarningAmberDark)
                            }
                            if (cmd.commandHex.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text("Command: ${cmd.commandHex}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (cmd.isSupported && cmd.commandHex.isNotBlank()) {
                            Button(
                                onClick = { onExecuteCommand(cmd) },
                                enabled = actionsEnabled && !isExecuting
                            ) {
                                Text("Execute")
                            }
                        } else {
                            AssistChip(
                                onClick = {},
                                label = { Text("Unsupported", fontSize = 11.sp) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.outline
                                ),
                                enabled = false
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Actuator Tests Card
        DiagnosticCard {
            Text(
                text = "BI-DIRECTIONAL ACTUATOR TESTS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Commands the ECU to temporarily override specific relays, valves, and solenoids.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (actuatorCommands.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "No OEM actuator tests saved yet. Use Garage → Discover OEM commands (AI) to add verified hex commands for this vehicle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                actuatorCommands.forEachIndexed { idx, test ->
                    if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(test.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            Text(test.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            AiCommandProvenanceBlock(test)
                            test.safetyWarning?.let { warn ->
                                Spacer(modifier = Modifier.height(2.dp))
                                Text("⚠️ $warn", style = MaterialTheme.typography.labelSmall, color = WarningAmberDark)
                            }
                            if (test.commandHex.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text("Hex: ${test.commandHex}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (test.isSupported && test.commandHex.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onExecuteCommand(test) },
                                enabled = actionsEnabled && !isExecuting
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Trigger")
                            }
                        } else {
                            AssistChip(
                                onClick = {},
                                label = { Text("Unsupported", fontSize = 11.sp) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.outline
                                ),
                                enabled = false
                            )
                        }
                    }
                }
            }
        }

        if (cylinderCutCommands.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            DiagnosticCard {
                Text(
                    text = "CYLINDER POWER BALANCE TESTS (INJECTOR KILL)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Temporarily shuts off individual fuel injectors at idle. A noticeable RPM drop indicates a healthy firing cylinder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cylinderCutCommands.forEach { cutTest ->
                        val shortLabel = cutTest.name
                            .replace("Cut Cylinder ", "Cyl ")
                            .replace(" Injector", "")
                            .replace("Cut Injector ", "Cyl ")
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { onExecuteCommand(cutTest) },
                            enabled = actionsEnabled && !isExecuting && cutTest.isSupported
                        ) {
                            Text(shortLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Vehicle Profile Notes (if any)
        vehicle?.notes?.let { notesText ->
            if (notesText.isNotBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                DiagnosticCard {
                    Text(
                        text = "VEHICLE ECU PROFILE NOTES",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = notesText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

    }
}

@Composable
fun ObdWriteTerminalTabContent(
    actionsEnabled: Boolean,
    inputText: String,
    onInputTextChange: (String) -> Unit,
    isSending: Boolean,
    logs: List<TerminalLogEntry>,
    onSendCommand: (String) -> Unit,
    onClearLogs: () -> Unit
) {
    val quickPresets = listOf(
        "03" to "Mode 03 Read DTCs",
        "07" to "Mode 07 Pending DTCs",
        "04" to "Mode 04 Clear DTCs",
        "ATRV" to "Battery Voltage",
        "0100" to "Supported PIDs",
        "010C" to "Engine RPM",
        "ATDP" to "Active Protocol",
        "ATI" to "Adapter Version",
        "ATSP0" to "Auto Protocol Search"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Direct Write Input Box
        DiagnosticCard {
            Text(
                text = "DIRECT OBD / AT WRITE INTERFACE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputTextChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("e.g. 04, ATRV, 14 FF 00, 30 1C 00", fontSize = 13.sp) },
                    singleLine = true
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSendCommand(inputText) },
                    enabled = actionsEnabled && !isSending && inputText.isNotBlank()
                ) {
                    if (isSending) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Send, contentDescription = "Send", modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Write")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick Preset Buttons
            Text(
                text = "QUICK COMMAND PRESETS:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                quickPresets.chunked(2).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { (cmd, desc) ->
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = { onSendCommand(cmd) },
                                enabled = actionsEnabled && !isSending
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(cmd, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                    Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Terminal Log Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "BUS TRANSACTION CONSOLE (${logs.size})",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (logs.isNotEmpty()) {
                TextButton(onClick = onClearLogs) {
                    Text("Clear Log", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Terminal Log List
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0F172A))
                .padding(12.dp)
        ) {
            if (logs.isEmpty()) {
                Text(
                    text = "No OBD transactions yet. Enter an AT or OBD command above or tap a preset to write to the vehicle bus.",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(logs) { log ->
                        Column {
                            Row {
                                Text("[${log.timestamp}] ", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.Gray)
                                Text("> ${log.command}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AutomotiveBlueDark)
                            }
                            Text(
                                text = "< ${log.response}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = if (log.isError) ErrorRedDark else CleanGreenDark,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DtcCardItem(dtc: DTCRecordEntity) {
    var expanded by remember { mutableStateOf(false) }
    val definition = remember(dtc.dtcCode) { DtcDatabase.lookup(dtc.dtcCode) }

    val (badgeBg, badgeText) = when (dtc.state) {
        DtcState.CONFIRMED -> Pair(ErrorRedDark, "CONFIRMED")
        DtcState.PENDING -> Pair(WarningAmberDark, "PENDING")
        DtcState.PERMANENT -> Pair(MaterialTheme.colorScheme.outline, "PERMANENT")
    }

    DiagnosticCard {
        Column(modifier = Modifier.clickable { expanded = !expanded }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // DTC Code
                Text(
                    text = dtc.dtcCode,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(10.dp))

                // Pill Badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(badgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = dtc.standardTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Text(
                        text = dtc.technicalExplanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (definition.commonCauses.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "COMMON CAUSES:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        definition.commonCauses.forEach { cause ->
                            Text(
                                text = "• $cause",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (definition.commonSymptoms.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "COMMON SYMPTOMS:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        definition.commonSymptoms.forEach { symptom ->
                            Text(
                                text = "• $symptom",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OemCommandRow(
    cmd: VehicleCommandEntity,
    actionsEnabled: Boolean,
    isExecuting: Boolean,
    actionLabel: String,
    onExecute: (VehicleCommandEntity) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(cmd.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(cmd.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AiCommandProvenanceBlock(cmd)
            cmd.safetyWarning?.let { warn ->
                Spacer(modifier = Modifier.height(2.dp))
                Text("⚠️ $warn", style = MaterialTheme.typography.labelSmall, color = WarningAmberDark)
            }
            if (cmd.commandHex.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "Command: ${cmd.commandHex}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
            onClick = { onExecute(cmd) },
            enabled = actionsEnabled && !isExecuting && cmd.isSupported && cmd.commandHex.isNotBlank()
        ) {
            Text(actionLabel)
        }
    }
}
