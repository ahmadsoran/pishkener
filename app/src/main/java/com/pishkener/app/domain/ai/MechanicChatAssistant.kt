package com.pishkener.app.domain.ai

import com.pishkener.app.core.model.CarLogSummary
import com.pishkener.app.core.model.LiveSensorValue
import com.pishkener.app.core.model.MessageRole
import com.pishkener.app.translation.AppLanguage
import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class ChatCitation(
    val title: String,
    val url: String
)

data class ChatMessage(
    val role: MessageRole,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val citations: List<ChatCitation> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val toolsUsed: List<String> = emptyList(),
    val toolTrace: List<ToolTraceStep> = emptyList(),
    val modelLabel: String = "",
    val isError: Boolean = false
)

class MechanicChatAssistant(
    private var apiKey: String = "",
    private var selectedModel: GeminiModel = GeminiModel.GEMINI_3_8_FLASH,
    private var customModelId: String? = null,
    var enableGoogleSearch: Boolean = true,
    var enableLiveTools: Boolean = true,
    private val liveSensorProvider: (String) -> LiveSensorValue? = { null },
    private val allSensorsProvider: () -> Map<String, LiveSensorValue> = { emptyMap() },
    private val activeDtcProvider: suspend () -> List<String> = { emptyList() },
    private val vehicleInfoProvider: () -> String = { TranslationManager.t("repository.no_vehicle_selected") },
    private val obdLinkProvider: () -> String = { TranslationManager.t("repository.link_offline") },
    private val languageProvider: () -> AppLanguage = { TranslationManager.currentLanguage }
) {
    private val standardClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val activeCall = AtomicReference<Call?>(null)

    private val conversationHistory = mutableListOf<ChatMessage>()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _attachedLogs = MutableStateFlow<List<CarLogSummary>>(emptyList())
    val attachedLogs: StateFlow<List<CarLogSummary>> = _attachedLogs.asStateFlow()

    private val _activeToolTrace = MutableStateFlow<List<ToolTraceStep>>(emptyList())
    val activeToolTrace: StateFlow<List<ToolTraceStep>> = _activeToolTrace.asStateFlow()

    private val _statusHint = MutableStateFlow<String?>(null)
    val statusHint: StateFlow<String?> = _statusHint.asStateFlow()

    var toolExecutor: AgentToolExecutor? = null

    var currentProvider: AiProvider = AiProvider.GEMINI
        private set

    private val providerKeys = mutableMapOf<AiProvider, String>()
    private val providerModels = mutableMapOf(
        AiProvider.GEMINI to AiProvider.GEMINI.defaultModelId,
        AiProvider.OPENAI to AiProvider.OPENAI.defaultModelId,
        AiProvider.ANTHROPIC to AiProvider.ANTHROPIC.defaultModelId
    )

    @Volatile
    private var workingModelCache: String? = null

    val activeModelId: String
        get() = workingModelCache
            ?: providerModels[currentProvider]
            ?: customModelId
            ?: currentProvider.defaultModelId

    val activeProvider: AiProvider
        get() = currentProvider

    var onMessagePersist: (suspend (role: MessageRole, text: String) -> Unit)? = null

    fun setAttachedLogs(logs: List<CarLogSummary>) {
        _attachedLogs.value = logs.distinctBy { it.sessionId }
    }

    fun removeAttachedLog(sessionId: Long) {
        _attachedLogs.value = _attachedLogs.value.filterNot { it.sessionId == sessionId }
    }

    fun clearAttachedLogs() {
        _attachedLogs.value = emptyList()
    }

    fun setProvider(provider: AiProvider) {
        currentProvider = provider
        workingModelCache = null
    }

    fun setProviderApiKey(provider: AiProvider, key: String) {
        val trimmed = key.trim()
        providerKeys[provider] = trimmed
        if (provider == AiProvider.GEMINI || provider == currentProvider) {
            apiKey = trimmed
        }
        workingModelCache = null
    }

    fun getProviderApiKey(provider: AiProvider = currentProvider): String {
        return providerKeys[provider] ?: if (provider == AiProvider.GEMINI) apiKey else ""
    }

    fun setProviderModel(provider: AiProvider, modelId: String) {
        providerModels[provider] = modelId.trim().ifBlank { provider.defaultModelId }
        if (provider == AiProvider.GEMINI) {
            GeminiModel.values().firstOrNull { it.modelId == modelId }?.let { selectedModel = it }
        }
        workingModelCache = null
    }

    fun getProviderModel(provider: AiProvider = currentProvider): String {
        return providerModels[provider] ?: provider.defaultModelId
    }

    fun setApiKey(key: String) = setProviderApiKey(currentProvider, key)

    fun setModel(model: GeminiModel) {
        selectedModel = model
        providerModels[AiProvider.GEMINI] = model.modelId
        customModelId = null
        workingModelCache = null
    }

    fun setModelById(rawId: String) {
        val clean = rawId.trim()
        if (clean.isNotBlank()) {
            providerModels[currentProvider] = clean
            customModelId = clean
        }
        workingModelCache = null
    }

    fun getHistory(): List<ChatMessage> = conversationHistory.toList()

    fun restoreHistory(history: List<ChatMessage>) {
        conversationHistory.clear()
        conversationHistory.addAll(history)
        _messages.value = conversationHistory.toList()
    }

    fun clearHistory() {
        cancelActiveTurn()
        conversationHistory.clear()
        _messages.value = emptyList()
        _activeToolTrace.value = emptyList()
        _statusHint.value = null
    }

    fun cancelActiveTurn() {
        activeCall.getAndSet(null)?.cancel()
        _statusHint.value = null
    }

    fun appendAssistantMessage(message: ChatMessage) {
        conversationHistory.add(message)
        _messages.value = conversationHistory.toList()
    }

    /**
     * Anchored Context Window with strict USER/ASSISTANT alternation for stateless LLM APIs.
     */
    fun buildSanitizedContext(maxTurns: Int = 16): List<ChatMessage> {
        val nonError = conversationHistory.filter { !it.isError && it.text.isNotBlank() }
        if (nonError.isEmpty()) return emptyList()

        val alternating = mutableListOf<ChatMessage>()
        for (msg in nonError) {
            val last = alternating.lastOrNull()
            if (last != null && last.role == msg.role) {
                alternating[alternating.lastIndex] = last.copy(text = "${last.text}\n\n${msg.text}")
            } else {
                alternating.add(msg)
            }
        }

        while (alternating.isNotEmpty() && alternating.first().role != MessageRole.USER) {
            alternating.removeAt(0)
        }
        while (alternating.isNotEmpty() && alternating.last().role != MessageRole.USER) {
            alternating.removeAt(alternating.lastIndex)
        }

        if (alternating.size <= maxTurns) return alternating

        val anchoredHead = alternating.take(2)
        val remainingBudget = maxTurns - 2
        val tail = alternating.drop(2).takeLast(remainingBudget).toMutableList()
        while (tail.isNotEmpty() && tail.last().role != MessageRole.USER) {
            tail.removeAt(tail.lastIndex)
        }
        if (anchoredHead.size == 2 && anchoredHead[1].role == MessageRole.ASSISTANT) {
            while (tail.isNotEmpty() && tail.first().role != MessageRole.USER) {
                tail.removeAt(0)
            }
        }
        return (anchoredHead + tail).distinctBy { "${it.timestampMs}_${it.role}_${it.text.take(20)}" }
    }

    suspend fun sendMessage(userText: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = userText.trim()
        if (trimmed.isBlank()) return@withContext Result.failure(IllegalArgumentException(TranslationManager.t("ai.errors.empty_message")))

        val userMsg = ChatMessage(MessageRole.USER, trimmed)
        conversationHistory.add(userMsg)
        _messages.value = conversationHistory.toList()
        onMessagePersist?.invoke(MessageRole.USER, trimmed)

        _activeToolTrace.value = emptyList()
        _statusHint.value = TranslationManager.t("ai.status.thinking")

        val activeKey = getProviderApiKey(currentProvider)
        if (activeKey.isBlank()) {
            _statusHint.value = null
            return@withContext appendErrorAndFail(
                TranslationManager.t("ai.errors.missing_key", "provider" to currentProvider.localizedDisplayName())
            )
        }

        val liveSensors = if (enableLiveTools) allSensorsProvider() else emptyMap()
        val dtcs = if (enableLiveTools) activeDtcProvider() else emptyList()
        val linkState = obdLinkProvider()
        val selectedLogs = _attachedLogs.value

        val systemInstruction = buildSystemInstruction(
            linkState = linkState,
            liveSensors = liveSensors,
            dtcs = dtcs,
            selectedLogs = selectedLogs
        )

        val trace = mutableListOf<ToolTraceStep>()
        try {
            val result = when (currentProvider) {
                AiProvider.GEMINI -> runGeminiAgentLoop(activeKey, systemInstruction, trace, liveSensors.size, selectedLogs.size)
                AiProvider.OPENAI -> runOpenAiAgentLoop(activeKey, systemInstruction, trace, liveSensors.size, selectedLogs.size)
                AiProvider.ANTHROPIC -> runAnthropicAgentLoop(activeKey, systemInstruction, trace, liveSensors.size, selectedLogs.size)
            }
            result
        } catch (ce: CancellationException) {
            _statusHint.value = null
            _activeToolTrace.value = emptyList()
            throw ce
        } finally {
            activeCall.set(null)
            _statusHint.value = null
        }
    }

    /** Exposed as internal for unit tests verifying language-rule enforcement. */
    internal fun buildSystemInstruction(
        linkState: String,
        liveSensors: Map<String, LiveSensorValue>,
        dtcs: List<String>,
        selectedLogs: List<CarLogSummary>
    ): String {
        val langRule = TranslationManager.buildAiLanguageRule(languageProvider())
        val telemetryBlock = if (liveSensors.isNotEmpty()) {
            liveSensors.values.joinToString("\n") { "- ${it.label} (${it.pid}): ${it.value} ${it.unit}" }
        } else {
            "No live sensor stream ($linkState)."
        }

        val dtcBlock = if (dtcs.isNotEmpty()) dtcs.joinToString(", ") else "None stored in current session."
        val logsBlock = if (selectedLogs.isNotEmpty()) {
            buildString {
                appendLine("ATTACHED LOGS (${selectedLogs.size}):")
                selectedLogs.forEachIndexed { idx, log ->
                    appendLine("--- LOG #${idx + 1} [id=${log.sessionId}] ---")
                    appendLine(log.knowledgeReport)
                }
            }
        } else {
            "No logs explicitly attached (call get_saved_logs if history would help)."
        }

        return """
            $langRule

            You are Pishkener's concise, accurate Master Automotive Mechanic embedded in an Android OBD-II app.
            Vehicle: ${vehicleInfoProvider()}
            OBD Link: $linkState
            Session DTCs: $dtcBlock
            Current Snapshot:
            $telemetryBlock

            $logsBlock

            Rules:
            - Be direct, practical, and technically accurate. Skip filler intros.
            - Use tools whenever live telemetry, DTC scans, vehicle specs, saved logs, or ELM327 commands will ground your answer.
            - Never invent live sensor values. If the adapter is offline, state that clearly and offer actionable checks.
            - Never send destructive/write/clear commands unnecessarily; if the user explicitly asks to clear codes (Mode 04) or run a reset, invoke execute_obd_command (the app handles safety approval).
            - Format answers with clean Markdown (short headings, crisp lists, compact tables, fenced code blocks for hex/commands).
        """.trimIndent()
    }

    private suspend fun executeToolCall(
        name: String,
        args: JSONObject,
        trace: MutableList<ToolTraceStep>
    ): String {
        val executor = toolExecutor ?: return JSONObject().put("error", TranslationManager.t("ai.errors.tools_disabled")).toString()
        val cmd = if (name == AgenticTools.TOOL_RUN_OBD) AgenticTools.normalizeCommand(args.optString("command")) else null
        val stepId = UUID.randomUUID().toString()
        val label = AgenticTools.displayLabel(name, args)
        val step = ToolTraceStep(
            id = stepId,
            toolName = name,
            label = label,
            commandHex = cmd,
            status = ToolStepStatus.RUNNING
        )
        trace.add(step)
        _activeToolTrace.value = trace.toList()
        _statusHint.value = label

        val t0 = System.nanoTime()
        val (outputJson, status, rawResp) = try {
            when (name) {
                AgenticTools.TOOL_VEHICLE_PROFILE -> Triple(executor.getVehicleProfileJson(), ToolStepStatus.SUCCEEDED, null)
                AgenticTools.TOOL_LIVE_TELEMETRY -> Triple(executor.getLiveTelemetryJson(), ToolStepStatus.SUCCEEDED, null)
                AgenticTools.TOOL_READ_DTCS -> Triple(executor.readDtcsJson(), ToolStepStatus.SUCCEEDED, null)
                AgenticTools.TOOL_SAVED_LOGS -> {
                    val limit = args.optInt("limit", 5).coerceIn(1, 10)
                    Triple(executor.getSavedLogsJson(limit), ToolStepStatus.SUCCEEDED, null)
                }
                AgenticTools.TOOL_RUN_OBD -> {
                    val command = cmd.orEmpty()
                    val purpose = args.optString("purpose", "OBD command").ifBlank { "OBD command" }
                    val isReadOnly = AgenticTools.isReadOnlyObdCommand(command)
                    if (command.isBlank()) {
                        Triple(JSONObject().put("error", "Empty command").toString(), ToolStepStatus.FAILED, null)
                    } else {
                        val res = executor.executeObdCommand(command, purpose, isReadOnly)
                        if (res.isSuccess) {
                            val reply = res.getOrThrow()
                            Triple(
                                JSONObject().put("command", command).put("response", reply).put("ok", true).toString(),
                                ToolStepStatus.SUCCEEDED,
                                reply
                            )
                        } else {
                            val msg = res.exceptionOrNull()?.message ?: "Command declined or failed"
                            val declined = msg.contains("declined", ignoreCase = true) || msg.contains("skipped", ignoreCase = true)
                            Triple(
                                JSONObject().put("command", command).put("error", msg).put("ok", false).toString(),
                                if (declined) ToolStepStatus.SKIPPED else ToolStepStatus.FAILED,
                                msg
                            )
                        }
                    }
                }
                else -> Triple(JSONObject().put("error", "Unknown tool: $name").toString(), ToolStepStatus.FAILED, null)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Triple(JSONObject().put("error", e.message ?: "Tool error").toString(), ToolStepStatus.FAILED, e.message)
        }

        val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
        val idx = trace.indexOfFirst { it.id == stepId }
        if (idx >= 0) {
            trace[idx] = step.copy(
                status = status,
                rawResponse = rawResp,
                detail = if (rawResp != null) rawResp.take(120) else outputJson.take(120),
                durationMs = elapsedMs
            )
            _activeToolTrace.value = trace.toList()
        }
        return outputJson
    }

    private fun executeHttp(request: Request): Pair<Boolean, Pair<Int, String>> {
        val call = standardClient.newCall(request)
        activeCall.set(call)
        call.execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            return resp.isSuccessful to (resp.code to body)
        }
    }

    private fun geminiCandidateModels(): List<String> {
        val primary = getProviderModel(AiProvider.GEMINI)
        return listOfNotNull(workingModelCache, primary, "gemini-2.5-flash", "gemini-2.0-flash").distinct()
    }

    private suspend fun runGeminiAgentLoop(
        key: String,
        systemInstruction: String,
        trace: MutableList<ToolTraceStep>,
        liveSensorCount: Int,
        attachedLogsCount: Int
    ): Result<String> {
        val contextTurns = buildSanitizedContext()
        val contents = JSONArray()
        for (msg in contextTurns) {
            contents.put(JSONObject().apply {
                put("role", if (msg.role == MessageRole.USER) "user" else "model")
                put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
            })
        }

        val useTools = enableLiveTools && toolExecutor != null
        val models = geminiCandidateModels()
        var lastError = "Unable to reach Gemini API"

        for (modelId in models) {
            val workingContents = JSONArray(contents.toString())
            var iteration = 0
            var succeeded = false
            val maxIterations = if (useTools) 6 else 1

            while (iteration < maxIterations) {
                iteration++
                _statusHint.value = if (iteration == 1) TranslationManager.t("ai.status.thinking") else TranslationManager.t("ai.status.analyzing_tool")
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$key"

                val root = JSONObject().apply {
                    put("contents", workingContents)
                    put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))))
                    put("generationConfig", JSONObject().put("temperature", 0.4))
                    if (useTools) {
                        put("tools", JSONArray().put(JSONObject().put("functionDeclarations", AgenticTools.geminiFunctionDeclarations())))
                    } else if (enableGoogleSearch) {
                        put("tools", JSONArray().put(JSONObject().put("googleSearch", JSONObject())))
                    }
                }

                try {
                    val req = Request.Builder()
                        .url(url)
                        .post(root.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    val (ok, codeAndBody) = executeHttp(req)
                    val (code, body) = codeAndBody
                    if (!ok) {
                        lastError = runCatching {
                            "$modelId: " + (JSONObject(body).optJSONObject("error")?.optString("message") ?: "HTTP $code")
                        }.getOrDefault("$modelId: HTTP $code")
                        break
                    }

                    val respJson = JSONObject(body)
                    val candidate = respJson.optJSONArray("candidates")?.optJSONObject(0)
                    if (candidate == null) {
                        lastError = "$modelId: Empty response"
                        break
                    }
                    val contentObj = candidate.optJSONObject("content") ?: break
                    val parts = contentObj.optJSONArray("parts") ?: break

                    val fnCalls = mutableListOf<Pair<String, JSONObject>>()
                    val textBuilder = StringBuilder()
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (part.has("functionCall")) {
                            val fc = part.getJSONObject("functionCall")
                            fnCalls.add(fc.optString("name") to (fc.optJSONObject("args") ?: JSONObject()))
                        } else if (part.has("text")) {
                            textBuilder.append(part.getString("text"))
                        }
                    }

                    if (fnCalls.isNotEmpty() && iteration < maxIterations) {
                        // Append model's functionCall turn verbatim
                        workingContents.put(contentObj)
                        val responseParts = JSONArray()
                        for ((fnName, fnArgs) in fnCalls) {
                            val outputStr = executeToolCall(fnName, fnArgs, trace)
                            val parsedObj = runCatching { JSONObject(outputStr) }
                                .getOrElse { JSONObject().put("result", outputStr) }
                            responseParts.put(
                                JSONObject().put(
                                    "functionResponse",
                                    JSONObject()
                                        .put("name", fnName)
                                        .put("response", parsedObj)
                                )
                            )
                        }
                        workingContents.put(JSONObject().put("role", "user").put("parts", responseParts))
                        continue
                    }

                    val replyText = textBuilder.toString().trim()
                    if (replyText.isBlank()) {
                        lastError = "$modelId: Blank reply"
                        break
                    }

                    workingModelCache = modelId
                    val (citations, searchQueries) = extractGeminiGrounding(candidate)
                    val toolsSummary = buildToolsSummary("Gemini · $modelId", trace, liveSensorCount, attachedLogsCount)
                    finalizeAssistantMessage(
                        text = replyText,
                        modelLabel = modelId,
                        citations = citations,
                        searchQueries = searchQueries,
                        toolsUsed = toolsSummary,
                        toolTrace = trace.toList()
                    )
                    succeeded = true
                    return Result.success(replyText)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = "$modelId: ${e.message ?: e.javaClass.simpleName}"
                    break
                }
            }
            if (succeeded) break
        }

        return appendErrorAndFail(TranslationManager.t("ai.errors.provider_error", "provider" to AiProvider.GEMINI.localizedShortName(), "error" to lastError))
    }

    private fun extractGeminiGrounding(candidate: JSONObject): Pair<List<ChatCitation>, List<String>> {
        val citations = mutableListOf<ChatCitation>()
        val queries = mutableListOf<String>()
        val gMeta = candidate.optJSONObject("groundingMetadata") ?: return citations to queries
        gMeta.optJSONArray("webSearchQueries")?.let { arr ->
            for (i in 0 until arr.length()) queries.add(arr.optString(i))
        }
        gMeta.optJSONArray("groundingChunks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val web = arr.optJSONObject(i)?.optJSONObject("web") ?: continue
                val uri = web.optString("uri", "")
                if (uri.isNotBlank()) citations.add(ChatCitation(web.optString("title", uri), uri))
            }
        }
        return citations to queries
    }

    private suspend fun runOpenAiAgentLoop(
        apiKey: String,
        systemInstruction: String,
        trace: MutableList<ToolTraceStep>,
        liveSensorCount: Int,
        attachedLogsCount: Int
    ): Result<String> {
        val modelId = getProviderModel(AiProvider.OPENAI)
        val useTools = enableLiveTools && toolExecutor != null
        val messagesArr = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemInstruction))
            for (msg in buildSanitizedContext()) {
                put(JSONObject().put("role", if (msg.role == MessageRole.USER) "user" else "assistant").put("content", msg.text))
            }
        }

        val url = "https://api.openai.com/v1/chat/completions"
        val maxIterations = if (useTools) 6 else 1
        var lastError = "Unable to reach OpenAI API"

        for (iteration in 1..maxIterations) {
            _statusHint.value = if (iteration == 1) TranslationManager.t("ai.status.thinking") else TranslationManager.t("ai.status.analyzing_tool")
            val root = JSONObject().apply {
                put("model", modelId)
                put("messages", messagesArr)
                if (!modelId.startsWith("o1") && !modelId.startsWith("o3")) put("temperature", 0.4)
                if (useTools) put("tools", AgenticTools.openAiTools())
            }
            try {
                val req = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .post(root.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                val (ok, codeAndBody) = executeHttp(req)
                val (code, body) = codeAndBody
                if (!ok) {
                    lastError = runCatching {
                        "$modelId: " + (JSONObject(body).optJSONObject("error")?.optString("message") ?: "HTTP $code")
                    }.getOrDefault("$modelId: HTTP $code")
                    break
                }

                val messageObj = JSONObject(body).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                if (messageObj == null) {
                    lastError = "$modelId: Empty choices"
                    break
                }

                val toolCalls = messageObj.optJSONArray("tool_calls")
                if (toolCalls != null && toolCalls.length() > 0 && iteration < maxIterations) {
                    messagesArr.put(messageObj)
                    for (i in 0 until toolCalls.length()) {
                        val tc = toolCalls.getJSONObject(i)
                        val callId = tc.optString("id")
                        val fnObj = tc.getJSONObject("function")
                        val fnName = fnObj.optString("name")
                        val args = runCatching { JSONObject(fnObj.optString("arguments", "{}")) }.getOrDefault(JSONObject())
                        val outJson = executeToolCall(fnName, args, trace)
                        messagesArr.put(
                            JSONObject()
                                .put("role", "tool")
                                .put("tool_call_id", callId)
                                .put("content", outJson)
                        )
                    }
                    continue
                }

                val replyText = messageObj.optString("content", "").trim()
                if (replyText.isBlank()) {
                    lastError = "$modelId: Blank message"
                    break
                }
                workingModelCache = modelId
                finalizeAssistantMessage(
                    text = replyText,
                    modelLabel = modelId,
                    toolsUsed = buildToolsSummary("OpenAI · $modelId", trace, liveSensorCount, attachedLogsCount),
                    toolTrace = trace.toList()
                )
                return Result.success(replyText)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = "$modelId: ${e.message ?: e.javaClass.simpleName}"
                break
            }
        }
        return appendErrorAndFail(TranslationManager.t("ai.errors.provider_error", "provider" to AiProvider.OPENAI.localizedShortName(), "error" to lastError))
    }

    private suspend fun runAnthropicAgentLoop(
        apiKey: String,
        systemInstruction: String,
        trace: MutableList<ToolTraceStep>,
        liveSensorCount: Int,
        attachedLogsCount: Int
    ): Result<String> {
        val modelId = getProviderModel(AiProvider.ANTHROPIC)
        val useTools = enableLiveTools && toolExecutor != null
        val messagesArr = JSONArray().apply {
            for (msg in buildSanitizedContext()) {
                put(JSONObject().put("role", if (msg.role == MessageRole.USER) "user" else "assistant").put("content", msg.text))
            }
        }

        val url = "https://api.anthropic.com/v1/messages"
        val maxIterations = if (useTools) 6 else 1
        var lastError = "Unable to reach Anthropic API"

        for (iteration in 1..maxIterations) {
            _statusHint.value = if (iteration == 1) TranslationManager.t("ai.status.thinking") else TranslationManager.t("ai.status.analyzing_tool")
            val root = JSONObject().apply {
                put("model", modelId)
                put("max_tokens", 4096)
                put("system", systemInstruction)
                put("messages", messagesArr)
                put("temperature", 0.4)
                if (useTools) put("tools", AgenticTools.anthropicTools())
            }
            try {
                val req = Request.Builder()
                    .url(url)
                    .addHeader("x-api-key", apiKey)
                    .addHeader("anthropic-version", "2023-06-01")
                    .addHeader("Content-Type", "application/json")
                    .post(root.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                val (ok, codeAndBody) = executeHttp(req)
                val (code, body) = codeAndBody
                if (!ok) {
                    lastError = runCatching {
                        "$modelId: " + (JSONObject(body).optJSONObject("error")?.optString("message") ?: "HTTP $code")
                    }.getOrDefault("$modelId: HTTP $code")
                    break
                }

                val contentArr = JSONObject(body).optJSONArray("content")
                if (contentArr == null) {
                    lastError = "$modelId: Empty content"
                    break
                }

                val toolUses = mutableListOf<Triple<String, String, JSONObject>>()
                val textBuilder = StringBuilder()
                for (i in 0 until contentArr.length()) {
                    val block = contentArr.optJSONObject(i) ?: continue
                    when (block.optString("type")) {
                        "tool_use" -> toolUses.add(
                            Triple(
                                block.optString("id"),
                                block.optString("name"),
                                block.optJSONObject("input") ?: JSONObject()
                            )
                        )
                        "text" -> textBuilder.append(block.optString("text"))
                    }
                }

                if (toolUses.isNotEmpty() && iteration < maxIterations) {
                    messagesArr.put(JSONObject().put("role", "assistant").put("content", contentArr))
                    val resultsArr = JSONArray()
                    for ((id, name, input) in toolUses) {
                        val outJson = executeToolCall(name, input, trace)
                        resultsArr.put(
                            JSONObject()
                                .put("type", "tool_result")
                                .put("tool_use_id", id)
                                .put("content", outJson)
                        )
                    }
                    messagesArr.put(JSONObject().put("role", "user").put("content", resultsArr))
                    continue
                }

                val replyText = textBuilder.toString().trim()
                if (replyText.isBlank()) {
                    lastError = "$modelId: Blank reply"
                    break
                }
                workingModelCache = modelId
                finalizeAssistantMessage(
                    text = replyText,
                    modelLabel = modelId,
                    toolsUsed = buildToolsSummary("Anthropic · $modelId", trace, liveSensorCount, attachedLogsCount),
                    toolTrace = trace.toList()
                )
                return Result.success(replyText)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = "$modelId: ${e.message ?: e.javaClass.simpleName}"
                break
            }
        }
        return appendErrorAndFail(TranslationManager.t("ai.errors.provider_error", "provider" to AiProvider.ANTHROPIC.localizedShortName(), "error" to lastError))
    }

    private fun buildToolsSummary(
        engineLabel: String,
        trace: List<ToolTraceStep>,
        liveSensorCount: Int,
        attachedLogsCount: Int
    ): List<String> = buildList {
        add(engineLabel)
        if (trace.isNotEmpty()) {
            add(
                TranslationManager.t(
                    if (trace.size == 1) "ai.summary.tool_steps_one" else "ai.summary.tool_steps_other",
                    "count" to trace.size
                )
            )
        }
        if (liveSensorCount > 0) add(TranslationManager.t("ai.summary.live_pids", "count" to liveSensorCount))
        if (attachedLogsCount > 0) {
            add(
                TranslationManager.t(
                    if (attachedLogsCount == 1) "ai.summary.logs_one" else "ai.summary.logs_other",
                    "count" to attachedLogsCount
                )
            )
        }
    }

    private suspend fun finalizeAssistantMessage(
        text: String,
        modelLabel: String,
        citations: List<ChatCitation> = emptyList(),
        searchQueries: List<String> = emptyList(),
        toolsUsed: List<String> = emptyList(),
        toolTrace: List<ToolTraceStep> = emptyList()
    ) {
        val msg = ChatMessage(
            role = MessageRole.ASSISTANT,
            text = text,
            citations = citations,
            searchQueries = searchQueries,
            toolsUsed = toolsUsed,
            toolTrace = toolTrace,
            modelLabel = modelLabel
        )
        conversationHistory.add(msg)
        _messages.value = conversationHistory.toList()
        _activeToolTrace.value = emptyList()
        onMessagePersist?.invoke(MessageRole.ASSISTANT, text)
    }

    private fun appendErrorAndFail(errorMessage: String): Result<String> {
        val failMsg = ChatMessage(
            role = MessageRole.ASSISTANT,
            text = errorMessage,
            isError = true
        )
        conversationHistory.add(failMsg)
        _messages.value = conversationHistory.toList()
        _activeToolTrace.value = emptyList()
        return Result.failure(IllegalStateException(errorMessage))
    }
}
