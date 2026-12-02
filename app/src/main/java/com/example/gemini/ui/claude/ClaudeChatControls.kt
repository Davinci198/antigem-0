package com.example.gemini.ui.claude

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.gemini.R
import com.example.gemini.ui.components.ScanFilter
import com.example.gemini.ui.components.ScanFilterChips
import com.example.gemini.ui.components.ScanAmber
import com.example.gemini.ui.components.ScanGreen
import com.example.gemini.ui.components.ScanKind
import com.example.gemini.ui.components.ScanRed
import com.example.gemini.ui.components.ModelSearchField
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.agent.claude.ClaudeAccountManager
import com.example.gemini.data.agent.claude.ClaudeChatBackend
import com.example.gemini.data.agent.claude.ClaudeProvider
import com.example.gemini.data.agent.claude.ClaudeProviderTestResult
import com.example.gemini.data.agent.claude.contextLabel
import com.example.gemini.data.agent.claude.thinkingLabel
import com.example.gemini.data.agent.claude.ClaudePreferences
import com.example.gemini.theme.QuotaAmber
import com.example.gemini.theme.QuotaGreen
import com.example.gemini.theme.QuotaRed
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.ui.agents.AgentSheetHeader
import com.example.gemini.ui.agents.CollapsibleSheetSection
import com.example.gemini.ui.agents.SegmentedSelector
import com.example.gemini.ui.agents.SheetSectionLabel
import com.example.gemini.ui.components.ClaudeAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun isoUtcSeconds(epochSeconds: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        .format(java.util.Date(epochSeconds * 1000))

private fun compactTokens(n: Long): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1000 -> "${n / 1000}k"
    else -> n.toString()
}

/**
 * Claude chat controls shown above the input: permission mode, effort, thinking, and the live indicators
 * (prompt-cache timer, context window, plan usage).
 */
