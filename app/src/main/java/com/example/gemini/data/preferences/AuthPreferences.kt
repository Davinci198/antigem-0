package com.example.gemini.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "auth_prefs")

class AuthPreferences(private val context: Context) {

    companion object {
        /**
         * The switcher's out-of-the-box items: every screen the app has, in the order upstream
         * uses. Notes and Private Space are always reachable (see [withNotesSwitcherItem]).
         */
        const val DEFAULT_FLOATING_SWITCHER_ITEMS = "chat,ide,terminal,browser,notes,files,private"

        // Google sign-in belongs to the agy CLI running in the container. The app never
        // holds a Google token, so these keys exist only to delete what older builds left
        // behind (see purgeLegacyOAuthState).
        private val LEGACY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        private val LEGACY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        private val LEGACY_EXPIRES_AT = androidx.datastore.preferences.core.longPreferencesKey("expires_at")
        private val LEGACY_PROJECT_ID = stringPreferencesKey("project_id")
        private val LEGACY_SUBSCRIPTION_TIER = stringPreferencesKey("subscription_tier")
        private val LEGACY_USER_EMAIL = stringPreferencesKey("user_email")
        private val LEGACY_OAUTH_PURGED = androidx.datastore.preferences.core.booleanPreferencesKey("legacy_oauth_purged")
        val TERMUX_SSH_HOST = stringPreferencesKey("termux_ssh_host")
        val TERMUX_SSH_PORT = stringPreferencesKey("termux_ssh_port")
        val TERMUX_SSH_USER = stringPreferencesKey("termux_ssh_user")
        val TERMUX_SSH_PASS = stringPreferencesKey("termux_ssh_pass")
        val IS_TERMINAL_TOOL_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_terminal_tool_enabled")
        val AUTO_EXECUTE_TERMINAL = androidx.datastore.preferences.core.booleanPreferencesKey("auto_execute_terminal")
        val IS_WEB_SEARCH_TOOL_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_web_search_tool_enabled")
        val IS_WEB_READER_TOOL_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_web_reader_tool_enabled")
        val IS_CHOICES_TOOL_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_choices_tool_enabled")
        val IS_FILE_TOOL_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_file_tool_enabled")
        val IS_AUTOMATION_TOOL_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_automation_tool_enabled")
        val IS_MATH_TOOL_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_math_tool_enabled")
        val IS_INTERACTIVE_UI_TOOL_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_interactive_ui_tool_enabled")
        val CONTEXT_WINDOW_LIMIT = androidx.datastore.preferences.core.intPreferencesKey("context_window_limit")
        val SUMMARY_MODEL_ID = stringPreferencesKey("summary_model_id")
        val ENABLED_MODELS = androidx.datastore.preferences.core.stringSetPreferencesKey("enabled_models")
        val IS_DEV_MODE_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_dev_mode_enabled")
        val CHAT_FONT_SCALE = androidx.datastore.preferences.core.floatPreferencesKey("chat_font_scale")
        val WORKING_ANIMATION_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("working_animation_enabled")
        val CHAT_DIVIDERS_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("chat_dividers_enabled")
        val IS_LOCAL_TOOLS_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_local_tools_enabled")
        val IS_LOCAL_TOOLS_INSTALLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_local_tools_installed")
        val LOCAL_TOOLS_INSTALL_DATE = androidx.datastore.preferences.core.longPreferencesKey("local_tools_install_date")
        val LOCAL_TOOLS_VERSION = stringPreferencesKey("local_tools_version")
        val AGY_BRIDGE_HTTP_URL = stringPreferencesKey("agy_bridge_http_url")
        val AGY_HUB_URL = stringPreferencesKey("agy_hub_url")
        val USE_SSH_TERMINAL = androidx.datastore.preferences.core.booleanPreferencesKey("use_ssh_terminal")
        val PREFERRED_MODEL_ID = stringPreferencesKey("preferred_model_id")
        val PREFERRED_MODEL_KEY = stringPreferencesKey("preferred_model_key")
        val PREFERRED_MODEL_NAME = stringPreferencesKey("preferred_model_name")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode") // "SYSTEM", "DARK", "LIGHT"
        val TERMINAL_FONT_SIZE = androidx.datastore.preferences.core.intPreferencesKey("terminal_font_size")
        val TERMINAL_CURSOR_STYLE = stringPreferencesKey("terminal_cursor_style")
        val TERMINAL_BUFFER_SIZE = androidx.datastore.preferences.core.intPreferencesKey("terminal_buffer_size")
        val TERMINAL_THEME = stringPreferencesKey("terminal_theme")
        val COMMAND_AUTO_EXECUTION_POLICY = stringPreferencesKey("command_auto_execution_policy")
        val COMMAND_SANDBOX_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("command_sandbox_enabled")
        val REQUIRE_APPROVAL_FOR_FILE_EDITS = androidx.datastore.preferences.core.booleanPreferencesKey("require_approval_for_file_edits")
        val DEFAULT_APPROVAL_SCOPE = stringPreferencesKey("default_approval_scope")
        val GROUP_CHATS_BY_WORKSPACE = androidx.datastore.preferences.core.booleanPreferencesKey("group_chats_by_workspace")
        val IS_FLOATING_BUBBLE_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_floating_bubble_enabled")
        val AUTO_SHOW_FLOATING_BUBBLE_ON_MINIMIZE = androidx.datastore.preferences.core.booleanPreferencesKey("auto_show_floating_bubble_on_minimize")
        val IS_FLOATING_SWITCHER_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_floating_switcher_enabled")
        val FLOATING_SWITCHER_ORIENTATION = stringPreferencesKey("floating_switcher_orientation")
        val FLOATING_SWITCHER_ITEMS = stringPreferencesKey("floating_switcher_items")
        val FLOATING_SWITCHER_HANDLE_ICON = stringPreferencesKey("floating_switcher_handle_icon")
        val FLOATING_SWITCHER_SCALE = androidx.datastore.preferences.core.floatPreferencesKey("floating_switcher_scale")
        val FLOATING_SWITCHER_AUTO_COLLAPSE_SEC = androidx.datastore.preferences.core.intPreferencesKey("floating_switcher_auto_collapse_sec")
        val FLOATING_SWITCHER_POS_X = androidx.datastore.preferences.core.floatPreferencesKey("floating_switcher_pos_x")
        val FLOATING_SWITCHER_POS_Y = androidx.datastore.preferences.core.floatPreferencesKey("floating_switcher_pos_y")
        val FLOATING_SWITCHER_OVERVIEW_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("floating_switcher_overview_enabled")
        val FLOATING_SWITCHER_KEEP_ABOVE_INPUT = androidx.datastore.preferences.core.booleanPreferencesKey("floating_switcher_keep_above_input")
        val FLOATING_SWITCHER_LOCKED = androidx.datastore.preferences.core.booleanPreferencesKey("floating_switcher_locked")
        val PAGE_OVERVIEW_MODE = stringPreferencesKey("page_overview_mode")
        val PAGE_OVERVIEW_LAYOUT = stringPreferencesKey("page_overview_layout")
        val PAGE_OVERVIEW_KEEP_SCROLL = androidx.datastore.preferences.core.booleanPreferencesKey("page_overview_keep_scroll")
        val PAGE_OVERVIEW_TWO_FINGER_TAP = androidx.datastore.preferences.core.booleanPreferencesKey("page_overview_two_finger_tap")
        val OVERVIEW_PILL_SCALE = androidx.datastore.preferences.core.floatPreferencesKey("overview_pill_scale")
        val OVERVIEW_PILL_POS_X = androidx.datastore.preferences.core.floatPreferencesKey("overview_pill_pos_x")
        val OVERVIEW_PILL_POS_Y = androidx.datastore.preferences.core.floatPreferencesKey("overview_pill_pos_y")
        val IS_FLOATING_DIAGNOSTICS_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_floating_diagnostics_enabled")
        val IS_NETWORK_INSPECTOR_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_network_inspector_enabled")
        val IS_FLOATING_NETWORK_INSPECTOR_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_floating_network_inspector_enabled")
        val SECURITY_TOKEN = stringPreferencesKey("security_token")
        val AGY_BRIDGE_BINARY_PATH = stringPreferencesKey("agy_bridge_binary_path")
        val AGY_BINARY_PATH = stringPreferencesKey("agy_binary_path")
        val CLAUDE_BINARY_PATH = stringPreferencesKey("claude_binary_path")
        val HERMES_BINARY_PATH = stringPreferencesKey("hermes_binary_path")
        val HAS_SEEN_TERMINAL_LAUNCHER_ONBOARDING = androidx.datastore.preferences.core.booleanPreferencesKey("has_seen_terminal_launcher_onboarding")
        val TERMINAL_LAUNCHER_STYLE = stringPreferencesKey("terminal_launcher_style") // "ANTITERM" or "TERMUX"
        val IS_TERMINAL_LAUNCHER_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_terminal_launcher_enabled")

        // Pets (floating mascot)
        val IS_GEMMY_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("is_gemmy_enabled")
        val HAS_SEEN_GEMMY_INTRO = androidx.datastore.preferences.core.booleanPreferencesKey("has_seen_gemmy_intro")
        val PET_SETTINGS_JSON = stringPreferencesKey("pet_settings_json")

        const val DEFAULT_BRIDGE_BINARY_PATH = "~/../usr/bin/agy_ide_bridge"
        const val DEFAULT_UBUNTU_BRIDGE_BINARY_PATH = "/antigem/bin/agy_ide_bridge"
        const val DEFAULT_AGY_BINARY_PATH = "~/.local/bin/agy"
        const val DEFAULT_UBUNTU_AGY_BINARY_PATH = "/root/.local/bin/agy"
        /** The app's Claude Code launcher (glibc loader); Claude's updater never touches it. */
        const val DEFAULT_CLAUDE_BINARY_PATH = "~/../usr/bin/claude"
        const val DEFAULT_UBUNTU_CLAUDE_BINARY_PATH = "/root/.local/bin/claude"
        /** Where the official OpenCode installer (and the app's own installer) puts it. */
        const val DEFAULT_OPENCODE_BINARY_PATH = "~/.opencode/bin/opencode"
        const val DEFAULT_UBUNTU_OPENCODE_BINARY_PATH = "/root/.opencode/bin/opencode"
        /** Where the Hermes installer puts the CLI in the guest (and in Termux). */
        const val DEFAULT_HERMES_BINARY_PATH = "~/.local/bin/hermes"
        const val DEFAULT_UBUNTU_HERMES_BINARY_PATH = "/root/.local/bin/hermes"

        const val TOKEN_PREFIX = "x-ag"
        const val TOKEN_SUFFIX = "_9qx"
        const val TOKEN_LENGTH = 12

        fun buildFramedHeader(token: String): String {
            val clean = token.trim().take(TOKEN_LENGTH).padEnd(TOKEN_LENGTH, '0')
            return "$TOKEN_PREFIX$clean$TOKEN_SUFFIX"
        }

        private const val TOKEN_CHARSET = "0123456789abcdefghijklmnopqrstuvwxyz"
        private val secureRandom = java.security.SecureRandom()

        fun generateRandomToken(): String {
            val sb = StringBuilder(TOKEN_LENGTH)
            for (i in 0 until TOKEN_LENGTH) {
                sb.append(TOKEN_CHARSET[secureRandom.nextInt(TOKEN_CHARSET.length)])
            }
            return sb.toString()
        }

        @Volatile
        var currentSecurityToken: String = ""

        val currentFramedHeader: String
            get() = buildFramedHeader(currentSecurityToken)

        // per app (see the build flavors): ro.antigem uses other ports than com.termux so both can run together
        val DEFAULT_HUB_URL = "http://127.0.0.1:${com.example.gemini.BuildConfig.HUB_PORT}"
        val DEFAULT_BRIDGE_HTTP_URL = "http://127.0.0.1:${com.example.gemini.BuildConfig.BRIDGE_PORT}"

        /** The defaults every install used before ports became per app; a saved copy of them follows the new default. */
        private const val LEGACY_HUB_URL = "http://127.0.0.1:1235"
        private const val LEGACY_BRIDGE_HTTP_URL = "http://127.0.0.1:1234"

        fun migrateHubUrl(url: String): String = if (url.trimEnd('/') == LEGACY_HUB_URL) DEFAULT_HUB_URL else url
        fun migrateBridgeUrl(url: String): String = if (url.trimEnd('/') == LEGACY_BRIDGE_HTTP_URL) DEFAULT_BRIDGE_HTTP_URL else url

        @Volatile
        var currentHubUrl: String = DEFAULT_HUB_URL

        @Volatile
        var currentBridgeHttpUrl: String = DEFAULT_BRIDGE_HTTP_URL

        val currentBridgeWsUrl: String
            get() = toWsUrl(currentBridgeHttpUrl)

        /**
         * True when the bridge and the agents run on another machine (a VPS) that the app reaches over the
         * network and manages over SSH. Everything local to the phone (starting the bridge in the phone's own
         * Linux, the phone's file system as the project store, ...) is then switched off.
         */
        @Volatile
        var currentRemoteMode: Boolean = false

        /** SSH private key (PEM/OpenSSH text) and its passphrase, used for the server connection when set. */
        @Volatile
        var currentSshPrivateKey: String = ""

        @Volatile
        var currentSshKeyPassphrase: String = ""

        /**
         * Turns what the user typed into a base URL: `a.xyz.com` -> `http://a.xyz.com:<defaultPort>`,
         * `https://a.xyz.com` stays on 443, `1.2.3.4:9000` -> `http://1.2.3.4:9000`, a trailing path is kept
         * (reverse proxy under a sub path) and a trailing slash dropped. Returns null when it is not a usable address.
         */
        fun normalizeServerUrl(raw: String, defaultPort: Int): String? {
            var text = raw.trim()
            if (text.isEmpty()) return null
            val hasScheme = text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)
            if (text.contains("://") && !hasScheme) return null
            if (!hasScheme) text = "http://$text"
            val uri = try { java.net.URI(text) } catch (_: Exception) { return null }
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            if (uri.userInfo != null) return null
            val portPart = when {
                uri.port > 0 -> ":${uri.port}"
                !hasScheme -> ":$defaultPort"
                else -> ""
            }
            val hostPart = if (host.contains(":") && !host.startsWith("[")) "[$host]" else host
            val path = (uri.rawPath ?: "").trimEnd('/')
            return "$scheme://$hostPart$portPart$path"
        }

