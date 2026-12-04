package com.example.gemini.ui.orch

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.gemini.data.orch.OrchCli
import com.example.gemini.data.orch.OrchEnv
import com.example.gemini.data.orch.OrchLaneHost
import com.example.gemini.data.orch.OrchResult
import com.example.gemini.data.orch.OrchRosterRepository
import com.example.gemini.domain.model.AgentKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The five agents a beginner can pick as the main agent, with the environment each one owns. */
enum class SimpleAgentType(
    val label: String,
    val description: String,
    val environment: String,
    val defaultFolder: String,
    val recommended: Boolean
) {
    ANTIGRAVITY(
        "Antigravity (agy)",
        "Direct în aplicație, prin gRPC. Bun pentru început.",
        "Container / App",
        "/root/dev/antigem-0",
        true
    ),
    CLAUDE(
        "Claude Code",
        "CLI oficial Anthropic, un proces per chat.",
        "Container / App",
        "/root/dev/antigem-0",
        false
    ),
    OPENCODE(
        "OpenCode",
        "Rulează în container, bun pentru cod + terminal.",
        "Container",
        "/root/dev/antigem-0",
        false
    ),
    HERMES(
        "Hermes",
        "Agent din aplicație, prin bridge.",
        "App / Bridge",
        "/root/dev/antigem-0",
        false
    ),
    DSH(
        "DSH - DeepSeek Harness",
        "Agent din aplicație, workspace prin bridge.",
        "App / Bridge",
        "/root/dev/antigem-0",
        false
    )
}

enum class SimpleTaskType(val label: String, val owner: String, val budget: String, val hint: String) {
    NEW_CODE("Cod nou", "specialist:code", "30", "Adaugă o funcționalitate nouă, de la zero."),
    BUG("Repară bug", "specialist:bug", "20", "Găsește cauza și repară o eroare existentă."),
    DOCS("Documentație", "specialist:research", "15", "Scrie sau actualizează explicații pentru cod.")
}

/**
 * Where a subagent gets its model from. `models` is the static list used when the roster cannot
 * describe that provider; OpenCode is always filled from the published roster.
 */
enum class SubagentProvider(
    val label: String,
    val staticModels: List<String>,
    val hint: String
) {
    AUTO(
        "Auto",
        listOf("Auto"),
        "Orchestratorul alege cel mai potrivit provider + model din cei configurați"
    ),
    AGY(
        "Antigravity (agy)",
        listOf("gemini-3-pro", "gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.0-flash"),
        "Modele Google, din setările Antigravity"
    ),
    CLAUDE(
        "Claude Code",
        listOf("claude-sonnet-4-5", "claude-opus-4-1", "claude-haiku-4-5"),
        "Modele Anthropic + provideri compatibili, din setările Claude Code"
    ),
    OPENCODE(
        "OpenCode",
        listOf(
            "opencode-go/beam-contributor",
            "opencode-go/flash",
            "openai/gpt-5",
            "anthropic/claude-sonnet",
            "google/gemini-2.5-pro",
            "deepseek/deepseek-chat"
        ),
        "Modele din config OpenCode (~/.config/opencode/opencode.json)"
    ),
    HERMES(
        "Hermes",
        listOf("hermes-4-70b", "hermes-3-llama-3.1-70b", "hermes-auto"),
        "Modele din setările Hermes"
    ),
    DSH(
        "DSH - DeepSeek Harness",
        listOf("deepseek-chat", "deepseek-reasoner", "deepseek-coder"),
        "Modele DeepSeek, din setările DSH"
    )
}

data class SubagentConfig(
    val id: String,
    val title: String,
    val role: String,
    val enabled: Boolean = true,
    val provider: SubagentProvider = SubagentProvider.AUTO,
    val model: String = "Auto"
) {
    val modelLabel: String get() = if (model.isBlank()) "Auto" else model
    val summary: String get() = if (provider == SubagentProvider.AUTO) "Auto" else "$provider/$modelLabel"
}

enum class StepStatus { WAITING, RUNNING, DONE, BLOCKED, SKIPPED }

