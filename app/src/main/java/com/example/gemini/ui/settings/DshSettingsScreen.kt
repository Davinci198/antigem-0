package com.example.gemini.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.gemini.R
import com.example.gemini.data.agent.dsh.DshConfigParser
import com.example.gemini.data.agent.dsh.DshCustomRoute
import com.example.gemini.data.agent.dsh.DshDiskSessions
import com.example.gemini.data.agent.dsh.DshGuestPaths
import com.example.gemini.data.agent.dsh.DshHostKind
import com.example.gemini.data.agent.dsh.DshMaintenance
import com.example.gemini.data.agent.dsh.DshModelCatalog
import com.example.gemini.data.agent.dsh.DshMcpPresets
import com.example.gemini.data.agent.dsh.DshModelRoute
import com.example.gemini.data.agent.dsh.DshPlugins
import com.example.gemini.data.agent.dsh.DshProfilePatch
import com.example.gemini.data.agent.dsh.DshWebServer
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.ui.components.DshAccent
import com.example.gemini.data.agent.dsh.DshProviderPresets
import com.example.gemini.data.agent.dsh.DshPreferences
import com.example.gemini.data.agent.dsh.DshProviderProbe
import com.example.gemini.data.agent.dsh.DshSkills
import com.example.gemini.data.local.AgentProvisioner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * DeepSeek Harness settings, grouped the way the harness groups them: one short list of sections,
 * each opening the controls it owns. The previous screen stacked every card in one column, which
 * turned into a long scroll where the thing you wanted was never where you looked first.
 */
private enum class DshPage { MAIN, INSTALL, ROUTE, MCP, PLUGINS, SKILLS, SESSIONS, HOST, MAINT }

@Composable
fun DshSettingsScreen(onOpen: (com.example.gemini.ui.dsh.DshSettingsPage) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ctl = remember { com.example.gemini.ui.dsh.DshSettingsController(scope, context = context) }
    // The fork's bridge does not serve the /api/dsh settings routes: the rows still show what the app knows itself.
    val prefs = remember { DshPreferences(context) }
    val web by prefs.web.collectAsState()
    val local = remember(web) {
        com.example.gemini.ui.dsh.DshLocalSnapshot(
            version = AgentProvisioner.installedDshVersion(context),
            running = DshWebServer.isRunning(),
            keyCount = prefs.keysSet().size + prefs.customKeyEnvs().size,
            web = web
        )
    }
    LaunchedEffect(ctl) {
        ctl.toasts.collect { com.example.gemini.ui.components.AppToastHelper.showToast(it) }
    }
    com.example.gemini.ui.dsh.DshSettingsGroup(
        ctl = ctl,
        cardBg = com.example.gemini.ui.claude.claudeCardColor(),
        onOpen = onOpen,
        local = local
    )
}

/** One DSH page; the dialog's Back goes to the DSH list. The fork's own pages stay one tap away. */
@Composable
fun DshSettingsPageScreen(page: com.example.gemini.ui.dsh.DshSettingsPage, onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ctl = remember { com.example.gemini.ui.dsh.DshSettingsController(scope, context = context) }
    val prefs = remember { DshPreferences(context) }
    var legacy by remember { mutableStateOf(false) }
    LaunchedEffect(ctl) {
        ctl.toasts.collect { com.example.gemini.ui.components.AppToastHelper.showToast(it) }
    }
    // Providers and Plugins: the fork's bridge does not serve /api/dsh/config or /api/dsh/plugins, so the new pages
    // could only show "This bridge build runs DeepSeek Harness sessions in the app". The local editors below write
    // the same profile patches the harness reads, and they are the only place a third-party provider can be added.
    if (page == com.example.gemini.ui.dsh.DshSettingsPage.PROVIDERS) {
        DshRoutePage(prefs, onBack)
        return
    }
    if (page == com.example.gemini.ui.dsh.DshSettingsPage.PLUGINS) {
        DshPluginsPage(prefs, onBack)
        return
    }
    if (legacy) {
        Column(Modifier.fillMaxSize()) {
            TextButton(onClick = { legacy = false }, modifier = Modifier.padding(start = 8.dp)) {
                Text("← Install & server", fontSize = 13.sp)
            }
            Box(Modifier.weight(1f)) { DshLegacyHost() }
        }
    } else {
        com.example.gemini.ui.dsh.DshSettingsScreen(
            ctl, page,
            onOpenLegacy = { legacy = true },
            prefs = prefs
        )
    }
}

/** The fork's own DSH pages (saved chats, host, maintenance), kept whole behind one row of the new list. */
@Composable
private fun DshLegacyHost() {
    val context = LocalContext.current
    val prefs = remember { DshPreferences(context) }
    var page by remember { mutableStateOf(DshPage.MAIN) }

    when (page) {
        DshPage.MAIN -> DshMainPage(prefs) { page = it }
        DshPage.INSTALL -> DshInstallPage(prefs) { page = DshPage.MAIN }
        DshPage.ROUTE -> DshRoutePage(prefs) { page = DshPage.MAIN }
        DshPage.MCP -> DshMcpPage(prefs) { page = DshPage.MAIN }
        DshPage.PLUGINS -> DshPluginsPage(prefs) { page = DshPage.MAIN }
        DshPage.SKILLS -> DshSkillsPage { page = DshPage.MAIN }
        DshPage.SESSIONS -> DshSessionsPage { page = DshPage.MAIN }
        DshPage.HOST -> DshHostPage(prefs) { page = DshPage.MAIN }
        DshPage.MAINT -> DshMaintenancePage { page = DshPage.MAIN }
    }
}


