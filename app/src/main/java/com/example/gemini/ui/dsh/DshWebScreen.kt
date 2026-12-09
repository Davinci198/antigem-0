package com.example.gemini.ui.dsh

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Message
import android.util.Log
import android.view.ViewGroup
import android.webkit.*
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.gemini.R
import com.example.gemini.data.agent.dsh.DshDiskSessions
import com.example.gemini.data.agent.dsh.DshMaintenance
import com.example.gemini.data.agent.dsh.DshPreferences
import com.example.gemini.data.agent.dsh.DshSessionOwner
import com.example.gemini.data.agent.dsh.DshUiInjector
import com.example.gemini.data.agent.dsh.DshWebServer
import com.example.gemini.data.agent.dsh.DshWebServerInstance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private const val TAG = "DshWebScreen"

/**
 * Probe run after every page load: the harness answers a token-less or stale
 * request with a small 401 page whose text body is this sentence. That page is
 * a normal, successfully loaded page, so no error callback fires for it — it has
 * to be recognised from its text.
 */
private const val AUTH_PAGE_PROBE =
    "(document.body && document.body.innerText || '').slice(0, 200)"

/** How many times one visit may reload the page after landing on the 401 page. */
private const val MAX_AUTH_RELOADS = 3

/**
 * How many times the page may reboot the harness by itself before the freshness chip takes over.
 *
 * Two is enough to absorb the normal case (the chat wrote while the page was showing the conversation) and
 * still bounded: a page that refuses the session after two boots is a real failure, and rebooting it forever
 * would cost a harness start every couple of seconds.
 */
private const val MAX_AUTO_REFRESHES = 2

/** Leave a turn time to settle before dropping the page and booting a new harness under it. */
private const val AUTO_REFRESH_COOLDOWN_MS = 15_000L

/** Reads the conversation the GUI has stored, so a pin can be verified after it mounts. */
private const val CURRENT_SESSION_JS =
    "(function(){try{return (JSON.parse(localStorage.getItem('dsh.sessions.current')||'{}')||{}).sessionId||''}catch(e){return ''}})()"

/**
 * Points the GUI at one conversation. The GUI restores `dsh.sessions.current` on boot, so writing the key
 * before it mounts is what decides which conversation the page opens; `__ID__` is replaced with the id.
 */
private val PIN_SESSION_JS = """
    (function () {
      try {
        var id = '__ID__';
        var raw = localStorage.getItem('dsh.sessions.current');
        var cur = '';
        try { cur = (JSON.parse(raw || '{}') || {}).sessionId || ''; } catch (e) { cur = ''; }
        function norm(v) { return String(v || '').replace(/^session-/, ''); }
        if (raw && norm(cur) === norm(id)) return 'same:' + cur;
        localStorage.setItem('dsh.sessions.current', JSON.stringify({ sessionId: id }));
        // Nothing stored yet means the GUI has not restored anything: it will read this on mount.
        return raw ? ('switched:' + cur) : ('seeded:' + id);
      } catch (e) { return 'error:' + (e && e.message); }
    })()
""".trimIndent()

/** How long `dsh web` may take to print its URL before the screen fails. */
private const val WEB_READY_TIMEOUT_MS = 120_000L

/**
 * What must survive a visit of the screen: the harness process handle and the
 * WebView that is showing its GUI.
 *
 * Both used to be dropped when the screen was hidden, which meant the page was
 * rebuilt and reloaded — a full boot of the harness GUI — every time the user
 * stepped over to the chat and back. Keeping the view alive makes switching
 * instant and leaves scroll position, open drawer and a running answer intact.
 */
private object DshWebRetained {
    var instance: DshWebServerInstance? = null

    private var webView: WebView? = null
    /** URL plus reload counter: a changed counter means the token has to be re-read. */
    private var webKey: String? = null

    /**
     * The Activity the retained page was built with, held weakly.
     *
     * A WebView built with the application context cannot show the native popups the page needs: a `<select>`
     * gets focus and no list appears (the harness' provider picker was unusable), and an alert or file picker
     * silently does nothing. The page is still retained across screens; when Android recreates the Activity the
     * old view is dropped instead of being reattached to a dead context.
     */
    private var hostActivity: java.lang.ref.WeakReference<android.app.Activity>? = null

    /** The retained page, so the screen can pause it while it is out of sight. */
    fun page(): WebView? = webView

    /** The last real harness URL loaded (token included), so a detached page can be brought back to it. */
    private var liveUrl: String? = null

    /** True while the page is parked on about:blank to free the session. */
    private var detached = false

    /**
     * The conversation this page was last pointed at. A pin is attempted once per session id: a GUI that
     * refuses an id must not start a reload loop.
     */
    private var pinnedSession: String? = null

    /** The session id this page was last confirmed to be showing, and how many re-pins were spent. */
    private var pinConfirmedFor: String? = null
    private var pinRetries = 0

    /** When the page was last restored from about:blank, so the stale reload does not load it twice. */
    private var restoredAt: Long = 0L

    fun isDetached(): Boolean = detached

