package com.example.gemini.data.agent.dsh

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The DeepSeek Harness SDK wire contract, spoken by `dsh --profile sdk`.
 *
 * One JSON object per line on stdin and stdout. The host sends three requests
 * and the guest answers each by `id`, then streams work as `session.event`
 * notifications for the requested session:
 *
 * ```
 * -> {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"cwd":..,"provider":..,"model":..}}
 * <- {"jsonrpc":"2.0","id":1,"result":{"serverInfo":{..}}}   // no session id: the runtime holds none
 * -> {"jsonrpc":"2.0","id":4,"method":"session/resume","params":{"sessionId":..}}
 * <- {"jsonrpc":"2.0","id":4,"result":{}}                    // or an error when nothing is persisted yet
 * -> {"jsonrpc":"2.0","id":2,"method":"session/prompt","params":{"sessionId":..,"contentBlocks":[..]}}
 * <- {"jsonrpc":"2.0","method":"session.event","params":{"sessionId":..,"event":{"type":..,"data":{..}}}}
 * -> {"jsonrpc":"2.0","id":3,"method":"shutdown"}
 * ```
 *
 * Failures arrive either as an `error` object on a request id or as a bare
 * `dsh: <CODE>: <message>` diagnostic line; `dsh: warning: ...` is informational
 * and never ends a turn. The turn itself ends with `turn/end`.
 *
 * This file is deliberately free of Android and org.json types so the contract
 * is unit-testable on the JVM.
 */
/**
 * True when the text is the harness's own command syntax: a `/` as the very first character.
 *
 * The harness recognises the commands it registers natively (`compact`, `permission`, `plan`, `goal`)
 * and treats every other `/`-line as an ordinary prompt. The web API exposes `session/prompt` only -
 * there is no `session/query` - so a command line must never be sent through the page: it would reach
 * the model as prose while the user watched nothing happen.
 */
internal fun isCommandLine(text: String): Boolean = text.trimStart().startsWith("/")

/** What an `approval/request` names: the tool, the detail to show, and whether it runs a command. */
internal data class ScrapedApproval(val name: String, val detail: String, val isCommand: Boolean)

/**
 * Reads an `approval/request` payload into what the approval panel shows.
 *
 * The harness's payload is not fixed: the same request may name the tool as `tool`, `toolName`, `name`,
 * `method` or `verb`, and the detail may be a command, a path, a URL or a free-form input. This is a
 * pure function so the shapes can be tested without a device, a harness or a session.
 */
internal fun scrapeApproval(params: JsonObject?): ScrapedApproval {
    if (params == null) return ScrapedApproval("harness", "The harness asked to run a tool.", false)
    fun str(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key -> params[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } }
    val name = str("tool", "toolName", "name", "method", "verb") ?: "tool"
    val command = str("command", "cmd")
    val body = listOfNotNull(
        command,
        str("path", "file", "filePath", "url", "target", "cwd"),
        str("detail", "input", "arguments", "commandPreview"),
        str("reason", "description", "why", "message")?.let { "Reason: $it" },
    ).joinToString("\n").ifBlank {
        runCatching { params.toString() }.getOrDefault("").take(800)
    }
    return ScrapedApproval(name, body, command != null)
}

object DshProtocol {

    const val INITIALIZE_ID = 1
    const val PROMPT_ID = 2
    const val SHUTDOWN_ID = 3

    /**
     * Not part of the SDK's numbering: the client picks it. `session/prompt` for an id that is
     * already on disk fails with 'session "…" already exists', so an existing session has to be
     * loaded by `session/resume` first. That call answers `{}` on success and an error when nothing
     * is persisted, which is exactly the first-turn case.
     */
    const val RESUME_ID = 4

    /**
     * Not part of the SDK's numbering either. `session/prompt` wraps its text in a user message and
     * never looks at it, so `/compact` or `/permission` sent that way would reach the model as prose.
     * `session/query` reads the text first and runs a command the harness recognises; for anything
     * else it falls through to the very same prompt path, which is why every turn can use it.
     */
    const val QUERY_ID = 5

    fun initializeFrame(cwd: String, provider: String, model: String, id: Int = INITIALIZE_ID): String =
        frame(id, "initialize", buildJsonObject {
            put("cwd", cwd)
            put("provider", provider)
            put("model", model)
        })

