package com.example.gemini.data.agent.dsh

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the approval path end to end, as far as it can be locked without a device.
 *
 * A harness approval has three steps on the app side: read what the request names, show it in the
 * approval panel, and answer with a frame the harness accepts. The middle step is a Composable, so
 * what is tested here is the data that feeds it and the frames that answer it - the two halves whose
 * breakage is silent (a panel with a blank title, or an answer the harness never sees).
 *
 * The payload shapes come from `approval/request` events observed against dsh 0.2.2-rc.5 and
 * unchanged in the 0.3.0-rc.2 SDK server (`sessionId`, `toolName`, optional `callId`/`reason`). The
 * harness does not document them, which is exactly why a release that renames a field should fail
 * here rather than fail as an empty panel.
 */
class DshApprovalTest {

    @Test
    fun `a bash approval names the command and is treated as a command`() {
        val params = buildJsonObject {
            put("tool", "bash")
            put("command", "rm -rf build/")
            put("reason", "clearing the build directory")
        }

        val scraped = scrapeApproval(params)

        assertEquals("bash", scraped.name)
        assertTrue("a request carrying a command must be shown as a command", scraped.isCommand)
        assertTrue(scraped.detail.startsWith("rm -rf build/"))
        assertTrue("the reason is shown under the command", scraped.detail.contains("Reason: clearing the build directory"))
    }

    @Test
    fun `a file approval names the tool and the path`() {
        val params = buildJsonObject {
            put("toolName", "edit")
            put("path", "/workspace/app/Main.kt")
        }

        val scraped = scrapeApproval(params)

        assertEquals("edit", scraped.name)
        assertFalse("no command means no terminal treatment", scraped.isCommand)
        assertEquals("/workspace/app/Main.kt", scraped.detail)
    }

    @Test
    fun `the alternate field names the harness has used are read too`() {
        val params = buildJsonObject {
            put("verb", "fetch")
            put("url", "https://example.invalid/api")
        }

        val scraped = scrapeApproval(params)

        assertEquals("fetch", scraped.name)
        assertEquals("https://example.invalid/api", scraped.detail)
        assertFalse(scraped.isCommand)
    }

    @Test
    fun `an empty request still produces a usable label instead of an empty panel`() {
        val scraped = scrapeApproval(null)

        assertEquals("harness", scraped.name)
        assertTrue(scraped.detail.isNotBlank())
        assertFalse(scraped.isCommand)
    }

    @Test
    fun `allowing answers the same request id with allowed-once`() {
        val id = JsonPrimitive(42)

        val frame = DshProtocol.serverApproved(id)

        assertTrue(frame.contains("\"id\":42"))
        assertTrue(frame.contains("\"outcome\":\"allowed-once\""))
        assertFalse("an allow is a result, not an error", frame.contains("\"error\""))
    }

    @Test
    fun `denying answers with a JSON-RPC error that carries the reason`() {
        val id = JsonPrimitive(7)

        val frame = DshProtocol.serverDenied(id, "approval/request", "not on this branch")

        assertTrue(frame.contains("\"id\":7"))
        assertTrue(frame.contains("\"code\":-32001"))
        assertTrue(frame.contains("denied by user: approval/request"))
        assertTrue("the user's reason must reach the harness", frame.contains("not on this branch"))
    }

    @Test
    fun `denying without a reason still stops the harness waiting`() {
        val frame = DshProtocol.serverDenied(JsonPrimitive("req-9"), "approval/request")

        assertTrue(frame.contains("\"id\":\"req-9\""))
        assertTrue(frame.contains("denied by user: approval/request"))
        assertFalse("no invented reason is appended", frame.contains("()"))
    }
}
