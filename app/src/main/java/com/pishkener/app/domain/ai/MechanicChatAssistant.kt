package com.pishkener.app.domain.ai

import com.pishkener.app.core.model.CarLogSummary
import com.pishkener.app.core.model.LiveSensorValue
import com.pishkener.app.core.model.MessageRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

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
    private val vehicleInfoProvider: () -> String = { "No Vehicle Selected" },
    private val obdLinkProvider: () -> String = { "Unknown" }
) {
    private val fastProbeClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val standardClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val conversationHistory = mutableListOf<ChatMessage>()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _attachedLogs = MutableStateFlow<List<CarLogSummary>>(emptyList())
    val attachedLogs: StateFlow<List<CarLogSummary>> = _attachedLogs.asStateFlow()

    var currentProvider: AiProvider = AiProvider.GEMINI
        private set

    private val providerKeys = mutableMapOf<AiProvider, String>()
    private val providerModels = mutableMapOf<AiProvider, String>(
        AiProvider.GEMINI to AiProvider.GEMINI.defaultModelId,
        AiProvider.OPENAI to AiProvider.OPENAI.defaultModelId,
        AiProvider.ANTHROPIC to AiProvider.ANTHROPIC.defaultModelId
    )

    fun setAttachedLogs(logs: List<CarLogSummary>) {
        _attachedLogs.value = logs.distinctBy { it.sessionId }
    }

    fun removeAttachedLog(sessionId: Long) {
        _attachedLogs.value = _attachedLogs.value.filterNot { it.sessionId == sessionId }
    }

    fun clearAttachedLogs() {
        _attachedLogs.value = emptyList()
    }

    @Volatile
    private var workingModelCache: String? = null

    val activeModelId: String
        get() = workingModelCache
            ?: providerModels[currentProvider]
            ?: customModelId
            ?: currentProvider.defaultModelId

    val activeProvider: AiProvider
        get() = currentProvider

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
            GeminiModel.values().firstOrNull { it.modelId == modelId }?.let {
                selectedModel = it
            }
        }
        workingModelCache = null
    }

    fun getProviderModel(provider: AiProvider = currentProvider): String {
        return providerModels[provider] ?: provider.defaultModelId
    }

    fun setApiKey(key: String) {
        setProviderApiKey(currentProvider, key)
    }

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

    var onMessagePersist: (suspend (role: MessageRole, text: String) -> Unit)? = null

    fun restoreHistory(history: List<ChatMessage>) {
        conversationHistory.clear()
        conversationHistory.addAll(history)
        _messages.value = conversationHistory.toList()
    }

    fun clearHistory() {
        conversationHistory.clear()
        _messages.value = emptyList()
    }

    /** Appends an assistant turn without calling the LLM (e.g. OBD agent status lines). */
    fun appendAssistantMessage(message: ChatMessage) {
        conversationHistory.add(message)
        _messages.value = conversationHistory.toList()
    }

    /**
     * Builds a sanitized, strictly alternating turn sequence for stateless LLM APIs.
     * Implements an Anchored Context Window:
     * - Retains the foundational initial exchange (Turns 1 & 2: initial issue + initial plan).
     * - Retains the most recent active dialogue turns leading up to the current query.
     * - Enforces strict role alternation (merges consecutive identical roles) required by Gemini and Anthropic.
     * - Guarantees the payload starts with a USER message and ends with a USER message.
     */
    fun buildSanitizedContext(maxTurns: Int = 16): List<ChatMessage> {
        val nonError = conversationHistory.filter { !it.isError && it.text.isNotBlank() }
        if (nonError.isEmpty()) return emptyList()

        // Step 1: Merge consecutive same-role messages so roles strictly alternate
        val alternating = mutableListOf<ChatMessage>()
        for (msg in nonError) {
            val last = alternating.lastOrNull()
            if (last != null && last.role == msg.role) {
                alternating[alternating.lastIndex] = last.copy(
                    text = "${last.text}\n\n${msg.text}"
                )
            } else {
                alternating.add(msg)
            }
        }

        // Step 2: Ensure starts with USER
        while (alternating.isNotEmpty() && alternating.first().role != MessageRole.USER) {
            alternating.removeAt(0)
        }

        // Step 3: Ensure ends with USER (the user's pending query)
        while (alternating.isNotEmpty() && alternating.last().role != MessageRole.USER) {
            alternating.removeAt(alternating.lastIndex)
        }

        if (alternating.size <= maxTurns) {
            return alternating
        }

        // Step 4: Anchored Context Window
        // Preserve initial exchange (turn 1: user problem, turn 2: model diagnostic plan)
        val anchoredHead = alternating.take(2)
        val remainingBudget = maxTurns - 2
        var tail = alternating.drop(2).takeLast(remainingBudget).toMutableList()

        // Tail must end with USER
        while (tail.isNotEmpty() && tail.last().role != MessageRole.USER) {
            tail.removeAt(tail.lastIndex)
        }

        // The head ends with ASSISTANT (if it was 2 items). The tail must therefore start with USER!
        if (anchoredHead.size == 2 && anchoredHead[1].role == MessageRole.ASSISTANT) {
            while (tail.isNotEmpty() && tail.first().role != MessageRole.USER) {
                tail.removeAt(0)
            }
        }

        return (anchoredHead + tail).distinctBy { "${it.timestampMs}_${it.role}_${it.text.take(20)}" }
    }

    private data class ChatAttempt(
        val modelId: String,
        val useGoogleSearch: Boolean,
        val useFastTimeout: Boolean
    )

    private fun buildGeminiAttempts(): List<ChatAttempt> {
        val primary = getProviderModel(AiProvider.GEMINI)
        val list = mutableListOf<ChatAttempt>()

        workingModelCache?.let { cached ->
            if (enableGoogleSearch && cached == "gemini-2.5-flash") {
                list.add(ChatAttempt(cached, useGoogleSearch = true, useFastTimeout = false))
            }
            list.add(ChatAttempt(cached, useGoogleSearch = false, useFastTimeout = false))
        }

        val isPreviewOrFrontier = primary.contains("3.8") || primary.contains("3.7") || primary.contains("argon")
        if (enableGoogleSearch) {
            list.add(ChatAttempt(primary, useGoogleSearch = true, useFastTimeout = isPreviewOrFrontier))
            list.add(ChatAttempt("gemini-2.5-flash", useGoogleSearch = true, useFastTimeout = false))
        } else {
            list.add(ChatAttempt(primary, useGoogleSearch = false, useFastTimeout = isPreviewOrFrontier))
        }

        list.add(ChatAttempt("gemini-3.6-flash", useGoogleSearch = false, useFastTimeout = false))
        list.add(ChatAttempt("gemini-3.5-flash", useGoogleSearch = false, useFastTimeout = false))
        list.add(ChatAttempt("gemini-2.5-flash", useGoogleSearch = false, useFastTimeout = false))

        return list.distinctBy { "${it.modelId}_${it.useGoogleSearch}" }
    }

    suspend fun sendMessage(userText: String): Result<String> = withContext(Dispatchers.IO) {
        val userMsg = ChatMessage(MessageRole.USER, userText)
        conversationHistory.add(userMsg)
        _messages.value = conversationHistory.toList()
        onMessagePersist?.invoke(MessageRole.USER, userText)

        val activeKey = getProviderApiKey(currentProvider)
        if (activeKey.isBlank()) {
            val errText = "⚠️ ${currentProvider.displayName} API Key is not configured. Please tap 'Set Key' at the top right (or open Settings) to enter your ${currentProvider.displayName} API key."
            val errMsg = ChatMessage(
                role = MessageRole.ASSISTANT,
                text = errText,
                isError = true
            )
            conversationHistory.add(errMsg)
            _messages.value = conversationHistory.toList()
            return@withContext Result.failure(IllegalStateException(errText))
        }

        val liveSensors = if (enableLiveTools) allSensorsProvider() else emptyMap()
        val dtcs = if (enableLiveTools) activeDtcProvider() else emptyList()

        val linkState = obdLinkProvider()
        val ecuLive = linkState.contains("ECU live", ignoreCase = true)
        val telemetryBlock = if (liveSensors.isNotEmpty()) {
            liveSensors.values.joinToString("\n") { "- ${it.label} (PID ${it.pid}): ${it.value} ${it.unit}" }
        } else if (ecuLive) {
            "ECU connected but no live PIDs in this snapshot yet — use OBD agent commands (Mode 03 / PID reads) instead of guessing values."
        } else {
            "No live sensor stream ($linkState). Do NOT invent sensor values. Tell the user to Connect OBD and run Link Diagnostic, or approve OBD agent scans when the adapter is linked."
        }

        val dtcBlock = if (dtcs.isNotEmpty()) {
            dtcs.joinToString(", ")
        } else if (ecuLive) {
            "None stored in session yet — offer Mode 03 scan via OBD agent if user asks for codes."
        } else {
            "None (adapter/ECU not ready)"
        }

        val selectedLogs = _attachedLogs.value
        val attachedLogsKnowledgeBlock = if (selectedLogs.isNotEmpty()) {
            buildString {
                appendLine("ATTACHED VEHICLE DIAGNOSTIC & TEST LOGS (${selectedLogs.size} log(s) selected by user for knowledge context):")
                selectedLogs.forEachIndexed { idx, log ->
                    appendLine("--- LOG #${idx + 1} [Session ID: ${log.sessionId}] ---")
                    appendLine(log.knowledgeReport)
                }
            }
        } else {
            "No historical test logs explicitly attached."
        }

        val systemInstruction = """
            You are Pishkener's AI Master Mechanic assistant in the vehicle cabin.
            Active Vehicle Profile: ${vehicleInfoProvider()}
            OBD Link Status: $linkState
            Active Trouble Codes (DTCs): $dtcBlock
            Real-Time OBD-II Telemetry Snapshot:
            $telemetryBlock

            $attachedLogsKnowledgeBlock

            CRITICAL RULES:
            1. Never invent live sensor values. When ECU is live, reason from telemetry and OBD command results shown in chat.
            2. You ARE embedded in Pishkener with ELM327 tools: for DTC/PID/debug requests the app runs an OBD command agent (user approves each command). Never say you cannot access the OBD port — instead guide Connect → Link Diagnostic → approve scans.
            3. Ground answers on the vehicle profile, attached logs, link status, telemetry, DTCs, and any OBD command output already in the conversation.
            4. When logs are attached, reference dates, drive-test steps, DTCs, and sensor readings from those logs.
            5. Provide OEM specs, pinouts, and step-by-step checks when relevant.
            6. Use rich Markdown (headings, lists, tables, code blocks for hex).
            7. Interpret ELM327 results the app executed; do not pretend to run commands that never ran.
        """.trimIndent()

        when (currentProvider) {
            AiProvider.GEMINI -> sendGeminiChatMessage(activeKey, systemInstruction, liveSensors.size, selectedLogs.size)
            AiProvider.OPENAI -> sendOpenAiCompatibleChatMessage(
                provider = AiProvider.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                apiKey = activeKey,
                modelsToTry = listOf(getProviderModel(AiProvider.OPENAI)),
                systemInstruction = systemInstruction,
                liveSensorCount = liveSensors.size,
                attachedLogsCount = selectedLogs.size
            )
            AiProvider.ANTHROPIC -> sendAnthropicChatMessage(
                apiKey = activeKey,
                modelsToTry = listOf(getProviderModel(AiProvider.ANTHROPIC)),
                systemInstruction = systemInstruction,
                liveSensorCount = liveSensors.size,
                attachedLogsCount = selectedLogs.size
            )
        }
    }

    private suspend fun sendGeminiChatMessage(
        key: String,
        systemInstruction: String,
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

        val attempts = buildGeminiAttempts()
        var lastErrorMsg = "Unable to reach Gemini API"

        for (attempt in attempts) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/${attempt.modelId}:generateContent?key=$key"

                val rootJson = JSONObject().apply {
                    put("contents", contents)
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                    })
                    put("generationConfig", JSONObject().apply {
                        put("temperature", 0.5)
                    })
                    if (attempt.useGoogleSearch) {
                        put("tools", JSONArray().apply {
                            put(JSONObject().put("googleSearch", JSONObject()))
                        })
                    }
                }

                val request = Request.Builder()
                    .url(url)
                    .post(rootJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val client = if (attempt.useFastTimeout) fastProbeClient else standardClient
                val response = client.newCall(request).execute()
                val body = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    val errDetail = try {
                        JSONObject(body).optJSONObject("error")?.optString("message") ?: "HTTP ${response.code}"
                    } catch (_: Exception) {
                        "HTTP ${response.code}"
                    }
                    lastErrorMsg = "${attempt.modelId}: $errDetail"
                    continue
                }

                val jsonResp = JSONObject(body)
                val candidates = jsonResp.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    lastErrorMsg = "${attempt.modelId}: Empty response candidates"
                    continue
                }

                val candidate = candidates.getJSONObject(0)
                val parts = candidate.getJSONObject("content").getJSONArray("parts")

                var replyText = ""
                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    if (part.has("text")) {
                        replyText += part.getString("text")
                    }
                }

                if (replyText.isBlank()) {
                    lastErrorMsg = "${attempt.modelId}: Blank text response"
                    continue
                }

                val citations = mutableListOf<ChatCitation>()
                val searchQueries = mutableListOf<String>()
                val toolsUsed = mutableListOf<String>()

                toolsUsed.add("Gemini • ${attempt.modelId}")
                if (liveSensorCount > 0) {
                    toolsUsed.add("live_telemetry ($liveSensorCount PIDs)")
                }
                if (attachedLogsCount > 0) {
                    toolsUsed.add("car_logs ($attachedLogsCount attached)")
                }

                if (candidate.has("groundingMetadata")) {
                    val gMeta = candidate.getJSONObject("groundingMetadata")
                    if (gMeta.has("webSearchQueries")) {
                        val qArr = gMeta.getJSONArray("webSearchQueries")
                        for (qi in 0 until qArr.length()) {
                            searchQueries.add(qArr.getString(qi))
                        }
                    }
                    if (gMeta.has("groundingChunks")) {
                        val cArr = gMeta.getJSONArray("groundingChunks")
                        for (ci in 0 until cArr.length()) {
                            val cObj = cArr.getJSONObject(ci)
                            if (cObj.has("web")) {
                                val webObj = cObj.getJSONObject("web")
                                val uri = webObj.optString("uri", "")
                                val title = webObj.optString("title", uri)
                                if (uri.isNotBlank()) {
                                    citations.add(ChatCitation(title, uri))
                                }
                            }
                        }
                    }
                }

                workingModelCache = attempt.modelId

                val assistantMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    text = replyText.trim(),
                    citations = citations,
                    searchQueries = searchQueries,
                    toolsUsed = toolsUsed
                )
                conversationHistory.add(assistantMsg)
                _messages.value = conversationHistory.toList()
                onMessagePersist?.invoke(MessageRole.ASSISTANT, replyText.trim())
                return Result.success(replyText)
            } catch (e: Exception) {
                lastErrorMsg = "${attempt.modelId}: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        return appendErrorAndFail("Gemini API Error: $lastErrorMsg")
    }

    private suspend fun sendOpenAiCompatibleChatMessage(
        provider: AiProvider,
        baseUrl: String,
        apiKey: String,
        modelsToTry: List<String>,
        systemInstruction: String,
        liveSensorCount: Int,
        attachedLogsCount: Int
    ): Result<String> {
        val contextTurns = buildSanitizedContext()
        val messagesArr = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", systemInstruction)
            })
            for (msg in contextTurns) {
                put(JSONObject().apply {
                    put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                    put("content", msg.text)
                })
            }
        }

        val url = "${baseUrl.trimEnd('/')}/chat/completions"
        var lastErrorMsg = "Unable to reach ${provider.displayName} API"

        for (modelId in modelsToTry) {
            try {
                val rootJson = JSONObject().apply {
                    put("model", modelId)
                    put("messages", messagesArr)
                    if (!modelId.startsWith("o1") && !modelId.startsWith("o3")) {
                        put("temperature", 0.5)
                    }
                }

                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .post(rootJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val response = standardClient.newCall(request).execute()
                val body = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    val errDetail = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message") ?: "HTTP ${response.code}"
                    }.getOrDefault("HTTP ${response.code}")
                    lastErrorMsg = "$modelId: $errDetail"
                    continue
                }

                val jsonResp = JSONObject(body)
                val choices = jsonResp.optJSONArray("choices")
                if (choices == null || choices.length() == 0) {
                    lastErrorMsg = "$modelId: Empty choices array"
                    continue
                }

                val replyText = choices.getJSONObject(0)
                    .optJSONObject("message")
                    ?.optString("content", "")
                    ?.trim()
                    ?: ""

                if (replyText.isBlank()) {
                    lastErrorMsg = "$modelId: Blank message content"
                    continue
                }

                workingModelCache = modelId
                val toolsUsed = mutableListOf("${provider.shortName} • $modelId")
                if (liveSensorCount > 0) toolsUsed.add("live_telemetry ($liveSensorCount PIDs)")
                if (attachedLogsCount > 0) toolsUsed.add("car_logs ($attachedLogsCount attached)")

                val assistantMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    text = replyText,
                    toolsUsed = toolsUsed
                )
                conversationHistory.add(assistantMsg)
                _messages.value = conversationHistory.toList()
                onMessagePersist?.invoke(MessageRole.ASSISTANT, replyText.trim())
                return Result.success(replyText)
            } catch (e: Exception) {
                lastErrorMsg = "$modelId: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        return appendErrorAndFail("${provider.displayName} API Error: $lastErrorMsg")
    }

    private suspend fun sendAnthropicChatMessage(
        apiKey: String,
        modelsToTry: List<String>,
        systemInstruction: String,
        liveSensorCount: Int,
        attachedLogsCount: Int
    ): Result<String> {
        val contextTurns = buildSanitizedContext()
        val messagesArr = JSONArray()
        for (msg in contextTurns) {
            messagesArr.put(JSONObject().apply {
                put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                put("content", msg.text)
            })
        }

        val url = "https://api.anthropic.com/v1/messages"
        var lastErrorMsg = "Unable to reach Anthropic Claude API"

        for (modelId in modelsToTry) {
            try {
                val rootJson = JSONObject().apply {
                    put("model", modelId)
                    put("max_tokens", 4096)
                    put("system", systemInstruction)
                    put("messages", messagesArr)
                    put("temperature", 0.5)
                }

                val request = Request.Builder()
                    .url(url)
                    .addHeader("x-api-key", apiKey)
                    .addHeader("anthropic-version", "2023-06-01")
                    .addHeader("Content-Type", "application/json")
                    .post(rootJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val response = standardClient.newCall(request).execute()
                val body = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    val errDetail = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message") ?: "HTTP ${response.code}"
                    }.getOrDefault("HTTP ${response.code}")
                    lastErrorMsg = "$modelId: $errDetail"
                    continue
                }

                val jsonResp = JSONObject(body)
                val contentArr = jsonResp.optJSONArray("content")
                if (contentArr == null || contentArr.length() == 0) {
                    lastErrorMsg = "$modelId: Empty content array"
                    continue
                }

                val sb = StringBuilder()
                for (i in 0 until contentArr.length()) {
                    val block = contentArr.getJSONObject(i)
                    if (block.optString("type") == "text") {
                        sb.append(block.optString("text"))
                    }
                }
                val replyText = sb.toString().trim()
                if (replyText.isBlank()) {
                    lastErrorMsg = "$modelId: Blank text response"
                    continue
                }

                workingModelCache = modelId
                val toolsUsed = mutableListOf("Anthropic • $modelId")
                if (liveSensorCount > 0) toolsUsed.add("live_telemetry ($liveSensorCount PIDs)")
                if (attachedLogsCount > 0) toolsUsed.add("car_logs ($attachedLogsCount attached)")

                val assistantMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    text = replyText,
                    toolsUsed = toolsUsed
                )
                conversationHistory.add(assistantMsg)
                _messages.value = conversationHistory.toList()
                onMessagePersist?.invoke(MessageRole.ASSISTANT, replyText.trim())
                return Result.success(replyText)
            } catch (e: Exception) {
                lastErrorMsg = "$modelId: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        return appendErrorAndFail("Anthropic Claude API Error: $lastErrorMsg")
    }

    private fun appendErrorAndFail(errorMessage: String): Result<String> {
        val failText = "⚠️ $errorMessage"
        val failMsg = ChatMessage(
            role = MessageRole.ASSISTANT,
            text = failText,
            isError = true
        )
        conversationHistory.add(failMsg)
        _messages.value = conversationHistory.toList()
        return Result.failure(IllegalStateException(failText))
    }
}
