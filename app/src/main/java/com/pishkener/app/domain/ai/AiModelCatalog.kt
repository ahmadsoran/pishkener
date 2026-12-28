package com.pishkener.app.domain.ai

import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Fetches the live list of chat-capable models for a provider straight from the provider's
 * models endpoint using the user's API key. No models are hardcoded: the list the user
 * picks from always comes from the API.
 */
object AiModelCatalog {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val openAiExcluded = listOf(
        "embedding", "whisper", "tts", "dall-e", "image", "audio", "realtime",
        "moderation", "transcribe", "babbage", "davinci", "instruct", "search", "computer-use", "codex"
    )

    suspend fun fetchModels(
        provider: AiProvider,
        apiKey: String
    ): Result<List<AiModelOption>> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException(TranslationManager.t("model_picker.key_required", "provider" to provider.localizedDisplayName()))
            )
        }
        runCatching {
            when (provider) {
                AiProvider.GEMINI -> fetchGemini(key)
                AiProvider.OPENAI -> fetchOpenAiStyle(
                    provider, "https://api.openai.com/v1/models", mapOf("Authorization" to "Bearer $key")
                ) { id -> id.startsWith("gpt-") || id.startsWith("chatgpt-") || Regex("^o\\d").containsMatchIn(id) }
                AiProvider.ANTHROPIC -> fetchAnthropic(key)
            }
        }
    }

    private fun get(url: String, headers: Map<String, String>): JSONObject {
        val body = getBody(url, headers)
        return if (body.trimStart().startsWith("[")) JSONObject().put("data", org.json.JSONArray(body)) else JSONObject(body)
    }

    private fun getBody(url: String, headers: Map<String, String>): String {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.addHeader(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val detail = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IllegalStateException(
                    when (resp.code) {
                        400, 401, 403 -> TranslationManager.t("model_picker.err_invalid_key", "code" to resp.code)
                        429 -> TranslationManager.t("model_picker.err_rate_limit")
                        else -> TranslationManager.t("model_picker.err_request_failed", "code" to resp.code)
                    } + (detail?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
                )
            }
            return body
        }
    }

    private fun fetchGemini(key: String): List<AiModelOption> {
        val out = mutableListOf<AiModelOption>()
        var pageToken: String? = null
        do {
            val url = buildString {
                append("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200")
                pageToken?.let { append("&pageToken=$it") }
            }
            val json = get(url, mapOf("x-goog-api-key" to key))
            val arr = json.optJSONArray("models")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val methods = m.optJSONArray("supportedGenerationMethods")
                    var canGenerate = false
                    if (methods != null) {
                        for (j in 0 until methods.length()) if (methods.getString(j) == "generateContent") canGenerate = true
                    }
                    if (!canGenerate) continue
                    val id = m.optString("name").removePrefix("models/")
                    if (id.isBlank() || !id.startsWith("gemini")) continue
                    if (listOf("embedding", "aqa", "tts", "image", "live", "native-audio", "transcribe", "banana", "omni", "veo", "imagen", "robotics", "computer-use").any { id.contains(it) }) continue
                    out += AiModelOption(
                        provider = AiProvider.GEMINI,
                        modelId = id,
                        displayName = m.optString("displayName").ifBlank { id },
                        description = m.optString("description").take(140)
                    )
                }
            }
            pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
        return out.sortedByDescending { it.modelId }
    }

    private fun fetchAnthropic(key: String): List<AiModelOption> {
        val json = get(
            "https://api.anthropic.com/v1/models?limit=1000",
            mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
        )
        val arr = json.optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { m ->
            val id = m.optString("id")
            AiModelOption(
                provider = AiProvider.ANTHROPIC,
                modelId = id,
                displayName = m.optString("display_name").ifBlank { id },
                description = m.optString("created_at").take(10).let { if (it.isBlank()) "" else TranslationManager.t("model_picker.released", "date" to it) }
            )
        }.filter { it.modelId.isNotBlank() }
    }

    private fun fetchOpenAiStyle(
        provider: AiProvider,
        url: String,
        headers: Map<String, String>,
        accept: (String) -> Boolean
    ): List<AiModelOption> {
        val json = get(url, headers)
        val arr = json.optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }.mapNotNull { m ->
            val id = m.optString("id")
            if (id.isBlank() || !accept(id)) return@mapNotNull null
            if (provider == AiProvider.OPENAI && openAiExcluded.any { id.contains(it) }) return@mapNotNull null
            val owner = m.optString("owned_by")
            AiModelOption(
                provider = provider,
                modelId = id,
                displayName = id,
                description = if (owner.isBlank()) "" else TranslationManager.t("model_picker.provided_by", "owner" to owner)
            )
        }.sortedBy { it.modelId }
    }
}
