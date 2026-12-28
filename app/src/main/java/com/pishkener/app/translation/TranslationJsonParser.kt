package com.pishkener.app.translation

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object TranslationJsonParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Parses `available_langs.json`. Supports either a top-level JSON array
     * `[{ "code": "en", "title": "English", "path": "EN.json", "direction": "ltr" }]`
     * or an object wrapper `{ "languages": [...] }`.
     */
    fun parseAvailableLanguages(rawJson: String): List<AppLanguage> {
        val element = json.parseToJsonElement(rawJson)
        val arrayElement = when (element) {
            is JsonArray -> element
            is JsonObject -> element["languages"] as? JsonArray ?: element["langs"] as? JsonArray
            else -> null
        } ?: return emptyList()

        val seen = mutableSetOf<String>()
        return arrayElement.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val title = obj.stringOrNull("title") ?: return@mapNotNull null
            val path = obj.stringOrNull("path")
                ?: obj.stringOrNull("file")
                ?: obj.stringOrNull("fileName")
                ?: return@mapNotNull null
            val code = obj.stringOrNull("code")
                ?: path.substringAfterLast('/').substringBeforeLast('.').lowercase()
            val direction = obj.stringOrNull("direction") ?: obj.stringOrNull("dir")
            val dedupeKey = "${code.lowercase()}|${path.trim().lowercase()}"
            if (!seen.add(dedupeKey)) return@mapNotNull null
            AppLanguage(
                code = code,
                title = title,
                path = path,
                direction = direction
            )
        }
    }

    /** Flattens a nested web-i18n-style JSON object into dot-separated keys. */
    fun flattenJson(rawJson: String): Map<String, String> {
        val root = json.parseToJsonElement(rawJson) as? JsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        flattenObject("", root, out)
        return out
    }

    private fun flattenObject(prefix: String, obj: JsonObject, out: MutableMap<String, String>) {
        for ((key, value) in obj) {
            val fullKey = if (prefix.isEmpty()) key else "$prefix.$key"
            flattenElement(fullKey, value, out)
        }
    }

    private fun flattenElement(key: String, element: JsonElement, out: MutableMap<String, String>) {
        when (element) {
            is JsonObject -> flattenObject(key, element, out)
            is JsonPrimitive -> out[key] = element.content
            is JsonArray -> {
                // Allow referencing arrays by index if ever added in translation files
                element.forEachIndexed { idx, item ->
                    flattenElement("$key.$idx", item, out)
                }
            }
        }
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (!primitive.isString && primitive.content == "null") return null
        return primitive.content.trim().ifBlank { null }
    }
}
