package com.example.gemini.data.remote

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.data.local.LocalTerminalBridge
import com.example.gemini.data.security.ExternalLinks
import com.example.gemini.data.security.LinkDecision
import com.example.gemini.data.security.LinkOrigin
import com.example.gemini.ui.browser.BrowserSessionManager
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors

/**
 * Embedded Local Bridge Server providing JSON-RPC 2.0 MCP and REST APIs
 * for Browser Automation (Screenshots, DOM Inspection, Interactions, Logs)
 * and Live Terminal Control (Commands, Keystrokes, Output inspection).
 */
class AndroidLocalBridgeServer private constructor() {

    enum class McpEndpoint(val serverName: String) {
        BROWSER("browser_mcp"),
        TERMINAL("terminal_mcp"),
        GOOGLE_FLOW("google_flow_mcp"),
        EXTENSION_DEVELOPER("custom_plugin_developer_mcp"),
        ANDROID("android_automation_mcp"),
        NOTES("notes_mcp"),
        THEME("theme_mcp"),

        /** The plugin's own tools: what the bridge is doing, and how to reach the app without an MCP round trip. */
        ANTIGEM("antigem_mcp"),
        PET("pet_mcp")
    }

    companion object {
        /** The plugin developer MCP's preset name; older installs added it as [LEGACY_DEVELOPER_MCP_NAME] (same URL, still works). */
        const val DEVELOPER_MCP_NAME = "custom_plugin_developer_mcp"
        const val LEGACY_DEVELOPER_MCP_NAME = "webview_extension_developer_mcp"
        const val ANDROID_AUTOMATION_MCP_NAME = "android_automation_mcp"
        const val NOTES_MCP_NAME = "notes_mcp"
        const val THEME_MCP_NAME = "theme_mcp"
        const val PET_MCP_NAME = "pet_mcp"
        fun isDeveloperMcpName(name: String) = name == DEVELOPER_MCP_NAME || name == LEGACY_DEVELOPER_MCP_NAME
        private const val TAG = "AndroidBridgeServer"
        private const val MAX_HEADER_BYTES = 64 * 1024
        /** Uploads arrive as base64 in JSON: allow large bodies, but not unbounded ones. */
        private const val MAX_BODY_BYTES = 512L * 1024 * 1024
        /** Per app (build flavor) so ro.antigem and com.termux do not collide. */
        val DEFAULT_PORT = com.example.gemini.BuildConfig.BROWSER_MCP_PORT
        val instance: AndroidLocalBridgeServer by lazy { AndroidLocalBridgeServer() }
    }

    private var serverSocket: ServerSocket? = null
    private var isRunning = false
    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // one thread per open request: Flow calls wait up to ~50 s each, so a fixed pool would make parallel calls queue
    private val clientThreadPool = Executors.newCachedThreadPool()
    private var appContext: Context? = null
    @Volatile
    private var cachedDeviceId: String = ""

    /**
     * Minted on every start, handed only to the sessions this app launches.
     *
     * The device id is stable for the life of the install, so once it leaks into a log or a screenshot it keeps
     * working forever. This one dies with the process; the device id stays accepted so anything already configured
     * keeps working.
     */
    @Volatile
    private var launchKey: String = ""

    /**
     * Minted with [launchKey], for the chat channel only (`X-Chat-Token`).
     *
     * The channel writes into the conversation on screen, so it gets its own secret instead of reusing the bridge
     * key every configured client already holds: it dies with the process, like [launchKey].
     */
    @Volatile
    private var chatKey: String = ""

    fun sessionKey(): String = launchKey

    /**
     * Where `orch` may live inside the container, in the order we try them.
     *
     * `/sdcard/AntiGem/orch/orch` is the copy both sides share (Termux writes it, the container
     * binds /sdcard). `/root/dev/antigem/orchestrator/orch` is a checkout inside the container
     * itself. `/root/workspace/...` is the app's private home bind, kept last for older installs.
     * The shell snippet sets $ORCH to the first one that exists and fails loudly with the list
     * when none does, so the screen shows what was tried instead of a bare error.
     */
    /** The token the chat channel accepts as `X-Chat-Token`; printed at launch so a Termux session can find it. */
    fun chatToken(): String = chatKey
    var boundPort: Int = DEFAULT_PORT
        private set

    fun start(context: Context, port: Int = DEFAULT_PORT) {
        if (isRunning) return
        appContext = context.applicationContext
        cachedDeviceId = try {
            android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: ""
        } catch (_: Exception) { "" }
        launchKey = java.util.UUID.randomUUID().toString().replace("-", "")
        chatKey = java.util.UUID.randomUUID().toString().replace("-", "")
        BrowserSessionManager.instance.init(context)
        LocalTerminalBridge.instance.init(context)
        com.example.gemini.ui.browser.BrowserExtensionManager.instance.init(context)
        com.example.gemini.data.remote.CustomSlashCommands.init(context)
        com.example.gemini.ui.browser.PluginRepositories.init(context)

        serverScope.launch {
            try {
                // Bind to localhost only for security
                val bindAddr = InetAddress.getByName("127.0.0.1")
                var currentPort = port
                var socket: ServerSocket? = null
                for (attempt in 0..5) {
                    try {
                        socket = ServerSocket(currentPort, 50, bindAddr)
                        boundPort = currentPort
                        break
                    } catch (e: Exception) {
                        currentPort++
                    }
                }
                serverSocket = socket ?: ServerSocket(0, 50, bindAddr).also { boundPort = it.localPort }
                isRunning = true
                Log.i(TAG, "Bridge MCP / REST Server running on http://127.0.0.1:$boundPort")
                // The token is deliberately not logged: it is a per-launch secret, and Settings → Diagnostics
                // shows it (with a copy action) to whoever owns the phone.
                Log.i(TAG, "Chat channel ready on /chat (X-Chat-Token: ${chatKey.take(4)}…, full value in Settings → Diagnostics)")
                // a server (Remote mode) reaches this MCP server through an SSH reverse tunnel: point it at the bound port
                com.example.gemini.data.remote.RemoteServerManager.resyncTunnels()

                while (isRunning && !serverSocket!!.isClosed) {
                    val client = serverSocket!!.accept()
                    clientThreadPool.execute {
                        handleClient(client)
                    }
                }
            } catch (e: Exception) {
                if (isRunning) {
                    Log.e(TAG, "Server accept error", e)
                }
            }
        }
    }

    fun stop() {
        isRunning = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
        Log.i(TAG, "Bridge Server stopped")
    }

    /** One HTTP/1.1 request; [body] is the raw body bytes decoded as UTF-8. */
    private class HttpRequest(val method: String, val rawPath: String, val headers: Map<String, String>, val body: String)

    /** Remembers whether anything was written, so a failure after a response never writes a second one. */
    private class TrackingOutputStream(private val out: OutputStream) : OutputStream() {
        @Volatile var used = false
            private set
        override fun write(b: Int) { used = true; out.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) { used = true; out.write(b, off, len) }
        override fun flush() = out.flush()
    }

    /**
     * Reads one request from the raw byte stream: the header block up to the blank line, then exactly
     * Content-Length bytes (or a chunked body). Content-Length counts bytes, so the body must never be read as
     * characters: a prompt with any non-ASCII character would otherwise wait for bytes that never come.
     */
    private fun readRequest(input: InputStream): HttpRequest? {
        val head = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return null
            head.write(b)
            if (head.size() > MAX_HEADER_BYTES) throw java.io.IOException("request headers too large")
            val bytes = head.size()
            if (b == '\n'.code) {
                val arr = head.toByteArray()
                val endsCrlf = bytes >= 4 && arr[bytes - 2] == '\r'.code.toByte() && arr[bytes - 3] == '\n'.code.toByte() && arr[bytes - 4] == '\r'.code.toByte()
                val endsLf = bytes >= 2 && arr[bytes - 2] == '\n'.code.toByte()
                if (endsCrlf || endsLf) break
                // a request may start with stray blank lines
                if (bytes <= 2 && arr.all { it == '\r'.code.toByte() || it == '\n'.code.toByte() }) head.reset()
            }
        }
        val lines = String(head.toByteArray(), Charsets.UTF_8).split('\n').map { it.trimEnd('\r') }
        val requestLine = lines.firstOrNull()?.split(" ")?.takeIf { it.size >= 2 } ?: return null
        val headers = mutableMapOf<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val bodyBytes = when {
            headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true -> readChunked(input)
            else -> {
                val length = headers["content-length"]?.toLongOrNull() ?: 0L
                if (length > MAX_BODY_BYTES) throw java.io.IOException("request body too large ($length bytes)")
                readExactly(input, length.toInt())
            }
        }
        return HttpRequest(requestLine[0].uppercase(), requestLine[1], headers, String(bodyBytes, Charsets.UTF_8))
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray {
        val buf = ByteArray(length)
        var read = 0
        while (read < length) {
            val r = input.read(buf, read, length - read)
            if (r == -1) throw java.io.EOFException("request body ended after $read of $length bytes")
            read += r
        }
        return buf
    }