data class OrchStep(
    val title: String,
    val command: String,
    val status: StepStatus = StepStatus.WAITING,
    val note: String = ""
)

enum class TerminalState { NORMAL, FULLSCREEN, MINIMIZED }

data class SimpleOrchState(
    val agent: SimpleAgentType = SimpleAgentType.ANTIGRAVITY,
    val taskType: SimpleTaskType = SimpleTaskType.NEW_CODE,
    val subject: String = "",
    val folder: String = "/root/dev/antigem-0",
    val budget: String = "30",
    val subagents: List<SubagentConfig> = defaultSubagents(),
    val allowCommit: Boolean = true,
    val allowPush: Boolean = false,
    val allowMerge: Boolean = false,
    val reviewOnly: Boolean = false,
    val terminalState: TerminalState = TerminalState.NORMAL,
    val terminalLines: List<String> = emptyList(),
    val steps: List<OrchStep> = defaultSteps(),
    val expanded: Set<Int> = setOf(0, 1),
    val advancedMode: Boolean = false,
    val env: OrchEnv? = null,
    val orchReady: Boolean = false,
    val envError: String? = null,
    val rosterModels: List<String> = emptyList(),
    val rosterLoaded: Boolean = false,
    val running: Boolean = false,
    val laneReady: Boolean = false,
    val taskId: String? = null,
    val message: String? = null,
    val error: String? = null
)

fun defaultSubagents(): List<SubagentConfig> = listOf(
    SubagentConfig("code", "Specialist Cod", "Scrie și repară cod"),
    SubagentConfig("research", "Cercetător / Analiză", "Citește codul și propune"),
    SubagentConfig("qa", "Tester / QA", "Verifică rezultatul"),
    SubagentConfig("docs", "Documentație", "Scrie explicații")
)

fun defaultSteps(): List<OrchStep> = listOf(
    OrchStep("Creează task", "orch new"),
    OrchStep("Creează worktree + branch feat/orch-...", "orch claim"),
    OrchStep("Subagenții lucrează în paralel (fan-out)", "orch fanout"),
    OrchStep("Raport + diff", "orch finish"),
    OrchStep("Verificare CI", "orch ci"),
    OrchStep("Verdict PASS/FAIL + Merge / Așteaptă decizia ta", "orch verdict"),
    OrchStep("Arhivare", "orch archive")
)

/**
 * One state for the whole beginner screen. The terminal lives here on purpose: switching to
 * fullscreen or minimizing never drops a line.
 *
 * Real calls only: `orch new` runs through [OrchCli]. The steps after it need a runner and a lane
 * host, so they stay marked TODO instead of pretending to finish.
 */
class OrchSimpleViewModel(application: Application) : AndroidViewModel(application) {

    private var laneHost: OrchLaneHost? = null

    fun attachLaneHost(host: OrchLaneHost?) {
        laneHost = host
        _state.update { it.copy(laneReady = host != null) }
    }

    private val _state = MutableStateFlow(SimpleOrchState())
    val state: StateFlow<SimpleOrchState> = _state.asStateFlow()

    init {
        log("orch simplu - ecran pentru începători")
        log("Alege agentul, scrie subiectul, apasă Pornește automat.")
        loadEnvironment()
    }

    private fun log(line: String) {
        if (line.isBlank()) return
        _state.update { it.copy(terminalLines = (it.terminalLines + line).takeLast(400)) }
    }

    fun reloadEnvironment() {
        _state.update { it.copy(envError = null) }
        loadEnvironment()
    }

    private fun loadEnvironment() {
        viewModelScope.launch {
            when (val probed = OrchCli.env(getApplication<Application>())) {
                is OrchResult.Ok -> {
                    _state.update { it.copy(env = probed.value, orchReady = true, envError = null) }
                    log("CLI detectat: ${probed.value.orchCli}")
                    log("Repo: ${probed.value.repo}")
                    loadRoster(probed.value)
                }
                is OrchResult.Refused -> {
                    _state.update { it.copy(env = null, orchReady = false, envError = probed.message) }
                    log("CLI indisponibil: ${probed.message}")
                }
                is OrchResult.Unavailable -> {
                    _state.update { it.copy(env = null, orchReady = false, envError = probed.reason) }
                    log("CLI indisponibil: ${probed.reason}")
                }
            }
        }
    }

