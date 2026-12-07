package com.example.gemini.ui.dsh

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.agent.dsh.DshPluginsAnswer
import com.example.gemini.data.agent.opencode.a
import com.example.gemini.data.agent.opencode.bool
import com.example.gemini.data.agent.opencode.long
import com.example.gemini.data.agent.opencode.o
import com.example.gemini.data.agent.opencode.obj
import com.example.gemini.data.agent.opencode.str
import com.example.gemini.theme.QuotaAmber
import com.example.gemini.theme.QuotaRed
import com.example.gemini.ui.claude.ClaudeCard
import com.example.gemini.ui.components.AppToastHelper
import com.example.gemini.ui.components.ChatToastType
import com.example.gemini.ui.components.DshAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale

private fun dpToast(msg: String, ok: Boolean = true) =
    AppToastHelper.showToast(msg, if (ok) ChatToastType.SUCCESS else ChatToastType.ERROR)

private const val DP_MAX_LINE_CHARS = 400
private const val DP_INSTALL = "install"
private const val DP_UPDATE = "update"

/** The chat-link plugin the bridge writes itself (managed like the bridge's bundles, never the user's). */
private const val DP_WEB_LINK_PACKAGE = "antigem-dsh-web"

/** `owner/repo` (optionally `#ref`): GitHub's shorthand, which dsh only takes as `github:owner/repo`. */
private val DP_GITHUB_SHORT = Regex("^[A-Za-z0-9][A-Za-z0-9_.-]*/[A-Za-z0-9_.-]+(#\\S+)?$")
private val DP_ANSI = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

/** One row a bundle's patch adds; [entryId] links it to its live plugin entry while the bundle is loaded. */
private data class DpRow(val rowId: String, val title: String, val description: String, val entryId: String?)

/** A live plugin entry (`plugins[]`): its switch. */
private data class DpEntry(val enabled: Boolean, val readOnlyReason: String?, val fiberPhase: String?)

private data class DpBundle(
    val name: String,
    val title: String,
    val description: String,
    val version: String?,
    val official: Boolean,
    /** installation (shipped with dsh) | profile (installed into the profile) | missing (offered, not downloaded). */
    val availability: String,
    val enabled: Boolean,
    val installed: Boolean,
    val optional: Boolean,
    val removable: Boolean,
    /** How dsh updates it: registry | git; null when it can't. */
    val update: String?,
    val readOnlyReason: String?,
    val errorCode: String?,
    val errorDiagnostic: String?,
    val listedByDefault: Boolean,
    /** For an offered bundle: the spec that installs it. */
    val installSpec: String?,
    /** For an installed plugin: where it came from (npm spec, git URL…). */
    val source: String?,
    val rows: List<DpRow>
) {
    val missing: Boolean get() = availability == "missing"

    /** Anything on can be switched off; shipped optional bundles and installed plugins can be switched on. */
    val switchable: Boolean get() = readOnlyReason == null && (enabled || (!missing && (optional || installed)))

    /** dsh's own app hides it unless it is on or installed. */
    val unlisted: Boolean get() = !listedByDefault && !enabled && !installed
}

private data class DpList(val bundles: List<DpBundle>, val plugins: Map<String, DpEntry>)

/** What "Check" found for [spec]. */
private data class DpInspect(val spec: String, val ok: Boolean, val title: String, val lines: List<String>)

private data class DpVersion(
    val version: String,
    val tags: List<String>,
    val prerelease: Boolean,
    val deprecated: String?,
    val bundle: Boolean,
    val incompatible: Boolean,
    val published: String?
) {
    val usable: Boolean get() = bundle && !incompatible
}

/** The newer versions of [bundle], or why there are none ([refused]). */
private data class DpVersionPick(val bundle: DpBundle, val installed: String?, val versions: List<DpVersion>, val omitted: Int, val refused: String?)

/** A plugin manager change's outcome (dsh's ChangeResult). */
private class DpOutcome(
    val application: String?,
    val message: String?,
    val pendingBuilds: List<String>,
    val bundle: String?,
    val outputTail: String?
) {
    val ok: Boolean get() = application != "failed" && application != "cancelled"
    val cancelled: Boolean get() = application == "cancelled"
    val overridden: Boolean get() = application == "overridden"
    val restart: Boolean get() = application == "restart-required"
}

// ---- parsing (the list is ~600 KB: parsed off the main thread)

private fun JsonArray?.dpStrings(): List<String> =
    orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

