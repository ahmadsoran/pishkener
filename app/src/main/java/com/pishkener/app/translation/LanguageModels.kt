package com.pishkener.app.translation

import androidx.compose.ui.unit.LayoutDirection
import kotlinx.serialization.Serializable

private val KNOWN_RTL_PREFIXES = setOf(
    "ar", "ckb", "fa", "he", "iw", "ur", "ps", "ku", "sd", "yi", "dv"
)

@Serializable
data class AppLanguage(
    val code: String,
    val title: String,
    val path: String,
    val direction: String? = null
) {
    /** Explicit direction in JSON wins; falls back to well-known RTL language prefixes. */
    val isRtl: Boolean
        get() {
            when (direction?.trim()?.lowercase()) {
                "rtl" -> return true
                "ltr" -> return false
            }
            val primary = code.trim().lowercase().substringBefore('-').substringBefore('_')
            return primary in KNOWN_RTL_PREFIXES
        }

    val layoutDirection: LayoutDirection
        get() = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    /** Normalizes both "EN.json" and "langs/EN.json" to "langs/EN.json". */
    val resolvedAssetPath: String
        get() {
            val clean = path.trim().trimStart('/')
            return if (clean.startsWith("langs/")) clean else "langs/$clean"
        }

    companion object {
        val DEFAULT_ENGLISH = AppLanguage(
            code = "en",
            title = "English",
            path = "EN.json",
            direction = "ltr"
        )
    }
}

data class TranslationBundle(
    val language: AppLanguage,
    val strings: Map<String, String>,
    val fallback: Map<String, String> = emptyMap()
) {
    fun t(key: String, vararg args: Pair<String, Any?>): String {
        val template = strings[key] ?: fallback[key] ?: key
        if (args.isEmpty() || !template.contains("{{")) return template
        var result = template
        for ((name, value) in args) {
            result = result.replace("{{$name}}", value?.toString().orEmpty())
        }
        return result
    }

    fun hasKey(key: String): Boolean = key in strings || key in fallback

    companion object {
        val EMPTY = TranslationBundle(
            language = AppLanguage.DEFAULT_ENGLISH,
            strings = emptyMap(),
            fallback = emptyMap()
        )
    }
}
