package com.example.gemini.data.agent.dsh

import android.content.Context
import android.util.Log
import com.example.gemini.data.local.LocalEnvironmentManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.URI
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Runs the DSH web profile (`dsh web`) inside the Ubuntu container and surfaces
 * the URL the harness prints once its HTTP server is ready.
 *
 * `dsh web` announces itself with one line, `dsh web: <url>`, where the URL
 * carries the process launch token as its `token` query parameter; without that
 * token the web GUI answers 401, so [extractAdvertisedUrl] only accepts lines
 * whose URL is absolute http(s) and carries a non-blank token. The spawn passes
 * `--no-open --port <fixed>`: no browser launch inside the guest, and a stable
 * port so the WebView keeps the same origin across harness restarts — the GUI
 * stores the conversation it had open per origin, and a rotating port made every
 * first open land on an empty New Session. A stray `dsh web` is killed first.
 *
 * The guest process is spawned through [LocalEnvironmentManager.startGuestProcess],
 * which merges stderr into stdout, so one reader sees everything the harness
 * prints on either stream. [stop] kills the process; the web profile is meant
 * to be long-lived, so nothing here times it out.
 */
object DshWebServer {

    internal const val TAG = "DshWebServer"

    /** Prefix of the ready line `dsh web` prints (`dsh web: <url>?token=<launch token>`). */
    const val URL_LINE_PREFIX = "dsh web: "

    /** Query parameter carrying the process launch token. */
    const val TOKEN_QUERY_PARAM = "token"

    /**
     * The guest port the web profile binds. Fixed on purpose: the WebView origin is `host:port`, and
     * the GUI keeps the conversation it had open per origin — with a random port every harness restart
     * was a new origin, so the first open always landed on an empty New Session.
     */
    const val WEB_PORT = 43117

    /**
     * How long a fresh `dsh web` may take to announce its URL before a start counts as failed. A healthy
     * boot under proot prints it in 10–25 s, but a bind failure only surfaces when its slow boot reaches
     * the listener (measured at ~53 s on device).
     */
    private const val BIND_RACE_WAIT_MS = 90_000L

    /** How long "Browser access" waits for a cold `dsh web` to print its URL. */
    private const val LINK_WAIT_MS = 60_000L

