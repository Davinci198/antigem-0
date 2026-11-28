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
class DshPageBridge {

    @JavascriptInterface
    fun onPageMessageSent() {
        Log.i(TAG, "the page sent a message: asking the chat to release its warm process")
        // JS bridge callbacks arrive on the WebView's JavaBridge thread; a blocking close would stall every later
        // JS-to-Java call behind it, and the page's own harness request goes over HTTP anyway — so hand it off.
        Thread { runCatching { DshSessionOwner.releaseNow() } }.start()
    }

    private companion object {
        const val TAG = "DshPageBridge"
    }
}
