package com.example.gemini.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.gemini.data.agent.dsh.DshCustomRoute
import com.example.gemini.data.agent.dsh.DshGuestPaths
import com.example.gemini.data.agent.dsh.DshHostKind
import com.example.gemini.data.agent.dsh.DshMaintenance
import com.example.gemini.data.agent.dsh.DshModelRoute
import com.example.gemini.data.agent.dsh.DshPreferences
import com.example.gemini.data.agent.dsh.DshPlugins
import com.example.gemini.data.agent.dsh.DshSkills
import com.example.gemini.data.agent.dsh.DshProviderProbe
import com.example.gemini.data.local.AgentProvisioner
import kotlinx.coroutines.launch
import com.example.gemini.R

/** The row on Settings → Agents that opens [DshSettingsScreen]. */
@Composable
fun DshSettingsEntryRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { DshPreferences(context) }
    val route by prefs.route.collectAsState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.dsh_settings_title), fontWeight = FontWeight.SemiBold)
            Text(
                if (route.provider.isBlank()) stringResource(R.string.dsh_settings_subtitle)
                else "${route.provider} · ${route.model}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        androidx.compose.material3.IconButton(onClick = onClick) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.dsh_settings_open))
        }
    }
}

/**
 * Everything the harness reads from the app, in one place: the route it answers with, the host it runs on, how wide its
 * sandbox is, and whether the plugin's rows are what the app currently sees.
 *
 * The screen exists because those four were spread across a chat, a web page and a patch file on disk, and the only way
 * to change one was to know which of the three owned it.
 */
