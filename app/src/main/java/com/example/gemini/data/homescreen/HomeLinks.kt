package com.example.gemini.data.homescreen

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import com.example.gemini.MainActivity
import com.example.gemini.domain.model.AgentKind
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Ported from upstream ai.antigem.data.homescreen.HomeLinks.
 *
 * Everything the home screen can open in the app (a chat, a new chat, a page, a web page, a script, a finished run,
 * the voice call, Jarvis, the floating chat, the mini apps or settings) as one link: `antigem://chat/claude/<id>`,
 * `antigem://page/terminal`, … Shortcuts, the app icon's long-press menu and widgets open MainActivity with such
 * a link; it hands the link to the right screen.
 *
 * Fork adaptations (vs upstream):
 * - No AppIntentKey / HomeLaunchActivity / HomeWidgets in fork: intentFor() targets MainActivity directly and signs
 *   only its own explicit intents (same HMAC scheme as upstream AppIntentKey, kept local). isTrusted() verifies that
 *   signature; isAllowed() lets unsigned outsiders open only http(s) web links. isOldLink() is false; resignAll()
 *   refreshes pinned/dynamic shortcuts and re-signs them. antigem:// stays unregistered (no exported deep link).
 *   WIRING: MainActivity must handle ACTION_SHOW/ACTION_OPEN + data URI and register AttentionActionReceiver.
 * - Page labels are plain English (fork has no homescreen i18n table).
 * - URI scheme/authority/path shapes are byte-identical to upstream so Teams' 5 intent() call sites
 *   (TeamChat / OpenPage(CHAT) / TeamNeeds) work unchanged.
 */
object HomeLinks {
    /** MainActivity: show the link (forwarded with its data URI). */
    const val ACTION_OPEN = "ai.antigem.action.HOME_OPEN"
    /** MainActivity: show the link (kept name-compatible with upstream). */
    const val ACTION_SHOW = "ai.antigem.action.HOME_SHOW"
    /** The shared key links carried before they were signed one by one: only recognized, to ask for the link again. */
    const val EXTRA_KEY = "ai.antigem.extra.HOME_KEY"
    /** HMAC of the link URI, added only by our own explicit intents (removed once MainActivity handled the link). */
    const val EXTRA_SIG = "ai.antigem.extra.SIG"
    private const val SCHEME = "antigem"
    private const val KEY_PREFS = "home_links"
    private const val KEY_SECRET = "key"

    @Volatile
    private var cachedKey: String? = null

