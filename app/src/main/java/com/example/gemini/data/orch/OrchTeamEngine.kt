package com.example.gemini.data.orch

import android.content.Context
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.data.teams.Member
import com.example.gemini.data.teams.TaskStatus
import com.example.gemini.data.teams.TeamTask
import com.example.gemini.data.teams.store.TeamFiles
import com.example.gemini.data.teams.store.TeamsDb
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Member-turn engine on top of the orchestrator.
 *
 * Ownership (review-task-mapping §§1–3): Teams owns meaning (status/note/result/attempts/...),
 * orch owns execution (row state/branch/verdict/...). This engine only ever writes the Teams side,
 * through [TeamsDb] (never raw SQLite), and re-reads the row after every write.
 *
 * Threading: an [object] with a [Mutex] and no other state. Each call opens its own [TeamsDb]
 * on the app context, closes it in `finally`, and returns DB state — no caches, no singletons.
 */
object OrchTeamEngine {
    private val lock = Mutex()

    private fun dbOf(context: Context): TeamsDb {
        val app = context.applicationContext ?: context
        return TeamsDb(app, TeamFiles.under(LocalEnvironmentManager.getHomeDir(app)).dbFile)
    }

    private suspend fun <T> withDb(context: Context, block: suspend (TeamsDb) -> T): T {
        val db = dbOf(context)
        try {
            return block(db)
        } finally {
            runCatching { db.close() }
        }
    }

    /**
     * Dispatch a Teams task to orch: create the board row via [OrchTeamBridge.dispatch], then stamp
     * the Teams pointer ([TeamTask.orchTaskId]) and the owner-turn fields (DOING + startedAt +
     * attempts+1, cf. upstream `TaskTurns.ownerTurn`).
     *
     * Refusals (typed [OrchResult.Refused], never an exception): task already DOING, member's agent
     * has no roster entry, or the bridge itself refuses. [OrchResult.Unavailable] passes through.
     */
    suspend fun dispatchTask(
        context: Context,
        task: TeamTask,
        member: Member,
        roster: OrchRoster
    ): OrchResult<OrchTeamBridge.Dispatch> = lock.withLock {
        withDb(context) { db ->
            val fresh = db.task(task.id) ?: task
            if (fresh.status == TaskStatus.DOING) {
                return@withDb OrchResult.Refused(
                    "task #${fresh.num} is already DOING; refresh it instead of dispatching again"
                )
            }
            val agent = OrchTeamBridge.rosterAgentFor(roster, member)
                ?: return@withDb OrchResult.Refused(
                    "member @${member.name} runs agent \"${member.agent}\", " +
                        "which has no roster entry; dispatch refused without guessing a lane"
                )
            // No org/repo scope is known at this layer; the bridge falls back to its default scope.
            val dispatched = OrchTeamBridge.dispatch(context, member, fresh, roster, null, null)
            if (dispatched !is OrchResult.Ok) return@withDb dispatched
            val now = System.currentTimeMillis()
            val lane = dispatched.value.lane.ifBlank { "orch" }
            db.putTask(
                fresh.copy(
                    orchTaskId = dispatched.value.orchTaskId,
                    status = TaskStatus.DOING,
                    startedAt = fresh.startedAt ?: now,
                    attempts = fresh.attempts + 1,
                    note = "${member.name} dispatched to $lane",
                    updatedAt = now
                )
            )
            db.task(fresh.id) // confirming re-read; the returned id is the bridge's in any case
            dispatched
        }
    }

    /**
     * Reconcile one task with its orch row: map the row state via [OrchTeamBridge.mapStatus] and
     * write back only Teams-owned fields (status/note/result, plus doneAt on a new settle and the
     * routine updatedAt). Never touches user-written content (title/brief/doneWhen/needs/question/...).
     *
     * Guards: no orch pointer or unreadable board → return DB state unchanged; an already-settled
     * Teams task is never resurrected from a possibly stale row; WAITING/NEEDS_YOU live only in
     * Teams (mapping §1) so a `running` row never clears a block — only the note is refreshed.
     */
    suspend fun refreshTask(context: Context, task: TeamTask): TeamTask = lock.withLock {
        withDb(context) { db ->
            val fresh = db.task(task.id) ?: task
            if (fresh.settled) return@withDb fresh
            val row = OrchTeamBridge.status(context, fresh) ?: return@withDb fresh
            val mapped = OrchTeamBridge.mapStatus(row.state)
            val teamsBlocked = fresh.status == TaskStatus.WAITING || fresh.status == TaskStatus.NEEDS_YOU
            val nextStatus = if (teamsBlocked) fresh.status else mapped
            val now = System.currentTimeMillis()
            val note = "orch ${row.state} (${row.ageSeconds}s old)"
            val nextResult = if (nextStatus == TaskStatus.DONE && fresh.result.isBlank()) {
                ("orch merged " + row.mergeCommit).trim()
            } else {
                fresh.result
            }
            val nextDoneAt = if (nextStatus in TaskStatus.SETTLED && fresh.doneAt == null) now else fresh.doneAt
            if (nextStatus == fresh.status && note == fresh.note &&
                nextResult == fresh.result && nextDoneAt == fresh.doneAt
            ) {
                return@withDb fresh
            }
            db.putTask(
                fresh.copy(
                    status = nextStatus,
                    note = note,
                    result = nextResult,
                    doneAt = nextDoneAt,
                    updatedAt = now
                )
            )
            db.task(fresh.id) ?: fresh
        }
    }

    /**
     * Cancel a Teams task. Orch has no cancel verb, so nothing on the runner is stopped or faked:
     * the Teams row goes CANCELLED with a note naming the orphaned orch row, which keeps whatever
     * state it had until someone archives it from the board.
     *
     * @return true when the task ends up CANCELLED (already was, or just marked and re-read back).
     */
    suspend fun cancelTask(context: Context, task: TeamTask): Boolean = lock.withLock {
        withDb(context) { db ->
            val fresh = db.task(task.id) ?: return@withDb false
            if (fresh.settled) return@withDb fresh.status == TaskStatus.CANCELLED
            val rowRef = fresh.orchTaskId?.let { "orch row $it" } ?: "no orch row was ever dispatched"
            db.putTask(
                fresh.copy(
                    status = TaskStatus.CANCELLED,
                    note = "cancelled in Teams; $rowRef keeps whatever state it had " +
                        "(orch has no cancel — archive it from the board)",
                    updatedAt = System.currentTimeMillis()
                )
            )
            db.task(fresh.id)?.status == TaskStatus.CANCELLED
        }
    }
}