@Composable
fun DshSettingsScreen() {
    val context = LocalContext.current
    val prefs = remember { DshPreferences(context) }
    val scope = rememberCoroutineScope()

    val route by prefs.route.collectAsState()
    val host by prefs.host.collectAsState()
    val fullAccess by prefs.fullAccess.collectAsState()
    val statuses = remember { AgentProvisioner.statuses(context) }
    val busy by AgentProvisioner.busy.collectAsState()

    val dshStatus = statuses.firstOrNull { it.label == "dsh" }
    val installed = dshStatus?.installed == true

    var provider by remember(route) { mutableStateOf(route.provider) }
    var baseUrl by remember(route) { mutableStateOf(route.custom?.baseUrl.orEmpty()) }
    var apiType by remember(route) { mutableStateOf(route.custom?.api ?: DshPreferences.DEFAULT_CUSTOM_API) }
    var contextWindow by remember(route) {
        mutableStateOf(route.custom?.contextWindow?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var maxTokens by remember(route) {
        mutableStateOf(route.custom?.maxTokens?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var efforts by remember(route) {
        mutableStateOf(
            route.custom?.reasoningEfforts?.entries
                ?.joinToString("; ") { "${it.key}=${it.value}" }
                .orEmpty()
        )
    }
    var model by remember(route) { mutableStateOf(route.model) }
    var apiKey by remember(route) { mutableStateOf(route.apiKey) }
    var report by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(stringResource(R.string.dsh_settings_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.dsh_settings_intro),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // ── state ───────────────────────────────────────────────────────────
        Card {
            Text(stringResource(R.string.dsh_settings_container), fontWeight = FontWeight.SemiBold)
            Line(stringResource(R.string.setui_dsh_label_harness), if (installed) stringResource(R.string.setui_dsh_installed) + (dshStatus?.version?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") else stringResource(R.string.setui_dsh_not_installed))
            // A version recorded at install time that is not the one this build ships means the container
            // is behind: say it, because nothing else in the app would ever tell the user.
            val installedVersion = remember(installed) { AgentProvisioner.installedDshVersion(context) }
            if (installed && !installedVersion.isNullOrBlank() && installedVersion != AgentProvisioner.DSH_VERSION) {
                Text(
                    stringResource(R.string.dsh_settings_update_available, installedVersion, AgentProvisioner.DSH_VERSION),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.tertiary
                )
                // installAgent clears the marker first, so this is a real re-install, not the no-op the
                // old "install" path would have been while the payload was already on disk.
                FilledTonalButton(
                    onClick = { AgentProvisioner.installAgent(context, "dsh") },
                    enabled = busy == null
                ) { Text(stringResource(R.string.dsh_settings_update_action)) }
            }
            // Rollback without keeping the old 1.1 GB payload: fetch the version from npm instead.
            var targetVersion by remember { mutableStateOf(AgentProvisioner.DSH_VERSION) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = targetVersion,
                    onValueChange = { targetVersion = it },
                    label = { Text(stringResource(R.string.dsh_settings_version_label)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    enabled = busy == null && targetVersion.isNotBlank(),
                    onClick = {
                        report = "Installing dsh ${targetVersion.trim()}…"
                        AgentProvisioner.installDshVersion(context, targetVersion)
                    }
                ) { Text(stringResource(R.string.dsh_settings_version_action)) }
            }
            Line(stringResource(R.string.dsh_settings_payload), DshGuestPaths.DSH_PAYLOAD)
            Line(stringResource(R.string.dsh_settings_workspace), DshGuestPaths.SHARED_WORKSPACE)
            Line(stringResource(R.string.setui_dsh_label_profiles), "${DshGuestPaths.DSH_HOME}/profiles/{sdk,web}")
            if (!installed) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { AgentProvisioner.installAgent(context, "dsh") },
                    enabled = busy == null
                ) { Text(if (busy == null) stringResource(R.string.dsh_settings_install) else stringResource(R.string.dsh_settings_installing)) }
            }
        }

        // ── route ───────────────────────────────────────────────────────────
        Card {
            Text(stringResource(R.string.dsh_settings_route), fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.dsh_settings_route_hint),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = provider,
                onValueChange = { provider = it },
                label = { Text(stringResource(R.string.dsh_settings_provider)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text(stringResource(R.string.dsh_settings_model)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text(stringResource(R.string.dsh_settings_base_url)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (baseUrl.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = contextWindow,
                        onValueChange = { contextWindow = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.dsh_settings_context_window), fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxTokens,
                        onValueChange = { maxTokens = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.dsh_settings_max_tokens), fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = efforts,
                    onValueChange = { efforts = it },
                    label = { Text(stringResource(R.string.dsh_settings_efforts), fontSize = 10.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "openai-completions" to "OpenAI chat",
                        "openai-responses" to "OpenAI Responses",
                        "anthropic-messages" to "Anthropic",
                    ).forEach { (api, label) ->
                        FilterChip(
                            selected = apiType == api,
                            onClick = { apiType = api },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text(stringResource(R.string.dsh_settings_api_key)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    // A base URL turns the route into a custom provider: the host writes it into the sdk
                    // profile patch and the key is passed per session through the environment DSH reads.
                    val custom = baseUrl.trim().takeIf { it.isNotBlank() }?.let {
                        DshCustomRoute(
                            name = provider.trim().ifBlank { "custom" },
                            api = apiType,
                            baseUrl = it,
                            contextWindow = contextWindow.toIntOrNull() ?: 0,
                            maxTokens = maxTokens.toIntOrNull() ?: 0,
                            reasoningEfforts = parseEfforts(efforts),
                        )
                    }
                    prefs.setRoute(DshModelRoute(provider.trim(), model.trim(), apiKey.trim(), custom))
                    val def = context.getString(R.string.setui_dsh_harness_default)
                    report = context.getString(R.string.setui_dsh_route_saved, provider.trim().ifBlank { def }, model.trim())
                }) { Text(stringResource(R.string.dsh_settings_save_route)) }
                FilledTonalButton(
                    // The probe asks <base>/models, which only OpenAI-shaped endpoints answer.
                    enabled = baseUrl.isNotBlank() && apiType.startsWith("openai") && busy == null && testing == null,
                    onClick = {
                        testing = "…"
                        scope.launch {
                            val result = DshProviderProbe.test(baseUrl, apiKey)
                            testing = null
                            report = if (result.ok) {
                                context.getString(R.string.dsh_settings_test_ok, result.status, result.latencyMs, result.modelCount)
                            } else {
                                context.getString(R.string.dsh_settings_test_failed, result.status, result.error.orEmpty())
                            }
                        }
                    }
                ) { Text(testing ?: stringResource(R.string.dsh_settings_test)) }
                FilledTonalButton(onClick = {
                    provider = route.provider
                    model = route.model
                    apiKey = route.apiKey
                    baseUrl = route.custom?.baseUrl.orEmpty()
                    apiType = route.custom?.api ?: DshPreferences.DEFAULT_CUSTOM_API
                    contextWindow = route.custom?.contextWindow?.takeIf { it > 0 }?.toString().orEmpty()
                    maxTokens = route.custom?.maxTokens?.takeIf { it > 0 }?.toString().orEmpty()
                    efforts = route.custom?.reasoningEfforts?.entries
                        ?.joinToString("; ") { "${it.key}=${it.value}" }.orEmpty()
                }) { Text(stringResource(R.string.dsh_settings_reset)) }
            }
            val customRoute = route.custom
            if (customRoute != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.setui_dsh_custom_endpoint, customRoute.name, customRoute.baseUrl),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ── host and sandbox ────────────────────────────────────────────────
        Card {
            Text(stringResource(R.string.dsh_settings_how), fontWeight = FontWeight.SemiBold)
            Toggle(
                title = stringResource(R.string.dsh_settings_bridge_host),
                subtitle = if (host == DshHostKind.BRIDGE) stringResource(R.string.dsh_settings_bridge_on) else stringResource(R.string.dsh_settings_bridge_off),
                checked = host == DshHostKind.BRIDGE,
                onChange = { prefs.setHost(if (it) DshHostKind.BRIDGE else DshHostKind.PROOT) }
            )
            if (host == DshHostKind.BRIDGE) {
                Text(
                    stringResource(R.string.dsh_settings_bridge_unsupported),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val idleStop by prefs.idleStopMinutes.collectAsState()
            Toggle(
                title = stringResource(R.string.dsh_settings_idle_stop),
                subtitle = if (idleStop > 0) stringResource(R.string.dsh_settings_idle_stop_on, idleStop)
                else stringResource(R.string.dsh_settings_idle_stop_off),
                checked = idleStop > 0,
                onChange = {
                    prefs.setIdleStopMinutes(if (it) DshPreferences.DEFAULT_IDLE_STOP_MINUTES else 0)
                }
            )
            Toggle(
                title = stringResource(R.string.dsh_settings_full_access),
                subtitle = if (fullAccess) stringResource(R.string.dsh_settings_full_on)
                else stringResource(R.string.dsh_settings_full_off),
                checked = fullAccess,
                onChange = { prefs.setFullAccess(it) }
            )
        }

        // ── plugin bundles ──────────────────────────────────────────────────
        Card {
            Text(stringResource(R.string.dsh_settings_plugins_title), fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.dsh_settings_plugins_hint),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            var bundles by remember { mutableStateOf(DshPlugins.bundles(context)) }
            if (bundles.isEmpty()) {
                Text(stringResource(R.string.dsh_settings_plugins_empty), fontSize = 12.sp)
            }
            bundles.forEach { bundle ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        bundle.name.removePrefix("@deepseek-ai/"),
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = bundle.enabled,
                        onCheckedChange = { enabled ->
                            report = DshPlugins.setEnabled(context, bundle.name, enabled)
                            bundles = DshPlugins.bundles(context)
                        }
                    )
                }
            }
            // Installing goes through the harness's own `dsh plugin` command, so the result is what
            // its plugin page would produce; the app only supplies the package spec.
            var pluginSpec by remember { mutableStateOf("") }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = pluginSpec,
                onValueChange = { pluginSpec = it },
                label = { Text(stringResource(R.string.dsh_settings_plugin_spec)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    enabled = busy == null && pluginSpec.isNotBlank(),
                    onClick = {
                        report = "Installing $pluginSpec…"
                        AgentProvisioner.runDshPlugin(context, "add", pluginSpec)
                        pluginSpec = ""
                        bundles = DshPlugins.bundles(context)
                    }
                ) { Text(stringResource(R.string.dsh_settings_plugin_add), fontSize = 12.sp) }
                FilledTonalButton(
                    enabled = busy == null && pluginSpec.isNotBlank(),
                    onClick = {
                        report = "Removing $pluginSpec…"
                        AgentProvisioner.runDshPlugin(context, "remove", pluginSpec)
                        pluginSpec = ""
                        bundles = DshPlugins.bundles(context)
                    }
                ) { Text(stringResource(R.string.dsh_settings_plugin_remove), fontSize = 12.sp) }
            }
        }

        Card {
            Text(stringResource(R.string.dsh_skills_title), fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.dsh_skills_hint),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val skills = remember { DshSkills.list(context) }
            if (skills.isEmpty()) {
                Text(stringResource(R.string.dsh_skills_empty), fontSize = 12.sp)
            }
            skills.take(20).forEach { skill ->
                Text(skill.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                if (skill.description.isNotBlank()) {
                    Text(
                        skill.description.take(140),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        DshSessionsCard(context) { report = it }

        // ── MCP servers ─────────────────────────────────────────────────────
        Card {
            Text(stringResource(R.string.dsh_settings_mcp_title), fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.dsh_settings_mcp_hint),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            var disabledServers by remember { mutableStateOf(prefs.disabledServers()) }
            listOf(
                "antigem" to "AntiGem",
                "browser" to "Browser",
                "terminal" to "Terminal",
                "google_flow" to "Google Flow",
                "custom_plugin_developer" to "Plugin developer",
                "android_automation" to "Android automation",
                "notes" to "Notes",
                "theme" to "Theme",
            ).forEach { (id, label) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = id !in disabledServers,
                        onCheckedChange = { enabled ->
                            prefs.setServerEnabled(id, enabled)
                            disabledServers = prefs.disabledServers()
                            report = DshMaintenance.rewriteRows(context)
                        }
                    )
                }
            }
        }

        // ── plugin ──────────────────────────────────────────────────────────
        Card {
            Text(stringResource(R.string.dsh_settings_plugin), fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.dsh_settings_plugin_hint),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            val pluginDir = DshMaintenance.pluginDir(context)
            Line(stringResource(R.string.dsh_settings_bundle), if (pluginDir.isDirectory) stringResource(R.string.dsh_settings_installed) else stringResource(R.string.dsh_settings_not_installed))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { report = DshMaintenance.rewriteRows(context) }) { Text(stringResource(R.string.dsh_settings_rewrite)) }
                FilledTonalButton(onClick = {
                    scope.launch {
                        val removed = DshMaintenance.pruneEmptySessions(context)
                        report = if (removed == 0) context.getString(R.string.dsh_settings_no_empty)
                        else context.getString(R.string.dsh_settings_removed, removed)
                    }
                }) { Text(stringResource(R.string.dsh_settings_clear_empty)) }
            }
        }

        report?.let {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(it, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(12.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(92.dp))
        Text(value, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** `low=low; high=high` -> the map DSH validates; unknown levels and empty wire values are dropped. */
private fun parseEfforts(raw: String): Map<String, String> {
    val allowed = setOf("minimal", "low", "medium", "high", "xhigh", "max")
    return raw.split(';', ',')
        .mapNotNull { pair ->
            val level = pair.substringBefore('=', "").trim().lowercase()
            val wire = pair.substringAfter('=', "").trim()
            if (level !in allowed || wire.isEmpty()) null else level to wire
        }
        .toMap()
}

/**
 * The chats the harness keeps on disk, with the three operations that need no harness process:
 * rename, archive and delete. They edit the same files the web page reads, so the two surfaces stay
 * in agreement.
 */
@Composable
private fun DshSessionsCard(context: android.content.Context, onReport: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var sessions by remember { mutableStateOf<List<com.example.gemini.data.agent.dsh.DshDiskSessions.DiskSession>>(emptyList()) }
    var archived by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var renaming by remember { mutableStateOf<com.example.gemini.data.agent.dsh.DshDiskSessions.DiskSession?>(null) }
    var deleting by remember { mutableStateOf<com.example.gemini.data.agent.dsh.DshDiskSessions.DiskSession?>(null) }
    var newTitle by remember { mutableStateOf("") }

    fun refresh() {
        scope.launch {
            sessions = runCatching { com.example.gemini.data.agent.dsh.DshDiskSessions.list(context) }
                .getOrDefault(emptyList())
            archived = com.example.gemini.data.agent.dsh.DshMaintenance.archivedSessionIds(context)
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh() }

    Card {
        Text(stringResource(R.string.dsh_sessions_title), fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.dsh_sessions_hint),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (loading) {
            Text(stringResource(R.string.dsh_sessions_loading), fontSize = 12.sp)
        } else if (sessions.isEmpty()) {
            Text(stringResource(R.string.dsh_sessions_empty), fontSize = 12.sp)
        }
        sessions.sortedByDescending { it.updatedAt }.take(20).forEach { session ->
            val title = session.title ?: session.id.take(8)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    (if (session.id in archived) "📦 " else "") + title,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    newTitle = session.title.orEmpty()
                    renaming = session
                }) { Text(stringResource(R.string.dsh_sessions_rename), fontSize = 11.sp) }
                TextButton(onClick = {
                    val nowArchived = session.id !in archived
                    val ok = com.example.gemini.data.agent.dsh.DshMaintenance.archiveSession(context, session.id, nowArchived)
                    onReport(
                        if (ok) context.getString(if (nowArchived) R.string.dsh_sessions_archived else R.string.dsh_sessions_unarchived)
                        else context.getString(R.string.dsh_sessions_failed)
                    )
                    refresh()
                }) {
                    Text(
                        stringResource(if (session.id in archived) R.string.dsh_sessions_unarchive else R.string.dsh_sessions_archive),
                        fontSize = 11.sp
                    )
                }
                TextButton(onClick = { deleting = session }) {
                    Text(stringResource(R.string.dsh_sessions_delete), fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    renaming?.let { session ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.dsh_sessions_rename)) },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.dsh_sessions_new_title)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val ok = com.example.gemini.data.agent.dsh.DshMaintenance.renameSession(
                        context, session.id, newTitle.trim()
                    )
                    onReport(
                        if (ok) context.getString(R.string.dsh_sessions_renamed)
                        else context.getString(R.string.dsh_sessions_failed)
                    )
                    renaming = null
                    refresh()
                }) { Text(stringResource(R.string.dsh_sessions_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.dsh_settings_reset)) } }
        )
    }

    deleting?.let { session ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.dsh_sessions_delete)) },
            text = { Text(stringResource(R.string.dsh_sessions_delete_confirm, session.title ?: session.id.take(8))) },
            confirmButton = {
                TextButton(onClick = {
                    val ok = com.example.gemini.data.agent.dsh.DshMaintenance.deleteSession(context, session.id)
                    onReport(
                        if (ok) context.getString(R.string.dsh_sessions_deleted)
                        else context.getString(R.string.dsh_sessions_failed)
                    )
                    deleting = null
                    refresh()
                }) { Text(stringResource(R.string.dsh_sessions_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.dsh_settings_reset)) } }
        )
    }
}