/** dsh's display metadata: a plain string or {en, de, …}; in [lang], else English, else any. */
private fun JsonElement?.dpLocalized(lang: String): String? {
    val text = when (this) {
        is JsonObject -> this.str(lang) ?: this.str("en") ?: values.firstNotNullOfOrNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        is JsonPrimitive -> if (isString) content else null
        else -> null
    }
    return text?.trim()?.takeIf { it.isNotEmpty() }
}

private fun dpUiLanguage(): String = Locale.getDefault().language.lowercase()

private fun dpParseList(answer: DshPluginsAnswer, lang: String): DpList {
    // AntiGem's own bundles (managed) and dsh's other app surfaces (unsupported) are not the user's to switch
    val hidden = (answer.raw.a("managed").dpStrings() + answer.raw.a("unsupported").dpStrings()).toSet()
    val res = answer.result.obj()
    val plugins = res.a("plugins").orEmpty().mapNotNull { e ->
        val p = e.obj() ?: return@mapNotNull null
        val id = p.str("entryId") ?: return@mapNotNull null
        id to DpEntry(p.bool("enabled") == true, p.str("readOnlyReason"), p.str("fiberPhase"))
    }.toMap()
    val bundles = res.a("bundles").orEmpty().mapNotNull { e ->
        val b = e.obj() ?: return@mapNotNull null
        val name = b.str("name") ?: return@mapNotNull null
        if (name in hidden || name.startsWith(DP_WEB_LINK_PACKAGE)) return@mapNotNull null
        val meta = b.o("meta")
        val target = b.o("installTarget")
        val error = b.o("error")
        DpBundle(
            name = name,
            title = meta?.get("title").dpLocalized(lang) ?: name,
            description = meta?.get("description").dpLocalized(lang) ?: b.str("description").orEmpty(),
            version = b.str("version") ?: target.str("version"),
            official = b.bool("official") == true,
            availability = b.str("availability") ?: "installation",
            enabled = b.bool("enabled") == true,
            installed = b.bool("installed") == true,
            optional = b.bool("optional") == true,
            removable = b.bool("removable") == true,
            update = b.str("update"),
            readOnlyReason = b.str("readOnlyReason"),
            errorCode = error.str("code"),
            errorDiagnostic = error.str("diagnostic")?.trim()?.take(300)?.takeIf { it.isNotEmpty() },
            listedByDefault = b.bool("listedByDefault") != false,
            installSpec = target.str("spec"),
            source = b.str("source"),
            rows = b.a("rows").orEmpty().mapNotNull { r ->
                val ro = r.obj() ?: return@mapNotNull null
                val rowId = ro.str("rowId") ?: return@mapNotNull null
                val rm = ro.o("meta")
                DpRow(
                    rowId = rowId,
                    title = rm?.get("title").dpLocalized(lang) ?: ro.str("moduleName") ?: rowId,
                    description = rm?.get("description").dpLocalized(lang).orEmpty(),
                    entryId = ro.str("entryId")
                )
            }.distinctBy { it.rowId }
        )
    }.distinctBy { it.name } // list keys are bundle names: a repeat would crash the list
    return DpList(bundles, plugins)
}

/** A dsh package named without a version ("@deepseek-ai/dsh-subagent-codex"). */
private val DP_OFFICIAL_BARE = Regex("^@deepseek-ai/[a-z0-9._-]+$")

/**
 * What the user typed, as dsh's spec parser takes it (`owner/repo` → `github:owner/repo`). dsh's own packages are
 * released together: one named without a version gets the installed dsh's ([dshVersion]).
 */
private fun dpNormalizeSpec(raw: String, dshVersion: String = ""): String {
    val s = raw.trim()
    return when {
        DP_GITHUB_SHORT.matches(s) -> "github:$s"
        s.startsWith("github.com/", ignoreCase = true) -> "https://$s"
        dshVersion.isNotBlank() && DP_OFFICIAL_BARE.matches(s) -> "$s@$dshVersion"
        else -> s
    }
}

private fun dpOutcome(result: JsonElement?): DpOutcome {
    val o = result.obj()
    val err = o.o("error")
    val pkg = o.o("packageResult")
    val why = listOfNotNull(
        err.str("code")?.let { dpErrorText(it) },
        dpPackageFailure(pkg.str("kind")),
        err.str("diagnostic")?.trim()?.take(300)?.takeIf { it.isNotEmpty() }
    ).distinct().joinToString(". ").ifEmpty { null }
    return DpOutcome(o.str("application"), why, o.a("pendingBuilds").dpStrings(), o.str("bundle"), pkg.str("output"))
}

