package com.example.gemini.data.agent.dsh

import com.example.gemini.domain.model.ChatMessage
import com.example.gemini.domain.model.MessageRole

/**
 * Folds a DeepSeek Harness disk transcript into the messages the app already holds for a chat.
 *
 * Both surfaces write the same store: the chat writes what it streamed to disk via the harness, and
 * the web page writes its turns there too. The chat only ever read the disk once, when it opened a
 * conversation with no local messages at all, so anything the page did afterwards stayed invisible
 * even though it was in the same file.
 *
 * The merge is deliberately append-only and order-aware: every disk record is matched, in disk
 * order, against the first not-yet-consumed local message with the same role and an equal (or
 * contained) normalised text. Everything left unmatched is new and is appended at the end. Because
 * the match consumes local messages one at a time, a transcript that already covers everything in
 * memory yields an empty diff and the chat is left untouched.
 *
 * Matching uses containment in both directions, not just equality: the chat stores the user text
 * without the app's hidden context block, while the harness stores what it actually received, so an
 * exact compare would duplicate every prompt each time the app comes back to the foreground.
 */
object DshTranscriptMerge {

    /** Returns [current] unchanged when the disk holds nothing new; otherwise a new list. */
    fun merge(
        conversationId: String,
        current: List<ChatMessage>,
        disk: List<DshDiskSessions.DiskMessage>,
    ): List<ChatMessage> {
        if (disk.isEmpty()) return current
        val consumed = BooleanArray(current.size)
        var searchFrom = 0
        val additions = mutableListOf<ChatMessage>()
        val result = current.toMutableList()
        var changed = false
        for (record in disk) {
            val role = roleOf(record.role) ?: continue
            val text = record.text.trim()
            if (text.isEmpty()) continue
            val index = findMatch(current, consumed, role, normalise(text), searchFrom)
                ?: findMatch(current, consumed, role, normalise(text), 0)
            if (index != null) {
                consumed[index] = true
                if (index >= searchFrom) searchFrom = index + 1
                // The reply summary lives beside the text in the same record. A local copy that has none (the
                // chat saw the turn as text before this mapping existed, or the page answered it) gets it here,
                // so a chip the user can tap is not lost just because the message was already on screen.
                val usage = record.tokenUsageOrNull()
                if (usage != null && result[index].tokenUsage == null) {
                    result[index] = result[index].copy(tokenUsage = usage)
                    changed = true
                }
            } else {
                additions += ChatMessage(
                    conversationId = conversationId,
                    role = role,
                    content = text,
                    tokenUsage = record.tokenUsageOrNull(),
                )
            }
        }
        if (additions.isEmpty() && !changed) return current
        return result + additions
    }

    private fun findMatch(
        current: List<ChatMessage>,
        consumed: BooleanArray,
        role: MessageRole,
        normalised: String,
        from: Int,
    ): Int? {
        for (index in from until current.size) {
            if (consumed[index]) continue
            val message = current[index]
            if (message.role != role) continue
            val local = normalise(message.content)
            if (local.isEmpty()) continue
            if (local == normalised) return index
            // The hidden context block wraps one side of the pair; either being a substring of the other still means "same message".
            if (local.length >= 16 && normalised.contains(local)) return index
            if (normalised.length >= 16 && local.contains(normalised)) return index
        }
        return null
    }

    private fun roleOf(raw: String): MessageRole? = when (raw.trim().lowercase()) {
        "assistant" -> MessageRole.ASSISTANT
        "user", "human" -> MessageRole.USER
        else -> null
    }

    private fun normalise(text: String): String =
        text.replace(Regex("\\s+"), " ").trim()
}