    fun attach(
        context: Context,
        url: String,
        key: String,
        onAuthPage: () -> Unit,
        onRendererGone: () -> Unit = {},
    ): WebView {
        val activity = context.findActivity()
        val existing = webView
        val sameHost = activity == null || hostActivity?.get() === activity
        if (existing != null && webKey == key && sameHost) {
            Log.i(TAG, "reusing the loaded page (no reload)")
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        existing?.let { runCatching { (it.parent as? ViewGroup)?.removeView(it) }; runCatching { it.destroy() } }
        Log.i(TAG, "loading the harness page: ${url.substringBefore('?')}")
        pruneHarnessCookies()
        detached = false
        pinConfirmedFor = null
        pinRetries = 0
        liveUrl = url
        // Build on the Activity itself, not on the themed wrapper Compose hands us: a <select> popup (the
        // Models page's provider picker) is an Android window owned by the WebView, and it needs that
        // Activity's token. Without it the tap focuses the field and no list ever appears.
        val host = activity ?: context
        Log.i(
            TAG,
            "harness page context: ${host.javaClass.name} (activity resolved=${activity != null})",
        )
        return buildDshWebView(host, url, onAuthPage, onRendererGone).also {
            webView = it
            webKey = key
            hostActivity = activity?.let { host -> java.lang.ref.WeakReference(host) }
        }
    }

    /** Drops the page on request (a restart), so the next attach loads a fresh one. */
    fun dropPage() {
        webView?.let { runCatching { (it.parent as? ViewGroup)?.removeView(it) }; runCatching { it.destroy() } }
        webView = null
        webKey = null
        hostActivity = null
        pinnedSession = null
        pinConfirmedFor = null
        pinRetries = 0
    }

    /**
     * Opens [sessionId] — the conversation the chat has — in the web GUI.
     *
     * The GUI has no route for this: it keeps "which conversation is open" in the origin's storage
     * (`dsh.sessions.current`) and restores it on every load. With per-chat workspaces that remembered
     * conversation belongs to another chat, so the page and the chat were reading and writing different
     * sessions. Writing the key and reloading puts the page on the chat's conversation.
     *
     * [reloadSeeded] is for a page that is already mounted: there a freshly seeded key would be shown
     * only after a reload. On page-finished the key is written before the GUI mounts, so no reload.
     */
    fun openChatSession(sessionId: String?, reloadSeeded: Boolean = false) {
        val page = webView ?: return
        if (sessionId.isNullOrBlank() || detached) return
        if (sessionId == pinnedSession) return
        if (pinConfirmedFor != sessionId) pinRetries = 0
        page.evaluateJavascript(PIN_SESSION_JS.replace("__ID__", sessionId)) { result ->
            if (result == null) return@evaluateJavascript
            // Only a real answer counts: on about:blank (or before the GUI's origin exists) the script
            // cannot read storage, and marking the id as pinned would skip the attempt after the load.
            val same = result.contains("same")
            val switched = result.contains("switched")
            val seeded = result.contains("seeded")
            if (!same && !switched && !seeded) {
                Log.w(TAG, "cannot point the page at the chat's session yet: $result")
                return@evaluateJavascript
            }
            pinnedSession = sessionId
            if (switched || (seeded && reloadSeeded)) {
                Log.i(TAG, "the page remembered another conversation; opening the chat's session and reloading")
                page.post { runCatching { page.evaluateJavascript("window.location.reload()", null) } }
            } else {
                Log.i(TAG, "the page is on the chat's session (stored=${!seeded})")
            }
        }
    }

    /**
     * Re-checks the pin once the GUI has mounted.
     *
     * Writing the key before the GUI boots is not always enough: on a fresh harness origin the GUI restored
     * nothing, opened a session of its own and overwrote the key, so the page ended up in another
     * conversation (and the user saw "this session is already in use"). This reads what the GUI actually
     * stored and re-pins once or twice, then stops so a GUI that refuses the id cannot spin.
     */
    fun verifyChatSession(sessionId: String?) {
        val page = webView ?: return
        if (sessionId.isNullOrBlank() || detached) return
        if (pinConfirmedFor == sessionId) return
        page.evaluateJavascript(CURRENT_SESSION_JS) { result ->
            val actual = (result ?: "").trim('"')
            if (normaliseSession(actual) == normaliseSession(sessionId)) {
                pinConfirmedFor = sessionId
                Log.i(TAG, "pin verified: the page is showing the chat's conversation")
                return@evaluateJavascript
            }
            // The harness GUI restores its own session on boot and ignores the key we write before it mounts.
            // Re-pinning and reloading here only made the page flicker in a loop (the visible "auto-refresh"),
            // so the mismatch is logged once and left alone: the session can be switched in the GUI. The
            // pin is still attempted before the first load, so a freshly mounted page still opens the chat's
            // conversation when the GUI honours the key.
            pinConfirmedFor = sessionId
            // Both ids in the log: a mismatch here is the difference between what the chat thinks is open
            // and what the GUI stored, and the two namespaces (`session-<uuid>` on disk, the GUI's own id)
            // are what a later pin has to reconcile.
            Log.w(
                TAG,
                "the page stayed on its own session ($actual); the chat has $sessionId; " +
                    "auto-refresh disabled for this visit",
            )
        }
    }

    private fun normaliseSession(id: String) = id.trim().removePrefix("session-")

    /**
     * Drops the auth cookies earlier harness boots left behind.
     *
     * `dsh web` authorises a tab with a cookie named after its authority (host:port) that lives for 30
     * days. Every restart on a different port (the fallback when 43117 is still busy) adds another one,
     * and the URLs are all `127.0.0.1`, so the cookies pile up on one origin; the request then carries
     * so many headers that the harness answers HTTP 431 and the WebView shows an error page. The cookie
     * for the current boot is set again by the token request, so removing them all here is safe.
     */
    private fun pruneHarnessCookies() {
        runCatching {
            val manager = CookieManager.getInstance()
            val origin = "http://127.0.0.1/"
            val stored = manager.getCookie(origin).orEmpty()
            if (stored.isBlank()) return
            var removed = 0
            stored.split(';').forEach { pair ->
                val name = pair.substringBefore('=').trim()
                if (!name.startsWith("dsh-auth-")) return@forEach
                manager.setCookie(origin, "$name=; Max-Age=0; Path=/")
                removed++
            }
            if (removed > 0) Log.i(TAG, "pruned $removed stale harness auth cookie(s) from an earlier boot")
        }
    }

    /**
     * Lets go of the conversation the page has open, without closing the page.
     *
     * The harness hands one session to one client, so a chat turn needs the page to let go. A reload cannot
     * do it (the GUI reopens the conversation on load and re-claims it) and clicking its New Session control
     * navigated away — and created an empty session per hand-over. Parking the page on about:blank closes
     * its client connection, which is what actually releases the session, and leaves the conversation as the
     * one the GUI restores when the page is brought back.
     */
    fun releasePageSession() {
        val page = webView ?: return
        // Nothing to read first: the GUI keeps which conversation is open in the origin's storage, not in
        // the URL (it has no route for it), so parking is enough — the pin decides what comes back.
        detached = true
        Log.i(TAG, "page release: parked on about:blank")
        page.post { runCatching { page.loadUrl("about:blank") } }
    }

    /** Brings a detached page back to the harness, or reloads it onto the same URL. */
    fun reloadPageSession() {
        val page = webView ?: return
        // The URL the harness advertises right now, not the one this page remembers: a harness replaced
        // while the page was parked has a new launch token, and the old URL only answers 401
        // ("authentication required"). liveUrl knows nothing newer than what this WebView last loaded.
        val base = DshWebServer.url() ?: liveUrl
        if (detached && base != null) {
            detached = false
            restoredAt = System.currentTimeMillis()
            liveUrl = base
            // The current URL, not a remembered one: after a harness restart the old port and token are
            // dead, and the token is what authorises the tab.
            Log.i(TAG, "page restore: ${base.substringBefore('?')}")
            runCatching { page.loadUrl(base) }
            return
        }
        // The return-to-page path already restored it a moment ago; a second load only flashes the page.
        if (System.currentTimeMillis() - restoredAt < 3_000) return
        runCatching { page.evaluateJavascript("window.location.reload()", null) }
    }
}

/**
 * Full-screen overlay that runs the DSH web profile inside the Ubuntu guest and
 * shows its GUI in a WebView.
 *
 * The `dsh web` process is owned by this screen and only by this screen: it is
 * spawned the first time [isVisible] turns true, and [DshWebServerInstance.stop]
 * runs on request (the close action), so no guest process can outlive the app.
 * Hiding the screen — the minimize action, or a switch to the chat — keeps the
 * process and the loaded page alive, so coming back is instant and lands on the
 * same scroll position instead of booting the harness GUI again.
 *
 * While the harness has not announced its URL yet, a small status line is shown;
 * once [DshWebServerInstance.url] carries the advertised URL (launch token
 * included), it is loaded in a plain WebView. The page itself gets no overlays of
 * any kind — the only chrome is the slim top bar above the WebView.
 */
/**
 * True when the page has an unsent message in a focused field.
 *
 * A reboot replaces the WebView, so anything typed but not sent is lost. This is the one case where the
 * automatic refresh waits and the chip is offered instead; the question is a single JS read, and any error
 * answers "no" so a broken page can never block the refresh.
 */
private suspend fun pageHasTypedInput(): Boolean {
    val page = DshWebRetained.page() ?: return false
    return suspendCancellableCoroutine { continuation ->
        page.evaluateJavascript(
            "(function(){try{var a=document.activeElement;if(!a)return false;" +
                "var t=(a.tagName||'').toUpperCase();" +
                "return (t==='TEXTAREA'||t==='INPUT') && !!a.value && a.value.length>0}catch(e){return false}})()"
        ) { result -> continuation.resume(result?.contains("true") == true) }
    }
}

@Composable
fun DshWebScreen(
    isVisible: Boolean,
    onClose: () -> Unit,
    onMinimize: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var instance by remember { mutableStateOf(DshWebRetained.instance?.takeIf { it.isAlive }) }
    var startFailed by remember { mutableStateOf(false) }
    var restartRequested by remember { mutableIntStateOf(0) }
    /** Text of the chat's last turn, kept while a reload is being proven to have rendered it. */
    var staleText by remember { mutableStateOf<String?>(null) }
    /** True when the page still does not show the chat's last turn after a reload. */
    var showRefresh by remember { mutableStateOf(false) }
    /** Automatic reboots spent on this visit; the chip appears when they run out. */
    var autoRefreshes by remember { mutableIntStateOf(0) }
    var lastAutoRefreshAt by remember { mutableLongStateOf(0L) }
    /** One free re-boot per visit: Android killing the harness must not leave a dead page. */
    var autoRestartUsed by remember { mutableStateOf(false) }
    /**
     * Bumped when the page turns out to be the harness 401 page, which recreates
     * the WebView against the freshest advertised URL. The launch token is
     * printed once per `dsh web` start and rotates whenever the process boots
     * again, so a page loaded from an older URL stops being authorised.
     */
    var authReloads by remember { mutableIntStateOf(0) }
    /** Bumped when the WebView's renderer process dies; the view is rebuilt against the same URL. */
    var rendererReloads by remember { mutableIntStateOf(0) }
    /** Sessions shown by the manage dialog, loaded from the same disk store the harness writes. */
    var manageSessions by remember { mutableStateOf<List<DshDiskSessions.DiskSession>>(emptyList()) }
    var showManage by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<DshDiskSessions.DiskSession?>(null) }
    var renameText by remember { mutableStateOf("") }

