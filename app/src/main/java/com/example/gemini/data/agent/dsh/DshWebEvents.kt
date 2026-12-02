package com.example.gemini.data.agent.dsh

import android.util.Log
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Bridge for approvals owned by the harness page (`dsh web`).
 *
 * A turn submitted to the page runs in the page's process, which owns the session. When that turn hits
 * an `approval/request`, the event arrives over the page's Remote API mux socket instead of the chat's
 * SDK session (which was closed so the page could take the turn). This file understands that socket:
 * [DshWebMux] is the pure, unit-testable framing and [DshWebEventSubscriber] owns an OkHttp WebSocket
 * that pushes approval events into the app's approval panel and posts the user's answer back.
 *
 * The mux messages are JSON envelopes; the values that matter here are:
 *  - `{"type":"item",...,"value":{"type":"ready","clientId":"..."}}` — connection is live
 *  - `{"type":"item",...,"value":{"type":"waterfall","event":"approval/request","eventId":"...",
 *     "agentId":"...","request":{...}}}` — a new approval to show
 *  - `{"type":"item",...,"value":{"type":"cancel","eventId":"..."}}` — a stale approval dismissed
 * Answers go to `http://<authority>/api/$events/result` with the same browser cookie.
 */

/** The mux endpoint alias. It is a literal name, not a placeholder to fill in. */
internal const val EVENTS_ENDPOINT = "\$events"

/** One decoded frame from the page's mux socket. [Unknown] is every other message. */
internal sealed interface WebFrame {
    data class Ready(val clientId: String) : WebFrame
    data class Approval(val eventId: String, val agentId: String?, val params: JsonObject?) : WebFrame
    data class Cancel(val eventId: String) : WebFrame
    data object Unknown : WebFrame
}

/** Pure framing for the page's mux socket: open the stream, parse frames, build answers. */
internal object DshWebMux {
    private val json = Json { ignoreUnknownKeys = true }

    /** The text frame that opens a stream; [streamId] is a fresh UUID the caller owns. */
    internal fun openFrame(streamId: String): String =
        json.encodeToString(
            buildJsonObject {
                put("type", "open")
                put("streamId", streamId)
                put("endpoint", EVENTS_ENDPOINT)
                put("payload", buildJsonObject { put("args", buildJsonObject { }) })
            },
        )

    /** Decodes one inbound mux message into a [WebFrame]; anything unrecognized is [WebFrame.Unknown]. */
    internal fun parse(message: String): WebFrame {
        val root = runCatching { json.parseToJsonElement(message) as? JsonObject }.getOrNull()
            ?: return WebFrame.Unknown
        if (root["type"]?.jsonPrimitive?.contentOrNull != "item") return WebFrame.Unknown
        val value = root["value"] as? JsonObject ?: return WebFrame.Unknown
        return when (value["type"]?.jsonPrimitive?.contentOrNull) {
            "ready" -> {
                val clientId = value["clientId"]?.jsonPrimitive?.contentOrNull
                if (clientId == null) WebFrame.Unknown else WebFrame.Ready(clientId)
            }
            "waterfall" -> {
                if (value["event"]?.jsonPrimitive?.contentOrNull != "approval/request") return WebFrame.Unknown
                val eventId = value["eventId"]?.jsonPrimitive?.contentOrNull ?: return WebFrame.Unknown
                val agentId = value["agentId"]?.jsonPrimitive?.contentOrNull
                val params = value["request"] as? JsonObject
                WebFrame.Approval(eventId, agentId, params)
            }
            "cancel" -> {
                val eventId = value["eventId"]?.jsonPrimitive?.contentOrNull
                if (eventId == null) WebFrame.Unknown else WebFrame.Cancel(eventId)
            }
            else -> WebFrame.Unknown
        }
    }

    /**
     * The POST body that answers an approval. [approved] selects the outcome value: `allowed-once`
     * for allow, `rejected` for deny. The account string is not part of this protocol.
     */
    internal fun resultBody(clientId: String, eventId: String, approved: Boolean, rpcId: String): String {
        val outcome = if (approved) "allowed-once" else "rejected"
        return json.encodeToString(
            buildJsonObject {
                put("type", "client-request")
                put("rpcId", rpcId)
                put("method", "$EVENTS_ENDPOINT/result")
                put(
                    "payload",
                    buildJsonObject {
                        put(
                            "args",
                            buildJsonObject {
                                put("clientId", clientId)
                                put("eventId", eventId)
                                put("outcome", buildJsonObject { put("kind", "result"); put("value", outcome) })
                            },
                        )
                    },
                )
            },
        )
    }
}

/**
 * An OkHttp WebSocket to the page's mux endpoint that fans approval events out to [callbacks] and
 * posts the user's answer back with the same browser cookie that authenticates the page.
 */
