package com.example.gemini.ui.dsh

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.agent.dsh.DshGuestEnvironment
import com.example.gemini.data.agent.dsh.DshMaintenance
import com.example.gemini.data.agent.dsh.DshMcpServer
import com.example.gemini.data.agent.dsh.DshPreferences
import com.example.gemini.data.agent.dsh.DshProfilePatch
import com.example.gemini.theme.AppColors
import com.example.gemini.theme.ClaudeTerracotta
import com.example.gemini.theme.GeminiBlue
import com.example.gemini.theme.GeminiPurple
import com.example.gemini.theme.QuotaGreen
import com.example.gemini.ui.claude.ClaudeCard
import com.example.gemini.ui.components.AppToastHelper
import com.example.gemini.ui.components.ChatToastType
import com.example.gemini.ui.components.DshAccent
import com.example.gemini.ui.settings.McpPresetTile
import com.example.gemini.ui.settings.WebViewExtensionMcpPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** dsh's transports (the bridge's McpServer.Transport). */
private const val DSH_MCP_STDIO = "stdio"
private const val DSH_MCP_HTTP = "streamable-http"

/** The bridge's server name rule (pkg/dsh/config.go mcpNameRe). */
private val DSH_MCP_NAME = Regex("^[A-Za-z0-9_-]{1,32}$")

/** A server being added or edited: remote (URL + headers) or local (a command dsh starts on the server). */
private data class DshMcpDraft(
    val name: String = "",
    val remote: Boolean = true,
    val url: String = "",
    val headers: String = "",
    val command: String = "",
    val env: String = "",
    val cwd: String = "",
    val disabled: Boolean = false,
    val isNew: Boolean = true
)

/**
 * A quick preset: [serverId] switches on one of the servers the app mounts itself, [draft] opens the
 * server dialog prefilled, [pickPlugin] opens the installed-plugin picker. A preset with none of the
 * three needs upstream's config endpoint, which this bridge does not serve: it is shown as unavailable
 * rather than pretending a tile added something.
 */
private class DshMcpPreset(
    val name: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val serverId: String? = null,
    val draft: DshMcpDraft? = null,
    val pickPlugin: Boolean = false,
)

/** One row of the list: a bridge server the profile patch declares, or a server the user added. */
private data class DshMcpEntry(
    val name: String,
    val detail: String,
    val kind: String,
    val enabled: Boolean,
    /** False when the server cannot answer on this device right now (e.g. accessibility not granted). */
    val available: Boolean = true,
    val custom: DshMcpServer? = null,
)

private fun dshHeaderLines(map: Map<String, String>) = map.entries.joinToString("\n") { "${it.key}: ${it.value}" }

private fun dshEnvLines(map: Map<String, String>) = map.entries.joinToString("\n") { "${it.key}=${it.value}" }

/** "Name: value" / "NAME=value" lines → map (blank lines and lines without [sep] skipped). */
private fun parseDshPairs(text: String, sep: Char): Map<String, String> =
    text.lines().map { it.trim() }.filter { it.isNotEmpty() && it.contains(sep) }
        .associate { it.substringBefore(sep).trim() to it.substringAfter(sep).trim() }

/** A command line → its words (quotes keep spaces together). */
private fun splitDshCommand(text: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var quote: Char? = null
    for (c in text.trim()) {
        when {
            quote != null && c == quote -> quote = null
            quote == null && (c == '"' || c == '\'') -> quote = c
            quote == null && c.isWhitespace() -> if (cur.isNotEmpty()) { out.add(cur.toString()); cur.setLength(0) }
            else -> cur.append(c)
        }
    }
    if (cur.isNotEmpty()) out.add(cur.toString())
    return out
}

/** Words → a command line [splitDshCommand] reads back the same. */
private fun joinDshCommand(words: List<String>): String = words.filter { it.isNotEmpty() }.joinToString(" ") { w ->
    when {
        w.contains('"') -> "'$w'"
        w.contains('\'') || w.any { it.isWhitespace() } -> "\"$w\""
        else -> w
    }
}

