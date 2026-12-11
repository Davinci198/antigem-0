package com.example.gemini.ui.dsh

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.agent.dsh.DshApprovals
import com.example.gemini.data.agent.dsh.DshGuestEnvironment
import com.example.gemini.data.agent.dsh.DshPreferences
import com.example.gemini.data.agent.dsh.DshWebLink
import com.example.gemini.data.agent.dsh.DshWebServer
import com.example.gemini.data.local.AgentProvisioner
import com.example.gemini.theme.AppColors
import com.example.gemini.ui.browser.BrowserSessionManager
import com.example.gemini.ui.chat.ChatViewModelHolder
import com.example.gemini.ui.claude.ClaudeCard
import com.example.gemini.ui.claude.PickerOption
import com.example.gemini.ui.components.AppToastHelper
import com.example.gemini.ui.components.ChatToastType
import com.example.gemini.ui.components.DshAccent
import com.example.gemini.ui.settings.SettingsRowItem
import com.example.gemini.ui.settings.SettingsRowList
import kotlinx.coroutines.launch

/** The pages of Settings → DeepSeek Harness (each opens from its row list). */
enum class DshSettingsPage(private val titleText: () -> String, private val subtitleText: () -> String) {
    SERVER({ DshL.dsh.settings.installServer }, { DshL.dsh.settings.installUpdateOrRemoveDshStart }),
    PROVIDERS({ DshL.dsh.settings.providersModels }, { DshL.dsh.settings.apiKeysYourOwnEndpointsThe }),
    MCP({ DshL.dsh.settings.mcpServers }, { DshL.dsh.settings.toolsEveryDeepseekHarnessChatCan }),
    PLUGINS({ DshL.dsh.settings.plugins }, { DshL.dsh.settings.dshsOwnPluginsFromNpmOr }),
    SKILLS({ DshL.dsh.settings.skillsTitle }, { DshL.dsh.settings.skillsSubtitle }),
    BROWSER({ DshL.dsh.settings.browserAccess }, { DshL.dsh.settings.dshsWebPageForTheSame }),
    PERMISSIONS({ DshL.dsh.settings.permissions }, { DshL.dsh.settings.whatDshMayDoOnThis });
    val title: String get() = titleText()
    val subtitle: String get() = subtitleText()
}

/**
 * Settings → DeepSeek Harness: one row per page, each with its current state.
 *
 * This is the row list of the upstream screen (same order, icons, trailing value and status dot). [extraRows] is where
 * the fork puts what upstream does not have (its saved-chat and host pages) so nothing the fork had is lost.
 */
/**
 * What the fork knows without the bridge (its own install, web server and profile mirror). The bridge's /api/dsh
 * config routes are not served by this fork's bridge, so the rows fall back to these instead of showing nothing.
 */
data class DshLocalSnapshot(
    val version: String? = null,
    val running: Boolean = false,
    val keyCount: Int = 0,
    val web: Boolean = false
)