@Composable
fun ClaudeControlsStrip(
    backend: ClaudeChatBackend,
    prefs: ClaudePreferences,
    modifier: Modifier = Modifier
) {
    val mode by backend.permissionMode.collectAsState()
    val effort by backend.effort.collectAsState()
    val thinking by backend.thinkingEnabled.collectAsState()
    val cache by backend.cacheInfo.collectAsState()
    val context by backend.contextUsage.collectAsState()
    val limits by backend.rateLimits.collectAsState()
    val modelInfos by backend.modelInfos.collectAsState()
    val selectedModel by backend.selectedModelId.collectAsState()
    val appliedEffort by backend.appliedEffort.collectAsState()
    val androidContext = androidx.compose.ui.platform.LocalContext.current
    // a control the CLI refused is reverted; say why
    LaunchedEffect(Unit) {
        backend.controlMessages.collect { android.widget.Toast.makeText(androidContext, it, android.widget.Toast.LENGTH_LONG).show() }
    }

    // a custom provider's model has none of Claude's model options
    val custom = ClaudeChatBackend.providerOf(selectedModel).isNotEmpty()
    val info = if (custom) null else modelInfos.find { it.value == selectedModel } ?: modelInfos.firstOrNull()
    var modeMenu by remember { mutableStateOf(false) }
    var effortMenu by remember { mutableStateOf(false) }
    var showContext by remember { mutableStateOf(false) }
    var showCache by remember { mutableStateOf(false) }

    // re-evaluate the cache timer every 30 s
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // permission mode
        ControlChip(
            text = permissionModeLabel(mode, LocalContext.current),
            icon = permissionModeIcon(mode),
            color = permissionModeColor(mode),
            highlighted = mode != "default",
            onClick = { modeMenu = true }
        )

        // effort
        val levels = info?.supportedEffortLevels.orEmpty()
        if (levels.isNotEmpty()) {
            ControlChip(
                // "Default" shows the level the process really runs when the CLI reported it
                text = stringResource(R.string.ccontrol_effort, effortLabel(effort, LocalContext.current)) + if (effort == null && appliedEffort != null) stringResource(R.string.ccontrol_effort_applied, effortLabel(appliedEffort, LocalContext.current)) else "",
                icon = Icons.Outlined.Speed,
                color = if (effort != null) ClaudeAccent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                highlighted = effort != null,
                onClick = { effortMenu = true }
            )
        }

        // thinking
        ControlChip(
            text = if (thinking) stringResource(R.string.ccontrol_thinking) else stringResource(R.string.ccontrol_no_thinking),
            icon = Icons.Outlined.Lightbulb,
            color = if (thinking) ClaudeAccent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            highlighted = thinking,
            onClick = { backend.setThinking(!thinking) }
        )

        // prompt cache
        cache?.let { c ->
            val left = c.anchorMs + c.ttlMs - now
            val warm = !c.compacted && c.ttlMs > 0 && left > 0
            ControlChip(
                text = if (warm) stringResource(R.string.ccontrol_cache_warm, ((left + 59_999) / 60_000)) else stringResource(R.string.ccontrol_cache_cold),
                icon = Icons.Outlined.Timer,
                color = if (warm) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                onClick = { showCache = true }
            )
        }

        // context window
        context?.let { ctx ->
            val pct = ctx.percentage
            ControlChip(
                text = stringResource(R.string.ccontrol_context_pct, pct.toInt()),
                icon = Icons.Outlined.DataUsage,
                color = usageColor(pct / 100.0),
                onClick = { showContext = true }
            )
        }

        // plan usage (live), only for Claude's own models
        limits["five_hour"]?.takeIf { !custom }?.let { w ->
            ControlChip(text = stringResource(R.string.ccontrol_5h, (w.utilization * 100).toInt()), icon = Icons.Outlined.Bolt, color = usageColor(w.utilization))
        }
    }

    if (modeMenu) {
        val autoSupported = !custom && info?.supportsAutoMode != false
        ClaudePermissionModeSheet(
            current = mode,
            modes = ClaudeChatBackend.PERMISSION_MODES.filter { (value, _) -> value != "auto" || autoSupported },
            note = if (autoSupported) {
                stringResource(R.string.ccontrol_auto_note)
            } else {
                stringResource(R.string.ccontrol_no_auto_note)
            },
            onSelect = { backend.setPermissionMode(it) },
            onDismiss = { modeMenu = false }
        )
    }
    if (effortMenu) {
        ClaudeEffortSheet(
            levels = info?.supportedEffortLevels.orEmpty(),
            current = effort,
            onSelect = { backend.setEffort(it) },
            onDismiss = { effortMenu = false }
        )
    }

    if (showContext) ClaudeContextDialog(backend) { showContext = false }

    if (showCache) {
        val c = cache
        AlertDialog(
            onDismissRequest = { showCache = false },
            title = { Text(stringResource(R.string.ccontrol_prompt_cache_title), fontWeight = FontWeight.Bold) },
            text = {
                val left = c?.let { it.anchorMs + it.ttlMs - now } ?: 0
                Text(
                    when {
                        c == null -> stringResource(R.string.ccontrol_cache_none)
                        c.compacted -> stringResource(R.string.ccontrol_cache_compacted)
                        left > 0 -> stringResource(R.string.ccontrol_cache_warm_dialog, (left + 59_999) / 60_000, if (c.ttlMs >= 3_600_000) stringResource(R.string.ccontrol_cache_1hour) else stringResource(R.string.ccontrol_cache_5min))
                        else -> stringResource(R.string.ccontrol_cache_expired, compactTokens(c.recacheTokens))
                    },
                    fontSize = 13.5.sp
                )
            },
            confirmButton = { TextButton(onClick = { showCache = false }) { Text(stringResource(R.string.ccontrol_ok)) } }
        )
    }
}

