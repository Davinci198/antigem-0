package com.example.gemini.data.agent.dsh

import com.example.gemini.domain.model.ChatMessage
import com.example.gemini.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The disk transcript is the shared truth between the chat and the web page. These tests pin down the
 * merge contract: nothing the app already shows is duplicated, and genuinely new page-side turns land
 * at the end of the list.
 */
class DshTranscriptMergeTest {

    private val conversationId = "conv-1"

    private fun message(role: MessageRole, text: String) =
        ChatMessage(conversationId = conversationId, role = role, content = text)

    private fun disk(vararg pairs: Pair<String, String>): List<DshDiskSessions.DiskMessage> =
        pairs.map { (role, text) -> DshDiskSessions.DiskMessage(role, text) }

    @Test
    fun `an empty transcript changes nothing`() {
        val current = listOf(message(MessageRole.USER, "hello"))
        assertSame(current, DshTranscriptMerge.merge(conversationId, current, emptyList()))
    }

    @Test
    fun `the chat's own turns are not duplicated from disk`() {
        val current = listOf(
            message(MessageRole.USER, "Summarise the repo"),
            message(MessageRole.ASSISTANT, "The repo does X, Y and Z."),
        )
        val merged = DshTranscriptMerge.merge(
            conversationId,
            current,
            disk("user" to "Summarise the repo", "assistant" to "The repo does X, Y and Z."),
        )
        assertSame(current, merged)
    }

    @Test
    fun `whitespace differences do not duplicate a turn`() {
        val current = listOf(
            message(MessageRole.USER, "  what   is\n this  "),
            message(MessageRole.ASSISTANT, "one\n\ntwo"),
        )
        val merged = DshTranscriptMerge.merge(
            conversationId,
            current,
            disk("user" to "what is this", "assistant" to "one two"),
        )
        assertSame(current, merged)
    }

    @Test
    fun `a hidden context wrapper still counts as the same user message`() {
        // The chat stores the raw user text; the harness logs what it actually received, hidden block included.
        val current = listOf(message(MessageRole.USER, "what does this repo do"))
        val merged = DshTranscriptMerge.merge(
            conversationId,
            current,
            disk("user" to "<antigem-expansion>\n lots of hidden context \n</antigem-expansion>\nwhat does this repo do"),
        )
        assertSame(current, merged)
    }

    @Test
    fun `page-side turns after the last local message are appended in order`() {
        val current = listOf(
            message(MessageRole.USER, "hi"),
            message(MessageRole.ASSISTANT, "hello"),
        )
        val merged = DshTranscriptMerge.merge(
            conversationId,
            current,
            disk(
                "user" to "hi",
                "assistant" to "hello",
                "user" to "continue",
                "assistant" to "continued from the page",
            ),
        )
        assertEquals(4, merged.size)
        assertEquals(listOf("hi", "hello", "continue", "continued from the page"), merged.map { it.content })
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT, MessageRole.USER, MessageRole.ASSISTANT), merged.map { it.role })
        assertEquals(conversationId, merged.last().conversationId)
    }

    @Test
    fun `identical short replies in two turns both survive`() {
        val current = listOf(message(MessageRole.ASSISTANT, "ok"))
        val merged = DshTranscriptMerge.merge(
            conversationId,
            current,
            disk("assistant" to "ok", "assistant" to "ok"),
        )
        // One disk record consumes the local message; the other is a genuinely new turn from the page.
        assertEquals(2, merged.size)
    }

    @Test
    fun `unknown roles are ignored rather than imported as garbage`() {
        val current = emptyList<ChatMessage>()
        val merged = DshTranscriptMerge.merge(
            conversationId,
            current,
            disk("system" to "boot message", "user" to "real question"),
        )
        assertEquals(listOf("real question"), merged.map { it.content })
    }
}