    // The harness outlives this screen: [DshWebServer] owns one process and this
    // effect only attaches to it, so reopening the screen is instant and does not
    // spawn another `dsh web`. Restarting is the user's decision (the refresh
    // action in the top bar), never a side effect of closing the overlay.
    // The chat asks the page to let go of a conversation by reloading it, so the page keeps its process and its token.
    DisposableEffect(instance) {
        DshSessionOwner.registerPageRelease { DshWebRetained.releasePageSession() }
        // A delete from the page stops the harness to free the folders; it must come straight back.
        DshSessionOwner.registerPageRestart { restartRequested++ }
        // Leaving the page applies a profile change while nothing is watching: a restart asked for from here
        // used to reach no one, so the harness kept the old MCP rows or provider until the next visit. The same
        // restart this screen already performs for the refresh action is the right answer.
        DshSessionOwner.registerApplyPendingRestart { restartRequested++ }
        onDispose {
            // The release registration stays: [DshWebRetained] keeps the page (and its socket) alive across
            // screens, so a chat turn started after this screen is gone still needs the page to let go of the
            // session. The action is a no-op once the page has been dropped, and parking an off-screen page is
            // exactly what is wanted.
            DshSessionOwner.registerPageRestart {}
            DshSessionOwner.registerApplyPendingRestart {}
        }
    }