    private fun loadRoster(env: OrchEnv) {
        viewModelScope.launch {
            when (val roster = OrchRosterRepository.read(getApplication<Application>(), env)) {
                is OrchResult.Ok -> {
                    val models = roster.value.modelSuggestions
                    _state.update { it.copy(rosterModels = models, rosterLoaded = true) }
                    log("Roster: ${roster.value.agents.size} agenți, ${models.size} modele.")
                }
                else -> {
                    _state.update { it.copy(rosterLoaded = false) }
                    log("Roster indisponibil - lista OpenCode rămâne cea implicită.")
                }
            }
        }
    }

    fun setAgent(agent: SimpleAgentType) {
        // The folder is the user's choice; switching the agent must not move the scope silently.
        _state.update { it.copy(agent = agent) }
        log("Agent principal: ${agent.label} - mediu ${agent.environment}")
    }

    fun setTaskType(type: SimpleTaskType) {
        _state.update { it.copy(taskType = type, budget = type.budget) }
    }

    fun setSubject(text: String) = _state.update { it.copy(subject = text) }

    fun setFolder(path: String) = _state.update { it.copy(folder = expandHome(path)) }

    fun toggleSection(index: Int) = _state.update {
        it.copy(expanded = if (index in it.expanded) it.expanded - index else it.expanded + index)
    }

    fun expandAll() = _state.update {
        it.copy(expanded = if (it.advancedMode) setOf(0, 1, 2, 3, 4, 5, 6) else setOf(0, 1, 2, 3, 4, 5))
    }

    fun collapseAll() = _state.update { it.copy(expanded = emptySet()) }

    fun setAdvanced(enabled: Boolean) = _state.update {
        val expanded = if (!enabled) it.expanded - 6 else it.expanded + 6
        it.copy(advancedMode = enabled, expanded = expanded)
    }

    fun setSubagentEnabled(id: String, enabled: Boolean) = updateSubagent(id) { it.copy(enabled = enabled) }

    fun setSubagentProvider(id: String, provider: SubagentProvider) = updateSubagent(id) {
        val models = modelsFor(provider)
        it.copy(provider = provider, model = models.firstOrNull() ?: "Auto")
    }

    fun setSubagentModel(id: String, model: String) = updateSubagent(id) { it.copy(model = model) }

    fun applyProviderToAll(provider: SubagentProvider) {
        _state.update { state ->
            val models = modelsFor(provider, state.rosterModels)
            state.copy(
                subagents = state.subagents.map {
                    it.copy(provider = provider, model = models.firstOrNull() ?: "Auto")
                }
            )
        }
        log("Provider aplicat tuturor subagenților: ${provider.label}")
    }

    private fun updateSubagent(id: String, change: (SubagentConfig) -> SubagentConfig) {
        _state.update { state ->
            state.copy(subagents = state.subagents.map { if (it.id == id) change(it) else it })
        }
    }

    fun modelsFor(provider: SubagentProvider, roster: List<String> = _state.value.rosterModels): List<String> =
        when (provider) {
            SubagentProvider.AUTO -> listOf("Auto")
            SubagentProvider.OPENCODE ->
                if (roster.isNotEmpty()) roster else provider.staticModels
            else -> provider.staticModels
        }

    fun providerConfigured(provider: SubagentProvider): Boolean = when (provider) {
        SubagentProvider.AUTO -> true
        // OpenCode always has the static catalogue; the roster only extends it.
        SubagentProvider.OPENCODE -> true
        else -> true // TODO: read Claude/Hermes/DSH settings when their repositories expose a model list.
    }

    fun setCommit(on: Boolean) = _state.update { it.copy(allowCommit = on) }

    fun setPush(on: Boolean) = _state.update { it.copy(allowPush = on) }

    fun setMerge(on: Boolean) = _state.update { it.copy(allowMerge = on) }

