package com.example.gemini.data.agent.dsh

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DshWebEventsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun openFrameIsWellFormed() {
        val frame = DshWebMux.openFrame("stream-1")
        val obj = json.parseToJsonElement(frame) as JsonObject
        assertEquals("open", obj["type"]?.jsonPrimitive?.contentOrNull)
        assertEquals("stream-1", obj["streamId"]?.jsonPrimitive?.contentOrNull)
        // The endpoint is the literal "$events" alias, not a placeholder.
        assertEquals("\$events", obj["endpoint"]?.jsonPrimitive?.contentOrNull)
        val payload = obj["payload"] as? JsonObject
        assertTrue("payload must be an object", payload != null)
        val args = payload!!["args"] as? JsonObject
        assertTrue("payload.args must be an object", args != null)
        assertEquals("payload.args must be empty", 0, args!!.size)
    }

    @Test
    fun readyFrameParses() {
        val message = """{"type":"item","streamId":"s","value":{"type":"ready","clientId":"c-1"}}"""
        val frame = DshWebMux.parse(message)
        assertTrue(frame is WebFrame.Ready)
        assertEquals("c-1", (frame as WebFrame.Ready).clientId)
    }

    @Test
    fun approvalWaterfallParses() {
        val message = """{"type":"item","streamId":"s","value":{"type":"waterfall","event":"approval/request","eventId":"e-1","agentId":"a-1","request":{"tool":"write","command":"ls"}}}"""
        val frame = DshWebMux.parse(message)
        assertTrue(frame is WebFrame.Approval)
        val approval = frame as WebFrame.Approval
        assertEquals("e-1", approval.eventId)
        assertEquals("a-1", approval.agentId)
        assertEquals("write", approval.params?.get("tool")?.jsonPrimitive?.contentOrNull)
        assertEquals("ls", approval.params?.get("command")?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun approvalWithoutAgentOrParamsParses() {
        val message = """{"type":"item","streamId":"s","value":{"type":"waterfall","event":"approval/request","eventId":"e-1"}}"""
        val frame = DshWebMux.parse(message)
        assertTrue(frame is WebFrame.Approval)
        val approval = frame as WebFrame.Approval
        assertEquals("e-1", approval.eventId)
        assertEquals(null, approval.agentId)
        assertEquals(null, approval.params)
    }

    @Test
    fun cancelFrameParses() {
        val message = """{"type":"item","streamId":"s","value":{"type":"cancel","eventId":"e-1"}}"""
        val frame = DshWebMux.parse(message)
        assertTrue(frame is WebFrame.Cancel)
        assertEquals("e-1", (frame as WebFrame.Cancel).eventId)
    }

    @Test
    fun unknownFrameFallsThrough() {
        // Non-JSON.
        assertTrue(DshWebMux.parse("garbage") is WebFrame.Unknown)
        // Not an "item" envelope (e.g. an inbound open).
        assertTrue(DshWebMux.parse("""{"type":"open","streamId":"s"}""") is WebFrame.Unknown)
        // An item with a value type we do not care about.
        assertTrue(DshWebMux.parse("""{"type":"item","streamId":"s","value":{"type":"other"}}""") is WebFrame.Unknown)
        // A waterfall for a different event.
        assertTrue(
            DshWebMux.parse(
                """{"type":"item","streamId":"s","value":{"type":"waterfall","event":"tool/run","eventId":"e-1"}}""",
            ) is WebFrame.Unknown,
        )
        // A ready frame missing clientId.
        assertTrue(DshWebMux.parse("""{"type":"item","streamId":"s","value":{"type":"ready"}}""") is WebFrame.Unknown)
    }

    @Test
    fun resultBodyAllowHasExactShape() {
        val body = DshWebMux.resultBody("c-1", "e-1", approved = true, rpcId = "rpc-1")
        val obj = json.parseToJsonElement(body) as JsonObject
        assertEquals("client-request", obj["type"]?.jsonPrimitive?.contentOrNull)
        assertEquals("rpc-1", obj["rpcId"]?.jsonPrimitive?.contentOrNull)
        assertEquals("\$events/result", obj["method"]?.jsonPrimitive?.contentOrNull)
        val args = (obj["payload"] as JsonObject)["args"] as JsonObject
        assertEquals("c-1", args["clientId"]?.jsonPrimitive?.contentOrNull)
        assertEquals("e-1", args["eventId"]?.jsonPrimitive?.contentOrNull)
        val outcome = args["outcome"] as JsonObject
        assertEquals("result", outcome["kind"]?.jsonPrimitive?.contentOrNull)
        assertEquals("allowed-once", outcome["value"]?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun resultBodyDenyUsesRejected() {
        val body = DshWebMux.resultBody("c-1", "e-1", approved = false, rpcId = "rpc-2")
        val args = ((json.parseToJsonElement(body) as JsonObject)["payload"] as JsonObject)["args"] as JsonObject
        val outcome = args["outcome"] as JsonObject
        assertEquals("result", outcome["kind"]?.jsonPrimitive?.contentOrNull)
        assertEquals("rejected", outcome["value"]?.jsonPrimitive?.contentOrNull)
    }
}
