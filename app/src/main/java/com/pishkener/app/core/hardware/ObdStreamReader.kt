package com.pishkener.app.core.hardware

import kotlinx.coroutines.delay
import java.io.InputStream

/** Reads ELM327 responses until prompt or timeout (handles SEARCHING… on slow ISO/KWP init). */
object ObdStreamReader {

    suspend fun readUntilPrompt(
        input: InputStream,
        timeoutMs: Long,
        command: String
    ): String {
        val trimmed = command.trim().uppercase()
        val baseTimeout = when {
            trimmed == "ATZ" -> maxOf(timeoutMs, 3500L)
            trimmed.startsWith("01") || trimmed.startsWith("03") || trimmed.startsWith("04") ||
                trimmed.startsWith("07") || trimmed.startsWith("09") || trimmed.startsWith("22") ->
                maxOf(timeoutMs, 12_000L)
            trimmed.startsWith("AT") -> maxOf(timeoutMs, 2000L)
            else -> timeoutMs
        }

        val sb = StringBuilder()
        val buffer = ByteArray(512)
        val startMs = System.currentTimeMillis()
        var deadlineMs = startMs + baseTimeout

        while (System.currentTimeMillis() < deadlineMs) {
            if (input.available() > 0) {
                val count = input.read(buffer)
                if (count > 0) {
                    sb.append(String(buffer, 0, count, Charsets.US_ASCII))
                    if (sb.contains(">")) break
                    if (sb.toString().contains("SEARCHING", ignoreCase = true)) {
                        deadlineMs = maxOf(deadlineMs, System.currentTimeMillis() + 10_000L)
                    }
                }
            } else {
                delay(20)
            }
        }

        return sb.toString().replace(">", "").replace("\r", "\n").trim()
    }
}
