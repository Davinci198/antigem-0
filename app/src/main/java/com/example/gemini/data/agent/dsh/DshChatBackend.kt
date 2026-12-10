package com.example.gemini.data.agent.dsh

import android.app.Application
import android.os.FileObserver
import android.util.Log
import com.example.gemini.data.agent.AgentChatBackend
import com.example.gemini.data.agent.ChatSessionStore
import com.example.gemini.data.preferences.AuthPreferences
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.domain.model.AiModel
import com.example.gemini.domain.model.ChatAttachment
import com.example.gemini.domain.model.ChatMessage
import com.example.gemini.domain.model.ChoiceOption
import com.example.gemini.domain.model.ChoiceQuestion
import com.example.gemini.domain.model.ChoiceQuestionnaire
import com.example.gemini.domain.model.Conversation
import com.example.gemini.data.files.AttachedFiles
import com.example.gemini.domain.model.MessageRole
import com.example.gemini.domain.model.TokenUsage
import com.example.gemini.domain.model.ToolCall
import com.example.gemini.domain.model.ToolType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.net.URL
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * DeepSeek Harness chats.
 *
 * One turn is one SDK exchange: `initialize`, then `session/prompt`, then the
 * `session.event` stream until `turn/end`. Nothing is guessed from stdout text —
 * every update comes from the decoded [DshEvent], so a failed turn shows DSH's own
 * message instead of an empty bubble.
 *
 * The backend never spawns anything itself: it asks a [DshHost], which is either
 * the in-app PRoot host or the bridge. That is what keeps both integration paths
 * one code path.
 */
/** One approval the harness is blocked on; the UI turns it into a panel item. */
data class DshPendingApproval(
    val toolCall: ToolCall,
    val messageId: String,
) {
    val key: String get() = toolCall.id
    val toolName: String get() = toolCall.name
    val isQuestion: Boolean get() = toolCall.questionnaire != null
}