private fun DshMcpServer.toDraft(): DshMcpDraft =
    if (transport == DSH_MCP_STDIO) DshMcpDraft(
        name = name, remote = false,
        command = joinDshCommand(listOf(command) + args),
        env = dshEnvLines(env), cwd = cwd, disabled = disabled, isNew = false
    ) else DshMcpDraft(
        name = name, url = url, headers = dshHeaderLines(headers), disabled = disabled, isNew = false
    )

private fun DshMcpDraft.toServer(): DshMcpServer {
    val n = name.trim()
    if (remote) {
        return DshMcpServer(name = n, transport = DSH_MCP_HTTP, url = url.trim(), headers = parseDshPairs(headers, ':'), disabled = disabled)
    }
    val words = splitDshCommand(command)
    return DshMcpServer(
        name = n, transport = DSH_MCP_STDIO,
        command = words.firstOrNull().orEmpty(), args = words.drop(1),
        env = parseDshPairs(env, '='), cwd = cwd.trim(), disabled = disabled
    )
}

/** The bridge's checks (pkg/dsh/config.go validateMcp): the error it would give for [list], or null. */
private fun validateDshMcp(list: List<DshMcpServer>): String? {
    val seen = HashSet<String>()
    for (s in list) {
        if (!DSH_MCP_NAME.matches(s.name)) return DshL.dsh.mcp.mcpServerNamesMayOnlyUse(s.name)
        if (!seen.add(s.name)) return DshL.dsh.mcp.twoMcpServersAreNamedName(s.name)
        when (s.transport) {
            DSH_MCP_STDIO -> if (s.command.isBlank()) return DshL.dsh.mcp.mcpServerNameNeedsACommand(s.name)
            DSH_MCP_HTTP -> if (!s.url.startsWith("http://") && !s.url.startsWith("https://")) return "MCP server ${s.name} needs an http(s) URL"
            else -> return DshL.dsh.mcp.mcpServerNameTransportMustBe(s.name)
        }
    }
    return null
}

/**
 * Settings → DeepSeek Harness → MCP servers: the servers the app mounts into every dsh chat (on / off,
 * edit, remove) plus adding a remote or local one.
 *
 * Everything here is the app's own store, not the bridge's config endpoint (`/api/dsh/config`), which this
 * fork does not implement: the switches are [DshPreferences.disabledServers], the user's extra servers are
 * kept in the same preferences, and both are written as `antigem-mcp-*` rows into
 * `profiles/sdk/cordis.patch.yml` and `profiles/web/cordis.patch.yml` by [DshMaintenance.rewriteRows].
 * That works with no bridge request at all; only the URL of a bridge-served row depends on the port the
 * bridge is actually listening on, so the page asks for a live port and never writes a guessed one.
 */
