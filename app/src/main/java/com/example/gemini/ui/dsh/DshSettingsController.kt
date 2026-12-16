package com.example.gemini.ui.dsh

import com.example.gemini.data.agent.claude.BridgeStartup
import com.example.gemini.data.agent.claude.isBridgeUnreachable
import com.example.gemini.data.agent.dsh.DshApprovals
import com.example.gemini.data.agent.dsh.DshBridgeClient
import com.example.gemini.data.agent.dsh.DshCliJob
import com.example.gemini.data.agent.dsh.DshModel
import com.example.gemini.data.agent.dsh.DshSettings
import com.example.gemini.data.agent.dsh.DshStatus
import android.content.Context
import com.example.gemini.data.agent.dsh.DshUnavailableException
import com.example.gemini.data.local.AgentProvisioner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether DeepSeek Harness can be used, as the chat screen and the settings show it. */
enum class DshState(val label: String) {
    CHECKING("Checking…"),
    READY("Ready"),
    NOT_INSTALLED("Not installed"),
    LOCAL_ONLY("Installed locally"),
    UNKNOWN("Unknown"),
    DISABLED("Turned off on the server"),
    OUTDATED("Server update needed"),
    OFFLINE("Server offline"),
    ERROR("Error");

    /** Sending a message cannot work in this state. */
    val isBlocking get() = this == NOT_INSTALLED || this == DISABLED || this == OUTDATED || this == OFFLINE
}

/**
 * The settings side of DeepSeek Harness, without the chat machinery: the bridge config ([settings]), the install /
 * process status, the approvals and the last install job. The upstream settings pages read exactly these, so the port
 * can keep their shape while the fork's web-first chat backend keeps its own.
 */