class DshChatBackend(
    private val application: Application,
    private val backendScope: CoroutineScope,
    private val store: ChatSessionStore,
    val prefs: DshPreferences = DshPreferences(application),
    /** Bridge client (unused on the in-app path; kept for Teams constructor parity). */
    private val bridge: Any? = null,
    private val rememberChoices: Boolean = true,
    private val skipQuestions: Boolean = false,
) : AgentChatBackend {

    override val kind = AgentKind.DEEPSEEK_HARNESS

    init {
        // The web page boots a second harness on the same sessions and can only take one over once this side has let
        // go; the screen asks through the holder instead of reaching into the backend. It has to be the blocking close:
        // the page's first message arrives within a second or two of the page loading, and a close that only starts in
        // a coroutine leaves the claim in place long enough for the harness to refuse that message.
        DshSessionOwner.register { reason ->
            closeWarmNow(reason)
            // No prewarm here. A page send or a page-owned turn finishes with the page's process as the
            // session's writer; booting an SDK right behind it burns ~30 s of CPU for a process that
            // holds no claim (the logs show "holds no session claim; keeping it"). The screen prewarms
            // when the user actually leaves the page, which is the only moment it pays off.
        }
        DshSessionOwner.registerRefresh {
            importSessionsFromDisk()
            store.currentConversation.value?.let { mergeDiskTranscript(it) }
        }
        DshSessionOwner.registerPrewarm { prewarmForCurrentChat() }
        // MCP tools are registered at boot: a server switched off in Settings kept answering in the chat until the
        // harness happened to idle out, because the kept process was reused with the rows it booted with. Retire it
        // so the next turn boots from the rewritten patches (dropWarm defers while a turn is streaming).
        DshSessionOwner.registerMcpRowsChanged {
            Log.i(TAG, "the MCP rows changed; retiring the warm process")
            dropWarm()
        }
        // A profile change that landed while the page was open is applied by the screen itself: when the page
        // comes back it sees `pageHarnessRestartPending`, stops the stale harness and boots a fresh one. That
        // restart used to run here, in the background, which is the silent boot this branch replaces.
        // The page opens whatever conversation it last had, which after per-chat workspaces is often another
        // chat's. The screen reads the chat's session from here and points the page at it.
        DshSessionOwner.registerActiveSession { store.currentConversation.value?.sessionId }
        // A session deleted from the page is gone from disk; drop its chat from the app list too.
        DshSessionOwner.registerDeleted { sessionId ->
            _conversations.value.firstOrNull { it.sessionId == sessionId }?.let { deleteConversation(it.id) }
        }
    }

    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    override val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()
    override val currentConversation: StateFlow<Conversation?> = store.currentConversation.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _conversationError = MutableStateFlow<String?>(null)
    override val conversationError: StateFlow<String?> = _conversationError.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    override val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()
    val isCurrentChatActivelyRunning: StateFlow<Boolean> = _isStreaming.asStateFlow()

    /**
     * A handover that arrived while a turn was still answering.
     *
     * The page asks for the process as soon as it loads or reloads, which can land in the middle of a chat turn. The
     * close waits for the turn instead of cutting its pipe; this flag is what the turn's `finally` reads to hand the
     * process over the moment it is done with it.
     */
    @Volatile private var handoverPending = false

    private val _isLoadingConversation = MutableStateFlow(false)
    override val isLoadingConversation: StateFlow<Boolean> = _isLoadingConversation.asStateFlow()

    private val _selectedModelId = MutableStateFlow(modelKey(prefs.route.value.provider, prefs.route.value.model))
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _availableModels = MutableStateFlow(listOf(routeModel(prefs.route.value.provider, prefs.route.value.model)))
    val availableModels: StateFlow<List<AiModel>> = _availableModels.asStateFlow()

    /** True while the catalogue is being read, so the picker can show its refresh turning. */
    private val _isRefreshingModels = MutableStateFlow(false)
    val isRefreshingModels: StateFlow<Boolean> = _isRefreshingModels.asStateFlow()

    /** Why the last read of the catalogue failed, if it did; the picker keeps the routes it already has. */
    private val _modelsError = MutableStateFlow<String?>(null)
    val modelsError: StateFlow<String?> = _modelsError.asStateFlow()

    // ── model scan (Mobile-Harness' probe, ported to a direct HTTP call) ─────────────────────────────
    /** Verdicts are shared with the other agents' pickers: same models, same endpoint, one answer. */
    private val scanStore by lazy { com.example.gemini.ui.claude.ModelScanStore.shared(application) }

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    /** Provider a running scan is limited to. */
    private val _scanningProvider = MutableStateFlow<String?>(null)
    val scanningProvider: StateFlow<String?> = _scanningProvider.asStateFlow()

    /** Models probed so far, out of the provider's total. */
    private val _scanProgress = MutableStateFlow(0 to 0)
    val scanProgress: StateFlow<Pair<Int, Int>> = _scanProgress.asStateFlow()

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError.asStateFlow()

    /** The last verdict for a picker id (`provider|model`), or null when it was never scanned. */
    fun verdictFor(modelId: String): com.example.gemini.data.agent.claude.ClaudeProviderTestResult? =
        scanStore.verdict(providerOf(modelId), modelOf(modelId))

    /**
     * Probes every model of [providerId] with one tiny completion and records what answered.
     *
     * A model listed by the provider's `/models` is not necessarily a working one, so this is the only
     * answer to "which of these can I actually run". Verdicts are sticky: only models without one are
     * probed, and [force] re-probes the whole provider.
     */
    fun scanProvider(providerId: String, force: Boolean = false) {
        if (_isScanning.value) return
        backendScope.launch {
            _isScanning.value = true
            _scanningProvider.value = providerId
            _scanError.value = null
            try {
                val provider = catalog.providers().firstOrNull { it.id == providerId }
                if (provider == null) {
                    _scanError.value = "No provider $providerId is declared in DSH."
                    return@launch
                }
                val base = provider.baseUrl.orEmpty()
                if (base.isBlank()) {
                    _scanError.value = "DSH does not know an endpoint for $providerId."
                    return@launch
                }
                if (!DshModelScan.probeable(provider.api)) {
                    _scanError.value = "$providerId speaks ${provider.api}; only OpenAI-compatible routes can be probed."
                    return@launch
                }
                val typed = prefs.keyFor(providerId)
                val key = typed.ifBlank { provider.key }
                    .ifBlank { prefs.route.value.takeIf { it.provider == providerId }?.apiKey.orEmpty() }
                // A probe with no key comes back 401 from the provider, which reads as "your key is wrong" when
                // the truth is "there is no key here". The length and the source are logged, never the value.
                Log.i(
                    TAG,
                    "scan $providerId: key " + if (key.isBlank()) {
                        "missing"
                    } else {
                        "present (${key.length} chars, ${if (typed.isNotBlank()) "settings" else "stored"})"
                    },
                )
                if (key.isBlank()) {
                    _scanError.value = "No key is stored for $providerId, so the probe would only come back 401. " +
                        "Add one under Providers & models."
                    return@launch
                }
                val models = _availableModels.value.map { it.id }
                    .filter { providerOf(it) == providerId }
                    .map { modelOf(it) }
                if (models.isEmpty()) return@launch
                if (force) scanStore.clearProviders(listOf(providerId))
                val pending = if (force) models else models.filter { scanStore.verdict(providerId, it) == null }
                _scanProgress.value = (models.size - pending.size) to models.size
                if (pending.isEmpty()) return@launch
                DshModelScan.scan(base, key, provider.api, pending) { modelId, verdict ->
                    scanStore.recordProgress(
                        providerId,
                        modelId,
                        com.example.gemini.data.agent.claude.ClaudeProviderTestResult(
                            ok = verdict.ok,
                            status = verdict.status,
                            latency_ms = verdict.latencyMs,
                            model = modelId,
                            error = verdict.error,
                        ),
                        // The endpoint is written too, so an agent that knows it under another id
                        // reads the same verdict instead of scanning it again.
                        base,
                    )
                    _scanProgress.value = (_scanProgress.value.first + 1) to models.size
                }
            } catch (t: Throwable) {
                _scanError.value = t.message ?: t.javaClass.simpleName
            } finally {
                _isScanning.value = false
                _scanningProvider.value = null
            }
        }
    }

    /** True when the payload and its Node runtime are on disk inside the container. */
    private val _isInstalled = MutableStateFlow(false)
    val isInstalled: StateFlow<Boolean> = _isInstalled.asStateFlow()

    private var activeSession: DshSession? = null
    private var activeTurn: Job? = null
    /** Pending close of the warm process, reset on every turn. */
    private var idleStopJob: Job? = null

    /** Messages typed while a turn runs; delivered in order when it ends. */
    private val queuedTurns = ArrayDeque<QueuedTurn>()

    /**
     * The queue as the composer shows it. A message typed during a turn used to disappear into the deque with no
     * trace on screen, so the user could not tell whether it had been lost; this list is what the strip above the
     * input renders, and deleting an entry here is the only way to take a message back.
     */
    private val _queuedMessages = MutableStateFlow<List<com.example.gemini.domain.model.QueuedMessage>>(emptyList())
    val queuedMessages: StateFlow<List<com.example.gemini.domain.model.QueuedMessage>> = _queuedMessages.asStateFlow()

    private data class QueuedTurn(
        val id: String,
        val content: String,
        val attachments: List<ChatAttachment>,
    )

    private fun publishQueue() {
        _queuedMessages.value = queuedTurns.map {
            com.example.gemini.domain.model.QueuedMessage(
                id = it.id,
                text = it.content,
                attachmentCount = it.attachments.size,
                // Delivered in order when the turn ends; there is no interrupt path here.
                canSendNow = false,
                canDelete = true,
            )
        }
    }

    /** Takes a queued message back before the turn ends. */
    fun deleteQueued(id: String) {
        val removed = queuedTurns.removeAll { it.id == id }
        if (removed) {
            Log.i(TAG, "deleted a queued message (${queuedTurns.size} left)")
            publishQueue()
        }
    }

    /** Index in the stored transcript of the first message this chat has loaded. */
    private var oldestLoaded = 0

    /**
     * Whether the stored transcript has messages older than the ones in memory. The chat asks for
     * them page by page instead of parsing the whole log on open.
     */
    private val _hasOlder = MutableStateFlow(false)
    val hasOlder: StateFlow<Boolean> = _hasOlder.asStateFlow()

    /** Chats this one spawned as subagents, read from the harness's session store. */
    private val _subagents = MutableStateFlow<List<DshDiskSessions.DiskSession>>(emptyList())
    val subagents: StateFlow<List<DshDiskSessions.DiskSession>> = _subagents.asStateFlow()

    /** The harness's own plan mode for the open chat. */
    private val _planActive = MutableStateFlow(false)
    val planActive: StateFlow<Boolean> = _planActive.asStateFlow()

    /** The turn's todo list as the harness rewrote it. */
    private val _todos = MutableStateFlow<List<DshTodo>>(emptyList())
    val todos: StateFlow<List<DshTodo>> = _todos.asStateFlow()

    /**
     * Tokens in the last request the harness sent, which is how full the context is. The window is
     * only known for a custom route the user gave a contextWindow; DSH's built-in catalogue does not
     * publish one, so the chat shows the used count alone in that case.
     */
    private val _contextTokens = MutableStateFlow(0)
    val contextTokens: StateFlow<Int> = _contextTokens.asStateFlow()

    fun contextWindow(): Int = prefs.route.value.custom?.contextWindow ?: 0

    /**
     * What this chat may do before it asks, read from the bridge's approvals file and written back when the
     * chip changes it. The page shows the same three modes; the chat talks to the same harness, so a mode set
     * here is the one its next tool call uses.
     */
    private val _approvalMode = MutableStateFlow(DshApprovals.ASK)
    val approvalMode: StateFlow<String> = _approvalMode.asStateFlow()

    /** The bridge answers `/approvals`; the backend keeps no HTTP session of its own (see [DshBridgeClient]). */
    private val controlClient by lazy { DshBridgeClient() }

    /** Reads the mode the chip shows. Called when a chat opens, and whenever the panel comes back. */
    fun refreshApprovals() {
        backendScope.launch {
            controlClient.approvals().onSuccess { approvals ->
                _approvalMode.value = approvals.modeOf(store.currentConversation.value?.sessionId)
            }.onFailure { Log.w(TAG, "approvals: could not read the mode (${it.message})") }
        }
    }

    /** The mode this chat's next tool call uses; it also becomes the default a new chat starts with. */
    fun setApprovalMode(mode: String) {
        if (mode !in DshApprovals.MODES) return
        _approvalMode.value = mode
        backendScope.launch {
            controlClient.setApprovals(
                sessionId = store.currentConversation.value?.sessionId,
                mode = mode,
                default = if (rememberChoices) mode else null,
            ).onFailure { Log.w(TAG, "approvals: could not change the mode (${it.message})") }
        }
    }

    /**
     * dsh's own `/plan` (and `/plan off`): the harness tracks plan mode per session and reports it back as an
     * event, so the chip's state follows the session instead of a local flag.
     */
    fun setPlanMode(on: Boolean) = sendMessage(if (on) "/plan" else "/plan off")

    /** dsh's own `/compact`: summarizes the chat so far and frees the context window. */
    fun compact() = sendMessage("/compact")

    /** The effort the next session boot declares (`reasoning_effort` in the profile). */
    val reasoningEffort: StateFlow<String> get() = prefs.reasoningEffort

    /**
     * The SDK has no per-message model call, unlike the page's bridge: the effort is part of the profile the
     * harness reads at boot. So it is written there and the warm process is retired — the next message pays a
     * boot and runs with the new level, which is the closest the chat can get to the page's instant switch.
     */
    fun setReasoningEffort(level: String) {
        prefs.setReasoningEffort(level)
        DshMaintenance.applyRoutePatch(application)
        dropWarm()
    }

    /**
     * A booted `dsh --profile sdk` process kept alive for the next turn.
     *
     * Booting the harness under PRoot costs several seconds — Node start-up, plugin
     * load, the model probe — and that price was being paid on every single turn
     * because the process was closed as soon as the answer ended. The SDK accepts
     * repeated `session/prompt` frames on one initialised process, so the process is
     * kept and the next turn in the same conversation skips the boot entirely.
     */
    private var warm: WarmSession? = null

    /** Sessions this process already holds open, so no turn pays for a resume the harness refuses. */
    private val loaded = Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Guard for the container import. The foreground pass and the launch pass can overlap, and each
     * one lists the same directory and rewrites the chat list, so only one may run.
     */
    private val importing = AtomicBoolean(false)

    /**
     * The names of the session files the last listing saw.
     *
     * A listing boots Node twice (titles, list) and the store's contents change on every token, so a pass
     * that only sees the same names would pay two boots to learn nothing. Comparing names is a local
     * `readdir` on the app's own storage — no proot, no Node.
     */
    private var lastListingSignature: Long? = null

    /**
     * One disk merge at a time.
     *
     * The session store is rewritten while the harness works, and a merge is a proot+node boot. Without this
     * gate every store event started another boot: on 2026-12-08 the phone carried ~50 node VMs at six spawns
     * a second (455% user CPU, the app killed twice). A change that arrives while a merge runs is folded into
     * one trailing pass instead of another boot.
     */
    private val merging = AtomicBoolean(false)
    private val mergeAgain = AtomicBoolean(false)
    private val lastMergeMs = java.util.concurrent.atomic.AtomicLong(0L)

    /** When the watcher last started a list import, so store churn cannot ask for one per event. */
    private val lastWatchImportMs = java.util.concurrent.atomic.AtomicLong(0L)

    // ── interactive requests the harness is blocked on ───────────────────────────────

    /**
     * A `approval/request` the user has not answered yet. Keyed by our own tool call id, which the
     * approval panel uses; the harness's request id travels in [PendingServerRequest] and never reaches the UI.
     */
    private data class PendingServerRequest(
        val serverRequestId: JsonElement,
        val method: String,
        /**
         * When set, this approval belongs to a page-owned turn answered over the web subscriber's mux
         * socket rather than the SDK session: (clientId, eventId) from the `ready`/`waterfall` frames.
         */
        val webEvent: Pair<String, String>? = null,
    )

    /** What the harness is blocked on right now, oldest first. */
    private val _pendingApprovals = MutableStateFlow<List<DshPendingApproval>>(emptyList())
    val pendingApprovals: StateFlow<List<DshPendingApproval>> = _pendingApprovals.asStateFlow()

    /** The harness's own request id per tool call, so an answer routes back to the right request. */
    private val pendingServerRequests = ConcurrentHashMap<String, PendingServerRequest>()

    /** The page-owned turn's approval subscriber, while a turn runs through the harness page. Null otherwise. */
    @Volatile private var webSubscriber: DshWebEventSubscriber? = null

    /** Watches the harness's session store in the guest, so page-side turns merge without a foreground. */
    private var diskWatcher: FileObserver? = null

    private class WarmSession(
        val conversationId: String,
        val route: DshModelRoute,
        val workspace: String,
        val session: DshSession,
        /**
         * Whether `initialize` has been answered.
         *
         * A warmed process is only warm once the SDK is up: a prompt sent to a channel that never initialized is
         * answered with "SDK server is not initialized", which is exactly how a process opened in the background and then
         * reused before its handshake made the next turn fail.
         */
        @Volatile var ready: Boolean = true,
    ) {
        /**
         * Whether this process has the conversation's session active in memory. A refused resume means
         * two different things depending on it: the session is active here (the prompt continues it), or
         * it never was / was taken by the page (prompting dies with "already exists" — it must be
         * re-loaded after the page lets go).
         */
        @Volatile var loadedSession: Boolean = false
    }

    /**
     * Whether [WarmSession] actually has the conversation's session loaded in its process. A refused
     * resume means two different things depending on this: the session is active here (prompt continues
     * it), or it never was / was taken away (prompting dies with "already exists" — it must be re-loaded).
     */
    private fun warmHoldsSession() = warm?.loadedSession == true

    private val storage = File(application.filesDir, "dsh-chats")

    private val catalog = DshModelCatalog(
        File(application.filesDir, "ubuntu"),
        localKeys = { prefs.providerKeys.value },
    )

    // ── lifecycle ───────────────────────────────────────────────────────────

    fun start() {
        restore()
        refreshInstallState()
        refreshModels()
        importSessionsFromDisk()
        watchDiskSessions()
    }

    /**
     * Adds the chats DeepSeek Harness already has on disk, so a conversation the app never wrote — one
     * started in the harness web page, or from before a reinstall — is listed and can be continued.
     */
    private fun importSessionsFromDisk(cleanTitles: Boolean = true) {
        if (!importing.compareAndSet(false, true)) return
        // Titles, cleanup and the session scan are file work: this runs on every foreground and on every
        // watcher hit, i.e. while the user is typing.
        backendScope.launch(Dispatchers.IO) {
            try {
                // A local readdir on the app's own storage: the store keeps one `<id>.json` per session, so the
                // names say whether a listing could find anything new. Two Node boots are not worth that answer
                // when nothing changed, and the store's contents change on every token while a turn streams.
                val sessionsDir = File(
                    com.example.gemini.data.local.LocalEnvironmentManager.getUbuntuRootDir(application),
                    DshGuestPaths.DSH_HOME.trimStart('/') + "/storages/session_projcache/sessions",
                )
                val signature = sessionsDir.list().orEmpty().sorted().joinToString("|").hashCode().toLong()
                if (lastListingSignature == signature) {
                    Log.d(TAG, "session listing skipped: no new session file")
                    return@launch
                }
                val listed = runCatching { DshDiskSessions.list(application) }
                val disk = listed.getOrDefault(emptyList())
                // The same list answers the workspace adoption, which used to boot Node a third time.
                // A failed listing is not remembered, so the next pass tries again.
                if (listed.isSuccess) lastListingSignature = signature
                adoptWorkspacesFromDisk(disk)
                // The page reads the harness's own title cache directly. Replace the hidden block with
                // each session's first real user line, so its sidebar shows readable, distinct names.
                // The watcher passes `cleanTitles = false`: this cleanup writes into the same directory the
                // watcher listens to, so doing it on every store event made the app feed its own watcher.
                if (cleanTitles) {
                    val realTitles = runCatching { DshDiskSessions.titles(application) }.getOrDefault(emptyMap())
                    runCatching { DshMaintenance.cleanDiskSessionTitles(application, realTitles) }
                }
                // The page's delete panel reads this snapshot; keeping it here avoids a guest call per open.
                runCatching {
                    DshPageBridge.updateSessions(disk.map { it.id to (it.title ?: it.id.take(12)) })
                }
                if (disk.isEmpty()) return@launch
                // A folder with neither a title nor a finished turn is an empty shell from dsh itself.
                val usable = disk.filter { it.title != null || it.turns > 0 }
                val known = _conversations.value.map { it.sessionId }.toSet()
                val deleted = forgotten()
                val imported = usable.filter { it.id !in known && it.id !in deleted }.map { session ->
                    Conversation(
                        // Without this the chat is saved as an AGY conversation and disappears on restore.
                        agent = AgentKind.DEEPSEEK_HARNESS,
                        id = session.id,
                        title = cleanTitle(session.title).ifBlank { "DeepSeek Harness chat" },
                        modelId = session.model.orEmpty(),
                        sessionId = session.id,
                        createdAt = session.updatedAt,
                        updatedAt = session.updatedAt,
                        hasActivity = session.turns > 0,
                        stepCount = session.turns,
                        // Kept from the harness: a session the harness filed under another directory
                        // does not exist in the shared workspace, and prompting the wrong one starts
                        // a new empty session instead of continuing the old one.
                        workspaceUri = session.workspace.orEmpty(),
                    )
                }
                if (imported.isEmpty()) return@launch
                _conversations.value = (_conversations.value + imported).sortedByDescending { it.updatedAt }
                persistConversations()
                Log.i(TAG, "imported ${imported.size} dsh session(s) from the container")
            } finally {
                importing.set(false)
            }
        }
    }

    /**
     * Gives every chat that predates per-chat workspaces the directory the harness filed it under, so a
     * chat created in `/root/workspace` does not get looked for in `/root/chat` and declared missing.
     */
    private suspend fun adoptWorkspacesFromDisk(disk: List<DshDiskSessions.DiskSession>) {
        val bySession = disk.associateBy { it.id }
        if (bySession.isEmpty()) return
        var changed = false
        _conversations.value = _conversations.value.map { conversation ->
            if (conversation.workspaceUri.isNotBlank()) return@map conversation
            val found = bySession[conversation.sessionId]?.workspace ?: return@map conversation
            changed = true
            conversation.copy(workspaceUri = found)
        }
        if (changed) {
            persistConversations()
            Log.i(TAG, "adopted the workspace of ${bySession.size} stored session(s)")
        }
    }

    /** Reads a stored transcript into the chat that has no local messages yet. */
    private fun hydrateFromDisk(conversation: Conversation) {
        backendScope.launch {
            // One reader run answers both the total and the tail page; asking twice was two proot boots.
            val page = DshDiskSessions.page(application, conversation.sessionId, limit = PAGE)
            val total = page.total
            val skip = (total - PAGE).coerceAtLeast(0)
            val stored = page.messages
            oldestLoaded = skip
            _hasOlder.value = skip > 0
            if (stored.isEmpty()) return@launch
            if (store.currentConversation.value?.id != conversation.id) return@launch
            if (_messages.value.isNotEmpty()) return@launch
            val messages = stored.map { message ->
                ChatMessage(
                    conversationId = conversation.id,
                    role = if (message.role == "assistant") MessageRole.ASSISTANT else MessageRole.USER,
                    content = message.text,
                    tokenUsage = message.tokenUsageOrNull(),
                )
            }
            writeMessages(conversation.id, messages)
            _messages.value = messages
            fillMissingTitle(conversation.id, messages)
            Log.i(TAG, "hydrated ${messages.size} message(s) from the container")
        }
    }

    fun stop() {
        idleStopJob?.cancel()
        stopStreaming()
        dropWarm()
        // The watcher thread outlives the ViewModel otherwise: it keeps importing and merging for a screen
        // that is gone, and keeps this backend alive through the singletons in DshSessionOwner.
        runCatching { diskWatcher?.stopWatching() }
        diskWatcher = null
    }

    override fun retryConnections() {
        refreshInstallState()
        refreshModels()
    }

    override fun onAppForegrounded() = onAppForegrounded(prewarm = false)

    /**
     * The same refresh, with the warm process only when the chat in front is this agent's.
     *
     * Foregrounding used to prewarm a ~400 MB Node process whatever chat was open, so opening the app on
     * an Antigravity chat (or the start screen) paid for a harness nobody was about to use. The process
     * still starts on the first message, which is the only moment it is needed.
     */
    fun onAppForegrounded(prewarm: Boolean) {
        refreshInstallState()
        refreshModels()
        // A chat carried on in DSH's own web page — or in a terminal inside the container — is
        // written to the same store this app reads, but `start()` is the only other place that
        // looks: without this, coming back to the app left it invisible until the next launch.
        // Guarded so a foreground that changed nothing costs one directory listing.
        if (!importing.get()) importSessionsFromDisk()
        store.currentConversation.value?.let { mergeDiskTranscript(it) }
        if (prewarm) prewarmForCurrentChat()
    }

    fun detach() {
        // A new chat must not inherit the previous conversation's process: the
        // harness keeps the session it booted for, so reusing it would answer inside
        // the old conversation.
        oldestLoaded = 0
        _hasOlder.value = false
        _planActive.value = false
        _todos.value = emptyList()
        _contextTokens.value = 0
        dropWarm()
        _messages.value = emptyList()
        _conversationError.value = null
    }

    fun restoreSessions() = restore()

    private fun refreshInstallState() {
        backendScope.launch {
            _isInstalled.value = runCatching { host().available() }.getOrDefault(false)
        }
    }

    // ── conversations ───────────────────────────────────────────────────────

    override fun startNewChat() {
        detach()
        val id = UUID.randomUUID().toString()
        // A chat started by hand lives in the shared workspace on purpose. The harness web page groups
        // conversations by the directory they ran in and restores its own "open conversation" per
        // origin; a folder per chat split the chat and the page across workspaces, and the page then
        // restored another conversation, opened one of its own, or answered "this session is already
        // in use". One workspace keeps both surfaces in the same list, which is how DSH is meant to be
        // used. A chat that an orchestrator lane pointed at its worktree keeps that folder instead
        // (see [dshGuestWorkspace]): an agent told to stay in a task tree must not write in the main one.
        val conversation = Conversation(
            id = id,
            sessionId = UUID.randomUUID().toString(),
            agent = AgentKind.DEEPSEEK_HARNESS,
            modelId = prefs.route.value.model,
            workspaceUri = DshGuestPaths.SHARED_WORKSPACE,
        )
        _conversations.value = _conversations.value + conversation
        store.currentConversation.value = conversation
        persistConversations()
        refreshApprovals()
    }

    /**
     * What the bundle reads out of the guest's environment on every boot. Shared with the web
     * surface, so the tools and the sandbox mode do not depend on which one opened the session.
     */
    private fun guestEnvironment(route: DshModelRoute = prefs.route.value): Map<String, String> {
        val base = DshGuestEnvironment.of(application, prefs.fullAccessNow())
        // A key saved for this provider in Settings → Providers & models travels even when the route's own
        // field is empty, so switching models does not silently drop the credential that was typed earlier.
        val key = route.apiKey.ifBlank { prefs.keyFor(route.provider) }
        if (key.isBlank()) return base
        // DSH reads a provider's key from the environment variable its patch declares; the app holds
        // the key, so it is passed per session and never written into the profile file. A preset route keeps
        // its own variable (`NVIDIA_API_KEY`, `OPENROUTER_API_KEY`, ...), and the key typed next to it in the
        // native provider page has to travel too — restricting this to custom endpoints made a preset with a
        // key look configured in the app and answer 401 in the session.
        return base + (prefs.keyEnvFor(route) to key)
    }

    override fun selectConversation(id: String) {
        val conversation = _conversations.value.firstOrNull { it.id == id } ?: return
        dropWarm()
        _isLoadingConversation.value = true
        store.currentConversation.value = conversation
        _messages.value = readMessages(id)
        oldestLoaded = 0
        _hasOlder.value = false
        _planActive.value = false
        _todos.value = emptyList()
        _contextTokens.value = 0
        _conversationError.value = null
        _isLoadingConversation.value = false
        fillMissingTitle(id, _messages.value)
        if (_messages.value.isEmpty() && conversation.stepCount > 0) hydrateFromDisk(conversation)
        // The page may have added turns since this chat was last opened: fold them in too.
        mergeDiskTranscript(conversation)
        refreshSubagents(conversation)
        refreshApprovals()
    }

    /**
     * Replaces the title of a chat whose title says nothing — one saved from the wrapped prompt, or lost
     * with it — with its first question. Chats that were damaged by the old title read 'New Chat' here.
     */
    private fun fillMissingTitle(conversationId: String, messages: List<ChatMessage>) {
        val conversation = _conversations.value.firstOrNull { it.id == conversationId } ?: return
        if (conversation.title != NEW_CHAT_TITLE && conversation.title.isNotBlank()) return
        val first = messages.firstOrNull { it.role == MessageRole.USER }?.content ?: return
        val title = titleFrom(first)
        if (title == NEW_CHAT_TITLE) return
        renameConversation(conversationId, title)
    }

    /** Messages of a chat that is not open, for export and share. */
    suspend fun loadMessages(conversationId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        readMessages(conversationId)
    }

    override fun deleteConversation(id: String) {
        val conversation = _conversations.value.firstOrNull { it.id == id }
        _conversations.value = _conversations.value.filterNot { it.id == id }
        File(storage, "$id.json").delete()
        // A chat that also lives in the container would otherwise come back on the next start.
        conversation?.let { forget(it.sessionId) }
        if (store.currentConversation.value?.id == id) {
            store.currentConversation.value = null
            _messages.value = emptyList()
        }
        persistConversations()
    }

    /**
     * Remembers a chat the user deleted so the import does not bring it back every time the app starts.
     * The session stays in DeepSeek Harness itself; deleting it there is the harness' own business.
     */
    private fun forget(sessionId: String) {
        val hidden = forgotten() + sessionId
        runCatching {
            storage.mkdirs()
            File(storage, FORGOTTEN_FILE).writeText(hidden.joinToString("\n"))
        }
    }

    private fun forgotten(): Set<String> = runCatching {
        val file = File(storage, FORGOTTEN_FILE)
        if (!file.isFile) emptySet() else file.readLines().filter { it.isNotBlank() }.toSet()
    }.getOrDefault(emptySet())

    fun renameConversation(id: String, title: String) {
        _conversations.value = _conversations.value.map {
            if (it.id == id) it.copy(title = title, updatedAt = System.currentTimeMillis()) else it
        }
        persistConversations()
    }

    override fun forkConversation(id: String) {
        val source = _conversations.value.firstOrNull { it.id == id } ?: return
        val fork = source.copy(
            id = UUID.randomUUID().toString(),
            sessionId = UUID.randomUUID().toString(),
            title = "${source.title} (fork)",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        writeMessages(fork.id, readMessages(id))
        _conversations.value = _conversations.value + fork
        persistConversations()
        selectConversation(fork.id)
    }

    fun selectModel(modelId: String) {
        val provider = providerOf(modelId)
        val model = modelOf(modelId)
        val previous = prefs.route.value
        _selectedModelId.value = modelId
        prefs.setRoute(previous.copy(provider = provider, model = model))
        // The harness boots with one route: a process kept for the old model would answer as that model (or
        // not at all), so the next turn has to start a process that was told about the new one.
        if (previous.provider != provider || previous.model != model) dropWarm()
    }

    /**
     * Replaces the picker with the routes this DSH home can actually run.
     *
     * The list comes from DSH's own profile patches and credential store, so a route
     * the picker offers is a route DSH can resolve with the key it already holds. An
     * empty answer leaves the picker on the current route instead of blanking it.
     */
    fun refreshModels() {
        if (_isRefreshingModels.value) return
        backendScope.launch {
            _isRefreshingModels.value = true
            try {
                // Falling back to the harness's own default route keeps the picker usable when
                // a provider cannot list its ids (offline, or a catalogue behind a slow API).
                val routes = catalog.routes().ifEmpty { listOfNotNull(catalog.defaultRoute()) }
                if (routes.isEmpty()) {
                    Log.w(TAG, "no DSH provider is configured; keeping ${prefs.route.value.provider}")
                    return@launch
                }
                val models = routes.map { route ->
                    AiModel(
                        id = modelKey(route.provider, route.model),
                        displayName = prettyModel(route.model),
                        // The picker groups by provider and prints this line under the name: DSH's own id is
                        // not what a person reads, so the label is spelled out here.
                        description = DshModelKeys.providerLabel(route.provider),
                        key = route.model,
                    )
                }
                _modelsError.value = null
                _availableModels.value = models
                keepSelectionInside(models)
            } catch (t: Throwable) {
                // The list already on screen is still runnable; an empty picker would not be.
                _modelsError.value = t.message ?: t.javaClass.simpleName
                Log.w(TAG, "could not read the DSH model catalogue: ${t.message}")
            } finally {
                _isRefreshingModels.value = false
            }
        }
    }

    /** A saved route that DSH no longer offers would answer every prompt with an error. */
    private suspend fun keepSelectionInside(models: List<AiModel>) {
        val current = _selectedModelId.value
        if (models.any { it.id == current }) return
        val fallback = catalog.defaultRoute()
            ?.let { modelKey(it.provider, it.model) }
            ?.takeIf { key -> models.any { it.id == key } }
            ?: models.first().id
        _selectedModelId.value = fallback
        prefs.setRoute(prefs.route.value.copy(provider = providerOf(fallback), model = modelOf(fallback)))
        // The kept process booted with the route that was saved then, and the profile patch on disk still lists
        // that model: the next turn has to boot again so the patch and the process agree with the new route.
        dropWarm()
        Log.i(TAG, "route $current is not configured in DSH; using $fallback")
    }

    /**
     * A DSH route needs no rewriting: DSH owns the endpoint and the key.
     *
     * Older builds pointed every non-official route at the bridge's loopback gateway
     * and saved that as the route's `custom` endpoint; such a route is dropped here so
     * the chat resolves through DSH's own provider configuration instead.
     */
    private fun resolvedRoute(base: DshModelRoute): DshModelRoute {
        val custom = base.custom ?: return base
        // Older builds pointed every non-official route at the bridge's loopback gateway, which no
        // longer serves model calls; such a route is dropped so the chat resolves through DSH's own
        // configuration. A route the user typed in Settings points elsewhere and is kept.
        val legacy = custom.baseUrl.contains("127.0.0.1") || custom.baseUrl.contains("localhost")
        val direct = if (legacy) base.copy(apiKey = "", custom = null) else base
        // A custom endpoint under a provider id the installed catalogue already describes overrides that
        // provider's endpoint while keeping its key variable: the turn reaches the wrong host with the
        // wrong key (opencode-go + NVIDIA -> 401). Drop the endpoint, keep the provider and its key; the
        // host repairs and persists the route and rewrites the profile patch before the spawn.
        return DshProviderPresets.repairRoute(direct) ?: direct
    }

    // ── a turn ──────────────────────────────────────────────────────────────

    override fun sendMessage(content: String) {
        val conversation = store.currentConversation.value ?: return
        val attachments = store.attachments.value
        if (content.isBlank() && attachments.isEmpty()) return
        store.attachments.value = emptyList()
        if (_isStreaming.value) {
            // The composer stays usable during a turn: the message waits here and is delivered when
            // the current one ends, in the order it was typed.
            queuedTurns.addLast(QueuedTurn(java.util.UUID.randomUUID().toString(), content, attachments))
            publishQueue()
            Log.i(TAG, "queued a message: a turn is running (${queuedTurns.size} waiting)")
            return
        }
        startTurn(conversation, content, attachments)
    }

    /** Delivers the next queued message, if any, after a turn ended. */
    private fun deliverQueued() {
        val next = queuedTurns.removeFirstOrNull() ?: return
        publishQueue()
        if (store.currentConversation.value == null) return
        if (_isStreaming.value) return
        store.attachments.value = next.attachments
        sendMessage(next.content)
    }

    private fun startTurn(conversation: Conversation, content: String, attachments: List<ChatAttachment>) {
        idleStopJob?.cancel()

        // Files reach DSH the same way they reach every other agent: by path, in a hidden block the
        // user never sees, because the harness opens them with its own tools. Images go into the
        // harness's attachment store and are sent as real image blocks; anything that cannot be sent
        // is named in the hidden block instead of disappearing.
        val refs = AttachedFiles.refsOf(attachments)
        // An image the picker copied is a shrunk base64 copy; it goes into the harness's own
        // content-addressed store first, then the message refers to it by id.
        val images = attachments.mapNotNull { attachment ->
            if (!attachment.isImage) return@mapNotNull null
            val base64 = attachment.base64 ?: return@mapNotNull null
            val bytes = runCatching { android.util.Base64.decode(base64, android.util.Base64.DEFAULT) }.getOrNull()
                ?: return@mapNotNull null
            DshAttachments.store(
                application,
                bytes,
                attachment.mimeType ?: "image/jpeg",
                attachment.name,
            )
        }
        val dropped = attachments.size - refs.size - images.size
        val promptText = buildString {
            append(content)
            if (refs.isNotEmpty()) append("\n\n").append(AttachedFiles.block(refs))
            // A file from Android's picker is a content:// URI the guest cannot open. Saying so in the
            // hidden block is better than letting the model promise work it cannot do.
            if (dropped > 0) {
                append("\n\n").append(
                    com.example.gemini.data.remote.PromptExpansion.hidden(
                        "(Hidden note: $dropped attachment(s) could not be sent to DeepSeek Harness because they do " +
                            "not live inside its container. Files opened from the project tree are sent by path; " +
                            "files picked from the device are not.)"
                    )
                )
            }
        }

        val checkpointKey = if (content.trimStart().startsWith("/")) null else "agm_" + java.util.UUID.randomUUID().toString()
        val userMessage = ChatMessage(
            conversationId = conversation.id,
            role = MessageRole.USER,
            content = content,
            attachments = attachments,
            checkpointKey = checkpointKey
        )
        val assistant = ChatMessage(
            conversationId = conversation.id,
            role = MessageRole.ASSISTANT,
            content = "",
            isStreaming = true,
            modelId = prefs.route.value.model,
        )
        setMessages(_messages.value + userMessage + assistant)
        _conversationError.value = null
        _isStreaming.value = true
        if (conversation.title == NEW_CHAT_TITLE) {
            renameConversation(conversation.id, titleFrom(content))
        }

        activeTurn = backendScope.launch {
            runTurn(conversation, promptText, assistant.id, images, checkpointKey)
        }
    }

    override fun stopStreaming() {
        Log.i(TAG, "stopStreaming: cancelling the turn and closing its session")
        queuedTurns.clear()
        publishQueue()
        activeTurn?.cancel()
        activeTurn = null
        val session = activeSession
        activeSession = null
        val kept = warm
        warm = null
        backendScope.launch {
            runCatching { session?.close() }
            if (kept?.session !== session) runCatching { kept?.session?.close() }
        }
        clearInteractiveRequests()
        finishStreaming()
    }

    /** Shuts the kept process down, e.g. when the conversation is closed or the app stops. */
    private fun dropWarm() {
        idleStopJob?.cancel()
        idleStopJob = null
        val kept = warm ?: return
        // Closing here closes the pipe the answer is streaming on: a "new chat", a conversation switch or a
        // model change mid-answer killed it and the user saw a truncated turn.
        if (_isStreaming.value && activeSession === kept.session) {
            handoverPending = true
            Log.i(TAG, "dropWarm: a turn is using the process; closing it when the turn ends")
            return
        }
        Log.i(TAG, "dropWarm: closing the kept session")
        warm = null
        loaded.clear()
        backendScope.launch { runCatching { kept.session.close() } }
    }

    /**
     * The same shut-down, but finished before it returns.
     *
     * The harness hands out one claim per session across processes, and the claim is released by the close itself — not
     * by dropping our reference to it. The page's first message arrives a second or two after it loads, so the close has
     * to have happened by then.
     */
    fun closeWarmNow(reason: String) {
        val kept = warm ?: return
        // A process that never resumed a session holds nothing the page wants, so a blocking close would just make the
        // next chat turn pay a cold boot again. But the page is not a guess: when it asks for the conversation, this
        // process is closed whatever the local bookkeeping says. The harness keeps a session claim of its own, and a
        // process we believed idle still made the page answer "this session is already in use" and open another one.
        // A page-owned turn ends with the page's process writing the session, so the chat's warm process
        // must be gone too - it is the same handover as a page send.
        // "deferred" is the page asking twice: the first ask arrived mid-turn and was held back, and
        // the second one lands when the turn ends, with `loaded` still empty for a session the turn
        // created. Refusing it left the warm process holding a claim the page needed.
        val pageAsks = reason == "page-open" || reason == "page-hook" || reason == "web-turn" || reason == "deferred"
        if (loaded.isEmpty() && !pageAsks) {
            Log.i(TAG, "closeWarmNow: the warm process holds no session claim; keeping it (asked by $reason)")
            return
        }
        if (loaded.isEmpty()) {
            Log.i(TAG, "closeWarmNow: closing the kept process so the page can take the session (asked by $reason)")
        }
        // A turn that is running owns the process: its prompt has already gone out and the answer is streaming back
        // over the same pipe. Closing here closed that pipe under the turn — the user saw "[DSH] failed: Stream
        // closed" and the chat stopped answering, which is exactly what a page-side reload used to cause a second
        // after the prompt. The handover is deferred to the end of the turn instead: the page loses one message, the
        // chat keeps its answer.
        if (_isStreaming.value && activeSession === kept.session) {
            handoverPending = true
            Log.i(TAG, "closeWarmNow: a turn is using the process; handing it over when the turn ends (asked by $reason)")
            return
        }
        Log.i(TAG, "dropWarm: closing the kept session (waiting for it) — asked by $reason")
        warm = null
        loaded.clear()
        if (activeSession === kept.session) activeSession = null
        runBlocking {
            withTimeoutOrNull(8_000) { runCatching { kept.session.close() } }
        }
    }

    /**
     * Shuts down the process of a turn that must not be kept: a dead one, or one that belongs to a
     * conversation this backend no longer serves. The harness is asked to shut down before the pipe
     * closes, so the guest exits on its own terms instead of being killed under proot.
     */
    private fun dropWarmIfOurs(session: DshSession?) {
        if (session == null) return
        if (warm?.session === session) {
            warm = null
            loaded.clear()
        }
        backendScope.launch {
            runCatching { session.send(DshProtocol.shutdownFrame()) }
            runCatching { session.close() }
        }
    }

    /** How a page-owned turn ended; only [NotAdmitted] may fall back to the SDK without duplicating work. */
    private sealed interface WebTurn {
        data class Answered(val text: String, val usage: TokenUsage?) : WebTurn
        data object TimedOut : WebTurn
        data object NotAdmitted : WebTurn
    }

    /**
     * Submits [prompt] through the page harness and waits for its answer to land on disk.
     *
     * The page's process owns the session, so it runs the turn; the chat reads the result from the same
     * session file it already merges. The SDK process is closed first (one writer per session).
     */
    private suspend fun runWebTurn(
        conversation: Conversation,
        prompt: String,
        baseUrl: String,
        assistantId: String,
        modelLabel: String,
    ): WebTurn {
        val before = runCatching {
            DshDiskSessions.transcript(application, conversation.sessionId).size
        }.getOrDefault(0)
        // One writer per session: let go of the chat's SDK process before the page takes it. Off the main
        // thread - the close waits for the guest to acknowledge, up to eight seconds.
        withContext(Dispatchers.IO) { closeWarmNow("web-turn") }
        // This turn is owned by the page, so its approval/request events arrive over the page's mux socket
        // rather than the (now closed) SDK session. Open the subscriber before prompting so those events
        // reach this app's panel; if it cannot connect or is not ready, the page answers its own approvals
        // exactly as before and nothing regresses.
        val subscriber = openWebSubscriber(assistantId, baseUrl)
        if (subscriber != null) webSubscriber = subscriber
        try {
            if (!DshWebBridge.prompt(application, baseUrl, conversation.sessionId, prompt)) return WebTurn.NotAdmitted
            Log.i(TAG, "web turn admitted by the page harness; waiting for the answer on disk")
            var deadline = System.currentTimeMillis() + WEB_TURN_TIMEOUT_MS
            var lastSize = before
            var stable = 0
            while (System.currentTimeMillis() < deadline) {
                delay(2_000)
                val disk = runCatching {
                    DshDiskSessions.transcript(application, conversation.sessionId)
                }.getOrDefault(emptyList())
                if (disk.size == lastSize) stable++ else { lastSize = disk.size; stable = 0 }
                // The harness writes the narration that precedes an approval as an assistant message, so a
                // plain "stable and ends with assistant text" saw the approval request itself as the answer:
                // the subscriber closed and clearInteractiveRequests() dropped the panel the user was reading.
                // While an approval is pending, the turn is not over, and waiting is not a timeout.
                val awaitingApproval = pendingServerRequests.values.any { it.webEvent != null }
                if (awaitingApproval) {
                    deadline = System.currentTimeMillis() + WEB_TURN_TIMEOUT_MS
                    stable = 0
                    continue
                }
                val tail = disk.lastOrNull()
                // Two equal polls after the user+assistant pair: the file is not being appended any more.
                if (stable >= 1 && disk.size > before && tail != null && tail.role == "assistant" && tail.text.isNotBlank()) {
                    return WebTurn.Answered(tail.text, webTurnUsage(disk.drop(before), modelLabel))
                }
            }
            return WebTurn.TimedOut
        } finally {
            closeWebSubscriber(subscriber)
        }
    }

    private suspend fun runTurn(
        conversation: Conversation,
        prompt: String,
        assistantId: String,
        images: List<DshAttachments.Stored> = emptyList(),
        checkpointKey: String? = null,
    ) {
        val turnStartedAt = System.currentTimeMillis()
        val saved = prefs.route.value
        val route = resolvedRoute(saved)
        // A saved route that pointed at a loopback gateway is dropped before it reaches the harness; say so,
        // because otherwise the only trace of it is whatever the provider answers.
        Log.i(
            TAG,
            "turn route: saved=${saved.provider}/${saved.model} custom=${saved.custom?.let { "${it.api} ${it.baseUrl}" } ?: "none"}" +
                " -> used=${route.provider}/${route.model} custom=${route.custom?.let { "${it.api} ${it.baseUrl}" } ?: "none"}",
        )
        // What the pill shows next to the numbers, the same shape the other agents print: provider/model.
        val modelLabel = "${route.provider}/${route.model}".trim('/')
        val host = host()
        var session: DshSession? = null
        // Read in `finally`, where a local from the `try` block is out of scope.
        var adoptedSessionId: String? = null
        // A process is only worth keeping while it answered; a dead one would hang the next turn.
        var endedCleanly: Boolean? = null
        // True when this turn ran inside the page's harness. The page then already holds the turn in its own
        // store, so marking the page stale would reload it under the user for no reason.
        var answeredByPage = false
        var promote = false
        try {
            if (!host.available()) {
                // A data reset leaves the container in place but the payload gone, and the automatic provisioning
                // cap stops it from retrying on its own. Start the install here, so opening the harness is enough
                // to get it back instead of sending the user hunting for a button that does not exist.
                val alreadyRunning = com.example.gemini.data.local.AgentProvisioner.isProvisioning
                com.example.gemini.data.local.AgentProvisioner.installDshNow(application) { line ->
                    android.util.Log.i("DshChatBackend", "provision: $line")
                }
                failTurn(
                    if (alreadyRunning) {
                        "DeepSeek Harness is still being installed in the container. Send your message again once it " +
                            "finishes — a few minutes."
                    } else {
                        "DeepSeek Harness is not installed in the container yet, so I started installing it (Node plus " +
                            "the harness, a few minutes). Send your message again when it finishes. The progress is in the " +
                            "install log under Settings → Local tools."
                    }
                )
                return
            }
            // A live process answers immediately; booting one under PRoot costs ~25 s of plugin load
            // and a model probe, and that price was paid on every message. The SDK accepts repeated
            // initialize/prompt frames on one process, so an existing one is kept and reused.
            // A chat carries the directory the harness ran it in: sessions are filed per workspace, so
            // an imported chat only resumes under the directory it was created in. A chat with none
            // falls back to the shared workspace, which is where this app starts every new one.
            val workspace = dshGuestWorkspace(conversation)
            if (checkpointKey != null && !isCommandLine(prompt)) {
                com.example.gemini.data.checkpoint.ProjectCheckpoints.beforeTurn(com.example.gemini.domain.model.AgentKind.DEEPSEEK_HARNESS, conversation.id, conversation.workspaceUri, checkpointKey, prompt)
            }
            // Page-owned turn: when the page harness is up and shows this conversation, submit the prompt
            // through it. The turn then runs in the process that owns the session, so the open page shows
            // it live and nothing has to restart. Falls back to the SDK only when the harness did not
            // admit the prompt - never after admission, or the same turn would run twice.
            run {
                // The harness publishes its URL only at the end of a boot, while isRunning() is already true: a
                // turn sent in that window quietly took the SDK path and claimed the session the page was about
                // to claim, which is how "owned by another client" and empty sessions happened.
                var pageUrl = DshWebServer.url()
                if (pageUrl == null && DshWebServer.isStarting()) {
                    pageUrl = withTimeoutOrNull(PAGE_BOOT_JOIN_MS) {
                        while (DshWebServer.url() == null) delay(250)
                        DshWebServer.url()
                    }
                    Log.i(TAG, "turn: waited for the booting page harness (url=${pageUrl != null})")
                }
                if (pageUrl == null || DshSessionOwner.activeSessionId() != conversation.sessionId) return@run
                // A `/`-line is the harness's own command syntax, and the web API has no equivalent of
                // `session/query`: /api/session/prompt would hand `/compact` to the model as prose while
                // the user watched nothing happen. So a command line never takes the page path; the SDK
                // path below runs it through the command table, which is the only place it is executed.
                if (isCommandLine(prompt)) {
                    Log.i(TAG, "turn: command line, keeping it on the SDK path")
                    return@run
                }
                // Whose turn is this? The surface the user typed in owns it. A turn submitted here belongs to
                // the chat, so the page is parked (its connection closes, which releases the session the harness
                // hands to one writer at a time) and the turn runs on the SDK path, which is the one measured to
                // answer. The other direction - asking the page to run the turn and reading the answer off disk -
                // looked tidier and was tried on device: the page admitted the prompt at 14:45:40 and the
                // transcript never grew, so three minutes later the user's message failed and the page showed no
                // answer either. The page is only asked to run a turn while it is the visible surface.
                // The page is off screen but still alive and still holding this session: a retained page is
                // moved out of sight, never destroyed, and its harness process is the one that holds the
                // conversation. Run the turn through it anyway. The turn then lands in that process, so coming
                // back shows it live - instead of parking the page, running the turn on the SDK path, finding the
                // page one turn behind on return, and booting the harness under it. That boot was the refresh on
                // every turn.
                if (!DshSessionOwner.pageVisible) {
                    Log.i(TAG, "turn: the page holds this session and is off screen; running the turn through it")
                }
                when (val web = runWebTurn(conversation, prompt, pageUrl, assistantId, modelLabel)) {
                    is WebTurn.Answered -> {
                        appendText(assistantId, web.text)
                        web.usage?.let { setUsage(assistantId, it) }
                        endedCleanly = true
                        answeredByPage = true
                        return
                    }
                    WebTurn.TimedOut -> {
                        failTurn(
                            "The page is answering this in the harness (it owns the conversation), and it is taking " +
                                "longer than this app waits. Open the DSH page to see the result; send again here only " +
                                "after it finishes.",
                        )
                        return
                    }
                    WebTurn.NotAdmitted -> Log.i(TAG, "web turn not admitted; continuing on the SDK path")
                }
            }
            // A prewarm already in flight is exactly the boot this turn would pay for: waiting for it costs nothing
            // extra, and the first message of a chat usually arrives while it is still booting. Bounded, so a hung
            // prewarm cannot eat the turn's own timeout.
            prewarmJob?.takeIf { it.isActive && prewarmConversationId == conversation.id }?.let { boot ->
                Log.i(TAG, "turn: waiting for the prewarm already in flight")
                withTimeoutOrNull(PREWARM_JOIN_MS) { boot.join() }
                Log.i(TAG, "turn: prewarm settled (warm=${warm != null})")
            }
            val kept = warm?.takeIf {
                it.ready && it.conversationId == conversation.id && it.route == route && it.workspace == workspace
            }
            // Taking the session means the page has to let go of it, and the harness enforces that itself. The page is
            // deliberately left running: killing its harness to win the race closed the user's page under them, which
            // is worse than an honest message (see friendlyError).
            val bootStarted = System.currentTimeMillis()
            val opened = kept?.session ?: host.open(
                DshSessionRequest(
                    setupId = conversation.sessionId,
                    workspace = workspace,
                    route = route,
                    environment = guestEnvironment(route),
                ),
            ).also { warm = WarmSession(conversation.id, route, workspace, it, ready = false) }
            Log.i(TAG, "bootMs=${System.currentTimeMillis() - bootStarted} reused=${kept != null}")
            // Held in a `val`: the turn's lambdas capture it, so a `var` would stop
            // smart-casting and leave every `opened.send` nullable.
            session = opened
            activeSession = opened
            val parser = DshSdkParser(conversation.sessionId)
            if (kept != null) Log.i(TAG, "reusing the live harness process")

            val ended = withTimeoutOrNull(TURN_TIMEOUT_MS) {
                // Both a loaded session and a missing one end the same way: prompt, once. A missing
                // one is created by the prompt itself, while a loaded one would reject the prompt.
                // A lambda, not a local `fun`: `send` suspends and a plain local function cannot call it.
                var promptsSent = 0
                var promptSentAt = 0L
                var firstEventAt = 0L
                var recoveries = 0
                val promptOnce: suspend () -> Unit = {
                    if (promptsSent == 0) {
                        promptsSent = 1
                        promptSentAt = System.currentTimeMillis()
                        // The prompt activates the session in this process: created here or continued.
                        warm?.loadedSession = true
                        opened.send(
                            // A `/`-line is the harness's own input syntax, not prose: `session/query`
                            // hands it to the command table, so `/compact`, `/permission`, `/plan` and
                            // `/goal` change the session instead of being read out to the model.
                            // Anything else is an ordinary prompt, and the SDK's own query path falls
                            // back to exactly the same prompt handling for it.
                            if (isCommandLine(prompt)) {
                                DshProtocol.queryFrame(sessionId = parser.sessionIdInUse, text = prompt)
                            } else {
                                DshProtocol.promptFrame(
                                    sessionId = parser.sessionIdInUse,
                                    text = prompt,
                                    images = images,
                                )
                            },
                        )
                    }
                }
                try {
                    // The collector must exist before the first frame leaves: a SharedFlow keeps no
                    // replay, so an answer to a frame sent too early is dropped and the turn hangs
                    // until the timeout. The ids are the ones the parser recognises: anything else
                    // lands on 'else -> Ignored'.
                    coroutineScope {
                        val listener = launch {
                            opened.lines.collect { line ->
                                val event = parser.parse(line)
                                if (promptSentAt != 0L && firstEventAt == 0L) {
                                    firstEventAt = System.currentTimeMillis()
                                    Log.i(TAG, "promptMs=${firstEventAt - promptSentAt}")
                                }
                                // The token accounting rides on the same frame as the text, so it is
                                // taken here rather than as an event of its own.
                                addUsage(assistantId, parser.takeUsage(), turnStartedAt, modelLabel)
                                when (event) {
                                    DshEvent.Initialized -> {
                                        // The handshake is what makes this process reusable: without the flag the next
                                        // turn refused to reuse it and paid the boot again.
                                        warm?.takeIf { it.session === opened }?.ready = true
                                        // The runtime answers with serverInfo only: it holds no session,
                                        // so a stored session has to be loaded before it can be prompted.
                                        opened.send(
                                            DshProtocol.resumeFrame(sessionId = parser.sessionIdInUse),
                                        )
                                    }
                                    DshEvent.Resumed -> {
                                        Log.i(TAG, "session resumed")
                                        loaded.add(conversation.sessionId)
                                        promptOnce()
                                    }
                                    DshEvent.ResumeMissed -> when {
                                        // Active in this very process: the prompt just continues it.
                                        warmHoldsSession() -> {
                                            Log.i(TAG, "resume refused: the prompt continues it")
                                            loaded.add(conversation.sessionId)
                                            promptOnce()
                                        }
                                        // Not loaded here, but it exists on disk — the page created it or
                                        // still holds it. Free it (the page's GUI switches to a fresh session)
                                        // and load it here; prompting directly dies with "already exists".
                                        DshMaintenance.sessionExistsOnDisk(application, conversation.sessionId) && recoveries < 3 -> {
                                            recoveries++
                                            if (DshWebServer.isRunning()) {
                                                Log.i(TAG, "the page holds the session: asking it to switch away")
                                                DshSessionOwner.releasePage()
                                                delay(2_500)
                                            }
                                            if (DshMaintenance.clearStaleSessionLock(
                                                    application,
                                                    conversation.sessionId,
                                                )
                                            ) {
                                                Log.i(TAG, "cleared a session lock nobody holds")
                                                delay(500)
                                            }
                                            warm?.loadedSession = false
                                            opened.send(DshProtocol.resumeFrame(sessionId = parser.sessionIdInUse))
                                        }
                                        else -> {
                                            Log.i(TAG, "no stored session yet: the prompt creates it")
                                            promptOnce()
                                        }
                                    }
                                    DshEvent.PromptAccepted -> promptOnce()
                                    // A command is already running; the receipt settles on the
                                    // completion notification instead of `turn/end`.
                                    DshEvent.CommandAccepted -> Log.i(TAG, "command accepted")
                                    is DshEvent.CommandCompleted -> {
                                        // The command's own text never streams, so it is the answer.
                                        if (event.response.isNotBlank()) appendText(assistantId, event.response)
                                        if (event.finishReason == "error") {
                                            throw TurnFailed(
                                                event.response.ifBlank { "DeepSeek Harness command failed" },
                                            )
                                        }
                                        throw TurnFinished()
                                    }
                                    is DshEvent.ServerRequest -> when (event.method) {
                                        // The harness waits on the user's answer: ask through the chat's approval panel
                                        // instead of allowing the tool blindly.
                                        "approval/request" -> registerApproval(assistantId, event)
                                        // A question needs a human: ask through the chat's question panel.
                                        "user-question/ask" -> registerQuestion(assistantId, event)
                                        else -> {
                                            Log.w(TAG, "refusing ${event.method}")
                                            opened.send(DshProtocol.serverRefusal(event.id, event.method))
                                        }
                                    }
                                    is DshEvent.PlanMode -> _planActive.value = event.active
                                    is DshEvent.Todos -> _todos.value = event.items
                                    is DshEvent.Text -> appendText(assistantId, event.delta)
                                    is DshEvent.Reasoning -> appendThought(assistantId, event.delta)
                                    is DshEvent.ToolStarted ->
                                        addTool(assistantId, event.callId, event.name, event.detail.orEmpty())
                                    is DshEvent.ToolCompleted ->
                                        completeTool(assistantId, event.callId, event.name, event.summary)
                                    DshEvent.TurnCompleted -> throw TurnFinished()
                                    is DshEvent.Failed -> {
                                        // Two ways the harness says "not yours": the process holds the id and refuses to
                                        // create it again (`already exists`), or another client holds it outright. Both
                                        // are answered by resuming, but only after the other side has let go — and the
                                        // other side here is the page's own harness, which is asked to release the
                                        // conversation by reloading it.
                                        val holdsIt = event.message.contains("already exists", ignoreCase = true) ||
                                            event.message.contains("owned by another", ignoreCase = true)
                                        if (holdsIt && recoveries < 3) {
                                            recoveries++
                                            if (DshWebServer.isRunning()) {
                                                // The page's harness holds the session in memory. Reloading the
                                                // page re-claims it on load, so the hand-over asks the GUI to switch
                                                // to a fresh session instead — that is what actually frees this one.
                                                if (DshSessionOwner.pageVisible) {
                                                    Log.i(TAG, "the page owns the session: asking it to release it")
                                                } else {
                                                    Log.i(TAG, "the retained page holds the session: asking it to release it")
                                                }
                                                DshSessionOwner.releasePage()
                                                delay(2_500)
                                            }
                                            // The claim was lost to the page: this process must re-load the
                                            // session, not keep treating it as active here.
                                            warm?.loadedSession = false
                                            Log.i(TAG, "the harness still holds the session: resuming it and asking again")
                                            // A killed harness leaves its lock behind, and a stale lock is what keeps
                                            // answering "already exists" long after the process is gone. The guard is
                                            // the file lock itself: tryLock only succeeds when no process holds it, so
                                            // a live harness's claim is never ripped away — even when its page is in
                                            // front of the user, which used to veto the clear and dead-end the turn.
                                            if (DshMaintenance.clearStaleSessionLock(
                                                    application,
                                                    conversation.sessionId,
                                                )
                                            ) {
                                                Log.i(TAG, "cleared a session lock nobody holds")
                                                delay(500)
                                            }
                                            loaded.add(conversation.sessionId)
                                            promptsSent = 0
                                            opened.send(
                                                DshProtocol.resumeFrame(sessionId = parser.sessionIdInUse),
                                            )
                                        } else {
                                            throw TurnFailed(event.message)
                                        }
                                    }
                                    // Only a dropped answer is worth reporting: the harness sends
                                    // plenty of notices the parser does not model.
                                    else -> if (
                                        line.contains("assistant/message") ||
                                        line.contains("turn/end")
                                    ) {
                                        Log.w(TAG, "dropped an answer event: session id mismatch?")
                                    }
                                }
                            }
                        }
                        // Subscribed now, so the answer cannot land in the void.
                        opened.awaitListener()
                        if (kept == null) {
                            opened.send(
                                DshProtocol.initializeFrame(
                                    cwd = workspace,
                                    provider = route.provider,
                                    model = route.model,
                                ),
                            )
                        } else if (conversation.sessionId in loaded) {
                            // Already active in this process: the prompt continues it as is, and the
                            // harness would refuse the resume anyway.
                            promptOnce()
                        } else {
                            // Already initialised: go straight to loading the stored session.
                            opened.send(DshProtocol.resumeFrame(sessionId = parser.sessionIdInUse))
                        }
                        listener.join()
                    }
                    // The stream closed without a verdict: the process died.
                    throw TurnFailed(describeDeath(opened))
                } catch (_: TurnFinished) {
                    Log.i(TAG, "turn finished: turn/end received")
                    true
                } catch (failed: TurnFailed) {
                    failTurn(failed.message ?: "DeepSeek Harness failed.")
                    false
                }
            }
            Log.i(TAG, "turn verdict: ended=$ended")
            endedCleanly = ended
            adoptedSessionId = parser.sessionIdInUse
            if (ended == null) {
                failTurn("DeepSeek Harness did not answer in time.")
            } else if (ended) {
                promote = true
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "dsh turn failed", error)
            failTurn(error.message ?: "DeepSeek Harness could not start.")
        } finally {
            val finished = session
            // Remember the session the harness actually answered under: a resumed harness keeps its
            // own id, and the next turn has to prompt that one to stay in the same conversation.
            val adoptedId = adoptedSessionId.orEmpty()
            if (adoptedId.isNotBlank() && adoptedId != conversation.sessionId) {
                _conversations.value = _conversations.value.map {
                    if (it.id == conversation.id) it.copy(sessionId = adoptedId) else it
                }
                persistConversations()
            }
            // A process that is kept is not shut down: the next message in this conversation answers
            // without paying the boot again. It is closed by dropWarm (new chat, restart, stop), and
            // the harness is always asked to shut down before the pipe closes so the guest exits on
            // its own terms instead of being killed under proot.
            if (warm?.session !== finished || endedCleanly != true) dropWarmIfOurs(finished)
            if (activeSession === session) activeSession = null
            // Nothing is dropped here. The page hands itself over: opening it releases this process, and a message
            // typed there asks for the same through the page hook. Closing the warm session at the end of every turn
            // (while the page merely existed) made each message pay the 25-40 s boot again.
            clearInteractiveRequests()
            finishStreaming()
            // The page's harness keeps its own copy of this conversation and a browser reload does NOT
            // make it re-read the file (verified on device: after a chat turn the reloaded page still
            // showed the previous transcript). Do not restart it here any more: the page asks the user
            // once (chip) and the reload is tried first. Measured on device: only a boot re-reads the
            // session, so the chip is what makes that boot explicit instead of a silent background one.
            if (endedCleanly == true && !answeredByPage && DshWebServer.isRunning()) {
                DshSessionOwner.markPageStale(prompt)
            }
            // A handover that arrived mid-turn was held back so the answer could finish. Now that the turn is over,
            // the page gets the process it asked for — a second or two late instead of never.
            if (handoverPending) {
                handoverPending = false
                Log.i(TAG, "turn ended: handing the warm process over to the page")
                backendScope.launch { runCatching { closeWarmNow("deferred") } }
            }
        }
    }

    /**
     * Why a session that promised an answer stopped without one.
     *
     * The harness writes its real reason to stderr (a rejected profile patch, an
     * unusable provider, an exhausted quota) and keeps stdout for the protocol, so
     * the tail is the only evidence there is; showing it in the chat turns a mute
     * "it stopped" into something that can be acted on.
     */
    private fun describeDeath(session: DshSession): String {
        val tail = session.diagnostics().takeLast(3).joinToString(" · ").take(400)
        return if (tail.isBlank()) {
            "DeepSeek Harness stopped before it finished the answer."
        } else {
            "DeepSeek Harness stopped before it finished the answer: $tail"
        }
    }

    private fun finishStreaming() {
        _isStreaming.value = false
        setMessages(_messages.value.map { if (it.isStreaming) it.copy(isStreaming = false) else it })
        saveMessages()
        scheduleIdleStop()
        notifyIfInBackground()
        store.currentConversation.value?.let { refreshSubagents(it) }
        deliverQueued()
    }

    /**
     * A turn can take minutes; if the user left the app, say the answer is ready instead of leaving
     * it unseen. In the foreground the chat already shows it, so nothing is posted.
     */
    private fun notifyIfInBackground() {
        if (com.example.gemini.data.AppVisibility.inForeground) return
        if (_conversationError.value != null) return
        val answer = _messages.value.lastOrNull { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }
            ?: return
        runCatching {
            com.example.gemini.data.notifications.AgentNotifications.turnFinished(
                application,
                "DeepSeek Harness",
                answer.content,
            )
        }
    }

    /**
     * Closes the warm harness after it has been unused for [DshPreferences.idleStopMinutes].
     *
     * Without this a Node runtime, its plugins and the model connection stayed alive until the app
     * died, which is what upstream's idle stop exists to prevent.
     */
    /** Set when the app went to the background: closes the warm harness unless the app comes back first. */
    private var warmReleaseJob: Job? = null

    /**
     * Closes the warm harness after [delayMs], for a screen nobody is looking at.
     *
     * A Node harness is the largest thing this app holds, and a backgrounded app serves no turn from it.
     * A running turn is not cut: [dropWarm] defers until the turn ends.
     */
    fun releaseWarmSoon(delayMs: Long = 5 * 60_000) {
        warmReleaseJob?.cancel()
        warmReleaseJob = backendScope.launch {
            delay(delayMs)
            if (_isStreaming.value) return@launch
            Log.i(TAG, "background release: closing the warm harness after ${delayMs / 1000}s")
            dropWarm()
        }
    }

    /** The app is back in front: the pending background release no longer applies. */
    fun cancelWarmRelease() {
        warmReleaseJob?.cancel()
        warmReleaseJob = null
    }

    private fun scheduleIdleStop() {
        idleStopJob?.cancel()
        // The user's setting also governs the web harness, where a longer window is useful. The chat's
        // process is the expensive one (~400 MB of Node), and ten minutes is long enough that a pause in
        // the conversation does not cost a boot.
        val minutes = prefs.idleStopMinutesNow().let { if (it <= 0) 0 else minOf(it, 10) }
        if (minutes <= 0) return
        idleStopJob = backendScope.launch {
            delay(minutes * 60_000L)
            if (_isStreaming.value) return@launch
            Log.i(TAG, "idle stop: closing the warm harness after $minutes min")
            dropWarm()
        }
    }

    private fun failTurn(message: String) {
        Log.i(TAG, "failTurn: $message")
        _conversationError.value = friendlyError(message)
        setMessages(_messages.value.map { if (it.isStreaming) it.copy(isStreaming = false) else it })
        saveMessages()
    }

    /**
     * The harness reports failures from inside its own provider layer — "no API key for provider route
     * 'deepseek-official'" after a data reset is the common one — and that sentence tells a user nothing they can
     * act on. Anything recognisable gets a line that says what to do, with the original kept below it for bug reports.
     */
    private fun friendlyError(message: String): String = when {
        // The provider's own router answers 404 in plain text ("404 page not found" is NVIDIA's wording, not ours)
        // when the model id is not one it serves, and the harness passes the id through verbatim. Name the route:
        // the generic line leaves the user looking at the key and the network instead of the field that is wrong.
        message.contains("404") || message.contains("page not found", ignoreCase = true) -> {
            val route = prefs.route.value
            "Providerul a răspuns 404 pentru modelul \"${route.model}\" (${route.provider}): id-ul nu există la el. " +
                "Alege un model din lista providerului (Settings → Provideri și modele, sau pastila de sus) și " +
                "trimite din nou.\n\n$message"
        }
        message.contains("no API key", ignoreCase = true) ||
            message.contains("credentials service", ignoreCase = true) ->
            "DeepSeek Harness has no key for this model's provider. Add one in Settings → Providers (or pick another " +
                "model from the pill above) and send the message again.\n\n$message"
        // A 401 is the provider rejecting the key, not the harness failing. Say which variable and where to fix it:
        // the raw body ("Invalid credential", "Invalid JWT serialization") points at nothing the user can see.
        message.contains("401") ||
            message.contains("Invalid credential", ignoreCase = true) ||
            message.contains("Unauthorized", ignoreCase = true) -> {
            val route = prefs.route.value
            "Providerul a refuzat cheia (401) pentru ${route.provider}/${route.model}. " +
                "Variabila citită e ${prefs.keyEnvFor(route)}. Pune o cheie validă pentru acest provider în " +
                "Settings → DSH → Rută (câmpul API key), apasă Salvează, apoi trimite din nou.\n\n$message"
        }
        // One harness client per session: the page is open and has it. Said plainly, because the raw line reads like a
        // crash and the remedy is a tap.
        message.contains("owned by another", ignoreCase = true) ||
            message.contains("already exists", ignoreCase = true) ->
            "This conversation is open in the DSH page. Go back to the page's chat list (or tap refresh there) and " +
                "send again — the harness gives a session to one client at a time.\n\n$message"
        else -> message
    }

    // ── message mutation ────────────────────────────────────────────────────

    private fun setMessages(messages: List<ChatMessage>) {
        _messages.value = messages
    }

    private fun appendText(messageId: String, delta: String) {
        setMessages(
            _messages.value.map {
                if (it.id == messageId) it.copy(content = it.content + delta) else it
            },
        )
    }

    private fun appendThought(messageId: String, delta: String) {
        setMessages(
            _messages.value.map {
                if (it.id == messageId) it.copy(thoughtText = (it.thoughtText.orEmpty() + delta)) else it
            },
        )
    }

    /**
     * The summary of a turn that the page's harness answered, read back from the session file.
     *
     * The harness stores one `assistant/message` per step, each with its own accounting and completion time, and a
     * `step/start` before it. The turn's numbers are therefore sums over the steps it added, and its duration is
     * the last completion minus the first request start - the same wall clock the original app shows. A store with
     * no accounting (an older harness, an adapter that reports none) yields null instead of a row of zeroes.
     */
    private fun webTurnUsage(rows: List<com.example.gemini.data.agent.dsh.DshDiskSessions.DiskMessage>, modelLabel: String): TokenUsage? {
        val steps = rows.filter { it.role == "assistant" && it.usage != null }
        val summed = steps.mapNotNull { it.usage }.fold(DshUsage()) { acc, step -> acc.plus(step) }
        if (summed.inputTokens + summed.outputTokens + summed.cacheReadTokens + summed.cacheWriteTokens <= 0) return null
        val firstStart = steps.firstOrNull { it.stepStartMs > 0 }?.stepStartMs
        val startedAt = firstStart ?: rows.firstOrNull()?.timeMs ?: 0L
        val endedAt = steps.lastOrNull()?.timeMs ?: 0L
        return TokenUsage(
            promptTokens = summed.inputTokens,
            outputTokens = summed.outputTokens,
            cachedTokens = summed.cacheReadTokens,
            cacheCreationTokens = summed.cacheWriteTokens,
            totalTokens = summed.inputTokens + summed.outputTokens + summed.cacheReadTokens + summed.cacheWriteTokens,
            durationMs = if (startedAt > 0 && endedAt > startedAt) endedAt - startedAt else 0L,
            model = steps.lastOrNull()?.model ?: modelLabel,
        )
    }

    /** Attaches an exact summary to an already-created assistant message. */
    private fun setUsage(messageId: String, usage: TokenUsage) {
        Log.i(
            TAG,
            "page turn usage: in=${usage.promptTokens} out=${usage.outputTokens} cache=${usage.cachedTokens} " +
                "written=${usage.cacheCreationTokens} total=${usage.totalTokens} ms=${usage.durationMs} " +
                "model=${usage.model}",
        )
        setMessages(_messages.value.map { message ->
            if (message.id == messageId) message.copy(tokenUsage = usage) else message
        })
    }

    private fun addUsage(messageId: String, usage: DshUsage?, startedAt: Long, modelLabel: String) {
        if (usage == null) return
        // The step's input is the conversation as the model saw it, so this is the live context size.
        if (usage.inputTokens > 0) _contextTokens.value = usage.inputTokens
        setMessages(
            _messages.value.map { message ->
                if (message.id != messageId) return@map message
                val previous = message.tokenUsage
                message.copy(
                    tokenUsage = TokenUsage(
                        promptTokens = (previous?.promptTokens ?: 0) + usage.inputTokens,
                        outputTokens = (previous?.outputTokens ?: 0) + usage.outputTokens,
                        cachedTokens = (previous?.cachedTokens ?: 0) + usage.cacheReadTokens,
                        cacheCreationTokens = (previous?.cacheCreationTokens ?: 0) + usage.cacheWriteTokens,
                        // The harness's own total includes the cache buckets; using input+output here made "Total" mean
            // one thing on the SDK path and another for a reply read back from the same session file.
            totalTokens = (previous?.totalTokens ?: 0) + usage.inputTokens + usage.outputTokens +
                usage.cacheReadTokens + usage.cacheWriteTokens,
                        durationMs = System.currentTimeMillis() - startedAt,
                        model = modelLabel,
                    ),
                )
            },
        )
    }

    private fun addTool(messageId: String, callId: String, name: String, detail: String) {
        setMessages(
            _messages.value.map { message ->
                if (message.id != messageId) return@map message
                message.copy(
                    toolCalls = message.toolCalls + ToolCall(
                        id = callId,
                        name = name,
                        toolType = ToolType.BASH,
                        command = detail,
                        status = "RUNNING",
                    ),
                )
            },
        )
    }

    private fun completeTool(messageId: String, callId: String, name: String, summary: String) {
        setMessages(
            _messages.value.map { message ->
                if (message.id != messageId) return@map message
                val existing = message.toolCalls.indexOfFirst { it.id == callId }
                if (existing < 0) return@map message
                message.copy(
                    toolCalls = message.toolCalls.toMutableList().also { calls ->
                        calls[existing] = calls[existing].copy(
                            name = calls[existing].name.ifBlank { name },
                            status = if (summary.contains("fail", ignoreCase = true)) "FAILED" else "SUCCESS",
                            output = summary,
                        )
                    },
                )
            },
        )
    }

    // ── interactive requests the harness is blocked on ─────────────────────

    private fun appendToolCall(messageId: String, toolCall: ToolCall) {
        setMessages(_messages.value.map { message ->
            if (message.id == messageId) message.copy(toolCalls = message.toolCalls + toolCall) else message
        })
    }

    private fun markToolCall(id: String, status: String, output: String? = null) {
        setMessages(_messages.value.map { message ->
            if (message.toolCalls.none { it.id == id }) return@map message
            message.copy(
                toolCalls = message.toolCalls.map {
                    if (it.id == id) it.copy(status = status, output = output ?: it.output) else it
                },
            )
        })
    }

    /**
     * The turn the user is answering ended (or never completed): the harness stopped waiting, so any
     * request still on screen is dead and its card is settled as rejected.
     */
    private fun clearInteractiveRequests() {
        if (pendingServerRequests.isNotEmpty()) {
            Log.i(TAG, "dropping ${pendingServerRequests.size} unanswered harness request(s)")
        }
        pendingServerRequests.clear()
        if (_pendingApprovals.value.isNotEmpty()) _pendingApprovals.value = emptyList()
        setMessages(_messages.value.map { message ->
            if (message.toolCalls.none { it.status == "PENDING_APPROVAL" || it.status == "AWAITING_CHOICE" }) return@map message
            message.copy(
                toolCalls = message.toolCalls.map {
                    if (it.status == "PENDING_APPROVAL" || it.status == "AWAITING_CHOICE") {
                        it.copy(status = "REJECTED", output = "The turn ended")
                    } else {
                        it
                    }
                },
            )
        })
    }

    /** The harness is blocked on an approval: show it in the chat instead of auto-allowing it. */
    private fun registerApproval(assistantId: String, event: DshEvent.ServerRequest) {
        val scraped = scrapeApproval(event.params)
        val toolCall = ToolCall(
            id = "dsh-approval-${UUID.randomUUID()}",
            name = scraped.name,
            toolType = if (scraped.isCommand) ToolType.BASH else ToolType.UNKNOWN,
            command = scraped.detail,
            status = "PENDING_APPROVAL",
        )
        pendingServerRequests[toolCall.id] = PendingServerRequest(event.id, event.method)
        appendToolCall(assistantId, toolCall)
        _pendingApprovals.value = _pendingApprovals.value + DshPendingApproval(toolCall, assistantId)
        saveMessages()
        Log.i(TAG, "approval requested for '${scraped.name}'; waiting for the user")
    }

    /**
     * A page-owned turn's approval arrived over the subscriber's mux socket (there is no SDK session to
     * answer). Mirrors [registerApproval] but records the web clientId/eventId so [resolveApproval] can
     * route the answer back to the page instead of the closed session.
     */
    private fun registerWebApproval(assistantId: String, clientId: String, eventId: String, params: JsonObject?) {
        val scraped = scrapeApproval(params)
        val toolCall = ToolCall(
            id = "dsh-approval-${UUID.randomUUID()}",
            name = scraped.name,
            toolType = if (scraped.isCommand) ToolType.BASH else ToolType.UNKNOWN,
            command = scraped.detail,
            status = "PENDING_APPROVAL",
        )
        pendingServerRequests[toolCall.id] =
            PendingServerRequest(JsonPrimitive(eventId), "approval/request", webEvent = clientId to eventId)
        appendToolCall(assistantId, toolCall)
        _pendingApprovals.value = _pendingApprovals.value + DshPendingApproval(toolCall, assistantId)
        saveMessages()
        Log.i(TAG, "web approval requested for '${scraped.name}'; waiting for the user")
    }

    /** A stale web approval was dismissed by the page: drop it from the panel as cancelled. */
    private fun dismissWebApproval(eventId: String) {
        val toolCallId = pendingServerRequests.entries.firstOrNull { it.value.webEvent?.second == eventId }?.key
            ?: run {
                Log.i(TAG, "web cancel for unknown event $eventId")
                return
            }
        pendingServerRequests.remove(toolCallId)
        markToolCall(toolCallId, "REJECTED", "Cancelled by the page")
        _pendingApprovals.value = _pendingApprovals.value.filterNot { it.toolCall.id == toolCallId }
        saveMessages()
    }

    /**
     * Opens the web approval subscriber for a page-owned turn. Returns null (and the turn falls through
     * to the prompt as if nothing changed) when the page is unreachable or does not answer `ready` in
     * time — in that case the page answers its own approvals exactly as before this bridge existed.
     */
    private suspend fun openWebSubscriber(assistantId: String, baseUrl: String): DshWebEventSubscriber? {
        val origin = runCatching { URL(baseUrl) }.getOrNull() ?: return null
        val authority = "${origin.host}:${origin.port}"
        val cookie = DshWebBridge.cookieFor(application, authority) ?: run {
            Log.w(TAG, "no signing secret for $authority; cannot open the web approval stream")
            return null
        }
        lateinit var subscriber: DshWebEventSubscriber
        subscriber = DshWebEventSubscriber(object : DshWebEventSubscriber.Callbacks {
            override fun onApproval(eventId: String, agentId: String?, params: JsonObject?) {
                val clientId = subscriber.currentClientId ?: return
                registerWebApproval(assistantId, clientId, eventId, params)
            }

            override fun onCancel(eventId: String) = dismissWebApproval(eventId)
        })
        val ready = runCatching { subscriber.start(authority, cookie) }.getOrDefault(false)
        if (!ready) {
            Log.w(TAG, "web approval stream not ready; the page will answer its own approvals")
            subscriber.close()
            return null
        }
        return subscriber
    }

    private fun closeWebSubscriber(subscriber: DshWebEventSubscriber?) {
        if (subscriber == null) return
        if (webSubscriber === subscriber) webSubscriber = null
        runCatching { subscriber.close() }
    }

    /** A question the harness cannot answer itself: asks it through the chat's question panel. */
    private fun registerQuestion(assistantId: String, event: DshEvent.ServerRequest) {
        val questionnaire = synthesizeQuestionnaire(event.params)
        val toolCall = ToolCall(
            id = "dsh-question-${UUID.randomUUID()}",
            name = "question",
            toolType = ToolType.ASK_CHOICE,
            command = questionnaire.questions.firstOrNull()?.prompt.orEmpty().take(200),
            status = "AWAITING_CHOICE",
            questionnaire = questionnaire,
        )
        pendingServerRequests[toolCall.id] = PendingServerRequest(event.id, event.method)
        appendToolCall(assistantId, toolCall)
        saveMessages()
        Log.i(TAG, "question asked by the harness; waiting for the user")
    }

    /** Allow once: the harness proceeds with the tool it asked about. */
    fun approveTool(toolCall: ToolCall) = resolveApproval(toolCall, approved = true, feedback = null)

    /** Approves the pending approval identified by its [key] (Teams' approval broker). */
    fun approve(key: String) {
        _pendingApprovals.value.firstOrNull { it.key == key }?.toolCall?.let { approveTool(it) }
    }

    /** Deny, optionally with the reason the user typed: the harness fails the turn instead of hanging. */
    fun rejectTool(toolCall: ToolCall, reason: String? = null) = resolveApproval(toolCall, approved = false, feedback = reason)

    fun approveAll() = _pendingApprovals.value.toList().forEach { approveTool(it.toolCall) }

    fun rejectAll(reason: String? = null) = _pendingApprovals.value.toList().forEach { rejectTool(it.toolCall, reason) }

    private fun resolveApproval(toolCall: ToolCall, approved: Boolean, feedback: String?) {
        val pending = pendingServerRequests.remove(toolCall.id)
        if (pending == null) {
            Log.w(TAG, "approval ${toolCall.id} is no longer pending")
        } else {
            val web = pending.webEvent
            if (web != null) {
                // Page-owned turn: there is no SDK session to answer (it was released to the page). Route
                // the user's decision back over the subscriber's mux socket instead.
                val (clientId, eventId) = web
                val subscriber = webSubscriber
                if (subscriber == null) {
                    Log.w(TAG, "web approval ${toolCall.id} has no subscriber; the answer is dropped")
                } else {
                    runCatching { subscriber.answer(clientId, eventId, approved, feedback) }
                        .onFailure { Log.w(TAG, "could not answer the web approval: ${it.message}") }
                }
            } else {
                val session = activeSession ?: warm?.session
                backendScope.launch {
                    if (session == null) {
                        Log.w(TAG, "the harness session is gone; the answer is dropped")
                        return@launch
                    }
                    val frame = if (approved) {
                        DshProtocol.serverApproved(pending.serverRequestId)
                    } else {
                        DshProtocol.serverDenied(pending.serverRequestId, pending.method, feedback)
                    }
                    runCatching { session.send(frame) }
                        .onFailure { Log.w(TAG, "could not answer the harness: ${it.message}") }
                }
            }
        }
        markToolCall(
            toolCall.id,
            if (approved) "SUCCESS" else "REJECTED",
            if (approved) "Approved" else feedback?.takeIf { it.isNotBlank() } ?: "Denied",
        )
        _pendingApprovals.value = _pendingApprovals.value.filterNot { it.toolCall.id == toolCall.id }
        saveMessages()
        Log.i(TAG, "approval for '${toolCall.name}' ${if (approved) "allowed" else "denied"}")
    }

    /** Answers a `user-question/ask` request through the question panel. */
    fun submitChoices(toolCall: ToolCall, responses: List<com.example.gemini.data.remote.dto.AskQuestionResponseItemDto>) {
        val pending = pendingServerRequests.remove(toolCall.id)
        if (pending == null) {
            Log.w(TAG, "question ${toolCall.id} is no longer pending")
            return
        }
        val session = activeSession ?: warm?.session
        backendScope.launch {
            if (session == null) {
                Log.w(TAG, "the harness session is gone; the answer is dropped")
                return@launch
            }
            val frame = DshProtocol.serverReply(pending.serverRequestId, questionAnswers(responses))
            runCatching { session.send(frame) }
                .onFailure { Log.w(TAG, "could not answer the harness: ${it.message}") }
        }
        val summary = responses.mapNotNull { r ->
            r.writeInResponse?.takeIf { it.isNotBlank() }
                ?: r.selectedOptionIds?.mapNotNull { id -> r.options.firstOrNull { it.id == id }?.text }
                    ?.takeIf { it.isNotEmpty() }?.joinToString(", ")
        }.joinToString(" · ").ifBlank { "Answered" }
        markToolCall(toolCall.id, "SUCCESS", summary)
        saveMessages()
    }

    /** Declines a question; the harness reads `cancelled` and stops waiting. */
    fun cancelChoices(toolCall: ToolCall) {
        val pending = pendingServerRequests.remove(toolCall.id)
        if (pending != null) {
            val session = activeSession ?: warm?.session
            backendScope.launch {
                if (session == null) {
                    Log.w(TAG, "the harness session is gone; the cancellation is dropped")
                    return@launch
                }
                val frame = DshProtocol.serverReply(pending.serverRequestId, buildJsonObject { put("cancelled", true) })
                runCatching { session.send(frame) }
                    .onFailure { Log.w(TAG, "could not cancel the harness question: ${it.message}") }
            }
        }
        markToolCall(toolCall.id, "REJECTED", "Skipped")
        saveMessages()
    }

    private fun questionAnswers(responses: List<com.example.gemini.data.remote.dto.AskQuestionResponseItemDto>) =
        buildJsonObject {
            put("cancelled", false)
            put("items", JsonArray(responses.map { r ->
                buildJsonObject {
                    put("question", r.question)
                    put("isMultiSelect", r.isMultiSelect ?: false)
                    put("skipped", r.skipped ?: false)
                    r.selectedOptionIds?.let { ids -> put("selectedOptionIds", JsonArray(ids.map { JsonPrimitive(it) })) }
                    r.writeInResponse?.takeIf { it.isNotBlank() }?.let { put("writeInResponse", it) }
                    put("options", JsonArray(r.options.map { o -> buildJsonObject { put("id", o.id); put("text", o.text) } }))
                }
            }))
            put("answers", JsonArray(responses.map { r ->
                buildJsonObject {
                    put("question", r.question)
                    val answer = r.writeInResponse?.takeIf { it.isNotBlank() }
                        ?: r.selectedOptionIds?.mapNotNull { id -> r.options.firstOrNull { it.id == id }?.text }
                            ?.takeIf { it.isNotEmpty() }?.joinToString(", ")
                        ?: ""
                    put("answer", answer)
                }
            }))
        }


    private fun firstString(obj: JsonObject?, vararg keys: String): String? =
        obj?.let { o -> keys.firstNotNullOfOrNull { k -> o[k]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } } }

    private fun firstBool(obj: JsonObject?, vararg keys: String): Boolean? =
        // `booleanOrNull` hangs off JsonPrimitive, not off the element the index returns.
        obj?.let { o -> keys.firstNotNullOfOrNull { k -> o[k]?.jsonPrimitive?.booleanOrNull } }

    private fun synthesizeQuestionnaire(params: JsonObject?): ChoiceQuestionnaire {
        fun questionsArray(o: JsonObject?): JsonArray? {
            if (o == null) return null
            for (key in listOf("questions", "items", "prompts", "entries")) {
                (o[key] as? JsonArray)?.let { return it }
            }
            return o.values.filterIsInstance<JsonArray>().firstOrNull { array -> array.firstOrNull() is JsonObject }
        }
        val questions = questionsArray(params)?.mapNotNull { element ->
            val q = element as? JsonObject ?: return@mapNotNull null
            val prompt = firstString(q, "question", "text", "prompt", "title", "label", "message", "header", "body")
                ?: return@mapNotNull null
            val multi = firstBool(q, "isMultiSelect", "multiSelect", "multiple", "multi", "is_multi_select") ?: false
            val allowCustom =
                firstBool(q, "allowCustomAnswer", "custom", "freeText", "allowFreeText", "allowCustom", "writeIn", "allow_write_in") ?: true
            val options = (q["options"] as? JsonArray)?.mapNotNull { opt ->
                when (opt) {
                    is JsonPrimitive -> opt.contentOrNull?.takeIf { it.isNotBlank() }?.let { text -> ChoiceOption(label = text) }
                    is JsonObject -> firstString(opt, "label", "text", "value", "title", "option", "name")?.let { label ->
                        ChoiceOption(label = label, description = firstString(opt, "description", "detail", "hint", "summary"))
                    }
                    else -> null
                }
            }.orEmpty()
            ChoiceQuestion(prompt = prompt, isMultiSelect = multi, options = options, allowCustomAnswer = allowCustom)
        }.orEmpty()
        if (questions.isNotEmpty()) {
            return ChoiceQuestionnaire(title = "DeepSeek Harness asks", questions = questions)
        }
        // Fallback: one free-text question, so the turn unblocks through the panel instead of being cancelled outright.
        val prompt = firstString(params, "question", "text", "prompt", "title", "message", "body")
            ?: "DeepSeek Harness needs your input" + (params?.let { "\n\n${it.toString().take(600)}" } ?: "")
        return ChoiceQuestionnaire(
            title = "DeepSeek Harness asks",
            questions = listOf(ChoiceQuestion(prompt = prompt, options = emptyList(), allowCustomAnswer = true)),
        )
    }

    // ── pre-warm and disk merge ──────────────────────────────────────────────

    /** Boots the sdk process for the current conversation so the next turn can reuse it. Safe to call any time. */
    fun prewarmNow() = prewarmForCurrentChat()

    private val prewarming = AtomicBoolean(false)

    /**
     * The boot in flight and the chat it is booting for.
     *
     * A prewarm starts when the chat screen takes focus, which is usually a second or two before the user hits send —
     * so the first message of a chat used to open a *second* process next to the one already booting and pay the whole
     * 20-25 s anyway. A turn that finds a boot in flight for its own conversation waits for that one instead.
     */
    @Volatile private var prewarmJob: kotlinx.coroutines.Job? = null
    @Volatile private var prewarmConversationId: String? = null

    /**
     * Boots the sdk process for the current conversation without prompting, so the next chat turn reuses a live
     * harness instead of paying the PRoot boot again. Never provisions anything, never prompts.
     */
    private fun prewarmForCurrentChat() {
        // The page is the session's writer while it is up: a chat turn goes through its process, so an
        // SDK booted behind it holds no claim on the session and only burns CPU. This is the path that
        // still started one 5.7 s after a page send (the log showed "dsh sdk spawned" -> "ready in 26.9 s").
        if (DshSessionOwner.pageVisible) return
        if (warm != null || _isStreaming.value) {
            Log.d(TAG, "prewarm skipped: a warm process is already held or a turn is running")
            return
        }
        val conversation = store.currentConversation.value ?: return
        if (conversation.agent != AgentKind.DEEPSEEK_HARNESS) return
        // The retained page also holds the session while it is off screen, and a chat turn now runs through it
        // there too: booting an SDK behind it would fight for the same session and burn CPU for nothing.
        if (DshWebServer.isRunning() && DshSessionOwner.activeSessionId() == conversation.sessionId) {
            Log.d(TAG, "prewarm skipped: the retained page holds this session")
            return
        }
        if (!prewarming.compareAndSet(false, true)) return
        val route = resolvedRoute(prefs.route.value)
        val workspace = dshGuestWorkspace(conversation)
        prewarmConversationId = conversation.id
        prewarmJob = backendScope.launch {
            try {
                val started = System.currentTimeMillis()
                val host = host()
                if (!runCatching { host.available() }.getOrDefault(false)) {
                    Log.d(TAG, "prewarm skipped: the harness is not installed")
                    return@launch
                }
                val session = host.open(
                    DshSessionRequest(
                        setupId = conversation.sessionId,
                        workspace = workspace,
                        route = route,
                        environment = guestEnvironment(route),
                    ),
                )
                if (warm == null) {
                    // The handshake is part of warming: without it the process is only a pipe, and the next turn's
                    // prompt dies with "SDK server is not initialized". Lines are a SharedFlow, so watching them here
                    // does not steal the copy the turn collects later.
                    runCatching {
                        val parser = DshSdkParser(conversation.sessionId)
                        // The same order the turn uses: start the collector, wait for it to be attached
                        // (`awaitListener`), only then write the frame. Sending first is what lost the
                        // answer: `lines` has no replay, so a reply that arrives before a subscriber is
                        // dropped, and the prewarm then sat out its whole 180 s timeout.
                        val answered = withTimeoutOrNull(PREWARM_READY_MS) {
                            coroutineScope {
                                val waiter = async {
                                    session.lines.first { line: String ->
                                        parser.parse(line) is DshEvent.Initialized
                                    }
                                }
                                session.awaitListener()
                                session.send(
                                    DshProtocol.initializeFrame(
                                        cwd = workspace,
                                        provider = route.provider,
                                        model = route.model,
                                    ),
                                )
                                waiter.await()
                            }
                        }
                        if (answered != null) {
                            warm = WarmSession(conversation.id, route, workspace, session, ready = true)
                            Log.i(TAG, "prewarm: sdk process ready in ${System.currentTimeMillis() - started}ms")
                        } else {
                            // The harness prints its reason on stderr; without this line a dead session says only
                            // "no answer" and the cause (a bad patch, a blocked MCP client) stays invisible.
                            val tail = runCatching { session.diagnostics().takeLast(8).joinToString(" · ") }
                                .getOrDefault("")
                            Log.w(TAG, "prewarm: no answer to initialize, closing the process" +
                                if (tail.isBlank()) "" else " (stderr: ${tail.take(600)})")
                            runCatching { session.close() }
                        }
                    }.onFailure { Log.w(TAG, "prewarm handshake failed: ${it.message}") }
                } else {
                    // Someone else won the race; this one is closed instead of leaked.
                    runCatching { session.close() }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "prewarm failed: ${t.message}")
            } finally {
                prewarming.set(false)
            }
        }
    }

    /** Folds whatever the harness wrote to disk since the last look into the open chat. */
    /**
     * Prepends the page of stored messages that comes before the oldest one in memory.
     *
     * The page boundary is matched against the first loaded message so a re-read of the same window
     * cannot show a turn twice.
     */
    fun loadOlder() {
        val conversation = store.currentConversation.value ?: return
        val from = oldestLoaded
        if (from <= 0) {
            _hasOlder.value = false
            return
        }
        backendScope.launch {
            val skip = (from - PAGE).coerceAtLeast(0)
            val older = runCatching {
                DshDiskSessions.transcript(application, conversation.sessionId, limit = from - skip, skip = skip)
            }.getOrDefault(emptyList())
            if (older.isEmpty()) {
                _hasOlder.value = false
                return@launch
            }
            val current = _messages.value
            val mapped = older.map { message ->
                ChatMessage(
                    conversationId = conversation.id,
                    role = if (message.role == "assistant") MessageRole.ASSISTANT else MessageRole.USER,
                    content = message.text,
                    tokenUsage = message.tokenUsageOrNull(),
                )
            }
            val first = current.firstOrNull()
            val deduped = if (first == null) {
                mapped
            } else {
                mapped.dropLastWhile { it.content == first.content }
            }
            if (deduped.isEmpty()) {
                oldestLoaded = skip
                _hasOlder.value = skip > 0
                return@launch
            }
            setMessages(deduped + current)
            writeMessages(conversation.id, deduped + current)
            oldestLoaded = skip
            _hasOlder.value = skip > 0
            Log.i(TAG, "loaded ${deduped.size} older message(s) from the container")
        }
    }

    /**
     * Refreshes the subagent chats of [conversation] from the session store: a child carries its
     * parent's session id in the header, which the reader now returns for every chat.
     */
    private fun refreshSubagents(conversation: Conversation) {
        backendScope.launch {
            val all = runCatching { DshDiskSessions.list(application) }.getOrDefault(emptyList())
            val mine = all.filter { it.parentId == conversation.sessionId }
            if (store.currentConversation.value?.id == conversation.id) _subagents.value = mine
        }
    }

    private fun mergeDiskTranscript(conversation: Conversation) {
        if (_isStreaming.value) {
            Log.d(TAG, "disk merge skipped: a turn is in flight")
            return
        }
        // One merge at a time, and never two sooner than MERGE_MIN_GAP_MS apart: every merge is a proot+node
        // boot, and the store is rewritten while the harness works. A store event that lands mid-merge is folded
        // into one trailing pass, so a burst costs one boot instead of one boot per event.
        if (!merging.compareAndSet(false, true)) {
            mergeAgain.set(true)
            return
        }
        backendScope.launch {
            try {
                val sinceLast = System.currentTimeMillis() - lastMergeMs.get()
                if (sinceLast in 0 until MERGE_MIN_GAP_MS) delay(MERGE_MIN_GAP_MS - sinceLast)
                lastMergeMs.set(System.currentTimeMillis())
                mergeDiskTranscriptNow(conversation)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w(TAG, "disk merge failed: ${error.message}")
            } finally {
                merging.set(false)
                // The trailing pass serves whatever chat is open now, not the one that started this merge: the
                // user may have switched while it ran, and the switch itself was folded into this flag.
                if (mergeAgain.getAndSet(false)) {
                    store.currentConversation.value
                        ?.takeIf { it.agent == AgentKind.DEEPSEEK_HARNESS }
                        ?.let { mergeDiskTranscript(it) }
                }
            }
        }
    }

    private suspend fun mergeDiskTranscriptNow(conversation: Conversation) {
        // One reader run for both the total and the page (see TranscriptPage): the merge used to ask twice.
        val page = DshDiskSessions.page(application, conversation.sessionId, limit = PAGE)
        val total = page.total
        val skip = (total - PAGE).coerceAtLeast(0)
        val disk = page.messages
        if (_messages.value.isEmpty()) {
            oldestLoaded = skip
            _hasOlder.value = skip > 0
        }
        if (disk.isEmpty()) return
        if (store.currentConversation.value?.id != conversation.id) return
        if (_isStreaming.value) return
        val current = _messages.value
        val merged = DshTranscriptMerge.merge(conversation.id, current, disk)
        if (merged === current) {
            Log.d(TAG, "disk merge: nothing new")
            return
        }
        setMessages(merged)
        writeMessages(conversation.id, merged)
        Log.i(TAG, "merged ${merged.size - current.size} disk message(s) into the open chat")
    }

    /**
     * Watches the harness's session store in the guest filesystem (it maps straight onto the host fs), so a turn
     * the user ran in the web page shows up in the chat without an app foreground or a manual refresh.
     */
    private fun watchDiskSessions() {
        // A second start() must not leave the previous observer running: each one has its own debounce, so a
        // leaked watcher multiplies the merge calls that the gate then has to collapse.
        runCatching { diskWatcher?.stopWatching() }
        diskWatcher = null
        val dir = File(
            com.example.gemini.data.local.LocalEnvironmentManager.getUbuntuRootDir(application),
            "root/.dsh/storages/session_projcache/sessions",
        )
        if (!dir.isDirectory) {
            Log.i(TAG, "disk session store not found at $dir; watcher disabled")
            return
        }
        runCatching {
            val debounce = AtomicLong(0)
            diskWatcher = object : FileObserver(dir.absolutePath, FileObserver.CLOSE_WRITE or FileObserver.CREATE or FileObserver.MOVED_TO) {
                override fun onEvent(event: Int, path: String?) {
                    val now = System.currentTimeMillis()
                    if (now - debounce.getAndSet(now) < 1_500) return
                    Log.i(TAG, "disk session store changed (${path ?: "?"}); merging")
                    val conversation = store.currentConversation.value ?: return
                    if (conversation.agent != AgentKind.DEEPSEEK_HARNESS) return
                    // A list import is a full node boot and the cleanup writes back into this very directory,
                    // so the watcher asks for one at most every WATCH_IMPORT_MIN_GAP_MS and never touches
                    // titles. The chat only needs the merge, which coalesces on its own.
                    if (now - lastWatchImportMs.get() >= WATCH_IMPORT_MIN_GAP_MS) {
                        lastWatchImportMs.set(now)
                        backendScope.launch { importSessionsFromDisk(cleanTitles = false) }
                    }
                    mergeDiskTranscript(conversation)
                }
            }.also { it.startWatching() }
            Log.i(TAG, "watching ${dir.absolutePath}")
        }.onFailure { Log.w(TAG, "could not watch the disk session store: ${it.message}") }
    }

    // ── hosts ───────────────────────────────────────────────────────────────

    /**
     * The host to use for a turn. BRIDGE is only honoured when the bridge answers,
     * so a chat never fails just because the bridge is not running — the in-app
     * PRoot host can always start the payload itself.
     */
    private suspend fun host(): DshHost = when (prefs.host.value) {
        DshHostKind.BRIDGE -> {
            val bridge = BridgeDshHost(bridgeUrl = { AuthPreferences.currentBridgeHttpUrl })
            if (runCatching { bridge.available() }.getOrDefault(false)) bridge else {
                // The bridge answers /api/dsh/* with 503 today, so this switch is honoured by falling
                // back. Say it in the log: a silent fallback made the option look like it worked.
                Log.w(TAG, "BRIDGE host selected but the bridge does not serve DSH sessions; using the in-app host")
                prootHost()
            }
        }
        DshHostKind.PROOT -> prootHost()
    }

    private fun prootHost() = ProotDshHost(application, backendScope)

    // ── persistence ─────────────────────────────────────────────────────────

    private fun restore() {
        _conversations.value = runCatching {
            val file = File(storage, "conversations.json")
            if (!file.isFile) return@runCatching emptyList()
            json.decodeFromString<List<Conversation>>(file.readText())
                .filter { it.agent == AgentKind.DEEPSEEK_HARNESS }
                // Titles written before the prompt was stripped carry the app's hidden context block.
                .map { it.copy(title = cleanTitle(it.title).ifBlank { NEW_CHAT_TITLE }) }
        }.onFailure { Log.w(TAG, "dsh chats could not be read: ${it.message}") }
            .getOrDefault(emptyList())
        Log.i(TAG, "dsh chats restored: ${_conversations.value.size}")
    }

    private fun persistConversations() {
        runCatching {
            storage.mkdirs()
            File(storage, "conversations.json").writeText(json.encodeToString(_conversations.value))
        }
    }

    private fun readMessages(conversationId: String): List<ChatMessage> = runCatching {
        val file = File(storage, "$conversationId.json")
        if (!file.isFile) return@runCatching emptyList()
        json.decodeFromString<List<ChatMessage>>(file.readText())
    }.getOrDefault(emptyList())

    private fun writeMessages(conversationId: String, messages: List<ChatMessage>) {
        runCatching {
            storage.mkdirs()
            File(storage, "$conversationId.json").writeText(json.encodeToString(messages))
        }
    }

    private fun saveMessages() {
        val conversationId = store.currentConversation.value?.id ?: return
        writeMessages(conversationId, _messages.value)
        _conversations.value = _conversations.value.map {
            if (it.id == conversationId) it.copy(updatedAt = System.currentTimeMillis()) else it
        }
        persistConversations()
    }

    private fun titleFrom(content: String): String =
        // The prompt carries the app's hidden context block; a title made from it read
        // '<antigem-expansion …' in every chat.
        cleanTitle(content).trim().replace(Regex("\\s+"), " ").take(48).ifBlank { NEW_CHAT_TITLE }


    /** A stored title without the hidden blocks, shortened the way [titleFrom] does it. */
    private fun cleanTitle(title: String?): String {
        val cleaned = com.example.gemini.data.remote.PromptExpansion.cleanTitle(title.orEmpty())
        return cleaned.replace(Regex("\\s+"), " ").take(48).trim()
    }

    /** The saved route as a picker entry, shown until the DSH catalogue has loaded. */
    private fun routeModel(provider: String, model: String): AiModel = AiModel(
        id = modelKey(provider, model),
        displayName = prettyModel(model),
        description = provider,
        isDefault = true,
        key = model,
    )

    private fun modelKey(provider: String, model: String): String = DshModelKeys.of(provider, model)

    private fun providerOf(modelId: String): String = DshModelKeys.provider(modelId, prefs.route.value.provider)

    private fun modelOf(modelId: String): String = DshModelKeys.model(modelId)

    private fun prettyModel(model: String): String = DshModelKeys.label(model)

    private class TurnFinished : Exception()
    private class TurnFailed(message: String) : Exception(message)

    private companion object {
        const val TAG = "DshChatBackend"
        const val NEW_CHAT_TITLE = "New Chat"
        const val TURN_TIMEOUT_MS = 30 * 60 * 1000L

        /** How many stored messages a chat holds, and how many "older" adds at a time. */
        const val PAGE = 60

        /**
         * Minimum gap between two disk merges. A merge is a proot+node boot (seconds, not milliseconds), and
         * the session store is rewritten while the harness works; the gap is what keeps a busy store from
         * turning into a boot per event.
         */
        const val MERGE_MIN_GAP_MS = 4_000L

        /**
         * Minimum gap between two watcher-triggered list imports. The foreground pass and leaving the page import
         * immediately; the watcher only needs to notice chats that appeared while the app was showing the page.
         */
        const val WATCH_IMPORT_MIN_GAP_MS = 10_000L

        /**
         * How long a prewarm waits for the handshake. Measured on this phone: 18.6 s with the guest to itself, and
         * over 30 s when the page's own harness is booting next to it — the old 30 s budget expired exactly when the
         * turn stopped waiting for the prewarm, so the turn opened a third process and the user waited 56 s for an
         * answer. A budget that is smaller than the real boot is worse than no prewarm at all.
         *
         * On an emulator the same cold boot has been seen past 60 s (the harness answers `initialize` only after its
         * plugin tree and MCP clients are up), so the budget is sized for the slow case: a fast boot returns at once
         * and costs nothing, while a short budget turns "slow" into "never" and the chat spins forever.
         */
        const val PREWARM_READY_MS = 180_000L

        /**
         * How long a turn waits for a prewarm that is already booting. Deliberately longer than [PREWARM_READY_MS]:
         * the turn has to outlast the prewarm, or it gives up on a boot that was about to succeed and pays for a
         * second one beside it.
         */
        const val PREWARM_JOIN_MS = 190_000L

        /**
         * How long a turn waits for a booting page harness to publish its URL. Long enough to cover a cold
         * boot under proot, and bounded so a hung boot still falls back to the SDK path.
         */
        const val PAGE_BOOT_JOIN_MS = 45_000L

        /**
         * How long a page-owned turn waits for its answer to appear in the session file. Generous: the turn
         * runs in the page's process, whose model call can be slower than the SDK path, and the chat shows a
         * "check the page" message instead of duplicating the prompt when this expires.
         */
        const val WEB_TURN_TIMEOUT_MS = 180_000L

        /**
         * How long the chat waits after parking the page before it opens the session itself. The park is a page
         * load (`about:blank`); the harness releases the session when the old page's client socket closes, and a
         * turn opened in the same instant is refused as a second writer.
         */
        const val PAGE_RELEASE_MS = 700L

        /** Session ids the user deleted, so the container import stops offering them again. */
        const val FORGOTTEN_FILE = "deleted-sessions.txt"

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
