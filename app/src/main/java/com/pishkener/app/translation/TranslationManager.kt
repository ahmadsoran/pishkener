package com.pishkener.app.translation

import android.content.Context
import android.content.res.AssetManager
import com.pishkener.app.core.preferences.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object TranslationManager {

    const val LANGS_DIR = "langs"
    const val AVAILABLE_LANGS_ASSET = "$LANGS_DIR/available_langs.json"
    const val DEFAULT_EN_ASSET = "$LANGS_DIR/EN.json"

    private var assetManager: AssetManager? = null
    private var preferences: AppPreferences? = null
    private var englishFallback: Map<String, String> = emptyMap()

    private val _availableLanguages = MutableStateFlow(listOf(AppLanguage.DEFAULT_ENGLISH))
    val availableLanguages: StateFlow<List<AppLanguage>> = _availableLanguages.asStateFlow()

    private val _currentBundle = MutableStateFlow(TranslationBundle.EMPTY)
    val currentBundle: StateFlow<TranslationBundle> = _currentBundle.asStateFlow()

    val currentLanguage: AppLanguage
        get() = _currentBundle.value.language

    /**
     * Loads `langs/available_langs.json`, `langs/EN.json` fallback, and the persisted language
     * synchronously so the very first UI frame uses the right text and RTL/LTR direction.
     */
    fun init(context: Context, preferences: AppPreferences) {
        this.assetManager = context.applicationContext.assets
        this.preferences = preferences

        val available = loadAvailableLanguagesFromAssets()
        _availableLanguages.value = available

        englishFallback = readAndFlattenAsset(DEFAULT_EN_ASSET).getOrDefault(emptyMap())

        val savedPath = preferences.languagePath.value
        val savedCode = preferences.languageCode.value
        val resolved = available.firstOrNull {
            it.resolvedAssetPath.equals(
                if (savedPath.startsWith("langs/")) savedPath else "langs/$savedPath",
                ignoreCase = true
            )
        } ?: available.firstOrNull {
            it.code.equals(savedCode, ignoreCase = true)
        } ?: available.firstOrNull {
            it.code.equals("en", ignoreCase = true)
        } ?: available.first()

        val loaded = readAndFlattenAsset(resolved.resolvedAssetPath)
        if (loaded.isSuccess) {
            _currentBundle.value = TranslationBundle(
                language = resolved,
                strings = loaded.getOrThrow(),
                fallback = englishFallback
            )
        } else {
            val fallbackLang = available.firstOrNull { it.code.equals("en", ignoreCase = true) }
                ?: AppLanguage.DEFAULT_ENGLISH
            _currentBundle.value = TranslationBundle(
                language = fallbackLang,
                strings = englishFallback,
                fallback = englishFallback
            )
        }
    }

    /**
     * Loads a language JSON file based on [language.path], switches the active bundle immediately,
     * and persists the choice in [AppPreferences]. Reverts to English if loading fails.
     */
    fun selectLanguage(language: AppLanguage): Result<AppLanguage> {
        val loaded = readAndFlattenAsset(language.resolvedAssetPath)
        return if (loaded.isSuccess) {
            _currentBundle.value = TranslationBundle(
                language = language,
                strings = loaded.getOrThrow(),
                fallback = englishFallback
            )
            preferences?.saveLanguage(language.code, language.path)
            Result.success(language)
        } else {
            val fallbackLang = _availableLanguages.value.firstOrNull { it.code.equals("en", ignoreCase = true) }
                ?: AppLanguage.DEFAULT_ENGLISH
            _currentBundle.value = TranslationBundle(
                language = fallbackLang,
                strings = englishFallback,
                fallback = englishFallback
            )
            preferences?.saveLanguage(fallbackLang.code, fallbackLang.path)
            Result.failure(loaded.exceptionOrNull() ?: IllegalStateException("Failed to load ${language.path}"))
        }
    }

    /** For JVM unit tests or dynamic in-memory language loading without an Android Context. */
    fun setBundleForTesting(bundle: TranslationBundle, available: List<AppLanguage> = listOf(bundle.language)) {
        englishFallback = bundle.fallback
        _availableLanguages.value = available
        _currentBundle.value = bundle
    }

    fun t(key: String, vararg args: Pair<String, Any?>): String {
        return _currentBundle.value.t(key, *args)
    }

    /**
     * Single source of truth instructing every AI provider (Gemini, OpenAI, Anthropic) to always
     * reply in the user's selected app language, even if the prompt itself is in another language.
     */
    fun buildAiLanguageRule(language: AppLanguage = currentLanguage): String {
        return """
            LANGUAGE REQUIREMENT (HIGHEST PRIORITY):
            You MUST write your entire response strictly in ${language.title} (language code: ${language.code}), even if the user writes their prompt in a different language.
            Do NOT switch to the language used in the user's prompt.
            Keep only technical identifiers untouched: OBD-II/ELM327 hex commands, AT commands, DTC codes (e.g. P0300), PID numbers, JSON keys, enum values, URLs, and standard unit symbols (km/h, RPM, °C, V, kPa, %, g/s).
        """.trimIndent()
    }

    private fun loadAvailableLanguagesFromAssets(): List<AppLanguage> {
        val manager = assetManager ?: return listOf(AppLanguage.DEFAULT_ENGLISH)
        return runCatching {
            val raw = manager.open(AVAILABLE_LANGS_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = TranslationJsonParser.parseAvailableLanguages(raw)
            parsed.ifEmpty { listOf(AppLanguage.DEFAULT_ENGLISH) }
        }.getOrDefault(listOf(AppLanguage.DEFAULT_ENGLISH))
    }

    private fun readAndFlattenAsset(assetPath: String): Result<Map<String, String>> {
        val manager = assetManager ?: return Result.failure(IllegalStateException("TranslationManager not initialized"))
        return runCatching {
            val raw = manager.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            TranslationJsonParser.flattenJson(raw)
        }
    }
}