    fun promptFrame(
        sessionId: String,
        text: String,
        images: List<DshAttachments.Stored> = emptyList(),
        id: Int = PROMPT_ID,
    ): String =
        frame(id, "session/prompt", buildJsonObject {
            put("sessionId", sessionId)
            put("contentBlocks", buildJsonArray {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", text)
                })
                images.forEach { image ->
                    add(buildJsonObject {
                        put("type", "image")
                        put("attachment", buildJsonObject {
                            put("attachmentId", image.id)
                            put("mediaType", image.mediaType)
                            put("bytes", image.bytes)
                            put("width", image.width)
                            put("height", image.height)
                            put("name", image.name)
                        })
                    })
                }
            })
        })

    /**
     * Dispatches [text] the way the harness's own desktop input does: a `/`-line naming a registered
     * command runs it, anything else becomes an ordinary prompt. The reply is a receipt either way
     * (`kind: "command"` or `kind: "prompt"`), while the work arrives as `session.event`.
     */
    fun queryFrame(sessionId: String, text: String, id: Int = QUERY_ID): String =
        frame(id, "session/query", buildJsonObject {
            put("sessionId", sessionId)
            put("contentBlocks", buildJsonArray {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", text)
                })
            })
        })

    /** Loads a session that is already persisted. Answers `{}`, or an error when there is none. */
    fun resumeFrame(sessionId: String, id: Int = RESUME_ID): String =
        frame(id, "session/resume", buildJsonObject {
            put("sessionId", sessionId)
        })

    /** Answers a request the harness asked: the id must be the very one it sent. */
    fun serverReply(id: JsonElement, result: JsonObject): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }.toString()

    /**
     * Refuses a request the user denied. A JSON-RPC error, not an invented payload: every JSON-RPC peer
     * is required to stop waiting on it, so the turn fails instead of hanging — without guessing what an
     * "outcome" field the harness may not know would mean.
     */
    /** Allows one request: the same payload shape the harness has answered to. */
    fun serverApproved(id: JsonElement): String = serverReply(id, buildJsonObject { put("outcome", "allowed-once") })

    fun serverDenied(id: JsonElement, method: String, reason: String? = null): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put(
            "error",
            buildJsonObject {
                put("code", -32001)
                put("message", "denied by user: $method" + (reason?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""))
            },
        )
    }.toString()

    /** Refuses a request the app does not implement, so the harness stops waiting for it. */
    fun serverRefusal(id: JsonElement, method: String): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put(
            "error",
            buildJsonObject {
                put("code", -32601)
                put("message", "not supported: $method")
            },
        )
    }.toString()

    fun shutdownFrame(id: Int = SHUTDOWN_ID): String = frame(id, "shutdown", null)

    private fun frame(id: Int, method: String, params: JsonObject?): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", JsonPrimitive(id))
        put("method", method)
        if (params != null) put("params", params)
    }.toString()
}

/**
 * Token accounting the harness reports on `assistant/message` (one record per step); absent when
 * the adapter reported none. The caller sums the steps of a turn.
 */
data class DshUsage(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val cacheReadTokens: Int = 0,
    val cacheWriteTokens: Int = 0,
    val reasoningTokens: Int = 0,
) {
    val total: Int get() = inputTokens + outputTokens
    fun plus(other: DshUsage) = DshUsage(
        inputTokens = inputTokens + other.inputTokens,
        outputTokens = outputTokens + other.outputTokens,
        cacheReadTokens = cacheReadTokens + other.cacheReadTokens,
        cacheWriteTokens = cacheWriteTokens + other.cacheWriteTokens,
        reasoningTokens = reasoningTokens + other.reasoningTokens,
    )
}

/** One decoded line from the SDK stream. */
sealed interface DshEvent {
    /** The `initialize` request was answered; the session can be prompted. */
    data object Initialized : DshEvent

    /** `session/prompt` was accepted; work is now streaming. */
    data object PromptAccepted : DshEvent

    /**
     * `session/query` ran a harness command instead of prompting the model. The turn ends on
     * [CommandCompleted], not on `turn/end`, because a command changes session state without
     * opening a turn.
     */
    data object CommandAccepted : DshEvent

    /** A command finished; [finishReason] is the harness's verdict and [response] its final text. */
    data class CommandCompleted(val finishReason: String, val response: String) : DshEvent

    /** `session/resume` succeeded: the session is loaded and can be prompted. */
    data object Resumed : DshEvent

    /** `session/resume` failed: nothing is persisted yet, so the prompt creates the session. */
    data object ResumeMissed : DshEvent

    /**
     * A request the harness is waiting on, e.g. an approval or a question it wants asked. Ignoring it
     * leaves the turn blocked until the timeout, so every one is answered.
     *
     * [params] is whatever the harness sent with the request, carried through unmodified: the approval
     * detail and the question text are scraped from it defensively at the call site, because the shapes
     * are not part of the SDK contract this app parses.
     */
    data class ServerRequest(val id: JsonElement, val method: String, val params: JsonObject? = null) : DshEvent