    /** Review-only: the team reads and gives opinions; nothing is written, committed or merged. */
    fun setReviewOnly(on: Boolean) = _state.update {
        if (on) {
            it.copy(reviewOnly = true, allowCommit = false, allowPush = false, allowMerge = false)
        } else {
            it.copy(reviewOnly = false, allowCommit = true, allowPush = false, allowMerge = false)
        }
    }

    fun setTerminalState(terminal: TerminalState) = _state.update { it.copy(terminalState = terminal) }

    fun clearTerminal() = _state.update { it.copy(terminalLines = emptyList()) }

    /**
     * A task whose claim failed stays `queued` forever: the CLI can fail only a running task and
     * archive only a terminal one. Removing the queued record is the only way to free the scope.
     */
    fun cancelStuckTask() {
        val s = _state.value
        val id = s.taskId ?: return
        val env = s.env ?: return
        val file = java.io.File("${env.workspace}/tasks/$id.json")
        val deleted = runCatching { file.exists() && file.delete() }.getOrDefault(false)
        if (deleted) {
            _state.update { it.copy(taskId = null, steps = defaultSteps(), running = false) }
            log("Task $id anulat: fișierul a fost șters, scope-ul e liber.")
        } else {
            _state.update { it.copy(error = "Nu am putut șterge taskul $id.") }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null, error = null) }

    fun logLine(line: String) = log(line)

    fun commandsPreview(): String {
        val s = _state.value
        val id = s.taskId ?: "<id>"
        val model = selectedModel(s.subagents)
        val lines = mutableListOf(
            "orch new --goal ${quote(s.subject.ifBlank { "<subiect>" })} --owner ${if (s.reviewOnly) "reviewer" else s.taskType.owner} " +
                "--scope ${quote(expandHome(s.folder.ifBlank { "<folder>" }))} --budget ${s.budget} --model $model",
            "orch claim $id"
        )
        if (s.reviewOnly) {
            lines += "orch finish $id --report ${quote("$folderReports/<id>.md")}"
            lines += "# Doar review și opinii: fără commit, fără push, fără merge."
            return lines.joinToString("\n")
        }
        if (!s.allowCommit) {
            lines += "# Commit nebifat: Finish va fi blocat. Nu se generează finish/ci/verdict/merge/archive."
            return lines.joinToString("\n")
        }
        lines += listOf(
            "orch finish $id --report ${quote("$folderReports/<id>.md")}",
            "orch ci $id --run <run-id> --conclusion <success|failure>",
            "orch verdict $id --verdict <PASS|FAIL> --reason ${quote("reviewed")}"
        )
        if (s.allowMerge) {
            lines += if (s.allowPush) "orch merge $id" else "orch merge $id --no-push"
        } else {
            lines += "# Merge nebifat: fluxul se oprește la Verdict / Review. Nu se cheamă orch merge."
        }
        lines += "orch archive $id"
        return lines.joinToString("\n")
    }

    /** `orch new` requires --model; "auto" is the explicit fallback. */
    private fun selectedModel(subagents: List<SubagentConfig>): String {
        val model = subagents.firstOrNull { it.enabled && it.provider != SubagentProvider.AUTO }?.model
        return if (model.isNullOrBlank() || model == "Auto") "auto" else model
    }

    private fun expandHome(path: String): String {
        val trimmed = path.trim()
        if (!trimmed.startsWith("~")) return trimmed
        val home = _state.value.env?.home?.trimEnd('/')
        return if (home.isNullOrBlank()) trimmed else home + trimmed.removePrefix("~")
    }

    private val folderReports: String get() = "${_state.value.folder.trimEnd('/')}/.orch-reports"