/** Model picker for Claude chats: CLI models, effort per model, thinking, fast mode, plan usage. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ClaudeModelSheet(
    backend: ClaudeChatBackend,
    account: ClaudeAccountManager,
    onDismiss: () -> Unit,
    store: ModelScanStore = ModelScanStore.shared(LocalContext.current),
) {
    // The provider whose models are being scanned, if any: the scan sheet is a
    // second sheet on top of this one, never a replacement for it.
    var scanProvider by remember { mutableStateOf<ClaudeProvider?>(null) }
    val models by backend.modelInfos.collectAsState()
    val fallback by backend.availableModels.collectAsState()
    val selected by backend.selectedModelId.collectAsState()
    val active by backend.activeModel.collectAsState()
    val effort by backend.effort.collectAsState()
    val thinking by backend.thinkingEnabled.collectAsState()
    val fast by backend.fastModeState.collectAsState()
    val refreshing by backend.isRefreshingModels.collectAsState()
    val modelsError by backend.modelsError.collectAsState()
    val usage by account.usage.collectAsState()
    val liveLimits by backend.rateLimits.collectAsState()
    val providers by backend.providers.collectAsState()
    val accountState by account.state.collectAsState()
    val cardColor = claudeCardColor()
    val scanSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Search and working/broken filters belong in the main picker too: the scan
    // sheet could find a model and the picker could not, so the same box and
    // the same three verdict filters now live here.
    var query by remember { mutableStateOf("") }
    var pickerFilter by remember { mutableStateOf(ScanFilter.ALL) }
    // Provider sections start open; a tap on the header folds its models away.
    var collapsedSections by remember { mutableStateOf(setOf<String>()) }

    fun toggleSection(id: String) {
        collapsedSections = if (id in collapsedSections) collapsedSections - id else collapsedSections + id
    }

    // Closing a modal sheet means animating it to Hidden and only then telling
    // the caller. Without this, a drag or a tap on the scrim can leave the chat
    // behind an invisible-but-modal sheet that swallows every swipe and tap.
    fun closeSheet() {
        scope.launch { scanSheetState.hide() }.invokeOnCompletion {
            if (!scanSheetState.isVisible) onDismiss()
        }
    }

    LaunchedEffect(Unit) {
        account.refreshUsage(force = false)
        backend.refreshProviders()
    }

    // Declared here rather than inside the sheet body: LazyColumn's item slots
    // are a LazyListScope, not a composable, so the row composable has to live
    // in the composable function where it can still capture the sheet state.
    @Composable
    fun ModelRow(
        value: String,
        name: String,
        desc: String,
        warnDesc: Boolean = false,
        probe: ClaudeProviderTestResult? = null,
        kind: ScanKind? = null
    ) {
        val isSel = value == selected
        Surface(
            onClick = {
                backend.selectModel(value)
                onDismiss()
            },
            shape = RoundedCornerShape(14.dp),
            color = cardColor,
            border = BorderStroke(if (isSel) 1.5.dp else 1.dp, if (isSel) ClaudeAccent.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (kind != null) {
                    Box(
                        Modifier.padding(end = 9.dp).size(8.dp).clip(CircleShape).background(
                            when (kind) {
                                ScanKind.OK -> ScanGreen
                                ScanKind.THROTTLED, ScanKind.CREDITS, ScanKind.TIMEOUT -> ScanAmber
                                else -> ScanRed
                            }
                        )
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold, fontSize = 14.sp)
                    if (desc.isNotBlank()) {
                        Text(
                            desc, fontSize = 12.sp, lineHeight = 16.sp,
                            color = if (warnDesc) com.example.gemini.theme.QuotaAmber else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }
                if (isSel) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        Modifier.clip(RoundedCornerShape(6.dp)).background(ClaudeAccent.copy(alpha = 0.15f)).padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Check, null, tint = ClaudeAccent, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.ccontrol_active), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = ClaudeAccent)
                    }
                }
                // the scan verdict, so a picked model is not a blind pick
                probe?.let { r ->
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            r.ok -> stringResource(R.string.ccontrol_probe_ok, r.latency_ms / 1000.0)
                            r.status > 0 -> stringResource(R.string.ccontrol_probe_http, r.status)
                            else -> stringResource(R.string.ccontrol_probe_failed)
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = when {
                            r.ok -> ScanGreen
                            kind == ScanKind.THROTTLED || kind == ScanKind.CREDITS || kind == ScanKind.TIMEOUT -> ScanAmber
                            else -> ScanRed
                        }
                    )
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { closeSheet() },
        sheetState = scanSheetState,
        containerColor = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        // One sheet, two pages. A second ModalBottomSheet on top of this one did
        // not stack: it took focus, and dismissing it dismissed the picker too,
        // so "View scan" threw the user back to the chat.
        val scanningProvider = scanProvider
        if (scanningProvider != null) {
            ProviderModelScanPage(
                provider = scanningProvider,
                store = store,
                accentColor = ClaudeAccent,
                selectedModelId = selected.removePrefix("@${scanningProvider.id}/")
                    .takeIf { selected.startsWith("@${scanningProvider.id}/") },
                onScan = { force ->
                    if (force) store.beginScan(scanningProvider)
                    backend.scanProviderLatency(
                        scanningProvider, scanningProvider.models,
                        onProgress = { model, res -> store.recordProgress(scanningProvider.id, model, res, scanningProvider.base_url) },
                        onFinished = { _, fastest -> store.finishScan(scanningProvider, fastest?.model) }
                    )
                },
                onPick = { m ->
                    scanProvider = null
                    backend.selectModel("@${scanningProvider.id}/${m.id}")
                    onDismiss()
                },
                onBack = { scanProvider = null },
                onClose = { closeSheet() },
            )
        } else {
        // LazyColumn, not Column(verticalScroll): a 300-model provider list used
        // to compose every Surface row on every sheet open, which showed as a
        // visible lag before the picker appeared.
        LazyColumn(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 22.dp).navigationBarsPadding()
        ) {
            // Claude's own models need the Claude login; the providers' models only their key
            val signedOut = accountState == com.example.gemini.data.agent.claude.ClaudeStatus.SIGNED_OUT
            val rows = when {
                signedOut -> emptyList()
                models.isNotEmpty() -> models.map { Triple(it.value, it.displayName.ifBlank { it.value }, it.description) }
                else -> fallback.filter { ClaudeChatBackend.providerOf(it.id).isEmpty() }.map { Triple(it.id, it.displayName, it.description) }
            }
            val customSections = providers.filter { it.models.isNotEmpty() }
            val customCount = customSections.sumOf { it.models.size }
            val workingProviders = customSections.sumOf { store.workingCount(it) }
            val brokenProviders = customSections.sumOf { store.brokenCount(it) }

            // Claude's own models have no probe verdict; custom providers do. A
            // verdict filter therefore narrows the providers, while "All" shows
            // both — the main picker must list working and broken models, not
            // only the ones that answered.
            val matchingModels = rows.filter {
                query.isBlank() ||
                    it.first.contains(query, true) ||
                    it.second.contains(query, true) ||
                    it.third.contains(query, true)
            }
            val filteredRows = if (pickerFilter == ScanFilter.ALL) matchingModels else emptyList()
            val visibleSections = customSections.mapNotNull { p ->
                val matching = p.models.filter { m ->
                    val matchesQuery = query.isBlank() ||
                        m.id.contains(query, true) ||
                        (m.name?.contains(query, true) == true) ||
                        (m.contextLabel(p)?.contains(query, true) == true) ||
                        (m.thinkingLabel(p)?.contains(query, true) == true)
                    val matchesFilter = when (pickerFilter) {
                        ScanFilter.ALL -> true
                        ScanFilter.WORKING -> store.verdict(p.id, m.id)?.ok == true
                        ScanFilter.BROKEN -> store.verdict(p.id, m.id)?.ok == false
                    }
                    matchesQuery && matchesFilter
                }
                if (matching.isEmpty()) null else p to matching
            }

            item {
            AgentSheetHeader(
                AgentKind.CLAUDE,
                stringResource(R.string.ccontrol_select_model),
                when {
                    rows.size + customCount > 0 -> stringResource(R.string.ccontrol_models_count, rows.size + customCount)
                    refreshing -> stringResource(R.string.ccontrol_loading_models)
                    else -> stringResource(R.string.ccontrol_no_models_loaded)
                },
                refreshing = refreshing,
                onRefresh = { backend.refreshInfo(force = true) }
            )
            active?.let {
                Text(
                    stringResource(R.string.ccontrol_chat_running, it),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.padding(start = 48.dp)
                )
            }

            // plan limits, shown like Antigravity's quota chips (remaining share · time to reset)
            val five = liveLimits["five_hour"]?.let { it.utilization to it.resetsAt?.let(::isoUtcSeconds) }
                ?: usage?.rate_limits?.five_hour?.let { (it.utilization ?: 0.0) / 100.0 to it.resets_at }
            val week = liveLimits["seven_day"]?.let { it.utilization to it.resetsAt?.let(::isoUtcSeconds) }
                ?: usage?.rate_limits?.seven_day?.let { (it.utilization ?: 0.0) / 100.0 to it.resets_at }
            if ((five != null || week != null) && ClaudeChatBackend.providerOf(selected).isEmpty()) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 48.dp)
                ) {
                    five?.let { (used, reset) ->
                        val left = (1.0 - used).toFloat().coerceIn(0f, 1f)
                        com.example.gemini.ui.models.buildQuotaSummaryLine("5h", left, reset, null)?.let {
                            com.example.gemini.ui.models.QuotaBadgeChip(text = it, fraction = left)
                        }
                    }
                    week?.let { (used, reset) ->
                        val left = (1.0 - used).toFloat().coerceIn(0f, 1f)
                        com.example.gemini.ui.models.buildQuotaSummaryLine("7d", left, reset, null)?.let {
                            com.example.gemini.ui.models.QuotaBadgeChip(text = it, fraction = left)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            ModelSearchField(
                query = query,
                onQueryChange = { query = it },
                accent = ClaudeAccent,
                placeholder = stringResource(R.string.ccontrol_placeholder_search_models),
                modifier = Modifier.fillMaxWidth(),
            )
            ScanFilterChips(
                filter = pickerFilter,
                counts = mapOf(
                    ScanFilter.ALL to rows.size + customCount,
                    ScanFilter.WORKING to workingProviders,
                    ScanFilter.BROKEN to brokenProviders,
                ),
                accent = ClaudeAccent,
                onFilterChange = { pickerFilter = it },
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
            }

            // Claude's own rows have no verdicts, so a verdict filter only makes
            // sense for the custom providers; "All" keeps the Claude plan list.
            if (pickerFilter == ScanFilter.ALL) {
                item(key = "claude-section") {
                    CollapsibleSheetSection(
                        title = if (customSections.isEmpty()) stringResource(R.string.ccontrol_section_model) else "Claude",
                        trailing = if (customSections.isEmpty()) null else stringResource(R.string.ccontrol_your_claude_plan),
                        expanded = "claude" !in collapsedSections,
                        onToggle = { toggleSection("claude") },
                    )
                }
                if ("claude" !in collapsedSections && signedOut) {
                    item(key = "claude-signed-out") {
                        Text(
                            stringResource(R.string.ccontrol_sign_in_to_claude),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
                if ("claude" !in collapsedSections && !signedOut && rows.isEmpty()) {
                    item(key = "claude-empty") {
                        Surface(shape = RoundedCornerShape(14.dp), color = cardColor, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (refreshing) {
                                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = ClaudeAccent)
                                    Spacer(Modifier.height(10.dp))
                                    Text(stringResource(R.string.ccontrol_loading_claude_models), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(stringResource(R.string.ccontrol_loading_claude_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                } else {
                                    Text(stringResource(R.string.ccontrol_no_models_loaded_title), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(
                                        modelsError ?: stringResource(R.string.ccontrol_no_models_yet),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    TextButton(onClick = { backend.refreshInfo(force = true) }) { Text(stringResource(R.string.ccontrol_try_again), color = ClaudeAccent) }
                                }
                            }
                        }
                    }
                }
                if ("claude" !in collapsedSections) {
                    items(filteredRows, key = { "claude/${it.first}" }) { (value, name, desc) ->
                        ModelRow(value, name, desc)
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }

            // one section per custom provider (Settings → Claude Code → Custom providers)
            visibleSections.forEach { (p, shownModels) ->
                val working = store.workingCount(p)
                val broken = store.brokenCount(p)
                val scanned = store.scannedCount(p)
                item(key = "${p.id}-section") {
                    CollapsibleSheetSection(
                        title = p.name,
                        trailing = when {
                            store.scanning[p.id] == true -> stringResource(R.string.ccontrol_measuring)
                            scanned == 0 -> stringResource(R.string.ccontrol_custom_provider)
                            else -> stringResource(R.string.ccontrol_working_broken, working, broken)
                        },
                        expanded = p.id !in collapsedSections,
                        onToggle = { toggleSection(p.id) },
                    )
                    if (p.id !in collapsedSections) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (scanned == 0) stringResource(R.string.ccontrol_not_checked_yet, p.models.size)
                                else stringResource(R.string.ccontrol_checked_count, scanned, p.models.size),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                enabled = p.models.isNotEmpty(),
                                onClick = {
                                    store.setFilter(p, ScanFilter.ALL)
                                    scanProvider = p
                                }
                            ) {
                                Icon(Icons.Outlined.Speed, null, Modifier.size(15.dp), tint = ClaudeAccent)
                                Spacer(Modifier.width(5.dp))
                                Text(if (scanned == 0) stringResource(R.string.ccontrol_scan_models) else stringResource(R.string.ccontrol_view_scan), color = ClaudeAccent, fontSize = 12.sp)
                            }
                        }
                    }
                }
                // Every model of the provider stays listed: the coloured dot and
                // the latency tell working from broken in the main picker too.
                // One lazy slot per model, so a 300-model provider composes only
                // what is on screen.
                if (p.id !in collapsedSections) {
                    items(shownModels, key = { "${p.id}/${it.id}" }) { m ->
                        val ctxLabel = m.contextLabel(p)
                        val probe = store.verdict(p.id, m.id)
                        ModelRow(
                            "@${p.id}/${m.id}",
                            m.name?.takeIf { it.isNotBlank() } ?: m.id,
                            listOfNotNull(m.id.takeIf { !m.name.isNullOrBlank() }, ctxLabel ?: stringResource(R.string.ccontrol_context_unknown), m.thinkingLabel(p)).joinToString(" · "),
                            warnDesc = ctxLabel == null,
                            probe = probe,
                            kind = probe?.let { store.kindOf(p.id, m.id) }
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }

            val anythingVisible =
                (pickerFilter == ScanFilter.ALL && filteredRows.isNotEmpty()) || visibleSections.isNotEmpty()
            if (!anythingVisible && !signedOut && !refreshing && (query.isNotBlank() || pickerFilter != ScanFilter.ALL)) {
                item(key = "picker-empty") {
                    Text(
                        when {
                            query.isNotBlank() -> stringResource(R.string.ccontrol_no_model_matches_filter, query)
                            pickerFilter == ScanFilter.BROKEN -> stringResource(R.string.ccontrol_nothing_broken)
                            pickerFilter == ScanFilter.WORKING -> stringResource(R.string.ccontrol_nothing_answered)
                            else -> stringResource(R.string.ccontrol_no_model_matches)
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                    )
                }
            }

            val info = models.find { it.value == selected }
            val levels = info?.supportedEffortLevels.orEmpty()
            if (levels.isNotEmpty()) {
                item(key = "effort") {
                    SheetSectionLabel(stringResource(R.string.ccontrol_effort_section), trailing = stringResource(R.string.ccontrol_effort_trailing))
                    SegmentedSelector(
                        options = run {
                            val effortContext = LocalContext.current
                            (listOf<String?>(null) + levels).map { it to effortLabel(it, effortContext).replace("Extra high", "X-high") }
                        },
                        selected = effort,
                        accent = ClaudeAccent,
                        onSelect = { backend.setEffort(it) }
                    )
                }
            }

            item(key = "reasoning") {
            SheetSectionLabel(stringResource(R.string.ccontrol_reasoning))
            Surface(shape = RoundedCornerShape(14.dp), color = cardColor, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lightbulb, null, tint = if (thinking) ClaudeAccent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(stringResource(R.string.ccontrol_thinking), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(stringResource(R.string.ccontrol_reason_hint), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                        }
                        Switch(checked = thinking, onCheckedChange = { backend.setThinking(it) }, colors = SwitchDefaults.colors(checkedTrackColor = ClaudeAccent))
                    }
                    if (info?.supportsFastMode == true) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Bolt, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.ccontrol_fast_mode, fast.replaceFirstChar { it.uppercase() }), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(stringResource(R.string.ccontrol_fast_hint), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                            }
                        }
                    }
                }
            }
            }
        }
        }
    }

}

/** Context window usage of the open chat (the `/context` command). */
@Composable
fun ClaudeContextDialog(backend: ClaudeChatBackend, onDismiss: () -> Unit) {
    val ctx by backend.contextUsage.collectAsState()
    LaunchedEffect(Unit) { backend.refreshContextUsage() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ccontrol_context_window_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val c = ctx
                if (c == null) {
                    Text(stringResource(R.string.ccontrol_context_usage_hint), fontSize = 13.sp)
                } else {
                    Text(stringResource(R.string.ccontrol_tokens_used, compactTokens(c.totalTokens), compactTokens(c.maxTokens), c.percentage.toInt()), fontSize = 13.sp)
                    UsageBar(stringResource(R.string.ccontrol_used), c.percentage / 100.0, null)
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    c.categories.forEach { cat ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(cat.name, fontSize = 12.5.sp)
                            Text(compactTokens(cat.tokens), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        }
                    }
                    Text(
                        stringResource(R.string.ccontrol_compact_hint),
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { backend.refreshContextUsage() }) { Text(stringResource(R.string.ccontrol_refresh)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ccontrol_close)) } }
    )
}