/** dsh's ManagementError codes and read-only reasons. */
private fun dpErrorText(code: String): String = when (code) {
    "management-required" -> DshL.dsh.plugins.neededByDeepseekHarnessItself
    "unaddressable" -> DshL.dsh.plugins.cantBeSwitchedOnItsOwn
    "unknown-plugin" -> DshL.dsh.plugins.deepseekHarnessDoesntKnowThisPlugin
    "invalid-spec" -> DshL.dsh.plugins.notAPackageNameRepositoryOr
    "already-installed" -> DshL.dsh.plugins.alreadyInstalled
    "ambiguous-install" -> DshL.dsh.plugins.thePackageDoesntSayClearlyWhich
    "not-bundle" -> DshL.dsh.plugins.notADeepseekHarnessPluginBundle
    "not-removable" -> DshL.dsh.plugins.itCantBeRemoved
    "stop-profile" -> DshL.dsh.plugins.itIsLoadedDeepseekHarnessHas
    "bundle-in-use" -> DshL.dsh.plugins.anotherBundleUsesIt
    "stale-approval" -> DshL.dsh.plugins.theApprovalIsOutOfDate
    "incompatible-version" -> DshL.dsh.plugins.madeForAnotherDeepseekHarnessVersion
    "unsupported-platform" -> DshL.dsh.plugins.notAvailableOnThisDevice
    "unexpected-package" -> DshL.dsh.plugins.theDownloadInstalledAnotherPackageThan
    "operation-error" -> DshL.dsh.plugins.thePluginManagerFailed
    else -> code
}

/** How a pnpm run failed (dsh's PluginInstallFailureKind). */
private fun dpPackageFailure(kind: String?): String? = when (kind) {
    "pnpm-missing" -> "pnpm is not installed on the server"
    "timeout" -> DshL.dsh.plugins.theDownloadStoppedMakingProgress
    "not-found" -> DshL.dsh.plugins.packageNotFound
    "no-matching-version" -> DshL.dsh.plugins.noMatchingVersion
    "network" -> DshL.dsh.plugins.networkError
    "disk-full" -> DshL.dsh.plugins.notEnoughFreeSpace
    "permission" -> DshL.dsh.plugins.permissionDenied
    "build-blocked" -> DshL.dsh.plugins.itsInstallScriptsNeedYourApproval
    "integrity" -> DshL.dsh.plugins.theDownloadIsDamaged
    else -> null
}

private fun dpVersionPick(b: DpBundle, result: JsonElement): DpVersionPick {
    val o = result.obj()
    val refused = o.str("errorCode")?.let { dpErrorText(it) } ?: o.str("refused")
    val versions = o.a("versions").orEmpty().mapNotNull { v ->
        val vo = v.obj() ?: return@mapNotNull null
        val version = vo.str("version") ?: return@mapNotNull null
        DpVersion(
            version = version,
            tags = vo.a("tags").dpStrings(),
            prerelease = vo.bool("prerelease") == true,
            deprecated = vo.str("deprecated"),
            bundle = vo.bool("bundle") == true,
            incompatible = vo.bool("incompatible") == true,
            published = vo.str("published")
        )
    }
    return DpVersionPick(b, o.str("installed"), versions, o.long("omitted")?.toInt() ?: 0, refused)
}

// ---- page

/**
 * Settings → DeepSeek Harness → Plugins. dsh's own plugin manager through the bridge's /api/dsh/plugins routes.
 * There is no hot reload: a change applies when dsh restarts, which the bridge does on dsh's next idle use (or at once
 * with "Restart now").
 */
