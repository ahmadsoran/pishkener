package com.pishkener.app.domain.ai

import com.pishkener.app.translation.TranslationManager
import org.json.JSONArray
import org.json.JSONObject

enum class ToolStepStatus {
    RUNNING,
    SUCCEEDED,
    SKIPPED,
    FAILED
}

data class ToolTraceStep(
    val id: String,
    val toolName: String,
    val label: String,
    val detail: String = "",
    val commandHex: String? = null,
    val rawResponse: String? = null,
    val status: ToolStepStatus = ToolStepStatus.RUNNING,
    val durationMs: Long = 0L
)

/** Callbacks provided by PishkenerRepository so the AI agent executes real typed tools. */
class AgentToolExecutor(
    val getVehicleProfileJson: suspend () -> String,
    val getLiveTelemetryJson: suspend () -> String,
    val readDtcsJson: suspend () -> String,
    val getSavedLogsJson: suspend (limit: Int) -> String,
    val executeObdCommand: suspend (command: String, purpose: String, isReadOnly: Boolean) -> Result<String>,
    val autoRunReadOnlyProvider: () -> Boolean
)

object AgenticTools {

    const val TOOL_VEHICLE_PROFILE = "get_vehicle_profile"
    const val TOOL_LIVE_TELEMETRY = "get_live_telemetry"
    const val TOOL_READ_DTCS = "read_dtcs"
    const val TOOL_SAVED_LOGS = "get_saved_logs"
    const val TOOL_RUN_OBD = "execute_obd_command"

    private val READ_ONLY_AT = setOf(
        "ATI", "ATRV", "ATDP", "ATDPN", "AT@1", "AT@2", "ATD0", "ATH0", "ATH1"
    )

    /**
     * Single source of truth for classifying whether an ELM327 / OBD command is safe read-only.
     * Any write, clear (04/14), ECU reset (11), actuator (2F/30/31), header change (ATSH), or
     * unknown command requires explicit user confirmation before execution.
     */
    fun isReadOnlyObdCommand(rawCommand: String): Boolean {
        val compact = rawCommand.trim().uppercase().replace(Regex("\\s+"), "")
        if (compact.isBlank()) return false
        if (compact in READ_ONLY_AT) return true
        if (compact.startsWith("AT")) return false
        // Standard read-only SAE J1979 modes: 01 (live), 02 (freeze frame), 03/07/0A (DTCs), 05/06 (O2/tests), 09 (vehicle info)
        return compact.matches(Regex("^(01[0-9A-F]{2,9}|02[0-9A-F]{2,6}|03|07|0A|05[0-9A-F]{2}|06[0-9A-F]{2}|09[0-9A-F]{2})$"))
    }

    fun normalizeCommand(raw: String): String {
        val t = raw.trim().uppercase()
        return if (t.startsWith("AT")) t.replace(Regex("\\s+"), " ")
        else t.replace(Regex("[^0-9A-F]"), "")
    }

    fun displayLabel(toolName: String, args: JSONObject): String = when (toolName) {
        TOOL_VEHICLE_PROFILE -> TranslationManager.t("ai.tools.vehicle_profile")
        TOOL_LIVE_TELEMETRY -> TranslationManager.t("ai.tools.live_telemetry")
        TOOL_READ_DTCS -> TranslationManager.t("ai.tools.read_dtcs")
        TOOL_SAVED_LOGS -> TranslationManager.t("ai.tools.saved_logs")
        TOOL_RUN_OBD -> {
            val cmd = args.optString("command", "").ifBlank { "OBD" }
            val purpose = args.optString("purpose", "").trim()
            if (purpose.isNotBlank()) "$purpose ($cmd)" else TranslationManager.t("ai.tools.executed_cmd", "command" to cmd)
        }
        else -> toolName
    }