/** Plan limits and this chat's cost (the `/usage` command). */
@Composable
fun ClaudeUsageDialog(account: ClaudeAccountManager, backend: ClaudeChatBackend, onDismiss: () -> Unit) {
    val usage by account.usage.collectAsState()
    val status by account.status.collectAsState()
    val live by backend.rateLimits.collectAsState()
    val cost by backend.sessionCost.collectAsState()
    val selected by backend.selectedModelId.collectAsState()
    // usage and cost are shown for Claude's own models only (a provider's cost from the CLI is a guess)
    if (ClaudeChatBackend.providerOf(selected).isNotEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.ccontrol_usage_title), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    stringResource(R.string.ccontrol_custom_provider_usage, backend.modelLabel(selected)),
                    fontSize = 13.sp
                )
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ccontrol_close)) } }
        )
        return
    }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        account.refreshUsage(force = true)
        delay(1_500)
        loading = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.ccontrol_usage_title), fontWeight = FontWeight.Bold)
                val plan = (usage?.subscription_type ?: status?.auth?.subscriptionType)?.let { com.example.gemini.ui.agents.claudePlanLabel(it) }
                Text(
                    listOfNotNull(stringResource(R.string.ccontrol_claude_code), plan?.let { stringResource(R.string.ccontrol_plan_suffix, it) }).joinToString(" · "),
                    fontSize = 12.sp,
                    color = ClaudeAccent
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val rl = usage?.rate_limits
                // live windows from the chat stream are fresher than the cached call
                val five = live["five_hour"]?.let { it.utilization to formatReset(null, it.resetsAt) }
                    ?: rl?.five_hour?.let { (it.utilization ?: 0.0) / 100.0 to formatReset(it.resets_at) }
                val week = live["seven_day"]?.let { it.utilization to formatReset(null, it.resetsAt) }
                    ?: rl?.seven_day?.let { (it.utilization ?: 0.0) / 100.0 to formatReset(it.resets_at) }
                when {
                    five != null || week != null -> {
                        five?.let { UsageBar(stringResource(R.string.ccontrol_current_session_5h), it.first, it.second) }
                        week?.let { UsageBar(stringResource(R.string.ccontrol_this_week), it.first, it.second) }
                        rl?.seven_day_opus?.let { UsageBar(stringResource(R.string.ccontrol_this_week_opus), (it.utilization ?: 0.0) / 100.0, formatReset(it.resets_at)) }
                        rl?.seven_day_sonnet?.let { UsageBar(stringResource(R.string.ccontrol_this_week_sonnet), (it.utilization ?: 0.0) / 100.0, formatReset(it.resets_at)) }
                    }
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = ClaudeAccent)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.ccontrol_loading_plan_usage), fontSize = 13.sp)
                    }
                    usage != null && !usage!!.rate_limits_available ->
                        Text(stringResource(R.string.ccontrol_limits_not_apply), fontSize = 13.sp)
                    else -> Text(stringResource(R.string.ccontrol_plan_usage_unavailable), fontSize = 13.sp)
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.ccontrol_this_chat), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
                    Text(if (cost > 0) String.format(java.util.Locale.US, "$%.2f", cost) else "–", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    stringResource(R.string.ccontrol_cost_hint),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        },
        confirmButton = { TextButton(onClick = { account.refreshUsage(force = true) }) { Text(stringResource(R.string.ccontrol_refresh)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ccontrol_close)) } }
    )
}