@Composable
fun DshPluginsPage(ctl: DshSettingsController) {
    val client = ctl.client
    val settings = ctl.settings
    val dshVersion = ""
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)

    var data by remember { mutableStateOf<DpList?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    // the list call starts (or restarts) dsh when needed: ~15 s
    var slow by remember { mutableStateOf(false) }
    val ops = remember { mutableStateMapOf<String, String>() } // bundle name / "p:" + entry id → running action
    var expanded by remember { mutableStateOf(emptySet<String>()) }
    var showUnlisted by remember { mutableStateOf(false) }

    val settingsPending by settings.restartPending.collectAsState()
    var pending by remember { mutableStateOf(false) }
    var confirmRestart by remember { mutableStateOf(false) }
    var restarting by remember { mutableStateOf(false) }

    var spec by remember { mutableStateOf("") }
    var inspecting by remember { mutableStateOf(false) }
    var inspect by remember { mutableStateOf<DpInspect?>(null) }
    var installing by remember { mutableStateOf(false) }
    var installResult by remember { mutableStateOf<String?>(null) }

    var toRemove by remember { mutableStateOf<DpBundle?>(null) }
    var versionPick by remember { mutableStateOf<DpVersionPick?>(null) }

    LaunchedEffect(settingsPending) { if (settingsPending) pending = true }

    suspend fun reload() {
        loading = true
        slow = false
        val timer = scope.launch { delay(2_500); slow = true }
        val lang = dpUiLanguage()
        val r = withContext(Dispatchers.Default) {
            client.plugins().mapCatching { ans -> Triple(ans.restartPending, dpParseList(ans, lang), ans.cached) }
        }
        timer.cancel()
        r.onSuccess { (restart, list, _) ->
            data = list
            pending = restart
            error = null
        }.onFailure { error = it.message ?: DshL.dsh.plugins.couldNotListThePlugins }
        loading = false
        slow = false
    }

    /** One plugin manager change for [key]; [done] (on success) is the toast. Then the list is read again. */
    fun change(key: String, action: String, call: suspend () -> Result<DshPluginsAnswer>, done: (DpOutcome) -> String) {
        if (ops.containsKey(key)) return
        ops[key] = action
        scope.launch {
            withContext(Dispatchers.Default) { call() }
                .onSuccess { ans ->
                    val out = dpOutcome(ans.result)
                    if (ans.restartPending || out.restart) pending = true
                    if (out.ok) dpToast(done(out)) else dpToast(out.message ?: DshL.common.failed, ok = false)
                }
                .onFailure { dpToast(it.message ?: DshL.common.failed, ok = false) }
            ops.remove(key)
            reload()
        }
    }

    fun toggleBundle(b: DpBundle, on: Boolean) = change(b.name, "toggle", { client.setBundleEnabled(b.name, on) }) { out ->
        data = data?.let { d -> d.copy(bundles = d.bundles.map { if (it.name == b.name) it.copy(enabled = on) else it }) }
        when {
            out.overridden -> DshL.dsh.plugins.savedButAnotherSettingOverridesIt
            on -> DshL.dsh.plugins.titleIsOn(b.title)
            else -> DshL.dsh.plugins.titleIsOff(b.title)
        }
    }

    fun togglePlugin(row: DpRow, entryId: String, on: Boolean) = change("p:$entryId", "toggle", { client.setPluginEnabled(entryId, on) }) { out ->
        data = data?.let { d ->
            val entry = d.plugins[entryId]?.copy(enabled = on) ?: DpEntry(on, null, null)
            d.copy(plugins = d.plugins + (entryId to entry))
        }
        when {
            out.overridden -> DshL.dsh.plugins.savedButAnotherSettingOverridesIt
            on -> DshL.dsh.plugins.titleIsOn(row.title)
            else -> DshL.dsh.plugins.titleIsOff(row.title)
        }
    }

    fun removeBundle(b: DpBundle) = change(b.name, "remove", { client.removePlugin(b.name) }) { DshL.dsh.plugins.removedTitle(b.title) }

    fun install(installSpec: String) {
        if (installing || installSpec.isBlank()) return
        installing = true
        installResult = null
        scope.launch {
            val r = withContext(Dispatchers.Default) { client.installPlugin(installSpec, "agm-${System.currentTimeMillis()}") }
            r.onSuccess { ans ->
                val out = dpOutcome(ans.result)
                if (ans.restartPending || out.restart) pending = true
                val text = when {
                    out.cancelled -> DshL.dsh.plugins.installCancelled
                    out.ok -> DshL.dsh.plugins.installedName(out.bundle ?: installSpec)
                    else -> dpInstallFailed(out.message)
                }
                installResult = text
                if (out.ok) {
                    dpToast(text)
                    spec = ""
                    inspect = null
                } else if (!out.cancelled) dpToast(text, ok = false)
            }.onFailure {
                val text = dpInstallFailed(it.message)
                installResult = text
                dpToast(text, ok = false)
            }
            installing = false
            reload()
        }
    }

    fun updateBundle(b: DpBundle, version: String) {
        if (ops.containsKey(b.name)) return
        ops[b.name] = "update"
        scope.launch {
            withContext(Dispatchers.Default) { client.updatePlugin(b.name, version, "agm-${System.currentTimeMillis()}") }
                .onSuccess { ans ->
                    val o = ans.result.obj()
                    val out = dpOutcome(o?.get("result") ?: ans.result)
                    if (ans.restartPending || out.restart) pending = true
                    val to = o.str("to") ?: version
                    val text = when {
                        out.cancelled -> DshL.dsh.plugins.updateCancelled
                        out.ok -> DshL.dsh.plugins.updatedTitleToTo(b.title, to)
                        else -> dpUpdateFailed(out.message)
                    }
                    if (!out.cancelled) dpToast(text, ok = out.ok)
                }
                .onFailure { dpToast(dpUpdateFailed(it.message), ok = false) }
            ops.remove(b.name)
            reload()
        }
    }

    fun inspectSpec() {
        val s = dpNormalizeSpec(spec, dshVersion)
        if (s.isEmpty() || inspecting) return
        inspecting = true
        inspect = null
        scope.launch {
            val r = withContext(Dispatchers.Default) { client.inspectPlugin(s) }
            inspect = r.fold({ dpInspectView(s, it.result) }, { DpInspect(s, false, DshL.common.failed, listOfNotNull(it.message)) })
            inspecting = false
        }
    }

    fun openVersions(b: DpBundle) {
        if (ops.containsKey(b.name)) return
        ops[b.name] = "versions"
        scope.launch {
            withContext(Dispatchers.Default) { client.pluginVersions(b.name) }
                .onSuccess { ans ->
                    val pick = dpVersionPick(b, ans.result)
                    val refused = pick.refused
                    when {
                        refused != null -> dpToast(refused, ok = false)
                        pick.versions.isEmpty() -> dpToast(DshL.dsh.plugins.titleIsUpToDate(b.title))
                        else -> versionPick = pick
                    }
                }
                .onFailure { dpToast(it.message ?: DshL.common.failed, ok = false) }
            ops.remove(b.name)
        }
    }

    LaunchedEffect(Unit) { reload() }

    val d = data
    LazyColumn(
        Modifier.fillMaxSize(), state = listState,
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "head") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(DshL.dsh.plugins.pluginsAddToolsServicesAndPanels, fontSize = 12.sp, color = muted, modifier = Modifier.weight(1f))
                IconButton(onClick = { scope.launch { reload() } }, enabled = !loading) {
                    Icon(Icons.Outlined.Refresh, DshL.common.refresh)
                }
            }
        }
        if (loading) item(key = "loading") { DpLoading(hasData = d != null, slow = slow) }
        error?.let { e ->
            item(key = "error") {
                Column {
                    Text(e, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                    if (d == null && !loading) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { scope.launch { reload() } }) { Text(DshL.common.tryAgain) }
                    }
                }
            }
        }
        if (pending) item(key = "restart") { DpRestartBanner(restarting) { confirmRestart = true } }
        item(key = "install") {
            val normalized = dpNormalizeSpec(spec, dshVersion)
            DpInstallCard(
                spec = spec,
                normalized = normalized,
                onSpec = { typed ->
                    spec = typed
                    if (inspect?.spec != dpNormalizeSpec(typed, dshVersion)) inspect = null
                },
                inspecting = inspecting,
                inspect = inspect?.takeIf { it.spec == normalized },
                busy = installing,
                result = installResult,
                onCheck = { inspectSpec() },
                onInstall = { install(normalized) }
            )
        }
        if (d != null) {
            val unlisted = d.bundles.count { it.unlisted }
            val shown = if (showUnlisted) d.bundles else d.bundles.filter { !it.unlisted }
            val order = compareBy<DpBundle>({ !it.enabled }, { it.title.lowercase() })
            val mine = shown.filter { it.installed }.sortedWith(order)
            val offered = shown.filter { !it.installed && it.missing }.sortedWith(order)
            val shipped = shown.filter { !it.installed && !it.missing }.sortedWith(order)

            fun bundleItems(list: List<DpBundle>) = items(list.size, key = { i -> "b_${list[i].name}" }) { i ->
                val b = list[i]
                DpBundleCard(
                    b = b,
                    plugins = d.plugins,
                    ops = ops,
                    open = b.name in expanded,
                    busy = installing,
                    onOpen = { expanded = if (b.name in expanded) expanded - b.name else expanded + b.name },
                    onToggle = { on -> toggleBundle(b, on) },
                    onTogglePlugin = { row, entryId, on -> togglePlugin(row, entryId, on) },
                    onUpdate = { openVersions(b) },
                    onRemove = { toRemove = b },
                    onInstall = { b.installSpec?.let { s -> install(s) } }
                )
            }

            item(key = "h_mine") { DpSection(DshL.dsh.plugins.yourPlugins) }
            if (mine.isEmpty()) item(key = "none_mine") { DpHint(DshL.dsh.plugins.noneYetInstallOneAboveOr) }
            bundleItems(mine)
            if (shipped.isNotEmpty()) {
                item(key = "h_shipped") {
                    SearchableSetting(
                        com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.plugins.shippedWithDeepseekHarness,
                        hint = DshL.dsh.plugins.switchedOnABundleLoadsWhen, keywords = "bundled builtin plugins", page = "PLUGINS"
                    ) {
                        DpSection(DshL.dsh.plugins.shippedWithDeepseekHarness, DshL.dsh.plugins.switchedOnABundleLoadsWhen)
                    }
                }
                bundleItems(shipped)
            }
            if (offered.isNotEmpty()) {
                item(key = "h_offered") {
                    SearchableSetting(
                        com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.plugins.officialPluginsToDownload,
                        keywords = "download install", page = "PLUGINS"
                    ) {
                        DpSection(DshL.dsh.plugins.officialPluginsToDownload)
                    }
                }
                bundleItems(offered)
            }
            if (unlisted > 0) item(key = "unlisted") {
                TextButton(onClick = { showUnlisted = !showUnlisted }) {
                    Text(if (showUnlisted) DshL.dsh.plugins.showFewer else DshL.dsh.plugins.showUnlistedMore(unlisted), color = DshAccent)
                }
            }
            item(key = "foot") { DpHint(DshL.dsh.plugins.pluginsAreNpmPackagesInstalledWith) }
        }
    }

    if (confirmRestart) AlertDialog(
        onDismissRequest = { if (!restarting) confirmRestart = false },
        title = { Text(DshL.dsh.plugins.restartDeepseekHarnessNow, fontWeight = FontWeight.Bold) },
        text = { Text(DshL.dsh.plugins.runningRepliesStopPluginChangesApply, fontSize = 13.5.sp) },
        confirmButton = {
            TextButton(enabled = !restarting, onClick = {
                restarting = true
                ctl.restartServer { err ->
                    restarting = false
                    confirmRestart = false
                    if (err != null) dpToast(DshL.dsh.plugins.restartFailedErr(err), ok = false)
                    else {
                        dpToast(DshL.dsh.plugins.deepseekHarnessRestarted)
                        pending = false
                        scope.launch { reload() }
                    }
                }
            }) { Text(if (restarting) DshL.common.restarting else DshL.dsh.plugins.restartNow, color = DshAccent) }
        },
        dismissButton = { TextButton(onClick = { confirmRestart = false }, enabled = !restarting) { Text(DshL.common.cancel) } }
    )

    toRemove?.let { b ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("Remove ${b.title}?", fontWeight = FontWeight.Bold) },
            text = { Text(DshL.dsh.plugins.itIsUninstalledFromDeepseekHarness, fontSize = 13.5.sp) },
            confirmButton = {
                TextButton(onClick = { toRemove = null; removeBundle(b) }) { Text(DshL.common.remove, color = QuotaRed) }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text(DshL.common.cancel) } }
        )
    }

    versionPick?.let { p ->
        DpVersionDialog(p, onDismiss = { versionPick = null }) { version ->
            versionPick = null
            updateBundle(p.bundle, version)
        }
    }
}

