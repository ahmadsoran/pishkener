package com.pishkener.app.domain.ai

import com.pishkener.app.core.database.PishkenerDatabase
import com.pishkener.app.core.database.entity.EcuTuningProfileEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.core.model.TuningCommandStep
import com.pishkener.app.core.model.TuningSuitability
import com.pishkener.app.core.model.VehicleTuningSearchResult
import com.pishkener.app.translation.AppLanguage
import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class VehicleTuningAiGenerator(
    private val geminiService: GeminiAiService,
    private val database: PishkenerDatabase,
    private val languageProvider: () -> AppLanguage = { TranslationManager.currentLanguage }
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    companion object {
        const val TUNING_SAFETY_PREFIX =
            "DANGER — Unverified AI tuning: wrong maps or writes can brick the ECU, void warranty, fail emissions, or damage the engine. " +
                "Use only after backup and professional validation."

        fun tuningSafetyPrefix(): String =
            TranslationManager.t("ai.safety.tuning_unverified_prefix")
                .let { if (it.startsWith("ai.safety.")) TUNING_SAFETY_PREFIX else it }
    }

    suspend fun searchTuningProfiles(
        vehicle: VehicleEntity,
        userGoals: String = ""
    ): Result<VehicleTuningSearchResult> = withContext(Dispatchers.IO) {
        try {
            val prompt = buildPrompt(vehicle, userGoals)
            val aiResponse = geminiService.generateDeepResearchJsonContent(prompt).getOrThrow()
            val root = JSONObject(extractJson(aiResponse))

            val suitObj = root.getJSONObject("suitability")
            val reasonsArray = suitObj.optJSONArray("reasons") ?: JSONArray()
            val reasons = buildList {
                for (i in 0 until reasonsArray.length()) {
                    reasonsArray.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
            val suitability = TuningSuitability(
                recommended = suitObj.optBoolean("recommended", false),
                score = suitObj.optInt("score", 0).coerceIn(0, 100),
                summary = suitObj.optString("summary", "No suitability summary returned."),
                reasons = reasons
            )

            val profilesArray = root.optJSONArray("profiles") ?: JSONArray()
            val parsedProfiles = buildList {
                for (i in 0 until profilesArray.length()) {
                    parseProfile(profilesArray.getJSONObject(i), vehicle.id, i)?.let { add(it) }
                }
            }

            if (parsedProfiles.isEmpty() && suitability.recommended) {
                return@withContext Result.failure(
                    IllegalStateException("AI recommended tuning but returned no executable profiles. Add engine code/market in goals and retry.")
                )
            }

            database.tuningProfileDao().deleteProfilesForVehicle(vehicle.id)
            if (parsedProfiles.isNotEmpty()) {
                database.tuningProfileDao().insertProfiles(parsedProfiles)
            }

            Result.success(VehicleTuningSearchResult(suitability, parsedProfiles))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildPrompt(vehicle: VehicleEntity, userGoals: String): String {
        val lang = languageProvider()
        val langRule = TranslationManager.buildAiLanguageRule(lang)
        return """
            $langRule

            Write human-readable JSON fields ("summary", "reasons", "name", "description", "expectedEffect", "safetyWarning", step "label") strictly in ${lang.title}. Keep JSON keys, "profileType", and "commandHex" untouched.

            You are an automotive ECU calibration researcher. Use Google Search for real-world tuning practices for THIS vehicle.
            Return STRICT JSON only (no markdown).

            Vehicle: ${vehicle.year} ${vehicle.make} ${vehicle.model} ${vehicle.trim}
            Engine: ${vehicle.engineCode}, ${vehicle.engineDisplacementLiters}L, fuel ${vehicle.fuelType}
            Protocol hint: ${vehicle.preferredProtocol ?: "AUTO"}, header ${vehicle.targetHeader ?: "AUTO"}
            User goals: ${userGoals.ifBlank { "General performance / efficiency options" }}

            STEP 1 — Suitability (be honest):
            - ECU remapping / "tuning" is usually meaningful on turbo/supercharged sport platforms, large NA performance engines, or diesels with documented remap support.
            - Often NOT appropriate for economy cars, CVT-only commuters, leased vehicles, or platforms with locked/bootloader-protected ECUs without documented OBD flash.
            - Score 0–100 how sensible OBD/ELM327-oriented tuning research is for this exact car (not whether illegal — whether technically plausible).

            STEP 2 — If score >= 40 OR user explicitly asked for options, return 2–6 DISTINCT tuning profile options found in research
            (e.g. mild stage, sport, eco, octane-specific, valet-safe). Each profile must include ordered ELM327/OBD hex steps that could apply cal changes
            ONLY when documented for this platform. If only read-only calibration IDs exist, use read steps and say "read-only" in description — do not invent flash writes.

            JSON schema:
            {
              "suitability": {
                "recommended": true,
                "score": 72,
                "summary": "One paragraph verdict for this owner.",
                "reasons": ["bullet reason 1", "bullet reason 2"]
              },
              "profiles": [
                {
                  "name": "Stage 1 (91 octane) — research profile",
                  "profileType": "stage1",
                  "description": "What this map changes and prerequisites.",
                  "expectedEffect": "e.g. +15–25 hp estimate from community reports",
                  "researchSource": "Forum thread / map pack name / workshop note",
                  "safetyWarning": "Module-specific risks",
                  "steps": [
                    { "label": "Target ECM", "commandHex": "ATSH7E0", "delayMs": 300 },
                    { "label": "Example UDS write", "commandHex": "2E010203", "delayMs": 500 }
                  ]
                }
              ]
            }

            Rules:
            - Every profile needs researchSource, non-empty steps with commandHex, name, description.
            - Omit profiles you cannot back with a source. No placeholder hex.
            - If suitability score < 40, set recommended false and profiles may be empty unless user goals include "force" — then still return researched read-only or documented options with clear low-suitability warnings.
        """.trimIndent()
    }

    private fun parseProfile(obj: JSONObject, vehicleId: Long, index: Int): EcuTuningProfileEntity? {
        val name = obj.optString("name").trim()
        if (name.isBlank()) return null

        val stepsArray = obj.optJSONArray("steps") ?: JSONArray()
        val steps = buildList {
            for (i in 0 until stepsArray.length()) {
                val s = stepsArray.getJSONObject(i)
                val hex = normalizeHex(s.optString("commandHex"))
                if (hex.isBlank()) continue
                add(
                    TuningCommandStep(
                        label = s.optString("label", "Step ${i + 1}"),
                        commandHex = hex,
                        delayMs = s.optLong("delayMs", 400L)
                    )
                )
            }
        }
        if (steps.isEmpty()) return null

        val researchSource = obj.optString("researchSource").trim().ifBlank {
            "AI web research (source not cited — treat as unverified)"
        }
        val moduleSafety = obj.optString("safetyWarning").trim().ifBlank { null }
        val mergedSafety = buildString {
            append(tuningSafetyPrefix())
            moduleSafety?.let { append(' '); append(it) }
        }

        return EcuTuningProfileEntity(
            vehicleId = vehicleId,
            name = name,
            profileType = obj.optString("profileType", "custom_$index"),
            description = obj.optString("description", name),
            commandStepsJson = json.encodeToString(steps),
            researchSource = researchSource,
            isAiUnverified = true,
            safetyWarning = mergedSafety,
            expectedEffect = obj.optString("expectedEffect").trim().ifBlank { null }
        )
    }

    private fun normalizeHex(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("AT", ignoreCase = true)) {
            return trimmed.uppercase(Locale.US)
        }
        return trimmed.replace(Regex("[^0-9A-Fa-f]"), "").uppercase(Locale.US)
    }

    private fun extractJson(aiResponse: String): String {
        val trimmed = aiResponse.trim()
        val withoutBackticks = when {
            trimmed.startsWith("```json") -> trimmed.removePrefix("```json").substringBeforeLast("```").trim()
            trimmed.startsWith("```") -> trimmed.removePrefix("```").substringBeforeLast("```").trim()
            else -> trimmed
        }
        val firstBrace = withoutBackticks.indexOf('{')
        val lastBrace = withoutBackticks.lastIndexOf('}')
        if (firstBrace != -1 && lastBrace > firstBrace) {
            return withoutBackticks.substring(firstBrace, lastBrace + 1)
        }
        return withoutBackticks
    }
}
