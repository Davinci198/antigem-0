package com.example.gemini.data.agent.dsh

import android.content.Context
import android.util.Log
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.data.remote.AndroidLocalBridgeServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.util.Collections.synchronizedList
import java.util.concurrent.TimeUnit

/** Where a DeepSeek Harness process runs. */
enum class DshHostKind {
    /** In-app: `dsh --profile sdk` spawned through PRoot inside the Ubuntu container. */
    PROOT,

    /** The Go bridge owns the process, so it survives the app and works in server mode. */
    BRIDGE,
}

/**
 * One selected model route for a session.
 *
 * [provider] is the name DSH resolves: `deepseek-official` reads `DEEPSEEK_API_KEY`,
 * while a custom OpenAI-compatible route is declared in `$DSH_HOME/cordis.patch.yml`
 * and reads its key from [keyEnv].
 */
data class DshModelRoute(
    val provider: String,
    val model: String,
    val apiKey: String,
    val custom: DshCustomRoute? = null,
)

/** A custom OpenAI-compatible endpoint, in the shape DSH's `llm-pi-ai` plugin expects. */
data class DshCustomRoute(
    val name: String,
    val api: String,
    val baseUrl: String,
    /** Context window and completion budget the provider's model declares; 0 keeps DSH's defaults. */
    val contextWindow: Int = 0,
    val maxTokens: Int = 0,
    /**
     * Thinking levels the model offers, mapped to the value its wire protocol expects (`high` -> `high`).
     * DSH refuses an empty map entry and an empty wire value, so both are validated before writing.
     */
    val reasoningEfforts: Map<String, String> = emptyMap(),
)

/** Everything a host needs to boot one DSH session. */
data class DshSessionRequest(
    /** App-side session id; DSH persists per workspace, so it must be unique per attempt. */
    val setupId: String,
    /** Guest workspace path, e.g. `/root/workspace/my-app`. */
    val workspace: String,
    val route: DshModelRoute,
    /** Extra environment for the guest process (provider keys, mode flags). */
    val environment: Map<String, String> = emptyMap(),
)

/** A live SDK channel: newline-delimited JSON in both directions. */
interface DshSession {
    /** Lines as they arrive from DSH. Ends when the process or stream dies. */
    val lines: Flow<String>

    /**
     * Returns once [lines] has a collector. A SharedFlow keeps no replay, so a request written before
     * anything is listening can be answered into the void — and on a warm process that answer comes in
     * a millisecond. Defaults to returning at once for channels whose stream is hot by itself.
     */
    suspend fun awaitListener() = Unit

    suspend fun send(line: String)

    suspend fun close()

    val isAlive: Boolean

    /**
     * What the harness wrote to stderr, newest last.
     *
     * DSH keeps stdout clean for the JSON-RPC frames, so every human-readable reason a
     * session failed — a rejected profile patch, an unusable provider, a bad key — lands
     * here instead. Without it a dead chat can only report "it stopped".
     */
    fun diagnostics(): List<String> = emptyList()
}

/**
 * The one seam between the app and DeepSeek Harness.
 *
 * Two hosts implement it and the backend does not care which one is active:
 *  - [ProotDshHost] spawns `dsh --profile sdk` in the Ubuntu container from the app
 *    process (always available, dies with the app);
 *  - [BridgeDshHost] asks the Go bridge to run it (survives backgrounding, and the
 *    only option in server mode).
 */
interface DshHost {
    val kind: DshHostKind

    /** Cheap preflight: is the payload installed and is this host usable right now? */
    suspend fun available(): Boolean

    suspend fun open(request: DshSessionRequest): DshSession
}

/**
 * Runs DSH inside the Ubuntu container from the app process.
 *
 * The guest environment is the contract from the harness itself: `DSH_HOME`
 * points at the harness home, `NARB_DISABLE_NATIVE_CACHE` keeps a PRoot-poisoned
 * native cache from being loaded, and `DSH_PERMISSION_MODE=workspace-write` keeps
 * in-workspace work silent while anything wider has to ask.
 *
 * The caller's own entries — the bridge port, the device id and the full-access
 * switch — are laid over this base, so the anti-Gem plugin can reach the app and
 * a user who turned full access on gets it on the next boot.
 */