internal class DshWebEventSubscriber(
    private val callbacks: Callbacks,
) {
    interface Callbacks {
        fun onApproval(eventId: String, agentId: String?, params: JsonObject?)
        fun onCancel(eventId: String)
    }

    private companion object {
        const val TAG = "DshWebEventSubscriber"
        const val READY_TIMEOUT_MS = 12_000L
        const val BASE_BACKOFF_MS = 500L
        const val MAX_BACKOFF_MS = 8_000L
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val reconnectExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "dsh-web-mux-reconnect").apply { isDaemon = true }
    }

    @Volatile private var closed = false
    @Volatile private var started = false
    @Volatile private var authority: String? = null
    @Volatile private var cookie: String? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var clientId: String? = null
    @Volatile private var backoffMs = BASE_BACKOFF_MS
    @Volatile private var reconnectPending = false

    private val readyLatch = CountDownLatch(1)
    @Volatile private var readyOk = false

    /** The clientId from the `ready` frame, needed to address answers back to this connection. */
    val currentClientId: String? get() = clientId

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            // The harness forwards nothing until a stream is opened; without this frame every turn
            // waited out the ready timeout and fell back, which is why the fallback hid the bug.
            val streamId = UUID.randomUUID().toString()
            val sent = webSocket.send(DshWebMux.openFrame(streamId))
            Log.i(TAG, "web mux socket opened, open frame sent=$sent")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            handleMessage(text)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            Log.i(TAG, "web mux socket closed ($code)")
            clientId = null // the next connection gets its own id; an old one would answer the wrong stream
            scheduleReconnect()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.w(TAG, "web mux failure: ${t.message}")
            clientId = null
            scheduleReconnect()
        }
    }

    private fun handleMessage(text: String) {
        when (val frame = DshWebMux.parse(text)) {
            is WebFrame.Ready -> {
                clientId = frame.clientId
                readyOk = true
                readyLatch.countDown()
            }
            is WebFrame.Approval -> callbacks.onApproval(frame.eventId, frame.agentId, frame.params)
            is WebFrame.Cancel -> callbacks.onCancel(frame.eventId)
            WebFrame.Unknown -> Log.w(TAG, "unparsed mux frame")
        }
    }

    /**
     * Opens the socket and blocks until the `ready` frame arrives (or [READY_TIMEOUT_MS] elapses).
     * Returns true only when ready; false otherwise, leaving the caller free to fall back to the page
     * answering its own approvals.
     */
    suspend fun start(authority: String, cookie: String): Boolean {
        if (closed) return false
        if (started) return true
        this.authority = authority
        this.cookie = cookie
        val ok = withContext(Dispatchers.IO) {
            val ws = openSocket(authority, cookie)
            socket = ws
            readyLatch.await(READY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            readyOk
        }
        started = ok
        if (ok) backoffMs = BASE_BACKOFF_MS
        return ok
    }

    /**
     * Posts the answer. [reason] is not part of the protocol: it is only logged; a deny always sends
     * `rejected`. First answer wins and a later one is a no-op, so a non-2xx answer is treated as
     * success (the page's `cancel` will dismiss the panel).
     */
    fun answer(clientId: String, eventId: String, approved: Boolean, reason: String?) {
        if (!approved) {
            Log.i(TAG, "denying approval $eventId${reason?.let { " · $it" } ?: ""}")
        }
        val a = authority ?: run { Log.w(TAG, "no authority to answer approval $eventId"); return }
        val c = cookie ?: run { Log.w(TAG, "no cookie to answer approval $eventId"); return }
        val streamClient = clientId ?: run {
            Log.w(TAG, "no clientId for approval $eventId; the page keeps its panel")
            return
        }
        val rpcId = UUID.randomUUID().toString()
        val body = DshWebMux.resultBody(streamClient, eventId, approved, rpcId)
        val request = Request.Builder()
            .url("http://$a/api/$EVENTS_ENDPOINT/result")
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("Cookie", c)
            .build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.w(TAG, "web approval answer POST failed: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { Log.i(TAG, "web approval answer POST HTTP ${it.code}") }
            }
        })
    }

    /** Tears the socket down. Safe to call more than once; idempotent. */
    fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
        }
        runCatching { socket?.close(1000, "closing") }
        readyLatch.countDown()
        reconnectExecutor.shutdownNow()
        client.dispatcher.executorService.shutdown()
    }

    private fun openSocket(authority: String, cookie: String): WebSocket {
        val request = Request.Builder()
            .url("ws://$authority/api/remote.mux")
            .header("Cookie", cookie)
            .build()
        return client.newWebSocket(request, listener)
    }

    /** While open, re-establish a dropped socket with bounded backoff. */
    private fun scheduleReconnect() {
        if (closed || !started) return
        synchronized(this) {
            if (reconnectPending) return
            reconnectPending = true
        }
        val delayMs = backoffMs
        backoffMs = minOf(backoffMs * 2, MAX_BACKOFF_MS)
        reconnectExecutor.execute {
            try {
                Thread.sleep(delayMs)
            } catch (interrupted: InterruptedException) {
                return@execute
            }
            synchronized(this) { reconnectPending = false }
            if (closed || !started) return@execute
            val a = authority ?: return@execute
            val c = cookie ?: return@execute
            socket = openSocket(a, c)
        }
    }
}