        /** Host part of a saved server URL (for the SSH default and for display). */
        fun hostOf(url: String): String = try {
            java.net.URI(url).host.orEmpty().removePrefix("[").removeSuffix("]")
        } catch (_: Exception) { "" }

        /**
         * Attachment/artifact addresses saved while the bridge was on this phone point at 127.0.0.1; once the bridge is
         * on a server they must go to the server. Anything else is returned unchanged.
         */
        fun rebaseBridgeUrl(url: String): String {
            val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return url
            val host = uri.host ?: return url
            if (!isLoopbackHost(host)) return url
            val bridge = currentBridgeHttpUrl.trimEnd('/')
            if (isLoopbackHost(hostOf(bridge))) return url
            val tail = (uri.rawPath ?: "") + (uri.rawQuery?.let { "?$it" } ?: "")
            return bridge + tail
        }

        /** True when [url] points at the configured bridge (its files need the security header). */
        fun isBridgeUrl(url: String): Boolean {
            val a = runCatching { java.net.URI(url) }.getOrNull() ?: return false
            val b = runCatching { java.net.URI(currentBridgeHttpUrl) }.getOrNull() ?: return false
            val portA = if (a.port > 0) a.port else if (a.scheme == "https") 443 else 80
            val portB = if (b.port > 0) b.port else if (b.scheme == "https") 443 else 80
            return a.host.equals(b.host, ignoreCase = true) && portA == portB
        }