class ProotDshHost(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : DshHost {

    override val kind = DshHostKind.PROOT

    /** Sessions this host still has open. The chat keeps one at a time. */
    private val open = java.util.Collections.synchronizedList(mutableListOf<DshSession>())

    /**
     * Best-effort sweep of the shell jobs a killed harness left behind.
     *
     * The SDK has no cancel method, so `stop` closes the process; a `bash` command the harness
     * started can outlive it. `pkill` is not in every guest image, so the guard keeps a missing
     * binary silent instead of turning a stop into an error.
     */
    private fun killLeftoverJobs() {
        runCatching {
            val process = LocalEnvironmentManager.startGuestProcess(
                context = context,
                guestArgv = listOf(
                    "/bin/sh",
                    "-c",
                    "command -v pkill >/dev/null 2>&1 && pkill -f -- '--profile sdk' ; true",
                ),
                guestCwd = "/root",
                environment = mapOf("DSH_HOME" to DshGuestPaths.DSH_HOME),
            )
            process.waitFor(8, TimeUnit.SECONDS)
            process.destroy()
        }.onFailure { Log.w("DshHost", "could not sweep leftover dsh jobs: ${it.message}") }
    }

    override suspend fun available(): Boolean = withContext(Dispatchers.IO) {
        val rootfs = LocalEnvironmentManager.getUbuntuRootDir(context)
        File(rootfs, DshGuestPaths.DSH_PAYLOAD).let { it.isFile || it.canExecute() } &&
            File(rootfs, DshGuestPaths.NODE_BIN).canExecute()
    }

    override suspend fun open(request: DshSessionRequest): DshSession = withContext(Dispatchers.IO) {
        writeHomeConfig(request)
        // A route that points a catalogue provider at a foreign endpoint is repaired before the boot, and
        // the profile patch is rewritten from the repaired route: the harness reads the patch, the SDK frame
        // carries the model, and both have to name the same endpoint.
        runCatching {
            val prefs = DshPreferences(context)
            if (DshProviderPresets.repairRoute(prefs.route.value) != null) {
                Log.w("DshHost", "the saved route points a catalogued provider at another endpoint; repairing it")
                DshMaintenance.applyRoutePatch(context)
            }
        }.onFailure { Log.w("DshHost", "could not repair the saved route: ${it.message}") }
        // A profile with no base/app bundle composes nothing: the harness reports its MCP rows "waiting for service:
        // tools", never answers `initialize`, and exits 0. One switch in Settings could do that, so it is repaired
        // before every spawn (the page's own profile is a separate list and was never affected).
        runCatching { DshPlugins.ensureBootable(context) }
            .onFailure { Log.w("DshHost", "could not check the sdk profile bundles: ${it.message}") }
        // The plugin's own files, so the harness lists it instead of only carrying its rows. Idempotent: a matching
        // version marker makes this a file check.
        runCatching { DshPluginInstaller.install(context) }
            .onFailure { Log.w("DshHost", "dsh-antigem plugin not installed: ${it.message}") }
        val environment = linkedMapOf(
            "NARB_DISABLE_NATIVE_CACHE" to "1",
            "DSH_HOME" to DshGuestPaths.DSH_HOME,
        )
        // The bridge port, the device id and the access switch: the same map the web page gets, so a session started on
        // either surface reaches the same tools with the same sandbox bounds.
        environment.putAll(DshGuestEnvironment.of(context, DshPreferences(context).fullAccessNow()))
        environment.putAll(request.environment)
        // DSH guests refuse an empty key variable even when the endpoint behind the
        // route wants no Authorization header at all (Kilo's free pool, a local
        // proxy). A route the harness resolves itself already has its key in the DSH
        // credential store, so nothing is injected for it: a placeholder would shadow
        // the stored value and every turn would fail as unauthorised.
        val route = DshProviderPresets.repairRoute(request.route) ?: request.route
        val keyEnv = route.custom?.let { keyEnvFor(it.name) }
            ?: presetKeyEnv(route.provider)
        val stored = DshModelCatalog(File(context.filesDir, "ubuntu")).hasStoredCredential(keyEnv) ||
            DshPreferences(context).keyFor(route.provider).isNotBlank()
        // The route's own key first, then the one saved for that provider under Providers & models.
        val typed = route.apiKey.ifBlank { DshPreferences(context).keyFor(route.provider) }
        when {
            // What the user typed in Settings wins over everything the harness may have stored.
            typed.isNotBlank() -> environment[keyEnv] = typed
            // A keyless endpoint still refuses an empty variable, so a dummy is injected only when nothing
            // is stored. In the stored case the placeholder used to shadow the real key, and every turn came
            // back 401: opencode-go answered "Invalid credential" for a key it never received.
            route.custom != null && !stored -> environment[keyEnv] = KEYLESS_PLACEHOLDER
        }

        // One chat session at a time. A turn that dies without closing its session (a timeout, a
        // cancelled turn, a route change) leaves a process behind, and every later spawn added
        // another: three of them drove the load average past 4 and a turn that used to take 6 s
        // took minutes. Reaping here, by identity, keeps the harness web GUI's own children safe,
        // which a `pkill -f 'dsh --profile sdk'` inside the guest would not.
        val reaped = synchronized(open) {
            val stale = open.toList()
            open.clear()
            stale
        }
        reaped.forEach { runCatching { it.close() } }
        if (reaped.isNotEmpty()) Log.i(TAG, "reaped ${reaped.size} leftover sdk session(s) before spawning")
        // Session folders are named after the directory the harness runs in, and proot refuses to
        // start with a working directory that does not exist inside the rootfs.
        runCatching {
            val folder = File(LocalEnvironmentManager.getUbuntuRootDir(context), request.workspace.trimStart('/'))
            folder.mkdirs()
            writeWorkspaceInstructions(folder)
        }
        val process = LocalEnvironmentManager.startGuestProcess(
            context = context,
            guestArgv = listOf(DshGuestPaths.DSH_BIN, "--profile", "sdk"),
            guestCwd = request.workspace,
            environment = environment,
        )
        Log.i(TAG, "dsh sdk spawned for ${request.workspace}")
        ProcessDshSession(process, scope) { killLeftoverJobs() }.also { synchronized(open) { open.add(it) } }
    }

    /**
     * Writes the workspace instructions the harness reads on every session.
     *
     * The container has no sandbox around the tools — `unshare` fails under proot — and a model that
     * reads an empty `ls -a` as a refusal starts apologising for a restriction that does not exist and
     * answers from a guess instead of the command's real output. Rewritten each start so an edit inside
     * the rootfs cannot lose it.
     */
    private fun writeWorkspaceInstructions(folder: File) {
        runCatching {
            val file = File(folder, "AGENTS.md")
            if (file.isFile && file.readText() == WORKSPACE_INSTRUCTIONS) return
            file.writeText(WORKSPACE_INSTRUCTIONS)
            Log.i(TAG, "wrote the workspace instructions into ${folder.name}")
        }
    }

    /**
     * Makes the harness able to boot, and nothing more.
     *
     * A route DSH already declares needs no file at all: provider, model and profile
     * patch are the harness's own, the key comes from its credential store, and the
     * per-session provider/model arrive in the `initialize` frame. Writing a
     * `settings.yaml` here used to be harmless, but the harness *imports* that file
     * into the profile's patch and keeps whatever it finds — which is how a bridge
     * gateway ended up pinned in the `sdk` profile long after the bridge moved ports.
     * So settings.yaml is only written for a route that genuinely needs a custom
     * endpoint, and an empty top-level array is written otherwise.
     */
    private fun writeHomeConfig(request: DshSessionRequest) {
        val home = File(LocalEnvironmentManager.getUbuntuRootDir(context), DshGuestPaths.DSH_HOME.removePrefix("/"))
        home.mkdirs()
        // DSH 0.3 rejects config keys written by 0.2.x settings; strip them from home + profiles before we
        // rewrite the sdk/web patches below.
        val migrated = DshProfilePatch.migrateRemovedConfigKeysInHome(home)
        if (migrated.isNotEmpty()) {
            Log.i(TAG, "removed DSH 0.3-incompatible keys from ${migrated.joinToString()}")
        }
        // The same repair the spawn applies below: a route that a catalogue provider owns must not write a
        // settings.yaml naming the foreign endpoint, or the harness imports it over the profile patch.
        val route = DshProviderPresets.repairRoute(request.route) ?: request.route
        val custom = route.custom
        val settings = File(home, "settings.yaml")
        if (custom == null) {
            // A leftover file would be imported over the profile patch on the next boot.
            if (settings.exists()) settings.delete()
        } else {
            // Home layer must never carry an `llm-pi-ai` block: DSH imports settings.yaml into the
            // profile that boots (including `web`), which overrides the provider the harness UI edits.
            // Only the route's default model is kept here; the provider itself is declared in the
            // sdk/web profile patches (see below). A marker-free file written by an older build is
            // migrated away by dropping the block on this write.
            settings.writeText(
                buildString {
                    appendLine("agent-default-model:")
                    appendLine("  provider: ${route.provider}")
                    appendLine("  model: ${yamlQuote(route.model)}")
                },
            )
        }

        // A release that reads nothing else from this file still requires a
        // top-level array: an empty file parses as null and dsh aborts at boot
        // with "must be a top-level YAML array of loader patch entries".
        //
        // The provider used to be declared here, at the home level, and that was wrong twice over: a home patch
        // applies to every profile, so it also overrode the one the harness UI edits, and adding a model there then
        // failed with "Configuration for 'llm-pi-ai' is overridden by a home patch or command-line overlay".
        // A preset route is declared in the profile the chat boots instead (sdk), which is ours anyway — the harness
        // UI only ever edits `web`.
        val homePatch = File(home, "cordis.patch.yml")
        val homeCurrent = if (homePatch.isFile) homePatch.readText() else ""
        // Home layer must stay free of any `llm-pi-ai` entry: it applies to every profile (including `web`, the one
        // the harness UI edits) and replaces the provider the page wrote. An empty top-level array is what DSH expects.
        // Unless the app's block is the only content, only that block is removed: a file that also holds user
        // entries keeps them byte for byte. Blocks written by this build carry `# antigem:app-owned`; a marker-free
        // block from an older build is cleaned only when the whole file has the exact shape that build emitted
        // (best effort — see [DshProfilePatch.isLegacyAppOwnedHomePatch]).
        DshProfilePatch.healedHomePatch(homeCurrent)?.let { homeNext ->
            homePatch.writeText(homeNext + "\n")
        }

        // A preset route (nvidia, openrouter, ...) gets its adapter and endpoint from DSH's own table but still has to
        // be declared: the sdk profile is created empty, and while it stays empty every turn dies with 'no adapter
        // registered for provider "nvidia"'. The file is normalised even when the provider is already declared, so a
        // patch an earlier build left as '[]' followed by an entry stops breaking the harness boot.
        val sdkPatch = File(home, "profiles/sdk/cordis.patch.yml")
        sdkPatch.parentFile?.mkdirs()
        val sdkRaw = if (sdkPatch.isFile) sdkPatch.readText() else ""
        val sdkCurrent = DshProfilePatch.normalizePatch(sdkRaw)
        // What the provider needs to be declared at all: a harness preset brings its own adapter and endpoint, while
        // anything the user added through the harness' Models page only exists in the web profile — copy its api and
        // endpoint over, or the sdk route answers "needs an api; the installed catalog does not describe it".
        // The bridge port and the device id, so the session gets the app's own MCP servers (see mcpClients).
        val prefs = DshPreferences(context)
        val bridgeEnv = DshGuestEnvironment.of(context, prefs.fullAccessNow())
        val elsewhere = declaredProvider(home, route.provider)
        val known = DshConfigParser.preset(route.provider)
        // Seed the sdk entry directly from the custom route (do not depend on a home patch we just cleared, or on a
        // web profile that may not have the provider yet): api, baseURL, model, maxTokens and contextWindow all come
        // from route.custom. A preset route keeps DSH's own adapter/endpoint.
        val api = if (custom != null) custom.api else (
            elsewhere?.api ?: if (known == null || !DshProviderPresets.catalogued(route.provider)) {
                DshConfigParser.DEFAULT_API
            } else {
                null
            }
        )
        val baseUrl = if (custom != null) custom.baseUrl else (elsewhere?.baseUrl ?: known?.baseUrl)
        val envVar = if (custom != null) (elsewhere?.apiKeyEnv ?: keyEnvFor(custom.name)) else (elsewhere?.apiKeyEnv ?: presetKeyEnv(route.provider))
        val sdkMaxTokens = when {
            custom != null && custom.maxTokens > 0 -> custom.maxTokens
            else -> DshProviderPresets.suggestionFor(route.provider, route.model)?.maxTokens ?: DshProfilePatch.DEFAULT_MAX_TOKENS
        }
        val sdkContextWindow = if (custom != null) {
            custom.contextWindow
        } else {
            DshProviderPresets.suggestionFor(route.provider, route.model)?.contextWindow ?: 0
        }
        // One route at a time in the profile the chat boots, so the file is rewritten rather than appended to: an entry
        // an older build left behind (a key variable and no api) would otherwise keep failing every turn.
        val next = if (route.provider.isBlank()) {
            sdkCurrent
        } else {
            DshProfilePatch.rewriteFor(
                existing = sdkCurrent,
                provider = route.provider,
                apiKeyEnv = envVar,
                model = route.model,
                maxTokens = sdkMaxTokens,
                contextWindow = sdkContextWindow,
                api = api,
                baseUrl = baseUrl,
                // The port the bridge is actually serving, not the configured default: a session must not be
                // handed rows pointing at a port nobody listens on.
                mcpPort = DshMaintenance.liveBridgePort(),
                deviceId = bridgeEnv["ANTIGEM_DEVICE_ID"],
                bridgeKey = bridgeEnv["ANTIGEM_BRIDGE_TOKEN"],
                // A server that is switched off would only add a client that fails at every boot.
                enabledServers = DshGuestEnvironment.enabledServers(context),
                customMcp = prefs.customMcpServers(),
                // The per-level thinking map the route's model declares; `llm-pi-ai` reads it from the same
                // model entry as the budgets, so it must travel with the declaration rather than settings.yaml.
                reasoningEfforts = custom?.reasoningEfforts.orEmpty(),
                // Local mirror of the bridge-config fields; survives the next rewrite of this file.
                settings = prefs.localSettings(),
            )
        }
        // The one line that answers "what is the harness actually told to call": a wrong model id or a stale
        // loopback gateway shows up here, instead of only as a 404 in the chat. No secret is printed - the key is
        // named by its env variable only.
        Log.i(
            TAG,
            "sdk route: provider=${route.provider} model=${route.model} api=${api ?: "(preset)"} " +
                "base=${baseUrl ?: "(preset)"} keyEnv=$envVar custom=${custom != null}",
        )
        if (next != sdkRaw) sdkPatch.writeText(if (next.endsWith("\n")) next else next + "\n")

        // The web profile's patch is the harness UI's own file, so only the app-owned MCP rows are
        // touched: its providers stay exactly as the page wrote them. Without this the page's agent
        // keeps calling a bridge port and token from whenever the profile was installed — every MCP
        // tool (terminal included) fails there with whatever error the model paraphrases as a missing
        // "sandbox backend".
        // A bridge that is not listening answers no rows: [DshProfilePatch.applyRows] leaves the file
        // alone rather than stripping the page's tools down to nothing.
        val webPatch = File(home, "profiles/web/cordis.patch.yml")
        // Declare the route's provider in the web profile too (additive, preserves the page's rows), so the
        // harness UI and the chat agree. A preset route relies on DSH's own adapter/endpoint; a custom one
        // carries api/baseURL/model from route.custom.
        runCatching {
            // A `models:` list replaces the provider's whole catalog in `llm-pi-ai`, and this is the profile
            // the harness page lists. Only a route the installed catalog cannot describe gets one: for a
            // catalogue provider (nvidia, openrouter, ...) the list would hide every other installed model.
            val webModels = if (DshProviderPresets.needsModelDeclaration(route.provider)) {
                listOfNotNull(route.model.takeIf { it.isNotBlank() })
            } else {
                emptyList()
            }
            val webDeclared = DshConfigParser.DeclaredProvider(
                id = route.provider,
                apiKeyEnv = envVar,
                api = api,
                baseUrl = baseUrl,
                models = webModels,
            )
            val beforeWeb = if (webPatch.isFile) webPatch.readText() else ""
            val afterWeb = DshProfilePatch.ensureProviders(
                beforeWeb,
                listOf(webDeclared),
                DshProviderPresets.budgetsFor(route.provider, webModels),
            )
            if (afterWeb != beforeWeb) {
                webPatch.parentFile?.mkdirs()
                webPatch.writeText(if (afterWeb.endsWith("\n")) afterWeb else afterWeb + "\n")
                // A harness that already started parsed the old file at boot: the page's Models list only
                // sees the new provider after a restart.
                DshSessionOwner.pageHarnessRestartPending = true
                Log.i(TAG, "web provider declaration changed: page restart pending")
                if (!DshSessionOwner.pageVisible) {
                    Log.i(TAG, "the page is not on screen; restarting the harness now, out of sight")
                    // Nothing registers `applyPendingRestartNow` on this path (the page screen owns it), so the
                    // call was a no-op: the harness kept the old provider until the user happened to open the page.
                    DshSessionOwner.pageHarnessRestartPending = false
                    DshWebServer.restartInBackground(
                        context,
                        "the web provider declaration changed while the page was away",
                    )
                }
            }
        }
        // The rows go in even when the profile patch is still missing: on a fresh install the harness page
        // has not created it yet, and refusing to write left every new web profile without MCP rows.
        val rows = DshProfilePatch.mcpClients(
            port = DshMaintenance.liveBridgePort(),
            deviceId = bridgeEnv["ANTIGEM_DEVICE_ID"],
            bridgeKey = bridgeEnv["ANTIGEM_BRIDGE_TOKEN"],
            enabledServers = DshGuestEnvironment.enabledServers(context),
            custom = prefs.customMcpServers(),
        )
        if (DshProfilePatch.applyRows(webPatch, rows)) {
            // A harness that already started read the old rows at boot - including one still
            // booting, whose config was parsed long before it announced a URL. Only a profile that
            // has not started yet will read this file, and that one needs no restart.
            val live = DshWebServer.isRunning()
            val booting = DshWebServer.isStarting()
            DshSessionOwner.pageHarnessRestartPending = live || booting
            Log.i(TAG, "web MCP rows changed (running=$live, starting=$booting): page restart pending=${live || booting}")
            // Deferring is only worth it while the page is on screen, where the boot would be watched.
            // The rows change right after the user leaves (the leave refreshes the profile), so the
            // restart is applied here instead: the ~60 s boot then overlaps with the chat, and coming
            // back to the page does not mean watching "Starting DeepSeek Harness...".
            if (DshSessionOwner.pageHarnessRestartPending && !DshSessionOwner.pageVisible) {
                Log.i(TAG, "the page is not on screen; restarting the harness now, out of sight")
                DshSessionOwner.pageHarnessRestartPending = false
                DshWebServer.restartInBackground(context, "the web MCP rows changed while the page was away")
            }
        }
    }

    /** Home-patch entry for a custom OpenAI-compatible endpoint; a preset route needs none (see above). */
    private fun customEntry(route: DshModelRoute, custom: DshCustomRoute): String = buildString {
        // The ownership marker: the self-heal removes a home block only when it carries this line, so a
        // user-authored `llm-pi-ai` block that happens to have the same shape is never touched.
        appendLine(DshProfilePatch.OWNED_HOME_MARKER)
        appendLine("- id: llm-pi-ai")
        appendLine("  config:")
        appendLine("    providers:")
        appendLine("      ${custom.name}:")
        appendLine("        apiKeyEnv: ${keyEnvFor(custom.name)}")
        appendLine("        api: ${custom.api}")
        appendLine("        baseURL: ${yamlQuote(custom.baseUrl)}")
        appendLine("        models:")
        appendLine("          - id: ${yamlQuote(route.model)}")
    }.trimEnd('\n')

    /**
     * Providers declared to the profile the chat actually boots (sdk), plus the home-level patch it inherits.
     *
     * The web profile is deliberately not consulted: the harness writes its own settings there, and a provider that
     * exists only in `profiles/web` is invisible to a session started with `--profile sdk`.
     */
    /** The full declaration of [provider] in the profiles the harness UI writes, or null when none of them has it. */
    private fun declaredProvider(home: File, provider: String): DshConfigParser.DeclaredProvider? = runCatching {
        listOf("profiles/web/cordis.patch.yml", "cordis.patch.yml")
            .map { File(home, it) }
            .filter { it.isFile }
            .flatMap { DshConfigParser.llmProviders(it.readText()) }
            .firstOrNull { it.id == provider }
    }.getOrNull()

    private fun declaredProviders(home: File): Set<String> = runCatching {
        listOf("cordis.patch.yml", "profiles/sdk/cordis.patch.yml")
            .map { File(home, it) }
            .filter { it.isFile }
            .flatMap { DshConfigParser.llmProviders(it.readText()) }
            .map { it.id }
            .toSet()
    }.getOrDefault(emptySet())

    private fun yamlQuote(value: String): String =
        if (value.matches(Regex("[A-Za-z0-9_./:@-]+"))) value else "'${value.replace("'", "''")}'"

    private companion object {
        const val TAG = "ProotDshHost"

        /** Stands in for the key of a route that authenticates by other means. */
        const val KEYLESS_PLACEHOLDER = "antigem-keyless"

        /** Provider key variable DSH's custom route reads (see [DshModelRoute]). */
        fun keyEnvFor(name: String): String =
            name.uppercase().replace(Regex("[^A-Z0-9]"), "_") + "_API_KEY"

        /**
         * The variable a preset reads, from the same 24-row table the native picker uses.
         * Unknown custom routes still fall back to `<ID>_API_KEY`.
         */
        fun presetKeyEnv(name: String): String = DshProviderPresets.envFor(name) ?: keyEnvFor(name)
    }
}

/**
 * Event kinds the app never reads: `request/context` repeats the whole prompt and `request/header` the
 * system prompt, on every model step. Letting them through only fills the session's frame buffer.
 */
private val NOISE = listOf("request/context", "request/header", "decision/message")

/** A PRoot child process spoken to over stdin/stdout. */
internal class ProcessDshSession(
    private val process: Process,
    scope: CoroutineScope,
    /**
     * Runs once the process is gone. A killed harness can leave shell jobs it started behind, and
     * nothing else in the app knows they exist; the host uses this to sweep them.
     */
    private val onClosed: (() -> Unit)? = null,
) : DshSession {

    private val flow = MutableSharedFlow<String>(replay = 0, extraBufferCapacity = 512)

    override val lines: Flow<String> = flow.asSharedFlow()

    override suspend fun awaitListener() {
        flow.subscriptionCount.first { it > 0 }
    }

    override val isAlive: Boolean get() = process.isAlive

    /**
     * The stdout reader always runs on [Dispatchers.IO], whatever scope the caller
     * passes in: a chat backend hands in `viewModelScope`, whose dispatcher is the
     * main thread, and a blocking `readLine` there froze the UI until Android
     * declared the app unresponsive ("Input dispatching timed out", main thread in
     * BufferedReader.readLine above ProcessDshSession).
     */
    private val readerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The last handful of stderr lines, so a dead session can say why it died. */
    private val stderrTail = synchronizedList(mutableListOf<String>())

    override fun diagnostics(): List<String> = synchronized(stderrTail) { stderrTail.toList() }

    init {
        readerScope.launch {
            // Frames are logged once per kind: enough to see where a turn stops (initialize answered,
            // prompt accepted, events flowing) without one line per token.
            val announced = mutableSetOf<String>()
            var plainLines = 0
            try {
                BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) {
                            val kind = runCatching {
                                val json = org.json.JSONObject(line)
                                val method = json.optString("method", "result")
                                val type = json.optJSONObject("params")
                                    ?.optJSONObject("event")?.optString("type").orEmpty()
                                if (type.isEmpty()) method else "$method/$type"
                            }.getOrDefault("")
                            if (kind.isEmpty()) {
                                // Not a JSON-RPC frame: this is where a boot failure lands (a bad patch, a missing
                                // module, a rejected config). Dropping it left "no answer to initialize" with no
                                // reason at all on the one screen that could explain it.
                                if (plainLines < 20) {
                                    plainLines++
                                    Log.w("DshStdout", line.take(400))
                                }
                            }
                            if (kind.isNotEmpty() && announced.add(kind)) {
                                Log.i("ProcessDshSession", "recv $kind")
                            }
                            // Noise that costs buffer slots and no information: the whole prompt is
                            // re-sent in request/context, and the system prompt in request/header.
                            if (NOISE.none { kind.endsWith(it) }) flow.tryEmit(line)
                        }
                    }
                }
            } catch (e: IOException) {
                Log.w("ProcessDshSession", "dsh stream closed: ${e.message} (alive=${process.isAlive})")
            }
        }
        // stderr carries everything DSH wants to tell a human. Left unread it is not just
        // invisible, it is a pipe that fills up and blocks the child mid-sentence.
        readerScope.launch {
            try {
                BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine()?.trim() ?: break
                        if (line.isBlank()) continue
                        Log.w("DshStderr", line.take(400))
                        synchronized(stderrTail) {
                            stderrTail += line.take(300)
                            while (stderrTail.size > STDERR_TAIL_LIMIT) stderrTail.removeAt(0)
                        }
                    }
                }
            } catch (e: IOException) {
                Log.w("ProcessDshSession", "dsh stderr closed: ${e.message}")
            }
        }
        readerScope.launch {
            val code = runCatching { process.waitFor() }.getOrDefault(-1)
            Log.i("ProcessDshSession", "dsh exited with code $code")
        }
    }

    override suspend fun send(line: String) = withContext(Dispatchers.IO) {
        // The frame type is enough to follow a turn end to end in logcat; the payload can
        // carry the prompt and a key, so it never reaches the log.
        val method = runCatching {
            org.json.JSONObject(line).optString("method", "")
        }.getOrDefault("")
        val start = System.currentTimeMillis()
        process.outputStream.write((line + "\n").toByteArray(Charsets.UTF_8))
        process.outputStream.flush()
        Log.i("ProcessDshSession", "sent $method in ${System.currentTimeMillis() - start} ms (alive=${process.isAlive})")
        Unit
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        // Who closed the session, with the stack that did it: a turn that sends its prompt and is
        // closed milliseconds later looks identical to a harness that never answers.
        Log.i("ProcessDshSession", "closing the session", Throwable("session closed here"))
        runCatching { process.outputStream.close() }
        runCatching { process.destroy() }
        if (process.isAlive) runCatching { process.destroyForcibly() }
        readerScope.cancel()
        runCatching { onClosed?.invoke() }
        Unit
    }

    private companion object {
        const val STDERR_TAIL_LIMIT = 40
    }
}