@Composable
fun DshSettingsGroup(
    ctl: DshSettingsController,
    cardBg: Color,
    onOpen: (DshSettingsPage) -> Unit,
    extraRows: List<SettingsRowItem> = emptyList(),
    local: DshLocalSnapshot? = null
) {
    val state by ctl.state.collectAsState()
    val status by ctl.status.collectAsState()
    val config by ctl.settings.config.collectAsState()
    val approvals by ctl.approvals.collectAsState()
    // The MCP row counts the store the page itself writes: /api/dsh/config is not served by this
    // fork's bridge, so reading the count from it showed nothing however many servers were on.
    val context = LocalContext.current
    val mcpOn = remember {
        val prefs = DshPreferences(context)
        DshGuestEnvironment.enabledServers(context).size + prefs.customMcpServers().count { !it.disabled }
    }
    LaunchedEffect(Unit) {
        ctl.refreshStatus()
        ctl.settings.load()
        ctl.refreshApprovals()
    }
    fun row(page: DshSettingsPage, icon: androidx.compose.ui.graphics.vector.ImageVector, value: String? = null, valueColor: Color? = null) =
        SettingsRowItem(icon, DshAccent, page.title, value, valueColor) { onOpen(page) }
    val c = config
    val keys = c?.let { cfg -> cfg.providers.count { cfg.hasKey(it.id) } + cfg.custom_providers.size } ?: local?.keyCount ?: 0
    val ready = state == DshState.READY || local?.version != null
    val serverValue = when {
        state == DshState.READY -> listOfNotNull(
            status?.version?.ifBlank { null },
            if (status?.running == true) DshL.dsh.settings.stateRunning else null
        ).joinToString(" · ").ifBlank { state.label }
        local?.version != null -> listOfNotNull(
            local.version,
            if (local.running) DshL.dsh.settings.stateRunning else null
        ).joinToString(" · ")
        else -> state.label
    }
    SettingsRowList(
        cardBg = cardBg,
        groups = listOf(
            listOf(
                row(
                    DshSettingsPage.SERVER, Icons.Outlined.Dns,
                    serverValue,
                    if (ready) DshAccent else MaterialTheme.colorScheme.error
                ),
                row(
                    DshSettingsPage.PROVIDERS, Icons.Outlined.Cloud,
                    if (keys > 0) "$keys set up" else DshL.dsh.settings.noKeyYet,
                    if (keys > 0) null else AppColors.warning
                )
            ),
            listOf(
                row(DshSettingsPage.MCP, Icons.Outlined.Hub, mcpOn.takeIf { it > 0 }?.let { "$it on" }),
                row(DshSettingsPage.PLUGINS, Icons.Outlined.Extension),
                row(DshSettingsPage.SKILLS, Icons.Outlined.Psychology),
                row(DshSettingsPage.BROWSER, Icons.Outlined.Language, if ((c?.web ?: local?.web) == true) DshL.dsh.settings.on else DshL.common.off),
                row(
                    DshSettingsPage.PERMISSIONS, Icons.Outlined.WarningAmber, dshApprovalLabel(approvals.default),
                    if (approvals.default == DshApprovals.FULL) AppColors.warning else null
                )
            ),
            extraRows
        )
    )
}

/** One page of Settings → DeepSeek Harness. */
@Composable
fun DshSettingsScreen(
    ctl: DshSettingsController,
    page: DshSettingsPage = DshSettingsPage.SERVER,
    onBack: () -> Unit = {},
    onOpenRea: () -> Unit = {},
    onOpenReaGroups: () -> Unit = {},
    onOpenLegacy: () -> Unit = {},
    /** The app's own DSH settings; the Browser page reads and writes them instead of the bridge's config. */
    prefs: DshPreferences? = null
) {
    when (page) {
        DshSettingsPage.PROVIDERS -> DshProvidersPage(ctl)
        DshSettingsPage.MCP -> DshMcpPage(ctl, onOpenRea, onOpenReaGroups)
        DshSettingsPage.PLUGINS -> DshPluginsPage(ctl)
        DshSettingsPage.SKILLS -> DshSkillsSectionPage(onBack)
        DshSettingsPage.SERVER -> DshServerPage(ctl, onOpenLegacy)
        DshSettingsPage.BROWSER -> DshBrowserPage(ctl, prefs)
        DshSettingsPage.PERMISSIONS -> DshPermissionsPage(ctl)
    }
}

private fun gb(bytes: Long): String = if (bytes <= 0) "?" else String.format(java.util.Locale.US, "%.1f GB", bytes / 1_000_000_000.0)

