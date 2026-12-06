package com.example.gemini.data.orch

import android.content.Context
import com.example.gemini.data.teams.Member
import com.example.gemini.data.teams.TaskStatus
import com.example.gemini.data.teams.TeamTask

/** The link between a Teams task (content owner) and the orch board row that runs it (execution owner). */
data class Dispatch(
    val teamTaskId: String,
    val orchTaskId: String,
    val lane: String
)

/** Hybrid bridge: Teams persistence stays upstream; execution goes through orch. */
object OrchTeamBridge {
    /** Match a member's agent to a roster entry by name. No guessing: null when there is no exact name match. */
    fun rosterAgentFor(roster: OrchRoster, member: Member): RosterAgent? =
        roster.agents.firstOrNull { it.name == member.agent }

    /** Create the orch row for a Teams task and return its id. */
    suspend fun dispatch(
        context: Context,
        member: Member,
        task: TeamTask,
        roster: OrchRoster,
        org: String?,
        repo: String?
    ): OrchResult<Dispatch> {
        val envResult = OrchCli.env(context)
        val env = when (envResult) {
            is OrchResult.Ok -> envResult.value
            is OrchResult.Refused -> return OrchResult.Refused(envResult.message)
            is OrchResult.Unavailable -> return envResult
        }
        val agent = rosterAgentFor(roster, member)
        val model = agent?.model?.takeIf { it.isNotBlank() } ?: "auto"
        val scope = repo?.takeIf { it.isNotBlank() }
            ?: org?.takeIf { it.isNotBlank() }
            ?: "/"
        val args = buildList {
            add("new")
            add("--goal"); add(task.title.ifBlank { task.brief })
            add("--owner"); add("specialist:code")
            add("--scope"); add(scope)
            add("--budget"); add("30")
            add("--model"); add(model)
            task.doneWhen?.takeIf { it.isNotBlank() }?.let {
                add("--acceptance"); add(it)
            }
        }
        val result = when (val r = OrchCli.orch(context, args, 90L, env.gitEnv())) {
            is OrchResult.Ok -> r.value
            is OrchResult.Refused -> return OrchResult.Refused(r.message)
            is OrchResult.Unavailable -> return r
        }
        if (result.exitCode != 0) {
            return OrchResult.Refused(result.output.ifBlank { "orch new exited ${result.exitCode}" })
        }
        val createdId = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
            .find(result.output)?.value

        // Re-read the board through the same parser the board screen uses, so the returned id is the
        // real row id (and its lane) rather than a value scraped out of free-form text.
        val boardResult = OrchCli.orch(context, listOf("board", "--json"), 40L, env.gitEnv())
        val board = if (boardResult is OrchResult.Ok) {
            runCatching { OrchTaskBoardParser.parse(boardResult.value.output) }.getOrNull()
        } else null
        val row = board?.tasks?.firstOrNull { createdId != null && it.id == createdId }
            ?: board?.tasks?.firstOrNull { it.goal == task.title }
        val orchTaskId = row?.id ?: createdId
        if (orchTaskId.isNullOrBlank()) {
            return OrchResult.Refused("orch new printed no task id: ${result.output.take(200)}")
        }
        return OrchResult.Ok(Dispatch(task.id, orchTaskId, row?.lane ?: (agent?.name ?: "")))
    }

    /** Read the board and find the row that runs this task, if any. */
    suspend fun status(context: Context, task: TeamTask): OrchTaskRow? {
        val id = task.orchTaskId ?: return null
        val board = when (val r = OrchTaskRepository.board(context)) {
            is OrchResult.Ok -> r.value
            else -> return null
        }
        return board.tasks.firstOrNull { it.id == id }
    }

    /**
     * orch row state -> Teams TaskStatus.
     * queued (not yet claimed) -> todo; running -> doing; review -> review;
     * merged (approved + merged) -> done; failed -> failed; cancelled -> cancelled.
     * Unknown states fall back to todo so a stale/odd row never blocks the UI.
     */
    fun mapStatus(rowState: String): String = when (rowState.trim().lowercase()) {
        "queued" -> TaskStatus.TODO
        "running" -> TaskStatus.DOING
        "review" -> TaskStatus.REVIEW
        "merged" -> TaskStatus.DONE
        "failed" -> TaskStatus.FAILED
        "cancelled" -> TaskStatus.CANCELLED
        else -> TaskStatus.TODO
    }
}