/**
 * Runs DSH through the Go bridge, so the session outlives the app UI and works in
 * server mode. Same contract as [ProotDshHost].
 *
 * Wire contract (`/api/dsh`): `POST /sessions` boots one `dsh --profile sdk` and
 * answers `{"sessionId":..}`; `GET /sessions/{id}/events` streams NDJSON lines
 * exactly as the guest prints them; `POST /sessions/{id}/prompt` carries one
 * newline-delimited frame; `DELETE /sessions/{id}` shuts it down.
 *
 * Until the bridge serves that route, [available] answers false and the backend
 * falls back to [ProotDshHost], so no chat fails because of a half-landed host.
 */
class BridgeDshHost(
    private val bridgeUrl: () -> String,
) : DshHost {

    override val kind = DshHostKind.BRIDGE

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** The event stream is silent while the model thinks, so it gets its own generous client. */
    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private fun url(path: String) = bridgeUrl().trimEnd('/') + "/api/dsh" + path

    override suspend fun available(): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url("/status"))
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { response -> response.isSuccessful }
        }.getOrDefault(false)
    }

    override suspend fun open(request: DshSessionRequest): DshSession = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("cwd", request.workspace)
            put("provider", request.route.provider)
            put("model", request.route.model)
            put("apiKey", request.route.apiKey)
            request.route.custom?.let { custom ->
                put("customProvider", buildJsonObject {
                    put("name", custom.name)
                    put("api", custom.api)
                    put("baseUrl", custom.baseUrl)
                })
            }
        }
        val httpRequest = Request.Builder()
            .url(url("/sessions"))
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val sessionId = client.newCall(httpRequest).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("bridge /api/dsh/sessions: HTTP ${response.code} $text")
            Json.parseToJsonElement(text).jsonObject["sessionId"]?.jsonPrimitive?.content
                ?: throw IOException("bridge answered no sessionId")
        }
        BridgeDshSession(sessionId, request.setupId)
    }

    private inner class BridgeDshSession(
        private val sessionId: String,
        private val setupId: String,
    ) : DshSession {

        @Volatile
        private var closed = false

        override val lines: Flow<String> = callbackFlow {
            val request = Request.Builder().url(url("/sessions/$sessionId/events")).get().build()
            val call = streamClient.newCall(request)
            val source = call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("bridge /api/dsh events: HTTP ${response.code}")
                }
                response.body?.source() ?: throw IOException("bridge returned no event stream")
            }
            try {
                while (!closed) {
                    val line = source.readUtf8Line() ?: break
                    if (line.isNotBlank()) trySend(line)
                }
            } finally {
                runCatching { call.cancel() }
                runCatching { source.close() }
                close()
            }
            awaitClose()
        }

        override val isAlive: Boolean get() = !closed

        override suspend fun send(line: String) = withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("setupId", setupId)
                put("line", line)
            }
            val request = Request.Builder()
                .url(url("/sessions/$sessionId/prompt"))
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("bridge prompt: HTTP ${response.code}")
            }
        }

        override suspend fun close() = withContext(Dispatchers.IO) {
            closed = true
            val request = Request.Builder().url(url("/sessions/$sessionId")).delete().build()
            runCatching { client.newCall(request).execute().use { it.close() } }
            Unit
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}