    data object ShutdownAcknowledged : DshEvent

    data class Status(val running: Boolean) : DshEvent

    /** Assistant text delta (or a replayed compacted run). */
    data class Text(val delta: String) : DshEvent

    /** Provider reasoning delta. */
    data class Reasoning(val delta: String) : DshEvent

    data class ToolStarted(val callId: String, val name: String, val detail: String?) : DshEvent

    data class ToolCompleted(val callId: String, val name: String, val summary: String) : DshEvent

    /** `turn/end` with no error: the turn finished and the answer is complete. */
    data object TurnCompleted : DshEvent

    /** The turn or the process failed; [message] is user-facing. */
    data class Failed(val message: String) : DshEvent

    /** The harness entered or left plan mode. */
    data class PlanMode(val active: Boolean) : DshEvent

    /** The harness rewrote the turn's todo list. */
    data class Todos(val items: List<DshTodo>) : DshEvent

    data object Ignored : DshEvent
}

/** One entry of the harness's own todo list. */
data class DshTodo(val content: String, val status: String)

/**
 * Stateless-per-line decoder for the SDK stream. Stateful only to keep the
 * assistant text already delivered by a compacted stream from being delivered
 * twice when the completed message repeats it.
 */
class DshSdkParser(sessionId: String) {

    /**
     * The session id the harness is actually answering under, remembered for the turn that follows.
     *
     * It is not necessarily the one the app asked for: a fresh workspace adopts the prompt's id, but a
     * resumed one keeps its own. The id is only a label — [parse] must not filter answer events by it.
     * One process serves one turn here, so every `session.event` on its stream belongs to that turn;
     * dropping the ones whose label differs is what made a freshly created session look mute while
     * the very same answer was still written to disk.
     */
    private var expectedSessionId = sessionId

    /** Whether a real id has been announced yet; an unrelated `session.status` must not win the race. */
    private var adopted = false

    /** The session the harness is actually answering under, once it announced one. */
    val sessionIdInUse: String get() = expectedSessionId

    private val streamedText = StringBuilder()
    private val toolNames = mutableMapOf<String, String>()

    /** Usage reported since the last [takeUsage] call. */
    private var pendingUsage: DshUsage? = null

    /** The token accounting that arrived since the previous call, or null when none did. */
    fun takeUsage(): DshUsage? = pendingUsage.also { pendingUsage = null }

    fun parse(line: String): DshEvent {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return DshEvent.Ignored

        val element = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull()
            ?: return diagnostic(trimmed)

        val frame = element as? JsonObject ?: return DshEvent.Ignored

        // A request from the harness carries a method and an id but no result: it is waiting for an
        // answer, and a request nobody answers blocks the turn.
        frame["method"]?.jsonPrimitive?.contentOrNull?.let { method ->
            val id = frame["id"]
            if (id != null && frame["result"] == null && frame["error"] == null) {
                return DshEvent.ServerRequest(id, method, frame["params"] as? JsonObject)
            }
        }

        frame["id"]?.jsonPrimitive?.intOrNull?.let { id ->
            (frame["error"] as? JsonObject)?.let { error ->
                // A missing session is the normal first-turn answer, not a broken turn.
                if (id == DshProtocol.RESUME_ID) return DshEvent.ResumeMissed
                return DshEvent.Failed(
                    error["message"]?.jsonPrimitive?.contentOrNull
                        ?.ifBlank { null }
                        ?: "DeepSeek Harness request $id failed",
                )
            }
            return when (id) {
                DshProtocol.INITIALIZE_ID -> DshEvent.Initialized
                DshProtocol.RESUME_ID -> DshEvent.Resumed
                DshProtocol.PROMPT_ID -> DshEvent.PromptAccepted
                // `session/query` answers a receipt, not a result: `kind: "prompt"` means the text
                // went to the model, and `kind: "command"` means a command ran. Both are admissions.
                DshProtocol.QUERY_ID -> when ((frame["result"] as? JsonObject)?.string("kind")) {
                    "command" -> DshEvent.CommandAccepted
                    else -> DshEvent.PromptAccepted
                }
                DshProtocol.SHUTDOWN_ID -> DshEvent.ShutdownAcknowledged
                else -> DshEvent.Ignored
            }
        }

        val params = frame["params"] as? JsonObject ?: return DshEvent.Ignored
        return when (frame["method"]?.jsonPrimitive?.contentOrNull) {
            "session.status" -> {
                // Status is never consumed by the chat, and it can name an unrelated session on a
                // process shared by the workspace. Take its id only as a last resort, and never use
                // it to reject an answer.
                if (!adopted) adopt(params.string("sessionId"), fromAnswer = false)
                DshEvent.Status(params.string("status") == "running")
            }
            "session.event" -> parseSessionEvent(params)
            // A native command settles here instead of on `turn/end`: `/compact` and `/permission`
            // change session state and finish without ever opening a turn.
            "session.query.completed" -> DshEvent.CommandCompleted(
                finishReason = params.string("finishReason").ifBlank { "completed" },
                response = params.string("finalResponse"),
            )
            else -> DshEvent.Ignored
        }
    }