/** Install / update / remove, the running process, its log. */
@Composable
private fun DshServerPage(ctl: DshSettingsController, onOpenLegacy: () -> Unit = {}) {
    val context = LocalContext.current
    val localVersion = remember { AgentProvisioner.installedDshVersion(context) }
    val scope = rememberCoroutineScope()
    val state by ctl.state.collectAsState()
    val status by ctl.status.collectAsState()
    val job by ctl.cliJob.collectAsState()
    val config by ctl.settings.config.collectAsState()
    val jobRunning = job?.running == true
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var confirmInstall by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var deleteSettings by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }

    suspend fun reload() {
        loading = true
        ctl.refreshStatus()
        ctl.settings.load()
        loading = false
    }
    LaunchedEffect(Unit) {
        ctl.refreshCliJob()
        reload()
    }
    LaunchedEffect(jobRunning) { if (!jobRunning && job != null) reload() }
    fun done(okText: String): (String?) -> Unit = { err ->
        busy = false
        AppToastHelper.showToast(
            err ?: okText,
            if (err == null) ChatToastType.SUCCESS else ChatToastType.ERROR
        )
        scope.launch { reload() }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val st = status
        ClaudeCard(Modifier.searchableSetting(
            com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.settings.deepseekHarness,
            hint = DshL.dsh.settings.restartingOrStoppingEndsRepliesThat,
            keywords = "install update restart stop version", page = "SERVER"
        )) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(DshL.dsh.settings.deepseekHarness, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        when {
                            st?.installed == true || !localVersion.isNullOrBlank() -> listOfNotNull(
                                (st?.version?.takeIf { it.isNotBlank() } ?: localVersion)?.let { "dsh $it" },
                                when {
                                    st?.starting == true -> DshL.dsh.settings.stateStarting
                                    st?.running == true || DshWebServer.isRunning() -> DshL.dsh.settings.stateRunning
                                    else -> DshL.dsh.settings.startsWhenNeeded
                                }
                            ).joinToString(" · ")
                            else -> state.label
                        },
                        fontSize = 12.sp, color = if (state == DshState.READY) DshAccent else MaterialTheme.colorScheme.error
                    )
                }
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else IconButton(onClick = { scope.launch { reload() } }) { Icon(Icons.Outlined.Refresh, DshL.dsh.settings.refresh) }
            }
            st?.custom_bin?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                DshMuted(DshL.dsh.settings.theServerRunsThisDshDsh)
            }
            if (st != null && st.installed && st.update_available) {
                Spacer(Modifier.height(6.dp))
                Text(
                    DshL.dsh.settings.theAppsTestedVersionIsPinned(st.pinned_version),
                    fontSize = 12.5.sp, color = AppColors.warning
                )
            }
            if (st != null && !st.installed && localVersion.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                val pinned = st.pinned_version.ifBlank { "?" }
                val size = gb(st.install_size_bytes.takeIf { it > 0 } ?: 700_000_000L)
                Text(
                    "DeepSeek Harness is not installed. The server installs the version the app was tested with ($pinned): it takes a minute or two and $size of storage.",
                    fontSize = 12.5.sp, lineHeight = 17.sp
                )
                if (st.free_bytes > 0) DshMuted(DshL.dsh.settings.freeOnTheServerGbNeeds(gb(st.free_bytes), gb(st.install_needed_bytes)))
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val customBin = st?.custom_bin?.isNotBlank() == true
                if (st != null && !st.installed && localVersion.isNullOrBlank() && !customBin) {
                    Button(
                        onClick = { confirmInstall = true },
                        enabled = !jobRunning,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = DshAccent, contentColor = Color.White)
                    ) { Text(if (jobRunning) DshL.dsh.settings.installing else DshL.dsh.settings.install) }
                } else if (st?.installed == true) {
                    if (!customBin) OutlinedButton(
                        onClick = { ctl.startCliJob("update") },
                        enabled = !jobRunning, shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            if (jobRunning && job?.kind == "update") DshL.dsh.settings.updating
                            else if (st.update_available) DshL.dsh.settings.update else DshL.dsh.settings.checkRepair
                        )
                    }
                    OutlinedButton(
                        onClick = { busy = true; ctl.restartServer(done(DshL.dsh.settings.deepseekHarnessRestarted)) },
                        enabled = !busy && !jobRunning, shape = RoundedCornerShape(12.dp)
                    ) { Text(if (st.running) DshL.dsh.settings.restart else DshL.dsh.settings.start) }
                    if (st.running) OutlinedButton(
                        onClick = { busy = true; ctl.stopServer(done(DshL.dsh.settings.deepseekHarnessStopped)) },
                        enabled = !busy && !jobRunning, shape = RoundedCornerShape(12.dp)
                    ) { Text(DshL.dsh.settings.stop) }
                }
                if (jobRunning || busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = DshAccent)
            }
            if (st?.installed == true) DshMuted(DshL.dsh.settings.restartingOrStoppingEndsRepliesThat, Modifier.padding(top = 8.dp))
            st?.error?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
            job?.let { j ->
                Spacer(Modifier.height(10.dp))
                Text(
                    "${when (j.kind) { "update" -> "Update"; "remove" -> "Remove"; else -> "Install" }}: " + when {
                        j.running -> "running…"
                        j.exit_code == 0 -> "done"
                        else -> "failed"
                    },
                    fontSize = 12.sp,
                    color = if (!j.running && j.exit_code != 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Text(
                    j.log.trim().lines().takeLast(if (showLog) 200 else 14).joinToString("\n"),
                    fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)).padding(8.dp)
                )
                TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) DshL.dsh.settings.showLess else DshL.dsh.settings.showTheWholeLog) }
            }
        }

        if (st != null && st.installed) ClaudeCard {
            Text(DshL.dsh.settings.thisDevice, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Fact("Node.js", if (!st.node_ok) DshL.dsh.settings.nodeNeedsVersion(st.node_version.ifBlank { "—" }, st.min_node_version) else st.node_version, st.node_ok)
            st.ripgrep_ok?.let { Fact(DshL.dsh.settings.ripgrepSearchTools, if (it) DshL.common.ok else DshL.dsh.settings.missing, it) }
            st.route?.takeIf { it.isNotBlank() }?.let { Fact(DshL.dsh.settings.defaultRoute, it, true) }
            Fact(DshL.dsh.settings.platform, st.platform, true)
            if (st.running) {
                Fact(DshL.dsh.settings.runningJobs, st.running_jobs.toString(), true)
                st.uptime_seconds?.let { Fact(DshL.dsh.settings.upFor, "${it / 60} min", true) }
            }
        }

        // ---- idle stop
        val cfg = config
        if (st != null && st.installed && cfg != null) ClaudeCard(Modifier.searchableSetting(
            com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.settings.stopWhenIdle,
            hint = DshL.dsh.settings.deepseekHarnessUsesAbout300Mb,
            keywords = "idle memory ram minutes", page = "SERVER"
        )) {
            Text(DshL.dsh.settings.stopWhenIdle, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            DshMuted(DshL.dsh.settings.deepseekHarnessUsesAbout300Mb)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 30, 120, 0).forEach { m ->
                    FilterChip(
                        selected = cfg.idle_stop_minutes == m,
                        onClick = { ctl.settings.setIdleStopMinutes(m) { err -> err?.let { e -> AppToastHelper.showToast(e, ChatToastType.ERROR) } } },
                        label = { Text(if (m == 0) DshL.dsh.settings.never else if (m >= 60) "${m / 60} h" else DshL.dsh.settings.mMin(m), fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = DshAccent.copy(alpha = 0.18f), selectedLabelColor = DshAccent)
                    )
                }
            }
        }

        // ---- server log
        if (st != null && st.logs.isNotEmpty()) ClaudeCard {
            Text(DshL.dsh.settings.recentLog, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                st.logs.takeLast(30).joinToString("\n"),
                fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)).padding(8.dp)
            )
        }

        if (st != null && st.installed && st.custom_bin.isBlank()) ClaudeCard(Modifier.searchableSetting(
            com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.settings.removeDeepseekHarness,
            keywords = "uninstall delete free storage", page = "SERVER"
        )) {
            Text(DshL.dsh.settings.remove, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            DshMuted(DshL.dsh.settings.freesAboutGbYourChatsStay(gb(st.install_size_bytes.takeIf { it > 0 } ?: 700_000_000L)))
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { confirmRemove = true }, enabled = !jobRunning, shape = RoundedCornerShape(12.dp)) {
                Text(DshL.dsh.settings.removeDeepseekHarness, color = MaterialTheme.colorScheme.error)
            }
        }

        // The fork's own pages (saved chats, host, maintenance) stay reachable; upstream has no such pages.
        ClaudeCard {
            Text("Saved chats & maintenance", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            DshMuted("Rename, archive or delete saved chats; choose the host; rewrite MCP rows and clean empty sessions.")
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenLegacy, shape = RoundedCornerShape(12.dp)) { Text("Open") }
        }
    }

    if (confirmInstall) AlertDialog(
        onDismissRequest = { confirmInstall = false },
        title = { Text(DshL.dsh.settings.installDeepseekHarness, fontWeight = FontWeight.Bold) },
        text = { Text(DshL.dsh.settings.theServerDownloadsDshAndIts) },
        confirmButton = {
            Button(
                onClick = { confirmInstall = false; ctl.startCliJob("install") },
                colors = ButtonDefaults.buttonColors(containerColor = DshAccent, contentColor = Color.White)
            ) { Text(DshL.dsh.settings.install) }
        },
        dismissButton = { TextButton(onClick = { confirmInstall = false }) { Text(DshL.dsh.settings.cancel) } }
    )
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text(DshL.dsh.settings.removeDeepseekHarness2, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(DshL.dsh.settings.dshIsStoppedAndItsPackages)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp).toggleRowSemantics(deleteSettings, { deleteSettings = it }, role = androidx.compose.ui.semantics.Role.Checkbox)
                ) {
                    Checkbox(checked = deleteSettings, onCheckedChange = { deleteSettings = it }, modifier = Modifier.mergedIntoRow())
                    Text(DshL.dsh.settings.alsoDeleteItsSettingsAndKeys, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { confirmRemove = false; ctl.startCliJob("remove", deleteSettings) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White)
            ) { Text(DshL.dsh.settings.remove) }
        },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(DshL.dsh.settings.cancel) } }
    )
}