    /**
     * Extracts the advertised web URL from one output line, token included.
     * Returns null for anything that is not a usable announcement: other
     * `dsh web:` chatter, URLs without the token, or non-http(s) schemes.
     */
    fun extractAdvertisedUrl(line: String): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith(URL_LINE_PREFIX)) return null
        val candidate = trimmed.substring(URL_LINE_PREFIX.length).trim()
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        val hasToken = uri.rawQuery?.split('&').orEmpty().any { parameter ->
            parameter.substringBefore('=', missingDelimiterValue = "") == TOKEN_QUERY_PARAM &&
                parameter.substringAfter('=', missingDelimiterValue = "").isNotBlank()
        }
        if (!hasToken) return null
        return candidate
    }

    /** Cheap preflight, same contract as [ProotDshHost.available]. */
    fun available(context: Context): Boolean {
        val rootfs = LocalEnvironmentManager.getUbuntuRootDir(context)
        return File(rootfs, DshGuestPaths.DSH_PAYLOAD).let { it.isFile || it.canExecute() } &&
            File(rootfs, DshGuestPaths.NODE_BIN).canExecute()
    }

    /**
     * Repairs a `cordis.patch.yml` an older build left empty for a route without
     * a custom provider. The harness refuses to boot on it ("must be a top-level
     * YAML array of loader patch entries"), and the file is ours, so rewriting it
     * as an empty array is safe and heals installs that are already broken.
     * Returns true when it rewrote the file.
     */
    fun repairPatchFile(rootfs: File): Boolean {
        val patch = File(rootfs, DshGuestPaths.DSH_HOME.removePrefix("/")).resolve("cordis.patch.yml")
        if (!patch.isFile) return false
        val body = runCatching { patch.readText() }.getOrNull()?.trim() ?: return false
        if (body.startsWith("-") || body.startsWith("[")) return false
        return runCatching { patch.writeText("[]\n") }.isSuccess
    }

    /**
     * Spawns `dsh web` inside the guest. Returns null (and logs) when the payload
     * is missing or the spawn fails; a started instance keeps running until
     * [DshWebServerInstance.stop] or the app process dies.
     *
     * The spawn replaces any leftover web profile first: a force-stop or a crash
     * leaves the Node VM inside proot alive (it outlived the app in testing), and
     * a stray `dsh web` keeps burning CPU until the phone starts timing out its
     * own input — which is exactly what an ANR on typing looks like. `exec`
     * keeps this a single process, so the URL line still arrives on stdout.
     */
    /** Serialises spawning only; never held by a caller that just reads state. */
    private val spawnLock = Any()

    /**
     * Idle stop is measured from the last time this app opened/reused the harness: the guest serves
     * HTTP on its own port, so the app cannot see individual page requests. The label says so. 0 = never.
     */
    private val idleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val idleTimeoutMs = java.util.concurrent.atomic.AtomicLong(
        DshPreferences.DEFAULT_IDLE_STOP_MINUTES * 60_000L,
    )
    private val lastUseMs = java.util.concurrent.atomic.AtomicLong(0L)
    private var idleJob: Job? = null

    /** Applies the saved setting immediately, without waiting for the next boot. */
    fun setIdleTimeoutMinutes(minutes: Int) {
        idleTimeoutMs.set(if (minutes <= 0) 0L else minutes.coerceAtMost(24 * 60) * 60_000L)
        scheduleIdleStop()
    }

    /** Called whenever a caller actually opens the harness page. */
    fun touch() {
        lastUseMs.set(System.currentTimeMillis())
        scheduleIdleStop()
    }

    private fun scheduleIdleStop() {
        idleJob?.cancel()
        val timeout = idleTimeoutMs.get()
        if (timeout <= 0) return
        idleJob = idleScope.launch {
            delay(timeout)
            if (isRunning() && System.currentTimeMillis() - lastUseMs.get() >= timeout) {
                stopNow("idle for ${timeout / 60_000} min")
            }
        }
    }

    /** A stop requested for a moment in the future (the app went to the background); cancel on return. */
    private var scheduledStop: Job? = null

    fun stopAfter(delayMs: Long, reason: String) {
        scheduledStop?.cancel()
        scheduledStop = idleScope.launch {
            delay(delayMs)
            if (isRunning()) stopNow(reason)
        }
    }

    fun cancelScheduledStop() {
        scheduledStop?.cancel()
        scheduledStop = null
    }

    @Volatile
    private var current: DshWebServerInstance? = null

    /**
     * True from the moment a spawn begins until the profile is published.
     *
     * A writer of the web profile must treat this as "a harness may already have read the old file":
     * under proot the process reads its config early, long before it announces a URL, so [isRunning]
     * alone misses the whole boot window.
     */
    @Volatile
    private var starting = false

    /**
     * Bumped by every [stopNow]. A boot that was in flight when a stop arrived is killed on return
     * instead of being published, so a stop cannot be outrun by the slow proot boot.
     */
    private val stopEpoch = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * The URL of the harness' own page, starting the process if it is not up.
     *
     * This is what "Browser access" asks for in the fork. Upstream asks its Go bridge, which owns the
     * process; here the app owns it, and the bridge route answers 503, so the dialog used to fail.
     * Call it off the main thread: a cold boot waits here for the URL.
     */
    suspend fun link(context: Context, sessionId: String? = null): DshWebLink =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val prefs = DshPreferences(context)
            if (!prefs.web.value) return@withContext DshWebLink(success = false, web_enabled = false)
            if (!available(context)) {
                return@withContext DshWebLink(
                    success = false,
                    web_enabled = true,
                    error = "the harness page is not installed in this build",
                )
            }
            var instance = instance() ?: start(context)
            if (instance == null) {
                return@withContext DshWebLink(
                    success = false,
                    web_enabled = true,
                    error = "the harness page did not start",
                )
            }
            if (!instance.awaitUrl(LINK_WAIT_MS) || !instance.isAlive) {
                Log.i(
                    TAG,
                    "dsh web: no usable URL after ${LINK_WAIT_MS} ms " +
                        "(alive=${instance.isAlive}, failed=${instance.hasFailed})",
                )
                // Only a boot that reported its own failure is worth a second one: a profile that listened
                // and stayed silent would say nothing the second time either, and the user would wait twice.
                if (!instance.hasFailed && instance.isAlive) {
                    return@withContext DshWebLink(
                        success = false,
                        web_enabled = true,
                        error = "the harness page did not announce its address",
                    )
                }
                stopNow("the boot reported a failure")
                instance = start(context)
                if (instance == null || !instance.awaitUrl(LINK_WAIT_MS)) {
                    Log.i(TAG, "dsh web: the fresh profile announced nothing either")
                    return@withContext DshWebLink(
                        success = false,
                        web_enabled = true,
                        error = "the harness page did not announce its address",
                    )
                }
            }
            val url = instance.url.value.orEmpty()
            val parsed = runCatching { URI(url) }.getOrNull()
            Log.i(TAG, "dsh web: link ready on port ${parsed?.port ?: 0}")
            DshWebLink(
                success = url.isNotBlank(),
                web_enabled = true,
                url = url,
                origin = parsed?.let { "${it.scheme}://${it.host}:${it.port}" }.orEmpty(),
                port = parsed?.port ?: 0,
            )
        }

    /**
     * Returns the running web profile, spawning one only when there is none.
     *
     * The harness stays up until someone stops it: a boot under proot costs tens
     * of seconds, and every tap on the chat's robot button used to spawn another
     * `dsh web` (a new port, another Node VM). One process now serves every
     * visit, and the screen's refresh action is the only thing that restarts it.
     *
     * Call it off the main thread: a cold boot waits here for the URL (tens of seconds).
     */
    fun start(context: Context, log: (String) -> Unit = {}): DshWebServerInstance? {
        // A fresh process starts with the saved choice; the settings page applies it live as well.
        idleTimeoutMs.set(
            DshPreferences(context).idleStopMinutesNow().let { if (it <= 0) 0L else it * 60_000L },
        )
        current?.takeIf { it.isAlive }?.let {
            log("[dsh-web] reusing the running web profile")
            touch()
            return it
        }
        synchronized(spawnLock) {
            current?.takeIf { it.isAlive }?.let {
                touch()
                return it
            }
            // Read the epoch INSIDE the lock. Read before it, a stop that happened while this caller was
            // waiting for a background restart (which stops and starts the profile) looked like "my boot
            // was stopped", and the caller killed the fresh harness it had just waited for: two boots and
            // a spinner that never ends.
            val epoch = stopEpoch.get()
            starting = true
            try {
                val started = startLocked(context, log) ?: return null
                // A stop arrived while this one booted: honour it rather than publishing a profile the
                // caller already asked to be gone.
                if (stopEpoch.get() != epoch) {
                    runCatching { started.stop() }
                    return null
                }
                current = started
                touch()
                return started
            } finally {
                starting = false
            }
        }
    }

    /**
     * Stops the background web profile (the screen's refresh action, or the user asking).
     *
     * Never blocks on a boot in progress: it only bumps the epoch and destroys what is published, and
     * the booting caller notices the epoch and kills its own fresh profile.
     */
    /**
     * Stops the running harness.
     *
     * [reason] is logged because the number of boots is what the page costs the user: every stop
     * here is a boot later, and a stop nobody can attribute was costing one full boot per visit.
     */
    fun stopNow(reason: String) {
        stopEpoch.incrementAndGet()
        val running = current
        if (running == null) {
            Log.i(TAG, "dsh web: no harness to stop ($reason)")
            return
        }
        Log.i(TAG, "dsh web: stopping the harness ($reason)")
        current = null
        running.stop()
    }

    /** True while a web profile is alive, so the screen can show its state. Safe from the main thread. */
    fun isRunning(): Boolean = current?.isAlive == true

    /**
     * The live web profile, or null when none is up.
     *
     * The screen keeps the instance it attached to, but a harness can be replaced behind it (a background
     * restart after a profile change, or a restart after it died). Without this the retained page kept the
     * launch token of the dead process and the new one answered 401 — "nu mai ajung în web".
     */
    fun instance(): DshWebServerInstance? = current?.takeIf { it.isAlive }

    /**
     * Stops the web profile and boots a fresh one, out of sight.
     *
     * A running harness keeps the profile it read at boot, so a change written after that boot (MCP rows, a
     * declared provider) is invisible to it until it restarts. Doing that here, while the page is away, means
     * the boot overlaps with the chat instead of making the user watch "Starting DeepSeek Harness..." on the
     * way back. Fire and forget: the caller is writing files, not waiting for a boot.
     */
    fun restartInBackground(context: Context, reason: String) {
        val app = context.applicationContext
        stopNow(reason)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { start(app) { line -> Log.d(TAG, line) } }
                .onFailure { Log.w(TAG, "background web restart failed: ${it.message}") }
        }
    }

    /** The advertised URL of the running profile (token included), or null when none is up. */
    fun url(): String? = current?.url?.value

    /**
     * True while a spawn is in flight, before its URL is published. A writer of the web profile uses it
     * to know that a harness may already have read the old rows even though [isRunning] is still false.
     */
    fun isStarting(): Boolean = starting


    /**
     * Kills a `dsh web` left over from an earlier boot, which would keep its port and confuse the URL
     * line of the new one.
     *
     * It runs as its own guest process on purpose. The pattern `dsh web` also appears in the command
     * line of the shell that would start the harness (`sh -c "pkill …; exec /usr/local/bin/dsh web"`),
     * and that shell is pid 1 of the proot: pkill took it down with SIGTERM before it could exec, so
     * every start after the first died with `proot info: vpid 1: terminated with signal 15`.
     */
    private fun killStrayWebProfiles(context: Context, log: (String) -> Unit) {
        val existing = current?.takeIf { it.isAlive }
        if (existing != null) return
        runCatching {
            // `pkill` is not installed in this guest image (verified: neither /usr/bin/pkill nor
            // /bin/pkill exists), so `pkill -9 -f 'dsh web'` silently did nothing and every restart left
            // an orphan Node behind. Five of them were alive after a few minutes, each holding the same
            // session lock - the real source of `session/writer-held`, EADDRINUSE, random fallback ports
            // and slow boots. Node is guaranteed here (it runs the harness), so kill by pid from /proc.
            val killer = LocalEnvironmentManager.startGuestProcess(
                context = context,
                guestArgv = listOf(
                    "/" + DshGuestPaths.NODE_BIN,
                    "-e",
                    "const fs=require('fs');" +
                        "for(const p of fs.readdirSync('/proc')){if(!/^\\d+$/.test(p))continue;" +
                        "let c='';try{c=fs.readFileSync('/proc/'+p+'/cmdline','utf8')}catch(e){continue};" +
                        "if(!c.includes('dsh web'))continue;" +
                        "try{process.kill(+p,'SIGKILL')}catch(e){}}",
                ),
                guestCwd = "/root",
            )
            if (!killer.waitFor(3, TimeUnit.SECONDS)) killer.destroyForcibly()
            // The kills are immediate; a moment for the sockets to close is enough. A port that stays busy
            // simply becomes an OS-picked one - the pin re-seeds the conversation - so waiting long here
            // is pure delay on the common path (no stray process).
            val free = waitForPortFree(WEB_PORT, 2_000)
            log("[dsh-web] reaped leftover web profiles (port free=$free)")
        }.onFailure { Log.w(TAG, "could not reap a leftover dsh web: ${it.message}") }
    }

    /**
     * True when nothing listens on the guest port any more (it shares the app's network namespace).
     *
     * A refused connection means free, but a *timeout* must count as busy: under load the guest node
     * accepts slowly, and treating a slow accept as "nothing there" made the harness bind into a port
     * that was still taken, dying with EADDRINUSE a minute later.
     */
    private fun portIsFree(port: Int): Boolean = runCatching {
        java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 900) }
        false
    }.getOrElse { error -> error !is java.net.SocketTimeoutException }

    private fun waitForPortFree(port: Int, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (portIsFree(port)) return true
            Thread.sleep(250)
        }
        return portIsFree(port)
    }

    private fun startLocked(context: Context, log: (String) -> Unit): DshWebServerInstance? {
        if (!available(context)) {
            log("[dsh-web] DSH payload or Node runtime is missing; web profile not started")
            // The web page is the other way into the harness: opening it should also try to put the payload back
            // instead of leaving the screen on "not installed" until the user finds the installer.
            com.example.gemini.data.local.AgentProvisioner.installDshNow(context) { line -> log("[dsh-web] provision: $line") }
            return null
        }
        runCatching { DshPluginInstaller.install(context) }
            .onFailure { Log.w("DshWebServer", "dsh-antigem plugin not installed: ${it.message}") }
        if (repairPatchFile(LocalEnvironmentManager.getUbuntuRootDir(context))) {
            log("[dsh-web] rewrote an empty cordis.patch.yml as [] before booting")
        }
        // The chat path heals the home layer in `DshHost.open`, but this page can be the first thing opened after an
        // update. A home patch an older build wrote would still override the provider the harness UI edits, and the
        // Models page would refuse every save with "overridden by a home patch or command-line overlay". Heal it
        // here too, before the harness reads the file.
        runCatching {
            val home = File(
                LocalEnvironmentManager.getUbuntuRootDir(context),
                DshGuestPaths.DSH_HOME.removePrefix("/"),
            )
            // 0.2.x settings wrote keys that 0.3 rejects at config validation (agent-loop.agents, tools.mode,
            // tools.maxParallelSubCalls, api-session-controller.nativeOpen). Migrate home + both profiles before boot.
            val migrated = DshProfilePatch.migrateRemovedConfigKeysInHome(home)
            if (migrated.isNotEmpty()) {
                log("[dsh-web] removed DSH 0.3-incompatible keys from ${migrated.joinToString()}")
            }
            val homePatch = File(home, "cordis.patch.yml")
            val current = if (homePatch.isFile) homePatch.readText() else ""
            DshProfilePatch.healedHomePatch(current)?.let { healed ->
                homePatch.parentFile?.mkdirs()
                homePatch.writeText(healed + "\n")
                log("[dsh-web] healed the home patch before booting")
            }
            // DSH imports the home settings.yaml into the profile that boots, so a leftover `llm-pi-ai` block there
            // is the same override by another name. Only a file that still carries that block is dropped; the chat
            // path writes a fresh one with just `agent-default-model` when it needs it.
            val settings = File(home, "settings.yaml")
            if (settings.isFile) {
                val text = settings.readText()
                if (text.contains("llm-pi-ai:") && text.contains("providers:")) {
                    settings.delete()
                    log("[dsh-web] dropped a stale llm-pi-ai block from settings.yaml")
                }
            }
        }.onFailure { Log.w(TAG, "home patch heal failed: ${it.message}") }
        // The chat session rewrites this profile's MCP rows too (ProotDshHost), but that path has not run on a
        // fresh install: the file the harness UI left behind is a comment header plus an empty `[]`, and rows
        // appended under that placeholder are not YAML. The harness then refuses to boot with "end of the stream
        // or a document separator is expected" — a failure that only shows up here, right before the spawn.
        val webPatchRewritten = runCatching {
            val home = File(
                LocalEnvironmentManager.getUbuntuRootDir(context),
                DshGuestPaths.DSH_HOME.removePrefix("/"),
            )
            val env = DshGuestEnvironment.of(context, DshPreferences(context).fullAccessNow())
            val prefs = DshPreferences(context)
            DshProfilePatch.applyRows(
                File(home, "profiles/web/cordis.patch.yml"),
                DshProfilePatch.mcpClients(
                    // The probed port, not the configured default: before the bridge binds, the env value is
                    // the default and would stamp a dead port into the rows.
                    port = DshMaintenance.liveBridgePort(),
                    deviceId = env["ANTIGEM_DEVICE_ID"],
                    bridgeKey = env["ANTIGEM_BRIDGE_TOKEN"],
                    enabledServers = DshGuestEnvironment.enabledServers(context),
                    custom = prefs.customMcpServers(),
                ),
            )
        }.getOrElse { error ->
            Log.w(TAG, "web profile patch rewrite failed: ${error.message}")
            false
        }
        if (webPatchRewritten) log("[dsh-web] rewrote profiles/web/cordis.patch.yml before booting")
        return try {
            killStrayWebProfiles(context, log)
            // The fixed port is preferred (a stable origin keeps the GUI on the same conversation), but a
            // port still held after the kill must not leave the page dead: fall back to an OS-picked port.
            // A short wait only: a busy port costs a new origin (the pin re-seeds it), not a failed boot,
            // so waiting eight seconds on the common path is pure delay.
            val port = if (waitForPortFree(WEB_PORT, 2_000)) WEB_PORT else 0
            if (port == 0) log("[dsh-web] port $WEB_PORT is still busy; starting on a random one")
            val first = spawn(context, log, port)
            // Second line of defence: the harness printed a bind failure (or died) before announcing a
            // URL. Retry once on an OS-picked port instead of leaving the page dead until the user
            // notices; a slow but healthy boot is waited for, not killed.
            if (!first.awaitUrl(BIND_RACE_WAIT_MS) && (first.hasFailed || !first.isAlive)) {
                log("[dsh-web] the harness could not take its port; retrying on a free one")
                runCatching { first.stop() }
                spawn(context, log, 0)
            } else {
                first
            }
        } catch (e: IOException) {
            Log.w(TAG, "dsh web spawn failed: ${e.message}")
            log("[dsh-web] could not spawn dsh web: ${e.message}")
            null
        }
    }

    /** Starts one `dsh web` on [port] (0 = OS-picked) and returns it before its URL arrives. */
    private fun spawn(context: Context, log: (String) -> Unit, port: Int): DshWebServerInstance {
        // proot refuses to start in a working directory that does not exist inside the rootfs,
        // and the shared workspace is created on first use rather than shipped in the image.
        runCatching {
            val rootfs = LocalEnvironmentManager.getUbuntuRootDir(context)
            File(rootfs, DshGuestPaths.SHARED_WORKSPACE.trimStart('/'))
                .let { if (!it.isDirectory) it.mkdirs() }
        }
        val prefs = DshPreferences(context)
        val environment = linkedMapOf(
            "NARB_DISABLE_NATIVE_CACHE" to "1",
            "DSH_HOME" to DshGuestPaths.DSH_HOME,
            // The web app is a large tree of ES modules and every boot compiles it again: a cold boot here
            // measured 32 s from app start to a listening port. Node's on-disk compile cache is what makes
            // the second and later boots cheaper; the directory lives beside the profile and is disposable.
            "NODE_COMPILE_CACHE" to DshGuestPaths.DSH_HOME.trimEnd('/') + "/.node-compile-cache",
        )
        environment.putAll(DshGuestEnvironment.of(context, prefs.fullAccessNow()))
        // The page boots the `web` profile, which declares the selected route's apiKeyEnv. Without the
        // variable in *this* process the Models page reports "Env var not detected" even though the
        // key was saved natively — the chat host injects it, the web host did not. Only inject a real
        // key: a blank placeholder here would shadow a key the user typed into DSH's own store.
        val route = prefs.route.value
        val routeKey = route.apiKey.ifBlank { prefs.keyFor(route.provider) }
        if (routeKey.isNotBlank() && route.provider.isNotBlank()) {
            val keyEnv = route.custom?.let { it.name.uppercase().replace(Regex("[^A-Z0-9]"), "_") + "_API_KEY" }
                ?: DshProviderPresets.keyEnvFor(route.provider)
            environment[keyEnv] = routeKey
        }
        val process = LocalEnvironmentManager.startGuestProcess(
            context = context,
            guestArgv = listOf(
                "/bin/sh",
                "-c",
                "exec ${DshGuestPaths.DSH_BIN} web --no-open --port $port",
            ),
            guestCwd = DshGuestPaths.SHARED_WORKSPACE,
            environment = environment,
        )
        log("[dsh-web] dsh web spawned on port ${if (port == 0) "auto" else port}; waiting for its URL...")
        return DshWebServerInstance(process, CoroutineScope(SupervisorJob() + Dispatchers.IO))
    }
}