    LaunchedEffect(isVisible) {
        DshSessionOwner.pageVisible = isVisible
    }
    // The harness can be replaced while this screen is hidden: a background restart after a profile change,
    // or a restart once the guest process died. The retained instance would then keep the previous launch
    // token, and the new harness answers that URL with 401 — which presented as "the web page stopped
    // opening after a couple of turns". Adopt whatever is live before the page is shown again.
    LaunchedEffect(isVisible) {
        if (!isVisible) return@LaunchedEffect
        val live = DshWebServer.instance() ?: return@LaunchedEffect
        if (live !== instance) {
            Log.i(TAG, "the page harness was replaced while away; adopting the live one")
            instance = live
            DshWebRetained.instance = live
        }
    }
    DisposableEffect(Unit) {
        onDispose { DshSessionOwner.pageVisible = false }
    }

    LaunchedEffect(isVisible, restartRequested) {
        // Leaving the page rebuilds the chat list: whatever the page started or renamed is already on disk, and half of
        // a shared session that never appears in the other surface is the complaint that started this.
        if (!isVisible) {
            com.example.gemini.data.agent.dsh.DshSessionOwner.refreshNow()
            // Leaving the page goes back to the chat: boot its sdk process in the background so the next
            // message does not pay the boot. The flag is cleared here, before the prewarm, because the two
            // effects are not ordered: the prewarm refuses while the page still counts as visible.
            com.example.gemini.data.agent.dsh.DshSessionOwner.pageVisible = false
            // A profile change waiting for a restart is applied while the page is out of sight: the boot
            // overlaps with the chat instead of making the user watch "Starting" on the way back.
            com.example.gemini.data.agent.dsh.DshSessionOwner.applyPendingRestartNow()
            com.example.gemini.data.agent.dsh.DshSessionOwner.prewarmNow()
            return@LaunchedEffect
        }
        // Opening the page is a decision to run the harness, whatever the last stop said.
        com.example.gemini.data.local.ContainerHold.release()
        // From now on the app warms this harness at start, so the next launch finds it running
        // (remembered here and only here: a user who never opens the page is never warmed).
        DshPreferences(context).setWebPageUsed()
        startFailed = false
        // A pending restart only means something for a harness that is already up: it read the old profile and
        // nobody can hand it the new one. A boot starting now reads every file it needs, so a flag left over
        // from an earlier change would kill it a second after it publishes its URL - one wasted boot per visit
        // and a new origin, which is what the port churn looked like.
        if (!com.example.gemini.data.agent.dsh.DshWebServer.isRunning()) {
            com.example.gemini.data.agent.dsh.DshSessionOwner.pageHarnessRestartPending = false
        }
        // NonCancellable: leaving the screen while the harness boots used to cancel this
        // effect, drop the started instance, and leave a live harness nobody was attached to;
        // the page then never loaded until the next visit.
        val started = withContext(NonCancellable + Dispatchers.IO) {
            // The chat keeps the process it booted; the harness lets one client own a session, so hand it over here
            // before the page's own harness starts, or every continuation reads "the session is owned by another
            // client".
            com.example.gemini.data.agent.dsh.DshSessionOwner.releaseNow("page-open")
            DshWebServer.start(context) { line -> Log.d(TAG, line) }
        }
        if (started == null) {
            startFailed = true
        } else {
            instance = started
            DshWebRetained.instance = started
            // A profile refresh that landed while this harness booted cannot be applied to it: its config
            // was read at start, and the flag was set after this visit already checked it. Consume it now,
            // so the page is not left calling a bridge port from the previous profile until the next visit.
            if (DshSessionOwner.pageHarnessRestartPending) {
                DshSessionOwner.pageHarnessRestartPending = false
                // Tell the death watcher below this stop is planned: without the flag it counts as a
                // harness death and stops it a second time in the same second.
                DshSessionOwner.pageHarnessRestarting = true
                Log.i(TAG, "the web profile changed while the harness booted; restarting it once")
                DshWebServer.stopNow("the web profile changed while this harness was booting")
                DshWebRetained.dropPage()
                instance = null
                restartRequested++
            }
        }
    }

