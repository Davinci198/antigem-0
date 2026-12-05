package com.example.gemini.data.agent.dsh

import com.example.gemini.domain.model.AgentKind
import com.example.gemini.domain.model.Conversation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A chat's guest directory decides where an agent may write. The orchestrator points a conversation at a
 * `file://` worktree URI, and reading that as "not a path" moved every lane into the shared folder.
 */
class DshWorkspaceTest {

    private fun chat(workspace: String) = Conversation(
        agent = AgentKind.DEEPSEEK_HARNESS,
        workspaceUri = workspace,
    )

    @Test
    fun `a file uri becomes the guest path`() {
        assertEquals(
            "/root/dev/wt/abc-reviewer",
            dshGuestWorkspace(chat("file:///root/dev/wt/abc-reviewer"))
        )
    }

    @Test
    fun `a bare guest path is kept`() {
        assertEquals("/root/chat", dshGuestWorkspace(chat("/root/chat")))
    }

    @Test
    fun `an empty workspace falls back to the shared folder`() {
        assertEquals(DshGuestPaths.SHARED_WORKSPACE, dshGuestWorkspace(chat("")))
    }

    @Test
    fun `a relative or remote uri is not trusted as a guest path`() {
        assertEquals(DshGuestPaths.SHARED_WORKSPACE, dshGuestWorkspace(chat("content://tree/1")))
        assertEquals(DshGuestPaths.SHARED_WORKSPACE, dshGuestWorkspace(chat("relative/dir")))
    }
}
