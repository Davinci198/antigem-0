package com.example.gemini.ui.chat

import com.example.gemini.domain.model.ChatMessage
import com.example.gemini.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Locks the bound on [ChatFeedCache]: it used to be an unbounded ConcurrentHashMap, so a long
 * chat (and every streaming chunk, which mints a new key per content hash) grew it for the whole
 * life of the process — one of the slow-creep / RAM-creep paths behind the 2.5 GB reports.
 */
class ChatFeedCacheTest {

    @Before
    fun clear() {
        ChatFeedCache.clear()
    }

    private fun userMessage(id: String, content: String) = ChatMessage(
        id = id,
        conversationId = "conv-1",
        role = MessageRole.USER,
        content = content
    )

    @Test
    fun `repeated parse of the same message is a cache hit`() {
        val msg = userMessage("m-1", "hello world")
        val first = ChatFeedCache.getOrParse(msg)
        val second = ChatFeedCache.getOrParse(msg)

        assertSame(first, second)
        assertEquals(1, ChatFeedCache.cache.size)
    }

    @Test
    fun `cache stays bounded and keeps the most recent messages`() {
        val total = MAX_CACHED_FEEDS + 50
        var last: List<ChatFeedItem>? = null
        for (i in 0 until total) {
            last = ChatFeedCache.getOrParse(userMessage("m-$i", "message number $i"))
        }

        assertTrue(
            "cache grew past its bound: ${ChatFeedCache.cache.size} > $MAX_CACHED_FEEDS",
            ChatFeedCache.cache.size <= MAX_CACHED_FEEDS
        )
        // The newest message survives eviction; the oldest does not.
        assertSame(last, ChatFeedCache.getOrParse(userMessage("m-${total - 1}", "message number ${total - 1}")))
        assertTrue(ChatFeedCache.cache.size <= MAX_CACHED_FEEDS)
    }

    @Test
    fun `clear empties the cache`() {
        ChatFeedCache.getOrParse(userMessage("m-1", "hello"))
        assertEquals(1, ChatFeedCache.cache.size)

        ChatFeedCache.clear()
        assertEquals(0, ChatFeedCache.cache.size)
    }
}