    @Synchronized
    private fun signingKey(context: Context): String {
        cachedKey?.let { return it }
        val p = context.applicationContext.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)
        val key = p.getString(KEY_SECRET, null) ?: ByteArray(16).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
            .also { p.edit().putString(KEY_SECRET, it).commit() }
        cachedKey = key
        return key
    }

    private fun signature(context: Context, purpose: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(signingKey(context).toByteArray(), "HmacSHA256"))
        return mac.doFinal(purpose.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun isHttpUrl(url: String): Boolean {
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        return scheme == "http" || scheme == "https"
    }

    /** The app's pages a link can open. */
    enum class Page(val viewMode: String, val labelText: String) {
        CHAT("CHAT", "Chat"),
        TERMINAL("TERMINAL", "Terminal"),
        BROWSER("BROWSER", "Browser"),
        IDE("IDE", "Code editor"),
        FILES("FILES", "Files"),
        NOTES("NOTES", "Notes"),
        RUN("RUN", "Run");
        val label: String get() = labelText
    }

    sealed interface Target {
        /** This exact chat. */
        data class Chat(val agent: AgentKind, val id: String) : Target
        /** The chat in the floating window (the app opens it instead when it is not running). */
        data class Reply(val agent: AgentKind, val id: String) : Target
        /** A new chat with [agent] (null: the new-chat default). */
        data class NewChat(val agent: AgentKind?) : Target
        data class OpenPage(val page: Page) : Target
        /** A web page in the app's browser. */
        data class Web(val url: String) : Target
        /**
         * A script of ~/.shortcuts: in a new terminal tab, or in the background (a Run with a notification at the end).
         * [chroot]: [path] is inside the Ubuntu chroot (links made before the chroot had scripts have no "rt").
         */
        data class Script(val path: String, val background: Boolean, val chroot: Boolean = false) : Target
        /** One run on the Run page (the finished-script notification). */
        data class RunEntry(val id: String) : Target
        /** A Teams chat (group, team chat, side chat). */
        data class TeamChat(val id: String) : Target
        /** Teams' Needs-you list. */
        data object TeamNeeds : Target
        data object TerminalWindow : Target
        data object VoiceCall : Target
        data object Jarvis : Target
        data object FloatingChat : Target
        data object MiniApps : Target
        /** Settings; [section] a settings section name (null: the main page). */
        data class Settings(val section: String? = null) : Target
    }

    fun uri(target: Target): Uri {
        val b = Uri.Builder().scheme(SCHEME)
        when (target) {
            is Target.Chat -> b.authority("chat").appendPath(target.agent.name.lowercase()).appendPath(target.id)
            is Target.Reply -> b.authority("reply").appendPath(target.agent.name.lowercase()).appendPath(target.id)
            is Target.NewChat -> b.authority("new").appendPath(target.agent?.name?.lowercase() ?: "default")
            is Target.OpenPage -> b.authority("page").appendPath(target.page.name.lowercase())
            is Target.Web -> b.authority("web").appendQueryParameter("u", target.url)
            is Target.Script -> b.authority("script").appendQueryParameter("p", target.path)
                .appendQueryParameter("bg", if (target.background) "1" else "0")
                .apply { if (target.chroot) appendQueryParameter("rt", "chroot") }
            is Target.RunEntry -> b.authority("run").appendPath(target.id)
            is Target.TeamChat -> b.authority("team").appendPath(target.id)
            Target.TeamNeeds -> b.authority("team-needs")
            Target.TerminalWindow -> b.authority("terminal-window")
            Target.VoiceCall -> b.authority("voice")
            Target.Jarvis -> b.authority("jarvis")
            Target.FloatingChat -> b.authority("float")
            Target.MiniApps -> b.authority("miniapps")
            is Target.Settings -> {
                b.authority("settings")
                target.section?.let { b.appendPath(it.lowercase()) }
            }
        }
        return b.build()
    }

    fun parse(uri: Uri?): Target? {
        if (uri == null || uri.scheme != SCHEME) return null
        val seg = uri.pathSegments
        fun agent(s: String?): AgentKind? = AgentKind.entries.firstOrNull { it.name.equals(s, true) }
        return runCatching {
            when (uri.authority) {
                "chat" -> Target.Chat(agent(seg.getOrNull(0)) ?: return null, seg.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null)
                "reply" -> Target.Reply(agent(seg.getOrNull(0)) ?: return null, seg.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null)
                "new" -> Target.NewChat(agent(seg.getOrNull(0)))
                "page" -> Target.OpenPage(Page.entries.firstOrNull { it.name.equals(seg.getOrNull(0), true) } ?: return null)
                "web" -> Target.Web(uri.getQueryParameter("u")?.takeIf { it.isNotBlank() } ?: return null)
                "script" -> Target.Script(
                    uri.getQueryParameter("p")?.takeIf { it.isNotBlank() } ?: return null,
                    uri.getQueryParameter("bg") == "1",
                    uri.getQueryParameter("rt") == "chroot"
                )
                "run" -> Target.RunEntry(seg.getOrNull(0) ?: return null)
                "team" -> Target.TeamChat(seg.getOrNull(0) ?: return null)
                "team-needs" -> Target.TeamNeeds
                "terminal-window" -> Target.TerminalWindow
                "voice" -> Target.VoiceCall
                "jarvis" -> Target.Jarvis
                "float" -> Target.FloatingChat
                "miniapps" -> Target.MiniApps
                "settings" -> Target.Settings(seg.getOrNull(0)?.uppercase())
                else -> null
            }
        }.getOrNull()
    }

    /**
     * The intent a shortcut or widget starts for [target]. Each link has its own data, so the widgets' list items and
     * the pending intents of different links never replace each other.
     */
    fun intent(context: Context, target: Target): Intent = intentFor(context, uri(target))

    /**
     * The launch intent of the link [uri]: explicit, straight to MainActivity, and signed with our own key so
     * script/voice/jarvis links can only be sent by this app (no AppIntentKey/HomeLaunchActivity classes in fork).
     */
    fun intentFor(context: Context, uri: Uri): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN)
            .setData(uri)
            .putExtra(EXTRA_SIG, signature(context, uri.toString()))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** True only for an intent created by [intentFor] (constant-time HMAC check on its exact URI). */
    fun isTrusted(context: Context, intent: Intent?): Boolean {
        val data = intent?.data ?: return false
        val given = intent.getStringExtra(EXTRA_SIG) ?: return false
        return MessageDigest.isEqual(given.toByteArray(), signature(context, data.toString()).toByteArray())
    }

    /**
     * Trust gate for links arriving at MainActivity. Our own signed explicit intents may open any target;
     * from outside only http(s) web links are honoured. Script, voice, jarvis, miniapps and unsigned deep links
     * are rejected here (antigem:// has no exported intent-filter, so outsiders can only send explicit intents).
     */
    fun isAllowed(context: Context, intent: Intent?, target: Target): Boolean {
        // even our own links never put intent:, javascript: or file: into the cookie-bearing browser
        if (target is Target.Web && !isHttpUrl(target.url)) return false
        if (isTrusted(context, intent)) return true
        return target is Target.Web
    }

    /** Fork: links were never signed here, so no old-key links exist. */
    fun isOldLink(context: Context, intent: Intent?): Boolean {
        val given = intent?.getStringExtra(EXTRA_KEY) ?: return false
        return MessageDigest.isEqual(given.toByteArray(), ByteArray(0))
    }

    private const val SIGNED_FLAG = "links_signed_v1"

    /** Once after the update that signs links one by one: [resignAll]. */
    fun resignOnce(context: Context) {
        val p = context.applicationContext.getSharedPreferences("home_links", Context.MODE_PRIVATE)
        if (p.getBoolean(SIGNED_FLAG, false)) return
        resignAll(context)
        p.edit().putBoolean(SIGNED_FLAG, true).apply()
    }

    /**
     * Re-points every shortcut that opens a link: the pinned ones and the app icon's menu.
     * Fork: no HomeWidgets to refresh (absent); widgets follow with the Teams UI port.
     */
    fun resignAll(context: Context) {
        runCatching {
            val all = ShortcutManagerCompat.getShortcuts(
                context, ShortcutManagerCompat.FLAG_MATCH_PINNED or ShortcutManagerCompat.FLAG_MATCH_DYNAMIC
            )
            val updated = all.filter { it.isEnabled }.mapNotNull { s ->
                val old = s.intent
                val data = old.data ?: return@mapNotNull null
                if (old.component?.className != MainActivity::class.java.name) return@mapNotNull null
                ShortcutInfoCompat.Builder(s).setIntent(intentFor(context, data)).build()
            }.distinctBy { it.id }
            if (updated.isNotEmpty()) ShortcutManagerCompat.updateShortcuts(context, updated)
        }.onFailure { Log.w("HomeLinks", "re-signing shortcuts: ${it.message}") }
    }

    /** Settings: a new key, and every shortcut and widget signed with it. Fork: rotates nothing yet (no AppIntentKey). */
    fun resetKey(context: Context) {
        resignAll(context)
    }
}