@Composable
private fun DshMainPage(prefs: DshPreferences, onOpen: (DshPage) -> Unit) {
    val context = LocalContext.current
    val statuses = remember { AgentProvisioner.statuses(context) }
    val installedVersion = remember { AgentProvisioner.installedDshVersion(context) }
    val route = prefs.route.collectAsState().value
    val host = prefs.host.collectAsState().value
    val mcpOn = remember { 8 - prefs.disabledServers().size }
    val plugins = remember { DshPlugins.bundles(context) }
    val skills = remember { DshSkills.list(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("DeepSeek Harness", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Instalare, rută de model, servere MCP, pluginuri, skill-uri și acces.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Group {
            GroupRow(
                glyph = "⤓",
                title = "Instalare și server",
                summary = if (installedVersion.isNullOrBlank()) "neinstalat" else installedVersion,
                onClick = { onOpen(DshPage.INSTALL) }
            )
            GroupRow(
                glyph = "◇",
                title = "Provideri și modele",
                summary = "${route.provider} · ${route.model}",
                onClick = { onOpen(DshPage.ROUTE) }
            )
        }
        Group {
            GroupRow(
                glyph = "⛓",
                title = "Servere MCP",
                summary = "$mcpOn pornite",
                onClick = { onOpen(DshPage.MCP) }
            )
            GroupRow(
                glyph = "⧉",
                title = "Pluginuri",
                summary = "${plugins.size} bundle-uri",
                onClick = { onOpen(DshPage.PLUGINS) }
            )
            GroupRow(
                glyph = "✦",
                title = "Skill-uri",
                summary = if (skills.isEmpty()) "niciunul" else "${skills.size} pe disc",
                onClick = { onOpen(DshPage.SKILLS) }
            )
            GroupRow(
                glyph = "🗂",
                title = "Chat-uri salvate",
                summary = "redenumește, arhivează, șterge",
                onClick = { onOpen(DshPage.SESSIONS) }
            )
        }
        Group {
            GroupRow(
                glyph = "🧹",
                title = "Întreținere",
                summary = "rescrie rândurile MCP, curăță sesiunile goale",
                onClick = { onOpen(DshPage.MAINT) }
            )
            GroupRow(
                glyph = "⚙",
                title = "Gazdă și permisiuni",
                summary = if (host == DshHostKind.BRIDGE) "bridge (cu fallback)" else "în container",
                onClick = { onOpen(DshPage.HOST) }
            )
        }
    }
}

@Composable
private fun DshInstallPage(prefs: DshPreferences, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by AgentProvisioner.busy.collectAsState()
    val statuses = remember(busy) { AgentProvisioner.statuses(context) }
    val installed = statuses.firstOrNull { it.label == "dsh" }?.installed == true
    val installedVersion = remember(busy) { AgentProvisioner.installedDshVersion(context) }
    var target by remember { mutableStateOf(AgentProvisioner.DSH_VERSION) }
    val logs = remember { mutableStateListOf<String>() }
    val logState = rememberLazyListState()
    var logExpanded by remember { mutableStateOf(false) }
    var removeConfirm by remember { mutableStateOf(false) }
    // DshWebServer keeps its state in a plain object, so a tap has to trigger a recomposition to read it again.
    var serverTick by remember { mutableStateOf(0) }
    val webStarting = remember(serverTick) { DshWebServer.isStarting() }
    val webRunning = remember(serverTick) { DshWebServer.isRunning() }
    // What the install left behind: a finished run keeps the log and says so, so the screen does not
    // look stuck on the last live line once the job is over.
    val failed = logs.any { it.contains("NOT installed") }
    val finished = logs.any { line -> line.contains("Agent tools: dsh") && line.contains("ready") }
    val installState = when {
        busy != null -> "Instalare: rulează…"
        logs.isEmpty() -> null
        failed -> "Instalare: eșuată"
        finished -> "Instalare: gata"
        else -> null
    }

    LaunchedEffect(logs.size, logs.lastOrNull()) {
        if (logs.isNotEmpty()) logState.scrollToItem(logs.size - 1)
    }

    Page("Instalare și server", onBack) {
        Card {
            Line("Harness", if (installed) "instalat · ${installedVersion.orEmpty()}" else "neinstalat")
            Line("Pachet", DshGuestPaths.DSH_PAYLOAD)
            Line("Workspace", DshGuestPaths.SHARED_WORKSPACE)
            Line("Profiluri", "${DshGuestPaths.DSH_HOME}/profiles/{sdk,web}")
        }
        if (installed && !installedVersion.isNullOrBlank() && installedVersion != AgentProvisioner.DSH_VERSION) {
            Text(
                stringResource(R.string.dsh_settings_update_available, installedVersion, AgentProvisioner.DSH_VERSION),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        Card {
            OutlinedTextField(
                value = target,
                onValueChange = { target = it },
                label = { Text(stringResource(R.string.dsh_settings_version_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = busy == null && target.isNotBlank(),
                    onClick = {
                        logs.clear()
                        AgentProvisioner.installDshVersion(context, target) { line -> scope.launch(Dispatchers.Main) { logs.add(line) } }
                    }
                ) { Text(stringResource(R.string.dsh_settings_version_action)) }
                if (!installed) {
                    FilledTonalButton(
                        enabled = busy == null,
                        onClick = {
                            logs.clear()
                            AgentProvisioner.installAgent(context, "dsh") { line -> scope.launch(Dispatchers.Main) { logs.add(line) } }
                        }
                    ) { Text(stringResource(R.string.dsh_settings_install)) }
                }
            }
            installState?.let {
                Text(
                    it,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        failed -> MaterialTheme.colorScheme.error
                        finished -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (logs.isNotEmpty()) {
                LazyColumn(
                    state = logState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .padding(top = 6.dp)
                ) {
                    items(logs) { line ->
                        Text(
                            line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = { logExpanded = true }) { Text("Vezi tot logul") }
            }
        }
        if (installed) {
            Card {
                Text("Acest dispozitiv", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Line("Node.js", AgentProvisioner.NODE_VERSION)
                Line("Platformă", "android · ${Build.SUPPORTED_ABIS.firstOrNull() ?: Build.CPU_ABI}")
            }
            Card {
                Text("Server web", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Line(
                    "Stare",
                    when {
                        webStarting -> "pornește…"
                        webRunning -> "rulează"
                        else -> "oprit"
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = installed && !webRunning && !webStarting,
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                val started = DshWebServer.start(context) { line -> scope.launch(Dispatchers.Main) { logs.add(line) } }
                                if (started == null) logs.add("[dsh-web] pornirea a eșuat; vezi logcat-ul")
                                withContext(Dispatchers.Main) { serverTick++ }
                            }
                        }
                    ) { Text("Start") }
                    FilledTonalButton(
                        enabled = webRunning || webStarting,
                        onClick = {
                            DshWebServer.stopNow("setări: oprire manuală")
                            serverTick++
                        }
                    ) { Text("Stop") }
                    TextButton(onClick = {
                        scope.launch(Dispatchers.IO) {
                            val dsh = AgentProvisioner.statuses(context).firstOrNull { it.label == "dsh" }
                            if (dsh?.installed != true) {
                                AgentProvisioner.installDshNow(context) { line -> scope.launch(Dispatchers.Main) { logs.add(line) } }
                            } else if (DshWebServer.repairPatchFile(LocalEnvironmentManager.getUbuntuRootDir(context))) {
                                logs.add("[dsh-web] patchul gol a fost rescris ca []")
                            } else {
                                logs.add("[dsh-web] verificare: patchul e în regulă")
                            }
                            withContext(Dispatchers.Main) { serverTick++ }
                        }
                    }) { Text("Check / repair") }
                }
                Text(
                    "Pornirea sau oprirea întrerupe răspunsurile în curs.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Card {
                Text("Oprește când e inactiv", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Timpul se măsoară de la ultima deschidere din aplicație, nu de la ultimul request HTTP.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val idleMinutes by prefs.idleStopMinutes.collectAsState()
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (minutes in listOf(10, 30, 120, 0)) {
                        FilterChip(
                            selected = idleMinutes == minutes,
                            onClick = {
                                prefs.setIdleStopMinutes(minutes)
                                DshWebServer.setIdleTimeoutMinutes(minutes)
                            },
                            label = { Text(if (minutes == 0) "Niciodată" else "$minutes min", fontSize = 11.sp) }
                        )
                    }
                }
            }
            if (installed) {
                TextButton(onClick = { removeConfirm = true }) {
                    Text(
                        stringResource(R.string.dsh_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    if (removeConfirm) {
        AlertDialog(
            onDismissRequest = { removeConfirm = false },
            title = { Text(stringResource(R.string.dsh_remove)) },
            text = { Text(stringResource(R.string.dsh_remove_body)) },
            confirmButton = {
                TextButton(onClick = {
                    removeConfirm = false
                    AgentProvisioner.removeDsh(context) { line -> scope.launch(Dispatchers.Main) { logs.add(line) } }
                    serverTick++
                }) { Text(stringResource(R.string.dsh_remove_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { removeConfirm = false }) {
                    Text(stringResource(R.string.dsh_remove_cancel))
                }
            }
        )
    }

    if (logExpanded) {
        AlertDialog(
            onDismissRequest = { logExpanded = false },
            confirmButton = {
                TextButton(onClick = { logExpanded = false }) { Text("Închide") }
            },
            title = { Text("Log instalare dsh") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 460.dp)) {
                    items(logs.toList()) { line ->
                        Text(
                            line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DshRoutePage(prefs: DshPreferences, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by AgentProvisioner.busy.collectAsState()
    val route by prefs.route.collectAsState()
    val savedKeys by prefs.providerKeys.collectAsState()
    val reasoningEffort by prefs.reasoningEffort.collectAsState()
    val globalMaxTokens by prefs.globalMaxTokens.collectAsState()
    val modelTitles by prefs.modelTitles.collectAsState()

    var keyTarget by remember { mutableStateOf<DshKeyTarget?>(null) }
    var pickingModel by remember { mutableStateOf(false) }
    var routes by remember { mutableStateOf(emptyList<com.example.gemini.data.agent.dsh.DshRoute>()) }
    var loadingRoutes by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var maxText by remember(globalMaxTokens) { mutableStateOf(globalMaxTokens.toString()) }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val warning = Color(0xFFB8860B)

    var declared by remember { mutableStateOf(emptyList<DshConfigParser.DeclaredProvider>()) }
    LaunchedEffect(Unit) {
        declared = withContext(Dispatchers.IO) { DshMaintenance.declaredProviders(context) }
    }

    // The manual editor keeps its own fields; the cards above write prefs directly.
    var provider by remember(route) { mutableStateOf(route.provider) }
    var model by remember(route) { mutableStateOf(route.model) }
    var apiKey by remember(route) { mutableStateOf(route.apiKey) }
    var baseUrl by remember(route) { mutableStateOf(route.custom?.baseUrl.orEmpty()) }
    var apiType by remember(route) { mutableStateOf(route.custom?.api ?: DshPreferences.DEFAULT_CUSTOM_API) }
    var contextWindow by remember(route) {
        mutableStateOf(route.custom?.contextWindow?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var maxTokens by remember(route) {
        mutableStateOf(route.custom?.maxTokens?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var efforts by remember(route) {
        mutableStateOf(route.custom?.reasoningEfforts?.entries?.joinToString("; ") { "${it.key}=${it.value}" }.orEmpty())
    }
    var testing by remember { mutableStateOf<String?>(null) }
    var providerModels by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(provider) {
        // The field is also typed into, so wait for a pause: each lookup asks the provider's own /models.
        delay(500)
        providerModels = withContext(Dispatchers.IO) {
            DshModelCatalog(
                File(context.filesDir, "ubuntu"),
                localKeys = { prefs.providerKeys.value },
            ).modelsFor(provider.trim())
        }
    }
    var customKeyEnvs by remember(route) {
        mutableStateOf(prefs.customKeyEnvs().entries.joinToString("; ") { "${it.key}=${it.value}" })
    }

    fun applyNow() {
        scope.launch(Dispatchers.IO) {
            val result = DshMaintenance.applyRoutePatch(context)
            withContext(Dispatchers.Main) { report = result }
        }
    }

    fun hasKey(id: String): Boolean =
        savedKeys[id].orEmpty().isNotBlank() || (route.provider == id && route.apiKey.isNotBlank())

    fun chooseRoute(nextProvider: String, nextModel: String) {
        val declaredFor = declared.firstOrNull { it.id == nextProvider }
        val custom = if (declaredFor != null && DshProviderPresets.find(nextProvider) == null) {
            DshCustomRoute(
                name = declaredFor.id,
                api = declaredFor.api ?: DshPreferences.DEFAULT_CUSTOM_API,
                baseUrl = declaredFor.baseUrl.orEmpty(),
                reasoningEfforts = emptyMap(),
            )
        } else {
            null
        }
        val key = prefs.keyFor(nextProvider)
        prefs.setRoute(DshModelRoute(nextProvider, nextModel, key, custom))
        provider = nextProvider
        model = nextModel
        apiKey = key
        baseUrl = custom?.baseUrl.orEmpty()
        apiType = custom?.api ?: DshPreferences.DEFAULT_CUSTOM_API
        applyNow()
    }

    val providerName = DshProviderPresets.find(route.provider)?.name
        ?: declared.firstOrNull { it.id == route.provider }?.id
        ?: DshProviderPresets.labelFor(route.provider)

    Page("Provideri și modele", onBack) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Provideri și chei", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "De unde DeepSeek Harness își ia modelele. Cheile rămân pe server și nu se mai arată.",
                    fontSize = 11.5.sp, lineHeight = 15.sp, color = muted
                )
            }
            IconButton(onClick = {
                scope.launch(Dispatchers.IO) {
                    val fresh = DshMaintenance.declaredProviders(context)
                    withContext(Dispatchers.Main) { declared = fresh }
                }
                applyNow()
            }) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Refresh, "Reîncarcă")
            }
        }

        // ---- Default model ---------------------------------------------------------------------------------
        Card {
            Text("Model implicit", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Folosit când pornește DeepSeek Harness și pentru chatul pornit în browser. Chatul din app își alege modelul în chat.",
                fontSize = 11.5.sp, lineHeight = 15.sp, color = muted
            )
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().clickable { pickingModel = true }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        com.example.gemini.data.agent.dsh.DshModelKeys.label(route.model).ifBlank { providerName },
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1
                    )
                    Text("$providerName · ${route.model}", fontSize = 11.sp, color = muted, maxLines = 1)
                }
                TextButton(onClick = { pickingModel = true }) { Text("Schimbă", color = DshAccent) }
            }
            if (!hasKey(route.provider)) {
                Text(
                    "Nicio cheie salvată pentru $providerName: adaugă una la „Furnizori incluși”.",
                    fontSize = 11.5.sp, color = warning
                )
            }

            Spacer(Modifier.height(8.dp))
            Text("Efort de gândire", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = reasoningEffort.isBlank(),
                    onClick = { prefs.setReasoningEffort(""); applyNow() },
                    label = { Text("Implicit") }
                )
                listOf("off", "minimal", "low", "medium", "high", "xhigh", "max").forEach { level ->
                    FilterChip(
                        selected = reasoningEffort == level,
                        onClick = { prefs.setReasoningEffort(level); applyNow() },
                        label = { Text(level) }
                    )
                }
            }
            Text(
                "Nivelurile pe care le acceptă DSH; un model fără ele ignoră setarea.",
                fontSize = 11.sp, color = muted
            )

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { maxText = it.filter(Char::isDigit).take(9) },
                    label = { Text("Tokenuri maxime de ieșire") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    supportingText = { Text("Cât poate scrie un singur răspuns. Gol: 32768.") },
                    modifier = Modifier.weight(1f)
                )
                if (maxText.toIntOrNull() != null && maxText.toIntOrNull() != globalMaxTokens) {
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = {
                        prefs.setGlobalMaxTokens(maxText.toIntOrNull() ?: DshProfilePatch.DEFAULT_GLOBAL_MAX_TOKENS)
                        applyNow()
                    }) { Text("Salvează", color = DshAccent) }
                }
            }
            Toggle(
                title = "Titluri de chat după model",
                subtitle = "Un mic request extra pe chat. Oprit: chatul e numit după primul mesaj.",
                checked = modelTitles,
                onChange = { prefs.setModelTitles(it); applyNow() },
            )
        }

        // ---- Built-in providers ----------------------------------------------------------------------------
        Card {
            Text("Furnizori incluși", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Atinge unul ca să-i adaugi cheia. Pentru API-ul Anthropic folosește Anthropic aici: știe fiecare model Claude.",
                fontSize = 11.5.sp, lineHeight = 15.sp, color = muted
            )
            DshProviderPresets.all.forEach { preset ->
                ProviderKeyRow(
                    name = preset.name,
                    env = preset.env,
                    isDefault = route.provider == preset.id,
                    hasKey = hasKey(preset.id),
                ) { keyTarget = DshKeyTarget(preset.id, preset.name, preset.env) }
            }
        }

        // ---- Custom providers ------------------------------------------------------------------------------
        val declaredExtras = declared.filter { DshProviderPresets.find(it.id) == null }
        Card {
            Text("Furnizori personalizați", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Un endpoint OpenAI-compatibil propriu, scris în profilul DSH. Cheia se ține tot aici.",
                fontSize = 11.5.sp, lineHeight = 15.sp, color = muted
            )
            if (declaredExtras.isEmpty()) {
                Text("Niciunul adăugat încă.", fontSize = 11.5.sp, color = muted)
            }
            declaredExtras.forEach { item ->
                ProviderKeyRow(
                    name = item.id,
                    env = item.apiKeyEnv.orEmpty(),
                    isDefault = route.provider == item.id,
                    hasKey = hasKey(item.id),
                ) { keyTarget = DshKeyTarget(item.id, item.id, item.apiKeyEnv.orEmpty()) }
            }
            TextButton(onClick = { advanced = true; provider = ""; model = ""; apiKey = ""; baseUrl = "" }) {
                Text("Adaugă un furnizor", color = DshAccent)
            }
        }

        // ---- Manual settings (the fields the cards above do not cover) ---------------------------------------
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Setări manuale", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "Providerul, modelul, endpointul și bugetul, pentru un caz pe care lista nu îl acoperă.",
                        fontSize = 11.sp, color = muted
                    )
                }
                TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Ascunde" else "Deschide") }
            }
            if (advanced) {
                OutlinedTextField(provider, { provider = it }, label = { Text("Provider") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (providerModels.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(providerModels) { id ->
                            Chip(selected = model == id, label = id.substringAfterLast('/')) { model = id }
                        }
                    }
                }
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(R.string.dsh_settings_base_url), fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (baseUrl.isNotBlank()) {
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
                            Chip(selected = apiType == api, label = label) { apiType = api }
                        }
                    }
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(stringResource(R.string.dsh_settings_api_key)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customKeyEnvs,
                    onValueChange = { customKeyEnvs = it },
                    label = { Text("custom_key_envs  id=ENV; id2=ENV2", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = busy == null, onClick = {
                        if (model.isBlank()) {
                            report = "Alege un model: scrie id-ul exact al providerului sau apasă unul dintre chipurile " +
                                "de deasupra câmpului Model."
                            return@Button
                        }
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
                        // A key typed here belongs to this provider too, so the row above knows it was set.
                        if (apiKey.isNotBlank()) prefs.setProviderKey(provider.trim(), apiKey.trim())
                        prefs.setCustomKeyEnvs(parseEnvPairs(customKeyEnvs))
                        applyNow()
                        report = "Rută salvată."
                    }) { Text(stringResource(R.string.dsh_settings_save_route)) }
                    FilledTonalButton(
                        enabled = baseUrl.isNotBlank() && apiType.startsWith("openai") && busy == null && testing == null,
                        onClick = {
                            testing = "…"
                            scope.launch {
                                val result = DshProviderProbe.test(baseUrl, apiKey)
                                testing = null
                                // A provider that publishes a context window saves the user from typing it.
                                result.models[model.trim()]?.let { window -> contextWindow = window.toString() }
                                report = if (result.ok) {
                                    context.getString(R.string.dsh_settings_test_ok, result.status, result.latencyMs, result.modelCount)
                                } else {
                                    context.getString(R.string.dsh_settings_test_failed, result.status, result.error.orEmpty())
                                }
                            }
                        }
                    ) { Text(testing ?: stringResource(R.string.dsh_settings_test), fontSize = 12.sp) }
                }
            }
        }

        report?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    keyTarget?.let { target ->
        ProviderKeyDialog(
            target = target,
            initial = savedKeys[target.id].orEmpty(),
            onDismiss = { keyTarget = null },
            onSave = { value ->
                prefs.setProviderKey(target.id, value)
                keyTarget = null
                // Declaring it makes the provider and its models visible before it is chosen; the route in use
                // is only rewritten when the saved provider is that route.
                scope.launch(Dispatchers.IO) {
                    val declaredMsg = DshMaintenance.declareProvider(context, target.id)
                    val routeMsg = DshMaintenance.applyRoutePatch(context)
                    withContext(Dispatchers.Main) { report = "$declaredMsg $routeMsg" }
                }
            },
        )
    }

    if (pickingModel) {
        LaunchedEffect(Unit) {
            if (routes.isEmpty() && !loadingRoutes) {
                loadingRoutes = true
                routes = withContext(Dispatchers.IO) {
                    runCatching {
                        DshModelCatalog(
                            File(context.filesDir, "ubuntu"),
                            localKeys = { prefs.providerKeys.value },
                        ).routes()
                    }.getOrDefault(emptyList())
                }
                loadingRoutes = false
            }
        }
        AlertDialog(
            onDismissRequest = { pickingModel = false },
            title = { Text("Alege modelul implicit") },
            text = {
                Column {
                    if (loadingRoutes) {
                        Text("Se citesc modelele din DSH…", fontSize = 12.sp, color = muted)
                    }
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        routes.groupBy { it.provider }.forEach { (providerId, list) ->
                            item(key = "h_$providerId") {
                                Text(
                                    DshProviderPresets.labelFor(providerId),
                                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = DshAccent,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
                                )
                            }
                            items(list, key = { "${it.provider}|${it.model}" }) { routeOption ->
                                val on = route.provider == routeOption.provider && route.model == routeOption.model
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        chooseRoute(routeOption.provider, routeOption.model)
                                        pickingModel = false
                                    }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            com.example.gemini.data.agent.dsh.DshModelKeys.label(routeOption.model),
                                            fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                        Text(routeOption.model, fontSize = 10.sp, color = muted)
                                    }
                                    if (on) Text("✓", color = DshAccent, fontSize = 15.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingModel = false }) { Text("Închide") }
            }
        )
    }
}

/** One row of "Built-in providers": the name, its key variable, and whether a key is saved. */
@Composable
private fun ProviderKeyRow(
    name: String,
    env: String,
    isDefault: Boolean,
    hasKey: Boolean,
    onClick: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                if (isDefault) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        color = DshAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Implicit", fontSize = 9.5.sp, color = DshAccent, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
            }
            Text(env, fontSize = 10.5.sp, color = muted, fontFamily = FontFamily.Monospace)
        }
        Text(
            if (hasKey) "Cheie salvată" else "Fără cheie",
            fontSize = 11.sp,
            color = if (hasKey) MaterialTheme.colorScheme.tertiary else muted
        )
    }
}

/** A provider the key dialog can set: its id, display name and key variable. */
private data class DshKeyTarget(val id: String, val name: String, val env: String)

@Composable
private fun ProviderKeyDialog(
    target: DshKeyTarget,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(target.name) },
        text = {
            Column {
                Text("Cheia se citește din ${target.env}. Rămâne pe dispozitiv.", fontSize = 11.5.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Cheie API") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("Salvează") }
        },
        dismissButton = {
            Row {
                if (initial.isNotBlank()) {
                    TextButton(onClick = { onSave("") }) { Text("Șterge") }
                }
                TextButton(onClick = onDismiss) { Text("Renunță") }
            }
        }
    )
}

@Composable
private fun DshMcpPage(prefs: DshPreferences, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by AgentProvisioner.busy.collectAsState()
    var disabled by remember { mutableStateOf(prefs.disabledServers()) }
    var report by remember { mutableStateOf<String?>(null) }
    // The rewrite probes the bridge over TCP; it must not run on the touch handler's thread.
    fun rewrite() {
        scope.launch(Dispatchers.IO) {
            val result = DshMaintenance.rewriteRows(context)
            withContext(Dispatchers.Main) { report = result }
        }
    }

    Page("Servere MCP", onBack) {
        Text(
            stringResource(R.string.dsh_settings_mcp_hint),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card {
            SERVER_LABELS.forEach { (id, label) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = id !in disabled,
                        onCheckedChange = { on ->
                            prefs.setServerEnabled(id, on)
                            disabled = prefs.disabledServers()
                            rewrite()
                        }
                    )
                }
            }
        }
        Card {
            Text("Preseturi rapide (15)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            DshMcpPresets.all.forEach { preset ->
                val serverId = preset.serverId
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.name, fontSize = 13.sp)
                        Text(
                            if (serverId == null) {
                                "${preset.subtitle} — necesită endpointul bridge POST /api/dsh/config, " +
                                    "care lipsește în acest fork; nu adăugăm nimic fictiv."
                            } else {
                                "${preset.subtitle} — server local ($serverId)"
                            },
                            fontSize = 10.sp,
                            color = if (serverId == null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (serverId != null) {
                        Switch(
                            checked = serverId !in disabled,
                            onCheckedChange = { on ->
                                prefs.setServerEnabled(serverId, on)
                                disabled = prefs.disabledServers()
                                rewrite()
                            },
                        )
                    } else {
                        Text("indisponibil", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Text(
                "Server custom (add/edit/delete, stdio/http, env/cwd/headers) necesită POST /api/dsh/config. " +
                    "Bridge-ul acestui fork nu îl implementează, deci nu există un formular care să pretindă salvarea.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        report?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun DshPluginsPage(prefs: DshPreferences, onBack: () -> Unit) {
    val context = LocalContext.current
    val busy by AgentProvisioner.busy.collectAsState()
    var bundles by remember { mutableStateOf(DshPlugins.bundles(context)) }
    var spec by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<String?>(null) }

    Page("Pluginuri", onBack) {
        Text(
            stringResource(R.string.dsh_settings_plugins_hint),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (bundles.isEmpty()) {
            Text(stringResource(R.string.dsh_settings_plugins_empty), fontSize = 12.sp)
        }
        Card {
            bundles.forEach { bundle ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(bundle.name.removePrefix("@deepseek-ai/"), fontSize = 13.sp)
                        // Two of these are the composition itself, not a plugin: switching one off leaves a profile
                        // that boots nothing (no agent, no tools, no SDK app), which reads as "the chat is dead".
                        if (bundle.required) {
                            Text(
                                "obligatoriu — fără el profilul nu compune nimic",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = bundle.enabled,
                        enabled = !bundle.required,
                        onCheckedChange = { on ->
                            report = DshPlugins.setEnabled(context, bundle.name, on)
                            bundles = DshPlugins.bundles(context)
                        }
                    )
                }
            }
        }
        Card {
            OutlinedTextField(
                value = spec,
                onValueChange = { spec = it },
                label = { Text(stringResource(R.string.dsh_settings_plugin_spec)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    enabled = busy == null && spec.isNotBlank(),
                    onClick = {
                        report = "Instalez $spec…"
                        AgentProvisioner.runDshPlugin(context, "add", spec)
                        spec = ""
                        bundles = DshPlugins.bundles(context)
                    }
                ) { Text(stringResource(R.string.dsh_settings_plugin_add), fontSize = 12.sp) }
                FilledTonalButton(
                    enabled = busy == null && spec.isNotBlank(),
                    onClick = {
                        report = "Scoatere $spec…"
                        AgentProvisioner.runDshPlugin(context, "remove", spec)
                        spec = ""
                        bundles = DshPlugins.bundles(context)
                    }
                ) { Text(stringResource(R.string.dsh_settings_plugin_remove), fontSize = 12.sp) }
            }
            report?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun DshSkillsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val skills = remember { DshSkills.list(context) }

    Page("Skill-uri", onBack) {
        Text(
            stringResource(R.string.dsh_skills_hint),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (skills.isEmpty()) {
            Text(stringResource(R.string.dsh_skills_empty), fontSize = 12.sp)
        }
        Card {
            skills.forEach { skill ->
                Text(skill.name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                if (skill.description.isNotBlank()) {
                    Text(
                        skill.description.take(160),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DshSessionsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sessions by remember { mutableStateOf<List<DshDiskSessions.DiskSession>>(emptyList()) }
    var archived by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var renaming by remember { mutableStateOf<DshDiskSessions.DiskSession?>(null) }
    var deleting by remember { mutableStateOf<DshDiskSessions.DiskSession?>(null) }
    var newTitle by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            sessions = runCatching { DshDiskSessions.list(context) }.getOrDefault(emptyList())
            archived = DshMaintenance.archivedSessionIds(context)
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh() }

    Page("Chat-uri salvate", onBack) {
        Text(
            stringResource(R.string.dsh_sessions_hint),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (loading) Text(stringResource(R.string.dsh_sessions_loading), fontSize = 12.sp)
        if (!loading && sessions.isEmpty()) Text(stringResource(R.string.dsh_sessions_empty), fontSize = 12.sp)
        Card {
            sessions.sortedByDescending { it.updatedAt }.take(30).forEach { session ->
                val title = session.title ?: session.id.take(8)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (session.id in archived) "📦 " else "") + title,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { newTitle = session.title.orEmpty(); renaming = session }) {
                        Text(stringResource(R.string.dsh_sessions_rename), fontSize = 11.sp)
                    }
                    TextButton(onClick = {
                        val nowArchived = session.id !in archived
                        val ok = DshMaintenance.archiveSession(context, session.id, nowArchived)
                        report = if (ok) context.getString(if (nowArchived) R.string.dsh_sessions_archived else R.string.dsh_sessions_unarchived)
                        else context.getString(R.string.dsh_sessions_failed)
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
        report?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
                    val sessionId = session.id
                    val title = newTitle.trim()
                    renaming = null
                    scope.launch {
                        val ok = DshMaintenance.renameSession(context, sessionId, title)
                        report = if (ok) context.getString(R.string.dsh_sessions_renamed)
                        else context.getString(R.string.dsh_sessions_failed)
                        refresh()
                    }
                }) { Text(stringResource(R.string.dsh_sessions_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Anulează") } }
        )
    }

    deleting?.let { session ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.dsh_sessions_delete)) },
            text = { Text(stringResource(R.string.dsh_sessions_delete_confirm, session.title ?: session.id.take(8))) },
            confirmButton = {
                TextButton(onClick = {
                    val ok = DshMaintenance.deleteSession(context, session.id)
                    report = if (ok) context.getString(R.string.dsh_sessions_deleted) else context.getString(R.string.dsh_sessions_failed)
                    deleting = null
                    refresh()
                }) { Text(stringResource(R.string.dsh_sessions_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Anulează") } }
        )
    }
}

@Composable
private fun DshMaintenancePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by AgentProvisioner.busy.collectAsState()
    var report by remember { mutableStateOf<String?>(null) }
    var pruning by remember { mutableStateOf(false) }

    Page("Întreținere", onBack) {
        Text(
            "Rescrie rândurile pe care le folosește pluginul dsh-antigem și curăță sesiunile care nu conțin nimic.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card {
            Line("Plugin", if (DshMaintenance.pluginDir(context).isDirectory) "instalat" else "lipsește")
            Button(
                enabled = busy == null,
                onClick = {
                    scope.launch(Dispatchers.IO) {
                        val result = DshMaintenance.rewriteRows(context)
                        withContext(Dispatchers.Main) { report = result }
                    }
                }
            ) { Text("Rescrie rândurile MCP") }
            FilledTonalButton(
                enabled = busy == null && !pruning,
                onClick = {
                    pruning = true
                    scope.launch {
                        val removed = runCatching { DshMaintenance.pruneEmptySessions(context) }.getOrDefault(0)
                        pruning = false
                        report = if (removed > 0) "$removed sesiuni goale șterse." else "Nicio sesiune goală."
                    }
                }
            ) { Text(if (pruning) "Se curăță…" else "Șterge sesiunile goale") }
            report?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun DshHostPage(prefs: DshPreferences, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = prefs.host.collectAsState().value
    val fullAccess = prefs.fullAccess.collectAsState().value
    val idleStop = prefs.idleStopMinutes.collectAsState().value
    val web = prefs.web.collectAsState().value
    val webPort by prefs.webPort.collectAsState()
    var portText by remember(webPort) { mutableStateOf(webPort.takeIf { it > 0 }?.toString().orEmpty()) }
    var report by remember { mutableStateOf<String?>(null) }

    Page("Gazdă și permisiuni", onBack) {
        Card {
            Toggle(
                title = stringResource(R.string.dsh_settings_bridge_host),
                subtitle = if (host == DshHostKind.BRIDGE) stringResource(R.string.dsh_settings_bridge_on)
                else stringResource(R.string.dsh_settings_bridge_off),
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
            Toggle(
                title = stringResource(R.string.dsh_settings_full_access),
                subtitle = if (fullAccess) stringResource(R.string.dsh_settings_full_on)
                else stringResource(R.string.dsh_settings_full_off),
                checked = fullAccess,
                onChange = { prefs.setFullAccess(it) }
            )
            Toggle(
                title = stringResource(R.string.dsh_settings_idle_stop),
                subtitle = if (idleStop > 0) stringResource(R.string.dsh_settings_idle_stop_on, idleStop)
                else stringResource(R.string.dsh_settings_idle_stop_off),
                checked = idleStop > 0,
                onChange = { prefs.setIdleStopMinutes(if (it) DshPreferences.DEFAULT_IDLE_STOP_MINUTES else 0) }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 10, 30, 120).forEach { minutes ->
                    Chip(
                        selected = idleStop == minutes,
                        label = if (minutes == 0) "0 (off)" else "$minutes min",
                        onClick = { prefs.setIdleStopMinutes(minutes) },
                    )
                }
            }
            Text(
                "idle_stop_minutes se scrie în patchul profilului; DSH îl citește din config.json al bridge-ului, " +
                    "care nu este implementat în acest fork.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Card {
            fun patchReport() {
                // The patch write probes the bridge port; keep it off the touch thread.
                scope.launch(Dispatchers.IO) {
                    val result = DshMaintenance.applyRoutePatch(context)
                    withContext(Dispatchers.Main) { report = result }
                }
            }
            Toggle(
                title = "web (acces browser)",
                subtitle = if (web) "Pornit în configul local" else "Oprit (implicit)",
                checked = web,
                onChange = { prefs.setWeb(it); patchReport() },
            )
            OutlinedTextField(
                value = portText,
                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                label = { Text("web_port (0 = port implicit)", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(
                onClick = {
                    prefs.setWebPort(portText.toIntOrNull() ?: 0)
                    patchReport()
                },
            ) { Text("Salvează web_port în patch", fontSize = 12.sp) }
            Text(
                "web / web_port: oglindă în patch; pornirea efectivă a serverului web al bridge-ului necesită " +
                    "GET/POST /api/dsh/config, absent aici.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            report?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

// ── small building blocks ──────────────────────────────────────────────────

@Composable
private fun Page(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Înapoi") }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        content()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column { content() }
    }
}

@Composable
private fun GroupRow(glyph: String, title: String, summary: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(glyph, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(summary, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun Chip(selected: Boolean, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(label, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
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
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private val SERVER_LABELS = listOf(
    "antigem" to "AntiGem",
    "browser" to "Browser",
    "terminal" to "Terminal",
    "google_flow" to "Google Flow",
    "custom_plugin_developer" to "Plugin developer",
    "android_automation" to "Android automation",
    "notes" to "Notes",
    "theme" to "Theme",
)

/** `id=ENV; id2=ENV2` -> `custom_key_envs`; malformed pairs are dropped. */
private fun parseEnvPairs(raw: String): Map<String, String> = raw.split(';', ',')
    .mapNotNull { pair ->
        val id = pair.substringBefore('=', "").trim()
        val env = pair.substringAfter('=', "").trim()
        if (id.isBlank() || env.isBlank()) null else id to env
    }.toMap()

/** `low=low; high=high` -> the map DSH validates; unknown levels and empty wire values are dropped. */
/** The seven levels `llm-pi-ai` validates a profile against (its THINKING_LEVELS, in escalation order). */
private val DSH_THINKING_LEVELS = listOf("off", "minimal", "low", "medium", "high", "xhigh", "max")

/** Pairs `parseEfforts` had to drop: a level the harness does not know, or a pair with nothing on one side. */
private fun ignoredEfforts(raw: String): List<String> = raw.split(';', ',')
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .filter { pair ->
        val level = pair.substringBefore('=', "").trim().lowercase()
        level !in DSH_THINKING_LEVELS || pair.substringAfter('=', "").trim().isEmpty()
    }

private fun parseEfforts(raw: String): Map<String, String> {
    val allowed = DSH_THINKING_LEVELS.toSet()
    return raw.split(';', ',')
        .mapNotNull { pair ->
            val level = pair.substringBefore('=', "").trim().lowercase()
            val wire = pair.substringAfter('=', "").trim()
            if (level !in allowed || wire.isEmpty()) null else level to wire
        }
        .toMap()
}

/** The row the Agents screen uses to open this screen; kept here so both stay one piece of UI. */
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
        IconButton(onClick = onClick) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.dsh_settings_open)
            )
        }
    }
}