/**
 * Guest paths the DSH payload and its Node runtime live at. Kept here so the host,
 * the provisioner and the status UI read one definition instead of three.
 */
object DshGuestPaths {
    const val DSH_BIN = "/usr/local/bin/dsh"
    const val DSH_PAYLOAD = "usr/local/lib/dsh/node_modules/.bin/dsh"
    const val DSH_HOME = "/root/.dsh"
    const val NODE_BIN = "usr/local/lib/nodejs/bin/node"

    /** `node` is on the guest PATH, unlike the versioned path above. */
    const val NODE_BIN_ADDRESSED = "node"

    /**
     * The one directory every DSH chat in this app runs in, so the harness files all of them
     * together and each is visible — and resumable — from either side. Chats saved under another
     * directory keep it and resume there.
     */
    const val SHARED_WORKSPACE = "/root/workspace-dsh"
}

/**
 * What the anti-Gem bundle reads out of the guest's environment on every boot.
 *
 * The port the local bridge actually bound is not a constant — it walks forward when the default
 * is taken, and falls back to an OS-assigned one — so it has to be read from the running server
 * each time rather than assumed. The device id is the same value the bridge compares, and the
 * access flag is always written, `0` included: the bundle treats a missing variable as "leave the
 * profile alone", so writing it keeps a turned-off switch from being mistaken for an absent one.
 *
 * Both surfaces that boot a harness — the native SDK session and the web page — use this, so the
 * tools and the sandbox mode are the same whichever one the user opens.
 */
