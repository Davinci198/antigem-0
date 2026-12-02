package com.example.gemini.data.agent.dsh

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks which input may take the page-owned path.
 *
 * The harness runs `/compact`, `/permission`, `/plan` and `/goal` from its own command table, reached
 * through `session/query`. The web API only exposes `session/prompt`, so a command line sent through the
 * page would be read to the model as prose - the user sees nothing happen and the model sees a slash.
 * These cases are the boundary that keeps that from shipping.
 */
class DshCommandLineTest {

    @Test
    fun `a leading slash is a command`() {
        assertTrue(isCommandLine("/compact"))
        assertTrue(isCommandLine("/permission auto"))
        assertTrue(isCommandLine("/plan on"))
    }

    @Test
    fun `leading whitespace does not turn a command into prose`() {
        assertTrue("a pasted line often carries a space", isCommandLine("   /goal"))
        assertTrue(isCommandLine("\n/compact"))
    }

    @Test
    fun `a slash later in the text is ordinary prose`() {
        assertFalse(isCommandLine("what does /compact do?"))
        assertFalse(isCommandLine("path/to/file"))
    }

    @Test
    fun `empty text is not a command`() {
        assertFalse(isCommandLine(""))
        assertFalse(isCommandLine("   "))
    }
}