private fun dpInstallFailed(why: String?): String =
    if (why.isNullOrBlank()) DshL.dsh.plugins.installFailed else DshL.dsh.plugins.installFailedWhy(why)

private fun dpUpdateFailed(why: String?): String =
    if (why.isNullOrBlank()) DshL.dsh.plugins.updateFailed else DshL.dsh.plugins.updateFailedWhy(why)

private fun dpInspectView(spec: String, result: JsonElement): DpInspect {
    val o = result.obj()
    val ok = o?.str("status") != "not-found"
    val title = o?.o("meta")?.get("title").dpLocalized(dpUiLanguage())
        ?: o?.str("bundle")
        ?: spec
    val lines = listOfNotNull(
        o?.str("version")?.let { "v$it" },
        o?.str("description")?.takeIf { it.isNotBlank() },
        o?.str("status")?.takeIf { it != "ok" }
    )
    return DpInspect(spec, ok, title, lines)
}

private fun dpAvailabilityText(b: DpBundle): String? = when {
    b.installed && b.missing -> DshL.dsh.plugins.itsFilesAreMissing
    b.availability == "installation" -> DshL.common.builtIn
    b.availability == "profile" -> DshL.common.installed
    b.missing -> DshL.common.notInstalled
    else -> null
}

// ---- small pieces

