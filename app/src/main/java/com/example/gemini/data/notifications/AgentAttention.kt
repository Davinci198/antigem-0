package com.example.gemini.data.notifications

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Turns that finished while the app was in the background, kept until the user looks at them.
 *
 * The system notification is easy to dismiss unread, and a toast disappears in seconds. This list is
 * the in-app record: the chat shows it on top until it is cleared, which is what upstream's attention
 * feed does for its own agents.
 */
object AgentAttention {

    data class Item(val agent: String, val text: String, val at: Long = System.currentTimeMillis())

    private const val LIMIT = 20

    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items.asStateFlow()

    fun add(agent: String, text: String) {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(160)
        _items.value = (_items.value + Item(agent, clean)).takeLast(LIMIT)
    }

    fun clear() {
        _items.value = emptyList()
    }
}
