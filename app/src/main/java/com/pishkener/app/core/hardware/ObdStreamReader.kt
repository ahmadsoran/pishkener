package com.pishkener.app.core.hardware

import kotlinx.coroutines.delay
import java.io.IOException
import java.io.InputStream

/**
 * Low-latency ELM327 response reader.
 * - Respects caller timeouts for live PID polling (no forced 12s floor).
 * - Extends deadline dynamically only when the adapter actually emits SEARCHING.
 * - Uses 2ms idle polling instead of 20ms sleep to cut latency per command.
 * - Detects EOF (read == -1) immediately so dropped links fail fast.
 */
object ObdStreamReader {

    private const val MAX_SEARCHING_EXTENSION_MS = 12_000L
    private const val DRAIN_BUFFER_SIZE = 512

    fun drainStaleInput(input: InputStream) {
        try {
            val avail = input.available()
            if (avail > 0) {
                val scratch = ByteArray(minOf(avail, DRAIN_BUFFER_SIZE))
                var remaining = avail
                while (remaining > 0) {
                    val read = input.read(scratch, 0, minOf(remaining, scratch.size))
                    if (read <= 0) break
                    remaining -= read
                }
            }
        } catch (_: Exception) {
            // Ignore non-fatal drain issues; next read/write surfaces real socket failure.
        }
    }

    suspend fun readUntilPrompt(
        input: InputStream,
        timeoutMs: Long,
        command: String
    ): String {
        val trimmed = command.trim().uppercase()
        val effectiveTimeout = when {
            trimmed == "ATZ" -> maxOf(timeoutMs, 3_500L)
            trimmed == "ATWS" -> maxOf(timeoutMs, 2_500L)
            trimmed.startsWith("ATSI") -> maxOf(timeoutMs, 8_000L)
            trimmed.startsWith("AT") -> maxOf(timeoutMs, 1_500L)
            trimmed == "03" || trimmed == "04" || trimmed == "07" || trimmed == "0A" ->
                maxOf(timeoutMs, 8_000L)
            trimmed.startsWith("09") || trimmed.startsWith("02") -> maxOf(timeoutMs, 6_000L)
            trimmed.startsWith("01") || trimmed.startsWith("22") -> maxOf(timeoutMs, 2_000L)
            else -> timeoutMs.coerceAtLeast(1_500L)
        }

        val sb = StringBuilder(64)
        val buffer = ByteArray(512)
        val startMs = System.currentTimeMillis()
        var deadlineMs = startMs + effectiveTimeout
        var searchingExtended = false
        var busInitExtended = false

        while (System.currentTimeMillis() < deadlineMs) {
            val avail = input.available()
            if (avail > 0) {
                val count = input.read(buffer, 0, minOf(avail, buffer.size))
                if (count == -1) {
                    throw IOException("OBD stream closed by adapter")
                }
                if (count > 0) {
                    val chunk = String(buffer, 0, count, Charsets.US_ASCII)
                    sb.append(chunk)
                    if (chunk.indexOf('>') >= 0) break
                    if (!searchingExtended && sb.contains("SEARCHING", ignoreCase = true)) {
                        searchingExtended = true
                        deadlineMs = maxOf(deadlineMs, System.currentTimeMillis() + MAX_SEARCHING_EXTENSION_MS)
                    }
                    if (!busInitExtended && sb.contains("BUS INIT", ignoreCase = true)) {
                        busInitExtended = true
                        deadlineMs = maxOf(deadlineMs, System.currentTimeMillis() + 8_000L)
                    }
                }
            } else {
                delay(2)
            }
        }

        return sb.toString().replace(">", "").replace("\r", "\n").trim()
    }
}