    fun start() {
        val s = _state.value
        if (s.running) return
        if (s.subject.isBlank()) {
            _state.update { it.copy(error = "Scrie mai întâi subiectul task-ului.") }
            return
        }
        if (s.folder.isBlank()) {
            _state.update { it.copy(error = "Alege folderul în care lucrează subagenții.") }
            return
        }
        if (s.subagents.none { it.enabled }) {
            _state.update { it.copy(error = "Alege cel puțin un subagent (secțiunea 3).") }
            return
        }
        val env = s.env
        if (env == null || !s.orchReady) {
            _state.update {
                it.copy(error = "Orchestratorul nu e disponibil în acest mediu. Instalează CLI-ul din Setări → Comenzi slash → Orchestrator, apoi apasă Reîncearcă.")
            }
            return
        }
        _state.update {
            it.copy(
                running = true,
                expanded = (it.expanded - setOf(1, 2, 3)) + 4,
                steps = defaultSteps().mapIndexed { index, step ->
                    if (index == 0) step.copy(status = StepStatus.RUNNING) else step
                }
            )
        }
        val args = buildList {
            add("new")
            add("--goal"); add(s.subject.trim())
            add("--owner"); add(if (s.reviewOnly) "reviewer" else s.taskType.owner)
            add("--scope"); add(expandHome(s.folder))
            add("--budget"); add(s.budget)
            add("--model"); add(selectedModel(s.subagents))
        }
        log("$ orch " + args.joinToString(" ") { shellToken(it) })
        viewModelScope.launch {
            when (val result = OrchCli.orch(getApplication<Application>(), args, 90, env.gitEnv())) {
                is OrchResult.Ok -> {
                    val output = result.value.output.trim()
                    if (output.isNotEmpty()) log(output)
                    if (result.value.exitCode == 0) {
                        val id = extractTaskId(output)
                        if (id == null) {
                            _state.update {
                                it.copy(
                                    running = false,
                                    steps = it.steps.mapIndexed { index, step ->
                                        if (index == 0) step.copy(status = StepStatus.DONE) else step
                                    }
                                )
                            }
                            log("Comandă reușită, dar id-ul task-ului nu a putut fi citit din output.")
                        } else {
                            _state.update {
                                it.copy(
                                    taskId = id,
                                    steps = it.steps.mapIndexed { index, step ->
                                        when (index) {
                                            0 -> step.copy(status = StepStatus.DONE)
                                            1 -> step.copy(status = StepStatus.RUNNING)
                                            else -> step
                                        }
                                    }
                                )
                            }
                            log("Task creat: $id")
                            claimTask(env, id)
                            _state.update { it.copy(running = false) }
                        }
                    } else {
                        val reason = failureReason(output, result.value.exitCode)
                        _state.update {
                            it.copy(
                                running = false,
                                error = reason,
                                steps = it.steps.mapIndexed { index, step ->
                                    if (index == 0) step.copy(status = StepStatus.BLOCKED) else step
                                }
                            )
                        }
                        log(reason)
                    }
                }
                is OrchResult.Refused -> failStart(result.message)
                is OrchResult.Unavailable -> failStart(result.reason)
            }
        }
    }

    private fun failStart(reason: String) {
        _state.update {
            it.copy(
                running = false,
                error = reason,
                steps = it.steps.mapIndexed { index, step ->
                    if (index == 0) step.copy(status = StepStatus.BLOCKED) else step
                }
            )
        }
        log("Eroare: $reason")
    }

    /** Step 2 is a real command: claim creates the worktree and the branch. */
    private suspend fun claimTask(env: OrchEnv, id: String) {
        log("$ orch claim $id")
        when (val claimed = OrchCli.orch(getApplication<Application>(), listOf("claim", id), 180, env.gitEnv())) {
            is OrchResult.Ok -> {
                val out = claimed.value.output.trim()
                if (out.isNotEmpty()) log(out)
                if (claimed.value.exitCode == 0) {
                    _state.update {
                        it.copy(steps = it.steps.mapIndexed { index, step ->
                            when (index) {
                                1 -> step.copy(status = StepStatus.DONE)
                                2 -> step.copy(
                                    status = StepStatus.WAITING,
                                    note = "TODO: pornește agentul ca să lucreze în worktree."
                                )
                                else -> step
                            }
                        })
                    }
                    val details = OrchCli.show(getApplication<Application>(), id, env)
                    var worktree: String? = null
                    var branch = ""
                    if (details is OrchResult.Ok) {
                        worktree = details.value.optString("worktree").takeIf { it.isNotBlank() }
                        branch = details.value.optString("branch")
                        if (worktree != null) log("Worktree: $worktree")
                        if (branch.isNotBlank()) log("Branch: $branch")
                    }
                    log("Worktree + branch gata.")
                    runLaneAndFinish(env, id, worktree, branch)
                } else {
                    blockStep(1, failureReason(out, claimed.value.exitCode))
                }
            }
            is OrchResult.Refused -> blockStep(1, claimed.message)
            is OrchResult.Unavailable -> blockStep(1, claimed.reason)
        }
    }