    /**
     * Remembers the id an answer arrived under, for the next turn. Unlike before, this never rejects
     * the answer: the process serves one turn, so every event on its stream is this turn's, whatever
     * label the harness put on it. A later answer under a different id updates the label once.
     */
    private fun adopt(sessionId: String, fromAnswer: Boolean) {
        if (sessionId.isBlank()) return
        // An answer always wins: it is this turn's harness speaking. A status from some other
        // session on a shared process only gets to name the id if no answer has arrived yet.
        if (fromAnswer || !adopted) {
            expectedSessionId = sessionId
            adopted = true
        }
    }

    private fun diagnostic(line: String): DshEvent {
        if (!line.startsWith("dsh:", ignoreCase = true)) return DshEvent.Ignored
        val body = line.removePrefix("dsh:").removePrefix("DSH:").trim()
        return if (body.startsWith("warning:", ignoreCase = true)) DshEvent.Ignored
        else DshEvent.Failed(body.ifBlank { "DeepSeek Harness failed" })
    }

    private fun parseSessionEvent(params: JsonObject): DshEvent {
        // The harness labels events with the session it settled on, which need not be the id the
        // prompt was sent under. Remember the label for the next turn, but never drop the event:
        // this process serves one turn, so every event here is that turn's answer.
        adopt(params.string("sessionId"), fromAnswer = true)
        val event = params["event"] as? JsonObject ?: return DshEvent.Ignored
        val data = event["data"] as? JsonObject ?: return DshEvent.Ignored
        return when (event.string("type")) {
            "assistant/chunk" -> parseChunk(data["chunk"] as? JsonObject)
            "assistant/message" -> parseCompletedMessage(data)
            "tool/call" -> {
                val callId = data.string("callId")
                val rawName = data.string("name").ifBlank { "Tool" }
                val arguments = data.string("arguments")
                val name = displayToolName(rawName)
                toolNames[callId] = name
                DshEvent.ToolStarted(callId, name, toolDetail(arguments))
            }
            "tool/result" -> {
                val message = data["message"] as? JsonObject
                val resultBlock = (message?.get("content") as? JsonArray)?.firstOrNull() as? JsonObject
                val callId = message?.string("toolCallId").orEmpty()
                    .ifBlank { resultBlock?.string("toolCallId").orEmpty() }
                val name = toolNames.remove(callId) ?: "Tool"
                val error = data["error"] as? JsonObject
                val text = contentText(resultBlock?.get("content") as? JsonArray)
                val summary = error?.string("reason").orEmpty()
                    .ifBlank { error?.string("message").orEmpty() }
                    .ifBlank { text }
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(180)
                    .ifBlank { "$name completed" }
                DshEvent.ToolCompleted(callId, name, summary)
            }
            "turn/end" -> when ((data["reason"] as? JsonObject)?.string("kind")) {
                "error" -> DshEvent.Failed(
                    (data["reason"] as? JsonObject)?.get("error")?.let { it as? JsonObject }
                        ?.string("message").orEmpty()
                        .ifBlank { "DeepSeek Harness turn failed" },
                )
                "blocked" -> DshEvent.Failed("DeepSeek Harness was blocked from completing the task")
                "aborted" -> DshEvent.Failed("DeepSeek Harness cancelled the turn")
                else -> DshEvent.TurnCompleted
            }
            "plan/mode" -> DshEvent.PlanMode(
                (data["active"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true",
            )
            "todo/write" -> {
                val items = (data["todos"] as? JsonArray)?.mapNotNull { entry ->
                    val row = entry as? JsonObject ?: return@mapNotNull null
                    val content = row.string("content") ?: return@mapNotNull null
                    DshTodo(content, row.string("status") ?: "pending")
                }.orEmpty()
                DshEvent.Todos(items)
            }
            else -> DshEvent.Ignored
        }
    }

    /**
     * dsh 0.2.0 compacts each step's model stream into `data.stream` instead of
     * delivering live `assistant/chunk` notifications, so the compacted runs are
     * replayed as deltas; the completed message content is then dropped when it
     * only repeats what was already delivered.
     */
    private fun parseCompletedMessage(data: JsonObject): DshEvent {
        // Each step reports its own accounting, so the steps of a turn add up.
        (data["usage"] as? JsonObject)?.let { usage ->
            val step = DshUsage(
                inputTokens = usage.int("inputTokens"),
                outputTokens = usage.int("outputTokens"),
                cacheReadTokens = usage.int("cacheReadTokens"),
                cacheWriteTokens = usage.int("cacheWriteTokens"),
                reasoningTokens = usage.int("reasoningTokens"),
            )
            if (step.total > 0) pendingUsage = (pendingUsage ?: DshUsage()).plus(step)
        }
        val (replayed, reasoning) = replayStream(data["stream"] as? JsonArray)
        if (replayed.isNotEmpty()) {
            streamedText.setLength(0)
            return DshEvent.Text(replayed)
        }
        val text = contentText(((data["message"] as? JsonObject)?.get("content")) as? JsonArray)
        if (text.isNotBlank()) {
            if (text == streamedText.toString()) {
                streamedText.setLength(0)
                return DshEvent.Ignored
            }
            return DshEvent.Text(text)
        }
        return reasoning ?: DshEvent.Ignored
    }

    /** Returns the replayed assistant text and, if the step had any, the last reasoning run. */
    private fun replayStream(stream: JsonArray?): Pair<String, DshEvent?> {
        if (stream == null) return "" to null
        val text = StringBuilder()
        var reasoning: DshEvent? = null
        for (record in stream) {
            val entry = record as? JsonObject ?: continue
            when (entry.string("type")) {
                "text-chunks" -> {
                    val texts = entry["texts"] as? JsonArray ?: continue
                    for (part in texts) {
                        val delta = part.primitiveText() ?: continue
                        text.append(delta)
                        streamedText.append(delta)
                    }
                }
                "reasoning-chunks" -> {
                    val texts = entry["texts"] as? JsonArray ?: continue
                    val joined = texts.joinToString("") { it.primitiveText().orEmpty() }
                    if (joined.isNotEmpty()) reasoning = DshEvent.Reasoning(joined)
                }
                "chunk" -> {
                    val chunkEvent = parseChunk(entry["chunk"] as? JsonObject)
                    when (chunkEvent) {
                        is DshEvent.Text -> text.append(chunkEvent.delta)
                        is DshEvent.Reasoning -> reasoning = chunkEvent
                        else -> Unit
                    }
                }
            }
        }
        return text.toString() to reasoning
    }

    private fun parseChunk(chunk: JsonObject?): DshEvent {
        if (chunk == null) return DshEvent.Ignored
        return when (chunk.string("type")) {
            "text-delta" -> chunk.string("text").takeIf { it.isNotEmpty() }
                ?.let { delta ->
                    streamedText.append(delta)
                    DshEvent.Text(delta)
                } ?: DshEvent.Ignored
            "reasoning-delta" -> chunk.string("text").takeIf { it.isNotEmpty() }
                ?.let { DshEvent.Reasoning(it) } ?: DshEvent.Ignored
            else -> DshEvent.Ignored
        }
    }

    /** `bash {"command":"ls"}` -> `Bash`, and a one-line detail for the tool card. */
    private fun displayToolName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('.').ifBlank { "Tool" }
        return base.replaceFirstChar { it.uppercaseChar() }
    }

    private fun toolDetail(arguments: String): String? {
        val parsed = runCatching { Json.parseToJsonElement(arguments) as? JsonObject }.getOrNull()
        val detail = parsed?.let { obj ->
            listOf("command", "path", "file_path", "query", "pattern", "url")
                .firstNotNullOfOrNull { key -> obj.string(key).takeIf { it.isNotBlank() } }
        } ?: arguments.takeIf { it.isNotBlank() }
        return detail?.replace(Regex("\\s+"), " ")?.trim()?.take(120)
    }

    private fun contentText(content: JsonArray?): String {
        if (content == null) return ""
        val text = StringBuilder()
        for (block in content) {
            val json = block as? JsonObject ?: continue
            if (json.string("type") == "text") text.append(json.string("text"))
        }
        return text.toString()
    }
}

private fun JsonObject.string(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject.int(key: String): Int =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0

private fun JsonElement.primitiveText(): String? = when (this) {
    is JsonPrimitive -> if (this is JsonNull) null else contentOrNull
    else -> null
}