@Composable
private fun Fact(label: String, value: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        Text(
            value, fontSize = 12.5.sp,
            color = if (ok) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f) else MaterialTheme.colorScheme.error,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** Browser access on / off, and the link. */
@Composable
private fun DshBrowserPage(ctl: DshSettingsController, prefs: DshPreferences?) {
    // The fork's bridge answers /api/dsh/config with 503 ("This bridge build runs DeepSeek Harness sessions
    // in the app"), so `config` never arrived: the switch was disabled and the button below it never showed.
    // The setting the harness and `dsh web` actually read is the app's own, so the page reads and writes that.
    val local = prefs ?: DshPreferences(LocalContext.current)
    val on by local.web.collectAsState()
    val savedPort by local.webPort.collectAsState()
    var showLink by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(DshL.dsh.settings.browserAccess, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    DshMuted(DshL.dsh.settings.dshAlsoServesItsOwnWeb)
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = on, enabled = true,
                    onCheckedChange = { v ->
                        local.setWeb(v)
                        // Off means nothing is waiting for the page: the guest process (~380 MB) goes now
                        // instead of after its idle timeout.
                        if (!v) DshWebServer.stopNow("browser access was turned off")
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = DshAccent),
                    // TalkBack: which one this turns on or off
                    modifier = Modifier.semantics { contentDescription = DshL.dsh.settings.browserAccess }
                )
            }
            // The port the guest is listening on now, or the one it was saved with before it started.
            val port = DshWebServer.url()?.let { runCatching { java.net.URI(it).port }.getOrNull() }
                ?: savedPort
            if (on && port > 0) DshMuted(DshL.dsh.settings.address127001Value(port), Modifier.padding(top = 6.dp))
            if (on) {
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { showLink = true }, shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DshAccent, contentColor = Color.White)
                ) { Text(DshL.dsh.settings.openInABrowser) }
            }
        }
        ClaudeCard {
            Text(DshL.dsh.settings.goodToKnow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            DshMuted(DshL.dsh.settings.thePageBelongsToDshIt)
            DshMuted(DshL.dsh.settings.theLoginLasts30DaysIn)
            DshMuted(DshL.dsh.settings.withTheServerOnAnotherMachine)
        }
    }
    if (showLink) {
        DshBrowserLinkDialog(
            prefs = local,
            loadLink = { ctl.webLink(null) },
            onDismiss = { showLink = false },
        )
    }
}

