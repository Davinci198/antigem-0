package com.example.gemini.data.agent.dsh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One reader run answers both the transcript window and its total.
 *
 * The merge used to ask for `--count` and then `--transcript`: two proot+node boots for one file read. On
 * 2026-12-08 a busy session store turned that into ~50 node VMs on the phone at six spawns a second, so
 * the single answer is what keeps a watcher hit down to one boot. This pins its shape.
 */
class DshDiskSessionsTest {

    @Test
    fun `a page carries the total and the messages of one run`() {
        val page = DshDiskSessions.parsePage(
            """{"total":42,"messages":[{"role":"user","text":"salut"},{"role":"assistant","text":"buna"}]}""",
        )

        assertEquals(42, page.total)
        assertEquals(2, page.messages.size)
        assertEquals("user", page.messages[0].role)
        assertEquals("salut", page.messages[0].text)
        assertEquals("assistant", page.messages[1].role)
    }

    @Test
    fun `blank messages are dropped so the chat never shows an empty bubble`() {
        val page = DshDiskSessions.parsePage(
            """{"total":3,"messages":[{"role":"user","text":"  "},{"role":"assistant","text":"ok"}]}""",
        )

        assertEquals(3, page.total)
        assertEquals(1, page.messages.size)
        assertEquals("ok", page.messages[0].text)
    }

    @Test
    fun `a throttled reader answers an empty list, which is not a page`() {
        val page = DshDiskSessions.parsePage("[]")

        assertEquals(0, page.total)
        assertTrue(page.messages.isEmpty())
    }

    @Test
    fun `a broken answer does not throw`() {
        val page = DshDiskSessions.parsePage("<html>502</html>")

        assertEquals(0, page.total)
        assertTrue(page.messages.isEmpty())
    }
}
