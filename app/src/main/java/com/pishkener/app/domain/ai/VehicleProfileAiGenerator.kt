package com.pishkener.app.domain.ai

import androidx.room.withTransaction
import com.pishkener.app.core.database.PishkenerDatabase
import com.pishkener.app.core.database.entity.CommandCategory
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.translation.AppLanguage
import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class VehicleProfileGenerationResult(
    val vehicle: VehicleEntity,
    val commands: List<VehicleCommandEntity>,
    val supportedLivePidsCount: Int,
    val supportedResetsCount: Int,
    val supportedActuatorsCount: Int,
    val supportedModuleDiagnosticsCount: Int,
    val disabledFeaturesCount: Int
)

class VehicleProfileAiGenerator(
    private val geminiService: GeminiAiService,
    private val database: PishkenerDatabase,
    private val languageProvider: () -> AppLanguage = { TranslationManager.currentLanguage }
) {

    companion object {
        const val AI_UNVERIFIED_SAFETY_PREFIX =
            "DANGER — Unverified AI research: this hex may be wrong for your ECU, market, or firmware. " +
                "Confirm with factory data or a trusted scan tool before any write, clear, or actuator command."

        fun aiUnverifiedSafetyPrefix(): String =
            TranslationManager.t("ai.safety.oem_unverified_prefix")
                .let { if (it.startsWith("ai.safety.")) AI_UNVERIFIED_SAFETY_PREFIX else it }
    }

    suspend fun generateAndSaveProfile(
        make: String,
        model: String,
        year: Int,
        trim: String,
        engine: String,
        notes: String = "",
        targetVehicleId: Long? = null
    ): Result<VehicleProfileGenerationResult> = withContext(Dispatchers.IO) {
        try {
            val prompt = buildResearchPrompt(make, model, year, trim, engine, notes)
            val aiResponse = geminiService.generateDeepResearchJsonContent(prompt).getOrThrow()

            val jsonString = extractJson(aiResponse)
            val json = JSONObject(jsonString)

            val vObj = json.getJSONObject("vehicle")
            val existingMatch = if (targetVehicleId != null) {
                database.vehicleDao().getVehicleById(targetVehicleId)
            } else {
                database.vehicleDao().getAllVehiclesSync().firstOrNull {
                    it.year == year &&
                        it.make.equals(make.trim(), ignoreCase = true) &&
                        it.model.equals(model.trim(), ignoreCase = true)
                }
            }

            // Parse and validate commands BEFORE touching the database so failed AI output
            // never clears the user's active default vehicle or wipes existing OEM commands.
            val cmdArray = json.optJSONArray("commands") ?: JSONArray()
            val candidateCommands = buildList {
                for (i in 0 until cmdArray.length()) {
                    parseAiCommandJson(cmdArray.getJSONObject(i), existingMatch?.id ?: 0L, i)?.let { add(it) }
                }
            }

            if (candidateCommands.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "AI returned no executable OEM commands with hex strings. Try again with more vehicle details (year, engine code, market)."
                    )
                )
            }

            val newVehicle = VehicleEntity(
                id = existingMatch?.id ?: 0L,
                make = vObj.optString("make", make).ifBlank { make.trim() },
                model = vObj.optString("model", model).ifBlank { model.trim() },
                year = vObj.optInt("year", year),
                trim = vObj.optString("trim", trim).ifBlank { existingMatch?.trim ?: "Base" },
                engineDisplacementLiters = vObj.optDoubleOrDefault("engineDisplacementLiters", existingMatch?.engineDisplacementLiters ?: 2.0),
                engineCode = vObj.optString("engineCode", engine.ifBlank { existingMatch?.engineCode ?: "Standard Engine" }),
                preferredProtocol = vObj.optString("preferredProtocol", existingMatch?.preferredProtocol ?: "Automatic OBD-II (ATSP0)"),
                targetHeader = vObj.optString("targetHeader", existingMatch?.targetHeader ?: "AUTO"),
                customInitCommands = vObj.optString("customInitCommands", existingMatch?.customInitCommands ?: "ATSP0"),
                curbWeightKg = vObj.optDoubleOrDefault("curbWeightKg", existingMatch?.curbWeightKg ?: 1400.0),
                frontalAreaSqMeters = vObj.optDoubleOrDefault("frontalAreaSqMeters", existingMatch?.frontalAreaSqMeters ?: 2.15),
                dragCoefficient = vObj.optDoubleOrDefault("dragCoefficient", existingMatch?.dragCoefficient ?: 0.30),
                volumetricEfficiencyPct = vObj.optDoubleOrDefault("volumetricEfficiencyPct", existingMatch?.volumetricEfficiencyPct ?: 82.0),
                fuelType = vObj.optString("fuelType", existingMatch?.fuelType ?: "GASOLINE"),
                fuelTankCapacityLiters = vObj.optDoubleOrDefault("fuelTankCapacityLiters", existingMatch?.fuelTankCapacityLiters ?: 60.0),
                boostAdjustmentPsi = vObj.optDoubleOrDefault("boostAdjustmentPsi", existingMatch?.boostAdjustmentPsi ?: 14.7),
                isDefault = true,
                notes = notes.trim().ifBlank { vObj.optString("notes", existingMatch?.notes ?: "AI-assisted vehicle profile") }
            )

            val (savedVehicle, parsedCommands) = database.withTransaction {
                database.vehicleDao().clearDefaultVehicle()
                val vehicleId = if (existingMatch != null) {
                    database.vehicleDao().updateVehicle(newVehicle)
                    database.vehicleCommandDao().deleteCommandsForVehicle(existingMatch.id)
                    existingMatch.id
                } else {
                    database.vehicleDao().insertVehicle(newVehicle)
                }
                val finalVehicle = newVehicle.copy(id = vehicleId)
                val finalCommands = candidateCommands.map { it.copy(vehicleId = vehicleId) }
                database.vehicleCommandDao().insertCommands(finalCommands)
                finalVehicle to finalCommands
            }

            val liveCount = parsedCommands.count { it.category == CommandCategory.LIVE_PID && it.isSupported }
            val resetCount = parsedCommands.count { it.category == CommandCategory.ECU_RESET && it.isSupported }
            val actCount = parsedCommands.count { (it.category == CommandCategory.ACTUATOR_TEST || it.category == CommandCategory.CYLINDER_CUT) && it.isSupported }
            val moduleDiagCount = parsedCommands.count {
                (it.category == CommandCategory.DTC_READ || it.category == CommandCategory.INITIALIZATION) && it.isSupported
            }
            val disabledCount = parsedCommands.count { !it.isSupported }

            Result.success(
                VehicleProfileGenerationResult(
                    vehicle = savedVehicle,
                    commands = parsedCommands,
                    supportedLivePidsCount = liveCount,
                    supportedResetsCount = resetCount,
                    supportedActuatorsCount = actCount,
                    supportedModuleDiagnosticsCount = moduleDiagCount,
                    disabledFeaturesCount = disabledCount
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildResearchPrompt(
        make: String,
        model: String,
        year: Int,
        trim: String,
        engine: String,
        notes: String
    ): String {
        val lang = languageProvider()
        val langRule = TranslationManager.buildAiLanguageRule(lang)
        return """
            $langRule

            Write human-readable JSON fields ("name", "description", "safetyWarning", "notes") strictly in ${lang.title}. Keep JSON keys, "category" enums, "commandKey", and "commandHex" strictly untouched.

            You are an Elite Automotive Diagnostics & Protocol Reverse Engineering AI.
            Use Google Search aggressively. Cross-check factory service manuals, OEM workshop procedures,
            publicly leaked manufacturer diagnostic databases, enthusiast reverse-engineering writeups (e.g. Ross-Tech VCDS labels,
            OBD scanner forum hex dumps, UDS service ID tables), and model-specific CAN gateway notes for THIS exact vehicle.

            Vehicle:
            - Make: $make
            - Model: $model
            - Year: $year
            - Trim: $trim
            - Engine: $engine
            - Extra Context: $notes

            TECHNICAL REQUIREMENTS TO RESEARCH & MAP:
            1. Physical Network Protocol & Header:
               - ISO 15765-4 CAN (11-bit / 29-bit), KWP2000, ISO 9141-2, or J1850 as applicable.
               - ECM functional header (often 7E0/7E8) plus per-module CAN IDs / ELM327 ATSH targets for non-powertrain ECUs.

            2. Deep multi-ECU manufacturer coverage (search each module family for this make/model/year):
               - SRS / airbag (ACM, SDM, ABM) — DTC read/clear where documented on OBD/UDS/KWP with module header.
               - ABS / ESP / stability — wheel speed, bleed routines, DTC read.
               - BCM / body / comfort — windows, locks, lighting adaptation reads.
               - TCM / transmission — fluid temp LIVE_PID, adaptation resets, DTC read.
               - IPC / cluster, HVAC / climate, EPS / steering, TPMS, immobilizer / security gateway.
               - Hybrid/EV HV battery management ONLY when this powertrain applies.

            3. OEM executable commands (DO NOT duplicate universal SAE Mode 01 PIDs like 010C/0105 — app already has those):
               - LIVE_PID: Mode 21/22/UDS/custom hex only when verified for this ECU.
               - DTC_READ: module-specific UDS (e.g. 19 02 …), KWP, or OEM Mode 03 variants — include which ECU/module in name + description.
               - DTC_CLEAR: module-specific clear hex when documented (never guess destructive clears).
               - ECU_RESET, ACTUATOR_TEST, CYLINDER_CUT with concrete hex.
               - INITIALIZATION: ELM327 AT commands to target a module before its hex (e.g. ATSH, ATCRA, ATSW) — one command per row, commandHex must start with "AT".

            COMMAND OUTPUT RULES (strict):
               - Include ONLY commands sendable on ELM327 with non-empty commandHex.
               - Every command MUST have "name" (short UI label), "description" (1–3 sentences: module, protocol, risk), "commandHex".
               - Every command MUST include "researchSource": short citation of where the hex was found (manual title, forum thread, Ross-Tech label, leak database name, etc.).
               - Use "safetyWarning" for module-specific risks (SRS/airbag, immobilizer, steering, HV, irreversible resets) in addition to researchSource.
               - Set "isSupported": true for every returned command.
               - Omit dealer-only tools, seed/key security access you cannot complete on ELM327, and placeholders without hex.
               - Prefer verifiable leaked/service-manual hex over guesses; if uncertain, omit rather than invent.

            RETURN ONLY A STRICT VALID JSON OBJECT with this schema (no markdown formatting, no code block backticks):
            {
              "vehicle": {
                "make": "$make",
                "model": "$model",
                "year": $year,
                "trim": "$trim",
                "engineCode": "$engine",
                "engineDisplacementLiters": 2.0,
                "preferredProtocol": "...",
                "targetHeader": "...",
                "customInitCommands": "...",
                "curbWeightKg": 1400.0,
                "frontalAreaSqMeters": 2.15,
                "dragCoefficient": 0.30,
                "volumetricEfficiencyPct": 82.0,
                "fuelType": "GASOLINE",
                "fuelTankCapacityLiters": 60.0,
                "boostAdjustmentPsi": 14.7,
                "notes": "..."
              },
              "commands": [
                {
                  "category": "INITIALIZATION",
                  "commandKey": "srs_header",
                  "name": "Target SRS / airbag module",
                  "description": "ELM327 header filter for SRS ECU on this platform; run before SRS DTC read commands.",
                  "commandHex": "ATSH715",
                  "researchSource": "Example: VAG CAN gateway chart / Ross-Tech SRS addressing note",
                  "safetyWarning": "Airbag/SRS work can deploy restraint systems if wiring or commands are wrong. Ignition ON, engine OFF unless documented otherwise.",
                  "isSupported": true
                },
                {
                  "category": "DTC_READ",
                  "commandKey": "srs_dtc_read",
                  "name": "SRS stored DTCs (UDS)",
                  "description": "Read SRS/airbag stored fault codes on this module after ATSH targeting.",
                  "commandHex": "19020C",
                  "researchSource": "Example: UDS 0x19 service table from OEM workshop leak",
                  "safetyWarning": "Read-only; still requires correct module header.",
                  "isSupported": true
                }
              ]
            }

            IMPORTANT: Omit optional numeric fields (minValue, maxValue, warningThreshold, dangerThreshold) when unknown — never use JSON null for numbers.
        """.trimIndent()
    }

    private fun parseAiCommandJson(cObj: JSONObject, vehicleId: Long, index: Int): VehicleCommandEntity? {
        val catStr = cObj.optString("category", "LIVE_PID")
        val category = try {
            CommandCategory.valueOf(catStr)
        } catch (_: Exception) {
            CommandCategory.LIVE_PID
        }

        val label = cObj.optString("name")
            .ifBlank { cObj.optString("label") }
            .ifBlank { cObj.optString("title") }
        val description = cObj.optString("description")
            .ifBlank { cObj.optString("detail") }
            .ifBlank { label }

        val commandHex = normalizeCommandHex(cObj.optString("commandHex"))
        if (commandHex.isBlank()) return null

        if (label.isBlank()) return null

        val researchSource = cObj.optNullableString("researchSource")
            ?: cObj.optNullableString("source")
            ?: cObj.optNullableString("citation")
            ?: "AI web research (source not cited — treat as unverified)"

        val moduleSafety = cObj.optNullableString("safetyWarning")
        val mergedSafety = buildString {
            append(aiUnverifiedSafetyPrefix())
            if (!moduleSafety.isNullOrBlank()) {
                append(' ')
                append(moduleSafety)
            }
        }

        val draft = VehicleCommandEntity(
            vehicleId = vehicleId,
            isGeneral = false,
            category = category,
            commandKey = cObj.optString("commandKey", "OEM_$index"),
            name = label.trim(),
            description = description.trim(),
            commandHex = commandHex,
            mode = cObj.optNullableString("mode"),
            pid = cObj.optNullableString("pid"),
            equation = cObj.optNullableString("equation"),
            unit = cObj.optNullableString("unit"),
            minValue = cObj.optNullableFloat("minValue"),
            maxValue = cObj.optNullableFloat("maxValue"),
            warningThreshold = cObj.optNullableFloat("warningThreshold"),
            dangerThreshold = cObj.optNullableFloat("dangerThreshold"),
            safetyWarning = mergedSafety,
            timeoutMs = cObj.optLong("timeoutMs", 2000L),
            isSupported = true,
            researchSource = researchSource,
            isAiUnverified = true
        )

        return if (shouldPersistAiOemCommand(draft)) draft else null
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().ifBlank { null }
    }

    private fun normalizeCommandHex(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("AT", ignoreCase = true)) {
            return trimmed.uppercase(Locale.US)
        }
        return trimmed.replace(Regex("[^0-9A-Fa-f]"), "").uppercase(Locale.US)
    }

    private fun shouldPersistAiOemCommand(cmd: VehicleCommandEntity): Boolean {
        if (cmd.commandHex.isBlank()) return false
        return when (cmd.category) {
            CommandCategory.ECU_RESET,
            CommandCategory.ACTUATOR_TEST,
            CommandCategory.CYLINDER_CUT,
            CommandCategory.DTC_CLEAR,
            CommandCategory.DTC_READ -> true
            CommandCategory.INITIALIZATION -> cmd.commandHex.startsWith("AT", ignoreCase = true)
            CommandCategory.LIVE_PID -> {
                // Skip standard Mode 01 — covered by Torque universal catalog
                !cmd.commandHex.matches(Regex("01[0-9A-F]{2}"))
            }
            else -> false
        }
    }

    private fun JSONObject.optDoubleOrDefault(key: String, default: Double): Double {
        if (!has(key) || isNull(key)) return default
        return optDouble(key, default)
    }

    private fun JSONObject.optNullableFloat(key: String): Float? {
        if (!has(key) || isNull(key)) return null
        return when (val raw = opt(key)) {
            is Number -> raw.toDouble().toFloat()
            is String -> raw.toString().toDoubleOrNull()?.toFloat()
            else -> null
        }
    }

    private fun extractJson(aiResponse: String): String {
        val trimmed = aiResponse.trim()
        val withoutBackticks = if (trimmed.startsWith("```json")) {
            trimmed.removePrefix("```json").substringBeforeLast("```").trim()
        } else if (trimmed.startsWith("```")) {
            trimmed.removePrefix("```").substringBeforeLast("```").trim()
        } else {
            trimmed
        }

        val firstBrace = withoutBackticks.indexOf('{')
        val lastBrace = withoutBackticks.lastIndexOf('}')
        if (firstBrace != -1 && lastBrace != -1 && lastBrace > firstBrace) {
            return withoutBackticks.substring(firstBrace, lastBrace + 1)
        }
        return withoutBackticks
    }
}