    // A fresh visit may use the free restart again; a running one must not, or a
    // harness that keeps dying would be rebooted in a loop instead of reported.
    LaunchedEffect(isVisible) {
        if (isVisible) autoRestartUsed = false
    }

    // Leaving the screen keeps the process and the page alive on purpose: the view state is
    // kept by [DshWebRetained], so switching to the chat and back does not boot the GUI again.
    // The page itself is paused while it is out of sight: a harness GUI left rendering behind the
    // chat runs its timers and animations forever and eats the phone alive (the chat stopped
    // answering because of it), so pausing costs nothing and restoring is still instant.
    DisposableEffect(isVisible) {
        // A chat turn restarted the page's harness in the background and its new address is not known
        // yet: drop the dead page now, so the user sees the boot state instead of a dead-server page.
        if (isVisible && instance?.isAlive == false) {
            DshWebRetained.dropPage()
            instance = null
        }
        val page = DshWebRetained.page()
        if (isVisible) {
            // Each visit gets its free re-boot again: a harness stopped on the user's behalf (a
            // session delete from the page) must restart when they come back, every time.
            autoRestartUsed = false
            // A chat turn refreshed the web profile's MCP rows: the running harness still carries the
            // old port and token, so it restarts now, before the page reopens its conversation.
            if (DshSessionOwner.pageHarnessRestartPending) {
                DshSessionOwner.pageHarnessRestartPending = false
                // Same race as the boot-time path: the process dies before recomposition clears
                // `instance`, so the watcher would call this a death and stop it again.
                DshSessionOwner.pageHarnessRestarting = true
                DshWebServer.stopNow("the MCP rows changed while the page was away")
                DshWebRetained.dropPage()
                instance = null
                restartRequested++
            }
            page?.onResume()
            // A page parked on about:blank to free the session is brought back to the conversation.
            if (DshWebRetained.isDetached()) DshWebRetained.reloadPageSession()
            // A WebView recreated under an open keyboard keeps a dead input connection: the IME
            // opens but every keystroke goes nowhere (inputType=NULL in the IME log). Re-attach it.
            page?.requestFocus()
            if (page != null) {
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                    ?.restartInput(page)
            }
            // The chat answered while this page was out of sight, so the page's in-memory copy is one turn
            // behind. Reloading it here is the refresh the user used to do by hand; it happens once, on the
            // way back in, after the page has resumed so the reload actually runs.
            val stale = DshSessionOwner.takePageStale()
            if (stale != null) {
                Log.i(TAG, "the chat wrote to this conversation while the page was away; reloading it once")
                DshWebRetained.reloadPageSession()
                // A reload is cheap but, measured on device, it usually does not re-read the session:
                // verify it in a moment and offer the explicit refresh (a harness boot) when it did not.
                if (stale.isBlank()) showRefresh = true else staleText = stale
            }
            // A page that stayed loaded (a revisit, not a restore) still opens whatever conversation it
            // remembered, so entering the screen has to point it at the chat's session too.
            DshWebRetained.openChatSession(DshSessionOwner.activeSessionId(), reloadSeeded = true)
        } else {
            // No pauseTimers(): it stops every JS timer in the page, including the harness client's
            // own liveness/stream timers. A paused page came back looking dead and needed a reload.
            page?.onPause()
            // A WebView keeps input focus after it is hidden: the keyboard stays bound to it, so every keystroke goes to
            // the harness page instead of the chat's field and the composer looks like it only accepts voice notes.
            page?.clearFocus()
        }
        onDispose {
            startFailed = false
            if (!isVisible) page?.onPause()
        }
    }

    // A harness that boots but never announces its URL (a hang under proot is
    // real: the install verification did exactly that) must fail visibly
    // instead of spinning forever. A process that dies early (a bad
    // cordis.patch.yml aborts the boot) fails immediately.
    LaunchedEffect(instance) {
        val running = instance ?: return@LaunchedEffect
        var waited = 0L
        while (waited < WEB_READY_TIMEOUT_MS) {
            if (running.url.value != null) return@LaunchedEffect
            if (!running.isAlive) {
                DshWebServer.stopNow("the harness died before announcing its URL")
                instance = null
                startFailed = true
                return@LaunchedEffect
            }
            delay(500)
            waited += 500
        }
        if (instance === running) {
            DshWebServer.stopNow("the harness missed its ready timeout")
            instance = null
            startFailed = true
        }
    }