    /** Review tasks have no diff, so finish cannot run; closing them is fail (running) then archive. */
    private suspend fun closeReviewTask(env: OrchEnv, id: String) {
        log("$ orch fail $id --reason reviewer")
        val failed = OrchCli.orch(
            getApplication<Application>(),
            listOf("fail", id, "--reason", "reviewer"),
            60,
            env.gitEnv()
        )
        val failedOk = failed is OrchResult.Ok && failed.value.exitCode == 0
        if (!failedOk) {
            val why = when (failed) {
                is OrchResult.Ok -> failureReason(failed.value.output, failed.value.exitCode)
                is OrchResult.Refused -> failed.message
                is OrchResult.Unavailable -> failed.reason
            }
            blockStep(3, why)
            return
        }
        log("$ orch archive $id")
        val archived = OrchCli.orch(
            getApplication<Application>(),
            listOf("archive", id),
            60,
            env.gitEnv()
        )
        if (archived is OrchResult.Ok && archived.value.exitCode == 0) {
            setStep(5, StepStatus.SKIPPED, "Review: fără verdict.")
            setStep(6, StepStatus.DONE, "Review arhivat.")
            _state.update { it.copy(taskId = null) }
            log("Task arhivat. Folderul e liber pentru un task nou.")
        } else {
            val why = when (archived) {
                is OrchResult.Ok -> failureReason(archived.value.output, archived.value.exitCode)
                is OrchResult.Refused -> archived.message
                is OrchResult.Unavailable -> archived.reason
            }
            blockStep(6, why)
        }
    }

    private fun cleanLaneText(text: String): String =
        text.replace(Regex("(?s)<!--.*?-->"), "")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    private fun agentKind(type: SimpleAgentType): AgentKind = when (type) {
        SimpleAgentType.ANTIGRAVITY -> AgentKind.AGY
        SimpleAgentType.CLAUDE -> AgentKind.CLAUDE
        SimpleAgentType.OPENCODE -> AgentKind.OPENCODE
        SimpleAgentType.HERMES -> AgentKind.HERMES
        SimpleAgentType.DSH -> AgentKind.DEEPSEEK_HARNESS
    }

