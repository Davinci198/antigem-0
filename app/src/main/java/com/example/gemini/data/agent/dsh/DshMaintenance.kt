package com.example.gemini.data.agent.dsh

import android.content.Context
import com.example.gemini.data.remote.AndroidLocalBridgeServer
import com.example.gemini.data.remote.PromptExpansion
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * The maintenance the Settings screen offers: rewriting the rows the plugin depends on, and clearing the sessions that
 * only ever existed as an empty shell.
 *
 * All of it is plain file work inside the container's rootfs, so neither the harness nor the terminal has to run for it.
 */
object DshMaintenance {

    /** Background work that must outlive one screen tap (the guest rename call). */
    private val ioScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )

    fun rootfs(context: Context): File = File(context.filesDir, "ubuntu")

    fun sdkPatchFile(context: Context): File =
        File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles/sdk/cordis.patch.yml")

    /** The profile the harness web page boots. Its providers belong to the page; only our MCP rows are written. */
    fun webPatchFile(context: Context): File =
        File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles/web/cordis.patch.yml")

    /**
     * The port the bridge is listening on right now, or null when it is not running.
     *
     * [AndroidLocalBridgeServer.boundPort] starts at the default before anything binds, so the number
     * alone proves nothing: a row written from it would point at a port nobody serves. Call this off the
     * main thread — it opens a TCP connection.
     */
    fun liveBridgePort(): Int? {
        val port = AndroidLocalBridgeServer.instance.boundPort
        if (port <= 0) return null
        return runCatching {
            java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 400) }
            port
        }.getOrNull()
    }

    fun pluginDir(context: Context): File =
        File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles/sdk/node_modules/@local/dsh-antigem")

    /**
     * The providers DSH itself has declared, from every patch layer: the home patch, the profile
     * the web page edits and the profile the chat boots. This is the web -> native direction: a
     * provider added in the page's Models UI is written into the web patch and must be selectable
     * from the native picker too. Later layers win for fields an earlier layer left unset.
     */
    internal fun declaredProviders(context: Context): List<DshConfigParser.DeclaredProvider> {
        val home = DshGuestPaths.DSH_HOME.trimStart('/')
        val patches = listOf("", "/profiles/web", "/profiles/sdk").map { suffix ->
            File(rootfs(context), home + suffix + "/cordis.patch.yml")
        }
        val out = linkedMapOf<String, DshConfigParser.DeclaredProvider>()
        patches.filter { it.isFile }.forEach { file ->
            runCatching {
                DshConfigParser.llmProviders(file.readText())
            }.onSuccess { declared ->
                declared.forEach { provider ->
                    val previous = out[provider.id]
                    out[provider.id] = provider.copy(
                        apiKeyEnv = provider.apiKeyEnv ?: previous?.apiKeyEnv,
                        api = provider.api ?: previous?.api,
                        baseUrl = provider.baseUrl ?: previous?.baseUrl,
                        models = provider.models.ifEmpty { previous?.models.orEmpty() },
                    )
                }
            }
        }
        return out.values.toList()
    }

    /**
     * Rewrites the `antigem-mcp-*` rows in both profile patches from what the app can see right now.
     *
     * [port] is the port the bridge is actually listening on ([liveBridgePort], or the caller's probe).
     * Null means "not running": nothing is written, because a row pointing at a guessed port is worse
     * than no row. A missing patch file is created — on a fresh install neither profile has one yet, and
     * refusing to write was why a new web profile booted with no MCP rows at all.
     *
     * Returns what it did, for the screen.
     */
    fun rewriteRows(context: Context, port: Int? = liveBridgePort()): String {
        listOf(sdkPatchFile(context), webPatchFile(context)).forEach { file ->
            DshProfilePatch.migrateRemovedConfigKeys(file)
        }
        val prefs = DshPreferences(context)
        val enabled = DshGuestEnvironment.enabledServers(context)
        val custom = prefs.customMcpServers().filter { !it.disabled }
        // Nothing is left to declare: that is a decision, not a stopped bridge, so the rows go even when no port is
        // known. Asking for the port first meant "turn every server off" silently left the old rows in place while
        // the switch on screen showed off (the harness then still booted the servers).
        if (enabled.isEmpty() && custom.isEmpty()) {
            var removed = false
            listOf(sdkPatchFile(context), webPatchFile(context)).forEach { file ->
                if (DshProfilePatch.removeRows(file)) removed = true
            }
            if (removed) {
                DshSessionOwner.pageHarnessRestartPending = DshWebServer.isRunning() || DshWebServer.isStarting()
                DshSessionOwner.notifyMcpRowsChanged("every server is off")
            }
            return if (removed) {
                "Every server is off: removed the app's MCP rows from both profiles."
            } else {
                "Every server is off: there were no rows left to remove."
            }
        }
        if (port == null || port <= 0) return "The bridge is not listening, so the rows were left alone."
        val env = DshGuestEnvironment.of(context, prefs.fullAccessNow())
        val rows = DshProfilePatch.mcpClients(
            port = port,
            deviceId = env["ANTIGEM_DEVICE_ID"],
            bridgeKey = env["ANTIGEM_BRIDGE_TOKEN"],
            enabledServers = DshGuestEnvironment.enabledServers(context),
            custom = prefs.customMcpServers(),
        )
        // Every server is off: this is a decision, not a stopped bridge, so the old rows are removed instead of
        // left behind. A session that kept them booted eight MCP clients that could not answer, and the harness
        // handshake timed out before the chat could start.
        if (rows.isBlank()) {
            var removed = false
            listOf(sdkPatchFile(context), webPatchFile(context)).forEach { file ->
                if (DshProfilePatch.removeRows(file)) removed = true
            }
            if (removed) DshSessionOwner.pageHarnessRestartPending = true
            return "Every server is off: removed the app's MCP rows from both profiles."
        }
        var changed = false
        listOf(sdkPatchFile(context), webPatchFile(context)).forEach { file ->
            if (DshProfilePatch.applyRows(file, rows)) changed = true
        }
        // The live chat booted with the previous rows; tools are registered at boot, so it has to let go too.
        if (changed) DshSessionOwner.notifyMcpRowsChanged("the rows were rewritten")
        // A harness that is already up read the old rows; it picks the new ones up on its next restart. Nothing
        // running means the next boot reads the file anyway, and setting the flag would only make that boot
        // restart itself a second after its URL appeared.
        if (changed) DshSessionOwner.pageHarnessRestartPending = DshWebServer.isRunning() || DshWebServer.isStarting()
        val count = rows.lines().count { it.trimStart().startsWith("- id: antigem-mcp-") }
        return "Rewrote $count row(s) in the sdk and web profiles for port $port."
    }

    /**
     * Declares the route chosen in Settings in the SDK profile patch, using the same writer the
     * chat host uses at session boot. This is how the native provider picker reaches DSH without
     * the bridge's `/api/dsh/config` endpoint. Returns a short report for the screen.
     */
    /**
     * Declares [providerId] in the SDK profile (and the web one when it exists) without making it the route.
     *
     * This is what "add its key" means for a provider that is not in use yet: the harness can list its models,
     * the page shows it under Models, and choosing it later needs no second visit to Settings.
     */
    fun declareProvider(context: Context, providerId: String): String {
        val preset = DshProviderPresets.declared(providerId)?.let {
            // The installed catalogue already lists this provider's models; a `models:` list written here
            // would replace that catalogue with a single id.
            if (DshProviderPresets.catalogued(providerId)) it.copy(models = emptyList()) else it
        } ?: return "No preset for $providerId."
        val files = buildList {
            add(sdkPatchFile(context))
            webPatchFile(context).takeIf { it.isFile }?.let { add(it) }
        }
        var changed = false
        for (file in files) {
            val before = if (file.isFile) file.readText() else ""
            val after = DshProfilePatch.ensureProviders(before, listOf(preset))
            if (after == before) continue
            runCatching {
                file.parentFile?.mkdirs()
                file.writeText(if (after.endsWith("\n")) after else after + "\n")
                changed = true
            }
        }
        return if (changed) "Provider $providerId declared." else "Provider $providerId was already declared."
    }

    fun applyRoutePatch(context: Context): String {
        val file = sdkPatchFile(context)
        DshProfilePatch.migrateRemovedConfigKeys(file)
        val prefs = DshPreferences(context)
        val saved = prefs.route.value
        // A route that points a provider the installed catalogue already describes at a foreign endpoint is
        // repaired here as well as at boot, so the editor and the chat can never write the mixed route back
        // (provider opencode-go + base integrate.api.nvidia.com + key OPENCODE_GO_API_KEY -> 401).
        val repaired = DshProviderPresets.repairRoute(saved)
        if (repaired != null) {
            prefs.setRoute(repaired)
            android.util.Log.w(
                "DshMaintenance",
                "route repaired: ${saved.provider}/${saved.model} pointed at ${saved.custom?.baseUrl}; " +
                    "using the provider's own endpoint and ${repaired.model}",
            )
        }
        val route = repaired ?: saved
        if (route.provider.isBlank()) return "No provider selected; the patch was left alone."
        val preset = DshProviderPresets.declared(route.provider)
        val env = DshGuestEnvironment.of(context, prefs.fullAccessNow())
        // The sdk profile is created by the first chat. A user who picks a provider before ever chatting has no
        // file to write, and refusing meant "add a provider" silently depended on opening a chat first. Creating it
        // here is the same file the chat path writes, so the first session already reads it.
        val before = if (file.isFile) DshProfilePatch.normalizePatch(file.readText()) else ""
        // A provider the user added in the DSH page may declare an unusual key variable. Once it is
        // selected natively, keep that variable instead of inventing one from its id — otherwise the
        // rewrite would point at a key that does not exist in either the patch or DSH's store.
        val declared = declaredProviders(context).firstOrNull { it.id == route.provider }
        val keyEnv = declared?.apiKeyEnv?.takeIf { it.isNotBlank() }
            ?: if (route.custom != null) prefs.keyEnvFor(route)
            else preset?.apiKeyEnv ?: prefs.keyEnvFor(route)
        // A curated id (the two NVIDIA ones) knows its own context window and completion budget; without
        // them `llm-pi-ai` reserves the whole window for the completion.
        val suggested = DshProviderPresets.suggestionFor(route.provider, route.model)
        val after = DshProfilePatch.rewriteFor(
            existing = before,
            provider = route.provider,
            apiKeyEnv = keyEnv,
            model = route.model,
            maxTokens = route.custom?.maxTokens?.takeIf { it > 0 } ?: suggested?.maxTokens ?: DshProfilePatch.DEFAULT_MAX_TOKENS,
            contextWindow = route.custom?.contextWindow ?: suggested?.contextWindow ?: 0,
            // A custom endpoint carries its wire protocol and base URL; a preset takes DSH's own.
            api = route.custom?.api ?: preset?.api,
            baseUrl = route.custom?.baseUrl ?: preset?.baseUrl,
            // Probing rather than trusting the configured default: the bridge may not have bound yet, and a
            // row pointing at a dead port makes the harness retry it at every boot.
            mcpPort = liveBridgePort(),
            deviceId = env["ANTIGEM_DEVICE_ID"],
            bridgeKey = env["ANTIGEM_BRIDGE_TOKEN"],
            enabledServers = DshGuestEnvironment.enabledServers(context),
            customMcp = prefs.customMcpServers(),
            settings = prefs.localSettings(),
            // The per-level thinking map belongs to the model entry the plugin parses.
            reasoningEfforts = route.custom?.reasoningEfforts.orEmpty(),
        )
        var report = try {
            if (after != before) {
                file.parentFile?.mkdirs()
                file.writeText(after)
            }
            "Patch declared '${route.provider}' ($keyEnv)."
        } catch (e: Exception) {
            "Could not write the patch: ${e.message.orEmpty()}"
        }

        // The DSH web page boots the `web` profile, not `sdk`. Without this the provider chosen here is
        // invisible to the page's Models list — the user adds it natively and the page "sees nothing".
        // ensureProviders only adds rows that are missing, so a provider the page itself wrote is left alone.
        val webPatch = webPatchFile(context)
        if (webPatch.isFile) {
            // A `models:` list replaces the provider's whole catalog in `llm-pi-ai`. The web profile is the
            // one the harness page lists, so only a route its catalog cannot describe gets a model here.
            val webModels = if (DshProviderPresets.needsModelDeclaration(route.provider)) {
                listOfNotNull(route.model.takeIf { it.isNotBlank() })
            } else {
                emptyList()
            }
            val webDeclared = DshConfigParser.DeclaredProvider(
                id = route.provider,
                apiKeyEnv = keyEnv,
                api = route.custom?.api ?: preset?.api ?: declared?.api,
                baseUrl = route.custom?.baseUrl ?: preset?.baseUrl ?: declared?.baseUrl,
                models = webModels,
            )
            val beforeWeb = webPatch.readText()
            val afterWeb = DshProfilePatch.ensureProviders(
                beforeWeb,
                listOf(webDeclared),
                DshProviderPresets.budgetsFor(route.provider, webModels),
            )
            if (afterWeb != beforeWeb) {
                webPatch.writeText(if (afterWeb.endsWith("\n")) afterWeb else afterWeb + "\n")
                report += " Web profile updated."
            }
            // A harness already running read the old patch and the old key env. The page consumes this
            // on its next visit (or at boot if it is starting now), so the new route is actually visible.
            DshSessionOwner.pageHarnessRestartPending = DshWebServer.isRunning() || DshWebServer.isStarting()
        }
        return report
    }

    /**
     * Rewrites the harness's own title cache so the DSH web page stops showing `<antigem-expansion …>`
     * as a session name. The app already cleans titles in its own list; the page reads this file directly.
     *
     * Only `rows.title.val` changes — the version and sequence counters stay, so the harness does not treat
     * the row as a newer edit from another client. Empty results fall back to a readable name.
     */
    fun cleanDiskSessionTitles(context: Context, realTitles: Map<String, String>): Int {
        val dir = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/storages/session_projcache/sessions")
        if (!dir.isDirectory) return 0
        var cleaned = 0
        dir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".json") }.forEach { file ->
            val sessionId = file.name.removeSuffix(".json")
            val before = runCatching { file.readText() }.getOrNull() ?: return@forEach
            val root = runCatching { Json.parseToJsonElement(before) as? JsonObject }.getOrNull() ?: return@forEach
            val record = root["record"] as? JsonObject ?: return@forEach
            val rows = record["rows"] as? JsonObject ?: return@forEach
            val title = rows["title"] as? JsonObject ?: return@forEach
            val raw = title["val"]?.jsonPrimitive?.content ?: return@forEach
            // Revisit titles we already flattened to `[AntiGem` as well: the first pass had no
            // per-session text and left every session with the same placeholder.
            val needsFix = raw.contains("<antigem-expansion") || raw == "[AntiGem" || raw == "AntiGem chat"
            if (!needsFix) return@forEach
            // The harness's title is the hidden block plus a truncated tail. Use the first real
            // user line of this session instead, so each chat gets its own readable name.
            val fixed = realTitles[sessionId]?.take(48)?.ifBlank { null }
                ?: PromptExpansion.cleanTitle(raw).ifBlank { null }
                ?: "AntiGem chat"
            val newTitle = buildJsonObject {
                title.forEach { (key, value) -> if (key == "val") put(key, JsonPrimitive(fixed)) else put(key, value) }
            }
            val newRows = buildJsonObject { rows.forEach { (key, value) -> if (key == "title") put(key, newTitle) else put(key, value) } }
            val newRecord = buildJsonObject { record.forEach { (key, value) -> if (key == "rows") put(key, newRows) else put(key, value) } }
            val after = buildJsonObject { root.forEach { (key, value) -> if (key == "record") put(key, newRecord) else put(key, value) } }.toString()
            if (after != before && runCatching { file.writeText(after) }.isSuccess) cleaned++
        }
        return cleaned
    }

    /** True when the session folder exists in any workspace of the harness store. */
    fun sessionExistsOnDisk(context: Context, sessionId: String): Boolean {
        if (sessionId.isBlank()) return false
        val root = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/sessions")
        if (!root.isDirectory) return false
        root.listFiles().orEmpty().filter { it.isDirectory }.forEach { workspace ->
            if (File(workspace, sessionId).isDirectory) return true
        }
        return false
    }

    /**
     * Renames a stored chat. The app's own map is the durable half (the harness rewrites its cache
     * from the log), and the cache is edited too so the web page shows it until that rebuild.
     */
    fun renameSession(context: Context, sessionId: String, title: String): Boolean {
        setCustomTitle(context, sessionId, title.trim())
        // The log is the harness's source of truth for titles; the cache below is derived from it.
        // Appending is a guest call (a Node start), so it runs off the caller's thread.
        val appContext = context.applicationContext
        ioScope.launch { runCatching { DshDiskSessions.rename(appContext, sessionId, title.trim()) } }
        val file = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') +
            "/storages/session_projcache/sessions/$sessionId.json")
        if (!file.isFile) return true
        val before = runCatching { file.readText() }.getOrNull() ?: return false
        val root = runCatching { Json.parseToJsonElement(before) as? JsonObject }.getOrNull() ?: return false
        val record = root["record"] as? JsonObject ?: return false
        val rows = record["rows"] as? JsonObject ?: return false
        val old = rows["title"] as? JsonObject ?: return false
        val newTitle = buildJsonObject {
            old.forEach { (key, value) -> if (key == "val") put(key, JsonPrimitive(title)) else put(key, value) }
        }
        val newRows = buildJsonObject { rows.forEach { (key, value) -> if (key == "title") put(key, newTitle) else put(key, value) } }
        val newRecord = buildJsonObject { record.forEach { (key, value) -> if (key == "rows") put(key, newRows) else put(key, value) } }
        val after = buildJsonObject { root.forEach { (key, value) -> if (key == "record") put(key, newRecord) else put(key, value) } }.toString()
        return after != before && runCatching { file.writeText(after) }.isSuccess
    }

    /**
     * Titles the user set in the app, keyed by session id.
     *
     * The harness rebuilds its title cache from the session log, so a rename written only into the
     * cache disappears as soon as the harness touches that session. Keeping the user's choice here
     * makes it survive a rebuilt cache; [DshDiskSessions.list] applies it over the harness's value.
     */
    fun customTitles(context: Context): Map<String, String> {
        val file = File(context.filesDir, "dsh_custom_titles.json")
        if (!file.isFile) return emptyMap()
        return runCatching {
            val root = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return@runCatching emptyMap()
            root.mapNotNull { (id, value) ->
                val text = (value as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                if (text == null) null else id to text
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    /** Records (or clears, with a blank title) the user's title for one session. */
    fun setCustomTitle(context: Context, sessionId: String, title: String) {
        val file = File(context.filesDir, "dsh_custom_titles.json")
        val current = customTitles(context).toMutableMap()
        if (title.isBlank()) current.remove(sessionId) else current[sessionId] = title
        val body = buildJsonObject { current.forEach { (id, text) -> put(id, JsonPrimitive(text)) } }
        runCatching { file.writeText(body.toString()) }
    }

    /** Session ids the harness's workspace file marks as archived. */
    fun archivedSessionIds(context: Context): Set<String> {
        val file = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/storages/workspace.json")
        if (!file.isFile) return emptySet()
        return runCatching {
            val root = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return@runCatching emptySet()
            val global = root["global"] as? JsonObject ?: return@runCatching emptySet()
            val ids = global["archivedSessionIds"] as? kotlinx.serialization.json.JsonArray
                ?: return@runCatching emptySet()
            ids.mapNotNull { (it as? JsonPrimitive)?.content }.toSet()
        }.getOrDefault(emptySet())
    }

    /**
     * Marks a stored chat archived (or brings it back). The harness keeps that fact in
     * `storages/workspace.json` under `global.archivedSessionIds`, not in the session folder, so this
     * edits that one array and leaves every other key byte-for-byte as it was.
     */
    fun archiveSession(context: Context, sessionId: String, archived: Boolean): Boolean {
        if (sessionId.isBlank()) return false
        val file = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/storages/workspace.json")
        if (!file.isFile) return false
        val before = runCatching { file.readText() }.getOrNull() ?: return false
        val root = runCatching { Json.parseToJsonElement(before) as? JsonObject }.getOrNull() ?: return false
        val global = root["global"] as? JsonObject ?: return false
        val current = (global["archivedSessionIds"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content }?.toMutableSet() ?: mutableSetOf()
        if (archived) current += sessionId else current -= sessionId
        val newGlobal = buildJsonObject {
            global.forEach { (key, value) ->
                if (key != "archivedSessionIds") put(key, value)
            }
            put(
                "archivedSessionIds",
                kotlinx.serialization.json.JsonArray(current.sorted().map { JsonPrimitive(it) }),
            )
        }
        val newRoot = buildJsonObject {
            root.forEach { (key, value) -> if (key != "global") put(key, value) }
            put("global", newGlobal)
        }
        val after = newRoot.toString()
        return after != before && runCatching { file.writeText(after) }.isSuccess
    }

    /** Removes every folder of a session and its title cache; the page reload rebuilds its list. */
    fun deleteSession(context: Context, sessionId: String): Boolean {
        if (sessionId.isBlank()) return false
        setCustomTitle(context, sessionId, "")
        var removed = false
        val sessionsRoot = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/sessions")
        sessionsRoot.listFiles().orEmpty().filter { it.isDirectory }.forEach { workspace ->
            val folder = File(workspace, sessionId)
            if (folder.isDirectory && runCatching { folder.deleteRecursively() }.getOrDefault(false)) removed = true
        }
        val cache = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') +
            "/storages/session_projcache/sessions/$sessionId.json")
        if (cache.isFile && runCatching { cache.delete() }.getOrDefault(false)) removed = true
        return removed
    }

    /**
     * Removes a `session.lock` that no live harness holds.
     *
     * The store marks a session as in use with this empty file, and a harness that is killed — or stopped by the app
     * while nobody is looking at the page — leaves it behind. A stale lock is why a conversation then answers "already
     * exists" for ever and the only way past it was to start a new chat. The test is the lock itself: if it can be taken
     * exclusively, nobody owns it.
     */
    fun clearStaleSessionLock(context: Context, sessionId: String): Boolean {
        if (sessionId.isBlank()) return false
        val root = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/sessions")
        if (!root.isDirectory) return false
        var cleared = false
        root.listFiles().orEmpty().filter { it.isDirectory }.forEach { workspace ->
            val lock = File(File(workspace, sessionId), "session.lock")
            if (!lock.isFile) return@forEach
            val free = runCatching {
                java.io.RandomAccessFile(lock, "rw").use { raf ->
                    val held = raf.channel.tryLock()
                    try {
                        held != null
                    } finally {
                        runCatching { held?.release() }
                    }
                }
            }.getOrDefault(false)
            if (free && runCatching { lock.delete() }.getOrDefault(false)) cleared = true
        }
        return cleared
    }

    /**
     * Deletes session folders the harness created and never used.
     *
     * A folder with no messages is not a conversation: it appears when a session is opened and closed again, and it is
     * what makes the chat list fill with entries that all carry the same placeholder name.
     */
    suspend fun pruneEmptySessions(context: Context): Int {
        val sessions = runCatching { DshDiskSessions.list(context) }.getOrDefault(emptyList())
        val empty = sessions.filter { it.turns <= 0 && it.title.isNullOrBlank() }
        if (empty.isEmpty()) return 0
        var removed = 0
        val sessionsRoot = File(rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/sessions")
        empty.forEach { session ->
            val workspace = session.workspace?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            val candidates = buildList {
                if (workspace != null) add(File(sessionsRoot, "$workspace/${session.id}"))
                sessionsRoot.listFiles().orEmpty().forEach { add(File(it, session.id)) }
            }
            candidates.firstOrNull { it.isDirectory }?.let { dir ->
                if (runCatching { dir.deleteRecursively() }.getOrDefault(false)) removed++
            }
        }
        return removed
    }
}
