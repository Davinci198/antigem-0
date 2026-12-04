package com.example.gemini.data.agent.dsh

import com.example.gemini.domain.model.Conversation

/**
 * The guest directory a DSH chat runs in.
 *
 * A chat may be pointed at its own folder with a `file://` URI — the orchestrator does exactly that,
 * so an agent told to work in a task worktree stays inside it. DSH wants a guest path, not a URI, and
 * the fallback must be explicit: treating `file:///root/dev/wt/x` as "not a path" silently moved every
 * lane into the shared folder, where an agent could edit files outside its task.
 */
internal fun dshGuestWorkspace(conversation: Conversation): String =
    conversation.workspaceUri
        .removePrefix("file://")
        .takeIf { it.startsWith("/") }
        ?: DshGuestPaths.SHARED_WORKSPACE