class DshSettingsController(
    private val scope: CoroutineScope,
    val client: DshBridgeClient = DshBridgeClient(),
    private val context: Context? = null,
) {
    val settings = DshSettings(scope, client)

    private val _state = MutableStateFlow(DshState.CHECKING)
    val state: StateFlow<DshState> = _state.asStateFlow()

    private val _status = MutableStateFlow<DshStatus?>(null)
    val status: StateFlow<DshStatus?> = _status.asStateFlow()

    private val _models = MutableStateFlow<List<DshModel>>(emptyList())
    val models: StateFlow<List<DshModel>> = _models.asStateFlow()

    private val _isRefreshingModels = MutableStateFlow(false)
    val isRefreshingModels: StateFlow<Boolean> = _isRefreshingModels.asStateFlow()

    private val _modelsError = MutableStateFlow<String?>(null)
    val modelsError: StateFlow<String?> = _modelsError.asStateFlow()

    private val _approvals = MutableStateFlow(DshApprovals())
    val approvals: StateFlow<DshApprovals> = _approvals.asStateFlow()

    private val _cliJob = MutableStateFlow<DshCliJob?>(null)
    val cliJob: StateFlow<DshCliJob?> = _cliJob.asStateFlow()

    private val _toasts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toasts: SharedFlow<String> = _toasts

    /**
     * Asks the bridge whether dsh is installed. An unreachable bridge right after the app starts keeps "Checking…" and
     * is asked again every 2 s (the local server is still coming up).
     */
    suspend fun refreshStatus(showProgress: Boolean = false) {
        if (showProgress && _state.value != DshState.READY) _state.value = DshState.CHECKING
        var result = client.status()
        while (result.exceptionOrNull()?.isBridgeUnreachable() == true && BridgeStartup.isStartingUp()) {
            if (_state.value != DshState.READY) _state.value = DshState.CHECKING
            delay(2_000)
            result = client.status()
        }
        if (result.isSuccess) BridgeStartup.markReached()
        val localVersion = context?.let { AgentProvisioner.installedDshVersion(it) }
        result
            .onSuccess { st ->
                // The bridge status stays exactly what the bridge reported: a local install marker must not
                // fabricate `installed = true`, or the page offers update/restart/remove, endpoints this
                // bridge answers with 503. The page shows the local version off `localVersion` instead.
                _status.value = st
                settings.setRestartPending(st.restart_pending)
                _state.value = when {
                    st.installed -> DshState.READY
                    !localVersion.isNullOrBlank() -> DshState.LOCAL_ONLY
                    else -> DshState.NOT_INSTALLED
                }
            }
            .onFailure { e ->
                _status.value = DshStatus(error = e.message)
                _state.value = when {
                    // A local marker keeps the chat usable; the bridge just has no server-side install.
                    e is DshUnavailableException && e.unsupported && !localVersion.isNullOrBlank() -> DshState.LOCAL_ONLY
                    // No local install either: nothing here can run DSH, and the bridge gave no answer
                    // that is more specific than that.
                    e is DshUnavailableException && e.unsupported -> DshState.UNKNOWN
                    e is DshUnavailableException && e.disabled -> DshState.DISABLED
                    e is DshUnavailableException && e.outdated -> DshState.OUTDATED
                    e is java.io.IOException -> DshState.OFFLINE
                    else -> DshState.ERROR
                }
            }
    }

    /** Installs ([action] "install"), updates ("update") or removes ("remove") dsh on the server and follows the log. */
    fun startCliJob(action: String, deleteSettings: Boolean = false) {
        scope.launch {
            client.startCliJob(action, deleteSettings)
                .onSuccess { job ->
                    _cliJob.value = job
                    while (isActive) {
                        delay(1_500)
                        val j = client.cliJob().getOrNull() ?: continue
                        _cliJob.value = j
                        if (!j.running) {
                            val ok = j.exit_code == 0
                            _toasts.tryEmit(
                                if (!ok) "DeepSeek Harness: that did not work (see the log in Settings)"
                                else when (action) {
                                    "install" -> "DeepSeek Harness installed"
                                    "remove" -> "DeepSeek Harness removed"
                                    else -> "DeepSeek Harness is up to date"
                                }
                            )
                            refreshStatus()
                            if (ok && action != "remove") settings.load()
                            break
                        }
                    }
                }
                .onFailure { _toasts.tryEmit("Could not start it: ${it.message}") }
        }
    }

    /** Picks up a job that is still running (the settings page was reopened). */
    fun refreshCliJob() {
        scope.launch { client.cliJob().getOrNull()?.let { _cliJob.value = it } }
    }

    /** Restarts dsh now (running replies stop); [onDone] (main thread) gets the error or null. */
    /**
     * The harness' own page, for the "Browser access" dialog.
     *
     * The in-app host runs `dsh web` itself, so the bridge route (`/api/dsh/web`) only applies to a remote
     * host: here it answers 503, and the dialog used to fail with it.
     */
    suspend fun webLink(sessionId: String? = null): Result<com.example.gemini.data.agent.dsh.DshWebLink> {
        val ctx = context ?: return client.webLink(sessionId)
        if (com.example.gemini.data.agent.dsh.DshPreferences(ctx).host.value ==
            com.example.gemini.data.agent.dsh.DshHostKind.PROOT
        ) {
            return runCatching { com.example.gemini.data.agent.dsh.DshWebServer.link(ctx, sessionId) }
        }
        return client.webLink(sessionId)
    }

    fun restartServer(onDone: (String?) -> Unit = {}) {
        scope.launch {
            val r = client.restart()
            refreshStatus()
            if (r.isSuccess) refreshModelsNow(start = false)
            withContext(Dispatchers.Main) { onDone(r.exceptionOrNull()?.message) }
        }
    }

    /** Stops dsh now (it starts again on the next use). */
    fun stopServer(onDone: (String?) -> Unit = {}) {
        scope.launch {
            val r = client.stopProcess()
            refreshStatus()
            withContext(Dispatchers.Main) { onDone(r.exceptionOrNull()?.message) }
        }
    }

    /** Reads every provider's models (starts dsh when it is not running). */
    fun refreshModels() {
        scope.launch { refreshModelsNow(start = _state.value == DshState.READY) }
    }

    private suspend fun refreshModelsNow(start: Boolean) {
        _isRefreshingModels.value = true
        try {
            client.models(start).onSuccess { list ->
                _models.value = list.filter { it.error == null && it.id.isNotBlank() }
                _modelsError.value = list.filter { it.error != null }.takeIf { it.isNotEmpty() }
                    ?.joinToString("\n") { "${it.providerName.ifBlank { it.provider }}: ${it.error}" }
            }.onFailure { _modelsError.value = it.message }
        } finally {
            _isRefreshingModels.value = false
        }
    }

    /** Reads what the chats may do before they ask (approvals.json on the bridge). */
    fun refreshApprovals() {
        scope.launch {
            client.approvals().onSuccess { a -> _approvals.value = a }
        }
    }

    /** The mode new chats start with (Settings → DeepSeek Harness → Permissions). */
    fun setDefaultApprovalMode(mode: String) {
        if (mode !in DshApprovals.MODES) return
        scope.launch {
            client.setApprovals(default = mode)
                .onSuccess { _approvals.value = it }
                .onFailure { _toasts.tryEmit("Could not change the approvals: ${it.message}") }
        }
    }
}
