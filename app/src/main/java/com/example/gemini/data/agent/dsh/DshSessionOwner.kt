package com.example.gemini.data.agent.dsh

import android.util.Log

import java.util.concurrent.atomic.AtomicReference

/**
 * One harness session has one owner at a time, and the app has two surfaces that want it.
 *
 * The chat holds the process it booted (that is what makes a second message fast), and the web page boots its own
 * profile; whichever takes a conversation while the other still has it is told the session "is owned by another
 * client". So the two take turns: a surface about to open a session first asks the other to let go, through this
 * holder. It is a lambda rather than a reference to the backend because the backend belongs to a V
 * [androidx.lifecycle.ViewModel] and outlives neither the screen nor the process.
 */
object DshSessionOwner {

    private val release = AtomicReference<(String) -> Unit>({})
    private val refresh = AtomicReference<() -> Unit>({})
    private val pageRelease = AtomicReference<() -> Unit>({})
    private val prewarm = AtomicReference<() -> Unit>({})
    private val deleted = AtomicReference<(String) -> Unit>({})
    private val pageRestart = AtomicReference<() -> Unit>({})
    private val mcpRows = AtomicReference<() -> Unit>({})
    private val applyPendingRestart = AtomicReference<() -> Unit>({})

    /**
     * Whether the user is looking at the DSH page right now.
     *
     * The page's harness stays up once it has been opened, so "the page is running" is not the same question as "the
     * page is in front of the user" — and only the second one justifies giving up the warm session after a chat turn.
     * Deciding on the first cost a full harness boot on every message once the page had ever been opened.
     */
    /**
     * True while the page's harness is being restarted in the background so it re-reads the session
     * the chat just wrote. The screen drops the dead page instead of showing a dead server.
     */
    @Volatile
    var pageHarnessRestarting: Boolean = false

    @Volatile
    var pageVisible: Boolean = false

    /** Called by the chat backend when it is created, so the web page can ask it to let go. */
    fun register(action: (String) -> Unit) {
        release.set(action)
    }

    /**
     * Asks whoever holds a session right now to close it. Safe to call when nothing is held.
     *
     * [reason] is log-only, and it is not decoration: closing a warm process costs the next turn a full harness
     * boot, so when that close turns up at the wrong moment the first question is who asked for it. Without the
     * reason, the log says only "the process was closed" and every surface is a suspect.
     */
    fun releaseNow(reason: String = "unspecified") {
        runCatching { release.get().invoke(reason) }
    }

    /**
     * Called when the DSH page hides. The chat backend registers here to boot its sdk process for the
     * current conversation without sending anything, so the next turn does not pay the harness boot again.
     */
    fun registerPrewarm(action: () -> Unit) {
        prewarm.set(action)
    }

    /** Boots the chat's sdk process in the background, if one is not already warm. Fire and forget. */
    fun prewarmNow() {
        runCatching { prewarm.get().invoke() }
    }

    /**
     * Called when the page hides while the harness still carries an old profile: the MCP rows (bridge port and
     * token) cannot be applied to a running harness, so it is restarted now, out of sight, instead of making the
     * user sit through the boot on the way back. Fire and forget.
     */
    fun registerApplyPendingRestart(action: () -> Unit) {
        applyPendingRestart.set(action)
    }

    fun applyPendingRestartNow() {
        runCatching { applyPendingRestart.get().invoke() }
    }

    /**
     * The opposite direction: a session started or renamed in the page is already on disk, so the chat list is rebuilt
     * from it. Registered separately because a page visit is not an app foreground and would otherwise stay invisible
     * until the next launch.
     */
    fun registerRefresh(action: () -> Unit) {
        refresh.set(action)
    }

    fun refreshNow() {
        runCatching { refresh.get().invoke() }
    }

    /**
     * The third direction: the page is sitting on a conversation the chat wants.
     *
     * Nothing is closed. The page is reloaded onto the same URL, which makes the harness release the session it had
     * open, so the chat can take it and the page is still there when the user looks back.
     */
    fun registerPageRelease(action: () -> Unit) {
        pageRelease.set(action)
    }

    fun releasePage() {
        runCatching { pageRelease.get().invoke() }
    }

    /** Called when a session is deleted from the page, so the chat list drops it too. */
    fun registerDeleted(action: (String) -> Unit) {
        deleted.set(action)
    }

    fun notifyDeleted(sessionId: String) {
        runCatching { deleted.get().invoke(sessionId) }
    }

    /** Called by the page after a delete: the harness was stopped to free the folders and must come back. */
    /**
     * Called when the app rewrote the MCP rows: tools are registered by the harness at boot, so a process that is
     * already up keeps serving the old set no matter what the patch says. Fire and forget.
     */
    fun registerMcpRowsChanged(action: () -> Unit) {
        mcpRows.set(action)
    }

    /** Asks the chat to retire the process that booted with the previous rows. Safe when nothing is held. */
    fun notifyMcpRowsChanged(reason: String) {
        runCatching { mcpRows.get().invoke() }
        Log.i("DshSessionOwner", "MCP rows changed: $reason")
    }

    fun registerPageRestart(action: () -> Unit) {
        pageRestart.set(action)
    }

    private val activeSession = AtomicReference<() -> String?>({ null })

    /**
     * Registered by the chat backend: the session of the conversation the chat has open right now.
     *
     * The web page restores whatever conversation it last had open from its own storage, so after per-chat
     * workspaces it routinely came back in a different chat's conversation. The screen asks here to learn
     * which one the user is actually talking to.
     */
    fun registerActiveSession(action: () -> String?) {
        activeSession.set(action)
    }

    fun activeSessionId(): String? = runCatching { activeSession.get().invoke() }.getOrNull()

    fun restartPage() {
        runCatching { pageRestart.get().invoke() }
    }

    /**
     * Set when the chat refreshed the web profile's MCP rows: the running page harness still carries
     * the old port and token in memory, so it must restart to pick the fresh ones up.
     */
    @Volatile
    var pageHarnessRestartPending: Boolean = false

    /**
     * Set when the chat has answered in a session the retained page is still showing.
     *
     * The page's harness keeps its own copy of the conversation in memory, and it is only asked to let go
     * before a chat turn — never after one. So a turn finished in the chat is invisible in the page until it
     * is reloaded, which is exactly the refresh the user used to perform by hand. The reload cannot run while
     * the page is paused (its scripts do not execute), so the flag waits for the user to come back.
     */
    @Volatile
    var pageStale: Boolean = false
        private set

    /** Text of the last chat message, so the page can prove whether it actually rendered it. */
    @Volatile
    private var staleText: String? = null

    fun markPageStale(lastUserText: String? = null) {
        staleText = lastUserText
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.takeIf { it.length >= 4 }
            ?.take(48)
        pageStale = true
    }

    /**
     * Consumes the staleness once.
     *
     * Returns null when the page is fresh, "" when it is stale but there is no text to look for, or
     * a short snippet of the last chat message so the screen can verify the reload really rendered it.
     */
    fun takePageStale(): String? {
        if (!pageStale) return null
        pageStale = false
        val text = staleText
        staleText = null
        return text ?: ""
    }
}
