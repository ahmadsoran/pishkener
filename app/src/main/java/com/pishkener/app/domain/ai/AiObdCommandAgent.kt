package com.pishkener.app.domain.ai

import com.pishkener.app.core.model.ObdConnectionState
import com.pishkener.app.domain.obd.Elm327Engine
import com.pishkener.app.translation.AppLanguage
import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** One ELM327 / OBD command the AI wants to run after user approval. */
data class PendingAiObdCommand(
    val command: String,
    val purpose: String,
    val attemptIndex: Int,
    val maxAttempts: Int
)

/** Outcome of a single approved OBD command execution. */
data class AiObdCommandResult(
    val command: String,
    val rawResponse: String,
    val succeeded: Boolean
)

/**
 * Plans OBD commands via Gemini (with web search), waits for user approval per command,
 * executes on the adapter, and retries with new research until the task completes or limits hit.
 */
class AiObdCommandAgent(
    private val geminiService: GeminiAiService,
    private val languageProvider: () -> AppLanguage = { TranslationManager.currentLanguage }
) {
    private val maxAttempts = 8

    suspend fun runTask(
        userGoal: String,
        vehicleSummary: String,
        isTransportConnected: Boolean,
        connectionState: ObdConnectionState,
        elmEngine: Elm327Engine,
        sendRawCommand: suspend (String) -> Result<String>,
        onAssistantStatus: suspend (String) -> Unit,
        requestCommandApproval: suspend (PendingAiObdCommand) -> Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isTransportConnected || connectionState !is ObdConnectionState.Connected) {
            onAssistantStatus(TranslationManager.t("ai.errors.obd_not_connected"))
            return@withContext Result.success("OBD not connected")
        }

        val healthProbe = sendRawCommand("0100").getOrNull().orEmpty()
        if (!elmEngine.isPositiveEcuResponse(healthProbe)) {
            onAssistantStatus(TranslationManager.t("ai.errors.ecu_silent_0100", "response" to healthProbe))
        }

        val executionLog = mutableListOf<AiObdCommandResult>()
        var attempt = 0

        while (attempt < maxAttempts) {
            attempt++
            val planPrompt = buildPlannerPrompt(userGoal, vehicleSummary, executionLog, attempt)
            val planJsonResult = geminiService.generateJsonContent(planPrompt)
            if (planJsonResult.isFailure) {
                onAssistantStatus(
                    TranslationManager.t("ai.errors.planner_failed", "error" to (planJsonResult.exceptionOrNull()?.message ?: ""))
                )
                continue
            }
            val plan = parsePlannerJson(planJsonResult.getOrThrow())
            when (plan.action) {
                "complete" -> {
                    onAssistantStatus(plan.userMessage.ifBlank { plan.reasoning })
                    return@withContext Result.success(plan.userMessage)
                }
                "need_connection" -> {
                    onAssistantStatus(plan.userMessage.ifBlank { TranslationManager.t("ai.errors.need_connection") })
                    return@withContext Result.success(plan.userMessage)
                }
                "execute" -> {
                    val cmd = normalizeObdCommand(plan.command)
                    if (cmd.isBlank()) {
                        onAssistantStatus(TranslationManager.t("ai.errors.empty_command", "attempt" to attempt))
                        continue
                    }
                    val approved = requestCommandApproval(
                        PendingAiObdCommand(
                            command = cmd,
                            purpose = plan.purpose.ifBlank { plan.reasoning },
                            attemptIndex = attempt,
                            maxAttempts = maxAttempts
                        )
                    )
                    if (!approved) {
                        onAssistantStatus(TranslationManager.t("ai.errors.command_skipped", "command" to cmd))
                        return@withContext Result.success("User declined OBD command")
                    }
                    val respResult = sendRawCommand(cmd)
                    if (respResult.isFailure) {
                        val e = respResult.exceptionOrNull()
                        executionLog.add(AiObdCommandResult(cmd, e?.message ?: "error", succeeded = false))
                        onAssistantStatus(
                            TranslationManager.t("ai.errors.command_failed", "command" to cmd, "error" to (e?.message ?: ""))
                        )
                        continue
                    }
                    val resp = respResult.getOrThrow()
                    val ok = !elmEngine.isErrorResponse(resp)
                    executionLog.add(AiObdCommandResult(cmd, resp, succeeded = ok))
                    onAssistantStatus(
                        "**OBD executed:** `$cmd`\n\n**ECU reply:** `$resp`\n\n${if (ok) "Analyzing result…" else "Reply looks like an error — researching alternate command…"}"
                    )
                    if (plan.actionAfterExecute == "complete" && ok) {
                        onAssistantStatus(plan.userMessage.ifBlank { "Task finished using `$cmd`." })
                        return@withContext Result.success(plan.userMessage)
                    }
                }
                else -> {
                    onAssistantStatus("Unexpected AI action `${plan.action}` — retrying planner…")
                }
            }
        }

        onAssistantStatus(TranslationManager.t("ai.errors.max_attempts", "max" to maxAttempts))
        Result.success("Max attempts reached")
    }

    private data class PlannerStep(
        val action: String,
        val command: String,
        val purpose: String,
        val reasoning: String,
        val userMessage: String,
        val actionAfterExecute: String
    )

    private fun parsePlannerJson(raw: String): PlannerStep {
        val jsonString = extractJsonObject(raw)
        val obj = JSONObject(jsonString)
        return PlannerStep(
            action = obj.optString("action", "execute").lowercase(),
            command = obj.optString("command", ""),
            purpose = obj.optString("purpose", ""),
            reasoning = obj.optString("reasoning", ""),
            userMessage = obj.optString("userMessage", ""),
            actionAfterExecute = obj.optString("afterExecute", "continue").lowercase()
        )
    }

    private fun extractJsonObject(text: String): String {
        val trimmed = text.trim()
        val stripped = when {
            trimmed.startsWith("```json") -> trimmed.removePrefix("```json").substringBeforeLast("```").trim()
            trimmed.startsWith("```") -> trimmed.removePrefix("```").substringBeforeLast("```").trim()
            else -> trimmed
        }
        val start = stripped.indexOf('{')
        val end = stripped.lastIndexOf('}')
        if (start >= 0 && end > start) return stripped.substring(start, end + 1)
        return stripped
    }

    private fun normalizeObdCommand(raw: String): String {
        val t = raw.trim().uppercase()
        if (t.startsWith("AT")) return t.replace(Regex("\\s+"), " ")
        return t.replace(Regex("[^0-9A-F]"), "")
    }

    private fun buildPlannerPrompt(
        userGoal: String,
        vehicleSummary: String,
        log: List<AiObdCommandResult>,
        attempt: Int
    ): String {
        val history = if (log.isEmpty()) {
            "No commands executed yet."
        } else {
            log.joinToString("\n") { "- `${it.command}` → `${it.rawResponse}` (ok=${it.succeeded})" }
        }
        val lang = languageProvider()
        val langRule = TranslationManager.buildAiLanguageRule(lang)
        return """
            $langRule

            Write "purpose", "reasoning", and "userMessage" strictly in ${lang.title}. Keep JSON keys, "action", "afterExecute", and hex/AT "command" untouched.

            You are an OBD-II / ELM327 diagnostic agent (Torque Pro style SAE J1979).
            Vehicle: $vehicleSummary
            User goal: $userGoal
            Attempt: $attempt of $maxAttempts
            Prior commands and ECU replies:
            $history

            Use Google Search grounding to pick the correct next ELM327 command for this vehicle.
            Standard reads: Mode 03 = "03", Mode 07 = "07", Mode 0A = "0A", Mode 04 clear = "04", RPM = "010C", supported PIDs = "0100".
            AT commands use spaces (e.g. "AT RV", "AT DP", "AT SP 0").

            Return ONLY valid JSON (no markdown):
            {
              "action": "execute" | "complete" | "need_connection",
              "command": "hex or AT string for next step when action is execute, else empty",
              "purpose": "short label",
              "reasoning": "why this command",
              "userMessage": "plain English summary for the user when completing or stopping",
              "afterExecute": "continue" | "complete"
            }

            If the goal is already satisfied from prior replies, use action "complete".
            If ECU replies show success for DTC read (43 xx ...) or clear (44), you may set afterExecute to "complete".
        """.trimIndent()
    }
}