    // A harness that was serving and then vanished was killed from outside the app:
    // Motorola's battery care suspends this package and the system then stops it,
    // which takes the guest Node process with it. Booting it again is the honest
    // answer (the page is still on screen and the user expects a chat), and it costs
    // one restart attempt — a harness that keeps dying still ends up on the message.
    LaunchedEffect(instance) {
        val running = instance ?: return@LaunchedEffect
        while (running.isAlive) delay(1_000)
        if (instance !== running) return@LaunchedEffect
        // A planned restart stops this process on purpose. Treating that as a death cost a second
        // stop in the same second, which invalidated the fresh boot through the epoch and left the
        // page with nothing to reuse - a full boot in front of the user on the way back.
        if (DshSessionOwner.pageHarnessRestarting) {
            Log.i(TAG, "the harness stopped for a planned restart; not counting it as a death")
            // Cleared here: the restart itself is driven by restartRequested, so a flag left set would
            // swallow the next real death.
            DshSessionOwner.pageHarnessRestarting = false
            instance = null
            return@LaunchedEffect
        }
        DshWebServer.stopNow("the harness did not survive while the page was hidden")
        instance = null
        if (!isVisible) {
            // The user is in the chat: restarting now would load the page, which reopens its last
            // conversation and steals the session right back mid-turn. Restart on the way back in.
            Log.i(TAG, "the harness stopped while the page was hidden; restarting when it is shown")
            restartRequested++
            return@LaunchedEffect
        }
        if (running.url.value != null && !autoRestartUsed) {
            // A stop from Android Development is deliberate: do not undo it seconds later.
            if (com.example.gemini.data.local.ContainerHold.recentlyStopped()) {
                Log.i(TAG, "the harness is gone and the container was just stopped on purpose; leaving it down")
                startFailed = true
                return@LaunchedEffect
            }
            Log.w(TAG, "the harness was running and is gone; restarting it once")
            autoRestartUsed = true
            restartRequested++
        } else {
            startFailed = true
        }
    }

    val idleUrlFlow = remember { MutableStateFlow<String?>(null) }
    val url by (instance?.url ?: idleUrlFlow).collectAsState()

    // A new advertised URL is authoritative: it carries the current token, so the
    // 401-reload budget starts over.
    LaunchedEffect(url) {
        authReloads = 0
    }

    // Prove the reload: the page may still serve its in-memory copy, so look for the chat's last
    // message and offer the explicit refresh (a harness boot) when it is missing.
    LaunchedEffect(staleText) {
        val text = staleText ?: return@LaunchedEffect
        delay(2_500)
        val page = DshWebRetained.page()
        val needle = org.json.JSONObject.quote(text)
        if (page == null) {
            showRefresh = true
            staleText = null
            return@LaunchedEffect
        }
        page.evaluateJavascript(
            "(function(){try{return (document.body && document.body.innerText || '').indexOf($needle) >= 0}catch(e){return true}})()"
        ) { result ->
            val present = result?.contains("true") == true
            Log.i(TAG, "stale check: the chat's last turn is rendered=$present")
            if (!present) {
                // The page kept its in-memory copy and a reload did not make it re-read the session, so
                // the only thing that brings the turn is a harness boot. Doing it here is the refresh the
                // user used to tap by hand; it happens once per visit, so a page that still refuses the
                // session cannot reboot in a loop (the second attempt keeps the chip).
                if (!autoRestartUsed) {
                    autoRestartUsed = true
                    Log.i(TAG, "stale check: the turn is missing after a reload; booting the harness once")
                    DshWebServer.stopNow("the chat's turn was not in the page after a reload")
                    DshWebRetained.instance = null
                    DshWebRetained.dropPage()
                    instance = null
                    startFailed = false
                    restartRequested++
                } else {
                    Log.w(TAG, "stale check: still missing after a harness boot; offering the manual refresh")
                    showRefresh = true
                }
            }
        }
        staleText = null
    }

    // One lever for the top-bar action and the freshness chip.
    val restartHarness: () -> Unit = {
        autoRestartUsed = false
        // A reason is required by the server: it is what the log says when a later boot finds the
        // previous one gone without an idle exit.
        DshWebServer.stopNow("the page toolbar or the freshness chip asked for a restart")
        DshWebRetained.instance = null
        DshWebRetained.dropPage()
        instance = null
        startFailed = false
        restartRequested++
    }