        /** The bridge is on another machine (Remote mode, or any non-loopback address): use network-grade timeouts. */
        fun isRemoteEndpoint(): Boolean =
            currentRemoteMode || !isLoopbackHost(hostOf(currentBridgeHttpUrl)) || !isLoopbackHost(hostOf(currentHubUrl))

        fun isLoopbackHost(host: String): Boolean {
            val h = host.lowercase()
            return h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "0.0.0.0"
        }

        fun toWsUrl(httpUrl: String): String = when {
            httpUrl.startsWith("https://") -> httpUrl.replaceFirst("https://", "wss://")
            httpUrl.startsWith("http://") -> httpUrl.replaceFirst("http://", "ws://")
            else -> "ws://$httpUrl"
        }
    }

    private val syncPrefs = context.getSharedPreferences("anti_gem_sync_prefs", Context.MODE_PRIVATE)

    init {
        val savedHub = syncPrefs.getString("agy_hub_url", null)
        val savedBridgeHttp = syncPrefs.getString("agy_bridge_http_url", null)
        if (!savedHub.isNullOrBlank()) currentHubUrl = migrateHubUrl(savedHub)
        if (!savedBridgeHttp.isNullOrBlank()) currentBridgeHttpUrl = migrateBridgeUrl(savedBridgeHttp)
        val inspectorOn = syncPrefs.getBoolean("is_network_inspector_enabled", false)
        val inspectorFloating = syncPrefs.getBoolean("is_floating_network_inspector_enabled", false)
        com.example.gemini.data.remote.inspector.NetworkInspectorManager.isEnabled = inspectorOn
        com.example.gemini.data.remote.inspector.NetworkInspectorManager.isFloatingBubbleEnabled = inspectorFloating

        currentRemoteMode = syncPrefs.getBoolean("remote_mode", false)
        currentSshPrivateKey = syncPrefs.getString("ssh_private_key", "") ?: ""
        currentSshKeyPassphrase = syncPrefs.getString("ssh_key_passphrase", "") ?: ""

        var token = syncPrefs.getString("security_token", null)
        if (token.isNullOrBlank() || token.length != TOKEN_LENGTH) {
            token = generateRandomToken()
            syncPrefs.edit().putString("security_token", token).apply()
        }
        currentSecurityToken = token
    }

    val groupChatsByWorkspace: Flow<Boolean> = context.dataStore.data.map { it[GROUP_CHATS_BY_WORKSPACE] ?: false }

    val preferredModelId: Flow<String?> = context.dataStore.data.map { it[PREFERRED_MODEL_ID] }
    val preferredModelKey: Flow<String?> = context.dataStore.data.map { it[PREFERRED_MODEL_KEY] }
    val preferredModelName: Flow<String?> = context.dataStore.data.map { it[PREFERRED_MODEL_NAME] }
    val useSshTerminal: Flow<Boolean> = context.dataStore.data.map { 
        it[USE_SSH_TERMINAL] ?: false
    }
    val isLocalToolsEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_LOCAL_TOOLS_ENABLED] ?: false }
    val isLocalToolsInstalled: Flow<Boolean> = context.dataStore.data.map { it[IS_LOCAL_TOOLS_INSTALLED] ?: false }
    val localToolsInstallDate: Flow<Long?> = context.dataStore.data.map { it[LOCAL_TOOLS_INSTALL_DATE] }
    val localToolsVersion: Flow<String?> = context.dataStore.data.map { it[LOCAL_TOOLS_VERSION] }
    val agyBridgeHttpUrl: Flow<String> = context.dataStore.data.map { 
        val url = it[AGY_BRIDGE_HTTP_URL]?.let(::migrateBridgeUrl) ?: DEFAULT_BRIDGE_HTTP_URL
        currentBridgeHttpUrl = url
        url
    }
    val agyBridgeWsUrl: Flow<String> = agyBridgeHttpUrl.map { toWsUrl(it) }
    val agyHubUrl: Flow<String> = context.dataStore.data.map { 
        val url = it[AGY_HUB_URL]?.let(::migrateHubUrl) ?: DEFAULT_HUB_URL
        currentHubUrl = url
        url
    }

    fun getThemeModeSync(): String {
        val cached = syncPrefs.getString("app_theme_mode", null)
        if (cached != null) return cached

        // Fast fallback: parse datastore pb file directly if syncPrefs not yet populated
        try {
            val pbFile = java.io.File(context.filesDir, "datastore/auth_prefs.preferences_pb")
            if (pbFile.exists()) {
                val content = pbFile.readBytes().toString(Charsets.ISO_8859_1)
                val key = "app_theme_mode"
                val idx = content.indexOf(key)
                if (idx != -1) {
                    val sub = content.substring(idx + key.length, minOf(content.length, idx + key.length + 30))
                    val mode = when {
                        sub.contains("LIGHT") -> "LIGHT"
                        sub.contains("DARK") -> "DARK"
                        else -> "SYSTEM"
                    }
                    syncPrefs.edit().putString("app_theme_mode", mode).apply()
                    return mode
                }
            }
        } catch (_: Exception) {}

        return "SYSTEM"
    }

    val enabledModelIds: Flow<Set<String>?> = context.dataStore.data.map { it[ENABLED_MODELS] }
    val isDevModeEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_DEV_MODE_ENABLED] ?: false }
    val chatFontScale: Flow<Float> = context.dataStore.data.map { it[CHAT_FONT_SCALE] ?: 1.0f }

    /** The Claude Code-style "working" row under a running reply; off = only the "…" dots before the first output. */
    val workingAnimationEnabled: Flow<Boolean> = context.dataStore.data.map { it[WORKING_ANIMATION_ENABLED] ?: true }

    /** Wavy-line dividers in chats: a new day ("Sat, Oct 10") and model switches ("Switched to …"). */
    val chatDividersEnabled: Flow<Boolean> = context.dataStore.data.map { it[CHAT_DIVIDERS_ENABLED] ?: true }
    val themeMode: Flow<String> = context.dataStore.data.map { prefs ->
        val mode = prefs[APP_THEME_MODE] ?: "SYSTEM"
        if (syncPrefs.getString("app_theme_mode", null) != mode) {
            syncPrefs.edit().putString("app_theme_mode", mode).apply()
        }
        mode
    }
    fun getTerminalFontSizeSync(): Int = syncPrefs.getInt("terminal_font_size", 14)
    fun getTerminalCursorStyleSync(): String = syncPrefs.getString("terminal_cursor_style", "BAR") ?: "BAR"
    fun getTerminalBufferSizeSync(): Int = syncPrefs.getInt("terminal_buffer_size", 20000)
    fun getTerminalThemeSync(): String = syncPrefs.getString("terminal_theme", "DEFAULT") ?: "DEFAULT"

    val terminalFontSize: Flow<Int> = context.dataStore.data.map { prefs ->
        val size = prefs[TERMINAL_FONT_SIZE] ?: 14
        if (syncPrefs.getInt("terminal_font_size", 14) != size) {
            syncPrefs.edit().putInt("terminal_font_size", size).apply()
        }
        size
    }
    val terminalCursorStyle: Flow<String> = context.dataStore.data.map { prefs ->
        val style = prefs[TERMINAL_CURSOR_STYLE] ?: "BAR"
        if (syncPrefs.getString("terminal_cursor_style", null) != style) {
            syncPrefs.edit().putString("terminal_cursor_style", style).apply()
        }
        style
    }
    val terminalBufferSize: Flow<Int> = context.dataStore.data.map { prefs ->
        val size = prefs[TERMINAL_BUFFER_SIZE] ?: 20000
        if (syncPrefs.getInt("terminal_buffer_size", 20000) != size) {
            syncPrefs.edit().putInt("terminal_buffer_size", size).apply()
        }
        size
    }
    val terminalTheme: Flow<String> = context.dataStore.data.map { prefs ->
        val th = prefs[TERMINAL_THEME] ?: "DEFAULT"
        if (syncPrefs.getString("terminal_theme", null) != th) {
            syncPrefs.edit().putString("terminal_theme", th).apply()
        }
        th
    }

    val termuxSshHost: Flow<String> = context.dataStore.data.map { it[TERMUX_SSH_HOST] ?: "127.0.0.1" }
    val termuxSshPort: Flow<Int> = context.dataStore.data.map { it[TERMUX_SSH_PORT]?.toIntOrNull() ?: 8022 }
    val termuxSshUser: Flow<String> = context.dataStore.data.map { it[TERMUX_SSH_USER] ?: "root" }
    val termuxSshPass: Flow<String> = context.dataStore.data.map { it[TERMUX_SSH_PASS] ?: "root" }
    val isTerminalToolEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_TERMINAL_TOOL_ENABLED] ?: false }
    val isAutoExecuteTerminal: Flow<Boolean> = context.dataStore.data.map { it[AUTO_EXECUTE_TERMINAL] ?: true }

    val isWebSearchToolEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_WEB_SEARCH_TOOL_ENABLED] ?: true }
    val isWebReaderToolEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_WEB_READER_TOOL_ENABLED] ?: true }
    val isChoicesToolEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_CHOICES_TOOL_ENABLED] ?: true }
    val isFileToolEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_FILE_TOOL_ENABLED] ?: false }
    val isAutomationToolEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_AUTOMATION_TOOL_ENABLED] ?: false }
    val isMathToolEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_MATH_TOOL_ENABLED] ?: true }
    val isInteractiveUiToolEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_INTERACTIVE_UI_TOOL_ENABLED] ?: false }
    val contextWindowLimit: Flow<Int> = context.dataStore.data.map { it[CONTEXT_WINDOW_LIMIT] ?: 10 }
    val summaryModelId: Flow<String> = context.dataStore.data.map { it[SUMMARY_MODEL_ID] ?: "always_ask" }

    val commandAutoExecutionPolicy: Flow<String> = context.dataStore.data.map {
        it[COMMAND_AUTO_EXECUTION_POLICY] ?: "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"
    }
    val commandSandboxEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[COMMAND_SANDBOX_ENABLED] ?: false
    }
    val requireApprovalForFileEdits: Flow<Boolean> = context.dataStore.data.map {
        it[REQUIRE_APPROVAL_FOR_FILE_EDITS] ?: false
    }
    val defaultApprovalScope: Flow<String> = context.dataStore.data.map {
        it[DEFAULT_APPROVAL_SCOPE] ?: "PERMISSION_SCOPE_ONCE"
    }

    suspend fun setWebSearchToolEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_WEB_SEARCH_TOOL_ENABLED] = enabled
        }
    }

    suspend fun setWebReaderToolEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_WEB_READER_TOOL_ENABLED] = enabled
        }
    }

    suspend fun setChoicesToolEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_CHOICES_TOOL_ENABLED] = enabled
        }
    }

    suspend fun setFileToolEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_FILE_TOOL_ENABLED] = enabled
        }
    }

    suspend fun setAutomationToolEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_AUTOMATION_TOOL_ENABLED] = enabled
        }
    }

    suspend fun setMathToolEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_MATH_TOOL_ENABLED] = enabled
        }
    }

    suspend fun setInteractiveUiToolEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_INTERACTIVE_UI_TOOL_ENABLED] = enabled
        }
    }

    suspend fun setContextWindowLimit(limit: Int) {
        context.dataStore.edit { prefs ->
            prefs[CONTEXT_WINDOW_LIMIT] = limit
        }
    }

    suspend fun setSummaryModelId(modelId: String) {
        context.dataStore.edit { prefs ->
            prefs[SUMMARY_MODEL_ID] = modelId
        }
    }

    suspend fun setDevModeEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_DEV_MODE_ENABLED] = enabled
        }
    }

    suspend fun saveTermuxSshConfig(
        host: String,
        port: Int,
        user: String,
        pass: String,
        enabled: Boolean,
        autoExecute: Boolean
    ) {
        context.dataStore.edit { prefs ->
            prefs[TERMUX_SSH_HOST] = host
            prefs[TERMUX_SSH_PORT] = port.toString()
            prefs[TERMUX_SSH_USER] = user
            prefs[TERMUX_SSH_PASS] = pass
            prefs[IS_TERMINAL_TOOL_ENABLED] = enabled
            prefs[AUTO_EXECUTE_TERMINAL] = autoExecute
        }
    }

    suspend fun setTerminalToolEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_TERMINAL_TOOL_ENABLED] = enabled
        }
    }

    suspend fun setUseSshTerminal(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[USE_SSH_TERMINAL] = enabled
        }
    }

    suspend fun saveSshSettings(host: String, port: Int, user: String, pass: String) {
        context.dataStore.edit { prefs ->
            prefs[TERMUX_SSH_HOST] = host
            prefs[TERMUX_SSH_PORT] = port.toString()
            prefs[TERMUX_SSH_USER] = user
            prefs[TERMUX_SSH_PASS] = pass
        }
    }

    suspend fun setLocalToolsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[IS_LOCAL_TOOLS_ENABLED] = enabled
        }
    }

    suspend fun setLocalToolsInstalled(installed: Boolean, version: String = "1.0.0") {
        context.dataStore.edit { prefs ->
            prefs[IS_LOCAL_TOOLS_INSTALLED] = installed
            if (installed) {
                prefs[LOCAL_TOOLS_INSTALL_DATE] = System.currentTimeMillis()
                prefs[LOCAL_TOOLS_VERSION] = version
            }
        }
    }

    suspend fun saveEnabledModelIds(ids: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[ENABLED_MODELS] = ids
        }
    }


    suspend fun saveChatFontScale(scale: Float) {
        context.dataStore.edit { prefs ->
            prefs[CHAT_FONT_SCALE] = scale
        }
    }

    suspend fun saveWorkingAnimationEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[WORKING_ANIMATION_ENABLED] = enabled
        }
    }

    suspend fun saveChatDividersEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[CHAT_DIVIDERS_ENABLED] = enabled
        }
    }

    fun isRemoteModeSync(): Boolean = currentRemoteMode

    fun saveRemoteModeSync(enabled: Boolean) {
        currentRemoteMode = enabled
        syncPrefs.edit().putBoolean("remote_mode", enabled).commit()
    }

    fun saveSshKeySync(privateKey: String, passphrase: String) {
        currentSshPrivateKey = privateKey.trim()
        currentSshKeyPassphrase = passphrase
        syncPrefs.edit()
            .putString("ssh_private_key", currentSshPrivateKey)
            .putString("ssh_key_passphrase", passphrase)
            .commit()
    }

    /** Paths ON THE SERVER (blank = automatic: the bridge the app installs, `agy`/`claude` found by the bridge). */
    fun getRemoteBridgeBinSync(): String = syncPrefs.getString("remote_bridge_bin", "") ?: ""
    fun getRemoteAgyBinSync(): String = syncPrefs.getString("remote_agy_bin", "") ?: ""
    fun getRemoteClaudeBinSync(): String = syncPrefs.getString("remote_claude_bin", "") ?: ""

    fun saveRemoteBinariesSync(bridge: String, agy: String, claude: String) {
        syncPrefs.edit()
            .putString("remote_bridge_bin", bridge.trim())
            .putString("remote_agy_bin", agy.trim())
            .putString("remote_claude_bin", claude.trim())
            .apply()
    }

    /** Ports/bind the bridge LISTENS on at the server (blank = derived from the URLs). */
    fun getRemoteListenSync(): Triple<String, String, String> = Triple(
        syncPrefs.getString("remote_listen_bridge_port", "") ?: "",
        syncPrefs.getString("remote_listen_hub_port", "") ?: "",
        syncPrefs.getString("remote_listen_bind", "") ?: ""
    )

    fun saveRemoteListenSync(bridgePort: String, hubPort: String, bind: String) {
        syncPrefs.edit()
            .putString("remote_listen_bridge_port", bridgePort.trim())
            .putString("remote_listen_hub_port", hubPort.trim())
            .putString("remote_listen_bind", bind.trim())
            .apply()
    }

    /** Remote mode: let the server's `adb` reach this phone's adb daemon through an SSH reverse tunnel. */
    fun isAdbTunnelEnabledSync(): Boolean = syncPrefs.getBoolean("adb_tunnel_enabled", false)

    fun getAdbTunnelPortsSync(): Pair<Int, Int> = Pair(
        syncPrefs.getInt("adb_tunnel_connect_port", 15555),
        syncPrefs.getInt("adb_tunnel_pair_port", 15556)
    )

    fun saveAdbTunnelSync(enabled: Boolean, connectPort: Int, pairPort: Int) {
        syncPrefs.edit()
            .putBoolean("adb_tunnel_enabled", enabled)
            .putInt("adb_tunnel_connect_port", connectPort)
            .putInt("adb_tunnel_pair_port", pairPort)
            .apply()
    }

    /** Where on the server the app keeps the bridge it uploads and starts (relative to the SSH user's home). */
    fun getRemoteInstallDirSync(): String = syncPrefs.getString("remote_install_dir", ".antigem") ?: ".antigem"

    fun saveRemoteInstallDirSync(dir: String) {
        syncPrefs.edit().putString("remote_install_dir", dir.trim().ifBlank { ".antigem" }).apply()
    }

    suspend fun saveAgyHubUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isNotBlank()) {
            currentHubUrl = trimmed
            syncPrefs.edit().putString("agy_hub_url", trimmed).apply()
            context.dataStore.edit { prefs ->
                prefs[AGY_HUB_URL] = trimmed
            }
        }
    }

    suspend fun saveAgyBridgeHttpUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isNotBlank()) {
            currentBridgeHttpUrl = trimmed
            syncPrefs.edit().putString("agy_bridge_http_url", trimmed).apply()
            context.dataStore.edit { prefs ->
                prefs[AGY_BRIDGE_HTTP_URL] = trimmed
            }
        }
    }

    /**
     * The IDE bridge is auto-started unless the user switched it off in Servers.
     *
     * The switch on that screen is a live start/stop as well as this flag: a phone that keeps a dead bridge
     * off must not have it come back at the next app launch.
     */
    fun getBridgeEnabledSync(): Boolean = syncPrefs.getBoolean("server_bridge_enabled", true)

    fun setBridgeEnabledSync(enabled: Boolean) {
        syncPrefs.edit().putBoolean("server_bridge_enabled", enabled).apply()
    }

    /**
     * The AGY Hub runs as a child of the IDE bridge, so "off" is the bridge's own `--no-hub` flag.
     * Kept apart from the agent selection: a user may want the hub off while the AGY agent stays enabled.
     */
    fun getHubEnabledSync(): Boolean = syncPrefs.getBoolean("server_hub_enabled", true)

    fun setHubEnabledSync(enabled: Boolean) {
        syncPrefs.edit().putBoolean("server_hub_enabled", enabled).apply()
    }

    suspend fun saveThemeMode(mode: String) {
        syncPrefs.edit().putString("app_theme_mode", mode).commit()
        context.dataStore.edit { prefs ->
            prefs[APP_THEME_MODE] = mode
        }
    }

    suspend fun saveGroupChatsByWorkspace(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[GROUP_CHATS_BY_WORKSPACE] = enabled
        }
    }

    fun saveTerminalPreferencesSync(fontSize: Int, cursorStyle: String = "BAR", bufferSize: Int = 20000, theme: String = "DEFAULT") {
        syncPrefs.edit()
            .putInt("terminal_font_size", fontSize)
            .putString("terminal_cursor_style", cursorStyle)
            .putInt("terminal_buffer_size", bufferSize)
            .putString("terminal_theme", theme)
            .apply()
    }

    suspend fun saveTerminalPreferences(fontSize: Int, cursorStyle: String, bufferSize: Int, theme: String) {
        saveTerminalPreferencesSync(fontSize, cursorStyle, bufferSize, theme)
        context.dataStore.edit { prefs ->
            prefs[TERMINAL_FONT_SIZE] = fontSize
            prefs[TERMINAL_CURSOR_STYLE] = cursorStyle
            prefs[TERMINAL_BUFFER_SIZE] = bufferSize
            prefs[TERMINAL_THEME] = theme
        }
    }

    suspend fun savePreferredModel(modelId: String, modelKey: String = "", displayName: String = "") {
        context.dataStore.edit { prefs ->
            prefs[PREFERRED_MODEL_ID] = modelId
            if (modelKey.isNotBlank()) {
                prefs[PREFERRED_MODEL_KEY] = modelKey
            }
            if (displayName.isNotBlank()) {
                prefs[PREFERRED_MODEL_NAME] = displayName
            }
        }
    }

    suspend fun setCommandAutoExecutionPolicy(policy: String) {
        context.dataStore.edit { prefs ->
            prefs[COMMAND_AUTO_EXECUTION_POLICY] = policy
        }
    }

    suspend fun setCommandSandboxEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[COMMAND_SANDBOX_ENABLED] = enabled
        }
    }

    suspend fun setRequireApprovalForFileEdits(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[REQUIRE_APPROVAL_FOR_FILE_EDITS] = enabled
        }
    }

    suspend fun setDefaultApprovalScope(scope: String) {
        context.dataStore.edit { prefs ->
            prefs[DEFAULT_APPROVAL_SCOPE] = scope
        }
    }

    val isFloatingBubbleEnabled: Flow<Boolean> = context.dataStore.data
        .map { it[IS_FLOATING_BUBBLE_ENABLED] ?: true }

    fun getFloatingBubbleEnabledSync(): Boolean = syncPrefs.getBoolean("is_floating_bubble_enabled", true)

    suspend fun saveFloatingBubbleEnabled(enabled: Boolean) {
        syncPrefs.edit().putBoolean("is_floating_bubble_enabled", enabled).apply()
        context.dataStore.edit { it[IS_FLOATING_BUBBLE_ENABLED] = enabled }
    }

    val autoShowFloatingBubbleOnMinimize: Flow<Boolean> = context.dataStore.data
        .map { it[AUTO_SHOW_FLOATING_BUBBLE_ON_MINIMIZE] ?: true }

    fun getAutoShowFloatingBubbleOnMinimizeSync(): Boolean = syncPrefs.getBoolean("auto_show_floating_bubble_on_minimize", true)

    suspend fun saveAutoShowFloatingBubbleOnMinimize(enabled: Boolean) {
        syncPrefs.edit().putBoolean("auto_show_floating_bubble_on_minimize", enabled).apply()
        context.dataStore.edit { it[AUTO_SHOW_FLOATING_BUBBLE_ON_MINIMIZE] = enabled }
    }

    val isFloatingSwitcherEnabled: Flow<Boolean> = context.dataStore.data
        .map { it[IS_FLOATING_SWITCHER_ENABLED] ?: true }

    fun getFloatingSwitcherEnabledSync(): Boolean = syncPrefs.getBoolean("is_floating_switcher_enabled", true)

    suspend fun saveFloatingSwitcherEnabled(enabled: Boolean) {
        syncPrefs.edit().putBoolean("is_floating_switcher_enabled", enabled).apply()
        context.dataStore.edit { it[IS_FLOATING_SWITCHER_ENABLED] = enabled }
    }

    val floatingSwitcherOrientation: Flow<String> = context.dataStore.data
        .map { it[FLOATING_SWITCHER_ORIENTATION] ?: "VERTICAL" }

    fun getFloatingSwitcherOrientationSync(): String = syncPrefs.getString("floating_switcher_orientation", "VERTICAL") ?: "VERTICAL"

    suspend fun saveFloatingSwitcherOrientation(orientation: String) {
        syncPrefs.edit().putString("floating_switcher_orientation", orientation).apply()
        context.dataStore.edit { it[FLOATING_SWITCHER_ORIENTATION] = orientation }
    }

    /** Icon of the collapsed floating switcher pill (an id from FloatingSwitcherHandleIcons). */
    val floatingSwitcherHandleIcon: Flow<String> = context.dataStore.data
        .map { it[FLOATING_SWITCHER_HANDLE_ICON] ?: "grid" }

    fun getFloatingSwitcherHandleIconSync(): String = syncPrefs.getString("floating_switcher_handle_icon", "grid") ?: "grid"

    suspend fun saveFloatingSwitcherHandleIcon(icon: String) {
        syncPrefs.edit().putString("floating_switcher_handle_icon", icon).apply()
        context.dataStore.edit { it[FLOATING_SWITCHER_HANDLE_ICON] = icon }
    }

    /** Size of the floating switcher (pill and panel together); 1 = normal. */
    val floatingSwitcherScale: Flow<Float> = context.dataStore.data
        .map { (it[FLOATING_SWITCHER_SCALE] ?: 1f).coerceIn(0.6f, 1.6f) }

    fun getFloatingSwitcherScaleSync(): Float = syncPrefs.getFloat("floating_switcher_scale", 1f).coerceIn(0.6f, 1.6f)

    suspend fun saveFloatingSwitcherScale(scale: Float) {
        val clamped = scale.coerceIn(0.6f, 1.6f)
        syncPrefs.edit().putFloat("floating_switcher_scale", clamped).apply()
        context.dataStore.edit { it[FLOATING_SWITCHER_SCALE] = clamped }
    }

    val floatingSwitcherItems: Flow<List<String>> = context.dataStore.data
        .map {
            val raw = it[FLOATING_SWITCHER_ITEMS] ?: DEFAULT_FLOATING_SWITCHER_ITEMS
            withNotesSwitcherItem(raw.split(",").map { s -> s.trim() }.filter { s -> s.isNotEmpty() })
        }

    fun getFloatingSwitcherItemsSync(): List<String> {
        val raw = syncPrefs.getString("floating_switcher_items", DEFAULT_FLOATING_SWITCHER_ITEMS) ?: DEFAULT_FLOATING_SWITCHER_ITEMS
        return withNotesSwitcherItem(raw.split(",").map { it.trim() }.filter { it.isNotEmpty() })
    }

    /**
     * Lists saved before Notes / Files / Private Space existed get them at the end, until the user
     * customizes the switcher items themselves (Network is never added: it is opt-in). Same rules as
     * upstream, so a switcher configured on either build reads the same here.
     */
    private fun withNotesSwitcherItem(items: List<String>): List<String> {
        val withNotes = if ("notes" in items || syncPrefs.getBoolean("floating_switcher_items_has_notes", false)) items else items + "notes"
        val withFiles = if ("files" in withNotes || syncPrefs.getBoolean("floating_switcher_items_has_files", false)) withNotes else withNotes + "files"
        val withPrivate = if ("private" in withFiles || syncPrefs.getBoolean("floating_switcher_items_has_private", false)) withFiles else withFiles + "private"
        return if ("teams" in withPrivate || syncPrefs.getBoolean("floating_switcher_items_has_teams", false)) withPrivate else withPrivate + "teams"
    }

    suspend fun saveFloatingSwitcherItems(items: List<String>) {
        val raw = items.joinToString(",")
        syncPrefs.edit()
            .putString("floating_switcher_items", raw)
            .putBoolean("floating_switcher_items_has_notes", true)
            .putBoolean("floating_switcher_items_has_files", true)
            .putBoolean("floating_switcher_items_has_private", true)
            .putBoolean("floating_switcher_items_has_teams", true)
            .apply()
        context.dataStore.edit { it[FLOATING_SWITCHER_ITEMS] = raw }
    }

    val floatingSwitcherAutoCollapseSec: Flow<Int> = context.dataStore.data
        .map { it[FLOATING_SWITCHER_AUTO_COLLAPSE_SEC] ?: 0 }

    fun getFloatingSwitcherAutoCollapseSecSync(): Int = syncPrefs.getInt("floating_switcher_auto_collapse_sec", 0)

    suspend fun saveFloatingSwitcherAutoCollapseSec(sec: Int) {
        syncPrefs.edit().putInt("floating_switcher_auto_collapse_sec", sec).apply()
        context.dataStore.edit { it[FLOATING_SWITCHER_AUTO_COLLAPSE_SEC] = sec }
    }

    val floatingSwitcherPosX: Flow<Float> = context.dataStore.data
        .map { it[FLOATING_SWITCHER_POS_X] ?: 0.95f }

    val floatingSwitcherPosY: Flow<Float> = context.dataStore.data
        .map { it[FLOATING_SWITCHER_POS_Y] ?: 0.50f }

    fun getFloatingSwitcherPositionSync(): Pair<Float, Float> {
        val x = syncPrefs.getFloat("floating_switcher_pos_x", 0.95f)
        val y = syncPrefs.getFloat("floating_switcher_pos_y", 0.50f)
        return Pair(x, y)
    }

    fun saveFloatingSwitcherPositionSync(x: Float, y: Float) {
        syncPrefs.edit()
            .putFloat("floating_switcher_pos_x", x)
            .putFloat("floating_switcher_pos_y", y)
            .apply()
    }

    suspend fun saveFloatingSwitcherPosition(x: Float, y: Float) {
        saveFloatingSwitcherPositionSync(x, y)
        context.dataStore.edit {
            it[FLOATING_SWITCHER_POS_X] = x
            it[FLOATING_SWITCHER_POS_Y] = y
        }
    }

    val floatingSwitcherOverviewEnabled: Flow<Boolean> = context.dataStore.data
        .map { it[FLOATING_SWITCHER_OVERVIEW_ENABLED] ?: true }

    fun getFloatingSwitcherOverviewEnabledSync(): Boolean = syncPrefs.getBoolean("floating_switcher_overview_enabled", true)

    suspend fun saveFloatingSwitcherOverviewEnabled(enabled: Boolean) {
        syncPrefs.edit().putBoolean("floating_switcher_overview_enabled", enabled).apply()
        context.dataStore.edit { it[FLOATING_SWITCHER_OVERVIEW_ENABLED] = enabled }
    }

    val floatingSwitcherKeepAboveInput: Flow<Boolean> = context.dataStore.data
        .map { it[FLOATING_SWITCHER_KEEP_ABOVE_INPUT] ?: false }

    fun getFloatingSwitcherKeepAboveInputSync(): Boolean = syncPrefs.getBoolean("floating_switcher_keep_above_input", false)

    suspend fun saveFloatingSwitcherKeepAboveInput(enabled: Boolean) {
        syncPrefs.edit().putBoolean("floating_switcher_keep_above_input", enabled).apply()
        context.dataStore.edit { it[FLOATING_SWITCHER_KEEP_ABOVE_INPUT] = enabled }
    }

    val floatingSwitcherLocked: Flow<Boolean> = context.dataStore.data
        .map { it[FLOATING_SWITCHER_LOCKED] ?: false }

    fun getFloatingSwitcherLockedSync(): Boolean = syncPrefs.getBoolean("floating_switcher_locked", false)

    suspend fun saveFloatingSwitcherLocked(locked: Boolean) {
        syncPrefs.edit().putBoolean("floating_switcher_locked", locked).apply()
        context.dataStore.edit { it[FLOATING_SWITCHER_LOCKED] = locked }
    }

    /**
     * Page overview mode: "SWITCHER" (a pill tap opens it), "OWN_PILL" (a second pill), "OFF".
     * Older fork installs that turned the overview off keep that choice through the legacy boolean.
     */
    val pageOverviewMode: Flow<String> = context.dataStore.data.map {
        it[PAGE_OVERVIEW_MODE] ?: if (it[FLOATING_SWITCHER_OVERVIEW_ENABLED] == false) "OFF" else "SWITCHER"
    }

    fun getPageOverviewModeSync(): String =
        syncPrefs.getString("page_overview_mode", null)
            ?: if (!syncPrefs.getBoolean("floating_switcher_overview_enabled", true)) "OFF" else "SWITCHER"

    suspend fun savePageOverviewMode(mode: String) {
        syncPrefs.edit().putString("page_overview_mode", mode)
            .putBoolean("floating_switcher_overview_enabled", mode != "OFF").apply()
        context.dataStore.edit { it[PAGE_OVERVIEW_MODE] = mode }
    }

    fun isPageOverviewInUseSync(): Boolean = getPageOverviewModeSync() != "OFF"

    val pageOverviewLayout: Flow<String> = context.dataStore.data
        .map { it[PAGE_OVERVIEW_LAYOUT] ?: "LARGE" }

    fun getPageOverviewLayoutSync(): String = syncPrefs.getString("page_overview_layout", "LARGE") ?: "LARGE"

    suspend fun savePageOverviewLayout(layout: String) {
        syncPrefs.edit().putString("page_overview_layout", layout).apply()
        context.dataStore.edit { it[PAGE_OVERVIEW_LAYOUT] = layout }
    }

    val pageOverviewKeepScroll: Flow<Boolean> = context.dataStore.data
        .map { it[PAGE_OVERVIEW_KEEP_SCROLL] ?: true }

    fun getPageOverviewKeepScrollSync(): Boolean = syncPrefs.getBoolean("page_overview_keep_scroll", true)

    suspend fun savePageOverviewKeepScroll(keep: Boolean) {
        syncPrefs.edit().putBoolean("page_overview_keep_scroll", keep).apply()
        context.dataStore.edit { it[PAGE_OVERVIEW_KEEP_SCROLL] = keep }
    }

    val pageOverviewTwoFingerTap: Flow<Boolean> = context.dataStore.data
        .map { it[PAGE_OVERVIEW_TWO_FINGER_TAP] ?: true }

    fun getPageOverviewTwoFingerTapSync(): Boolean = syncPrefs.getBoolean("page_overview_two_finger_tap", true)

    suspend fun savePageOverviewTwoFingerTap(on: Boolean) {
        syncPrefs.edit().putBoolean("page_overview_two_finger_tap", on).apply()
        context.dataStore.edit { it[PAGE_OVERVIEW_TWO_FINGER_TAP] = on }
    }

    val overviewPillScale: Flow<Float> = context.dataStore.data
        .map { it[OVERVIEW_PILL_SCALE] ?: 1f }

    fun getOverviewPillScaleSync(): Float = syncPrefs.getFloat("overview_pill_scale", 1f)

    suspend fun saveOverviewPillScale(scale: Float) {
        syncPrefs.edit().putFloat("overview_pill_scale", scale).apply()
        context.dataStore.edit { it[OVERVIEW_PILL_SCALE] = scale }
    }

    val overviewPillPosX: Flow<Float> = context.dataStore.data
        .map { it[OVERVIEW_PILL_POS_X] ?: 0.95f }

    val overviewPillPosY: Flow<Float> = context.dataStore.data
        .map { it[OVERVIEW_PILL_POS_Y] ?: 0.35f }

    fun getOverviewPillPositionSync(): Pair<Float, Float> =
        syncPrefs.getFloat("overview_pill_pos_x", 0.95f) to syncPrefs.getFloat("overview_pill_pos_y", 0.35f)

    suspend fun saveOverviewPillPosition(x: Float, y: Float) {
        syncPrefs.edit().putFloat("overview_pill_pos_x", x).putFloat("overview_pill_pos_y", y).apply()
        context.dataStore.edit {
            it[OVERVIEW_PILL_POS_X] = x
            it[OVERVIEW_PILL_POS_Y] = y
        }
    }

    val isFloatingDiagnosticsEnabled: Flow<Boolean> = context.dataStore.data
        .map { it[IS_FLOATING_DIAGNOSTICS_ENABLED] ?: false }

    fun getFloatingDiagnosticsEnabledSync(): Boolean = syncPrefs.getBoolean("is_floating_diagnostics_enabled", false)

    suspend fun saveFloatingDiagnosticsEnabled(enabled: Boolean) {
        syncPrefs.edit().putBoolean("is_floating_diagnostics_enabled", enabled).apply()
        context.dataStore.edit { it[IS_FLOATING_DIAGNOSTICS_ENABLED] = enabled }
    }

    val isNetworkInspectorEnabled: Flow<Boolean> = callbackFlow {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "is_network_inspector_enabled") {
                trySend(getNetworkInspectorEnabledSync())
            }
        }
        syncPrefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getNetworkInspectorEnabledSync())
        awaitClose { syncPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getNetworkInspectorEnabledSync(): Boolean = syncPrefs.getBoolean("is_network_inspector_enabled", false)

    fun saveNetworkInspectorEnabledSync(enabled: Boolean) {
        com.example.gemini.data.remote.inspector.NetworkInspectorManager.isEnabled = enabled
        syncPrefs.edit().putBoolean("is_network_inspector_enabled", enabled).commit()
    }

    suspend fun saveNetworkInspectorEnabled(enabled: Boolean) {
        saveNetworkInspectorEnabledSync(enabled)
        context.dataStore.edit { it[IS_NETWORK_INSPECTOR_ENABLED] = enabled }
    }

    val isFloatingNetworkInspectorEnabled: Flow<Boolean> = callbackFlow {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "is_floating_network_inspector_enabled") {
                trySend(getFloatingNetworkInspectorEnabledSync())
            }
        }
        syncPrefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(getFloatingNetworkInspectorEnabledSync())
        awaitClose { syncPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun getFloatingNetworkInspectorEnabledSync(): Boolean = syncPrefs.getBoolean("is_floating_network_inspector_enabled", false)

    fun saveFloatingNetworkInspectorEnabledSync(enabled: Boolean) {
        com.example.gemini.data.remote.inspector.NetworkInspectorManager.isFloatingBubbleEnabled = enabled
        syncPrefs.edit().putBoolean("is_floating_network_inspector_enabled", enabled).commit()
    }

    suspend fun saveFloatingNetworkInspectorEnabled(enabled: Boolean) {
        saveFloatingNetworkInspectorEnabledSync(enabled)
        context.dataStore.edit { it[IS_FLOATING_NETWORK_INSPECTOR_ENABLED] = enabled }
    }

    val securityToken: Flow<String> = context.dataStore.data.map {
        it[SECURITY_TOKEN] ?: getSecurityTokenSync()
    }

    fun getSecurityTokenSync(): String {
        var token = syncPrefs.getString("security_token", null)
        if (token.isNullOrBlank() || token.length != TOKEN_LENGTH) {
            token = generateRandomToken()
            syncPrefs.edit().putString("security_token", token).apply()
        }
        currentSecurityToken = token
        return token
    }

    /** GitHub OAuth App client id used by the publish-to-GitHub device flow (P9). Empty = not configured. */
    fun getGithubClientIdSync(): String =
        syncPrefs.getString("github_client_id", "") ?: ""

    fun setGithubClientId(clientId: String) {
        syncPrefs.edit().putString("github_client_id", clientId.trim()).apply()
    }

    suspend fun saveSecurityToken(token: String) {
        val clean = token.trim()
        val validToken = if (clean.length == TOKEN_LENGTH) clean else generateRandomToken()
        syncPrefs.edit().putString("security_token", validToken).apply()
        currentSecurityToken = validToken
        context.dataStore.edit { it[SECURITY_TOKEN] = validToken }
    }

    fun getDefaultBridgeBinaryPath(): String =
        if (context.packageName == "com.termux") DEFAULT_BRIDGE_BINARY_PATH else DEFAULT_UBUNTU_BRIDGE_BINARY_PATH

    fun getDefaultAgyBinaryPath(): String =
        if (context.packageName == "com.termux") DEFAULT_AGY_BINARY_PATH else DEFAULT_UBUNTU_AGY_BINARY_PATH

    val agyBridgeBinaryPath: Flow<String> = context.dataStore.data.map {
        it[AGY_BRIDGE_BINARY_PATH] ?: getAgyBridgeBinaryPathSync()
    }

    fun getAgyBridgeBinaryPathSync(): String =
        syncPrefs.getString("agy_bridge_binary_path", getDefaultBridgeBinaryPath()) ?: getDefaultBridgeBinaryPath()

    suspend fun saveAgyBridgeBinaryPath(path: String) {
        val trimmed = path.trim().ifBlank { getDefaultBridgeBinaryPath() }
        syncPrefs.edit().putString("agy_bridge_binary_path", trimmed).apply()
        context.dataStore.edit { it[AGY_BRIDGE_BINARY_PATH] = trimmed }
    }

    val agyBinaryPath: Flow<String> = context.dataStore.data.map {
        it[AGY_BINARY_PATH] ?: getAgyBinaryPathSync()
    }

    fun getAgyBinaryPathSync(): String =
        syncPrefs.getString("agy_binary_path", getDefaultAgyBinaryPath()) ?: getDefaultAgyBinaryPath()

    suspend fun saveAgyBinaryPath(path: String) {
        val trimmed = path.trim().ifBlank { getDefaultAgyBinaryPath() }
        syncPrefs.edit().putString("agy_binary_path", trimmed).apply()
        context.dataStore.edit { it[AGY_BINARY_PATH] = trimmed }
    }

    fun getDefaultClaudeBinaryPath(): String =
        if (context.packageName == "com.termux") DEFAULT_CLAUDE_BINARY_PATH else DEFAULT_UBUNTU_CLAUDE_BINARY_PATH

    fun getClaudeBinaryPathSync(): String =
        syncPrefs.getString("claude_binary_path", getDefaultClaudeBinaryPath()) ?: getDefaultClaudeBinaryPath()

    suspend fun saveClaudeBinaryPath(path: String) {
        val trimmed = path.trim().ifBlank { getDefaultClaudeBinaryPath() }
        syncPrefs.edit().putString("claude_binary_path", trimmed).apply()
        context.dataStore.edit { it[CLAUDE_BINARY_PATH] = trimmed }
    }

    fun getDefaultOpenCodeBinaryPath(): String =
        if (context.packageName == "com.termux") DEFAULT_OPENCODE_BINARY_PATH else DEFAULT_UBUNTU_OPENCODE_BINARY_PATH

    fun getOpenCodeBinaryPathSync(): String =
        syncPrefs.getString("opencode_binary_path", getDefaultOpenCodeBinaryPath()) ?: getDefaultOpenCodeBinaryPath()

    fun saveOpenCodeBinaryPath(path: String) {
        syncPrefs.edit().putString("opencode_binary_path", path.trim().ifBlank { getDefaultOpenCodeBinaryPath() }).apply()
    }
    fun getDefaultHermesBinaryPath(): String =
        if (context.packageName == "com.termux") DEFAULT_HERMES_BINARY_PATH else DEFAULT_UBUNTU_HERMES_BINARY_PATH
    fun getHermesBinaryPathSync(): String =
        syncPrefs.getString("hermes_binary_path", getDefaultHermesBinaryPath()) ?: getDefaultHermesBinaryPath()
    val hermesBinaryPath: Flow<String> = context.dataStore.data.map {
        it[HERMES_BINARY_PATH] ?: getHermesBinaryPathSync()
    }
    suspend fun saveHermesBinaryPath(path: String) {
        val trimmed = path.trim().ifBlank { getDefaultHermesBinaryPath() }
        syncPrefs.edit().putString("hermes_binary_path", trimmed).apply()
        context.dataStore.edit { it[HERMES_BINARY_PATH] = trimmed }
    }

    val hasSeenTerminalLauncherOnboarding: Flow<Boolean> = context.dataStore.data.map {
        it[HAS_SEEN_TERMINAL_LAUNCHER_ONBOARDING] ?: false
    }

    suspend fun setHasSeenTerminalLauncherOnboarding(seen: Boolean) {
        context.dataStore.edit { it[HAS_SEEN_TERMINAL_LAUNCHER_ONBOARDING] = seen }
    }

    /** The floating pet (Gemmy and friends): on by default (Settings → Pets). */
    val isGemmyEnabled: Flow<Boolean> = context.dataStore.data.map { it[IS_GEMMY_ENABLED] ?: true }

    suspend fun setGemmyEnabled(enabled: Boolean) {
        context.dataStore.edit { it[IS_GEMMY_ENABLED] = enabled }
    }

    /** The one-time "Meet Gemmy" dialog was answered; Gemmy only appears after that.
     *  Fork has no intro flow, so default to true (pet shows when enabled). */
    val hasSeenGemmyIntro: Flow<Boolean> = context.dataStore.data.map { it[HAS_SEEN_GEMMY_INTRO] ?: true }

    suspend fun setHasSeenGemmyIntro(seen: Boolean) {
        context.dataStore.edit { it[HAS_SEEN_GEMMY_INTRO] = seen }
    }

    /** Settings → Pets as JSON (ui.components.pet.PetSettings); "" = all defaults. */
    val petSettingsJson: Flow<String> = context.dataStore.data.map { it[PET_SETTINGS_JSON] ?: "" }

    /** Changes the pet settings in one atomic edit: [transform] gets the saved JSON ("" when none) and returns the new one. */
    suspend fun updatePetSettingsJson(transform: (String) -> String) {
        context.dataStore.edit { it[PET_SETTINGS_JSON] = transform(it[PET_SETTINGS_JSON] ?: "") }
    }

    val terminalLauncherStyle: Flow<String> = context.dataStore.data.map {
        it[TERMINAL_LAUNCHER_STYLE] ?: "ANTITERM"
    }

    suspend fun setTerminalLauncherStyle(style: String) {
        context.dataStore.edit { it[TERMINAL_LAUNCHER_STYLE] = style }
    }

    val isTerminalLauncherEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[IS_TERMINAL_LAUNCHER_ENABLED] ?: true
    }

    suspend fun setTerminalLauncherEnabled(enabled: Boolean) {
        context.dataStore.edit { it[IS_TERMINAL_LAUNCHER_ENABLED] = enabled }
    }

    /**
     * Older builds ran their own Google OAuth flow and kept the access/refresh token in
     * this DataStore. Sign-in now belongs to the agy CLI, which owns the credential inside
     * the container, so the first launch after the update deletes what is left behind —
     * including the copy Auto Backup may already hold.
     */
    suspend fun purgeLegacyOAuthState() {
        context.dataStore.edit { prefs ->
            if (prefs[LEGACY_OAUTH_PURGED] == true) return@edit
            prefs.remove(LEGACY_ACCESS_TOKEN)
            prefs.remove(LEGACY_REFRESH_TOKEN)
            prefs.remove(LEGACY_EXPIRES_AT)
            prefs.remove(LEGACY_PROJECT_ID)
            prefs.remove(LEGACY_SUBSCRIPTION_TIER)
            prefs.remove(LEGACY_USER_EMAIL)
            prefs[LEGACY_OAUTH_PURGED] = true
        }
    }
}
