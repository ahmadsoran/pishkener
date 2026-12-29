package com.pishkener.app.ui.screens.diagnostics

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.database.entity.CommandCategory
import com.pishkener.app.core.database.entity.DTCRecordEntity
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.core.model.Severity
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.TranslationManager
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.components.ConnectionRequiredNotice
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.ObdCommandConfirmDialog
import com.pishkener.app.ui.components.ScreenHeader
import com.pishkener.app.ui.components.StatusPill
import com.pishkener.app.ui.components.VehicleProfileDialog
import com.pishkener.app.ui.components.isReadOnlyObdCommand
import com.pishkener.app.ui.screens.tuning.TuningScreen
import com.pishkener.app.ui.theme.LocalPishkenerColors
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
fun DiagnosticsScreen(
    repository: PishkenerRepository,
    onAskAi: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(0) }

    val activeVehicle by repository.activeVehicle.collectAsState()
    val connState by repository.connectionState.collectAsState()
    val driveTest by repository.driveTestState.collectAsState()
    val oemCommands by repository.getOemCommandsForActiveVehicle().collectAsState(initial = emptyList())

    val isConnected = connState is ObdConnectionState.Connected
    val actionsEnabled = isConnected && !driveTest.isInProgress

    var isScanning by remember { mutableStateOf(false) }
    var detectedDtcs by remember { mutableStateOf<List<DTCRecordEntity>>(emptyList()) }
    var scanCompleted by remember { mutableStateOf(false) }
    var scanErrorMessage by remember { mutableStateOf<String?>(null) }
    var scanPartialNote by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showGarage by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    var pendingVehicleCmd by remember { mutableStateOf<VehicleCommandEntity?>(null) }
    var pendingRawCmd by remember { mutableStateOf<String?>(null) }
    var executingName by remember { mutableStateOf<String?>(null) }

    var rawInput by remember { mutableStateOf("") }
    var isSendingRaw by remember { mutableStateOf(false) }
    val terminalLogs = remember { mutableStateListOf<TerminalLogEntry>() }

    if (showGarage) {
        VehicleProfileDialog(repository = repository, onDismiss = { showGarage = false })
    }

    fun executeRaw(cmd: String) {
        scope.launch {
            isSendingRaw = true
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val res = repository.sendRawObdCommand(cmd)
            isSendingRaw = false
            terminalLogs.add(
                0,
                TerminalLogEntry(
                    timestamp = ts,
                    command = cmd,
                    response = res.getOrNull() ?: (res.exceptionOrNull()?.message ?: TranslationManager.t("common.error")),
                    isError = res.isFailure
                )
            )
        }
    }

    pendingVehicleCmd?.let { cmd ->
        ObdCommandConfirmDialog(
            commandName = cmd.name,
            commandHex = cmd.commandHex,
            vehicleName = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" },
            description = cmd.description,
            safetyWarning = cmd.safetyWarning,
            researchSource = cmd.researchSource,
            isAiUnverified = cmd.isAiUnverified,
            enabled = actionsEnabled,
            onConfirm = {
                pendingVehicleCmd = null
                scope.launch {
                    executingName = cmd.name
                    val res = if (cmd.category == CommandCategory.ECU_RESET || cmd.category == CommandCategory.DTC_CLEAR) {
                        repository.executeVehicleResetCommand(cmd)
                    } else {
                        repository.executeVehicleActuatorCommand(cmd)
                    }
                    executingName = null
                    feedback = if (res.isSuccess) {
                        if (cmd.category == CommandCategory.DTC_CLEAR) detectedDtcs = emptyList()
                        res.getOrThrow() to false
                    } else {
                        (res.exceptionOrNull()?.message ?: TranslationManager.t("diagnostics.command_failed")) to true
                    }
                }
            },
            onDismiss = { pendingVehicleCmd = null }
        )
    }

    pendingRawCmd?.let { cmd ->
        ObdCommandConfirmDialog(
            commandName = tr("diagnostics.raw_command"),
            commandHex = cmd,
            enabled = actionsEnabled,
            description = tr("diagnostics.raw_command_desc"),
            onConfirm = { pendingRawCmd = null; executeRaw(cmd) },
            onDismiss = { pendingRawCmd = null }
        )
    }

    if (showClearConfirm) {
        val clearedMsg = tr("diagnostics.codes_cleared")
        val clearFailedMsg = tr("diagnostics.clear_failed")
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(tr("diagnostics.clear_dialog_title")) },
            text = { Text(tr("diagnostics.clear_dialog_body")) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        scope.launch {
                            val res = repository.clearDiagnosticCodesGeneric()
                            if (res.isSuccess) {
                                detectedDtcs = emptyList()
                                feedback = clearedMsg to false
                            } else {
                                feedback = (res.exceptionOrNull()?.message ?: clearFailedMsg) to true
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = sem.fault)
                ) { Text(tr("diagnostics.clear_confirm")) }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text(tr("common.cancel")) } }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp)
    ) {
        ScreenHeader(
            title = tr("diagnostics.title"),
            subtitle = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" } ?: tr("diagnostics.default_subtitle")
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf(
                tr("diagnostics.tab_faults"),
                tr("diagnostics.tab_oem"),
                tr("diagnostics.tab_tuning"),
                tr("diagnostics.tab_terminal")
            ).forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, 4),
                    label = { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        feedback?.let { (msg, isErr) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background((if (isErr) sem.fault else sem.live).copy(alpha = 0.1f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(msg, style = MaterialTheme.typography.labelSmall, color = if (isErr) sem.fault else sem.live, modifier = Modifier.weight(1f))
                Text(tr("common.dismiss"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { feedback = null })
            }
        }

        when (selectedTab) {
            0 -> {
                // FAULTS (DTC) TAB
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isConnected) {
                        item {
                            ConnectionRequiredNotice(
                                isConnecting = connState is ObdConnectionState.Connecting,
                                onConnect = { scope.launch { repository.connect() } },
                                message = tr("diagnostics.connect_to_scan")
                            )
                        }
                    }

                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        isScanning = true
                                        feedback = null
                                        val res = repository.scanDiagnosticTroubleCodesDetailed()
                                        detectedDtcs = res.dtcs
                                        scanErrorMessage = res.errorMessage
                                        scanPartialNote = res.partialWarning
                                        scanCompleted = true
                                        isScanning = false
                                    }
                                },
                                enabled = actionsEnabled && !isScanning,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                if (isScanning) {
                                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("diagnostics.scanning"))
                                } else {
                                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("diagnostics.scan_dtcs"))
                                }
                            }
                            OutlinedButton(
                                onClick = { showClearConfirm = true },
                                enabled = actionsEnabled && detectedDtcs.isNotEmpty(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("common.clear"))
                            }
                        }
                    }

                    if (scanCompleted && scanErrorMessage != null && detectedDtcs.isEmpty()) {
                        item {
                            DiagnosticCard(borderColor = sem.fault.copy(alpha = 0.5f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = sem.fault, modifier = Modifier.size(22.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(tr("diagnostics.scan_failed_title"), style = MaterialTheme.typography.titleSmall, color = sem.fault)
                                        Text(
                                            scanErrorMessage ?: tr("diagnostics.scan_failed_fallback"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    } else if (scanCompleted && detectedDtcs.isEmpty()) {
                        item {
                            DiagnosticCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = sem.live, modifier = Modifier.size(22.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(tr("diagnostics.no_dtcs_title"), style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            scanPartialNote ?: tr("diagnostics.no_dtcs_subtitle"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(detectedDtcs, key = { "${it.dtcCode}_${it.state}" }) { dtc ->
                        val sevColor = when (dtc.severityLevel) {
                            Severity.CRITICAL, Severity.DRIVE_NOT_RECOMMENDED -> sem.fault
                            Severity.MEDIUM -> sem.caution
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val askPrompt = tr("diagnostics.ask_ai_dtc_prompt", "code" to dtc.dtcCode, "title" to dtc.standardTitle)
                        DiagnosticCard(borderColor = sevColor.copy(alpha = 0.45f)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(dtc.dtcCode, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = sevColor)
                                StatusPill(text = dtc.state.name, color = sevColor)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(dtc.standardTitle, style = MaterialTheme.typography.titleSmall)
                            Text(dtc.technicalExplanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { onAskAi(askPrompt) },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(tr("diagnostics.ask_ai"), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                // OEM CONTROLS TAB
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (oemCommands.isEmpty()) {
                        item {
                            DiagnosticCard {
                                Text(tr("diagnostics.no_oem_title"), style = MaterialTheme.typography.titleSmall)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    tr("diagnostics.no_oem_subtitle"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedButton(onClick = { showGarage = true }, shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("diagnostics.open_garage"))
                                }
                            }
                        }
                    } else {
                        items(oemCommands, key = { it.id }) { cmd ->
                            val isRunningThis = executingName == cmd.name
                            DiagnosticCard(padding = 12.dp) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(cmd.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (cmd.isAiUnverified) StatusPill(text = tr("common.unverified"), color = sem.caution)
                                        }
                                        LtrContent {
                                            Text(cmd.commandHex, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Text(cmd.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconButton(
                                        onClick = { pendingVehicleCmd = cmd },
                                        enabled = actionsEnabled && !isRunningThis
                                    ) {
                                        if (isRunningThis) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        else Icon(Icons.Rounded.PlayArrow, contentDescription = tr("common.run"), tint = if (actionsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                // TUNING TAB (cleanly integrated!)
                TuningScreen(repository = repository)
            }

            3 -> {
                // TERMINAL TAB (kept LTR for hex/AT commands and responses)
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LtrContent {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("ATI", "ATRV", "ATDP", "0100", "03").forEach { quick ->
                                OutlinedButton(
                                    onClick = { rawInput = quick; executeRaw(quick) },
                                    enabled = actionsEnabled && !isSendingRaw,
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text(quick, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            LtrContent {
                                OutlinedTextField(
                                    value = rawInput,
                                    onValueChange = { rawInput = it.uppercase() },
                                    placeholder = { Text(tr("diagnostics.terminal_placeholder")) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                val cmd = rawInput.trim()
                                if (cmd.isNotBlank()) {
                                    rawInput = ""
                                    if (isReadOnlyObdCommand(cmd)) executeRaw(cmd) else pendingRawCmd = cmd
                                }
                            },
                            enabled = actionsEnabled && !isSendingRaw && rawInput.isNotBlank()
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = tr("common.send"), tint = if (actionsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        LtrContent {
                            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(terminalLogs) { entry ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(sem.codeBackground)
                                        .padding(10.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${entry.timestamp}  > ${entry.command}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                            Text(entry.response, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = if (entry.isError) sem.fault else sem.codeText)
                                        }
                                        IconButton(
                                            onClick = { clipboard.setText(AnnotatedString("${entry.command}\n${entry.response}")) },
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
        }
    }
}