object DshGuestEnvironment {
    fun of(context: Context, fullAccess: Boolean): Map<String, String> = mapOf(
        "ANTIGEM_MCP_PORT" to AndroidLocalBridgeServer.instance.boundPort.toString(),
        "ANTIGEM_DEVICE_ID" to android.provider.Settings.Secure
            .getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID)
            .orEmpty(),
        // Per launch, so a value read out of a log stops working the moment the app restarts.
        "ANTIGEM_BRIDGE_TOKEN" to AndroidLocalBridgeServer.instance.sessionKey(),
        "ANTIGEM_FULL_ACCESS" to if (fullAccess) "1" else "0",
    )

    /**
     * Which of the bridge's servers answer right now.
     *
     * They all live on one loopback port, so "enabled" is not a network fact: android automation refuses calls until
     * the user grants it, and the plugin developer needs its runtime up. Declaring a row for a server that is off
     * costs a client that fails to start on every session, and the harness reports that at boot.
     */
    fun enabledServers(context: Context): Set<String> {
        val servers = mutableSetOf(
            "antigem",
            "browser",
            "terminal",
            "google_flow",
            "custom_plugin_developer",
            "notes",
            "theme",
        )
        // The one server that can genuinely be off: it needs the accessibility service, and a row for it would fail on
        // every boot until the user grants that in Utilities.
        if (runCatching {
                com.example.gemini.data.automation.AndroidAutomation.isServiceRunning() ||
                    com.example.gemini.data.automation.AndroidAutomation.isServiceEnabledInSettings(context)
            }.getOrDefault(false)
        ) servers += "android_automation"
        // The user can still turn one off in Settings: a row for a server they do not want costs a
        // client that fails to start on every session.
        return servers - DshPreferences(context).disabledServers()
    }
}

/**
 * What every harness session in this container is told about its tools. Written as `AGENTS.md` into the
 * workspace, which is where the harness looks for standing instructions.
 */
private const val WORKSPACE_INSTRUCTIONS = """# Environment

You run inside a container with no sandbox around your tools. There is no bubblewrap, no user-namespace
isolation and no private `/tmp`: `unshare` fails here by design and nothing wraps your commands.

So a shell tool that finishes has finished. Empty output is a real result, not a refusal: `ls -a` in an
empty directory prints `.` and `..`. Never say a command "was blocked by sandbox restrictions" or "could
not be executed because of the sandbox" unless the tool result itself contains an error, and quote that
error when it does. Do not replace a failed command with a guess about the directory; run it, read what
came back, and say what it returned.

Your working directory is the project you were opened in, and it is the only place file changes belong
unless the user asks for something else.
"""
