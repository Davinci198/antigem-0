package com.example.gemini.data.agent.dsh

import android.util.Log
import android.webkit.JavascriptInterface

/**
 * The one callback the harness page is allowed to make into the app.
 *
 * The page is a second harness client, and the harness hands a session to one client at a time. The chat
 * keeps its process warm between turns, so a message typed in the page can win or lose the claim depending
 * on what the chat did since the user last left it. This hook fires on the page's send path — before the
 * page's own harness asks for the session — and hands the claim over to the page, so a send from the page
 * never races a warm chat process.
 *
 * Deliberately tiny: no ids, no payload, no file access. It is registered under the name `AndroidDSH` and
 * only wired to [DshSessionOwner.releaseNow].
 */
class DshPageBridge(private val context: android.content.Context) {

    @JavascriptInterface
    fun onPageMessageSent() {
        // A hidden page still dispatches DOM events: the WebView is never removed from the layout, only moved out of
        // sight, so its listeners stay alive while the user types in the chat. Closing the warm process on a keystroke
        // that was never meant for the page made every second message pay the whole harness boot again — the close
        // landed a second or two before the chat's own turn needed the process. A page nobody is looking at cannot be
        // sending anything.
        if (!DshSessionOwner.pageVisible) {
            Log.i(TAG, "page send ignored: the page is not in front of the user")
            return
        }
        Log.i(TAG, "the page sent a message: asking the chat to release its warm process")
        // JS bridge callbacks arrive on the WebView's JavaBridge thread; a blocking close would stall every later
        // JS-to-Java call behind it, and the page's own harness request goes over HTTP anyway — so hand it off.
        Thread { runCatching { DshSessionOwner.releaseNow("page-hook") } }.start()
    }

    /** Renames a session in the harness's own cache, which is what the DSH page shows. */
    @JavascriptInterface
    fun renameSession(sessionId: String, title: String) {
        if (sessionId.isBlank() || title.isBlank()) return
        Thread {
            runCatching {
                val changed = DshMaintenance.renameSession(context, sessionId, title.take(48))
                Log.i(TAG, "page rename $sessionId -> $title: $changed row(s)")
            }.onFailure { Log.w(TAG, "page rename failed: ${it.message}") }
        }.start()
    }

    /** The session list for the page's own delete panel: `[{"id":…,"title":…}]`. */
    @JavascriptInterface
    fun sessionsJson(): String = sessionsSnapshot

    companion object {
        private const val TAG = "DshPageBridge"

        /** Written by the chat backend when it imports sessions, read by the page's panel. */
        @Volatile
        var sessionsSnapshot: String = "[]"

        fun updateSessions(rows: List<Pair<String, String>>) {
            sessionsSnapshot = rows.joinToString(prefix = "[", postfix = "]") { (id, title) ->
                "{\"id\":${quote(id)},\"title\":${quote(title)}}"
            }
        }

        fun quote(value: String): String = buildString {
            append('"')
            value.forEach { c ->
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (c < ' ') append(String.format("\\u%04x", c.code)) else append(c)
                }
            }
            append('"')
        }
    }

    /** Diagnostic only: the page reports how it stores state, so the app can open the right session. */
    @JavascriptInterface
    fun logPageInfo(info: String) {
        Log.i(TAG, "page info: ${info.take(1200)}")
    }

    /** Deletes a session folder and its title cache. The page must reload to drop it from its list. */
    @JavascriptInterface
    fun deleteSession(sessionId: String) {
        if (sessionId.isBlank()) return
        Thread {
            runCatching {
                // The page's own harness holds the deleted sessions open in memory: deleting the
                // folders under it left it answering nothing. Stop it first — the screen restarts
                // it on the way back, so the reload lands on a fresh, consistent harness.
                DshWebServer.stopNow("a session was deleted from the page")
                val removed = DshMaintenance.deleteSession(context, sessionId)
                if (removed) DshSessionOwner.notifyDeleted(sessionId)
                Log.i(TAG, "page delete $sessionId: $removed")
            }.onFailure { Log.w(TAG, "page delete failed: ${it.message}") }
            // The folders are gone and the harness was stopped for it: bring it straight back, or the
            // page stays on a dead server and nothing typed there reaches the harness any more.
            DshSessionOwner.restartPage()
        }.start()
    }

    /** Deletes several sessions in one go (the panel's multi-select), then restarts the harness once. */
    @JavascriptInterface
    fun deleteSessions(sessionIds: String) {
        if (sessionIds.isBlank()) return
        Thread {
            val ids = sessionIds.split(',').map { it.trim() }.filter { it.isNotBlank() }
            ids.forEach { id ->
                runCatching {
                    val removed = DshMaintenance.deleteSession(context, id)
                    if (removed) DshSessionOwner.notifyDeleted(id)
                    Log.i(TAG, "page delete $id: $removed")
                }.onFailure { Log.w(TAG, "page delete $id failed: ${it.message}") }
            }
            // restartPage() only bumps a counter, and start() reuses a live harness: without this stop the
            // sessions the page still holds in memory stay answerable - the failure the single delete fixed.
            DshWebServer.stopNow("sessions were deleted from the page")
            DshSessionOwner.restartPage()
        }.start()
    }
}