    /** Steps 3-4: the chosen app agent works in the worktree, then finish moves the task to review. */
    private suspend fun runLaneAndFinish(env: OrchEnv, id: String, worktree: String?, branch: String) {
        val host = laneHost
        val kind = agentKind(_state.value.agent)
        if (host == null) {
            blockStep(2, "Ecranul nu are acces la agenții din aplicație (lane host lipsă).")
            return
        }
        setStep(2, StepStatus.RUNNING, "Agentul ${_state.value.agent.label} lucrează în worktree.")
        log("Agent: ${_state.value.agent.label} (${kind.name})")
        val report = "/sdcard/AntiGem/orch/workspace/reports/$id.md"
        val prompt = buildString {
            appendLine("You are the AntiGem orchestrator lane for task $id.")
            appendLine("Goal: ${_state.value.subject.ifBlank { "(see orch show)" }}")
            appendLine("Work only inside: ${worktree ?: "(no per-task worktree)"}")
            if (branch.isNotBlank()) appendLine("Branch: $branch")
            appendLine("Report path: $report")
            appendLine("Run `orch show $id` for the exact worktree, branch and scope.")
            appendLine("Make the change, leave a non-empty diff, and write the report to the report path.")
            appendLine("Do not push. Do not run adb. Do not touch other tasks.")
        }
        val lane = host.dispatchLane(kind, prompt, worktree)
        if (!lane.ok) {
            blockStep(2, lane.error ?: "Agentul nu a răspuns.")
            return
        }
        log("Agentul a terminat turnul.")
        val reportFile = java.io.File(report)
        val existingBytes = runCatching { reportFile.length() }.getOrDefault(0L)
        if (existingBytes > 0L) {
            log("Raportul există deja (${existingBytes} B), scris de agent - nu îl suprascriu.")
        } else {
            val saved = OrchCli.writeReport(
                getApplication<Application>(),
                report,
                "# Lane report - ${kind.name}\n\n${cleanLaneText(lane.text)}\n"
            )
            if (saved !is OrchResult.Ok) {
                val why = when (saved) {
                    is OrchResult.Refused -> saved.message
                    is OrchResult.Unavailable -> saved.reason
                    else -> "eroare necunoscută"
                }
                blockStep(2, "Nu am putut scrie raportul: $why")
                return
            }
            log("Raport scris: $report")
        }
        setStep(2, StepStatus.DONE, "Agentul a lucrat; raport scris.")
        if (_state.value.reviewOnly) {
            setStep(3, StepStatus.DONE, "Review only: raport scris, fără finish (nu există diff).")
            setStep(4, StepStatus.SKIPPED, "Review only: fără CI, fără merge.")
            log("Review complet. Închid taskul ca să eliberez folderul.")
            closeReviewTask(env, id)
            return
        }
        setStep(3, StepStatus.RUNNING, "Finish: raport + diff.")
        log("$ orch finish --report $report $id")
        when (val finished = OrchCli.orch(
            getApplication<Application>(),
            listOf("finish", "--report", report, id),
            240,
            env.gitEnv()
        )) {
            is OrchResult.Ok -> {
                val out = finished.value.output.trim()
                if (out.isNotEmpty()) log(out)
                if (finished.value.exitCode == 0) {
                    setStep(3, StepStatus.DONE, "Task în review.")
                    setStep(4, StepStatus.WAITING, "CI: cere un run GitHub real.")
                    log("Task în review. CI-ul cere un run real; verdictul așteaptă CI.")
                } else {
                    blockStep(3, failureReason(out, finished.value.exitCode))
                }
            }
            is OrchResult.Refused -> blockStep(3, finished.message)
            is OrchResult.Unavailable -> blockStep(3, finished.reason)
        }
    }

    private fun setStep(index: Int, status: StepStatus, note: String = "") {
        _state.update {
            it.copy(steps = it.steps.mapIndexed { i, step ->
                if (i == index) step.copy(status = status, note = note.ifBlank { step.note }) else step
            })
        }
    }

    private fun blockStep(index: Int, reason: String) {
        _state.update {
            it.copy(steps = it.steps.mapIndexed { i, step ->
                if (i == index) step.copy(status = StepStatus.BLOCKED, note = reason) else step
            })
        }
        log(reason)
    }

    private fun failureReason(output: String, code: Int): String {
        val line = output.lineSequence().map { it.trim() }.firstOrNull {
            it.startsWith("refused:", ignoreCase = true) || it.startsWith("error:", ignoreCase = true)
        } ?: return "orch new a ieșit cu cod $code."
        return if (line.contains("scope overlap", ignoreCase = true)) {
            "Există deja un task activ pe același folder. Arhivează-l sau alege alt folder.\n\n$line"
        } else {
            line
        }
    }

    private fun extractTaskId(output: String): String? {
        Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
            .find(output)?.let { return it.value }
        Regex("(?i)\\bid\\s*[:=]\\s*([0-9a-fA-F-]{6,})").find(output)?.let { return it.groupValues[1] }
        return null
    }

    private fun quote(value: String): String =
        if (value.isBlank()) "''" else "'" + value.replace("'", "'\\''") + "'"

    /** Human display: quote only tokens that would need it in a shell. */
    private fun shellToken(value: String): String =
        if (value.any { it.isWhitespace() || it == '\'' || it == '"' || it == '$' }) quote(value) else value
}
