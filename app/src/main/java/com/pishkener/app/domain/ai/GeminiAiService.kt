package com.pishkener.app.domain.ai

import com.pishkener.app.core.database.entity.DTCRecordEntity
import com.pishkener.app.core.database.entity.DriveTestStepEntity
import com.pishkener.app.core.database.entity.FreezeFrameEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.core.model.AIDiagnosisResponse
import com.pishkener.app.core.model.LiveSensorValue
import com.pishkener.app.translation.AppLanguage
import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class AiProvider(
    val id: String,
    val displayName: String,
    val shortName: String,
    val keyPlaceholder: String,
    val keyHelpText: String,
    val defaultModelId: String
) {
    GEMINI(
        id = "GEMINI",
        displayName = "Google Gemini",
        shortName = "Gemini",
        keyPlaceholder = "AIzaSy...",
        keyHelpText = "Get your Google Gemini API key from Google AI Studio (aistudio.google.com). Supports live Google Search grounding.",
        defaultModelId = "gemini-3.8-flash"
    ),
    OPENAI(
        id = "OPENAI",
        displayName = "OpenAI (ChatGPT)",
        shortName = "OpenAI",
        keyPlaceholder = "sk-proj-...",
        keyHelpText = "Get your OpenAI API key from platform.openai.com/api-keys. Uses GPT-4o / GPT-4.1 / o3-mini.",
        defaultModelId = "gpt-4o"
    ),
    ANTHROPIC(
        id = "ANTHROPIC",
        displayName = "Anthropic (Claude)",
        shortName = "Anthropic",
        keyPlaceholder = "sk-ant-api03-...",
        keyHelpText = "Get your Anthropic Claude API key from console.anthropic.com. Uses Claude Sonnet 4 / 3.7 / 3.5.",
        defaultModelId = "claude-3-7-sonnet-latest"
    );

    val docsHint: String
        get() = when (this) {
            GEMINI -> "Google AI Studio (aistudio.google.com)"
            OPENAI -> "platform.openai.com/api-keys"
            ANTHROPIC -> "console.anthropic.com"
        }

    fun localizedDisplayName(): String = TranslationManager.t(
        when (this) {
            GEMINI -> "ai_provider.gemini_display"
            OPENAI -> "ai_provider.openai_display"
            ANTHROPIC -> "ai_provider.anthropic_display"
        }
    ).let { if (it.startsWith("ai_provider.")) displayName else it }

    fun localizedShortName(): String = TranslationManager.t(
        when (this) {
            GEMINI -> "ai_provider.gemini_short"
            OPENAI -> "ai_provider.openai_short"
            ANTHROPIC -> "ai_provider.anthropic_short"
        }
    ).let { if (it.startsWith("ai_provider.")) shortName else it }

    fun localizedKeyHelpText(): String = TranslationManager.t(
        when (this) {
            GEMINI -> "ai_provider.gemini_help"
            OPENAI -> "ai_provider.openai_help"
            ANTHROPIC -> "ai_provider.anthropic_help"
        }
    ).let { if (it.startsWith("ai_provider.")) keyHelpText else it }

    companion object {
        fun fromId(id: String?): AiProvider {
            return values().firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GEMINI
        }
    }
}

data class AiModelOption(
    val provider: AiProvider,
    val modelId: String,
    val displayName: String,
    val description: String
)

enum class GeminiModel(
    val modelId: String,
    val displayName: String,
    val description: String
) {
    GEMINI_3_8_FLASH(
        "gemini-3.8-flash",
        "Gemini 3.8 Flash (Latest Fast In-Cabin)",
        "Our most intelligent Flash model, engineered for real-time in-cabin diagnostics and long-horizon tool execution."
    ),
    GEMINI_4_ARGON(
        "gemini-4-argon",
        "Gemini 4 Argon (Frontier Deep Reasoning)",
        "Flagship frontier reasoning model with massive context for deep multi-fault correlation, mechanical root cause synthesis, and workshop plans."
    ),
    GEMINI_3_6_FLASH(
        "gemini-3.6-flash",
        "Gemini 3.6 Flash (High-Speed Reasoning)",
        "Ultra-low latency Gemini 3.6 Flash model with high availability across all API key tiers."
    ),
    GEMINI_2_5_FLASH(
        "gemini-2.5-flash",
        "Gemini 2.5 Flash (Full Search Grounding)",
        "Balanced latency, high quota availability, and full Google Search grounding support."
    )
}