/**
 * Asked before a chat with messages moves to another provider: the process restarts and the whole conversation is
 * sent again without cache. A new chat is the recommended way; switching anyway unlocks after a short delay.
 */
@Composable
fun ClaudeProviderSwitchDialog(backend: ClaudeChatBackend) {
    val sw by backend.pendingProviderSwitch.collectAsState()
    val pending = sw ?: return
    val running by backend.isCurrentChatActivelyRunning.collectAsState()
    var wait by remember(pending) { mutableStateOf(3) }
    LaunchedEffect(pending) {
        while (wait > 0) {
            delay(1_000)
            wait--
        }
    }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    AlertDialog(
        onDismissRequest = { backend.cancelProviderSwitch() },
        title = { Text(stringResource(R.string.ccontrol_switch_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ccontrol_switch_body, pending.fromLabel, pending.toLabel), fontSize = 13.5.sp)
                Text(stringResource(R.string.ccontrol_switch_point1), fontSize = 13.sp, color = muted)
                Text(
                    stringResource(R.string.ccontrol_switch_point2, pending.resendTokens?.let { stringResource(R.string.ccontrol_switch_tokens, compactTokens(it)) } ?: ""),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = QuotaRed
                )
                Text(stringResource(R.string.ccontrol_switch_point3), fontSize = 13.sp, color = muted)
                Text(stringResource(R.string.ccontrol_switch_new_chat), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Button(
                    onClick = { backend.startNewChatWithPendingModel() },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeAccent)
                ) { Text(stringResource(R.string.ccontrol_start_new_chat)) }
                TextButton(onClick = { backend.cancelProviderSwitch() }) { Text(stringResource(R.string.ccontrol_cancel)) }
                TextButton(onClick = { backend.confirmProviderSwitch() }, enabled = wait == 0) {
                    Text(
                        (if (running) stringResource(R.string.ccontrol_switch_after_reply) else stringResource(R.string.ccontrol_switch_anyway)) + if (wait > 0) stringResource(R.string.ccontrol_wait_count, wait) else "",
                        color = if (wait == 0) QuotaRed else QuotaRed.copy(alpha = 0.4f),
                        fontSize = 12.5.sp
                    )
                }
            }
        }
    )
}