    // The page catching up used to cost a tap. It now reboots itself: the chip below is the fallback for a
    // page that still refuses the session after two attempts, or for a moment when rebooting would throw
    // away something the user typed.
    LaunchedEffect(showRefresh, isVisible) {
        if (!showRefresh || !isVisible) return@LaunchedEffect
        if (autoRefreshes >= MAX_AUTO_REFRESHES) {
            Log.w(TAG, "still stale after $autoRefreshes automatic refreshes; keeping the chip")
            return@LaunchedEffect
        }
        if (pageHasTypedInput()) {
            Log.i(TAG, "the page has an unsent message in a field; offering the chip instead of rebooting")
            return@LaunchedEffect
        }
        val since = System.currentTimeMillis() - lastAutoRefreshAt
        if (lastAutoRefreshAt > 0L && since < AUTO_REFRESH_COOLDOWN_MS) delay(AUTO_REFRESH_COOLDOWN_MS - since)
        autoRefreshes++
        lastAutoRefreshAt = System.currentTimeMillis()
        showRefresh = false
        Log.i(TAG, "the page is a turn behind; refreshing it automatically (attempt $autoRefreshes)")
        restartHarness()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // The harness reads this at boot, so the toggle takes effect on the next start: the top
        // bar's restart action is right there, and this bar never claims otherwise.
        val dshPrefs = remember(context) { DshPreferences(context) }
        val fullAccess = dshPrefs.fullAccess.collectAsState().value
        val toggleFullAccess = {
            val enabled = !fullAccess
            dshPrefs.setFullAccess(enabled)
            Toast.makeText(
                context,
                context.getString(
                    if (enabled) R.string.dsh_full_access_on else R.string.dsh_full_access_off
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
        // Slim top bar: the only chrome on this screen.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.background,
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dsh_web_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                )
                IconButton(onClick = {
                    showManage = true
                }) {
                    Icon(
                        imageVector = Icons.Default.List,
                        contentDescription = stringResource(R.string.dshweb_manage_sessions),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = toggleFullAccess) {
                    // Filled means the wider sandbox is on; outlined means the workspace bounds it.
                    Icon(
                        imageVector = if (fullAccess) Icons.Filled.Lock else Icons.Outlined.LockOpen,
                        contentDescription = stringResource(
                            if (fullAccess) R.string.dsh_full_access_disable else R.string.dsh_full_access_enable
                        ),
                        tint = if (fullAccess) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = onMinimize) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.dsh_web_minimize),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = restartHarness) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.dsh_web_restart),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.dsh_web_close),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // The chat answered while the page was showing this conversation and the reload did not bring
        // it. A harness boot is the only thing that re-reads a session, so offer it as one explicit tap
        // instead of paying it silently in the background after every turn.
        if (showRefresh) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.dsh_stale_turn),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        showRefresh = false
                        autoRefreshes = 0
                        restartHarness()
                    }) { Text(stringResource(R.string.dsh_stale_turn_refresh)) }
                }
            }
        }

        val currentUrl = url
        when {
            currentUrl != null -> {
                // Recreate the WebView when the advertised URL changes, and also when
                // a load landed on the harness 401 page: that reload has to re-read the
                // freshest URL (its launch token), which only a fresh page load does.
                key(currentUrl, authReloads, rendererReloads) {
                    AndroidView(
                        factory = { ctx ->
                            DshWebRetained.attach(
                                // Activity context, not applicationContext: a WebView built with the app
                                // context cannot show native popups, and the harness' provider picker is a
                                // <select> that only focused when tapped. The page is still retained across
                                // screens; attach() drops it if Android recreates the Activity.
                                context = ctx,
                                url = currentUrl,
                                key = "$currentUrl#$authReloads#$rendererReloads",
                                onAuthPage = {
                                    val live = DshWebServer.instance()
                                    if (live != null && live !== instance) {
                                        // The harness was replaced under this page. Its launch token is the only
                                        // thing that authorises the tab, so adopt the live one instead of reloading
                                        // the dead URL until the budget runs out.
                                        Log.w(TAG, "the page is unauthorised; adopting the harness that replaced it")
                                        instance = live
                                        DshWebRetained.instance = live
                                        authReloads = 0
                                    } else if (authReloads < MAX_AUTH_RELOADS) {
                                        Log.w(TAG, "the page is the harness 401 page; reloading with the current token")
                                        authReloads++
                                    } else {
                                        Log.w(TAG, "still unauthorised after $MAX_AUTH_RELOADS reloads")
                                    }
                                },
                                onRendererGone = {
                                    Log.w(TAG, "the page's renderer died; rebuilding the view")
                                    // The dead view was destroyed: drop it, or every later attach hands the
                                    // destroyed WebView back and the page stays white until the app restarts.
                                    DshWebRetained.dropPage()
                                    rendererReloads++
                                }
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            startFailed -> {
                // Checked once per failure rather than per frame: it hits the filesystem.
                val payloadMissing = remember(startFailed, restartRequested) {
                    !DshWebServer.available(context)
                }
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(
                                // A missing payload is a different story from a harness that died: it needs an
                                // install, not a restart, and the install is already running.
                                if (payloadMissing) R.string.dsh_web_missing_message else R.string.dsh_web_stopped_message
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        // A dead harness is otherwise only revivable from the top bar, which is easy to miss.
                        OutlinedButton(
                            onClick = {
                                autoRestartUsed = false
                                restartRequested++
                            }
                        ) { Text(stringResource(R.string.dsh_web_retry)) }
                    }
                }
            }
            else -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.dsh_web_starting),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showManage) {
        LaunchedEffect(Unit) {
            manageSessions = withContext(Dispatchers.IO) {
                runCatching { DshDiskSessions.list(context) }.getOrDefault(emptyList())
            }
        }
        AlertDialog(
            onDismissRequest = { showManage = false },
            title = { Text(stringResource(R.string.dshweb_manage_title)) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(manageSessions, key = { it.id }) { session ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = session.title ?: session.id.take(12),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                renaming = session
                                renameText = (session.title ?: "").ifBlank { session.id.take(12) }
                            }) { Text(stringResource(R.string.dshweb_rename)) }
                            TextButton(onClick = {
                                runCatching { DshMaintenance.deleteSession(context, session.id) }
                                manageSessions = manageSessions.filter { it.id != session.id }
                                DshWebRetained.releasePageSession()
                            }) { Text(stringResource(R.string.dshweb_delete)) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showManage = false }) { Text(stringResource(R.string.dshweb_close)) } },
        )
    }
    if (renaming != null) {
        val target = renaming ?: return
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.dshweb_rename_title)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.dshweb_title_label)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameText.isNotBlank()) {
                        runCatching { DshMaintenance.renameSession(context, target.id, renameText.trim().take(48)) }
                        manageSessions = manageSessions.map {
                            if (it.id == target.id) it.copy(title = renameText.trim().take(48)) else it
                        }
                        DshWebRetained.releasePageSession()
                    }
                    renaming = null
                }) { Text(stringResource(R.string.dshweb_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.dshweb_cancel)) } },
        )
    }
}

/**
 * Builds the WebView that hosts the DSH web GUI and loads [url] (which already
 * carries the launch token). JavaScript, DOM storage and cookies are required by
 * the harness GUI and by its sign-in flow; the wide viewport lets its layout use
 * the full screen width.
 *
 * `setSupportMultipleWindows(false)` is the part that makes "Sign in with
 * GitHub" work: the free-pi card opens the OAuth page with `window.open`, and a
 * WebView that does not support popups shows a blank page instead. With this
 * off, the target window is loaded in this same view, cookies included.
 */
