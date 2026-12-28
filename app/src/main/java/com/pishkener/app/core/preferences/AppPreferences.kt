package com.pishkener.app.core.preferences

import android.content.Context
import android.content.SharedPreferences
import com.pishkener.app.core.model.TransportType
import com.pishkener.app.domain.ai.AiModelOption
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.domain.ai.GeminiModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("pishkener_prefs", Context.MODE_PRIVATE)

    init {
        // Cursor support was removed: drop any stored Cursor credentials, settings and cached models.
        prefs.edit()
            .remove("cursor_api_key")
            .remove("cursor_base_url")
            .remove("cursor_model")
            .remove("fetched_models_CURSOR")
            .apply()
    }

    private val _aiProvider = MutableStateFlow(
        AiProvider.fromId(prefs.getString(KEY_AI_PROVIDER, AiProvider.GEMINI.id))
    )
    val aiProvider: StateFlow<AiProvider> = _aiProvider.asStateFlow()

    private val _geminiApiKey = MutableStateFlow(prefs.getString(KEY_GEMINI_API_KEY, "") ?: "")
    val geminiApiKey: StateFlow<String> = _geminiApiKey.asStateFlow()

    private val _openAiApiKey = MutableStateFlow(prefs.getString(KEY_OPENAI_API_KEY, "") ?: "")
    val openAiApiKey: StateFlow<String> = _openAiApiKey.asStateFlow()

    private val _anthropicApiKey = MutableStateFlow(prefs.getString(KEY_ANTHROPIC_API_KEY, "") ?: "")
    val anthropicApiKey: StateFlow<String> = _anthropicApiKey.asStateFlow()

    private val _geminiModel = MutableStateFlow(
        prefs.getString(KEY_GEMINI_MODEL, GeminiModel.GEMINI_3_8_FLASH.modelId) ?: GeminiModel.GEMINI_3_8_FLASH.modelId
    )
    val geminiModel: StateFlow<String> = _geminiModel.asStateFlow()

    private val _openAiModel = MutableStateFlow(
        prefs.getString(KEY_OPENAI_MODEL, AiProvider.OPENAI.defaultModelId) ?: AiProvider.OPENAI.defaultModelId
    )
    val openAiModel: StateFlow<String> = _openAiModel.asStateFlow()

    private val _anthropicModel = MutableStateFlow(
        prefs.getString(KEY_ANTHROPIC_MODEL, AiProvider.ANTHROPIC.defaultModelId) ?: AiProvider.ANTHROPIC.defaultModelId
    )
    val anthropicModel: StateFlow<String> = _anthropicModel.asStateFlow()

    private val _fetchedModels = MutableStateFlow(
        AiProvider.values().associateWith { loadFetchedModels(it) }
    )

    /** Models fetched live from each provider's API (empty until a valid key loads them). */
    val fetchedModels: StateFlow<Map<AiProvider, List<AiModelOption>>> = _fetchedModels.asStateFlow()

    private fun loadFetchedModels(provider: AiProvider): List<AiModelOption> {
        val raw = prefs.getString("fetched_models_${provider.id}", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                AiModelOption(provider, o.getString("id"), o.optString("name", o.getString("id")), o.optString("desc"))
            }
        }.getOrDefault(emptyList())
    }

    fun saveFetchedModels(provider: AiProvider, models: List<AiModelOption>) {
        val arr = JSONArray()
        models.forEach {
            arr.put(JSONObject().put("id", it.modelId).put("name", it.displayName).put("desc", it.description))
        }
        prefs.edit().putString("fetched_models_${provider.id}", arr.toString()).apply()
        _fetchedModels.value = _fetchedModels.value + (provider to models)
    }

    private val _transportType = MutableStateFlow(
        try {
            val saved = prefs.getString(KEY_TRANSPORT_TYPE, TransportType.BLUETOOTH_SPP.name) ?: TransportType.BLUETOOTH_SPP.name
            TransportType.valueOf(saved)
        } catch (_: Exception) {
            TransportType.BLUETOOTH_SPP
        }
    )
    val transportType: StateFlow<TransportType> = _transportType.asStateFlow()

    private val _pollingProfile = MutableStateFlow(
        try {
            val saved = prefs.getString(KEY_POLLING_PROFILE, com.pishkener.app.core.model.PollingProfile.REALTIME.name)
            com.pishkener.app.core.model.PollingProfile.valueOf(saved ?: com.pishkener.app.core.model.PollingProfile.REALTIME.name)
        } catch (_: Exception) {
            com.pishkener.app.core.model.PollingProfile.REALTIME
        }
    )
    val pollingProfile: StateFlow<com.pishkener.app.core.model.PollingProfile> = _pollingProfile.asStateFlow()

    fun savePollingProfile(profile: com.pishkener.app.core.model.PollingProfile) {
        prefs.edit().putString(KEY_POLLING_PROFILE, profile.name).apply()
        _pollingProfile.value = profile
    }

    private val _deviceAddress = MutableStateFlow(prefs.getString(KEY_DEVICE_ADDRESS, "") ?: "")
    val deviceAddress: StateFlow<String> = _deviceAddress.asStateFlow()

    private val _wifiHost = MutableStateFlow(prefs.getString(KEY_WIFI_HOST, "192.168.0.10") ?: "192.168.0.10")
    val wifiHost: StateFlow<String> = _wifiHost.asStateFlow()

    private val _wifiPort = MutableStateFlow(prefs.getInt(KEY_WIFI_PORT, 35000))
    val wifiPort: StateFlow<Int> = _wifiPort.asStateFlow()

    private val _autoConnect = MutableStateFlow(prefs.getBoolean(KEY_AUTO_CONNECT, false))
    val autoConnect: StateFlow<Boolean> = _autoConnect.asStateFlow()

    private val _googleSearchEnabled = MutableStateFlow(prefs.getBoolean(KEY_GOOGLE_SEARCH, true))
    val googleSearchEnabled: StateFlow<Boolean> = _googleSearchEnabled.asStateFlow()

    private val _liveToolsEnabled = MutableStateFlow(prefs.getBoolean(KEY_LIVE_TOOLS, true))
    val liveToolsEnabled: StateFlow<Boolean> = _liveToolsEnabled.asStateFlow()

    private val _autoRunReadOnlyAiTools = MutableStateFlow(prefs.getBoolean(KEY_AUTO_RUN_READ_ONLY_AI, true))
    val autoRunReadOnlyAiTools: StateFlow<Boolean> = _autoRunReadOnlyAiTools.asStateFlow()

    fun saveAutoRunReadOnlyAiTools(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_RUN_READ_ONLY_AI, enabled).apply()
        _autoRunReadOnlyAiTools.value = enabled
    }

    private val _hasConfiguredCarProfile = MutableStateFlow(prefs.getBoolean(KEY_HAS_CONFIGURED_CAR_PROFILE, false))
    val hasConfiguredCarProfile: StateFlow<Boolean> = _hasConfiguredCarProfile.asStateFlow()

    fun saveHasConfiguredCarProfile(configured: Boolean) {
        prefs.edit().putBoolean(KEY_HAS_CONFIGURED_CAR_PROFILE, configured).apply()
        _hasConfiguredCarProfile.value = configured
    }

    private val _darkMode = MutableStateFlow(prefs.getBoolean(KEY_DARK_MODE, true))
    val darkMode: StateFlow<Boolean> = _darkMode.asStateFlow()

    fun saveDarkMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_MODE, enabled).apply()
        _darkMode.value = enabled
    }

    private val _languageCode = MutableStateFlow(prefs.getString(KEY_LANGUAGE_CODE, "en") ?: "en")
    val languageCode: StateFlow<String> = _languageCode.asStateFlow()

    private val _languagePath = MutableStateFlow(prefs.getString(KEY_LANGUAGE_PATH, "EN.json") ?: "EN.json")
    val languagePath: StateFlow<String> = _languagePath.asStateFlow()

    fun saveLanguage(code: String, path: String) {
        val cleanCode = code.trim().ifBlank { "en" }
        val cleanPath = path.trim().ifBlank { "EN.json" }
        prefs.edit()
            .putString(KEY_LANGUAGE_CODE, cleanCode)
            .putString(KEY_LANGUAGE_PATH, cleanPath)
            .apply()
        _languageCode.value = cleanCode
        _languagePath.value = cleanPath
    }

    fun saveAiProvider(provider: AiProvider) {
        prefs.edit().putString(KEY_AI_PROVIDER, provider.id).apply()
        _aiProvider.value = provider
    }

    fun getApiKeyForProvider(provider: AiProvider): String {
        return when (provider) {
            AiProvider.GEMINI -> _geminiApiKey.value
            AiProvider.OPENAI -> _openAiApiKey.value
            AiProvider.ANTHROPIC -> _anthropicApiKey.value
        }
    }

    fun saveApiKeyForProvider(provider: AiProvider, key: String) {
        val trimmed = key.trim()
        when (provider) {
            AiProvider.GEMINI -> {
                prefs.edit().putString(KEY_GEMINI_API_KEY, trimmed).apply()
                _geminiApiKey.value = trimmed
            }
            AiProvider.OPENAI -> {
                prefs.edit().putString(KEY_OPENAI_API_KEY, trimmed).apply()
                _openAiApiKey.value = trimmed
            }
            AiProvider.ANTHROPIC -> {
                prefs.edit().putString(KEY_ANTHROPIC_API_KEY, trimmed).apply()
                _anthropicApiKey.value = trimmed
            }
        }
    }

    fun getModelForProvider(provider: AiProvider): String {
        return when (provider) {
            AiProvider.GEMINI -> _geminiModel.value
            AiProvider.OPENAI -> _openAiModel.value
            AiProvider.ANTHROPIC -> _anthropicModel.value
        }
    }

    fun saveModelForProvider(provider: AiProvider, modelId: String) {
        val trimmed = modelId.trim().ifBlank { provider.defaultModelId }
        when (provider) {
            AiProvider.GEMINI -> {
                prefs.edit().putString(KEY_GEMINI_MODEL, trimmed).apply()
                _geminiModel.value = trimmed
            }
            AiProvider.OPENAI -> {
                prefs.edit().putString(KEY_OPENAI_MODEL, trimmed).apply()
                _openAiModel.value = trimmed
            }
            AiProvider.ANTHROPIC -> {
                prefs.edit().putString(KEY_ANTHROPIC_MODEL, trimmed).apply()
                _anthropicModel.value = trimmed
            }
        }
    }

    fun saveGeminiApiKey(key: String) {
        saveApiKeyForProvider(AiProvider.GEMINI, key)
    }

    fun saveGeminiModel(modelId: String) {
        saveModelForProvider(AiProvider.GEMINI, modelId)
    }

    fun saveGoogleSearchEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GOOGLE_SEARCH, enabled).apply()
        _googleSearchEnabled.value = enabled
    }

    fun saveLiveToolsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LIVE_TOOLS, enabled).apply()
        _liveToolsEnabled.value = enabled
    }

    fun saveTransportType(type: TransportType) {
        prefs.edit().putString(KEY_TRANSPORT_TYPE, type.name).apply()
        _transportType.value = type
    }

    fun saveDeviceAddress(address: String) {
        prefs.edit().putString(KEY_DEVICE_ADDRESS, address).apply()
        _deviceAddress.value = address
    }

    fun saveWifiConfig(host: String, port: Int) {
        prefs.edit().putString(KEY_WIFI_HOST, host).putInt(KEY_WIFI_PORT, port).apply()
        _wifiHost.value = host
        _wifiPort.value = port
    }

    fun saveAutoConnect(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CONNECT, enabled).apply()
        _autoConnect.value = enabled
    }

    companion object {
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_OPENAI_API_KEY = "openai_api_key"
        private const val KEY_ANTHROPIC_API_KEY = "anthropic_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_OPENAI_MODEL = "openai_model"
        private const val KEY_ANTHROPIC_MODEL = "anthropic_model"
        private const val KEY_TRANSPORT_TYPE = "transport_type"
        private const val KEY_POLLING_PROFILE = "polling_profile"
        private const val KEY_DEVICE_ADDRESS = "device_address"
        private const val KEY_WIFI_HOST = "wifi_host"
        private const val KEY_WIFI_PORT = "wifi_port"
        private const val KEY_AUTO_CONNECT = "auto_connect"
        private const val KEY_GOOGLE_SEARCH = "google_search"
        private const val KEY_LIVE_TOOLS = "live_tools"
        private const val KEY_AUTO_RUN_READ_ONLY_AI = "auto_run_read_only_ai"
        private const val KEY_HAS_CONFIGURED_CAR_PROFILE = "has_configured_car_profile"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_LANGUAGE_CODE = "app_language_code"
        private const val KEY_LANGUAGE_PATH = "app_language_path"
    }
}
