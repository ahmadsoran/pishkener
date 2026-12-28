package com.pishkener.app.ui.screens.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.model.AIDiagnosisResponse
import com.pishkener.app.core.model.MessageRole
import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.ai.AgenticTools
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.domain.ai.ChatCitation
import com.pishkener.app.domain.ai.ChatMessage
import com.pishkener.app.domain.ai.ToolStepStatus
import com.pishkener.app.domain.ai.ToolTraceStep
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.TranslationManager
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.components.AiModelPickerDialog
import com.pishkener.app.ui.components.CarLogsModalDialog
import com.pishkener.app.ui.components.DiagnosticCard
import com.pishkener.app.ui.components.MarkdownText
import com.pishkener.app.ui.components.ObdCommandConfirmDialog
import com.pishkener.app.ui.components.PishkenerDialog
import com.pishkener.app.ui.components.StatusDot
import com.pishkener.app.ui.components.VehicleProfileDialog
import com.pishkener.app.ui.theme.LocalPishkenerColors
import com.pishkener.app.ui.theme.TabularNumberStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(
    repository: PishkenerRepository,
    initialPrompt: String? = null,
    onInitialPromptConsumed: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val activeVehicle by repository.activeVehicle.collectAsState()
    val activeProvider by repository.preferences.aiProvider.collectAsState()
    val savedGeminiKey by repository.preferences.geminiApiKey.collectAsState()
    val savedOpenAiKey by repository.preferences.openAiApiKey.collectAsState()
    val savedAnthropicKey by repository.preferences.anthropicApiKey.collectAsState()
    val savedGeminiModel by repository.preferences.geminiModel.collectAsState()
    val savedOpenAiModel by repository.preferences.openAiModel.collectAsState()
    val savedAnthropicModel by repository.preferences.anthropicModel.collectAsState()
    val googleSearchEnabled by repository.preferences.googleSearchEnabled.collectAsState()
    val liveToolsEnabled by repository.preferences.liveToolsEnabled.collectAsState()
    val autoRunReadOnly by repository.preferences.autoRunReadOnlyAiTools.collectAsState()

    val savedApiKey = when (activeProvider) {
        AiProvider.GEMINI -> savedGeminiKey
        AiProvider.OPENAI -> savedOpenAiKey
        AiProvider.ANTHROPIC -> savedAnthropicKey
    }
    val activeModelId = when (activeProvider) {
        AiProvider.GEMINI -> savedGeminiModel
        AiProvider.OPENAI -> savedOpenAiModel
        AiProvider.ANTHROPIC -> savedAnthropicModel
    }

    val connState by repository.connectionState.collectAsState()
    val isEcuLive = connState is ObdConnectionState.Connected && (connState as ObdConnectionState.Connected).isEcuResponding
    val chatMessages by repository.chatAssistant.messages.collectAsState()
    val activeTrace by repository.chatAssistant.activeToolTrace.collectAsState()
    val statusHint by repository.chatAssistant.statusHint.collectAsState()
    val availableLogs by repository.availableCarLogs.collectAsState()
    val attachedLogs by repository.chatAssistant.attachedLogs.collectAsState()
    val pendingAiObd by repository.pendingAiObdCommand.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var showContextSheet by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showVehicleDialog by remember { mutableStateOf(false) }
    var showCarLogsModal by remember { mutableStateOf(false) }
    var showSourcesFor by remember { mutableStateOf<List<ChatCitation>?>(null) }

    var isAnalyzingHealth by remember { mutableStateOf(false) }
    var activeReport by remember { mutableStateOf<AIDiagnosisResponse?>(null) }
    var showReportSheet by remember { mutableStateOf(false) }
    var reportError by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()

    fun sendQuery(raw: String) {
        val q = raw.trim()
        if (q.isBlank() || isSending) return
        inputText = ""
        isSending = true
        scope.launch {
            repository.sendAssistantMessage(q)
            isSending = false
        }
    }

    LaunchedEffect(initialPrompt) {
        if (!initialPrompt.isNullOrBlank()) {
            val p = initialPrompt
            onInitialPromptConsumed()
            sendQuery(p)
        }
    }

    LaunchedEffect(chatMessages.size, isSending, activeTrace.size) {
        val count = chatMessages.size + if (isSending) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    // Explicit approval dialog for write/clear/reset/ATSH or when auto-run read-only is OFF
    pendingAiObd?.let { pending ->
        ObdCommandConfirmDialog(
            commandName = pending.purpose,
            commandHex = pending.command,
            description = tr("assistant.requested_by_ai"),
            safetyWarning = if (AgenticTools.isReadOnlyObdCommand(pending.command)) null
            else tr("assistant.write_warning"),
            onConfirm = { repository.approvePendingAiObdCommand() },
            onDismiss = { repository.rejectPendingAiObdCommand() }
        )
    }

    if (showModelPicker) {
        AiModelPickerDialog(repository = repository, onDismiss = { showModelPicker = false })
    }
    if (showVehicleDialog) {
        VehicleProfileDialog(repository = repository, onDismiss = { showVehicleDialog = false })
    }
    if (showCarLogsModal) {
        CarLogsModalDialog(
            availableLogs = availableLogs,
            attachedLogs = attachedLogs,
            activeVehicleId = activeVehicle?.id,
            activeVehicleName = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" } ?: tr("assistant.active_car_fallback"),
            canSnapshotCurrentState = isEcuLive,
            onSnapshotCurrentState = { repository.saveCurrentDiagnosticSnapshotLog() },
            onDeleteLog = { id -> scope.launch { repository.deleteCarLog(id) } },
            onApplySelection = { repository.chatAssistant.setAttachedLogs(it) },
            onApplyAndAnalyzeNow = { selected ->
                repository.chatAssistant.setAttachedLogs(selected)
                showCarLogsModal = false
                sendQuery(TranslationManager.t("assistant.analyze_logs_prompt", "count" to selected.size))
            },
            onDismiss = { showCarLogsModal = false }
        )
    }

    if (showApiKeyDialog) {
        ApiKeyQuickDialog(
            repository = repository,
            initialProvider = activeProvider,
            onDismiss = { showApiKeyDialog = false }
        )
    }

    // Clean Context & Model Sheet (replaces 5 old stacked header bars!)
    if (showContextSheet) {
        ModalBottomSheet(
            onDismissRequest = { showContextSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(tr("assistant.context_sheet_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                // Vehicle & Logs quick rows
                DiagnosticCard(padding = 12.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showContextSheet = false; showVehicleDialog = true }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.DirectionsCar, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("assistant.vehicle_label"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                activeVehicle?.let { "${it.year} ${it.make} ${it.model} · ${it.engineCode}" } ?: tr("dashboard.select_vehicle"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(tr("common.switch"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showContextSheet = false
                                scope.launch { repository.refreshAvailableCarLogs() }
                                showCarLogsModal = true
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = if (attachedLogs.isNotEmpty()) sem.live else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("assistant.attached_logs_label"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (attachedLogs.isNotEmpty()) tr("assistant.attached_logs_summary", "attached" to attachedLogs.size, "total" to availableLogs.size)
                                else tr("assistant.available_logs_summary", "total" to availableLogs.size),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Text(tr("common.manage"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }

                // Model & Key
                DiagnosticCard(padding = 12.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showContextSheet = false; showModelPicker = true }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("assistant.provider_model_label"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${activeProvider.localizedDisplayName()} · $activeModelId", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(tr("common.change"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showContextSheet = false; showApiKeyDialog = true }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = if (savedApiKey.isNotBlank()) sem.live else sem.fault, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("assistant.api_key_label"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(tr(if (savedApiKey.isNotBlank()) "assistant.configured" else "assistant.not_configured"), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(tr(if (savedApiKey.isNotBlank()) "assistant.update" else "assistant.add_key"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }

                // Agentic Tool Controls
                DiagnosticCard(padding = 12.dp) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("assistant.live_tools_title"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(tr("assistant.live_tools_subtitle"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = liveToolsEnabled,
                            onCheckedChange = {
                                repository.preferences.saveLiveToolsEnabled(it)
                                repository.chatAssistant.enableLiveTools = it
                            }
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("assistant.auto_run_title"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(tr("assistant.auto_run_subtitle"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = autoRunReadOnly,
                            enabled = liveToolsEnabled,
                            onCheckedChange = { repository.preferences.saveAutoRunReadOnlyAiTools(it) }
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("assistant.web_search_title"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(tr("assistant.web_search_subtitle"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = googleSearchEnabled,
                            onCheckedChange = {
                                repository.preferences.saveGoogleSearchEnabled(it)
                                repository.chatAssistant.enableGoogleSearch = it
                            }
                        )
                    }
                }

                // One-tap full health report
                val canReport = !isAnalyzingHealth && savedApiKey.isNotBlank() && (isEcuLive || attachedLogs.isNotEmpty())
                Button(
                    onClick = {
                        showContextSheet = false
                        reportError = null
                        isAnalyzingHealth = true
                        scope.launch {
                            val res = repository.generateAiDiagnosticReport()
                            isAnalyzingHealth = false
                            if (res.isSuccess) {
                                activeReport = res.getOrThrow()
                                showReportSheet = true
                            } else {
                                reportError = res.exceptionOrNull()?.message
                            }
                        }
                    },
                    enabled = canReport,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isAnalyzingHealth) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("assistant.generating_report"))
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("assistant.run_health_report"))
                    }
                }
            }
        }
    }

    showSourcesFor?.let { sources ->
        ModalBottomSheet(onDismissRequest = { showSourcesFor = null }, containerColor = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(tr("assistant.sources_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                sources.forEach { cite ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cite.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(cite.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    if (showReportSheet && activeReport != null) {
        HealthReportSheet(report = activeReport!!, onDismiss = { showReportSheet = false })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // SINGLE SLIM 52dp HEADER (zero stacked bars!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clickable { showContextSheet = true }
            ) {
                Text(
                    text = tr("assistant.title"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.width(8.dp))
                StatusDot(color = if (isEcuLive) sem.live else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f), sizeDp = 7)
            }

            // Compact model / key pill
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                modifier = Modifier.clickable {
                    if (savedApiKey.isBlank()) showApiKeyDialog = true else showModelPicker = true
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (savedApiKey.isBlank()) tr("assistant.set_api_key") else activeModelId.removePrefix("models/").take(18),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (savedApiKey.isBlank()) sem.caution else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (chatMessages.isNotEmpty()) {
                IconButton(onClick = { scope.launch { repository.clearAiChatHistory() } }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = tr("assistant.clear_chat"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            IconButton(onClick = { showContextSheet = true }) {
                Icon(Icons.Rounded.Tune, contentDescription = tr("assistant.context_tools"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))

        reportError?.let { err ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(sem.fault.copy(alpha = 0.1f))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(err, style = MaterialTheme.typography.labelSmall, color = sem.fault, modifier = Modifier.weight(1f))
                TextButton(onClick = { reportError = null }) { Text(tr("common.ok"), fontSize = 11.sp) }
            }
        }

        // Chat Body
        if (chatMessages.isEmpty() && !isSending) {
            EmptyMechanicState(
                vehicleLabel = activeVehicle?.let { "${it.year} ${it.make} ${it.model}" } ?: tr("assistant.no_vehicle_selected"),
                isEcuLive = isEcuLive,
                attachedLogCount = attachedLogs.size,
                onPromptTap = { sendQuery(it) },
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                itemsIndexed(chatMessages) { idx, msg ->
                    val isLastAssistant = idx == chatMessages.lastIndex && msg.role == MessageRole.ASSISTANT
                    val previousUserText = if (isLastAssistant) {
                        chatMessages.subList(0, idx).lastOrNull { it.role == MessageRole.USER }?.text
                    } else null

                    ChatTurnItem(
                        message = msg,
                        onRetry = previousUserText?.let { q -> { if (!isSending) sendQuery(q) } },
                        onOpenSources = { showSourcesFor = it }
                    )
                }

                if (isSending) {
                    item {
                        ThinkingAndToolsCard(
                            statusText = statusHint ?: tr("ai.status.thinking"),
                            steps = activeTrace
                        )
                    }
                }
            }
        }

        // Subtle attached-log indicator only if user explicitly attached logs
        AnimatedVisibility(visible = attachedLogs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, tint = sem.live, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("assistant.logs_attached_indicator", "count" to attachedLogs.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = sem.live,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = tr("common.clear"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { repository.chatAssistant.clearAttachedLogs() }
                )
            }
        }

        // Clean Modern Composer Pill
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(
                    onClick = {
                        scope.launch { repository.refreshAvailableCarLogs() }
                        showCarLogsModal = true
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = tr("assistant.attach_logs"),
                        tint = if (attachedLogs.isNotEmpty()) sem.live else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = tr("assistant.composer_placeholder"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendQuery(inputText) }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                if (isSending) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(sem.fault.copy(alpha = 0.16f))
                            .clickable {
                                repository.cancelAssistantTurn()
                                isSending = false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = tr("common.stop"), tint = sem.fault, modifier = Modifier.size(18.dp))
                    }
                } else {
                    val canSend = inputText.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = canSend) { sendQuery(inputText) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = tr("common.send"),
                            tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyMechanicState(
    vehicleLabel: String,
    isEcuLive: Boolean,
    attachedLogCount: Int,
    onPromptTap: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = LocalPishkenerColors.current
    val starters = listOf(
        tr("assistant.starter_dtc_title") to tr("assistant.starter_dtc_prompt"),
        tr("assistant.starter_health_title") to tr("assistant.starter_health_prompt"),
        tr("assistant.starter_idle_title") to tr("assistant.starter_idle_prompt", "vehicle" to vehicleLabel),
        tr("assistant.starter_specs_title") to tr("assistant.starter_specs_prompt", "vehicle" to vehicleLabel)
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = vehicleLabel,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color = if (isEcuLive) sem.live else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), sizeDp = 7)
            Spacer(modifier = Modifier.width(6.dp))
            val baseStatus = tr(if (isEcuLive) "assistant.status_live" else "assistant.status_offline")
            Text(
                text = if (attachedLogCount > 0) tr("assistant.status_with_logs", "base" to baseStatus, "count" to attachedLogCount) else baseStatus,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            starters.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (title, prompt) ->
                        DiagnosticCard(
                            padding = 12.dp,
                            cornerRadius = 12.dp,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onPromptTap(prompt) }
                        ) {
                            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatTurnItem(
    message: ChatMessage,
    onRetry: (() -> Unit)?,
    onOpenSources: (List<ChatCitation>) -> Unit
) {
    val sem = LocalPishkenerColors.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember(message.timestampMs, message.text) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    if (message.role == MessageRole.USER) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    } else {
        // Editorial full-width assistant response with NO heavy outer box + crisp action bar + copy button!
        Column(modifier = Modifier.fillMaxWidth()) {
            if (message.toolTrace.isNotEmpty()) {
                CollapsibleToolTraceCard(steps = message.toolTrace)
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (message.isError) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = sem.fault.copy(alpha = 0.09f),
                    border = BorderStroke(0.75.dp, sem.fault.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = sem.fault, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(message.text, style = MaterialTheme.typography.bodySmall, color = sem.fault)
                    }
                }
            } else {
                MarkdownText(
                    markdown = message.text,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Response Action Row: Copy button, Retry, Sources pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(message.text))
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            copied = true
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = tr("assistant.copy_response"),
                        tint = if (copied) sem.live else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    if (copied) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("common.copied"), style = MaterialTheme.typography.labelSmall, color = sem.live)
                    }
                }

                if (onRetry != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = tr("common.retry"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                    }
                }

                if (message.citations.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenSources(message.citations) }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            tr(if (message.citations.size == 1) "assistant.sources_count_one" else "assistant.sources_count_other", "count" to message.citations.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (message.modelLabel.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = message.modelLabel.removePrefix("models/").take(22),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun ThinkingAndToolsCard(statusText: String, steps: List<ToolTraceStep>) {
    DiagnosticCard(padding = 12.dp, cornerRadius = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(10.dp))
            Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (steps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            steps.forEach { step -> ToolTraceRow(step) }
        }
    }
}

@Composable
private fun CollapsibleToolTraceCard(steps: List<ToolTraceStep>) {
    var expanded by remember { mutableStateOf(false) }
    val okCount = steps.count { it.status == ToolStepStatus.SUCCEEDED }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr(
                        if (steps.size == 1) "assistant.used_tools_one" else "assistant.used_tools_other",
                        "count" to steps.size,
                        "ok" to okCount
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    steps.forEach { ToolTraceRow(it) }
                }
            }
        }
    }
}

@Composable
private fun ToolTraceRow(step: ToolTraceStep) {
    val sem = LocalPishkenerColors.current
    val tint = when (step.status) {
        ToolStepStatus.RUNNING -> MaterialTheme.colorScheme.primary
        ToolStepStatus.SUCCEEDED -> sem.live
        ToolStepStatus.SKIPPED -> sem.caution
        ToolStepStatus.FAILED -> sem.fault
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        StatusDot(color = tint, sizeDp = 6)
        Spacer(modifier = Modifier.width(7.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(step.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!step.rawResponse.isNullOrBlank()) {
                Text(
                    text = step.rawResponse.take(80),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (step.durationMs > 0L) {
            Text(
                "${step.durationMs}ms",
                style = TabularNumberStyle.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun ApiKeyQuickDialog(
    repository: PishkenerRepository,
    initialProvider: AiProvider,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    var provider by remember { mutableStateOf(initialProvider) }
    var keyDraft by remember(provider) { mutableStateOf(repository.preferences.getApiKeyForProvider(provider)) }
    var testing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    val verifiedLabel = tr("assistant.verified")
    val invalidKeyLabel = tr("assistant.invalid_key")
    PishkenerDialog(
        title = tr("assistant.key_dialog_title"),
        subtitle = provider.docsHint,
        icon = Icons.Rounded.Key,
        onDismissRequest = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(tr("common.cancel")) }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        repository.saveAiProvider(provider)
                        repository.saveApiKeyForProvider(provider, keyDraft)
                        scope.launch {
                            testing = true
                            val res = repository.validateAiProviderKey(provider, keyDraft)
                            testing = false
                            if (res.isSuccess) {
                                feedback = verifiedLabel
                                delay(400)
                                onDismiss()
                            } else {
                                feedback = res.exceptionOrNull()?.message ?: invalidKeyLabel
                            }
                        }
                    },
                    enabled = !testing && keyDraft.isNotBlank()
                ) {
                    if (testing) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Text(tr("assistant.save_verify"))
                }
            }
        }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AiProvider.entries.forEach { p ->
                FilterChip(
                    selected = p == provider,
                    onClick = {
                        provider = p
                        feedback = null
                    },
                    label = { Text(p.localizedShortName(), maxLines = 1, fontSize = 11.sp) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        LtrContent {
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it; feedback = null },
                label = { Text(tr("assistant.key_label", "provider" to provider.localizedShortName())) },
                placeholder = { Text(provider.keyPlaceholder) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        feedback?.let {
            Spacer(modifier = Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.labelSmall, color = if (it == verifiedLabel) sem.live else sem.fault)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HealthReportSheet(report: AIDiagnosisResponse, onDismiss: () -> Unit) {
    val sem = LocalPishkenerColors.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(tr("assistant.health_report_title"), style = MaterialTheme.typography.headlineSmall)
                    Text(tr("assistant.score_label", "score" to report.overallHealthScore), style = TabularNumberStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = if (report.overallHealthScore >= 80) sem.live else sem.caution)
                }
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString("${report.executiveSummary}\n\n${report.rootCauseAnalysis}"))
                    copied = true
                }) {
                    Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr(if (copied) "common.copied" else "common.copy"))
                }
            }
            MarkdownText(markdown = report.executiveSummary, color = MaterialTheme.colorScheme.onSurface)
            MarkdownText(markdown = report.rootCauseAnalysis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}