@SuppressLint("SetJavaScriptEnabled")
private fun buildDshWebView(
    context: Context,
    url: String,
    onAuthPage: () -> Unit,
    onRendererGone: () -> Unit = {}
): WebView {
    val web = WebView(context)
    web.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )
    web.setBackgroundColor(android.graphics.Color.WHITE)
    web.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        useWideViewPort = true
        setSupportMultipleWindows(true)
        // Keep the raster warm while the page is translated out of sight; otherwise every return
        // repaints from scratch and can flash or stall.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            runCatching { setOffscreenPreRaster(true) }
        }
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    }
    // The page is a live app, not an article: keep its renderer important while the app is in front,
    // so the system does not deprioritise it and hand back a frozen page.
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        runCatching { web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false) }
    }
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(web, true)
    }
    web.webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            Log.d(TAG, "web console: ${message.message()} (${message.sourceId()}:${message.lineNumber()})")
            return true
        }

        /**
         * The FreePi card finishes sign-in in a popup ("finish in the browser tab
         * that opens"). Two wrong answers here were tried on device: a WebView
         * without this hook drops the window (blank page), and loading the popup's
         * URL into this view navigates the harness GUI away mid-flow, so the code
         * it shows disappears.
         *
         * The popup therefore goes to the phone's browser: GitHub's sign-in works
         * there (device code, existing session, 2FA — a WebView cannot offer the
         * passkey/password steps), while the harness keeps its own page and picks
         * the token up from its server.
         */
        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message
        ): Boolean {
            if (!isUserGesture) return false
            val popup = WebView(context)
            popup.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    popupView: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val target = request.url.toString()
                    Log.d(TAG, "popup handoff to the browser: $target")
                    val opened = runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.isSuccess
                    if (!opened) {
                        Log.w(TAG, "no browser for the sign-in popup; loading it here")
                        web.loadUrl(target)
                    }
                    popupView.destroy()
                    return true
                }
            }
            (resultMsg.obj as? WebView.WebViewTransport)?.webView = popup
            resultMsg.sendToTarget()
            return true
        }
    }
    val injector = DshUiInjector(context)
    // The page's send path calls back into the app (DshPageBridge): the chat hands over its warm process first,
    // so a send typed in the page never races the kept-warm chat harness for the session claim.
    web.addJavascriptInterface(com.example.gemini.data.agent.dsh.DshPageBridge(context), "AndroidDSH")
    web.webViewClient = object : WebViewClient() {
        // Keep every navigation inside this WebView so the launch token never
        // leaves the app for an external browser.
        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            Log.d(TAG, "navigation: ${request.url}")
            return false
        }

        override fun onPageStarted(view: WebView, pageUrl: String?, favicon: android.graphics.Bitmap?) {
            Log.i(TAG, "page started: ${pageUrl?.substringBefore('?')}")
            // The polyfill has to be in place before the harness scripts run.
            injector.injectEarlyPolyfill(view)
        }

        override fun onPageFinished(view: WebView, pageUrl: String?) {
            Log.i(TAG, "page finished: ${pageUrl?.substringBefore('?')}")
            injector.inject(view)
            // The GUI decides which conversation to open from its own storage, which after per-chat
            // workspaces is often another chat's: point it at the chat's session before it mounts.
            if (pageUrl != null && pageUrl != "about:blank") {
                DshWebRetained.openChatSession(DshSessionOwner.activeSessionId())
                // The GUI can replace the seeded conversation with one of its own while it boots, so check
                // again once it has mounted instead of trusting the pre-mount write.
                view.postDelayed({
                    if (DshWebRetained.page() === view) {
                        DshWebRetained.verifyChatSession(DshSessionOwner.activeSessionId())
                    }
                }, 4_000)
            }
            // A stale launch token is not an error: the harness answers 200 with a
            // small "authentication required" page. Read it and let the caller
            // reload against the freshest advertised URL instead of leaving the
            // user on a dead page.
            view.evaluateJavascript(AUTH_PAGE_PROBE) { text ->
                if (text != null && text.lowercase().contains("authentication required")) {
                    onAuthPage()
                }
            }
        }

        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: android.webkit.WebResourceResponse,
        ) {
            // The harness authorises the tab with a 303 that sets an authority-scoped cookie; when that
            // cookie is not applied, / answers 401 and the WebView shows an error page instead of the GUI.
            // Reloading against the freshest advertised URL (which re-issues the token) recovers it.
            if (!request.isForMainFrame) return
            val code = errorResponse.statusCode
            Log.w(TAG, "page http $code on ${request.url}")
            // 431: the request carried too many headers, which is the pile of old auth cookies above.
            if (code == 401 || code == 403 || code == 431) onAuthPage()
        }

        override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
            // Returning true takes ownership: the dead view must not be used again. Rebuild it, or the
            // user is left with a blank page that never recovers.
            Log.w(TAG, "renderer process gone (crashed=${detail.didCrash()})")
            runCatching { view.destroy() }
            onRendererGone()
            return true
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            Log.w(TAG, "page error ${error.errorCode} on ${request.url}: ${error.description}")
        }
    }
    web.loadUrl(url)
    return web
}

/** The Activity behind a (possibly themed) composition context, when there is one. */
private tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