    private fun readAsciiLine(input: InputStream): String {
        val line = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) line.write(b)
            if (line.size() > MAX_HEADER_BYTES) throw java.io.IOException("chunk header too large")
        }
        return line.toString(Charsets.US_ASCII.name())
    }

    private fun readChunked(input: InputStream): ByteArray {
        val body = ByteArrayOutputStream()
        while (true) {
            val size = readAsciiLine(input).substringBefore(';').trim().toLongOrNull(16)
                ?: throw java.io.IOException("invalid chunk size")
            if (size == 0L) {
                // optional trailer headers up to the blank line
                while (readAsciiLine(input).isNotEmpty()) Unit
                break
            }
            if (body.size() + size > MAX_BODY_BYTES) throw java.io.IOException("request body too large")
            body.write(readExactly(input, size.toInt()))
            readAsciiLine(input) // CRLF after the chunk
        }
        return body.toByteArray()
    }

    private fun handleClient(socket: Socket) {
        var request: HttpRequest? = null
        var output: TrackingOutputStream? = null
        try {
            socket.soTimeout = 30000
            val input = java.io.BufferedInputStream(socket.getInputStream(), 64 * 1024)
            val out = TrackingOutputStream(java.io.BufferedOutputStream(socket.getOutputStream(), 64 * 1024))
            output = out
            val req = readRequest(input) ?: return
            request = req

            val method = req.method
            val rawPath = req.rawPath
            val path = rawPath.substringBefore("?")
            val queryString = if (rawPath.contains("?")) rawPath.substringAfter("?") else ""
            val headers = req.headers
            val body = req.body

            // Handle CORS preflight
            if (method == "OPTIONS") {
                sendResponse(out, 200, "application/json", "{}")
                return
            }

            // Verify device ID security header for all non-OPTIONS requests
            if (cachedDeviceId.length <= 5) {
                Log.e(TAG, "Bridge server security error: cachedDeviceId is not initialized or invalid")
                sendResponse(out, 500, "application/json", "{\"error\": \"Server security error: Device ID not initialized or invalid\"}")
                return
            }

            val clientDeviceId = headers["x-device-id"]
            val clientKey = headers["x-bridge-token"]
            // The chat channel is authorised by its own per-launch token instead of the device id. The app's
            // ANDROID_ID is per signing key on Android 8+, so a Termux session cannot know it from `settings`:
            // the device header made the channel unreachable from the very place it was built for. The chat
            // token is a fresh 32-hex secret per launch and [handleChatChannel] still checks it before any
            // store access, so nothing is weaker: a caller either knows the chat token or gets a 401 there.
            val isChatChannel = path == "/chat" || path.startsWith("/chat/")
            val chatChannelAuthorised = isChatChannel && chatTokenMatches(headers["x-chat-token"])
            val isOrchChannel = path == "/orch/board" || path == "/orch/verdict"
            val orchChannelAuthorised = isOrchChannel && chatTokenMatches(headers["x-chat-token"])
            val identified = (!clientDeviceId.isNullOrBlank() && clientDeviceId == cachedDeviceId) ||
                (!clientKey.isNullOrBlank() && launchKey.isNotEmpty() && clientKey == launchKey) ||
                chatChannelAuthorised ||
                orchChannelAuthorised
            if (!identified) {
                Log.w(TAG, "Blocked unauthorized request to $path (missing or invalid X-Device-Id header)")
                sendResponse(out, 401, "application/json", "{\"error\": \"Unauthorized: Invalid or missing X-Device-Id header\"}")
                return
            }

            // Route request
            runBlocking {
                when {
                    path == "/browser" -> handleMcpHttp(McpEndpoint.BROWSER, method, body, out)
                    path == "/terminal" -> handleMcpHttp(McpEndpoint.TERMINAL, method, body, out)
                    path == "/extension_developer" -> handleMcpHttp(McpEndpoint.EXTENSION_DEVELOPER, method, body, out)
                    path == "/google_flow" -> handleMcpHttp(McpEndpoint.GOOGLE_FLOW, method, body, out)
                    path == "/android" -> handleMcpHttp(McpEndpoint.ANDROID, method, body, out)
                    path == "/notes" -> handleMcpHttp(McpEndpoint.NOTES, method, body, out)
                    path == "/theme" -> handleMcpHttp(McpEndpoint.THEME, method, body, out)
                    path == "/antigem" -> handleMcpHttp(McpEndpoint.ANTIGEM, method, body, out)
                    path == "/pet" -> handleMcpHttp(McpEndpoint.PET, method, body, out)
                    path == "/api/health" -> {
                        val res = JSONObject().apply {
                            put("status", "ok")
                            put("port", boundPort)
                            put("tabsCount", BrowserSessionManager.instance.tabs.size)
                            put("terminalsCount", LocalTerminalBridge.instance.listSessions().size)
                        }
                        sendResponse(out, 200, "application/json", res.toString())
                    }
                    path.startsWith("/api/browser/") -> {
                        handleBrowserRest(path.removePrefix("/api/browser/"), method, body, queryString, out)
                    }
                    path.startsWith("/api/terminal/") -> {
                        handleTerminalRest(path.removePrefix("/api/terminal/"), method, body, queryString, out)
                    }
                    path == "/chat" || path.startsWith("/chat/") -> {
                        handleChatChannel(path, method, body, queryString, headers, out)
                    }
                    path == "/orch/board" || path == "/orch/verdict" -> {
                        handleOrchChannel(path, method, body, headers, out)
                    }
                    else -> {
                        sendResponse(out, 404, "application/json", "{\"error\": \"Not Found\"}")
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error handling client request ${request?.method} ${request?.rawPath}", t)
            // never close a request without an answer: the client would only see "EOF"
            val out = output
            val req = request
            if (out != null && req != null && !out.used) {
                runCatching {
                    val path = req.rawPath.substringBefore("?")
                    if (path == "/browser" || path == "/terminal" || path == "/google_flow" || path == "/extension_developer" || path == "/android" || path == "/notes" || path == "/theme" || path == "/antigem") {
                        val id = runCatching { JSONObject(req.body).opt("id") }.getOrNull()
                        sendResponse(out, 200, "application/json", jsonRpcError(id, -32603, "Internal error: ${t.message ?: t.javaClass.simpleName}").toString())
                    } else {
                        sendResponse(out, 500, "application/json", JSONObject().put("error", t.message ?: t.javaClass.simpleName).toString())
                    }
                }
            }
        } finally {
            try {
                output?.flush()
            } catch (_: Exception) {}
            try {
                socket.close()
            } catch (_: Exception) {}
        }
    }

    /**
     * MCP over HTTP: a POSTed JSON-RPC request gets its response, notifications (no id) get 202 with no body, a
     * batch gets an array, and GET (the optional server-sent event stream) is not offered (405).
     */
    private suspend fun handleMcpHttp(endpoint: McpEndpoint, method: String, body: String, out: OutputStream) {
        if (method != "POST") {
            sendResponse(out, 405, "application/json", jsonRpcError(null, -32600, "Use POST for MCP requests").toString(), allow = "POST, OPTIONS")
            return
        }
        val trimmed = body.trim()
        if (trimmed.startsWith("[")) {
            val batch = runCatching { JSONArray(trimmed) }.getOrNull()
            if (batch == null) {
                sendResponse(out, 200, "application/json", jsonRpcError(null, -32700, "Parse error").toString())
                return
            }
            val responses = JSONArray()
            for (i in 0 until batch.length()) {
                val item = batch.optJSONObject(i)
                if (item == null) {
                    responses.put(jsonRpcError(null, -32600, "Invalid request"))
                    continue
                }
                if (!item.has("id")) continue
                responses.put(runMcpRequest(item, endpoint))
            }
            if (responses.length() == 0) sendResponse(out, 202, "application/json", "")
            else sendResponse(out, 200, "application/json", responses.toString())
            return
        }
        val req = runCatching { JSONObject(trimmed) }.getOrNull()
        when {
            req == null -> sendResponse(out, 200, "application/json", jsonRpcError(null, -32700, "Parse error").toString())
            // a notification (e.g. notifications/initialized) has no id and gets no response
            !req.has("id") -> sendResponse(out, 202, "application/json", "")
            else -> sendResponse(out, 200, "application/json", runMcpRequest(req, endpoint).toString())
        }
    }

    /** One JSON-RPC request; a failure becomes a JSON-RPC error instead of a dropped connection. */
    private suspend fun runMcpRequest(req: JSONObject, endpoint: McpEndpoint): JSONObject = try {
        handleMcpJsonRpc(req.toString(), endpoint)
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Log.w(TAG, "MCP request ${req.optString("method")} failed on $endpoint", t)
        jsonRpcError(req.opt("id"), -32603, "Internal error: ${t.message ?: t.javaClass.simpleName}")
    }

    private fun jsonRpcError(id: Any?, code: Int, message: String): JSONObject = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id ?: JSONObject.NULL)
        put("error", JSONObject().apply {
            put("code", code)
            put("message", message)
        })
    }

    private fun sendResponse(
        out: OutputStream,
        statusCode: Int,
        contentType: String,
        body: String,
        allow: String? = null
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusText = when (statusCode) {
            200 -> "OK"
            202 -> "Accepted"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            409 -> "Conflict"
            500 -> "Internal Server Error"
            503 -> "Service Unavailable"
            else -> "OK"
        }
        val header = "HTTP/1.1 $statusCode $statusText\r\n" +
                "Content-Type: $contentType; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                (allow?.let { "Allow: $it\r\n" } ?: "") +
                "Access-Control-Allow-Origin: *\r\n" +
                "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
                "Access-Control-Allow-Headers: Content-Type, X-Device-Id\r\n" +
                "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    // ==========================================
    // MCP JSON-RPC 2.0 PROTOCOL HANDLER
    // ==========================================

    private suspend fun handleMcpJsonRpc(body: String, endpoint: McpEndpoint): JSONObject {
        val req = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
        val id = req.opt("id")
        val jsonrpc = req.optString("jsonrpc", "2.0")
        val method = req.optString("method", "")

        val res = JSONObject().apply {
            put("jsonrpc", jsonrpc)
            if (id != null) put("id", id)
        }

        // Android automation can control the whole phone, so it refuses to connect until the user grants it in Utilities
        if (endpoint == McpEndpoint.ANDROID && method != "ping") {
            com.example.gemini.data.automation.AndroidAutomation.notReadyMessage(appContext!!)?.let { return jsonRpcError(id, -32001, it) }
        }

        when (method) {
            "initialize" -> {
                val result = JSONObject().apply {
                    put("protocolVersion", "2024-11-05")
                    if (endpoint == McpEndpoint.ANDROID) put("instructions", com.example.gemini.data.automation.AndroidAutomation.INSTRUCTIONS)
                    if (endpoint == McpEndpoint.NOTES) put("instructions", com.example.gemini.data.notes.NotesMcp.INSTRUCTIONS)
                    if (endpoint == McpEndpoint.THEME) put("instructions", com.example.gemini.theme.ThemeMcp.INSTRUCTIONS)
                    if (endpoint == McpEndpoint.ANTIGEM) put("instructions", com.example.gemini.data.plugin.AntigemMcp.INSTRUCTIONS)
                    if (endpoint == McpEndpoint.PET) put("instructions", com.example.gemini.ui.components.pet.pack.PetMcp.INSTRUCTIONS)
                    if (endpoint == McpEndpoint.EXTENSION_DEVELOPER) put("instructions", "Start with webview_extension_docs. Read developer-mcp.md and the required API references, create a draft, write files, install or update, discover tools with webview_extension_test, and inspect logs to fix failures. No app source or manual ZIP handling is needed.")
                    put("capabilities", JSONObject().apply {
                        put("tools", JSONObject())
                    })
                    put("serverInfo", JSONObject().apply {
                        put("name", endpoint.serverName)
                        put("version", "1.0.0")
                    })
                }
                res.put("result", result)
            }
            "ping" -> {
                res.put("result", JSONObject())
            }
            "tools/list" -> {
                res.put("result", JSONObject().apply {
                    put("tools", safeToolList(endpoint))
                })
            }
            "tools/call" -> {
                val params = req.optJSONObject("params") ?: JSONObject()
                val toolName = params.optString("name", "")
                val availableTools = safeToolList(endpoint)
                val toolExists = (0 until availableTools.length()).any {
                    availableTools.getJSONObject(it).getString("name") == toolName
                }
                if (!toolExists) {
                    res.put("error", JSONObject().apply {
                        put("code", -32601)
                        put("message", "Tool '$toolName' is not available on ${endpoint.serverName}")
                    })
                } else {
                    val args = params.optJSONObject("arguments") ?: JSONObject()
                    res.put("result", executeMcpToolCall(toolName, args))
                }
            }
            else -> {
                res.put("error", JSONObject().apply {
                    put("code", -32601)
                    put("message", "Method not found: $method")
                })
            }
        }
        return res
    }

    /**
     * [getMcpToolsList] must not throw: the harness reads a failed `tools/list` as a server with no tools, and
     * `tools/call` builds the same table before it can dispatch. Known optional groups are skipped by the builder;
     * this is the last resort for one that still throws.
     */
    private suspend fun safeToolList(endpoint: McpEndpoint): JSONArray =
        runCatching { getMcpToolsList(endpoint) }
            .onFailure { Log.w(TAG, "tool list for $endpoint could not be built: ${it.message}") }
            .getOrDefault(JSONArray())

    private suspend fun getMcpToolsList(endpoint: McpEndpoint): JSONArray {
        if (endpoint == McpEndpoint.EXTENSION_DEVELOPER) return com.example.gemini.ui.browser.WebViewExtensionDeveloper.tools(appContext!!)
        if (endpoint == McpEndpoint.ANDROID) return com.example.gemini.data.automation.AndroidAutomation.tools()
        if (endpoint == McpEndpoint.NOTES) return com.example.gemini.data.notes.NotesMcp.tools()
        if (endpoint == McpEndpoint.THEME) return com.example.gemini.theme.ThemeMcp.tools()
        if (endpoint == McpEndpoint.ANTIGEM) return com.example.gemini.data.plugin.AntigemMcp.tools()
        if (endpoint == McpEndpoint.PET) return com.example.gemini.ui.components.pet.pack.PetMcp.tools()
        val tools = JSONArray()
        val browserEnabled = endpoint == McpEndpoint.BROWSER
        val terminalEnabled = endpoint == McpEndpoint.TERMINAL
        val flowEnabled = endpoint == McpEndpoint.GOOGLE_FLOW

        if (browserEnabled) {
            // 1. Browser Open URL
            tools.put(JSONObject().apply {
                put("name", "browser_open_url")
                put("description", "Open a URL in the in-app WebView browser (supports localhost:port, http, https). Supports specifying desktop/web mode vs mobile mode directly. Runs in background without closing chat.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("url", JSONObject().apply {
                            put("type", "string")
                            put("description", "URL to load, e.g. http://localhost:5173 or https://example.com")
                        })
                        put("new_tab", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Whether to open in a new tab (default false)")
                        })
                        put("desktop_mode", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Open in desktop/web view mode if true, or mobile mode if false. (Optional)")
                        })
                        put("mode", JSONObject().apply {
                            put("type", "string")
                            put("description", "View mode: 'desktop' (or 'web') vs 'mobile'. (Optional)")
                        })
                        put("block", JSONObject().apply {
                            put("type", "array")
                            put("description", "What this tab should not load, to save data, memory and time on a page you only read: any of 'images', 'media', 'fonts', 'trackers'. Omit or [] to load everything (default).")
                            put("items", JSONObject().apply { put("type", "string") })
                        })
                    })
                    put("required", JSONArray().apply { put("url") })
                })
            })

            // 2. Browser Set View Mode (Desktop vs Mobile)
            tools.put(JSONObject().apply {
                put("name", "browser_set_view_mode")
                put("description", "Toggle or set mobile vs desktop/web view mode for a browser tab. Configures desktop User-Agent, screen resolution spoofing, and wide viewport.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("tab_id", JSONObject().apply {
                            put("type", "string")
                            put("description", "Optional tab ID to change view mode for (defaults to active tab)")
                        })
                        put("desktop_mode", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Set to true for desktop/web view mode, false for mobile mode. If neither mode nor desktop_mode is provided, toggles current mode.")
                        })
                        put("mode", JSONObject().apply {
                            put("type", "string")
                            put("description", "Explicit view mode string: 'desktop' (or 'web') vs 'mobile'. If omitted and desktop_mode not provided, toggles current mode.")
                        })
                    })
                })
            })

        // 2. Browser List Tabs
        tools.put(JSONObject().apply {
            put("name", "browser_list_tabs")
            put("description", "List all open browser tabs in the app with their IDs, URLs, titles, loading progress, and error counts.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject())
            })
        })

        // 3. Browser Switch Tab
        tools.put(JSONObject().apply {
            put("name", "browser_switch_tab")
            put("description", "Switch active browser tab by tab_id.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply {
                        put("type", "string")
                        put("description", "ID of the tab to make active")
                    })
                })
                put("required", JSONArray().apply { put("tab_id") })
            })
        })

        // 4. Browser Close Tab
        tools.put(JSONObject().apply {
            put("name", "browser_close_tab")
            put("description", "Close a browser tab by tab_id.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply {
                        put("type", "string")
                        put("description", "ID of the tab to close")
                    })
                })
                put("required", JSONArray().apply { put("tab_id") })
            })
        })

        // 5. Browser Screenshot
        tools.put(JSONObject().apply {
            put("name", "browser_screenshot")
            put("description", "Capture a high-res screenshot (Base64 JPEG) of the live WebView viewport or full page, even while user remains on chat screen.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply {
                        put("type", "string")
                        put("description", "Optional tab ID (defaults to active tab)")
                    })
                    put("full_page", JSONObject().apply {
                        put("type", "boolean")
                        put("description", "If true, captures the entire scrollable height")
                    })
                    put("quality", JSONObject().apply {
                        put("type", "integer")
                        put("description", "JPEG quality 10-100 (default 80)")
                    })
                })
            })
        })

        // 6. Browser Inspect DOM
        tools.put(JSONObject().apply {
            put("name", "browser_inspect_dom")
            put("description", "Extract structured layout tree and interactive elements (buttons, inputs, links, headings) with bounding rects and CSS selectors.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply {
                        put("type", "string")
                        put("description", "Optional tab ID (defaults to active tab)")
                    })
                })
            })
        })

        // 6b. Browser Get Page Text
        tools.put(JSONObject().apply {
            put("name", "browser_get_page_text")
            put("description", "Read the open tab as plain text (body innerText), trimmed and capped. Use it to read an article or check what a page says before acting.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply {
                        put("type", "string")
                        put("description", "Optional tab ID (defaults to active tab)")
                    })
                    put("max_chars", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Maximum characters to return (500–100000, default 20000)")
                    })
                })
            })
        })

        // 6c. Browser Find
        tools.put(JSONObject().apply {
            put("name", "browser_find")
            put("description", "Find elements by CSS selector or by visible text. Returns tag, text, a CSS selector, href and page coordinates for each match — look before you click.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply {
                        put("type", "string")
                        put("description", "Optional tab ID (defaults to active tab)")
                    })
                    put("query", JSONObject().apply {
                        put("type", "string")
                        put("description", "Text to look for (case-insensitive). Ignored when selector is given.")
                    })
                    put("selector", JSONObject().apply {
                        put("type", "string")
                        put("description", "Optional CSS selector, e.g. 'a.pricing' or 'button[type=submit]'")
                    })
                    put("limit", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Maximum matches (1–100, default 20)")
                    })
                })
            })
        })

        // 6d. Browser Read Page
        tools.put(JSONObject().apply {
            put("name", "browser_read_page")
            put("description", "Read the open page as an agent outline: URL, title, headings, readable text, and every interactive element tagged with a ref ([data-agent-ref=\"ref_3\"]). Use those refs as the selector for browser_interact or browser_form_input.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply {
                        put("type", "string")
                        put("description", "Optional tab ID (defaults to active tab)")
                    })
                    put("max_chars", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Maximum text characters to return (1000–60000, default 12000)")
                    })
                })
            })
        })

        // 6e. Browser Form Input
        tools.put(JSONObject().apply {
            put("name", "browser_form_input")
            put("description", "Fill one input, textarea or select and optionally submit its form. Target it with a CSS selector or with the ref from browser_read_page, e.g. '[data-agent-ref=\"ref_4\"]'.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("selector", JSONObject().apply {
                        put("type", "string")
                        put("description", "CSS selector, or '[data-agent-ref=\"ref_N\"]' from browser_read_page")
                    })
                    put("value", JSONObject().apply {
                        put("type", "string")
                        put("description", "Value to set; for a select, the option value or its visible text")
                    })
                    put("submit", JSONObject().apply {
                        put("type", "boolean")
                        put("description", "Submit the field's form after filling (default false)")
                    })
                })
                put("required", JSONArray().apply { put("selector"); put("value") })
            })
        })

        // 6f. Browser Handle Dialog
        tools.put(JSONObject().apply {
            put("name", "browser_handle_dialog")
            put("description", "Answer a JavaScript alert/confirm/prompt that is waiting on an agent-driven tab (accept true/false, and text for a prompt). If no dialog is open it says so.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("accept", JSONObject().apply {
                        put("type", "boolean")
                        put("description", "true = OK/confirm, false = Cancel (default true)")
                    })
                    put("text", JSONObject().apply {
                        put("type", "string")
                        put("description", "Answer text for a prompt")
                    })
                })
            })
        })

        // 6g. Browser Batch
        tools.put(JSONObject().apply {
            put("name", "browser_batch")
            put("description", "Run several browser steps in one call, in order: click, fill, scroll, get_page_text, read_page, handle_dialog. Each step reports ok and a short result; stop_on_error (default true) stops at the first failure.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("stop_on_error", JSONObject().apply { put("type", "boolean") })
                    put("actions", JSONObject().apply {
                        put("type", "array")
                        put("items", JSONObject().apply {
                            put("type", "object")
                            put("properties", JSONObject().apply {
                                put("action", JSONObject().apply {
                                    put("type", "string")
                                    put("enum", JSONArray().apply {
                                        put("click"); put("fill"); put("scroll")
                                        put("get_page_text"); put("read_page"); put("handle_dialog")
                                    })
                                })
                                put("selector", JSONObject().apply { put("type", "string") })
                                put("x", JSONObject().apply { put("type", "number") })
                                put("y", JSONObject().apply { put("type", "number") })
                                put("value", JSONObject().apply { put("type", "string") })
                                put("submit", JSONObject().apply { put("type", "boolean") })
                                put("dx", JSONObject().apply { put("type", "integer") })
                                put("dy", JSONObject().apply { put("type", "integer") })
                                put("max_chars", JSONObject().apply { put("type", "integer") })
                                put("accept", JSONObject().apply { put("type", "boolean") })
                                put("text", JSONObject().apply { put("type", "string") })
                            })
                            put("required", JSONArray().apply { put("action") })
                        })
                    })
                })
                put("required", JSONArray().apply { put("actions") })
            })
        })

        // 6h. Browser Lock
        tools.put(JSONObject().apply {
            put("name", "browser_lock")
            put("description", "Take the tab for the agent (locked=true) so the user cannot interact while it works, or release it (locked=false). Shows the working overlay in the browser.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("locked", JSONObject().apply { put("type", "boolean") })
                })
                put("required", JSONArray().apply { put("locked") })
            })
        })

        // 6i. Browser Computer
        tools.put(JSONObject().apply {
            put("name", "browser_computer")
            put("description", "One vision-style entry point: screenshot, click a point, type into the focused field, or scroll. Coordinates are CSS pixels (as browser_read_page reports).")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("action", JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray().apply {
                            put("screenshot"); put("click"); put("type"); put("scroll")
                        })
                    })
                    put("x", JSONObject().apply { put("type", "number") })
                    put("y", JSONObject().apply { put("type", "number") })
                    put("text", JSONObject().apply { put("type", "string") })
                    put("dx", JSONObject().apply { put("type", "integer") })
                    put("dy", JSONObject().apply { put("type", "integer") })
                    put("full_page", JSONObject().apply { put("type", "boolean") })
                    put("quality", JSONObject().apply { put("type", "integer") })
                })
                put("required", JSONArray().apply { put("action") })
            })
        })

        // 7. Browser Interact
        tools.put(JSONObject().apply {
            put("name", "browser_interact")
            put("description", "Perform UI actions on the browser page: click an element, type text into inputs, or scroll.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("action", JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray().apply {
                            put("click")
                            put("type")
                            put("scroll")
                        })
                    })
                    put("selector", JSONObject().apply {
                        put("type", "string")
                        put("description", "CSS selector of target element")
                    })
                    put("x", JSONObject().apply { put("type", "number"); put("description", "X coordinate for click") })
                    put("y", JSONObject().apply { put("type", "number"); put("description", "Y coordinate for click") })
                    put("text", JSONObject().apply { put("type", "string"); put("description", "Text to type") })
                    put("clear_first", JSONObject().apply { put("type", "boolean"); put("description", "Clear input before typing") })
                    put("dx", JSONObject().apply { put("type", "integer"); put("description", "Horizontal scroll offset") })
                    put("dy", JSONObject().apply { put("type", "integer"); put("description", "Vertical scroll offset") })
                })
                put("required", JSONArray().apply { put("action") })
            })
        })

        // 7b. Browser Upload File
        tools.put(JSONObject().apply {
            put("name", "browser_upload_file")
            put("description", "Upload local files to the page like a person picking them in a file dialog: taps the page's upload button or file input with a real touch and hands the files to the site's own file chooser, with no picker shown. Omit selector/x/y when the page has a single file input. For drag-and-drop-only areas it falls back to dropping the files (up to 25 MiB). Check the page afterwards (e.g. browser_screenshot) to confirm the site accepted them.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("file_paths", JSONObject().apply {
                        put("type", "array"); put("items", JSONObject().put("type", "string"))
                        put("description", "1–20 local files: absolute, ~/... or relative to the terminal home; inside the terminal home or /sdcard")
                    })
                    put("selector", JSONObject().apply { put("type", "string"); put("description", "CSS selector of the upload button, its <label> or the <input type=file> (hidden inputs work)") })
                    put("x", JSONObject().apply { put("type", "number"); put("description", "Instead of selector: X of the upload button in CSS pixels (as browser_inspect_dom reports)") })
                    put("y", JSONObject().apply { put("type", "number"); put("description", "Y of the upload button in CSS pixels") })
                    put("method", JSONObject().apply {
                        put("type", "string"); put("enum", JSONArray().put("auto").put("chooser").put("drop"))
                        put("description", "auto (default): file chooser, else in-page fallback; chooser: only the real file chooser; drop: only build the files in the page (drag-and-drop areas)")
                    })
                    put("timeout_seconds", JSONObject().apply { put("type", "integer"); put("description", "How long to wait for the page to open its file chooser (1–30, default 10)") })
                })
                put("required", JSONArray().apply { put("file_paths") })
            })
        })

        // 8. Browser Evaluate JS
        tools.put(JSONObject().apply {
            put("name", "browser_eval_js")
            put("description", "Execute arbitrary JavaScript inside the WebView and return the result.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("script", JSONObject().apply { put("type", "string"); put("description", "JavaScript to execute") })
                })
                put("required", JSONArray().apply { put("script") })
            })
        })

        // 9. Browser Logs
        tools.put(JSONObject().apply {
            put("name", "browser_get_console_logs")
            put("description", "Get real-time console.log, console.error, and network failure diagnostics from the webview.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("tab_id", JSONObject().apply { put("type", "string") })
                    put("level", JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray().apply { put("ALL"); put("ERROR"); put("WARN"); put("LOG"); put("INFO") })
                    })
                    put("limit", JSONObject().apply { put("type", "integer") })
                })
            })
        })
    }

    if (terminalEnabled) {
            // 10. Terminal List Sessions
            tools.put(JSONObject().apply {
                put("name", "terminal_list_sessions")
                put("description", "List all active in-app terminal sessions (tmux windows & local PTYs) with their paths and status.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject())
                })
            })

            // 11. Terminal Send Command
            tools.put(JSONObject().apply {
                put("name", "terminal_send_command")
                put("description", "Send a command (e.g. npm run dev, git status) or control key (Ctrl+C) to a live in-app terminal session.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("session_id", JSONObject().apply { put("type", "string"); put("description", "Session ID or name") })
                        put("command", JSONObject().apply { put("type", "string"); put("description", "Command line to execute") })
                        put("control_key", JSONObject().apply { put("type", "string"); put("description", "Optional control key (e.g. CTRL+C, CTRL+D, ENTER)") })
                        put("append_enter", JSONObject().apply { put("type", "boolean"); put("description", "Append Enter key (default true)") })
                    })
                })
            })

            // 12. Terminal Read Output
            tools.put(JSONObject().apply {
                put("name", "terminal_read_output")
                put("description", "Read terminal output from a live in-app terminal session. Supports structured 'last_command' mode (returns last executed command, running status, and its direct output) or 'raw' mode (returns full raw transcript).")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("session_id", JSONObject().apply { put("type", "string"); put("description", "Optional session ID (defaults to active session)") })
                        put("mode", JSONObject().apply {
                            put("type", "string")
                            put("enum", JSONArray().apply { put("last_command"); put("raw") })
                            put("description", "Output mode: 'last_command' (default, returns structured JSON of last command and its output) or 'raw' (returns unparsed transcript buffer).")
                        })
                        put("lines_count", JSONObject().apply { put("type", "integer"); put("description", "Max lines to return (default 100)") })
                    })
                })
            })

            // 13. Terminal Create Session
            tools.put(JSONObject().apply {
                put("name", "terminal_create_session")
                put("description", "Create a new named terminal tab in the app.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("working_dir", JSONObject().apply { put("type", "string") })
                        put("force_shell", JSONObject().apply { put("type", "string") })
                    })
                })
            })

            // 14. Terminal Kill Process
            tools.put(JSONObject().apply {
                put("name", "terminal_kill_process")
                put("description", "Send a termination signal (SIGINT/Ctrl+C, SIGTERM, or SIGKILL) to stop a running process in the terminal (e.g. npm run dev, python, long tasks).")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("session_id", JSONObject().apply { put("type", "string"); put("description", "Session ID or name") })
                        put("signal", JSONObject().apply {
                            put("type", "string")
                            put("enum", JSONArray().apply { put("SIGINT"); put("SIGTERM"); put("SIGKILL"); put("CTRL+C") })
                            put("description", "Signal to send (default SIGINT / Ctrl+C)")
                        })
                    })
                })
            })

            // 15. Terminal Close Session
            tools.put(JSONObject().apply {
                put("name", "terminal_close_session")
                put("description", "Close and destroy an entire terminal session tab.")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("session_id", JSONObject().apply { put("type", "string"); put("description", "Session ID to close") })
                    })
                    put("required", JSONArray().apply { put("session_id") })
                })
            })
        }

        if (flowEnabled) {
            // The extension host needs a Node.js binary and a live host process; without them `tools()` throws.
            // Letting that escape failed the *whole* list, so the harness saw a server with no tools at all, and
            // `tools/call` started from the same table and failed too ("Node.js is required in the local terminal
            // to run browser extensions" on every tools/list). One optional group that cannot start is skipped.
            runCatching {
                val extensionTools = com.example.gemini.ui.browser.BrowserExtensionManager.instance.tools("google-flow")
                for (i in 0 until extensionTools.length()) {
                    val tool = extensionTools.getJSONObject(i)
                    if (tool.optString("name").startsWith("flow_")) tools.put(tool)
                }
            }.onFailure { Log.w(TAG, "google-flow extension tools unavailable: ${it.message}") }
        }

        return tools
    }

    private suspend fun executeMcpToolCall(toolName: String, args: JSONObject): JSONObject {
        if (toolName.startsWith("webview_extension_")) return com.example.gemini.ui.browser.WebViewExtensionDeveloper.call(appContext!!, toolName, args)
        if (toolName.startsWith("android_")) return com.example.gemini.data.automation.AndroidAutomation.call(appContext!!, toolName, args)
        if (toolName.startsWith("notes_")) return com.example.gemini.data.notes.NotesMcp.call(appContext!!, toolName, args)
        if (toolName.startsWith("theme_")) return com.example.gemini.theme.ThemeMcp.call(appContext!!, toolName, args)
        if (toolName.startsWith("antigem_")) return com.example.gemini.data.plugin.AntigemMcp.call(appContext!!, toolName, args)
        if (toolName.startsWith("pet_")) return com.example.gemini.ui.components.pet.pack.PetMcp.call(appContext!!, toolName, args)

        if (toolName.startsWith("flow_")) {
            return com.example.gemini.ui.browser.BrowserExtensionManager.instance.callTool("google-flow", toolName, args)
        }

        val bManager = BrowserSessionManager.instance
        val tBridge = LocalTerminalBridge.instance
        val content = JSONArray()

        try {
            when (toolName) {
                "browser_open_url" -> {
                    val url = args.optString("url", "")
                    val newTab = args.optBoolean("new_tab", false)
                    val desktopMode = when {
                        args.has("desktop_mode") -> args.optBoolean("desktop_mode")
                        args.has("mode") -> {
                            val m = args.optString("mode", "").lowercase()
                            m == "desktop" || m == "web"
                        }
                        else -> null
                    }
                    // P4 egress: an agent may only point the browser at http(s); anything else is refused.
                    if (ExternalLinks.policy.check(url, LinkOrigin.AgentCard) is LinkDecision.Refuse) {
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", "Refused to open non-http(s) URL: $url")
                        })
                    } else {
                        val blockMask = try {
                            com.example.gemini.ui.browser.ResourceBlocker.parse(args.opt("block"))
                        } catch (e: IllegalArgumentException) {
                            -1
                        }
                        if (blockMask < 0) {
                            content.put(JSONObject().apply {
                                put("type", "text")
                                put("text", "Invalid block value. Use a list of: images, media, fonts, trackers (or [] for everything).")
                            })
                        } else {
                            val tab = bManager.openUrl(url, newTab = newTab, desktopMode = desktopMode)
                            bManager.setResourceBlocking(tab, blockMask)
                            if (blockMask != 0) bManager.reloadTab(tab.id)
                            bManager.waitForPageLoad(tab.id, 5000)
                            val modeStr = if (tab.isDesktopMode) "desktop" else "mobile"
                            val blockStr = if (blockMask == 0) "" else " [blocked: ${com.example.gemini.ui.browser.ResourceBlocker.describe(blockMask)}]"
                            content.put(JSONObject().apply {
                                put("type", "text")
                                put("text", "Opened $url in tab ${tab.id} ('${tab.title}') [viewMode: $modeStr]$blockStr")
                            })
                        }
                    }
                }
                "browser_set_view_mode" -> {
                    val tabId = args.optString("tab_id", "").ifBlank { null }
                    val tab = bManager.getTab(tabId)
                    if (tab == null) {
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", "No active browser tab found")
                        })
                    } else {
                        val enableDesktop = when {
                            args.has("desktop_mode") -> args.optBoolean("desktop_mode")
                            args.has("mode") -> {
                                val m = args.optString("mode", "").lowercase()
                                m == "desktop" || m == "web"
                            }
                            else -> !tab.isDesktopMode
                        }
                        bManager.setDesktopMode(tab, enableDesktop)
                        val modeStr = if (enableDesktop) "desktop" else "mobile"
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", "Switched tab ${tab.id} to $modeStr mode (URL: ${tab.url})")
                        })
                    }
                }
                "browser_list_tabs" -> {
                    val tabs = bManager.listTabsJson()
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", tabs.toString(2))
                    })
                }
                "browser_switch_tab" -> {
                    val tabId = args.optString("tab_id", "")
                    val ok = bManager.switchTab(tabId)
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", if (ok) "Switched to tab $tabId" else "Tab $tabId not found")
                    })
                }
                "browser_close_tab" -> {
                    val tabId = args.optString("tab_id", "")
                    val ok = bManager.closeTab(tabId)
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", if (ok) "Closed tab $tabId" else "Tab $tabId not found")
                    })
                }
                "browser_screenshot" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val fullPage = args.optBoolean("full_page", false)
                    val quality = args.optInt("quality", 80)
                    val res = bManager.captureScreenshotBase64(tabId, fullPage, quality)
                    if (res.isSuccess) {
                        val base64Data = res.getOrNull()!!.removePrefix("data:image/jpeg;base64,")
                        content.put(JSONObject().apply {
                            put("type", "image")
                            put("data", base64Data)
                            put("mimeType", "image/jpeg")
                        })
                    } else {
                        return JSONObject().apply {
                            put("isError", true)
                            put("content", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", "Screenshot failed: ${res.exceptionOrNull()?.message}")
                                })
                            })
                        }
                    }
                }
                "browser_inspect_dom" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val res = bManager.inspectDom(tabId)
                    if (res.isSuccess) {
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", res.getOrNull()!!.toString(2))
                        })
                    } else {
                        return JSONObject().apply {
                            put("isError", true)
                            put("content", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", "Inspect DOM failed: ${res.exceptionOrNull()?.message}")
                                })
                            })
                        }
                    }
                }
                "browser_get_page_text" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val res = bManager.pageText(tabId, args.optInt("max_chars", 20000))
                    if (res.isSuccess) {
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", res.getOrNull().orEmpty())
                        })
                    } else {
                        return JSONObject().apply {
                            put("isError", true)
                            put("content", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", "Could not read the page: ${res.exceptionOrNull()?.message}")
                                })
                            })
                        }
                    }
                }
                "browser_find" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val res = bManager.findElements(
                        tabId = tabId,
                        query = args.optString("query", ""),
                        selector = args.optString("selector").ifBlank { null },
                        limit = args.optInt("limit", 20)
                    )
                    if (res.isSuccess) {
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", res.getOrNull()!!.toString(2))
                        })
                    } else {
                        return JSONObject().apply {
                            put("isError", true)
                            put("content", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", "Find failed: ${res.exceptionOrNull()?.message}")
                                })
                            })
                        }
                    }
                }
                "browser_read_page" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val res = bManager.readPage(tabId, args.optInt("max_chars", 12000))
                    if (res.isSuccess) {
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", res.getOrNull()!!.toString(2))
                        })
                    } else {
                        return JSONObject().apply {
                            put("isError", true)
                            put("content", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", "Could not read the page: ${res.exceptionOrNull()?.message}")
                                })
                            })
                        }
                    }
                }
                "browser_form_input" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val res = bManager.fillField(
                        tabId = tabId,
                        selector = args.optString("selector"),
                        value = args.optString("value", ""),
                        submit = args.optBoolean("submit", false)
                    )
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put(
                            "text",
                            if (res.isSuccess) "Filled ${res.getOrNull()!!.optString("tag")}${if (res.getOrNull()!!.optBoolean("submitted")) " and submitted the form" else ""}"
                            else "Fill failed: ${res.exceptionOrNull()?.message}"
                        )
                    })
                }
                "browser_handle_dialog" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val pending = bManager.currentDialog(tabId)
                    if (pending == null) {
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", "No JavaScript dialog is open.")
                        })
                    } else {
                        val accepted = bManager.answerDialog(
                            tabId = tabId,
                            accept = args.optBoolean("accept", true),
                            text = args.optString("text").ifBlank { null }
                        )
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", "Answered ${pending.optString("type")} with ${if (args.optBoolean("accept", true)) "accept" else "cancel"}: ${pending.optString("message").take(160)}")
                        })
                    }
                }
                "browser_lock" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val locked = args.optBoolean("locked", true)
                    val ok = bManager.setAgentLocked(tabId, locked)
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", if (ok) (if (locked) "Tab locked for the agent." else "Tab released to the user.") else "Tab not found")
                    })
                }
                "browser_batch" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val stopOnError = args.optBoolean("stop_on_error", true)
                    val steps = args.optJSONArray("actions") ?: JSONArray()
                    val results = JSONArray()
                    for (i in 0 until steps.length()) {
                        val step = steps.optJSONObject(i) ?: continue
                        val name = step.optString("action")
                        var ok = true
                        var text = ""
                        when (name) {
                            "click" -> {
                                val r = bManager.clickElement(
                                    tabId,
                                    step.optString("selector").ifBlank { null },
                                    if (step.has("x")) step.optDouble("x").toFloat() else null,
                                    if (step.has("y")) step.optDouble("y").toFloat() else null
                                )
                                ok = r.isSuccess
                                text = if (ok) "clicked" else (r.exceptionOrNull()?.message ?: "click failed")
                            }
                            "fill" -> {
                                val r = bManager.fillField(
                                    tabId,
                                    step.optString("selector"),
                                    step.optString("value", ""),
                                    step.optBoolean("submit", false)
                                )
                                ok = r.isSuccess
                                text = if (ok) "filled" else (r.exceptionOrNull()?.message ?: "fill failed")
                            }
                            "scroll" -> {
                                val r = bManager.scrollPage(
                                    tabId,
                                    step.optInt("dx", 0),
                                    step.optInt("dy", 0),
                                    step.optString("selector").ifBlank { null }
                                )
                                ok = r.isSuccess
                                text = if (ok) "scrolled" else (r.exceptionOrNull()?.message ?: "scroll failed")
                            }
                            "get_page_text" -> {
                                val r = bManager.pageText(tabId, step.optInt("max_chars", 20000))
                                ok = r.isSuccess
                                text = if (ok) r.getOrNull().orEmpty().take(2000) else (r.exceptionOrNull()?.message ?: "read failed")
                            }
                            "read_page" -> {
                                val r = bManager.readPage(tabId, step.optInt("max_chars", 12000))
                                ok = r.isSuccess
                                text = if (ok) r.getOrNull()!!.toString() else (r.exceptionOrNull()?.message ?: "read failed")
                            }
                            "handle_dialog" -> {
                                ok = bManager.answerDialog(
                                    tabId,
                                    step.optBoolean("accept", true),
                                    step.optString("text").ifBlank { null }
                                )
                                text = if (ok) "answered" else "no dialog open"
                                if (!ok) ok = true // nothing to answer is not a failed step
                            }
                            else -> { ok = false; text = "unknown action: $name" }
                        }
                        results.put(JSONObject().apply {
                            put("action", name)
                            put("ok", ok)
                            put("result", text)
                        })
                        if (!ok && stopOnError) break
                    }
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", results.toString(2))
                    })
                }
                "browser_computer" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    when (args.optString("action")) {
                        "screenshot" -> {
                            val res = bManager.captureScreenshotBase64(
                                tabId,
                                args.optBoolean("full_page", false),
                                args.optInt("quality", 80)
                            )
                            if (res.isSuccess) {
                                content.put(JSONObject().apply {
                                    put("type", "image")
                                    put("data", res.getOrNull()!!.removePrefix("data:image/jpeg;base64,"))
                                    put("mimeType", "image/jpeg")
                                })
                            } else {
                                return JSONObject().apply {
                                    put("isError", true)
                                    put("content", JSONArray().apply {
                                        put(JSONObject().apply {
                                            put("type", "text")
                                            put("text", "Screenshot failed: ${res.exceptionOrNull()?.message}")
                                        })
                                    })
                                }
                            }
                        }
                        "click" -> {
                            val r = bManager.clickElement(
                                tabId,
                                selector = args.optString("selector").ifBlank { null },
                                x = args.optDouble("x", Double.NaN).takeIf { !it.isNaN() }?.toFloat(),
                                y = args.optDouble("y", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
                            )
                            content.put(JSONObject().apply {
                                put("type", "text")
                                put("text", if (r.isSuccess) "Clicked" else "Click failed: ${r.exceptionOrNull()?.message}")
                            })
                        }
                        "type" -> {
                            val x = args.optDouble("x", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
                            val y = args.optDouble("y", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
                            if (x != null && y != null) bManager.clickElement(tabId, null, x, y)
                            val r = bManager.typeIntoFocus(tabId, args.optString("text", ""))
                            content.put(JSONObject().apply {
                                put("type", "text")
                                put("text", if (r.isSuccess && r.getOrNull() == true) "Typed into the focused field" else "Typing failed: ${r.exceptionOrNull()?.message ?: "no focused field"}")
                            })
                        }
                        "scroll" -> {
                            val r = bManager.scrollPage(tabId, args.optInt("dx", 0), args.optInt("dy", 0), null)
                            content.put(JSONObject().apply {
                                put("type", "text")
                                put("text", if (r.isSuccess) "Scrolled" else "Scroll failed: ${r.exceptionOrNull()?.message}")
                            })
                        }
                        else -> content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", "Unknown action; use screenshot, click, type or scroll")
                        })
                    }
                }
                "browser_interact" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val action = args.optString("action", "")
                    val selector = args.optString("selector").ifBlank { null }
                    when (action) {
                        "click" -> {
                            val x = if (args.has("x")) args.optDouble("x").toFloat() else null
                            val y = if (args.has("y")) args.optDouble("y").toFloat() else null
                            val res = bManager.clickElement(tabId, selector, x, y)
                            content.put(JSONObject().apply {
                                put("type", "text")
                                put("text", if (res.isSuccess) "Clicked successfully" else "Click failed: ${res.exceptionOrNull()?.message}")
                            })
                        }
                        "type" -> {
                            val text = args.optString("text", "")
                            val clearFirst = args.optBoolean("clear_first", false)
                            val res = bManager.typeText(tabId, selector ?: "input", text, clearFirst)
                            content.put(JSONObject().apply {
                                put("type", "text")
                                put("text", if (res.isSuccess) "Typed text successfully" else "Type failed: ${res.exceptionOrNull()?.message}")
                            })
                        }
                        "scroll" -> {
                            val dx = args.optInt("dx", 0)
                            val dy = args.optInt("dy", 0)
                            val res = bManager.scrollPage(tabId, dx, dy, selector)
                            content.put(JSONObject().apply {
                                put("type", "text")
                                put("text", if (res.isSuccess) "Scrolled successfully" else "Scroll failed: ${res.exceptionOrNull()?.message}")
                            })
                        }
                    }
                }
                "browser_upload_file" -> {
                    val paths = args.optJSONArray("file_paths")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                    val res = bManager.uploadFiles(
                        args.optString("tab_id").ifBlank { null }, paths, args.optString("selector").ifBlank { null },
                        if (args.has("x")) args.optDouble("x").toFloat() else null, if (args.has("y")) args.optDouble("y").toFloat() else null,
                        method = args.optString("method").ifBlank { "auto" },
                        timeoutMs = args.optInt("timeout_seconds", 10).coerceIn(1, 30) * 1000L
                    )
                    if (res.isFailure) return JSONObject().apply {
                        put("isError", true)
                        put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "Upload failed: ${res.exceptionOrNull()?.message}")))
                    }
                    content.put(JSONObject().put("type", "text").put("text", res.getOrThrow().toString(2)))
                }
                "browser_eval_js" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val script = args.optString("script", "")
                    val res = bManager.evaluateJs(tabId, script)
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", if (res.isSuccess) res.getOrNull() ?: "null" else "Error: ${res.exceptionOrNull()?.message}")
                    })
                }
                "browser_get_console_logs" -> {
                    val tabId = args.optString("tab_id").ifBlank { null }
                    val level = args.optString("level").ifBlank { null }
                    val limit = args.optInt("limit", 100)
                    val logs = bManager.getConsoleLogs(tabId, level, limit)
                    val netErrors = bManager.getNetworkErrors(tabId, limit)
                    val out = JSONObject().apply {
                        put("consoleLogs", JSONArray().apply { logs.forEach { put(it.toJsonObject()) } })
                        put("networkErrors", JSONArray().apply { netErrors.forEach { put(it.toJsonObject()) } })
                    }
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", out.toString(2))
                    })
                }
                "terminal_list_sessions" -> {
                    val sessions = tBridge.listSessionsJson()
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", sessions.toString(2))
                    })
                }
                "terminal_send_command" -> {
                    val sessionId = args.optString("session_id").ifBlank { null }
                    val command = args.optString("command", "")
                    val ctrlKey = args.optString("control_key").ifBlank { null }
                    val appendEnter = args.optBoolean("append_enter", true)

                    if (!ctrlKey.isNullOrBlank()) {
                        val res = tBridge.sendControlKey(sessionId, ctrlKey)
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", if (res.isSuccess) "Sent control key $ctrlKey" else "Failed: ${res.exceptionOrNull()?.message}")
                        })
                    } else {
                        val res = tBridge.sendCommand(sessionId, command, appendEnter)
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", if (res.isSuccess) "Sent command to terminal" else "Failed: ${res.exceptionOrNull()?.message}")
                        })
                    }
                }
                "terminal_kill_process" -> {
                    val sessionId = args.optString("session_id").ifBlank { null }
                    val signal = args.optString("signal", "SIGINT")
                    val res = tBridge.killProcess(sessionId, signal)
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", if (res.isSuccess) "Sent $signal to terminate running process" else "Failed to kill process: ${res.exceptionOrNull()?.message}")
                    })
                }
                "terminal_close_session" -> {
                    val sessionId = args.optString("session_id", "")
                    val res = tBridge.closeSession(sessionId)
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", if (res.isSuccess) "Closed terminal session $sessionId" else "Failed to close session: ${res.exceptionOrNull()?.message}")
                    })
                }
                "terminal_read_output" -> {
                    val sessionId = args.optString("session_id").ifBlank { null }
                    val linesCount = args.optInt("lines_count", 100)
                    val mode = args.optString("mode", "last_command")
                    if (mode == "raw") {
                        val res = tBridge.readTranscript(sessionId, linesCount)
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", if (res.isSuccess) res.getOrNull() ?: "" else "Error: ${res.exceptionOrNull()?.message}")
                        })
                    } else {
                        val res = tBridge.getLastExecution(sessionId, linesCount)
                        content.put(JSONObject().apply {
                            put("type", "text")
                            put("text", if (res.isSuccess) res.getOrNull()!!.toString(2) else "Error: ${res.exceptionOrNull()?.message}")
                        })
                    }
                }
                "terminal_create_session" -> {
                    val workingDir = args.optString("working_dir").ifBlank { null }
                    val forceShell = args.optString("force_shell").ifBlank { null }
                    val res = tBridge.createSession(workingDir, forceShell)
                    content.put(JSONObject().apply {
                        put("type", "text")
                        put("text", if (res.isSuccess) res.getOrNull()!!.toJsonObject().toString(2) else "Error: ${res.exceptionOrNull()?.message}")
                    })
                }
                else -> {
                    return JSONObject().apply {
                        put("isError", true)
                        put("content", JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", "text")
                                put("text", "Unknown tool: $toolName")
                            })
                        })
                    }
                }
            }
        } catch (e: Exception) {
            return JSONObject().apply {
                put("isError", true)
                put("content", JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "text")
                        put("text", "Tool execution error: ${e.message}")
                    })
                })
            }
        }

        return JSONObject().apply {
            put("content", content)
        }
    }

    // ==========================================
    // REST API HANDLERS
    // ==========================================

    private suspend fun handleBrowserRest(
        subPath: String,
        httpMethod: String,
        body: String,
        query: String,
        out: OutputStream
    ) {
        val bManager = BrowserSessionManager.instance
        val bodyJson = try { JSONObject(body) } catch (_: Exception) { JSONObject() }

        when (subPath) {
            "tabs" -> {
                sendResponse(out, 200, "application/json", bManager.listTabsJson().toString())
            }
            "open" -> {
                val url = bodyJson.optString("url", "")
                val newTab = bodyJson.optBoolean("new_tab", false)
                // P4 egress: only http(s) may be opened through the browser API.
                if (ExternalLinks.policy.check(url, LinkOrigin.AgentCard) is LinkDecision.Refuse) {
                    sendResponse(out, 400, "application/json", """{"error":"Refused non-http(s) url"}""")
                    return
                }
                val tab = withContext(Dispatchers.Main) {
                    val previous = bManager.getActiveTab()?.id
                    val target = bodyJson.optString("tab_id").ifBlank { null }
                    if (target != null && bManager.tabs.none { it.id == target }) throw IllegalArgumentException("Tab not found: $target")
                    bManager.openUrl(url, tabId = target, newTab = newTab, desktopMode = if (bodyJson.has("desktop")) bodyJson.optBoolean("desktop") else null).also {
                        if (!bodyJson.optBoolean("active", true) && previous != null) bManager.switchTab(previous)
                    }
                }
                sendResponse(out, 200, "application/json", tab.toSummaryJson().toString())
            }
            "update" -> {
                val response = withContext(Dispatchers.Main) {
                    val tab = bManager.tabs.firstOrNull { it.id == bodyJson.optString("tab_id") } ?: throw IllegalArgumentException("Tab not found")
                    if (bodyJson.has("url")) {
                        val newUrl = bodyJson.getString("url")
                        // P4 egress: only http(s) may be opened through the browser API.
                        if (ExternalLinks.policy.check(newUrl, LinkOrigin.AgentCard) is LinkDecision.Refuse) {
                            throw IllegalArgumentException("Refused non-http(s) url")
                        }
                        bManager.openUrl(newUrl, tabId = tab.id)
                    }
                    if (bodyJson.optBoolean("active")) bManager.switchTab(tab.id)
                    tab.toSummaryJson()
                }
                sendResponse(out, 200, "application/json", response.toString())
            }
            "devtools" -> {
                val tab = withContext(Dispatchers.Main) {
                    val found = bManager.tabs.firstOrNull { it.id == bodyJson.optString("tab_id") } ?: throw IllegalArgumentException("Tab not found")
                    android.webkit.WebView.setWebContentsDebuggingEnabled(true)
                    if (found.webView == null) bManager.ensureWebViewAttached(appContext!!, found, false)
                    found
                }
                bManager.evaluateJs(tab.id, "window.__antigemTabId=${JSONObject.quote(tab.id)}").getOrThrow()
                sendResponse(out, 200, "application/json", JSONObject().put("socket", "webview_devtools_remote_${android.os.Process.myPid()}").toString())
            }
            "zoom" -> {
                withContext(Dispatchers.Main) {
                    val tab = bManager.tabs.firstOrNull { it.id == bodyJson.optString("tab_id") } ?: throw IllegalArgumentException("Tab not found")
                    val view = tab.webView ?: throw IllegalStateException("Tab has no WebView")
                    val current = runCatching { JSONObject(bManager.evaluateJs(tab.id, "JSON.stringify({scale:window.visualViewport?.scale||1})").getOrThrow()).getDouble("scale") }.getOrDefault(1.0)
                    view.zoomBy((bodyJson.optDouble("factor", 1.0) / current).toFloat().coerceIn(0.01f, 100f))
                }
                sendResponse(out, 200, "application/json", "{\"success\":true}")
            }
            "automation" -> {
                val tab = withContext(Dispatchers.Main) {
                    val found = bManager.tabs.firstOrNull { it.id == bodyJson.optString("tab_id") } ?: throw IllegalArgumentException("Tab not found")
                    com.example.gemini.ui.browser.BrowserAutomationController.update(found, bodyJson.optString("owner"),
                        if (bodyJson.has("busy")) bodyJson.optBoolean("busy") else null,
                        if (bodyJson.has("locked")) bodyJson.optBoolean("locked") else null)
                    found
                }
                bodyJson.optJSONObject("tap")?.let { tap ->
                    bManager.dispatchTap(tab.id, tap.getDouble("fx").toFloat(), tap.getDouble("fy").toFloat()).getOrThrow()
                }
                sendResponse(out, 200, "application/json", "{\"success\":true}")
            }
            "media/frame", "media/info" -> {
                val file = File(bodyJson.getString("path"))
                require(file.isFile) { "Media file not found" }
                val retriever = android.media.MediaMetadataRetriever()
                val result = try {
                    retriever.setDataSource(file.absolutePath)
                    val duration = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (subPath == "media/info") JSONObject().put("duration", duration / 1000.0)
                    else {
                        val atMs = (if (bodyJson.has("at_seconds")) (bodyJson.getDouble("at_seconds") * 1000).toLong() else duration - 50).coerceIn(0, maxOf(0, duration - 1))
                        val bitmap = retriever.getFrameAtTime(atMs * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST) ?: throw IllegalStateException("Could not extract video frame")
                        val target = File(file.parentFile, "frame_${file.nameWithoutExtension}_${atMs}.png")
                        try { target.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } finally { bitmap.recycle() }
                        JSONObject().put("path", target.absolutePath)
                    }
                } finally { retriever.release() }
                sendResponse(out, 200, "application/json", result.toString())
            }
            "screenshot" -> {
                val tabId = bodyJson.optString("tab_id").ifBlank { null }
                val fullPage = bodyJson.optBoolean("full_page", false)
                val quality = bodyJson.optInt("quality", 80)
                val res = bManager.captureScreenshotBase64(tabId, fullPage, quality)
                if (res.isSuccess) {
                    val json = JSONObject().apply {
                        put("success", true)
                        put("image", res.getOrNull())
                    }
                    sendResponse(out, 200, "application/json", json.toString())
                } else {
                    sendResponse(out, 500, "application/json", "{\"error\": \"${res.exceptionOrNull()?.message}\"}")
                }
            }
            "inspect" -> {
                val tabId = bodyJson.optString("tab_id").ifBlank { null }
                val res = bManager.inspectDom(tabId)
                if (res.isSuccess) {
                    sendResponse(out, 200, "application/json", res.getOrNull()!!.toString())
                } else {
                    sendResponse(out, 500, "application/json", "{\"error\": \"${res.exceptionOrNull()?.message}\"}")
                }
            }
            "interact" -> {
                val tabId = bodyJson.optString("tab_id").ifBlank { null }
                val action = bodyJson.optString("action", "")
                val selector = bodyJson.optString("selector").ifBlank { null }
                when (action) {
                    "click" -> {
                        val x = if (bodyJson.has("x")) bodyJson.optDouble("x").toFloat() else null
                        val y = if (bodyJson.has("y")) bodyJson.optDouble("y").toFloat() else null
                        val res = bManager.clickElement(tabId, selector, x, y)
                        sendResponse(out, if (res.isSuccess) 200 else 500, "application/json", "{\"success\": ${res.isSuccess}}")
                    }
                    "type" -> {
                        val text = bodyJson.optString("text", "")
                        val clear = bodyJson.optBoolean("clear_first", false)
                        val res = bManager.typeText(tabId, selector ?: "input", text, clear)
                        sendResponse(out, if (res.isSuccess) 200 else 500, "application/json", "{\"success\": ${res.isSuccess}}")
                    }
                    "scroll" -> {
                        val dx = bodyJson.optInt("dx", 0)
                        val dy = bodyJson.optInt("dy", 0)
                        val res = bManager.scrollPage(tabId, dx, dy, selector)
                        sendResponse(out, if (res.isSuccess) 200 else 500, "application/json", "{\"success\": ${res.isSuccess}}")
                    }
                    else -> {
                        sendResponse(out, 400, "application/json", "{\"error\": \"Invalid action\"}")
                    }
                }
            }
            "logs" -> {
                val tabId = bodyJson.optString("tab_id").ifBlank { null }
                val level = bodyJson.optString("level").ifBlank { null }
                val logs = bManager.getConsoleLogs(tabId, level)
                val netErrors = bManager.getNetworkErrors(tabId)
                val res = JSONObject().apply {
                    put("consoleLogs", JSONArray().apply { logs.forEach { put(it.toJsonObject()) } })
                    put("networkErrors", JSONArray().apply { netErrors.forEach { put(it.toJsonObject()) } })
                }
                sendResponse(out, 200, "application/json", res.toString())
            }
            "eval" -> {
                val tabId = bodyJson.optString("tab_id").ifBlank { null }
                val script = bodyJson.optString("script", "")
                val res = bManager.evaluateJs(tabId, script)
                if (res.isSuccess) {
                    val raw = res.getOrNull().orEmpty()
                    val responseJson = JSONObject().apply {
                        put("success", true)
                        put("result", raw)
                    }
                    sendResponse(out, 200, "application/json", responseJson.toString())
                } else {
                    sendResponse(out, 500, "application/json", JSONObject().apply {
                        put("success", false)
                        put("error", res.exceptionOrNull()?.message ?: "evaluateJs failed")
                    }.toString())
                }
            }
            "tap" -> {
                val tabId = bodyJson.optString("tab_id").ifBlank { null }
                val x = bodyJson.optDouble("x", 0.0).toFloat()
                val y = bodyJson.optDouble("y", 0.0).toFloat()
                val tab = if (tabId.isNullOrBlank()) bManager.getActiveTab() else bManager.tabs.find { it.id == tabId }
                val wv = tab?.webView
                val res = if (wv != null && wv.width > 0 && wv.height > 0) {
                    val fx = if (x > 1f) (x / wv.width).coerceIn(0f, 1f) else x.coerceIn(0f, 1f)
                    val fy = if (y > 1f) (y / wv.height).coerceIn(0f, 1f) else y.coerceIn(0f, 1f)
                    bManager.dispatchTap(tabId, fx, fy)
                } else {
                    bManager.dispatchTap(tabId, x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
                }
                sendResponse(out, if (res.isSuccess) 200 else 500, "application/json", JSONObject().apply {
                    put("success", res.isSuccess)
                    if (res.isFailure) put("error", res.exceptionOrNull()?.message)
                }.toString())
            }
            "upload" -> {
                // chrome.antigem.uploadFiles from extensions; paths were checked by the extension host
                val paths = bodyJson.optJSONArray("file_paths")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                val res = bManager.uploadFiles(
                    bodyJson.optString("tab_id").ifBlank { null }, paths, bodyJson.optString("selector").ifBlank { null },
                    fx = if (bodyJson.has("fx")) bodyJson.getDouble("fx").toFloat() else null,
                    fy = if (bodyJson.has("fy")) bodyJson.getDouble("fy").toFloat() else null,
                    method = bodyJson.optString("method").ifBlank { "auto" },
                    timeoutMs = bodyJson.optLong("timeout_ms", 10_000).coerceIn(1_000, 30_000)
                )
                sendResponse(out, if (res.isSuccess) 200 else 400, "application/json",
                    (res.getOrNull()?.put("success", true) ?: JSONObject().put("success", false).put("error", res.exceptionOrNull()?.message)).toString())
            }
            "key" -> {
                val tabId = bodyJson.optString("tab_id").ifBlank { null }
                val key = bodyJson.optString("key", "")
                val keyCode = when (key.uppercase()) {
                    "ENTER", "RETURN" -> KeyEvent.KEYCODE_ENTER
                    "ESCAPE", "ESC" -> KeyEvent.KEYCODE_ESCAPE
                    "BACKSPACE" -> KeyEvent.KEYCODE_DEL
                    "TAB" -> KeyEvent.KEYCODE_TAB
                    "SPACE" -> KeyEvent.KEYCODE_SPACE
                    else -> bodyJson.optInt("code", KeyEvent.KEYCODE_UNKNOWN)
                }
                val res = if (keyCode != KeyEvent.KEYCODE_UNKNOWN) {
                    bManager.dispatchKey(tabId, keyCode)
                } else {
                    Result.failure(Exception("Unknown key: $key"))
                }
                sendResponse(out, if (res.isSuccess) 200 else 500, "application/json", JSONObject().apply {
                    put("success", res.isSuccess)
                    if (res.isFailure) put("error", res.exceptionOrNull()?.message)
                }.toString())
            }
            "close" -> {
                val tabId = bodyJson.optString("tab_id", "")
                val closed = withContext(Dispatchers.Main) { if (tabId.isNotBlank()) bManager.closeTab(tabId) else false }
                sendResponse(out, if (closed) 200 else 404, "application/json", JSONObject().apply {
                    put("success", closed)
                }.toString())
            }
            "cookies" -> {
                val url = bodyJson.optString("url", "")
                if (url.isBlank()) {
                    sendResponse(out, 400, "application/json", "{\"error\": \"url is required\"}")
                } else {
                    val cookieMgr = android.webkit.CookieManager.getInstance()
                    if (httpMethod == "POST" && bodyJson.has("cookie")) {
                        val cookieStr = bodyJson.optString("cookie")
                        cookieMgr.setCookie(url, cookieStr)
                        cookieMgr.flush()
                        sendResponse(out, 200, "application/json", "{\"success\": true}")
                    } else {
                        val cookies = cookieMgr.getCookie(url) ?: ""
                        sendResponse(out, 200, "application/json", JSONObject().apply {
                            put("cookies", cookies)
                        }.toString())
                    }
                }
            }
            "extensions" -> {
                val extMgr = com.example.gemini.ui.browser.BrowserExtensionManager.instance
                val list = extMgr.loadExtensions()
                val arr = JSONArray()
                for (ext in list) {
                    arr.put(ext.toJsonObject())
                }
                val res = JSONObject().apply {
                    put("success", true)
                    put("extensions", arr)
                }
                sendResponse(out, 200, "application/json", res.toString())
            }
            "extensions/refresh" -> {
                val manager = com.example.gemini.ui.browser.BrowserExtensionManager.instance
                manager.refreshExtensions()
                sendResponse(out, 200, "application/json", "{\"success\":true}")
            }
            "extensions/rename" -> {
                val extension = com.example.gemini.ui.browser.BrowserExtensionManager.instance.renameFolder(
                    bodyJson.getString("id"), bodyJson.getString("folder_name")
                )
                sendResponse(out, 200, "application/json", extension.toJsonObject().toString())
            }
            "extensions/install" -> {
                // The IDE bridge checks the ZIP is in the terminal home or shared storage, unpacks and installs it
                val extension = com.example.gemini.ui.browser.BrowserExtensionManager.instance.installDraft(
                    null, bodyJson.getString("zip_path"), bodyJson.getString("folder_name"),
                    bodyJson.optString("update_id").takeIf { it.isNotBlank() }
                )
                sendResponse(out, 200, "application/json", extension.toJsonObject().toString())
            }
            "extensions/toggle" -> {
                val extMgr = com.example.gemini.ui.browser.BrowserExtensionManager.instance
                val id = bodyJson.optString("id", "")
                val enabled = bodyJson.optBoolean("enabled", true)
                if (id.isNotBlank()) {
                    extMgr.setEnabled(id, enabled)
                    sendResponse(out, 200, "application/json", "{\"success\": true}")
                } else {
                    sendResponse(out, 400, "application/json", "{\"error\": \"Extension id required\"}")
                }
            }
            "extensions/reload" -> {
                val extMgr = com.example.gemini.ui.browser.BrowserExtensionManager.instance
                val id = bodyJson.optString("id", "")
                extMgr.reload(id)
                sendResponse(out, 200, "application/json", "{\"success\": true}")
            }
            else -> {
                sendResponse(out, 404, "application/json", "{\"error\": \"Unknown browser API\"}")
            }
        }
    }

    private suspend fun handleTerminalRest(
        subPath: String,
        httpMethod: String,
        body: String,
        query: String,
        out: OutputStream
    ) {
        val tBridge = LocalTerminalBridge.instance
        val bodyJson = try { JSONObject(body) } catch (_: Exception) { JSONObject() }

        when (subPath) {
            "sessions" -> {
                sendResponse(out, 200, "application/json", tBridge.listSessionsJson().toString())
            }
            "send" -> {
                val sessionId = bodyJson.optString("session_id").ifBlank { null }
                val cmd = bodyJson.optString("command", "")
                val ctrlKey = bodyJson.optString("control_key").ifBlank { null }
                val appendEnter = bodyJson.optBoolean("append_enter", true)

                val res = if (!ctrlKey.isNullOrBlank()) {
                    tBridge.sendControlKey(sessionId, ctrlKey)
                } else {
                    tBridge.sendCommand(sessionId, cmd, appendEnter)
                }
                sendResponse(out, if (res.isSuccess) 200 else 500, "application/json", "{\"success\": ${res.isSuccess}}")
            }
            "read" -> {
                val sessionId = bodyJson.optString("session_id").ifBlank { null }
                val lines = bodyJson.optInt("lines_count", 100)
                val mode = bodyJson.optString("mode", "last_command")
                if (mode == "raw") {
                    val res = tBridge.readTranscript(sessionId, lines)
                    if (res.isSuccess) {
                        val json = JSONObject().apply {
                            put("success", true)
                            put("transcript", res.getOrNull())
                        }
                        sendResponse(out, 200, "application/json", json.toString())
                    } else {
                        sendResponse(out, 500, "application/json", "{\"error\": \"${res.exceptionOrNull()?.message}\"}")
                    }
                } else {
                    val res = tBridge.getLastExecution(sessionId, lines)
                    if (res.isSuccess) {
                        val json = JSONObject().apply {
                            put("success", true)
                            put("execution", res.getOrNull())
                        }
                        sendResponse(out, 200, "application/json", json.toString())
                    } else {
                        sendResponse(out, 500, "application/json", "{\"error\": \"${res.exceptionOrNull()?.message}\"}")
                    }
                }
            }
            "create" -> {
                val workingDir = bodyJson.optString("working_dir").ifBlank { null }
                val forceShell = bodyJson.optString("force_shell").ifBlank { null }
                val res = tBridge.createSession(workingDir, forceShell)
                if (res.isSuccess) {
                    sendResponse(out, 200, "application/json", res.getOrNull()!!.toJsonObject().toString())
                } else {
                    sendResponse(out, 500, "application/json", "{\"error\": \"${res.exceptionOrNull()?.message}\"}")
                }
            }
            else -> {
                sendResponse(out, 404, "application/json", "{\"error\": \"Unknown terminal API\"}")
            }
        }
    }

    // ==========================================
    // CHAT CHANNEL
    // ==========================================

    /** The chat token is valid, and was minted for this launch. */
    private fun chatTokenMatches(provided: String?): Boolean =
        !provided.isNullOrBlank() && chatKey.isNotEmpty() && provided == chatKey

    /**
     * The local chat channel: a message can be sent from Termux with curl and the transcript read back.
     *
     *   POST /chat  {"text": "..."}
     *     -> 200 {"ok":true,"conversationId":"<id>","messageId":"<id>"}
     *   GET /chat/{conversationId}?last=50
     *     -> 200 {"ok":true,"conversationId":"<id>","messages":[
     *              {"role":"user","text":"...","createdAt":1690000000000}, ...]}    newest last, `last` defaults to 50
     *
     * Errors keep the bridge's shape, `{"error":"..."}`, with 400 (bad body), 401 (bad token), 404 (a conversation
     * that is not the open one), 405 (wrong method), 409 (nothing open / not the shared store) and 503 (chat never
     * loaded).
     *
     * Auth: the chat token is the authorisation for this channel. [handleClient] skips the device-id check for
     * `/chat*` only when this header already matches the per-launch [chatKey], and the check below repeats it
     * before any store access, so an unauthenticated caller can never write to the chat.
     *
     * This is the channel, not the agent: no model turn is run from here. Phase 6 (the orchestrator runner) is
     * where a message becomes execution — a message appended here only shows up in the conversation.
     *
     * It lands in the shared in-memory store, so a reload of the chat from the hub drops it until phase 6 also
     * writes it to the transcript the agent owns.
     */
    private suspend fun handleOrchChannel(
        path: String,
        method: String,
        body: String,
        headers: Map<String, String>,
        out: OutputStream
    ) {
        if (!chatTokenMatches(headers["x-chat-token"])) {
            Log.w(TAG, "Blocked unauthorized orch request to $path (missing or invalid X-Chat-Token header)")
            sendResponse(out, 401, "application/json", JSONObject().put("error", "Unauthorized: Invalid or missing X-Chat-Token header").toString())
            return
        }
        val ctx = appContext
        if (ctx == null) {
            sendResponse(out, 503, "application/json", JSONObject().put("error", "App context not available").toString())
            return
        }
        if (!LocalEnvironmentManager.isUbuntuInstalled(ctx)) {
            sendResponse(out, 503, "application/json", JSONObject().put("error", "Ubuntu container is not installed; orch cannot run").toString())
            return
        }

        if (path == "/orch/board") {
            if (method != "GET") {
                sendResponse(out, 405, "application/json", JSONObject().put("error", "Use GET /orch/board").toString(), allow = "GET, OPTIONS")
                return
            }
            when (val board = com.example.gemini.data.orch.OrchTaskRepository.board(ctx)) {
                is com.example.gemini.data.orch.OrchResult.Ok -> {
                    // A caller asking for the board is also the cheapest moment to say that a task is
                    // waiting for a verdict; the notifier remembers what it has already announced.
                    com.example.gemini.data.orch.OrchReviewNotifier.notifyNew(ctx, board.value.tasks)
                    val document = JSONObject().apply {
                        put("generatedAt", board.value.generatedAt)
                        put("tasks", JSONArray().apply {
                            board.value.tasks.forEach { row ->
                                put(JSONObject().apply {
                                    put("id", row.id)
                                    put("state", row.state)
                                    put("goal", row.goal)
                                    put("owner", row.owner)
                                    put("lane", row.lane)
                                    put("ageSeconds", row.ageSeconds)
                                    put("budgetLeftSeconds", row.budgetLeftSeconds)
                                    put("reportPath", row.reportPath)
                                    put("ciRunId", row.ciRunId)
                                    put("verdict", row.verdict)
                                })
                            }
                        })
                    }
                    sendResponse(out, 200, "application/json", document.toString())
                }
                is com.example.gemini.data.orch.OrchResult.Refused -> {
                    sendResponse(out, 503, "application/json", JSONObject().put("error", "orch board refused: ${board.message.take(500)}").toString())
                }
                is com.example.gemini.data.orch.OrchResult.Unavailable -> {
                    sendResponse(out, 503, "application/json", JSONObject().put("error", board.reason.take(500)).toString())
                }
            }
            return
        }

        if (path == "/orch/verdict") {
            if (method != "POST") {
                sendResponse(out, 405, "application/json", JSONObject().put("error", "Use POST /orch/verdict").toString(), allow = "POST, OPTIONS")
                return
            }
            val json = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
            val id = json.optString("id").trim()
            val verdict = json.optString("verdict").trim().uppercase()
            val reasonInput = json.optString("reason").trim()
            val ciRunId = json.optString("ciRunId").trim()
            if (id.isEmpty()) {
                sendResponse(out, 400, "application/json", JSONObject().put("error", "Missing id").toString())
                return
            }
            if (verdict != "PASS" && verdict != "FAIL") {
                sendResponse(out, 400, "application/json", JSONObject().put("error", "verdict must be PASS or FAIL").toString())
                return
            }
            val reason = if (reasonInput.isNotEmpty()) reasonInput else if (verdict == "PASS") "PASS from the phone" else ""
            if (verdict == "FAIL" && reason.isEmpty()) {
                sendResponse(out, 400, "application/json", JSONObject().put("error", "reason is required for FAIL").toString())
                return
            }
            if (ciRunId.isNotEmpty()) {
                // The ci run id is recorded first: orch refuses PASS (exit 4) when the record carries none, and the
                // phone must not send a verdict the protocol will reject for a reason it could have fixed.
                when (val recorded = com.example.gemini.data.orch.OrchTaskRepository.recordCi(ctx, id, ciRunId)) {
                    is com.example.gemini.data.orch.OrchResult.Ok -> Unit
                    is com.example.gemini.data.orch.OrchResult.Refused -> {
                        sendResponse(out, 409, "application/json", JSONObject().put("error", "orch ci refused: ${recorded.message.take(500)}").toString())
                        return
                    }
                    is com.example.gemini.data.orch.OrchResult.Unavailable -> {
                        sendResponse(out, 503, "application/json", JSONObject().put("error", recorded.reason.take(500)).toString())
                        return
                    }
                }
            }
            when (val outcome = com.example.gemini.data.orch.OrchTaskRepository.verdict(ctx, id, verdict, reason)) {
                is com.example.gemini.data.orch.OrchResult.Ok ->
                    sendResponse(out, 200, "application/json", JSONObject().put("ok", true).put("summary", outcome.value).toString())
                is com.example.gemini.data.orch.OrchResult.Refused ->
                    sendResponse(out, 409, "application/json", JSONObject().put("ok", false).put("error", outcome.message.take(500)).toString())
                is com.example.gemini.data.orch.OrchResult.Unavailable ->
                    sendResponse(out, 503, "application/json", JSONObject().put("error", outcome.reason.take(500)).toString())
            }
            return
        }

        sendResponse(out, 404, "application/json", JSONObject().put("error", "Not Found").toString())
    }

    private fun handleChatChannel(
        path: String,
        method: String,
        body: String,
        query: String,
        headers: Map<String, String>,
        out: OutputStream
    ) {
        if (!chatTokenMatches(headers["x-chat-token"])) {
            Log.w(TAG, "Blocked unauthorized chat request to $path (missing or invalid X-Chat-Token header)")
            sendResponse(out, 401, "application/json", JSONObject().put("error", "Unauthorized: Invalid or missing X-Chat-Token header").toString())
            return
        }
        val store = com.example.gemini.data.agent.ChatSessionStore.current()
        if (store == null) {
            sendResponse(out, 503, "application/json", JSONObject().put("error", "Chat is not loaded yet: open the app once").toString())
            return
        }

        if (path == "/chat") {
            if (method != "POST") {
                sendResponse(out, 405, "application/json", JSONObject().put("error", "Use POST /chat with {\"text\": \"...\"}").toString(), allow = "POST, OPTIONS")
                return
            }
            val text = runCatching { JSONObject(body).optString("text") }.getOrNull()?.trim().orEmpty()
            if (text.isEmpty()) {
                sendResponse(out, 400, "application/json", JSONObject().put("error", "Missing or empty \"text\"").toString())
                return
            }
            val conversation = store.currentConversation.value
            if (conversation == null) {
                sendResponse(out, 409, "application/json", JSONObject().put("error", "No conversation is open: open one in the app first").toString())
                return
            }
            // The shared store is the conversation the chat screen renders. Claude/Hermes/OpenCode/DSH keep their
            // transcripts in their own backends, so writing here would be invisible; phase 6 routes those.
            if (conversation.agent != com.example.gemini.domain.model.AgentKind.AGY) {
                sendResponse(out, 409, "application/json", JSONObject().put("error", "The open conversation belongs to ${conversation.agent}; the chat channel writes the shared store only (phase 6)").toString())
                return
            }
            val message = store.appendUserMessage(text)
            if (message == null) {
                sendResponse(out, 409, "application/json", JSONObject().put("error", "No conversation is open: open one in the app first").toString())
                return
            }
            Log.i(TAG, "chat channel: appended user message ${message.id} to conversation ${conversation.id}")
            sendResponse(out, 200, "application/json", JSONObject().apply {
                put("ok", true)
                put("conversationId", conversation.id)
                put("messageId", message.id)
            }.toString())
            return
        }

        // GET /chat/{conversationId}: only the conversation the store holds in memory can be read back.
        if (method != "GET") {
            sendResponse(out, 405, "application/json", JSONObject().put("error", "Use GET /chat/{conversationId}?last=N").toString(), allow = "GET, OPTIONS")
            return
        }
        val conversationId = path.removePrefix("/chat/").trim('/')
        val conversation = store.currentConversation.value
        if (conversationId.isEmpty() || conversation == null || conversation.id != conversationId) {
            sendResponse(out, 404, "application/json", JSONObject().put("error", "No conversation open with id \"$conversationId\"").toString())
            return
        }
        val last = query.split("&").firstOrNull { it.startsWith("last=") }
            ?.substringAfter("=")?.toIntOrNull()?.coerceIn(1, 500) ?: 50
        val messages = JSONArray()
        // The transcript as a client should see it: the context the app injects as a user message is not
        // something the caller wrote, and the assistant's thought/tool markers are internal notes. Both used to
        // come back on every read, so a token holder could read the user's own instructions.
        for (message in store.messages.value
            .filter { it.conversationId == conversationId }
            .filterNot { it.content.trimStart().startsWith("<antigem-expansion") }
            .takeLast(last)) {
            val text = chatVisibleText(message.content)
            if (text.isEmpty()) continue
            messages.put(JSONObject().apply {
                put("role", message.role.name.lowercase())
                put("text", text)
                put("createdAt", message.createdAt)
            })
        }
        sendResponse(out, 200, "application/json", JSONObject().apply {
            put("ok", true)
            put("conversationId", conversationId)
            put("messages", messages)
        }.toString())
    }

    /** Strips the assistant's internal markers (`<!-- thought:1 -->`, `<!-- tool_call:2 -->`) and the blank runs they leave. */
    private fun chatVisibleText(content: String): String =
        content
            .replace(Regex("<!--\\s*(?:thought|tool_call|tool_result)\\s*:[^>]*-->"), " ")
            .replace(Regex("[ \\t]+\\n"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
}