data class DiagnosticEnvelope(
    val vehicle: VehicleEntity,
    val dtcs: List<DTCRecordEntity>,
    val freezeFrame: FreezeFrameEntity?,
    val driveTestSteps: List<DriveTestStepEntity>,
    val driveTestScore: Int,
    val liveSensors: Map<String, LiveSensorValue> = emptyMap(),
    val isObdConnected: Boolean = false
)

class GeminiAiService(
    private var apiKey: String = "",
    private var selectedModel: GeminiModel = GeminiModel.GEMINI_3_8_FLASH,
    private var customModelId: String? = null,
    private val languageProvider: () -> AppLanguage = { TranslationManager.currentLanguage }
) {
    private val fastProbeClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .build()

    private val standardClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Google Search grounding + large JSON can exceed 30s; OEM/tuning research uses this client. */
    private val deepResearchClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(200, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    var currentProvider: AiProvider = AiProvider.GEMINI
        private set

    private val providerKeys = mutableMapOf<AiProvider, String>()
    private val providerModels = mutableMapOf<AiProvider, String>(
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

    val hasValidKey: Boolean
        get() = getProviderApiKey(currentProvider).isNotBlank()

    suspend fun validateApiKey(
        keyToTest: String,
        provider: AiProvider = currentProvider
    ): Result<String> = withContext(Dispatchers.IO) {
        val key = keyToTest.trim()
        if (key.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException(TranslationManager.t("ai.errors.key_blank", "provider" to provider.localizedDisplayName()))
            )
        }

        try {
            when (provider) {
                AiProvider.GEMINI -> {
                    val url = "https://generativelanguage.googleapis.com/v1beta/models?key=$key"
                    val request = Request.Builder().url(url).get().build()
                    val response = standardClient.newCall(request).execute()
                    if (response.isSuccessful) {
                        Result.success(TranslationManager.t("ai.errors.key_valid_gemini"))
                    } else {
                        val msg = when (response.code) {
                            400, 403 -> TranslationManager.t("ai.errors.key_invalid", "provider" to provider.localizedDisplayName(), "code" to response.code)
                            429 -> TranslationManager.t("ai.errors.key_quota", "provider" to provider.localizedDisplayName(), "code" to response.code)
                            else -> TranslationManager.t("ai.errors.key_http", "provider" to provider.localizedDisplayName(), "code" to response.code)
                        }
                        Result.failure(IllegalStateException(msg))
                    }
                }

                AiProvider.OPENAI -> {
                    val url = "https://api.openai.com/v1/models"
                    val request = Request.Builder()
                        .url(url)
                        .addHeader("Authorization", "Bearer $key")
                        .get()
                        .build()
                    val response = standardClient.newCall(request).execute()
                    if (response.isSuccessful) {
                        Result.success(TranslationManager.t("ai.errors.key_valid_openai"))
                    } else {
                        val msg = when (response.code) {
                            401, 403 -> TranslationManager.t("ai.errors.key_invalid", "provider" to provider.localizedDisplayName(), "code" to response.code)
                            429 -> TranslationManager.t("ai.errors.key_quota", "provider" to provider.localizedDisplayName(), "code" to response.code)
                            else -> TranslationManager.t("ai.errors.key_http", "provider" to provider.localizedDisplayName(), "code" to response.code)
                        }
                        Result.failure(IllegalStateException(msg))
                    }
                }

                AiProvider.ANTHROPIC -> {
                    val url = "https://api.anthropic.com/v1/models"
                    val request = Request.Builder()
                        .url(url)
                        .addHeader("x-api-key", key)
                        .addHeader("anthropic-version", "2023-06-01")
                        .get()
                        .build()
                    val response = standardClient.newCall(request).execute()
                    if (response.isSuccessful) {
                        Result.success(TranslationManager.t("ai.errors.key_valid_anthropic"))
                    } else {
                        val msg = when (response.code) {
                            401, 403 -> TranslationManager.t("ai.errors.key_invalid", "provider" to provider.localizedDisplayName(), "code" to response.code)
                            429 -> TranslationManager.t("ai.errors.key_quota", "provider" to provider.localizedDisplayName(), "code" to response.code)
                            else -> TranslationManager.t("ai.errors.key_http", "provider" to provider.localizedDisplayName(), "code" to response.code)
                        }
                        Result.failure(IllegalStateException(msg))
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private data class CascadeAttempt(
        val modelId: String,
        val enableSearch: Boolean,
        val useFastTimeout: Boolean
    )

    private fun buildGeminiCascadeAttempts(preferSearch: Boolean): List<CascadeAttempt> {
        val primary = getProviderModel(AiProvider.GEMINI)
        val attempts = mutableListOf<CascadeAttempt>()

        workingModelCache?.let { cached ->
            if (preferSearch && cached == "gemini-2.5-flash") {
                attempts.add(CascadeAttempt(cached, enableSearch = true, useFastTimeout = false))
            }
            attempts.add(CascadeAttempt(cached, enableSearch = false, useFastTimeout = false))
        }

        val isPreviewOrFrontier = primary.contains("3.8") || primary.contains("3.7") || primary.contains("argon")
        if (preferSearch) {
            // Search grounding must never use the 7s fast probe timeout.
            attempts.add(CascadeAttempt("gemini-2.5-flash", enableSearch = true, useFastTimeout = false))
            attempts.add(CascadeAttempt(primary, enableSearch = true, useFastTimeout = false))
        } else {
            attempts.add(CascadeAttempt(primary, enableSearch = false, useFastTimeout = isPreviewOrFrontier))
        }

        attempts.add(CascadeAttempt("gemini-3.6-flash", enableSearch = false, useFastTimeout = false))
        attempts.add(CascadeAttempt("gemini-3.5-flash", enableSearch = false, useFastTimeout = false))
        attempts.add(CascadeAttempt("gemini-2.5-flash", enableSearch = false, useFastTimeout = false))

        return attempts.distinctBy { "${it.modelId}_${it.enableSearch}" }
    }

    private fun buildDeepResearchCascadeAttempts(): List<CascadeAttempt> {
        val primary = getProviderModel(AiProvider.GEMINI)
        return listOf(
            CascadeAttempt("gemini-2.5-flash", enableSearch = true, useFastTimeout = false),
            CascadeAttempt("gemini-3.6-flash", enableSearch = true, useFastTimeout = false),
            CascadeAttempt(primary, enableSearch = true, useFastTimeout = false)
        ).distinctBy { "${it.modelId}_${it.enableSearch}" }
    }

    suspend fun generateJsonContent(promptText: String): Result<String> = withContext(Dispatchers.IO) {
        val activeKey = getProviderApiKey(currentProvider)
        if (activeKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException(TranslationManager.t("ai.errors.missing_key_required", "provider" to currentProvider.localizedDisplayName()))
            )
        }
        val langRule = TranslationManager.buildAiLanguageRule(languageProvider())
        val enforcedPrompt = "$langRule\n\n$promptText"
        when (currentProvider) {
            AiProvider.GEMINI -> generateGeminiContent(activeKey, enforcedPrompt, preferSearch = true, jsonMode = true)
            else -> generateRawContent(promptText)
        }
    }

    /** JSON profile generation with Google Search grounding (OEM / leaked service data). */
    suspend fun generateDeepResearchJsonContent(promptText: String): Result<String> = withContext(Dispatchers.IO) {
        val activeKey = getProviderApiKey(currentProvider)
        if (activeKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException(TranslationManager.t("ai.errors.missing_key_required", "provider" to currentProvider.localizedDisplayName()))
            )
        }
        val langRule = TranslationManager.buildAiLanguageRule(languageProvider())
        val enforcedPrompt = "$langRule\n\n$promptText"
        when (currentProvider) {
            AiProvider.GEMINI -> generateGeminiContent(
                activeKey,
                enforcedPrompt,
                preferSearch = true,
                jsonMode = true,
                allowSearchWithJson = true
            )
            else -> generateRawContent(promptText)
        }
    }

    suspend fun generateRawContent(promptText: String): Result<String> = withContext(Dispatchers.IO) {
        val activeKey = getProviderApiKey(currentProvider)
        if (activeKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException(TranslationManager.t("ai.errors.missing_key_required", "provider" to currentProvider.localizedDisplayName()))
            )
        }
        val langRule = TranslationManager.buildAiLanguageRule(languageProvider())
        val systemPrompt = "$langRule\n\nYou are an expert automotive diagnostics & OBD-II protocol engineer."

        when (currentProvider) {
            AiProvider.GEMINI -> generateGeminiContent(activeKey, "$langRule\n\n$promptText", preferSearch = true, jsonMode = false)
            AiProvider.OPENAI -> generateOpenAiCompatibleContent(
                provider = AiProvider.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                apiKey = activeKey,
                modelsToTry = listOf(getProviderModel(AiProvider.OPENAI)),
                systemPrompt = systemPrompt,
                userPrompt = promptText
            )
            AiProvider.ANTHROPIC -> generateAnthropicContent(
                apiKey = activeKey,
                modelsToTry = listOf(getProviderModel(AiProvider.ANTHROPIC)),
                systemPrompt = systemPrompt,
                userPrompt = promptText
            )
        }
    }

    private fun generateGeminiContent(
        key: String,
        promptText: String,
        preferSearch: Boolean,
        jsonMode: Boolean,
        allowSearchWithJson: Boolean = false
    ): Result<String> {
        var lastError = "Unknown Gemini API error"
        val attempts = if (allowSearchWithJson) {
            buildDeepResearchCascadeAttempts()
        } else {
            buildGeminiCascadeAttempts(preferSearch = preferSearch)
        }

        for (attempt in attempts) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/${attempt.modelId}:generateContent?key=$key"
                val requestBodyJson = JSONObject().apply {
                    put("contents", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "user")
                            put("parts", JSONArray().apply {
                                put(JSONObject().put("text", promptText))
                            })
                        })
                    })
                    if (attempt.enableSearch && (!jsonMode || allowSearchWithJson)) {
                        put("tools", JSONArray().apply {
                            put(JSONObject().put("googleSearch", JSONObject()))
                        })
                    }
                    val useStrictJsonMime = jsonMode && !(allowSearchWithJson && attempt.enableSearch)
                    put("generationConfig", JSONObject().apply {
                        put("temperature", 0.2)
                        if (useStrictJsonMime) {
                            put("responseMimeType", "application/json")
                        }
                    })
                }

                val request = Request.Builder()
                    .url(url)
                    .post(requestBodyJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val client = when {
                    attempt.useFastTimeout -> fastProbeClient
                    allowSearchWithJson || attempt.enableSearch -> deepResearchClient
                    else -> standardClient
                }
                val response = client.newCall(request).execute()
                val bodyStr = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    lastError = "HTTP ${response.code} on ${attempt.modelId}: ${bodyStr.take(200)}"
                    continue
                }

                val jsonResponse = JSONObject(bodyStr)
                val candidates = jsonResponse.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    lastError = "Empty candidates from ${attempt.modelId}"
                    continue
                }
                val parts = candidates.getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                val sb = StringBuilder()
                for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    if (p.has("text")) sb.append(p.getString("text"))
                }
                val textContent = sb.toString().trim()
                if (textContent.isNotBlank()) {
                    workingModelCache = attempt.modelId
                    return Result.success(textContent)
                }
            } catch (e: java.net.SocketTimeoutException) {
                lastError = "${attempt.modelId}: timed out (deep search can take up to 3 min — retrying…)"
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                lastError = if (msg.contains("timeout", ignoreCase = true)) {
                    "${attempt.modelId}: $msg — try again; OEM search uses Google Search and needs a longer wait."
                } else {
                    "${attempt.modelId}: $msg"
                }
            }
        }
        return Result.failure(IllegalStateException("Gemini API request failed: $lastError"))
    }

    private fun generateOpenAiCompatibleContent(
        provider: AiProvider,
        baseUrl: String,
        apiKey: String,
        modelsToTry: List<String>,
        systemPrompt: String,
        userPrompt: String
    ): Result<String> {
        var lastError = "Unknown ${provider.displayName} API error"
        val url = "${baseUrl.trimEnd('/')}/chat/completions"

        for (modelId in modelsToTry) {
            try {
                val requestBodyJson = JSONObject().apply {
                    put("model", modelId)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", userPrompt)
                        })
                    })
                    if (!modelId.startsWith("o1") && !modelId.startsWith("o3")) {
                        put("temperature", 0.2)
                    }
                }

                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .post(requestBodyJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val response = standardClient.newCall(request).execute()
                val bodyStr = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    val errDetail = runCatching {
                        JSONObject(bodyStr).optJSONObject("error")?.optString("message") ?: "HTTP ${response.code}"
                    }.getOrDefault("HTTP ${response.code}")
                    lastError = "$modelId: $errDetail"
                    continue
                }

                val jsonResponse = JSONObject(bodyStr)
                val choices = jsonResponse.optJSONArray("choices")
                if (choices != null && choices.length() > 0) {
                    val content = choices.getJSONObject(0)
                        .optJSONObject("message")
                        ?.optString("content", "")
                        ?.trim()
                        ?: ""
                    if (content.isNotBlank()) {
                        workingModelCache = modelId
                        return Result.success(content)
                    }
                }
            } catch (e: Exception) {
                lastError = "$modelId: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        return Result.failure(IllegalStateException("${provider.displayName} API request failed: $lastError"))
    }

    private fun generateAnthropicContent(
        apiKey: String,
        modelsToTry: List<String>,
        systemPrompt: String,
        userPrompt: String
    ): Result<String> {
        var lastError = "Unknown Anthropic API error"
        val url = "https://api.anthropic.com/v1/messages"

        for (modelId in modelsToTry) {
            try {
                val requestBodyJson = JSONObject().apply {
                    put("model", modelId)
                    put("max_tokens", 4096)
                    put("system", systemPrompt)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", userPrompt)
                        })
                    })
                    put("temperature", 0.2)
                }

                val request = Request.Builder()
                    .url(url)
                    .addHeader("x-api-key", apiKey)
                    .addHeader("anthropic-version", "2023-06-01")
                    .addHeader("Content-Type", "application/json")
                    .post(requestBodyJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val response = standardClient.newCall(request).execute()
                val bodyStr = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    val errDetail = runCatching {
                        JSONObject(bodyStr).optJSONObject("error")?.optString("message") ?: "HTTP ${response.code}"
                    }.getOrDefault("HTTP ${response.code}")
                    lastError = "$modelId: $errDetail"
                    continue
                }

                val jsonResponse = JSONObject(bodyStr)
                val contentArr = jsonResponse.optJSONArray("content")
                if (contentArr != null && contentArr.length() > 0) {
                    val sb = StringBuilder()
                    for (i in 0 until contentArr.length()) {
                        val block = contentArr.getJSONObject(i)
                        if (block.optString("type") == "text") {
                            sb.append(block.optString("text"))
                        }
                    }
                    val text = sb.toString().trim()
                    if (text.isNotBlank()) {
                        workingModelCache = modelId
                        return Result.success(text)
                    }
                }
            } catch (e: Exception) {
                lastError = "$modelId: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        return Result.failure(IllegalStateException("Anthropic Claude API request failed: $lastError"))
    }

    suspend fun analyzeVehicleHealth(envelope: DiagnosticEnvelope): Result<AIDiagnosisResponse> = withContext(Dispatchers.IO) {
        val activeKey = getProviderApiKey(currentProvider)
        if (activeKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException(TranslationManager.t("ai.errors.missing_key_health", "provider" to currentProvider.localizedDisplayName()))
            )
        }

        val prompt = buildDiagnosticPrompt(envelope)
        val rawResult = when (currentProvider) {
            AiProvider.GEMINI -> generateGeminiContent(activeKey, prompt, preferSearch = false, jsonMode = true)
            else -> generateRawContent(prompt)
        }

        if (rawResult.isFailure) {
            return@withContext Result.failure(
                IllegalStateException(
                    TranslationManager.t(
                        "ai.errors.report_failed",
                        "provider" to currentProvider.localizedDisplayName(),
                        "error" to (rawResult.exceptionOrNull()?.message ?: "")
                    )
                )
            )
        }

        return@withContext try {
            val cleanedJson = extractJsonObject(rawResult.getOrThrow())
            val parsedResponse = json.decodeFromString<AIDiagnosisResponse>(cleanedJson)
            Result.success(parsedResponse)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    TranslationManager.t(
                        "ai.errors.json_parse_failed",
                        "provider" to currentProvider.localizedDisplayName(),
                        "error" to (e.message ?: "")
                    )
                )
            )
        }
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start != -1 && end != -1 && end > start) {
            trimmed.substring(start, end + 1)
        } else {
            trimmed
        }
    }

    private fun buildDiagnosticPrompt(envelope: DiagnosticEnvelope): String {
        val liveSummary = if (envelope.isObdConnected && envelope.liveSensors.isNotEmpty()) {
            envelope.liveSensors.values.joinToString("\n") { "- ${it.label} (PID ${it.pid}): ${it.value} ${it.unit}" }
        } else {
            "OBD-II Adapter Disconnected (No live telemetry sensors currently streaming)"
        }

        val dtcSummary = if (envelope.dtcs.isNotEmpty()) {
            envelope.dtcs.joinToString("\n") { "- ${it.dtcCode} (${it.category}): ${it.standardTitle} [${it.state}]" }
        } else {
            "No active or stored DTCs recorded in current session"
        }

        val lang = languageProvider()
        val langRule = TranslationManager.buildAiLanguageRule(lang)
        return """
        $langRule

        Write all human-readable JSON string values (executiveSummary, rootCauseAnalysis, primaryComponentFailure, repair step title/instruction/toolsRequired, partsRequired.partName, safetyWarnings) in ${lang.title}. Keep all JSON keys and enum literals (DIY_EASY, DIY_INTERMEDIATE, PROFESSIONAL_SHOP, IMMEDIATE_SAFETY, HIGH_PRIORITY, PREVENTATIVE_MAINTENANCE) strictly in English.

        You are a Master ASE-Certified Automotive Diagnostic Technician.
        Analyze the following real vehicle diagnostic envelope and output a strict JSON object conforming to AIDiagnosisResponse.
        Do NOT invent fake telemetry readings if the OBD-II adapter is disconnected; base your health assessment honestly on the vehicle profile, any recorded DTCs, live readings (if connected), and known OEM service points for this exact powertrain.

        VEHICLE PROFILE:
        Year: ${envelope.vehicle.year}
        Make: ${envelope.vehicle.make}
        Model: ${envelope.vehicle.model} ${envelope.vehicle.trim}
        Engine: ${envelope.vehicle.engineCode} (${envelope.vehicle.engineDisplacementLiters}L)
        Protocol: ${envelope.vehicle.preferredProtocol ?: "Standard OBD-II"}
        Notes: ${envelope.vehicle.notes ?: "None"}

        OBD CONNECTION & LIVE TELEMETRY:
        $liveSummary

        DETECTED DTC CODES:
        $dtcSummary

        MODE 02 FREEZE FRAME:
        ${envelope.freezeFrame?.let {
            "Trigger DTC: ${it.triggeringDtc}, RPM: ${it.engineRpm}, Speed: ${it.vehicleSpeedKph} km/h, Coolant: ${it.coolantTempC}°C, Load: ${it.calculatedLoadPct}%, STFT B1: ${it.shortTermFuelTrimB1}%, LTFT B1: ${it.longTermFuelTrimB1}%, MAP: ${it.intakePressureKpa} kPa"
        } ?: "No Freeze Frame captured"}

        Return ONLY valid JSON with keys:
        - overallHealthScore (int 0-100)
        - executiveSummary (string, 2-3 sentences summarizing current vehicle status and key maintenance/diagnostic focus for ${envelope.vehicle.year} ${envelope.vehicle.make} ${envelope.vehicle.model})
        - rootCauseAnalysis (string, technical analysis based on actual vehicle data and known ${envelope.vehicle.engineCode} powertrain failure modes)
        - confidenceScore (double 0.0-1.0)
        - primaryComponentFailure (string)
        - stepByStepRepairGuide (array of {stepNumber (int), title (string), instruction (string), toolsRequired (array of string), torqueSpecs (string or null), estimatedMinutes (int)})
        - partsRequired (array of {partName (string), oemPartNumber (string), estimatedPriceUsd (double), replacementUrgency ("IMMEDIATE_SAFETY", "HIGH_PRIORITY", "PREVENTATIVE_MAINTENANCE")})
        - estimatedCostUsd (object {minUsd (double), maxUsd (double)})
        - difficultyRating ("DIY_EASY", "DIY_INTERMEDIATE", or "PROFESSIONAL_SHOP")
        - safetyWarnings (array of string)
        """.trimIndent()
    }
}
