package com.pishkener.app

import com.pishkener.app.core.model.MessageRole
import com.pishkener.app.domain.ai.ChatMessage
import com.pishkener.app.domain.ai.MechanicChatAssistant
import com.pishkener.app.translation.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MechanicChatAssistantTest {

    @Test
    fun testBuildSanitizedContextAnchorsInitialStepsAndPreservesStrictAlternation() {
        val assistant = MechanicChatAssistant()

        val history = mutableListOf<ChatMessage>()
        // Initial exchange (Turns 1 & 2)
        history.add(ChatMessage(MessageRole.USER, "My sedan has high idle and hesitates."))
        history.add(ChatMessage(MessageRole.ASSISTANT, "Step 1: Clean throttle body and IAC motor. Step 2: Check for vacuum leaks around intake manifold."))

        // 20 subsequent conversational turns
        for (i in 3..22) {
            val role = if (i % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT
            history.add(ChatMessage(role, "Message $i regarding fuel trims and sensor checks"))
        }

        // Final user query
        history.add(ChatMessage(MessageRole.USER, "What was the first step you mentioned?"))

        assistant.restoreHistory(history)

        val sanitized = assistant.buildSanitizedContext(maxTurns = 12)

        // Must start with USER and end with USER
        assertEquals(MessageRole.USER, sanitized.first().role)
        assertEquals(MessageRole.USER, sanitized.last().role)
        assertEquals("What was the first step you mentioned?", sanitized.last().text)

        // Turn 1 and Turn 2 must be anchored at the beginning
        assertEquals("My sedan has high idle and hesitates.", sanitized[0].text)
        assertTrue(sanitized[1].text.contains("Step 1: Clean throttle body"))

        // Strict role alternation throughout the sanitized payload
        for (idx in 0 until sanitized.size - 1) {
            val currentRole = sanitized[idx].role
            val nextRole = sanitized[idx + 1].role
            assertTrue(
                "Adjacent turns at index $idx and ${idx + 1} must alternate roles ($currentRole vs $nextRole)",
                currentRole != nextRole
            )
        }
    }

    @Test
    fun testConsecutiveSameRoleMessagesAreMergedCleanly() {
        val assistant = MechanicChatAssistant()

        val history = listOf(
            ChatMessage(MessageRole.USER, "First thought"),
            ChatMessage(MessageRole.USER, "Second thought after a second"),
            ChatMessage(MessageRole.ASSISTANT, "Understood. Checking specs now."),
            ChatMessage(MessageRole.USER, "Wait, one more detail: cold engine only")
        )

        assistant.restoreHistory(history)
        val sanitized = assistant.buildSanitizedContext()

        // Should have 3 alternating turns: USER (merged), ASSISTANT, USER
        assertEquals(3, sanitized.size)
        assertEquals(MessageRole.USER, sanitized[0].role)
        assertTrue(sanitized[0].text.contains("First thought\n\nSecond thought after a second"))
        assertEquals(MessageRole.ASSISTANT, sanitized[1].role)
        assertEquals(MessageRole.USER, sanitized[2].role)
    }

    @Test
    fun testErrorMessagesAreExcludedFromPromptContext() {
        val assistant = MechanicChatAssistant()

        val history = listOf(
            ChatMessage(MessageRole.USER, "Check code P0300"),
            ChatMessage(MessageRole.ASSISTANT, "⚠️ 429 Rate limit exceeded", isError = true),
            ChatMessage(MessageRole.USER, "Retrying: what could cause P0300 random misfires?")
        )

        assistant.restoreHistory(history)
        val sanitized = assistant.buildSanitizedContext()

        // Error message is filtered, and consecutive USER turns are merged so alternation remains valid
        assertEquals(1, sanitized.size)
        assertEquals(MessageRole.USER, sanitized[0].role)
        assertTrue(sanitized[0].text.contains("Check code P0300\n\nRetrying: what could cause P0300 random misfires?"))
    }

    @Test
    fun testSystemInstructionEnforcesSelectedLanguage() {
        val kurdish = AppLanguage(code = "ckb", title = "کوردی (سۆرانی)", path = "CKB.json", direction = "rtl")
        val assistant = MechanicChatAssistant(languageProvider = { kurdish })

        val sysPrompt = assistant.buildSystemInstruction(
            linkState = "Offline",
            liveSensors = emptyMap(),
            dtcs = emptyList(),
            selectedLogs = emptyList()
        )

        assertTrue(sysPrompt.contains("کوردی (سۆرانی)"))
        assertTrue(sysPrompt.contains("ckb"))
        assertTrue(sysPrompt.contains("even if the user writes their prompt in a different language"))
    }
}

