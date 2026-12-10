package com.example.gemini.data.agent.dsh

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Model route and host choice for DeepSeek Harness chats.
 *
 * DSH resolves a provider by name: `deepseek-official` reads its key from
 * `DEEPSEEK_API_KEY`, and any custom endpoint is declared to the `llm-pi-ai`
 * plugin in `$DSH_HOME/cordis.patch.yml`. The two shapes are stored here so the
 * backend can write that file without asking the UI.
 */
class DshPreferences(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _host = MutableStateFlow(readHost())
    /** Which host runs the session: PROOT (in-app) or BRIDGE (bridge-owned). */
    val host: StateFlow<DshHostKind> = _host.asStateFlow()

    private val _route = MutableStateFlow(readRoute())
    val route: StateFlow<DshModelRoute> = _route.asStateFlow()

    /**
     * One key per provider, the way DSH's own Providers page keeps them.
     *
     * The route carries the key of the model in use; this map is what lets a second provider be set up
     * before it is chosen, so "add its key" is not a synonym for "switch to it".
     */
    private val _providerKeys = MutableStateFlow(readProviderKeys())
    val providerKeys: StateFlow<Map<String, String>> = _providerKeys.asStateFlow()

    /**
     * Whether a DSH session this app starts may leave the workspace.
     *
     * Off by default and persisted, so the wider sandbox is a standing choice the user made rather
     * than something a turn inherits by accident. It only ever raises the sandbox mode: approvals
     * keep the profile's own policy either way.
     */
    private val _fullAccess = MutableStateFlow(prefs.getBoolean(KEY_FULL_ACCESS, false))
    val fullAccess: StateFlow<Boolean> = _fullAccess.asStateFlow()

    fun setFullAccess(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FULL_ACCESS, enabled).apply()
        _fullAccess.value = enabled
    }

    /**
     * The persisted value, read straight from storage.
     *
     * The switch lives on the harness web screen and the environment is built by the chat backend,
     * so each holds its own instance of this class and only the one that toggled sees its own
     * `StateFlow` change. Reading the file keeps the second instance from reporting a stale answer.
     */
    fun fullAccessNow(): Boolean = prefs.getBoolean(KEY_FULL_ACCESS, false)

    /**
     * Minutes a warm harness may sit unused before the backend closes it; 0 keeps it alive.
     *
     * A warm process is what makes the next message fast, but it also holds a Node runtime and the
     * model connection. Upstream has the same setting (default 30 minutes).
     */
    private val _idleStopMinutes = MutableStateFlow(readIdleStopMinutes())
    val idleStopMinutes: StateFlow<Int> = _idleStopMinutes.asStateFlow()

    fun setIdleStopMinutes(minutes: Int) {
        val safe = minutes.coerceIn(0, 24 * 60)
        prefs.edit().putInt(KEY_IDLE_STOP_MINUTES, safe).apply()
        _idleStopMinutes.value = safe
    }

    /** Read from storage, for the second instance the backend holds (see [fullAccessNow]). */
    fun idleStopMinutesNow(): Int = readIdleStopMinutes()

    // ── Bridge-config fields mirrored into the profile patch ──────────────────
    // Our bridge has no /api/dsh/config, so these are persisted locally and written to the SDK
    // profile patch by DshProfilePatch.settingsEntry. The UI says plainly that the bridge endpoint
    // is still needed for DSH itself to consume them.

    private val _reasoningEffort = MutableStateFlow(prefs.getString(KEY_REASONING_EFFORT, "").orEmpty())
    val reasoningEffort: StateFlow<String> = _reasoningEffort.asStateFlow()

    fun setReasoningEffort(value: String) {
        val safe = value.trim().lowercase().takeIf { it in EFFORT_LEVELS }.orEmpty()
        prefs.edit().putString(KEY_REASONING_EFFORT, safe).apply()
        _reasoningEffort.value = safe
    }

    private val _globalMaxTokens = MutableStateFlow(
        prefs.getInt(KEY_GLOBAL_MAX_TOKENS, DshProfilePatch.DEFAULT_GLOBAL_MAX_TOKENS).coerceIn(1, 1_000_000),
    )
    val globalMaxTokens: StateFlow<Int> = _globalMaxTokens.asStateFlow()

    fun setGlobalMaxTokens(value: Int) {
        val safe = value.coerceIn(1, 1_000_000)
        prefs.edit().putInt(KEY_GLOBAL_MAX_TOKENS, safe).apply()
        _globalMaxTokens.value = safe
    }

    private val _modelTitles = MutableStateFlow(prefs.getBoolean(KEY_MODEL_TITLES, true))
    val modelTitles: StateFlow<Boolean> = _modelTitles.asStateFlow()

    fun setModelTitles(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MODEL_TITLES, enabled).apply()
        _modelTitles.value = enabled
    }

    private val _web = MutableStateFlow(prefs.getBoolean(KEY_WEB, false))
    val web: StateFlow<Boolean> = _web.asStateFlow()

    fun setWeb(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEB, enabled).apply()
        _web.value = enabled
    }

    private val _webPort = MutableStateFlow(prefs.getInt(KEY_WEB_PORT, 0).coerceIn(0, 65535))
    val webPort: StateFlow<Int> = _webPort.asStateFlow()

    fun setWebPort(port: Int) {
        val safe = port.coerceIn(0, 65535)
        prefs.edit().putInt(KEY_WEB_PORT, safe).apply()
        _webPort.value = safe
    }

    /** The key saved for [provider], or "" when none was typed for it yet. */
    fun keyFor(provider: String): String = _providerKeys.value[provider].orEmpty()

    /** Saves (or, with a blank [key], removes) a provider's key, without changing the route in use. */
    fun setProviderKey(provider: String, key: String) {
        if (provider.isBlank()) return
        val clean = key.trim()
        prefs.edit().apply {
            if (clean.isEmpty()) remove(KEY_PROVIDER_KEY_PREFIX + provider)
            else putString(KEY_PROVIDER_KEY_PREFIX + provider, clean)
        }.apply()
        val next = _providerKeys.value.toMutableMap()
        if (clean.isEmpty()) next.remove(provider) else next[provider] = clean
        _providerKeys.value = next
        // `keys_set` is what the profile declares as configured: the providers that hold a key here, plus the
        // route's own key when it was typed into the manual editor.
        val current = _route.value
        val envs = next.keys.map { DshProviderPresets.envFor(it) ?: DshProviderPresets.keyEnvFor(it) }.toMutableList()
        if (current.apiKey.isNotBlank() && current.provider.isNotBlank()) {
            envs += DshProviderPresets.envFor(current.provider) ?: DshProviderPresets.keyEnvFor(current.provider)
        }
        setKeysSet(envs)
        // The selected route reads its key from its own field, so mirroring keeps the two views in step.
        if (current.provider == provider && current.apiKey != clean) setRoute(current.copy(apiKey = clean))
    }

    private fun readProviderKeys(): Map<String, String> = prefs.all.entries
        .filter { it.key.startsWith(KEY_PROVIDER_KEY_PREFIX) && it.value is String }
        .associate { it.key.removePrefix(KEY_PROVIDER_KEY_PREFIX) to it.value as String }
        .filterValues { it.isNotBlank() }

    /** Env vars the bridge would inject for the selected route (`keys_set`). */
    fun keysSet(): Set<String> = prefs.getString(KEY_KEYS_SET, null).orEmpty()
        .split(';').map { it.trim() }.filter { it.isNotBlank() }.toSet()

    fun setKeysSet(values: Collection<String>) {
        prefs.edit().putString(KEY_KEYS_SET, values.map { it.trim() }.filter { it.isNotBlank() }.joinToString(";")).apply()
    }

    /** Custom provider id → key env (`custom_key_envs`), stored as `id=ENV; id2=ENV2`. */
    fun customKeyEnvs(): Map<String, String> = parsePairs(prefs.getString(KEY_CUSTOM_KEY_ENVS, null))

    fun setCustomKeyEnvs(values: Map<String, String>) {
        prefs.edit().putString(
            KEY_CUSTOM_KEY_ENVS,
            values.entries.joinToString(";") { "${it.key.trim()}=${it.value.trim()}" },
        ).apply()
    }

    /** The full local mirror written into the SDK profile patch on the next route save / session boot. */
    internal fun localSettings(): DshProfilePatch.LocalSettings = DshProfilePatch.LocalSettings(
        reasoningEffort = _reasoningEffort.value,
        maxTokens = _globalMaxTokens.value,
        keysSet = keysSet().toList().sorted(),
        customKeyEnvs = customKeyEnvs(),
        modelTitles = _modelTitles.value,
        idleStopMinutes = idleStopMinutesNow(),
        web = _web.value,
        webPort = _webPort.value,
    )

    private fun parsePairs(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(';').mapNotNull { pair ->
            val id = pair.substringBefore('=', "").trim()
            val env = pair.substringAfter('=', "").trim()
            if (id.isBlank() || env.isBlank()) null else id to env
        }.toMap()
    }

    /**
     * Bridge servers the user turned off.
     *
     * Stored as the disabled set, not the enabled one: a server that appears in a later build is on by
     * default, and an old preference cannot silently hide it.
     */
    fun disabledServers(): Set<String> =
        prefs.getStringSet(KEY_DISABLED_SERVERS, emptySet()).orEmpty().toSet()

    fun setServerEnabled(name: String, enabled: Boolean) {
        val next = disabledServers().toMutableSet()
        if (enabled) next.remove(name) else next.add(name)
        prefs.edit().putStringSet(KEY_DISABLED_SERVERS, next).apply()
    }

    /**
     * Servers the user added by hand, written into both profile patches next to the bridge's own ones.
     *
     * Kept here rather than in the patch file so the settings page can edit and remove them: the patch is
     * regenerated on every rewrite, and anything only it knew would be lost on the next boot.
     */
    fun customMcpServers(): List<DshMcpServer> = runCatching {
        val raw = prefs.getString(KEY_CUSTOM_MCP, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        val array = DshJson.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        array.map { DshJson.decodeFromJsonElement(DshMcpServer.serializer(), it) }
            .filter { it.name.isNotBlank() }
    }.getOrDefault(emptyList())

    fun setCustomMcpServers(servers: List<DshMcpServer>) {
        val body = kotlinx.serialization.json.JsonArray(
            servers.map { DshJson.encodeToJsonElement(DshMcpServer.serializer(), it) },
        )
        prefs.edit().putString(KEY_CUSTOM_MCP, body.toString()).apply()
    }

    private fun readIdleStopMinutes(): Int =
        prefs.getInt(KEY_IDLE_STOP_MINUTES, DEFAULT_IDLE_STOP_MINUTES).coerceIn(0, 24 * 60)

    /**
     * True once the DSH page has been opened in this install.
     *
     * The page needs a live `dsh web` harness and booting one costs about ten seconds on the phone, so the
     * app warms it at start for a user who uses the page (the original app's page feels instant because its
     * harness is already running when the page is asked for). A user who never opens the page is not warmed.
     */
    fun webPageUsed(): Boolean = prefs.getBoolean(KEY_WEB_PAGE_USED, false)

    fun setWebPageUsed() {
        if (!prefs.getBoolean(KEY_WEB_PAGE_USED, false)) {
            prefs.edit().putBoolean(KEY_WEB_PAGE_USED, true).apply()
        }
    }

    fun setHost(kind: DshHostKind) {
        prefs.edit().putString(KEY_HOST, kind.name).apply()
        _host.value = kind
    }

    /** Saves a route. The key is never logged and never leaves the device except as a guest env var. */
    fun setRoute(route: DshModelRoute) {
        prefs.edit()
            .putString(KEY_PROVIDER, route.provider)
            .putString(KEY_MODEL, route.model)
            .putString(KEY_API_KEY, route.apiKey)
            .putString(KEY_CUSTOM_NAME, route.custom?.name)
            .putString(KEY_CUSTOM_API, route.custom?.api)
            .putString(KEY_CUSTOM_BASE_URL, route.custom?.baseUrl)
            .putInt(KEY_CUSTOM_CONTEXT, route.custom?.contextWindow ?: 0)
            .putInt(KEY_CUSTOM_MAX_TOKENS, route.custom?.maxTokens ?: 0)
            .putString(
                KEY_CUSTOM_EFFORTS,
                route.custom?.reasoningEfforts?.entries?.joinToString(";") { "${it.key}=${it.value}" },
            )
            .apply()
        _route.value = route
    }

    private fun readHost(): DshHostKind =
        runCatching { DshHostKind.valueOf(prefs.getString(KEY_HOST, DshHostKind.PROOT.name).orEmpty()) }
            .getOrDefault(DshHostKind.PROOT)

    private fun readRoute(): DshModelRoute {
        val customName = prefs.getString(KEY_CUSTOM_NAME, null).orEmpty()
        val customBaseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, null).orEmpty()
        return DshModelRoute(
            provider = prefs.getString(KEY_PROVIDER, null).orEmpty().ifBlank { DEFAULT_PROVIDER },
            model = prefs.getString(KEY_MODEL, null).orEmpty().ifBlank { DEFAULT_MODEL },
            apiKey = prefs.getString(KEY_API_KEY, null).orEmpty(),
            custom = if (customName.isNotBlank() && customBaseUrl.isNotBlank()) {
                DshCustomRoute(
                    name = customName,
                    api = prefs.getString(KEY_CUSTOM_API, null).orEmpty().ifBlank { DEFAULT_CUSTOM_API },
                    baseUrl = customBaseUrl,
                    contextWindow = prefs.getInt(KEY_CUSTOM_CONTEXT, 0),
                    maxTokens = prefs.getInt(KEY_CUSTOM_MAX_TOKENS, 0),
                    reasoningEfforts = parseEfforts(prefs.getString(KEY_CUSTOM_EFFORTS, null)),
                )
            } else {
                null
            },
        )
    }

    /** The provider name a custom route is declared under, so the session env can carry its key. */
    fun keyEnvFor(route: DshModelRoute): String =
        route.custom?.let { it.name.uppercase().replace(Regex("[^A-Z0-9]"), "_") + "_API_KEY" }
            ?: DshProviderPresets.keyEnvFor(route.provider)

    /**
     * `low=low;high=high` -> the map the harness expects; malformed pairs and levels it does not know are dropped.
     *
     * The keys are not free text: `llm-pi-ai` validates the map against its own THINKING_LEVELS and refuses the
     * whole profile when one key is outside it, which shows up as a harness that will not boot rather than as a
     * bad setting. Keeping the same seven names here means a stored value can never be the cause.
     */
    private fun parseEfforts(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val allowed = setOf("off", "minimal", "low", "medium", "high", "xhigh", "max")
        return raw.split(';').mapNotNull { pair ->
            val level = pair.substringBefore('=', "").trim().lowercase()
            val wire = pair.substringAfter('=', "").trim()
            if (level !in allowed || wire.isBlank()) null else level to wire
        }.toMap()
    }

    companion object {
        private const val PREFS = "dsh_prefs"
        private const val KEY_HOST = "host"
        private const val KEY_FULL_ACCESS = "full_access"
        private const val KEY_IDLE_STOP_MINUTES = "idle_stop_minutes"
        private const val KEY_DISABLED_SERVERS = "disabled_servers"
        private const val KEY_CUSTOM_MCP = "custom_mcp_servers"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_MODEL = "model"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_CUSTOM_NAME = "custom_name"
        private const val KEY_CUSTOM_API = "custom_api"
        private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        private const val KEY_CUSTOM_CONTEXT = "custom_context_window"
        private const val KEY_CUSTOM_MAX_TOKENS = "custom_max_tokens"
        private const val KEY_CUSTOM_EFFORTS = "custom_efforts"
        private const val KEY_REASONING_EFFORT = "reasoning_effort"
        private const val KEY_GLOBAL_MAX_TOKENS = "max_tokens"
        private const val KEY_MODEL_TITLES = "model_titles"
        private const val KEY_WEB = "web"
        private const val KEY_WEB_PORT = "web_port"
        private const val KEY_WEB_PAGE_USED = "web_page_used"
        private const val KEY_KEYS_SET = "keys_set"
        private const val KEY_CUSTOM_KEY_ENVS = "custom_key_envs"
        private const val KEY_PROVIDER_KEY_PREFIX = "provider_key_"

        /** The seven reasoning levels upstream's `DshSettings` exposes. */
        val EFFORT_LEVELS = setOf("", "off", "minimal", "low", "medium", "high", "xhigh", "max")

        /** DSH's own provider; its credentials service picks the key out of the environment. */
        const val DEFAULT_PROVIDER = "deepseek-official"
        const val DEFAULT_MODEL = "deepseek-v4-flash"
        const val DEFAULT_CUSTOM_API = "openai-completions"

        /** Matches upstream: half an hour of no turn closes the harness. */
        const val DEFAULT_IDLE_STOP_MINUTES = 30
    }
}
