package com.example.gemini.debug

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * A loopback endpoint that says what the app is doing, for `adb forward` + `curl` instead of taps and logcat.
 *
 * Why it exists: everything worth knowing about a running build lives in `/data/data/ro.antigem` - the preferences,
 * the DSH profile, the harness's own logs - and `adb shell` cannot read that directory. Without a debuggable build no
 * `run-as` either, and logcat only shows the lines the app chose to print. This endpoint runs inside the app, so it
 * can read the app's own files and answer with them.
 *
 * Scope and safety:
 * - shipped in every build of this fork (the phone runs the release one), but it binds `127.0.0.1`, so nothing on the
 *   network can reach it;
 * - a random token per launch, printed once to logcat, required on every request; logcat is readable by adb only,
 *   so another app on the device cannot learn it;
 * - read-only except for five named actions.
 *
 * Usage:
 * ```
 * adb logcat -d | grep "DebugServer: serving"     # port + token
 * adb forward tcp:9099 tcp:9099
 * curl -s -H "X-Debug-Token: <token>" http://127.0.0.1:9099/status
 * ```
 */
object DebugServer {

    const val TAG = "DebugServer"

    private const val PORT_FIRST = 9099
    private const val PORT_LAST = 9109
    private const val MAX_FILE_BYTES = 256 * 1024
    private const val MAX_LOG_LINES = 2000

    private var started = false
    private var token: String = ""

