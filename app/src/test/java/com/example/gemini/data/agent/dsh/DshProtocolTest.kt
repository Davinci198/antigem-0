package com.example.gemini.data.agent.dsh

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the `dsh --profile sdk` wire contract: the three request frames we send
 * and how each streamed line is decoded. The frames here are the shapes the
 * guest emits (verified against dsh 0.2.0-rc.2), so a release that changes the
 * event vocabulary fails this test instead of failing silently in the UI.
 */
class DshProtocolTest {

    private val sessionId = "sess-1"
    private val parser = DshSdkParser(sessionId)

    @Test
    fun `initialize frame carries cwd, provider and model`() {
        val frame = DshProtocol.initializeFrame("/workspace/app", "deepseek-official", "deepseek-v4-flash")

        assertTrue(frame.contains("\"jsonrpc\":\"2.0\""))
        assertTrue(frame.contains("\"id\":1"))
        assertTrue(frame.contains("\"method\":\"initialize\""))
        assertTrue(frame.contains("\"cwd\":\"/workspace/app\""))
        assertTrue(frame.contains("\"provider\":\"deepseek-official\""))
        assertTrue(frame.contains("\"model\":\"deepseek-v4-flash\""))
    }

    @Test
    fun `prompt frame carries one text content block`() {
        val frame = DshProtocol.promptFrame(sessionId, "list the files")

        assertTrue(frame.contains("\"id\":2"))
        assertTrue(frame.contains("\"method\":\"session/prompt\""))
        assertTrue(frame.contains("\"sessionId\":\"$sessionId\""))
        assertTrue(frame.contains("\"type\":\"text\""))
        assertTrue(frame.contains("\"text\":\"list the files\""))
    }

    @Test
    fun `shutdown frame has no params`() {
        val frame = DshProtocol.shutdownFrame()

        assertTrue(frame.contains("\"method\":\"shutdown\""))
        assertFalse(frame.contains("params"))
    }

    @Test
    fun `answers are decoded by request id`() {
        assertEquals(DshEvent.Initialized, parser.parse("""{"jsonrpc":"2.0","id":1,"result":{}}"""))
        assertEquals(DshEvent.PromptAccepted, parser.parse("""{"jsonrpc":"2.0","id":2,"result":{}}"""))
        assertEquals(
            DshEvent.ShutdownAcknowledged,
            parser.parse("""{"jsonrpc":"2.0","id":3,"result":{}}"""),
        )
    }

    @Test
    fun `request error becomes a failure with its message`() {
        val event = parser.parse(
            """{"jsonrpc":"2.0","id":2,"error":{"code":-32000,"message":"model rejected the prompt"}}""",
        )

        assertEquals(DshEvent.Failed("model rejected the prompt"), event)
    }

    @Test
    fun `bare diagnostics fail the turn but warnings do not`() {
        assertEquals(DshEvent.Failed("AUTH_MISSING: no api key"), parser.parse("dsh: AUTH_MISSING: no api key"))
        assertEquals(DshEvent.Ignored, parser.parse("dsh: warning: sandbox degraded"))
        assertEquals(DshEvent.Ignored, parser.parse("unrelated stdout noise"))
    }

