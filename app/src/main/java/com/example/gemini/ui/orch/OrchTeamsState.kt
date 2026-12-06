package com.example.gemini.ui.orch

import android.content.Context
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.data.orch.Dispatch
import com.example.gemini.data.orch.OrchEnv
import com.example.gemini.data.orch.OrchResult
import com.example.gemini.data.orch.OrchRoster
import com.example.gemini.data.orch.OrchRosterRepository
import com.example.gemini.data.orch.OrchTaskRepository
import com.example.gemini.data.orch.OrchTaskRow
import com.example.gemini.data.orch.OrchTeamBridge
import com.example.gemini.data.teams.ChatKind
import com.example.gemini.data.teams.ChatLine
import com.example.gemini.data.teams.Member
import com.example.gemini.data.teams.ModelChoice
import com.example.gemini.data.teams.TaskStatus
import com.example.gemini.data.teams.Team
import com.example.gemini.data.teams.TeamChat
import com.example.gemini.data.teams.TeamTask
import com.example.gemini.data.teams.TeamsAdminActions
import com.example.gemini.data.teams.store.TeamFiles
import com.example.gemini.data.teams.store.TeamsDb
import com.example.gemini.domain.model.AgentKind
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Teams tab's state, as a plain class (not an Android ViewModel): it reads members, teams,
 * the team chat and tasks from [TeamFiles]/[TeamsDb] and keeps the result in a [StateFlow].
 *
 * It owns no persistence of its own. Every write goes through the existing [TeamFiles] and
 * [TeamsDb] functions, and execution goes through the orchestrator's bridge ([OrchTeamBridge]).
 * File and database work runs on [Dispatchers.IO]; the composables only read [UiState].
 */