    /** Gemini `functionDeclarations` JSON array. */
    fun geminiFunctionDeclarations(): JSONArray = JSONArray().apply {
        put(
            JSONObject()
                .put("name", TOOL_VEHICLE_PROFILE)
                .put("description", "Returns the active vehicle profile specs (make, model, year, engine, protocol, notes, saved OEM command count).")
                .put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject()))
        )
        put(
            JSONObject()
                .put("name", TOOL_LIVE_TELEMETRY)
                .put("description", "Returns the current real-time OBD-II sensor snapshot, adapter link state, battery voltage, protocol, and queries/sec.")
                .put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject()))
        )
        put(
            JSONObject()
                .put("name", TOOL_READ_DTCS)
                .put("description", "Reads Mode 03 (confirmed), Mode 07 (pending), Mode 0A (permanent) DTCs and freeze frame from the live ECU, or latest saved session DTCs if offline.")
                .put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject()))
        )
        put(
            JSONObject()
                .put("name", TOOL_SAVED_LOGS)
                .put("description", "Returns summaries of recent diagnostic scan and drive-test logs saved for the vehicle.")
                .put(
                    "parameters",
                    JSONObject()
                        .put("type", "OBJECT")
                        .put(
                            "properties",
                            JSONObject().put(
                                "limit",
                                JSONObject().put("type", "INTEGER").put("description", "Maximum number of recent logs to return (1-10).")
                            )
                        )
                )
        )
        put(
            JSONObject()
                .put("name", TOOL_RUN_OBD)
                .put("description", "Sends a single ELM327 AT or OBD-II hex command to the connected adapter. Write/clear/reset/ATSH commands always prompt the user for confirmation.")
                .put(
                    "parameters",
                    JSONObject()
                        .put("type", "OBJECT")
                        .put(
                            "properties",
                            JSONObject()
                                .put("command", JSONObject().put("type", "STRING").put("description", "ELM327 AT or hex command, e.g. '010C', '03', '0902', 'ATRV', '04'."))
                                .put("purpose", JSONObject().put("type", "STRING").put("description", "Short plain-English reason for sending this command."))
                        )
                        .put("required", JSONArray().put("command").put("purpose"))
                )
        )
    }

    /** OpenAI `tools` JSON array. */
    fun openAiTools(): JSONArray = JSONArray().apply {
        fun addTool(name: String, description: String, properties: JSONObject = JSONObject(), required: List<String> = emptyList()) {
            val params = JSONObject().put("type", "object").put("properties", properties)
            if (required.isNotEmpty()) params.put("required", JSONArray(required))
            put(
                JSONObject()
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", name)
                            .put("description", description)
                            .put("parameters", params)
                    )
            )
        }
        addTool(TOOL_VEHICLE_PROFILE, "Returns the active vehicle profile specs and protocol.")
        addTool(TOOL_LIVE_TELEMETRY, "Returns real-time OBD-II sensor snapshot and link health.")
        addTool(TOOL_READ_DTCS, "Scans confirmed, pending, and permanent DTCs plus freeze frame (or latest saved DTCs if offline).")
        addTool(
            TOOL_SAVED_LOGS,
            "Returns summaries of recent diagnostic scan and drive-test logs.",
            JSONObject().put("limit", JSONObject().put("type", "integer").put("description", "Max logs (1-10)"))
        )
        addTool(
            TOOL_RUN_OBD,
            "Sends a single ELM327 AT or OBD-II hex command. Write/clear/reset/ATSH always prompt user confirmation.",
            JSONObject()
                .put("command", JSONObject().put("type", "string").put("description", "ELM327 AT or hex command"))
                .put("purpose", JSONObject().put("type", "string").put("description", "Short plain-English reason")),
            listOf("command", "purpose")
        )
    }

    /** Anthropic `tools` JSON array. */
    fun anthropicTools(): JSONArray = JSONArray().apply {
        fun addTool(name: String, description: String, properties: JSONObject = JSONObject(), required: List<String> = emptyList()) {
            val schema = JSONObject().put("type", "object").put("properties", properties)
            if (required.isNotEmpty()) schema.put("required", JSONArray(required))
            put(
                JSONObject()
                    .put("name", name)
                    .put("description", description)
                    .put("input_schema", schema)
            )
        }
        addTool(TOOL_VEHICLE_PROFILE, "Returns the active vehicle profile specs and protocol.")
        addTool(TOOL_LIVE_TELEMETRY, "Returns real-time OBD-II sensor snapshot and link health.")
        addTool(TOOL_READ_DTCS, "Scans confirmed, pending, and permanent DTCs plus freeze frame (or latest saved DTCs if offline).")
        addTool(
            TOOL_SAVED_LOGS,
            "Returns summaries of recent diagnostic scan and drive-test logs.",
            JSONObject().put("limit", JSONObject().put("type", "integer").put("description", "Max logs (1-10)"))
        )
        addTool(
            TOOL_RUN_OBD,
            "Sends a single ELM327 AT or OBD-II hex command. Write/clear/reset/ATSH always prompt user confirmation.",
            JSONObject()
                .put("command", JSONObject().put("type", "string").put("description", "ELM327 AT or hex command"))
                .put("purpose", JSONObject().put("type", "string").put("description", "Short plain-English reason")),
            listOf("command", "purpose")
        )
    }
}
