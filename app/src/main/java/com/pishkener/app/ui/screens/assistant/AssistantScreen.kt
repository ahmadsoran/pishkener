package com.pishkener.app.ui.screens.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.pishkener.app.core.model.AIDiagnosisResponse
import com.pishkener.app.core.model.MessageRole
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.domain.ai.ChatMessage
import com.pishkener.app.ui.components.AiModelPickerDialog
import com.pishkener.app.ui.components.CarLogsModalDialog
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.MarkdownText
import com.pishkener.app.ui.components.ObdCommandConfirmDialog
import com.pishkener.app.ui.components.PishkenerDialog
import com.pishkener.app.ui.components.VehicleProfileDialog
import com.pishkener.app.ui.components.isReadOnlyObdCommand
import com.pishkener.app.ui.theme.AutomotiveBlueDark
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import com.pishkener.app.ui.theme.WarningAmberDark
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(repository: PishkenerRepository) {
    val scope = rememberCoroutineScope()
    val activeVehicle by repository.activeVehicle.collectAsState()
    val activeProvider by repository.preferences.aiProvider.collectAsState()
    val savedGeminiKey by repository.preferences.geminiApiKey.collectAsState()
    val savedOpenAiKey by repository.preferences.openAiApiKey.collectAsState()
    val savedAnthropicKey by repository.preferences.anthropicApiKey.collectAsState()

    val savedApiKey = when (activeProvider) {
        AiProvider.GEMINI -> savedGeminiKey
        AiProvider.OPENAI -> savedOpenAiKey
        AiProvider.ANTHROPIC -> savedAnthropicKey
    }

    val connectionState by repository.connectionState.collectAsState()
    val liveSensors by repository.liveSensors.collectAsState()
    val chatMessages by repository.chatAssistant.messages.collectAsState()
    val availableLogs by repository.availableCarLogs.collectAsState()
    val attachedLogs by repository.chatAssistant.attachedLogs.collectAsState()
    val pendingAiObd by repository.pendingAiObdCommand.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showVehicleDialog by remember { mutableStateOf(false) }
    var showCarLogsModal by remember { mutableStateOf(false) }
    var dialogProvider by remember(activeProvider) { mutableStateOf(activeProvider) }
    var dialogKeyText by remember { mutableStateOf("") }
    var isTestingKey by remember { mutableStateOf(false) }
    var dialogTestFeedback by remember { mutableStateOf<String?>(null) }
    var statusErrorBanner by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()

    LaunchedEffect(activeVehicle) {
        repository.refreshAvailableCarLogs()
    }

    val isImeOpen = WindowInsets.isImeVisible

    // Auto-scroll to latest message or thinking indicator (also triggers when keyboard opens)
    LaunchedEffect(chatMessages.size, isSending, isImeOpen) {
        val totalItems = chatMessages.size + (if (isSending) 1 else 0)
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    if (showModelPicker) {
        AiModelPickerDialog(repository = repository, onDismiss = { showModelPicker = false })
    }

    if (showVehicleDialog) {
        VehicleProfileDialog(
            repository = repository,
            onDismiss = { showVehicleDialog = false }
        )
    }

    if (showCarLogsModal) {
        CarLogsModalDialog(
            availableLogs = availableLogs,
            attachedLogs = attachedLogs,
            activeVehicleId = activeVehicle?.id,
            activeVehicleName = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" } ?: "Active Car",
            activeVehicleFullDetails = activeVehicle?.let {
                "${it.year} ${it.make} ${it.model} ${it.trim} • ${it.engineCode} • ${it.engineDisplacementLiters}L ${it.fuelType} (${it.preferredProtocol ?: "OBD-II"})"
            } ?: "",
            canSnapshotCurrentState = connectionState is ObdConnectionState.Connected,
            onSnapshotCurrentState = { repository.saveCurrentDiagnosticSnapshotLog() },
            onDeleteLog = { sessionId ->
                scope.launch {
                    repository.deleteCarLog(sessionId)
                }
            },
            onApplySelection = { selected ->
                repository.chatAssistant.setAttachedLogs(selected)
            },
            onApplyAndAnalyzeNow = { selected ->
                repository.chatAssistant.setAttachedLogs(selected)
                val logSummaryText = selected.joinToString(", ") { "${it.testTypeLabel} (${it.formattedDate}) for ${it.carDisplayTitle}" }
                if (!isSending) {
                    isSending = true
                    scope.launch {
                        repository.sendAssistantMessage(
                            "Analyze the attached car test log(s) [$logSummaryText] from my knowledge context and provide a detailed diagnostic evaluation, root causes, and actionable recommendations."
                        )
                        isSending = false
                    }
                }
            },
            onDismiss = { showCarLogsModal = false }
        )
    }

    var isAnalyzingHealth by remember { mutableStateOf(false) }
    var activeReport by remember { mutableStateOf<AIDiagnosisResponse?>(null) }
    var showReportSheet by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val carName = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" } ?: "my vehicle"
    val engineName = activeVehicle?.engineCode ?: "engine"

    val suggestedPrompts = remember(activeVehicle) {
        listOf(
            "Common issues & weak points on $carName ($engineName)?",
            "What causes rough idle or high fuel trim on $carName?",
            "OEM spark plug gap, oil & fluid specs for $carName",
            "How to diagnose P0171 lean code step by step?"
        )
    }

    fun sendQuery(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isNotBlank() && !isSending) {
            inputText = ""
            statusErrorBanner = null
            isSending = true
            scope.launch {
                repository.sendAssistantMessage(query)
                isSending = false
            }
        }
    }

    pendingAiObd?.let { pending ->
        ObdCommandConfirmDialog(
            commandName = pending.purpose,
            commandHex = pending.command,
            description = "AI step ${pending.attemptIndex} of ${pending.maxAttempts}",
            safetyWarning = if (isReadOnlyObdCommand(pending.command)) null
            else "This command can change ECU state. Ignition ON, engine OFF unless you know otherwise.",
            onConfirm = { repository.approvePendingAiObdCommand() },
            onDismiss = { repository.rejectPendingAiObdCommand() }
        )
    }

    if (showApiKeyDialog) {
        PishkenerDialog(
            title = "Select AI Provider & API Key",
            subtitle = "Configure ${dialogProvider.displayName} credentials",
            icon = Icons.Default.Key,
            onDismissRequest = { showApiKeyDialog = false },
            footer = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { showApiKeyDialog = false }) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            repository.saveAiProvider(dialogProvider)
                            repository.saveApiKeyForProvider(dialogProvider, dialogKeyText)
                            scope.launch {
                                isTestingKey = true
                                val res = repository.validateAiProviderKey(
                                    provider = dialogProvider,
                                    key = dialogKeyText
                                )
                                isTestingKey = false
                                if (res.isSuccess) {
                                    dialogTestFeedback = "Key verified! Connected to ${dialogProvider.displayName}."
                                    kotlinx.coroutines.delay(600)
                                    showApiKeyDialog = false
                                } else {
                                    dialogTestFeedback = res.exceptionOrNull()?.message ?: "Validation error"
                                }
                            }
                        },
                        enabled = !isTestingKey && dialogKeyText.isNotBlank()
                    ) {
                        if (isTestingKey) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Text("Save & Verify")
                        }
                    }
                }
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AiProvider.values().forEach { prov ->
                    val isSelected = dialogProvider == prov
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            dialogProvider = prov
                            repository.saveAiProvider(prov)
                            dialogKeyText = repository.preferences.getApiKeyForProvider(prov)
                            dialogTestFeedback = null
                        },
                        label = {
                            Text(
                                text = prov.shortName,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Enter your ${dialogProvider.displayName} API key (${dialogProvider.docsHint}):",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = dialogKeyText,
                onValueChange = {
                    dialogKeyText = it
                    dialogTestFeedback = null
                },
                label = { Text("${dialogProvider.shortName} API Key") },
                placeholder = { Text(dialogProvider.keyPlaceholder) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                singleLine = true
            )

            if (dialogTestFeedback != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = dialogTestFeedback!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (dialogTestFeedback!!.contains("verified", ignoreCase = true)) CleanGreenDark else MaterialTheme.colorScheme.error
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Top Bar with One-Click Vehicle Health Action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${activeProvider.shortName} AI Mechanic",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Gemini • OpenAI • Anthropic",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (chatMessages.isNotEmpty()) {
                IconButton(
                    onClick = {
                        scope.launch {
                            repository.clearAiChatHistory()
                        }
                    }
                ) {
                    Icon(
                        Icons.Default.DeleteSweep,
                        contentDescription = "Clear Chat",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val canAnalyzeHealth = !isAnalyzingHealth &&
                savedApiKey.isNotBlank() &&
                (connectionState is ObdConnectionState.Connected || attachedLogs.isNotEmpty())
            Button(
                onClick = {
                    scope.launch {
                        statusErrorBanner = null
                        isAnalyzingHealth = true
                        val res = repository.generateAiDiagnosticReport()
                        isAnalyzingHealth = false
                        if (res.isSuccess) {
                            activeReport = res.getOrThrow()
                            showReportSheet = true
                        } else {
                            statusErrorBanner = res.exceptionOrNull()?.message ?: "Failed to generate health report"
                        }
                    }
                },
                enabled = canAnalyzeHealth,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                if (isAnalyzingHealth) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text("Analyze Health")
            }
        }

        // Error Banner (if Analyze Health fails)
        statusErrorBanner?.let { err ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ErrorRedDark.copy(alpha = 0.15f))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = ErrorRedDark,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { statusErrorBanner = null }) {
                        Text("Dismiss", fontSize = 11.sp)
                    }
                }
            }
        }

        // Active Car, Car Logs & AI Config Chips
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                AssistChip(
                    onClick = {
                        scope.launch { repository.refreshAvailableCarLogs() }
                        showCarLogsModal = true
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (attachedLogs.isNotEmpty()) CleanGreenDark else MaterialTheme.colorScheme.primary
                        )
                    },
                    label = {
                        Text(
                            text = when {
                                attachedLogs.isNotEmpty() -> "Car Logs Attached (${attachedLogs.size})"
                                availableLogs.isNotEmpty() -> "Insert Recent Car Logs (${availableLogs.size})"
                                else -> "Insert Car Logs"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = if (attachedLogs.isNotEmpty()) {
                            CleanGreenDark.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        }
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
                    leadingIcon = {
                        Icon(
                            Icons.Default.DirectionsCar,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = CleanGreenDark
                        )
                    },
                    label = {
                        Text(
                            text = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" } ?: "Select Car",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
        }

        // Recent Car Test Logs Notification Banner (when logs exist after tests) OR Attached Logs Strip
        if (attachedLogs.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CleanGreenDark.copy(alpha = 0.12f))
                    .border(1.dp, CleanGreenDark.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            tint = CleanGreenDark,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "AI System Prompt Knowledge: ${attachedLogs.size} Car Log(s) Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = CleanGreenDark,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Change Logs",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            scope.launch { repository.refreshAvailableCarLogs() }
                            showCarLogsModal = true
                        }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(attachedLogs, key = { it.sessionId }) { log ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${log.formattedDate} • ${log.vehicleYear} ${log.vehicleModel} (${log.testTypeLabel})",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(13.dp)
                                    .clickable { repository.chatAssistant.removeAttachedLog(log.sessionId) }
                            )
                        }
                    }
                }
            }
        } else if (availableLogs.isNotEmpty()) {
            val latestLog = availableLogs.first()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .clickable {
                        scope.launch { repository.refreshAvailableCarLogs() }
                        showCarLogsModal = true
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${availableLogs.size} Recent Car Test Log(s) Available for AI Knowledge",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Latest: ${latestLog.formattedDate} • ${latestLog.carDisplayTitle}",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Select Logs",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // AI Model & Provider Status Banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (savedApiKey.isNotBlank()) CleanGreenDark else ErrorRedDark)
            )
            Spacer(modifier = Modifier.width(6.dp))
            val activeModel = when (activeProvider) {
                AiProvider.GEMINI -> repository.preferences.geminiModel
                AiProvider.OPENAI -> repository.preferences.openAiModel
                AiProvider.ANTHROPIC -> repository.preferences.anthropicModel
            }.collectAsState().value
            AssistChip(
                onClick = { showModelPicker = true },
                label = {
                    Text(
                        text = "${activeProvider.shortName} · $activeModel",
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(12.dp))
                },
                trailingIcon = {
                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Change model", modifier = Modifier.size(16.dp))
                },
                modifier = Modifier
                    .height(28.dp)
                    .weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            AssistChip(
                onClick = {
                    dialogProvider = activeProvider
                    dialogKeyText = savedApiKey
                    dialogTestFeedback = null
                    showApiKeyDialog = true
                },
                label = {
                    Text(
                        if (savedApiKey.isNotBlank()) "Key ✓" else "Set Key",
                        fontSize = 11.sp
                    )
                },
                leadingIcon = {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(12.dp))
                },
                modifier = Modifier.height(28.dp)
            )
        }

        // Quick Prompt Chips (tapping immediately sends the question!)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(suggestedPrompts) { prompt ->
                AssistChip(
                    onClick = { sendQuery(prompt) },
                    enabled = !isSending,
                    label = { Text(prompt, style = MaterialTheme.typography.labelSmall) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        }

        // Chat Messages List or Live Empty State
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (chatMessages.isEmpty() && !isSending) {
                item {
                    DiagnosticCard {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "LIVE AI MECHANIC CONTEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Vehicle: ${activeVehicle?.let { "${it.year} ${it.make} ${it.model} ${it.trim} (${it.engineCode})" } ?: "None selected"}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val isConnected = connectionState is ObdConnectionState.Connected
                            Text(
                                text = if (isConnected) {
                                    "OBD-II Bus: Connected (${liveSensors.size} real-time sensors streaming)"
                                } else {
                                    "OBD-II Bus: Disconnected (0 active sensors — real hardware only)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isConnected) CleanGreenDark else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Type any question below or tap a quick prompt chip above to query ${activeProvider.displayName} with your vehicle profile and telemetry.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(chatMessages) { msg ->
                ChatBubble(message = msg)
            }

            if (isSending) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "${activeProvider.shortName} (${repository.chatAssistant.activeModelId}) is analyzing...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Input Field Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask your mechanic...", style = MaterialTheme.typography.bodyMedium) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = { sendQuery(inputText) }
                ),
                maxLines = 3
            )

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = { sendQuery(inputText) },
                enabled = inputText.isNotBlank() && !isSending
            ) {
                if (isSending) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = if (inputText.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    // Deep AI Health Diagnostic Modal Bottom Sheet
    if (showReportSheet && activeReport != null) {
        val report = activeReport!!
        ModalBottomSheet(
            onDismissRequest = { showReportSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "AI Diagnostic Report",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Score Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Vehicle Health Score",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${report.overallHealthScore}/100",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (report.overallHealthScore >= 80) CleanGreenDark else AutomotiveBlueDark
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "EXECUTIVE VERDICT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                MarkdownText(
                    markdown = report.executiveSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "ROOT CAUSE ANALYSIS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                MarkdownText(
                    markdown = report.rootCauseAnalysis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (report.stepByStepRepairGuide.isNotEmpty()) {
                    Text(
                        text = "REPAIR PROCEDURE & TORQUE SPECS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    report.stepByStepRepairGuide.forEach { step ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${step.stepNumber}. ${step.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        MarkdownText(
                            markdown = step.instruction,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        step.torqueSpecs?.let {
                            Text(
                                text = "Torque: $it",
                                style = MaterialTheme.typography.labelSmall,
                                color = CleanGreenDark,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (report.partsRequired.isNotEmpty()) {
                    Text(
                        text = "REQUIRED OEM PARTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    report.partsRequired.forEach { part ->
                        Text(
                            text = "• ${part.partName} (OEM #${part.oemPartNumber ?: "N/A"}) — ~$${part.estimatedPriceUsd}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun ChatBubble(message: ChatMessage) {
    val isUser = message.role == MessageRole.USER
    val bgColor = when {
        isUser -> MaterialTheme.colorScheme.primary
        message.isError -> ErrorRedDark.copy(alpha = 0.15f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val txtColor = when {
        isUser -> MaterialTheme.colorScheme.onPrimary
        message.isError -> ErrorRedDark
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp
                    )
                )
                .background(bgColor)
                .padding(14.dp)
                .fillMaxWidth(0.85f)
        ) {
            Column {
                MarkdownText(
                    markdown = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = txtColor
                )

                // Grounding search queries
                if (message.searchQueries.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.TravelExplore, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Web Search Grounded: ${message.searchQueries.joinToString(" • ")}",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Telemetry & Model used
                if (message.toolsUsed.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = WarningAmberDark, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Engine: ${message.toolsUsed.joinToString(" • ")}",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = WarningAmberDark
                        )
                    }
                }

                // Citations list
                if (message.citations.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "SOURCES & CITATIONS",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    message.citations.take(3).forEach { citation ->
                        Text(
                            text = "• ${citation.title}",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