    @Synchronized
    fun start(context: Context) {
        if (started) return
        token = ByteArray(12).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val socket = bind() ?: run {
            Log.w(TAG, "no free port in $PORT_FIRST..$PORT_LAST; not serving")
            return
        }
        started = true
        Log.i(TAG, "serving on http://127.0.0.1:${socket.localPort} token=$token")
        val app = context.applicationContext
        thread(name = "debug-server", isDaemon = true) {
            while (true) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(name = "debug-server-conn", isDaemon = true) { serve(app, client) }
            }
        }
    }

    private fun bind(): ServerSocket? {
        val loopback = InetAddress.getByName("127.0.0.1")
        for (candidate in PORT_FIRST..PORT_LAST) {
            runCatching { return ServerSocket(candidate, 16, loopback) }
        }
        return null
    }

    // ── request handling ─────────────────────────────────────────────────────────────────────────────

    private fun serve(context: Context, client: Socket) {
        client.use { socket ->
            socket.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return respond(socket.getOutputStream(), 400, json { put("error", "bad request line") })
            val method = parts[0].uppercase()
            val target = parts[1]

            var length = 0
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
            headers["content-length"]?.toIntOrNull()?.let { length = it }
            val body = if (length in 1..MAX_FILE_BYTES) CharArray(length).also { reader.read(it) }.concatToString() else ""

            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "").split('&').filter { it.isNotBlank() }
                .associate { it.substringBefore('=') to decode(it.substringAfter('=', "")) }

            val supplied = headers["x-debug-token"] ?: query["token"].orEmpty()
            if (!sameToken(supplied)) {
                return respond(socket.getOutputStream(), 401, json { put("error", "missing or wrong X-Debug-Token") })
            }

            val out = socket.getOutputStream()
            when {
                method == "GET" && path == "/status" -> respond(out, 200, status(context))
                method == "GET" && path == "/prefs" -> respond(out, 200, prefs(context, redact = query["redact"] != "0"))
                method == "GET" && path == "/files" -> respond(out, 200, files(context, query["path"].orEmpty(), query["max"]?.toIntOrNull()))
                method == "GET" && path == "/log" -> respond(out, 200, log(context, query["lines"]?.toIntOrNull()))
                method == "GET" && path == "/threads" -> respond(out, 200, threads(query["filter"].orEmpty(), query["max"]?.toIntOrNull()))
                method == "POST" && path == "/log" -> respond(out, 200, appendLog(context, query["text"].orEmpty().ifBlank { body }))
                method == "POST" && path == "/action" -> respond(out, 200, action(context, query))
                else -> respond(out, 404, json { put("error", "unknown path $path") })
            }
        }
    }

    private fun sameToken(supplied: String): Boolean {
        if (supplied.isEmpty() || token.isEmpty() || supplied.length != token.length) return false
        var diff = 0
        for (i in supplied.indices) diff = diff or (supplied[i].code xor token[i].code)
        return diff == 0
    }

    private fun respond(out: OutputStream, code: Int, body: JSONObject) {
        val bytes = body.toString(2).toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        runCatching {
            out.write(head)
            out.write(bytes)
            out.flush()
        }
    }

    // ── endpoints ────────────────────────────────────────────────────────────────────────────────────

    /**
     * What the app is and what the harness next door is doing: the two things a "the page/chat does not work" report
     * always needs. `DshWebServer` and the bridge are read directly, so this doubles as the answer to "did the harness
     * even start, and on which port".
     */
    private fun status(context: Context): JSONObject {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val rt = Runtime.getRuntime()
        val ubuntu = File(context.filesDir, "ubuntu")
        val payload = File(ubuntu, com.example.gemini.data.agent.dsh.DshGuestPaths.DSH_PAYLOAD)
        val profile = File(ubuntu, "root/.dsh/profiles/sdk/cordis.patch.yml")
        val webProfile = File(ubuntu, "root/.dsh/profiles/web/cordis.patch.yml")
        return json {
            put("package", context.packageName)
            put("versionName", info.versionName.orEmpty())
            put("versionCode", if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong())
            put("pid", android.os.Process.myPid())
            put("uid", android.os.Process.myUid())
            put("debuggable", (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            put("memory", json {
                put("heapUsedKb", (rt.totalMemory() - rt.freeMemory()) / 1024)
                put("heapMaxKb", rt.maxMemory() / 1024)
            })
            put("filesDir", context.filesDir.absolutePath)
            put("freeBytes", context.filesDir.usableSpace)
            // The Go bridge every agent calls (BuildConfig.BRIDGE_PORT), probed directly. The old `bridgePort`
            // field reported the MCP server on BROWSER_MCP_PORT, which says nothing about the agents.
            put("bridge", bridgeProbe())
            put("bridgeOnline", runCatching {
                com.example.gemini.data.remote.AgyBridgeService.instance.systemConnectionState.value.isBridgeOnline
            }.getOrDefault(false))
            put("mcpPort", com.example.gemini.data.agent.dsh.DshMaintenance.liveBridgePort() ?: 0)
            put("http", httpStats())
            put("dsh", json {
                put("payloadPresent", payload.isFile)
                put("webRunning", com.example.gemini.data.agent.dsh.DshWebServer.isRunning())
                put("webStarting", com.example.gemini.data.agent.dsh.DshWebServer.isStarting())
                put("webUrl", com.example.gemini.data.agent.dsh.DshWebServer.url().orEmpty())
                put("sdkProfilePresent", profile.isFile)
                put("sdkProfileBytes", if (profile.isFile) profile.length() else 0)
                put("sdkProfileModified", if (profile.isFile) profile.lastModified() else 0)
                put("webProfilePresent", webProfile.isFile)
            })
            put("sharedPrefs", JSONArray().apply {
                File(context.filesDir.parentFile, "shared_prefs").listFiles()
                    ?.map { it.name }?.sorted()?.forEach { put(it) }
            })
        }
    }

    /** Every prefs file, with values for key-looking names redacted so a pasted report never carries a key. */
    private fun prefs(context: Context, redact: Boolean): JSONObject {
        val dir = File(context.filesDir.parentFile, "shared_prefs")
        return json {
            put("dir", dir.absolutePath)
            put("files", JSONArray().apply {
                dir.listFiles()?.sortedBy { it.name }?.forEach { file ->
                    put(json {
                        put("name", file.name)
                        put("bytes", file.length())
                        val text = runCatching { file.readText() }.getOrElse { "<unreadable: ${it.message}>" }
                        put("xml", if (redact) redactPrefs(text) else text)
                    })
                }
            })
        }
    }

    private fun redactPrefs(xml: String): String =
        Regex("<string name=\"([^\"]*(?:key|token|secret|password|passwd)[^\"]*)\">([^<]*)</string>", RegexOption.IGNORE_CASE)
            .replace(xml) { m -> "<string name=\"${m.groupValues[1]}\">***redacted(${m.groupValues[2].length} chars)***</string>" }

    /** A text file under the app's `filesDir` - including `ubuntu/...`, the guest root the harness lives in. */
    private fun files(context: Context, relative: String, max: Int?): JSONObject {
        if (relative.isBlank()) {
            return json { put("error", "path is required, relative to ${context.filesDir.absolutePath}") }
        }
        val root = context.filesDir.canonicalFile
        val target = File(root, relative).canonicalFile
        if (target.path != root.path && !target.path.startsWith(root.path + File.separator)) {
            return json { put("error", "outside filesDir") }
        }
        val limit = (max ?: MAX_FILE_BYTES).coerceIn(1, MAX_FILE_BYTES)
        val text = if (target.isFile) {
            runCatching {
                target.inputStream().use { input ->
                    val buffer = ByteArray(limit)
                    val read = input.read(buffer)
                    String(buffer, 0, maxOf(read, 0), Charsets.UTF_8)
                }
            }.getOrElse { "<unreadable: ${it.message}>" }
        } else ""
        return json {
            put("path", relative)
            put("exists", target.exists())
            put("isFile", target.isFile)
            put("bytes", if (target.isFile) target.length() else 0)
            put("truncated", target.length() > limit)
            put("text", text)
        }
    }

    /** The tail of `filesDir/debug.log`: a place the app can append to without pulling in a logging framework. */
    private fun log(context: Context, lines: Int?): JSONObject {
        val file = File(context.filesDir, "debug.log")
        return json {
            put("file", file.absolutePath)
            put("exists", file.isFile)
            put("bytes", if (file.isFile) file.length() else 0)
            if (file.isFile) {
                val wanted = (lines ?: 200).coerceIn(1, MAX_LOG_LINES)
                put("lines", JSONArray().apply {
                    runCatching { file.readLines().takeLast(wanted) }.getOrElse { listOf("<unreadable: ${it.message}>") }
                        .forEach { put(it) }
                })
            }
        }
    }

    private fun appendLog(context: Context, text: String): JSONObject {
        val file = File(context.filesDir, "debug.log")
        return json {
            if (text.isBlank()) {
                put("error", "text is required")
            } else {
                runCatching {
                    if (file.length() > 1024 * 1024) file.writeText("")   // a megabyte is plenty for one session
                    file.appendText(text.trimEnd() + "\n")
                }.onFailure { put("error", it.message.orEmpty()) }
                put("bytes", file.length())
            }
        }
    }

    /**
     * What OkHttp's dispatcher is doing right now.
     *
     * `queued` can only be non-zero for asynchronous calls: `Call.execute()` never enters the dispatcher's queue.
     * So a stalled agent lane cannot be waiting in it, and `queued=0` with `running>0` during a stall settles that
     * question and points at the socket, the server, or a lock instead.
     */
    private fun httpStats(): JSONObject {
        val dispatcher = runCatching { com.example.gemini.data.remote.AgyBridgeService.instance.client.dispatcher }.getOrNull()
        val pool = runCatching { com.example.gemini.data.remote.AgyBridgeService.instance.client.connectionPool }.getOrNull()
        return json {
            put("running", dispatcher?.runningCallsCount() ?: -1)
            put("queued", dispatcher?.queuedCallsCount() ?: -1)
            put("idleConnections", runCatching { pool?.idleConnectionCount() ?: -1 }.getOrDefault(-1))
        }
    }

    /**
     * A thread dump: who is waiting, and on what.
     *
     * `filter` matches the thread name or any frame (e.g. `okhttp`, `Agy`, `Bridge`, `socketRead`), `max` caps the
     * number of threads returned. The state matters most: a `RUNNABLE` thread inside `socketRead0` is blocked on the
     * network, which is a different bug from a thread `BLOCKED` on a monitor.
     */
    private fun threads(filter: String, max: Int?): JSONObject {
        val limit = (max ?: 150).coerceIn(1, 400)
        val all = Thread.getAllStackTraces()
        val wanted = all.entries
            .filter { (t, stack) ->
                filter.isBlank() || t.name.contains(filter, ignoreCase = true) ||
                    stack.any { it.className.contains(filter, ignoreCase = true) || it.methodName.contains(filter, ignoreCase = true) }
            }
            .sortedBy { it.key.name }
        return json {
            put("total", all.size)
            put("matched", wanted.size)
            put("threads", JSONArray().apply {
                wanted.take(limit).forEach { (t, stack) ->
                    put(json {
                        put("name", t.name)
                        put("state", t.state.name)
                        put("daemon", t.isDaemon)
                        put("stack", JSONArray().apply { stack.take(30).forEach { frame -> put(frame.toString()) } })
                    })
                }
            })
        }
    }

    @Volatile private var recording = false
    private var recordThread: Thread? = null

    /**
     * Samples the dispatcher counters and the thread states into `debug.log` for a while.
     *
     * The moment worth catching is the stall itself, and a host-side polling loop would need the token and would
     * lose it on a restart - so the app records it. `GET /log` afterwards is the timeline.
     */
    private fun startRecording(context: Context, seconds: Int?, every: Int?): JSONObject {
        if (recording) return json { put("error", "already recording"); put("recording", true) }
        val total = (seconds ?: 120).coerceIn(5, 900)
        val period = (every ?: 2).coerceIn(1, 30)
        recording = true
        appendLogLine(context, "[rec] start seconds=$total every=${period}s")
        recordThread = thread(name = "debug-record", isDaemon = true) {
            val start = System.currentTimeMillis()
            var samples = 0
            while (recording) {
                val elapsed = (System.currentTimeMillis() - start) / 1000
                if (elapsed > total) break
                appendLogLine(context, sample(elapsed))
                samples++
                try {
                    Thread.sleep(period * 1000L)
                } catch (_: InterruptedException) {
                    break
                }
            }
            appendLogLine(context, "[rec] stop samples=$samples")
            recording = false
        }
        return json {
            put("started", true)
            put("seconds", total)
            put("every", period)
            put("file", File(context.filesDir, "debug.log").absolutePath)
        }
    }

    private fun stopRecording(): JSONObject {
        val was = recording
        recording = false
        recordThread?.interrupt()
        return json { put("stopped", was) }
    }

    /** One line per sample: the counters that settle the dispatcher question, plus who is blocked. */
    private fun sample(elapsedSeconds: Long): String {
        val dispatcher = runCatching { com.example.gemini.data.remote.AgyBridgeService.instance.client.dispatcher }.getOrNull()
        val running = dispatcher?.runningCallsCount() ?: -1
        val queued = dispatcher?.queuedCallsCount() ?: -1
        val all = Thread.getAllStackTraces()
        val byState = all.keys.groupingBy { it.state.name }.eachCount().entries
            .sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }
        val blocked = all.entries
            .filter { (t, _) -> t.state == Thread.State.BLOCKED }
            .map { it.key.name }
            .take(4)
            .joinToString(",")
        return "[rec] t=${elapsedSeconds}s running=$running queued=$queued states=$byState blocked=$blocked"
    }

    private fun appendLogLine(context: Context, line: String): Int = runCatching {
        val file = File(context.filesDir, "debug.log")
        if (file.length() > 1024 * 1024) file.writeText("")   // a megabyte is plenty for one session
        file.appendText(line.trimEnd() + "\n")
        file.length().toInt()
    }.getOrDefault(-1)

    /**
     * The things worth doing without a tap. The bridge and the page harness are what a "nothing works" report is
     * usually about, and both restart paths already exist in the app.
     */
    private fun action(context: Context, query: Map<String, String>): JSONObject = json {
        val name = query["name"].orEmpty()
        put("action", name)
        when (name) {
            "restart_bridge" -> {
                // Await it: the app's own call only schedules the work, and "done" before the bridge is back is
                // exactly what makes this endpoint useless for asserting a restart.
                val ok = runCatching {
                    kotlinx.coroutines.runBlocking { com.example.gemini.data.local.LocalServerManager.restartServerAndWait(context) }
                    true
                }.getOrDefault(false)
                put("done", ok)
                put("bridge", bridgeProbe())
            }
            "stop_bridge" -> {
                val ok = runCatching {
                    kotlinx.coroutines.runBlocking { com.example.gemini.data.local.LocalServerManager.stopServerCompletely() }
                    true
                }.getOrDefault(false)
                put("done", ok)
                put("bridge", bridgeProbe())
            }
            "restart_dsh" -> {
                com.example.gemini.data.agent.dsh.DshWebServer.restartInBackground(context, "asked by the debug endpoint")
                val ready = waitFor(90_000) { com.example.gemini.data.agent.dsh.DshWebServer.isRunning() }
                put("done", ready)
                put("url", com.example.gemini.data.agent.dsh.DshWebServer.url().orEmpty())
            }
            "stop_dsh" -> {
                com.example.gemini.data.agent.dsh.DshWebServer.stopNow("asked by the debug endpoint")
                put("done", waitFor(15_000) { !com.example.gemini.data.agent.dsh.DshWebServer.isRunning() })
            }
            "clear_log" -> {
                File(context.filesDir, "debug.log").writeText("")
                put("done", true)
            }
            "record_start" -> put("result", startRecording(context, query["seconds"]?.toIntOrNull(), query["every"]?.toIntOrNull()))
            "record_stop" -> put("result", stopRecording())
            else -> put("error", "known actions: restart_bridge, stop_bridge, restart_dsh, stop_dsh, clear_log, record_start, record_stop")
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────────────────────

    private fun json(block: JSONObject.() -> Unit): JSONObject = JSONObject().apply(block)

    /** Polls [condition] every 250 ms until it holds or [timeoutMs] passes. */
    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (runCatching(condition).getOrDefault(false)) return true
            try { Thread.sleep(250) } catch (_: InterruptedException) { return false }
        }
        return false
    }

    /**
     * The agent bridge, asked the way a client asks it: TCP connect, then `GET /api/health`.
     *
     * `/proc/net/tcp` is not usable for this (Android 10+ restricts it, and the app cannot tell which process owns a
     * socket), so the answer comes from the socket itself. `/api/health` needs no token.
     */
    private fun bridgeProbe(): JSONObject {
        val url = runCatching { com.example.gemini.data.preferences.AuthPreferences.currentBridgeHttpUrl }.getOrDefault("")
        val out = json { put("url", url) }
        val uri = runCatching { java.net.URI(url) }.getOrNull()
        val host = uri?.host
        if (host.isNullOrBlank()) return out.put("error", "bridge url is not set")
        val port = if (uri.port > 0) uri.port else 80
        val t0 = System.currentTimeMillis()
        val tcp = runCatching {
            java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, port), 800) }
            true
        }.getOrDefault(false)
        out.put("tcp", tcp)
        out.put("tcpMs", System.currentTimeMillis() - t0)
        if (!tcp) return out
        val t1 = System.currentTimeMillis()
        val code = runCatching {
            val connection = java.net.URL("${url.trimEnd('/')}/api/health").openConnection() as java.net.HttpURLConnection
            connection.connectTimeout = 1_500
            connection.readTimeout = 1_500
            try { connection.responseCode } finally { connection.disconnect() }
        }.getOrDefault(-1)
        out.put("health", code)
        out.put("healthMs", System.currentTimeMillis() - t1)
        return out
    }

    private fun decode(s: String): String = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
}