class OrchTeamsState private constructor(
    private val context: Context,
    private val files: TeamFiles,
    private val db: TeamsDb,
    private val scope: CoroutineScope
) {

    /** Everything the tab draws. Derived lists are computed here so the composables stay dumb. */
    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val teams: List<Team> = emptyList(),
        val members: List<Member> = emptyList(),
        val selectedTeamId: String? = null,
        val chat: TeamChat? = null,
        val lines: List<ChatLine> = emptyList(),
        val unread: Int = 0,
        val tasks: List<TeamTask> = emptyList(),
        val orchRows: List<OrchTaskRow> = emptyList(),
        /** A member id: when set, the task strip shows only that member's tasks. */
        val ownerFilter: String? = null,
        /** Global pause state (Teams ⋮ → Pause everyone). */
        val paused: Boolean = false
    ) {
        val team: Team? get() = teams.firstOrNull { it.id == selectedTeamId }

        /** Members of the selected team (by member link or by the team's own list), the lead first. */
        val teamMembers: List<Member>
            get() {
                val current = team
                return members
                    .filter { current == null || current.id in it.teams || it.id in current.members }
                    .sortedWith(compareByDescending<Member> { it.id == current?.lead }.thenBy { it.name })
            }

        /** Teams task id -> the orch board row that runs it (by stored id, then by goal text). */
        val joined: Map<String, OrchTaskRow> get() = joinOrch(tasks, orchRows)

        val needsYou: Int get() = tasks.count { it.status == TaskStatus.NEEDS_YOU }

        /** Linked board rows waiting on a verdict. */
        val inReview: Int get() = joined.values.count { it.state == "review" }
    }

    private data class Snapshot(
        val teams: List<Team>,
        val members: List<Member>,
        val selectedTeamId: String?,
        val chat: TeamChat?,
        val lines: List<ChatLine>,
        val unread: Int,
        val tasks: List<TeamTask>
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    companion object {
        /** Teams lives in the app's own home (`<filesDir>/home/.antigem/teams`), never on /sdcard. */
        fun open(context: Context, scope: CoroutineScope): OrchTeamsState {
            val app = context.applicationContext
            val files = TeamFiles.under(LocalEnvironmentManager.getHomeDir(app))
            return OrchTeamsState(app, files, TeamsDb(app, files.dbFile), scope)
        }

        /** What dispatch passes when no roster is readable: the bridge then falls back to model "auto". */
        private val emptyRoster = OrchRoster("", 0L, emptyList(), emptyList(), emptyMap())
    }

    /** Re-read teams, members, the selected team chat, its lines and tasks, plus the orch board. */
    fun refresh() {
        scope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val local = runCatching { withContext(Dispatchers.IO) { readLocal() } }
                .getOrElse { error ->
                    if (error is CancellationException) throw error
                    _state.update { it.copy(loading = false, error = error.message ?: error.javaClass.simpleName) }
                    return@launch
                }
            val paused = withContext(Dispatchers.IO) { TeamsAdminActions.paused(context) }
            // Show the local state first: the board probe can be slow, and a chat line must not wait for it.
            _state.update { previous ->
                UiState(
                    loading = true,
                    error = null,
                    teams = local.teams,
                    members = local.members,
                    selectedTeamId = local.selectedTeamId,
                    chat = local.chat,
                    lines = local.lines,
                    unread = local.unread,
                    tasks = local.tasks,
                    orchRows = previous.orchRows,
                    ownerFilter = previous.ownerFilter?.takeIf { id -> local.members.any { it.id == id } },
                    paused = paused
                )
            }
            val rows = when (val board = OrchTaskRepository.board(context)) {
                is OrchResult.Ok -> board.value.tasks
                else -> emptyList()
            }
            _state.update { it.copy(orchRows = rows, loading = false) }
        }
    }

    fun selectTeam(teamId: String) {
        _state.update { it.copy(selectedTeamId = teamId, ownerFilter = null) }
        refresh()
    }

    fun toggleOwner(memberId: String) {
        _state.update { it.copy(ownerFilter = if (it.ownerFilter == memberId) null else memberId) }
    }

    /** Append one user line to the selected team's chat and mark it read. Resolves @Name to member ids. */
    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        scope.launch {
            withContext(Dispatchers.IO) {
                val current = _state.value
                val team = current.teams.firstOrNull { it.id == current.selectedTeamId } ?: return@withContext
                val chat = current.chat ?: ensureChat(team, current.members)
                val mentions = current.members
                    .filter { member -> Regex("(^|\\s)@" + Regex.escape(member.name) + "\\b").containsMatchIn(trimmed) }
                    .map { it.id }
                db.addLine(ChatLine(chatId = chat.id, speaker = "user", text = trimmed, mentions = mentions))
                db.setSeen("chat:${chat.id}", db.lastLineSeq(chat.id))
            }
            refresh()
        }
    }

    /**
     * Add a member to the selected team. Returns false (and writes nothing) for a blank or taken
     * name; the dialog stays open with the name field marked.
     */
    fun addMember(name: String, role: String, agent: String, model: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        if (_state.value.members.any { it.name.equals(clean, ignoreCase = true) }) return false
        val teamId = _state.value.selectedTeamId
        scope.launch {
            withContext(Dispatchers.IO) {
                files.writeMember(
                    Member(
                        id = newId("m"),
                        name = clean,
                        role = role.trim(),
                        agent = agent.ifBlank { AgentKind.CLAUDE.name },
                        talk = ModelChoice(model.trim()),
                        teams = listOfNotNull(teamId)
                    )
                )
            }
            refresh()
        }
        return true
    }

    /** Create a team and select it. Returns false for a blank or taken name. */
    fun createTeam(name: String, purpose: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        if (_state.value.teams.any { it.name.equals(clean, ignoreCase = true) }) return false
        val id = newId("t")
        scope.launch {
            withContext(Dispatchers.IO) {
                files.writeTeam(Team(id = id, name = clean, purpose = purpose.trim()))
            }
            _state.update { it.copy(selectedTeamId = id) }
            refresh()
        }
        return true
    }

    /**
     * Create the orch row for [task] with [OrchTeamBridge.dispatch], then store the returned row id
     * on the Teams task (the existing `orchTaskId` field, through [TeamsDb.putTask]) and refresh.
     * A refusal or an unavailable environment is returned as-is; nothing is marked as dispatched.
     */
    suspend fun dispatch(task: TeamTask, member: Member, env: OrchEnv?): OrchResult<Dispatch> {
        // Pause everyone is a real gate, not a decorative toggle: no member starts work while it is set.
        if (withContext(Dispatchers.IO) { TeamsAdminActions.paused(context) }) {
            return OrchResult.Refused("Teams is paused — resume everyone from the Teams menu")
        }
        val roster = if (env != null) {
            when (val read = OrchRosterRepository.read(context, env)) {
                is OrchResult.Ok -> read.value
                else -> emptyRoster
            }
        } else {
            emptyRoster
        }
        return when (val result = OrchTeamBridge.dispatch(context, member, task, roster, org = null, repo = env?.repo)) {
            is OrchResult.Ok -> {
                withContext(Dispatchers.IO) { db.putTask(task.copy(orchTaskId = result.value.orchTaskId)) }
                refresh()
                result
            }
            is OrchResult.Refused -> result
            is OrchResult.Unavailable -> result
        }
    }

    // ------------------------------------------------------------------ reads

    private fun readLocal(): Snapshot {
        val teams = files.listTeams()
        val members = files.listMembers()
        val selected = _state.value.selectedTeamId?.takeIf { id -> teams.any { it.id == id } }
            ?: teams.firstOrNull()?.id
        val team = teams.firstOrNull { it.id == selected }
        val chat = team?.let { t -> db.chats().firstOrNull { it.kind == ChatKind.TEAM && it.teamId == t.id } }
        val lines = chat?.let { db.lines(it.id, limit = 80) }.orEmpty()
        val unread = chat?.let { db.unreadFor(it.id, db.seen("chat:${it.id}")) } ?: 0
        val tasks = db.tasks(limit = 200)
        return Snapshot(teams, members, selected, chat, lines, unread, tasks)
    }

    /** The team's TEAM chat, made once on the first message (no file is written just by reading). */
    private fun ensureChat(team: Team, members: List<Member>): TeamChat {
        db.chats().firstOrNull { it.kind == ChatKind.TEAM && it.teamId == team.id }?.let { return it }
        val chat = TeamChat(
            id = "chat-team-${team.id}",
            kind = ChatKind.TEAM,
            title = team.name,
            memberIds = members.filter { team.id in it.teams || it.id in team.members }.map { it.id },
            hostId = team.lead,
            teamId = team.id
        )
        db.putChat(chat)
        return chat
    }

    private fun newId(prefix: String): String =
        "$prefix-" + UUID.randomUUID().toString().replace("-", "").take(10)
}