@Composable
fun DshMcpPage(ctl: DshSettingsController, onOpenRea: () -> Unit = {}, onOpenReaGroups: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { DshPreferences(context) }
    val scope = rememberCoroutineScope()
    val bridgeRestart by ctl.settings.restartPending.collectAsState()

    var disabled by remember { mutableStateOf(prefs.disabledServers()) }
    var custom by remember { mutableStateOf(prefs.customMcpServers()) }
    var enabledNow by remember { mutableStateOf(emptySet<String>()) }
    var livePort by remember { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<String?>(null) }
    var localRestart by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<DshMcpDraft?>(null) }
    var choosePlugin by remember { mutableStateOf(false) }
    var toRemove by remember { mutableStateOf<DshMcpEntry?>(null) }

    suspend fun reload() {
        loading = true
        withContext(Dispatchers.IO) {
            disabled = prefs.disabledServers()
            custom = prefs.customMcpServers()
            // What the writer would actually emit: a server the accessibility service does not allow is not
            // "on", even when the user never turned it off.
            enabledNow = runCatching { DshGuestEnvironment.enabledServers(context) }.getOrDefault(emptySet())
            livePort = DshMaintenance.liveBridgePort()
        }
        loading = false
    }
    LaunchedEffect(Unit) { reload() }

    /** Writes both profile patches from the current preferences; no network, no bridge config endpoint. */
    fun afterChange(forName: String) {
        busy = forName
        scope.launch(Dispatchers.IO) {
            // Probe again: the bridge can go away while the page is open, and a captured port would then
            // be written into both profiles as a dead URL.
            val port = DshMaintenance.liveBridgePort()
            val message = if (port == null) {
                "Saved. The rows are written when the bridge is listening."
            } else {
                DshMaintenance.rewriteRows(context, port)
            }
            withContext(Dispatchers.Main) {
                livePort = port
                if (port != null) localRestart = true
                report = message
                busy = null
            }
        }
    }

    /** Saves the whole custom list (replacing [replaces] when set) and rewrites the rows. */
    fun setCustom(list: List<DshMcpServer>, forName: String, done: (String?) -> Unit = {}) {
        scope.launch(Dispatchers.IO) {
            prefs.setCustomMcpServers(list)
            val port = DshMaintenance.liveBridgePort()
            val message = if (port == null) {
                "Saved. The rows are written when the bridge is listening."
            } else {
                DshMaintenance.rewriteRows(context, port)
            }
            withContext(Dispatchers.Main) {
                custom = list
                livePort = port
                if (port != null) localRestart = true
                report = message
                done(null)
            }
        }
    }

    fun setCustomEnabled(server: DshMcpServer, on: Boolean) {
        setCustom(custom.map { if (it.name == server.name) it.copy(disabled = !on) else it }, server.name)
    }

    fun setServerEnabled(name: String, on: Boolean) {
        prefs.setServerEnabled(name, on)
        disabled = prefs.disabledServers()
        // Ask the writer's own rule again: accessibility-gated servers are not "on" just because the
        // preference says so.
        enabledNow = runCatching { DshGuestEnvironment.enabledServers(context) }.getOrDefault(enabledNow)
        afterChange(name)
        AppToastHelper.showToast(
            if (on) DshL.dsh.mcp.nameTurnedOn(name) else DshL.dsh.mcp.nameTurnedOff(name),
            ChatToastType.SUCCESS
        )
    }

    val deviceId = remember(context) {
        runCatching { android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID) }.getOrNull().orEmpty()
    }
    val deviceHeaders = if (deviceId.isNotBlank()) mapOf("X-Device-Id" to deviceId) else emptyMap()

    val presets = listOf(
        DshMcpPreset(DshL.common.customPluginMcp, DshL.common.pickAnInstalledPlugin, Icons.Outlined.Extension, ClaudeTerracotta, pickPlugin = true),
        DshMcpPreset(DshL.common.pluginDeveloper, DshL.codex.mcp.buildTestAntigemPlugins, Icons.Outlined.DeveloperMode, GeminiPurple, serverId = "custom_plugin_developer"),
        DshMcpPreset(DshL.common.browser, DshL.common.controlTheInAppBrowser, Icons.Outlined.Language, GeminiBlue, serverId = "browser"),
        DshMcpPreset(DshL.common.terminal, DshL.codex.mcp.runCommandsInTheTerminal, Icons.Outlined.Terminal, QuotaGreen, serverId = "terminal"),
        DshMcpPreset(DshL.codex.mcp.android, DshL.codex.mcp.tapTypeReadThisPhone, Icons.Outlined.PhoneAndroid, AppColors.accentTeal, serverId = "android_automation"),
        DshMcpPreset(DshL.common.notesToDos, DshL.codex.mcp.readEditYourNotes, Icons.Outlined.EditNote, AppColors.warning, serverId = "notes"),
        DshMcpPreset(DshL.common.theme, DshL.codex.mcp.createSwitchAppThemes, Icons.Outlined.Palette, AppColors.accentAlt, serverId = "theme"),
        DshMcpPreset(DshL.common.stitch, DshL.codex.mcp.googleStitchUiDesignApiKey, Icons.Outlined.Palette, AppColors.accentPink,
            draft = DshMcpDraft(name = "stitch", url = "https://stitch.googleapis.com/mcp", headers = "X-Goog-Api-Key: ")),
        DshMcpPreset(DshL.codex.mcp.customServer, DshL.codex.mcp.anyRemoteHttpOrLocalCommand, Icons.Outlined.Add, DshAccent, draft = DshMcpDraft())
    )
    if (choosePlugin) WebViewExtensionMcpPicker(onDismiss = { choosePlugin = false }) { extension ->
        val m = com.example.gemini.ui.browser.BrowserExtensionManager.instance
        draft = DshMcpDraft(name = m.mcpServerName(extension.id), url = m.mcpUrl(extension.id), headers = dshHeaderLines(deviceHeaders))
        choosePlugin = false
    }

    val entries = DshProfilePatch.LOCAL_MCP_SERVERS.map { server ->
        val on = server.name in enabledNow
        val off = server.name in disabled
        DshMcpEntry(
            name = server.name,
            detail = if (livePort != null) "http://127.0.0.1:$livePort${server.path}" else "Bridge not running: no port to write",
            kind = DshL.codex.mcp.remoteHttp,
            enabled = on,
            // Neither on nor switched off: the device does not let it answer (accessibility service).
            available = on || off,
        )
    } + custom.map { server ->
        DshMcpEntry(
            name = server.name,
            detail = if (server.transport == DSH_MCP_STDIO) joinDshCommand(listOf(server.command) + server.args) else server.url,
            kind = if (server.transport == DSH_MCP_STDIO) DshL.codex.mcp.localCommand else DshL.codex.mcp.remoteHttp,
            enabled = !server.disabled,
            custom = server,
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(DshL.dsh.mcp.toolsDeepseekHarnessCanCall, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        DshL.dsh.mcp.serversAddedHereAreMountedInto,
                        fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = DshAccent)
                else IconButton(onClick = { scope.launch { reload() } }) { Icon(Icons.Outlined.Refresh, DshL.common.refresh) }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                DshL.common.quickPresets, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                modifier = Modifier.searchableSetting(
                    com.example.gemini.ui.settings.SettingsSection.DSH, DshL.common.quickPresets, keywords = "add mcp server browser terminal", page = "MCP"
                )
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p ->
                            val on = p.serverId != null && p.serverId in enabledNow
                            val handled = p.serverId != null || p.draft != null || p.pickPlugin
                            McpPresetTile(
                                name = p.name,
                                subtitle = if (handled) p.subtitle else "${p.subtitle} - not served by this app's bridge",
                                icon = p.icon, accent = p.accent,
                                added = on, addedLabel = DshL.common.added,
                                enabled = !loading && busy == null && !on && handled,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            ) {
                                when {
                                    p.serverId != null -> setServerEnabled(p.serverId, true)
                                    p.pickPlugin -> choosePlugin = true
                                    else -> draft = p.draft?.copy()
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        ClaudeCard {
            Text(DshL.codex.mcp.serversCount(entries.size), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            if (!loading && livePort == null) {
                Text(
                    "The bridge is not running, so the harness has no server to call. Start the app's bridge and refresh.",
                    fontSize = 11.5.sp, color = AppColors.warning, modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (bridgeRestart || localRestart) {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, tint = AppColors.warning, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(DshL.dsh.mcp.appliesWhenDeepseekHarnessRestartsIt, fontSize = 11.5.sp, color = AppColors.warning)
                }
            }
            report?.let { Text(it, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), modifier = Modifier.padding(top = 4.dp)) }
            entries.forEachIndexed { i, srv ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                val offColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Hub, null, tint = if (srv.enabled) DshAccent else offColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(srv.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (srv.detail.isNotBlank()) {
                            Text(srv.detail, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = offColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(srv.kind, fontSize = 11.sp, color = if (srv.enabled) DshAccent else offColor)
                        if (!srv.available) {
                            Text("Unavailable on this device (the accessibility service is off)", fontSize = 10.5.sp, color = offColor)
                        } else if (!srv.enabled) {
                            Text(DshL.dsh.mcp.offNoChatGetsItsTools, fontSize = 10.5.sp, color = offColor)
                        }
                    }
                    if (busy == srv.name) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = DshAccent)
                    else Switch(
                        checked = srv.enabled,
                        onCheckedChange = { on ->
                            val c = srv.custom
                            if (c != null) setCustomEnabled(c, on) else setServerEnabled(srv.name, on)
                        },
                        enabled = busy == null,
                        colors = SwitchDefaults.colors(checkedTrackColor = DshAccent),
                        modifier = Modifier.semantics { contentDescription = srv.name }
                    )
                    // The bridge's own rows are generated: there is no URL to edit that the next rewrite
                    // would not undo. Only the user's servers are editable.
                    if (srv.custom != null) {
                        TextButton(onClick = { draft = srv.custom.toDraft() }, enabled = busy == null) { Text(DshL.common.edit) }
                        IconButton(onClick = { toRemove = srv }, enabled = busy == null) {
                            Icon(Icons.Outlined.Delete, DshL.common.remove, tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    toRemove?.let { entry ->
        val server = entry.custom
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("Remove ${entry.name}?", fontWeight = FontWeight.Bold) },
            text = { Text(DshL.dsh.mcp.deepseekHarnessChatsWillNoLonger) },
            confirmButton = {
                TextButton(onClick = {
                    toRemove = null
                    if (server != null) setCustom(custom.filter { it.name != server.name }, server.name)
                }) { Text(DshL.common.remove, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text(DshL.common.cancel) } }
        )
    }

    draft?.let { d ->
        DshMcpServerDialog(
            d,
            takenNames = (DshProfilePatch.LOCAL_MCP_SERVERS.map { it.name } + custom.map { it.name }).toSet(),
            onDismiss = { draft = null }
        ) { saved, done ->
            val server = if (saved.isNew) saved.toServer() else saved.toServer().copy(disabled = d.disabled)
            val list = if (saved.isNew) custom + server else custom.map { if (it.name == d.name) server else it }
            val invalid = validateDshMcp(list)
            if (invalid != null) {
                done(invalid)
                return@DshMcpServerDialog
            }
            busy = server.name
            setCustom(list, server.name) { err ->
                busy = null
                if (err == null) {
                    draft = null
                    AppToastHelper.showToast("${server.name} saved", ChatToastType.SUCCESS)
                }
                done(err)
            }
        }
    }
}

@Composable
private fun DshMcpServerDialog(
    initial: DshMcpDraft,
    takenNames: Set<String>,
    onDismiss: () -> Unit,
    onSave: (DshMcpDraft, (String?) -> Unit) -> Unit
) {
    var d by remember { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val name = d.name.trim()
    val nameTaken = initial.isNew && name in takenNames
    val nameBad = name.isNotEmpty() && !DSH_MCP_NAME.matches(name)
    val url = d.url.trim()
    val urlOk = url.startsWith("http://") || url.startsWith("https://")
    val ok = name.isNotEmpty() && !nameTaken && !nameBad && if (d.remote) urlOk else splitDshCommand(d.command).isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.isNew) DshL.codex.mcp.addAnMcpServer else DshL.codex.mcp.editName(initial.name), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    d.name, { d = d.copy(name = it) }, label = { Text(DshL.common.name) }, singleLine = true, enabled = initial.isNew,
                    isError = nameTaken || nameBad, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text(if (nameTaken) DshL.dsh.mcp.anotherServerHasThisName else DshL.dsh.mcp.lettersDigitsAndUpTo32) }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = d.remote, onClick = { d = d.copy(remote = true) }, label = { Text(DshL.codex.mcp.remoteHttp) })
                    FilterChip(selected = !d.remote, onClick = { d = d.copy(remote = false) }, label = { Text(DshL.codex.mcp.localCommand) })
                }
                Spacer(Modifier.height(4.dp))
                if (d.remote) {
                    OutlinedTextField(
                        d.url, { d = d.copy(url = it) }, label = { Text(DshL.common.url) }, singleLine = true,
                        isError = url.isNotEmpty() && !urlOk, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://example.com/mcp") }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        d.headers, { d = d.copy(headers = it) }, label = { Text(DshL.codex.mcp.headersOnePerLineNameValue) },
                        minLines = 2, modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        d.command, { d = d.copy(command = it) }, label = { Text(DshL.common.command) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("npx -y @modelcontextprotocol/server-filesystem ~/projects") }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        d.env, { d = d.copy(env = it) }, label = { Text("Environment (one per line, NAME=value)") },
                        minLines = 2, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        d.cwd, { d = d.copy(cwd = it) }, label = { Text(DshL.dsh.mcp.workingFolderOptional) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        DshL.dsh.mcp.itRunsOnTheServerWhere,
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
                saveError?.let {
                    Text(DshL.codex.mcp.couldNotSaveMessage(it), fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    saving = true
                    saveError = null
                    onSave(d) { err ->
                        saving = false
                        saveError = err
                    }
                },
                enabled = ok && !saving
            ) { Text(if (saving) DshL.common.saving else DshL.common.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(DshL.common.cancel) } }
    )
}