@Composable
private fun DpHint(text: String, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text, fontSize = 11.5.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    )
}

@Composable
private fun DpSection(title: String, hint: String? = null) {
    Column(Modifier.padding(top = 6.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        hint?.let { DpHint(it) }
    }
}

@Composable
private fun DpBadge(text: String) {
    Text(
        text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = DshAccent,
        modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(6.dp))
            .background(DshAccent.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 1.dp)
    )
}

@Composable
private fun DpProgress(action: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = DshAccent)
        Spacer(Modifier.width(6.dp))
        Text(
            when (action) {
                "remove" -> DshL.common.removing
                "update" -> DshL.common.updating
                "versions" -> DshL.common.checking
                else -> DshL.common.working
            },
            fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = DshAccent
        )
    }
}

@Composable
private fun DpLoading(hasData: Boolean, slow: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        if (hasData) LinearProgressIndicator(Modifier.fillMaxWidth(), color = DshAccent)
        if (!hasData || slow) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!hasData) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = DshAccent)
                Spacer(Modifier.width(8.dp))
            }
            Column {
                Text(
                    if (slow) DshL.dsh.plugins.startingDeepseekHarness else DshL.common.loading,
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                if (slow) DpHint(DshL.dsh.plugins.thisCanTakeAbout15Seconds)
            }
        }
    }
}

