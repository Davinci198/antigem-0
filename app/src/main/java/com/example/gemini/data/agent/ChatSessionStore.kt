package com.example.gemini.data.agent

import com.example.gemini.domain.model.ChatAttachment
import com.example.gemini.domain.model.ChatMessage
import com.example.gemini.domain.model.Conversation
import com.example.gemini.domain.model.MessageRole
import com.example.gemini.domain.model.ToolCall
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * State of the chat on screen, shared between ChatViewModel and the agent backend that owns the active conversation.
 */
class ChatSessionStore {
    val conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val currentConversation = MutableStateFlow<Conversation?>(null)
    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val conversationError = MutableStateFlow<String?>(null)
    val userEmail = MutableStateFlow<String?>(null)
    val attachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    val terminatedToolDialog = MutableStateFlow<Pair<ToolCall, String>?>(null)

    init {
        currentStore = this
    }

    /**
     * Appends a user message written from outside the UI (the bridge's chat channel, `POST /chat`) to the
     * conversation on screen, in the same shape the composer writes, and returns it — or null when no conversation
     * is open. Nothing here starts a turn: the channel is transport, execution is phase 6 (the orchestrator runner).
     */
    fun appendUserMessage(content: String): ChatMessage? {
        val conversation = currentConversation.value ?: return null
        val message = ChatMessage(conversationId = conversation.id, role = MessageRole.USER, content = content)
        messages.update { it + message }
        val updated = conversation.copy(updatedAt = message.createdAt)
        currentConversation.value = updated
        conversations.update { list -> list.map { if (it.id == updated.id) updated else it } }
        return message
    }

    companion object {
        @Volatile
        private var currentStore: ChatSessionStore? = null

        /** The store the chat screen is attached to; the bridge's chat channel reads and appends here. */
        fun current(): ChatSessionStore? = currentStore
    }
}
