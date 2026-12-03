package com.example.gemini.data.orch

import com.example.gemini.domain.model.AgentKind
import kotlinx.coroutines.flow.StateFlow

/** What the panel needs from the chat layer to put an orchestrator task on an app agent. */
data class OrchLaneResult(
    val ok: Boolean,
    val text: String,
    val error: String?,
    val conversationId: String,
    val timedOut: Boolean = false
)

/**
 * Implemented by `ChatViewModel`. A lane here is a **chat turn**, not a headless process: the panel
 * opens a chat for the chosen agent, points it at the task worktree where the backend honours
 * `Conversation.workspaceUri`, sends the prompt and waits for the turn to end. The operator still
 * presses Finish; the protocol gate (report + diff) is not guessed by the panel.
 */
interface OrchLaneHost {
    val enabledAgents: StateFlow<Set<AgentKind>>
    suspend fun dispatchLane(agent: AgentKind, prompt: String, workspaceUri: String?): OrchLaneResult
}