@Composable
private fun DpRestartBanner(restarting: Boolean, onRestart: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(QuotaAmber.copy(alpha = 0.14f)).padding(14.dp)
    ) {
        Text(DshL.dsh.plugins.appliesWhenDeepseekHarnessRestartsIt, fontSize = 12.5.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onRestart, enabled = !restarting) {
            Text(if (restarting) DshL.common.restarting else DshL.dsh.plugins.restartNow, fontSize = 12.sp, color = DshAccent)
        }
    }
}

@Composable
private fun DpInstallCard(
    spec: String,
    normalized: String,
    onSpec: (String) -> Unit,
    inspecting: Boolean,
    inspect: DpInspect?,
    busy: Boolean,
    result: String?,
    onCheck: () -> Unit,
    onInstall: () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    ClaudeCard(Modifier.searchableSetting(
        com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.plugins.installAPlugin,
        hint = DshL.dsh.plugins.anNpmPackageNameAGithub, keywords = "npm github package add", page = "PLUGINS"
    )) {
        Text(DshL.dsh.plugins.installAPlugin, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        DpHint(DshL.dsh.plugins.anNpmPackageNameAGithub)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = spec, onValueChange = onSpec, singleLine = true, enabled = !busy,
            placeholder = { Text("@scope/name, owner/repo or URL") },
            modifier = Modifier.fillMaxWidth()
        )
        if (normalized.isNotEmpty() && normalized != spec.trim()) DpHint(DshL.dsh.plugins.installsNormalized(normalized))
        Row(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onCheck, enabled = normalized.isNotEmpty() && !inspecting) {
                if (inspecting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = DshAccent)
                else Text(DshL.common.check, fontSize = 12.sp)
            }
            Button(
                onClick = onInstall, enabled = normalized.isNotEmpty() && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = DshAccent)
            ) { Text(DshL.common.install, fontSize = 12.sp) }
        }
        inspect?.let { v ->
            val tint = if (v.ok) DshAccent else MaterialTheme.colorScheme.error
            Column(
                Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.08f)).padding(10.dp)
            ) {
                Text(
                    v.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    color = if (v.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                )
                v.lines.forEach { line -> Text(line, fontSize = 11.5.sp, color = muted) }
            }
        }
        result?.let { Text(it, fontSize = 12.sp, color = muted, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
private fun DpBundleCard(
    b: DpBundle,
    plugins: Map<String, DpEntry>,
    ops: Map<String, String>,
    open: Boolean,
    busy: Boolean,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onTogglePlugin: (DpRow, String, Boolean) -> Unit,
    onUpdate: () -> Unit,
    onRemove: () -> Unit,
    onInstall: () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val op = ops[b.name]
    ClaudeCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(enabled = b.rows.isNotEmpty(), onClick = onOpen)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        b.title, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                    )
                    if (b.official) DpBadge(DshL.dsh.plugins.official)
                }
                val facts = listOfNotNull(b.version?.let { v -> "v$v" }, dpAvailabilityText(b), b.name.takeIf { it != b.title })
                if (facts.isNotEmpty()) DpHint(facts.joinToString(" · "), maxLines = 2)
            }
            if (b.rows.isNotEmpty()) IconButton(onClick = onOpen) {
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (open) DshL.common.collapse else DshL.common.expand)
            }
            when {
                op != null -> DpProgress(op)
                b.switchable -> Switch(
                    checked = b.enabled, onCheckedChange = onToggle,
                    // with a load error (e.g. not for this device) it can only be switched off
                    enabled = b.enabled || b.errorCode == null,
                    colors = SwitchDefaults.colors(checkedTrackColor = DshAccent),
                    modifier = Modifier.semantics { contentDescription = b.title }
                )
                b.readOnlyReason != null -> Switch(checked = b.enabled, onCheckedChange = null, enabled = false)
                else -> {}
            }
        }
        if (b.description.isNotBlank()) Text(
            b.description, fontSize = 11.5.sp, maxLines = if (open) 8 else 3, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), modifier = Modifier.padding(top = 2.dp)
        )
        b.readOnlyReason?.let { reason -> DpHint(dpErrorText(reason)) }
        b.errorCode?.let { code ->
            Text(
                listOfNotNull(dpErrorText(code), b.errorDiagnostic).joinToString(": "),
                fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error, maxLines = 4, overflow = TextOverflow.Ellipsis
            )
        }
        b.source?.let { s -> DpHint(DshL.dsh.plugins.fromS(s), maxLines = 1) }

        val canInstall = b.missing && !b.installed && b.installSpec != null
        val canUpdate = b.update == "registry"
        if (op == null && (canInstall || canUpdate || b.removable)) Row(
            Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (canInstall) Button(
                onClick = onInstall, enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = DshAccent)
            ) { Text(DshL.common.install, fontSize = 12.sp) }
            if (canUpdate) OutlinedButton(onClick = onUpdate, enabled = !busy) { Text(DshL.common.update, fontSize = 12.sp) }
            if (b.removable) OutlinedButton(onClick = onRemove, enabled = !busy) { Text(DshL.common.remove, fontSize = 12.sp, color = QuotaRed) }
        }

        if (open && b.rows.isNotEmpty()) Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // rows have a live entry (and so a switch) only while the bundle is loaded
            val live = b.rows.any { r -> r.entryId?.let { plugins.containsKey(it) } == true }
            if (!live) DpHint(
                if (b.enabled) DshL.dsh.plugins.itsPartsCanBeSwitchedOnce
                else DshL.dsh.plugins.switchItOnToSetIts
            )
            b.rows.forEach { r ->
                val id = r.entryId
                val entry = id?.let { plugins[it] }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        if (r.description.isNotBlank()) Text(
                            r.description, fontSize = 11.sp, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        entry?.readOnlyReason?.let { reason -> DpHint(dpErrorText(reason)) }
                    }
                    if (id != null && entry != null) {
                        if (ops["p:$id"] != null) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = DshAccent)
                        else Switch(
                            checked = entry.enabled,
                            onCheckedChange = { on -> onTogglePlugin(r, id, on) },
                            enabled = entry.readOnlyReason == null,
                            colors = SwitchDefaults.colors(checkedTrackColor = DshAccent),
                            modifier = Modifier.semantics { contentDescription = r.title }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DpVersionDialog(pick: DpVersionPick, onDismiss: () -> Unit, onUpdate: (String) -> Unit) {
    var chosen by remember(pick) {
        mutableStateOf(
            (pick.versions.firstOrNull { it.usable && !it.prerelease && it.deprecated == null }
                ?: pick.versions.firstOrNull { it.usable })?.version
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(DshL.dsh.plugins.updateTitle(pick.bundle.title), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                pick.installed?.let { installed -> DpHint(DshL.dsh.plugins.installedInstalled(installed)) }
                pick.versions.forEach { v ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = chosen == v.version, enabled = v.usable, role = Role.RadioButton) { chosen = v.version }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = chosen == v.version, onClick = { chosen = v.version }, enabled = v.usable,
                            colors = RadioButtonDefaults.colors(selectedColor = DshAccent),
                            modifier = Modifier.mergedIntoRow()
                        )
                        Column(Modifier.weight(1f)) {
                            Text(v.version, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            val facts = listOfNotNull(
                                v.tags.takeIf { it.isNotEmpty() }?.joinToString(", "),
                                v.published,
                                if (v.prerelease) DshL.dsh.plugins.preRelease else null,
                                v.deprecated?.let { why -> DshL.dsh.plugins.deprecatedWhy(why) },
                                if (!v.bundle) DshL.dsh.plugins.notAPluginBundle else null,
                                if (v.incompatible) DshL.dsh.plugins.madeForAnotherDeepseekHarnessVersion else null
                            )
                            if (facts.isNotEmpty()) DpHint(facts.joinToString(" · "))
                        }
                    }
                }
                if (pick.omitted > 0) DpHint(DshL.dsh.plugins.omittedMoreVersionsNotShown(pick.omitted))
            }
        },
        confirmButton = {
            TextButton(enabled = chosen != null, onClick = { chosen?.let(onUpdate) }) { Text(DshL.common.update, color = DshAccent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(DshL.common.cancel) } }
    )
}