    @Test
    fun `text deltas stream and the completed message does not repeat them`() {
        val chunk = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"$sessionId",
               "event":{"type":"assistant/chunk","data":{"turn":0,"step":0,
               "chunk":{"type":"text-delta","index":0,"text":"Hello"}}}}}""",
        )
        assertEquals(DshEvent.Text("Hello"), chunk)

        // The completed message repeats the same text: it must not be delivered twice.
        val completed = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"$sessionId",
               "event":{"type":"assistant/message","data":{"turn":0,"step":0,
               "message":{"role":"assistant","content":[{"type":"text","text":"Hello"}]}}}}}""",
        )
        assertEquals(DshEvent.Ignored, completed)
    }

    @Test
    fun `compacted stream is replayed as one text delta`() {
        val event = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"$sessionId",
               "event":{"type":"assistant/message","data":{"turn":0,"step":0,
               "stream":[{"index":0,"type":"text-chunks","texts":["Hel","lo"]}],
               "message":{"role":"assistant","content":[{"type":"text","text":"Hello"}]}}}}}""",
        )

        assertEquals(DshEvent.Text("Hello"), event)
    }

    @Test
    fun `reasoning deltas are surfaced separately from text`() {
        val event = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"$sessionId",
               "event":{"type":"assistant/chunk","data":{"turn":0,"step":0,
               "chunk":{"type":"reasoning-delta","index":0,"text":"thinking"}}}}}""",
        )

        assertEquals(DshEvent.Reasoning("thinking"), event)
    }

    @Test
    fun `tool call and result are paired by call id`() {
        val started = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"$sessionId",
               "event":{"type":"tool/call","data":{"callId":"c1","name":"bash",
               "arguments":"{\"command\":\"ls -la\"}"}}}}""",
        )
        assertEquals(DshEvent.ToolStarted("c1", "Bash", "ls -la"), started)

        val completed = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"$sessionId",
               "event":{"type":"tool/result","data":{"callId":"c1",
               "message":{"toolCallId":"c1","content":[{"type":"tool-result",
               "content":[{"type":"text","text":"a.txt\nb.txt"}]}]}}}}}""",
        )
        assertEquals(DshEvent.ToolCompleted("c1", "Bash", "a.txt b.txt"), completed)
    }

    @Test
    fun `turn end decides completion, failure or cancellation`() {
        assertEquals(DshEvent.TurnCompleted, parseTurnEnd("""{"kind":"stop"}"""))
        assertEquals(
            DshEvent.Failed("hit the step budget"),
            parseTurnEnd("""{"kind":"error","error":{"message":"hit the step budget"}}"""),
        )
        assertEquals(
            DshEvent.Failed("DeepSeek Harness was blocked from completing the task"),
            parseTurnEnd("""{"kind":"blocked"}"""),
        )
        assertEquals(
            DshEvent.Failed("DeepSeek Harness cancelled the turn"),
            parseTurnEnd("""{"kind":"aborted"}"""),
        )
    }

    @Test
    fun `answers under different session labels are all delivered`() {
        // One process serves one turn, so every event on its stream belongs to that turn whatever
        // label the harness put on it. Filtering by id used to drop the assistant text of a session
        // the harness created under its own id, while the same answer was still written to disk.
        val adopted = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"other",
               "event":{"type":"assistant/chunk","data":{"turn":0,"step":0,
               "chunk":{"type":"text-delta","index":0,"text":"mine"}}}}}""",
        )
        assertEquals(DshEvent.Text("mine"), adopted)
        assertEquals("other", parser.sessionIdInUse)

        val next = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"third",
               "event":{"type":"assistant/chunk","data":{"turn":0,"step":0,
               "chunk":{"type":"text-delta","index":0,"text":"nope"}}}}}""",
        )
        assertEquals(DshEvent.Text("nope"), next)
        assertEquals("third", parser.sessionIdInUse)
    }

    @Test
    fun `session status reports running`() {
        assertEquals(
            DshEvent.Status(true),
            parser.parse(
                """{"jsonrpc":"2.0","method":"session.status","params":{"sessionId":"$sessionId","status":"running"}}""",
            ),
        )
        assertEquals(
            DshEvent.Status(false),
            parser.parse(
                """{"jsonrpc":"2.0","method":"session.status","params":{"sessionId":"$sessionId","status":"idle"}}""",
            ),
        )
    }

    @Test
    fun `turn end is delivered under the harness's own id too`() {
        // A resumed harness keeps its own session id, and a fresh one may label turn/end with yet
        // another id. Dropping either left the turn hanging after the answer had been written.
        val adopted = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"harness-own",
               "event":{"type":"turn/end","data":{"reason":null}}}}""",
        )
        assertEquals(DshEvent.TurnCompleted, adopted)
        assertEquals("harness-own", parser.sessionIdInUse)

        val next = parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"someone-else",
               "event":{"type":"turn/end","data":{"reason":null}}}}""",
        )
        assertEquals(DshEvent.TurnCompleted, next)
    }

    @Test
    fun `resume is answered whether a session is persisted or not`() {
        // The SDK runtime holds no session after `initialize`, and a prompt for a session that is
        // already on disk fails with 'session "…" already exists'. So the resume answer decides
        // whether the prompt creates the session or continues it.
        assertEquals(DshEvent.Resumed, DshSdkParser(sessionId).parse("""{"jsonrpc":"2.0","id":4,"result":{}}"""))
        assertEquals(
            DshEvent.ResumeMissed,
            DshSdkParser(sessionId).parse(
                """{"jsonrpc":"2.0","id":4,"error":{"code":-32603,"message":"unknown session"}}""",
            ),
        )
    }

    @Test
    fun `initialize result carries no session id`() {
        // Recorded from the runtime: the answer is serverInfo alone, so a client that waits for a
        // session id here never prompts.
        assertEquals(
            DshEvent.Initialized,
            parser.parse("""{"jsonrpc":"2.0","id":1,"result":{"serverInfo":{"name":"x","version":"0"}}}"""),
        )
    }

    @Test
    fun `resume frame names the session and its own id`() {
        val frame = DshProtocol.resumeFrame(sessionId)

        assertTrue(frame.contains("\"id\":4"))
        assertTrue(frame.contains("\"method\":\"session/resume\""))
        assertTrue(frame.contains("\"sessionId\":\"$sessionId\""))
    }

    @Test
    fun `a request from the harness is answered, not ignored`() {
        // Ignoring one blocks the turn until the timeout: the harness waits for an answer.
        val request = parser.parse(
            """{"jsonrpc":"2.0","id":"req-7","method":"approval/request","params":{"sessionId":"$sessionId"}}""",
        )
        assertEquals(
            DshEvent.ServerRequest(
                JsonPrimitive("req-7"),
                "approval/request",
                kotlinx.serialization.json.buildJsonObject { put("sessionId", sessionId) },
            ),
            request,
        )

        // The answer must carry the very id the harness sent, or it waits forever.
        val reply = DshProtocol.serverReply(
            JsonPrimitive("req-7"),
            kotlinx.serialization.json.buildJsonObject { put("outcome", "allowed-once") },
        )
        assertTrue(reply.contains("\"id\":\"req-7\""))
        assertTrue(reply.contains("allowed-once"))

        // A denial is a JSON-RPC error a peer cannot mistake for an approval, so a turn the user rejects fails instead of hanging.
        val denied = DshProtocol.serverDenied(JsonPrimitive("req-7"), "approval/request")
        assertTrue(denied.contains("-32001"))
        assertTrue(denied.contains("denied by user"))
        assertTrue(denied.contains("\"id\":\"req-7\""))
    }

    @Test
    fun `token accounting on an assistant message is handed to the caller`() {
        // The stats pill in the chat needs the step's usage; the harness sends it on assistant/message.
        parser.parse(
            """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"$sessionId",
               "event":{"type":"assistant/message","data":{"message":{"content":
               [{"type":"text","text":"done"}]},
               "usage":{"inputTokens":1200,"outputTokens":80,"cacheReadTokens":900}}}}}""",
        )
        val usage = parser.takeUsage()
        assertEquals(1200, usage?.inputTokens)
        assertEquals(80, usage?.outputTokens)
        assertEquals(900, usage?.cacheReadTokens)
        assertEquals(1280, usage?.total)
        // Taken once: a second call must not report the same step again.
        assertNull(parser.takeUsage())
    }

    @Test
    fun `query frame names the session and carries one text block`() {
        val frame = DshProtocol.queryFrame(sessionId, "/compact")

        assertTrue(frame.contains("\"id\":5"))
        assertTrue(frame.contains("\"method\":\"session/query\""))
        assertTrue(frame.contains("\"sessionId\":\"$sessionId\""))
        assertTrue(frame.contains("\"contentBlocks\":[{\"type\":\"text\",\"text\":\"/compact\"}]"))
    }

    @Test
    fun `a command receipt is an admission and settles on its completion`() {
        // The receipt says which path the harness took; the work arrives as events either way.
        val command = parser.parse(
            """{"jsonrpc":"2.0","id":5,"result":{"kind":"command","commandId":"cmd-1"}}""",
        )
        assertEquals(DshEvent.CommandAccepted, command)
        val prompt = parser.parse("""{"jsonrpc":"2.0","id":5,"result":{"kind":"prompt"}}""")
        assertEquals(DshEvent.PromptAccepted, prompt)

        // A command never opens a turn, so `turn/end` never comes: this notification is the end.
        val done = parser.parse(
            """{"jsonrpc":"2.0","method":"session.query.completed","params":{"sessionId":"$sessionId",
               "commandId":"cmd-1","finishReason":"completed","finalResponse":"Compacted"}}""",
        )
        assertEquals(DshEvent.CommandCompleted("completed", "Compacted"), done)
    }

    @Test
    fun `a failed command is reported with its own reason and text`() {
        val failed = parser.parse(
            """{"jsonrpc":"2.0","method":"session.query.completed","params":{"sessionId":"$sessionId",
               "commandId":"cmd-2","finishReason":"error","finalResponse":"no active plan"}}""",
        )
        assertEquals(DshEvent.CommandCompleted("error", "no active plan"), failed)
    }

    private fun parseTurnEnd(reason: String): DshEvent = parser.parse(
        """{"jsonrpc":"2.0","method":"session.event","params":{"sessionId":"$sessionId",
           "event":{"type":"turn/end","data":{"reason":$reason}}}}""",
    )
}