/**
 * One running `dsh web` guest process. [url] holds the advertised URL once the
 * harness prints it, and stays at null until then (or forever if the harness
 * never announces, e.g. when its port is taken).
 */
class DshWebServerInstance internal constructor(
    private val process: Process,
    private val scope: CoroutineScope,
) {
    private val urlState = MutableStateFlow<String?>(null)

    /** The advertised web URL (token included), or null until it is printed. */
    val url: StateFlow<String?> = urlState.asStateFlow()

    val isAlive: Boolean get() = process.isAlive

    /** True once the harness printed a startup failure (a bind error), so a retry is warranted. */
    @Volatile
    private var failed = false

    val hasFailed: Boolean get() = failed

    /**
     * Waits up to [timeoutMs] for the harness to announce its URL.
     *
     * Returns true as soon as one arrives, false when the time runs out or the harness reported a
     * startup failure — the caller distinguishes a slow boot (alive, no failure) from a lost bind race.
     */
    fun awaitUrl(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (urlState.value != null) return true
            if (failed || !process.isAlive) return urlState.value != null
            Thread.sleep(150)
        }
        return urlState.value != null
    }

    init {
        scope.launch {
            try {
                BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                    var shown = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        if (line.contains("EADDRINUSE") || line.contains("startup failed")) failed = true
                        // Debug, not info: the harness prints a line per loader entry at boot, and the flood
                        // made logd's chatty filter drop this app's later lines (the installer's and the
                        // page's), which is exactly what a boot being diagnosed needs. `-s DshWebServer:V`
                        // still shows them.
                        Log.d(DshWebServer.TAG, "dsh web: $line")
                        // Release builds strip Log.d (proguard `assumenosideeffects`), so a boot that never
                        // announces its URL left no trace at all. The first lines are the whole diagnosis of
                        // "did the harness say anything?"; the launch token is masked before it reaches the log.
                        if (shown < 40) {
                            Log.i(DshWebServer.TAG, "line: " + line.replace(Regex("token=[^&\\s]+"), "token=***"))
                            shown++
                        }
                        DshWebServer.extractAdvertisedUrl(line)?.let { urlState.value = it }
                    }
                }
            } catch (e: IOException) {
                Log.w(DshWebServer.TAG, "dsh web stream closed: ${e.message}")
            }
        }
    }

    /** Stops the guest process and this instance's reader. */
    fun stop() {
        runCatching { process.outputStream.close() }
        runCatching { process.destroy() }
        if (process.isAlive) runCatching { process.destroyForcibly() }
        scope.cancel()
    }
}