/**
 * The browser link, DSH-locally: dsh's own web UI for the same chats. The upstream dialog also opens it in the app's
 * browser; this one copies it or hands it to the system browser, which needs no shared browser plumbing.
 *
 * [loadLink] is where the link comes from: the settings page asks its controller, the chat's Browser chip asks
 * the in-app host directly. The dialog owns the waiting/error states either way.
 */
@Composable
fun DshBrowserLinkDialog(
    prefs: DshPreferences,
    loadLink: suspend () -> Result<DshWebLink>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var link by remember { mutableStateOf<DshWebLink?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    suspend fun load() {
        loading = true
        error = null
        loadLink()
            .onSuccess { link = it; if (!it.success && it.web_enabled && !it.restart_required) error = it.error }
            .onFailure { error = it.message }
        loading = false
    }
    LaunchedEffect(Unit) { load() }
    val l = link
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Language, null, tint = DshAccent) },
        title = { Text(DshL.dsh.chatUi.openInABrowser, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    loading -> Text(DshL.dsh.chatUi.askingDeepseekHarnessForTheLink, fontSize = 13.sp, lineHeight = 18.sp)
                    l != null && !l.web_enabled -> Text(DshL.dsh.chatUi.browserAccessIsOffTurnedOn, fontSize = 13.sp, lineHeight = 18.sp)
                    l != null && l.restart_required -> Text(DshL.dsh.chatUi.deepseekHarnessHasToRestartTo, fontSize = 13.sp, lineHeight = 18.sp)
                    l != null && l.success -> Text(l.url, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                error?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            when {
                busy -> Button(onClick = {}, enabled = false) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Spacer(Modifier.width(8.dp))
                    Text(DshL.dsh.chatUi.restarting)
                }
                l != null && !l.web_enabled -> Button(
                    onClick = {
                        busy = true
                        // The app's own setting, the one `dsh web` and the profile patch read. The bridge route
                        // that used to hold it answers 503 in this build.
                        prefs.setWeb(true)
                        busy = false
                        scope.launch { load() }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = DshAccent, contentColor = Color.White)
                ) { Text(DshL.dsh.chatUi.turnOn) }
                l != null && l.restart_required -> Button(
                    onClick = {
                        // The in-app host never asks for this (its link carries the live process's token), but a
                        // remote bridge can: restarting the profile is the same action either way.
                        busy = true
                        com.example.gemini.data.agent.dsh.DshWebServer.stopNow("the browser access dialog asked for a restart")
                        busy = false
                        scope.launch { load() }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = DshAccent, contentColor = Color.White)
                ) { Text(DshL.dsh.chatUi.restartNow) }
                l != null && l.success && l.url.isNotBlank() -> Column(horizontalAlignment = Alignment.End) {
                    Button(
                        onClick = {
                            BrowserSessionManager.instance.openUrl(l.url, newTab = true)
                            (context.applicationContext as? Application)?.let { app ->
                                ChatViewModelHolder.get(app).requestViewMode("BROWSER")
                            }
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DshAccent, contentColor = Color.White)
                    ) {
                        Icon(Icons.Outlined.Language, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(DshL.dsh.chatUi.inTheAppsBrowser)
                    }
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        onDismiss()
                    }) { Text(DshL.dsh.chatUi.inYourBrowser) }
                    TextButton(onClick = {
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                            ?.setPrimaryClip(ClipData.newPlainText("DeepSeek Harness", l.url))
                        AppToastHelper.showToast(DshL.dsh.chatUi.linkCopied, ChatToastType.SUCCESS)
                        onDismiss()
                    }) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(DshL.dsh.chatUi.copyTheLink)
                    }
                }
                else -> TextButton(onClick = { scope.launch { load() } }, enabled = !loading) { Text(DshL.dsh.chatUi.tryAgain) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(DshL.dsh.chatUi.close) } }
    )
}

/** What dsh chats may do before they ask: the mode new chats start with (each chat changes its own from its chip). */
@Composable
private fun DshPermissionsPage(ctl: DshSettingsController) {
    val approvals by ctl.approvals.collectAsState()
    LaunchedEffect(Unit) { ctl.refreshApprovals() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            DshL.dsh.settings.newChatsStartWith, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            modifier = Modifier.searchableSetting(
                com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.settings.newChatsStartWith,
                keywords = "approval mode ask auto permission", page = "PERMISSIONS"
            )
        )
        DshApprovals.MODES.forEach { m ->
            PickerOption(
                title = dshApprovalLabel(m),
                description = dshApprovalDescription(m),
                color = dshApprovalColor(m),
                selected = m == approvals.default,
                icon = dshApprovalIcon(m),
                onClick = { ctl.setDefaultApprovalMode(m) }
            )
        }
        Spacer(Modifier.height(4.dp))
        DshMuted(DshL.dsh.settings.permissionsExplain)
        DshMuted(DshL.dsh.settings.permissionsAlways)
    }
}
