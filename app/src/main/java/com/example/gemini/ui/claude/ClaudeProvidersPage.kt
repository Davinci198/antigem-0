package com.example.gemini.ui.claude

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gemini.R
import com.example.gemini.data.agent.claude.ClaudeChatBackend
import com.example.gemini.data.agent.claude.ClaudeFetchRaw
import com.example.gemini.data.agent.claude.ClaudeModelsMapping
import com.example.gemini.data.agent.claude.ClaudeRawKey
import com.example.gemini.data.agent.claude.ClaudeProvider
import com.example.gemini.data.agent.claude.ClaudeProviderModel
import com.example.gemini.data.agent.claude.ClaudeProviderTestResult
import com.example.gemini.data.agent.claude.contextLabel
import com.example.gemini.data.agent.claude.limitsOf
import com.example.gemini.data.agent.claude.thinkingLabel
import com.example.gemini.data.agent.claude.normaliseBaseUrl
import com.example.gemini.data.agent.claude.tokenLabel
import com.example.gemini.theme.QuotaAmber
import com.example.gemini.theme.QuotaGreen
import com.example.gemini.theme.QuotaRed
import com.example.gemini.ui.components.ClaudeAccent

private const val OPENROUTER_BASE_URL = "https://openrouter.ai/api"

/** Model list filters for a provider after a latency scan (Mobile-Harness style). */
private const val MODEL_FILTER_ALL = "all"
private const val MODEL_FILTER_WORKING = "working"
private const val MODEL_FILTER_BROKEN = "broken"

/** A starting point for a popular Anthropic-compatible provider; everything stays editable (and testable) in the editor. */
private class Preset(val label: String, @StringRes val noteRes: Int, val provider: ClaudeProvider)

private val PRESETS = listOf(
    Preset(
        "OpenRouter", R.string.providers_preset_openrouter_note,
        ClaudeProvider(name = "OpenRouter", base_url = OPENROUTER_BASE_URL)
    ),
    Preset(
        "Kimi", R.string.providers_preset_kimi_note,
        ClaudeProvider(
            name = "Kimi", base_url = "https://api.moonshot.ai/anthropic", models_url = "https://api.moonshot.ai/v1/models",
            models = listOf(ClaudeProviderModel("kimi-k2-0905-preview", "Kimi K2", context_length = 262_144))
        )
    ),
    Preset(
        "DeepSeek", R.string.providers_preset_deepseek_note,
        ClaudeProvider(
            name = "DeepSeek", base_url = "https://api.deepseek.com/anthropic", models_url = "https://api.deepseek.com/models",
            models = listOf(
                ClaudeProviderModel("deepseek-chat", "DeepSeek Chat", context_length = 128_000),
                ClaudeProviderModel("deepseek-reasoner", "DeepSeek Reasoner", context_length = 128_000)
            )
        )
    ),
    Preset(
        "Z.ai", R.string.providers_preset_zai_note,
        ClaudeProvider(
            name = "Z.ai", base_url = "https://api.z.ai/api/anthropic", models_url = "https://api.z.ai/api/paas/v4/models",
            models = listOf(ClaudeProviderModel("glm-4.6", "GLM 4.6", context_length = 200_000))
        )
    ),
    Preset(
        "Kilo Free", R.string.providers_preset_kilo_note,
        ClaudeProvider(
            name = "Kilo Free", base_url = "https://api.kilo.ai/api/gateway",
            api_key = "no-key-required", auth_mode = "x-api-key",
            models_url = "https://api.kilo.ai/api/gateway/v1/models",
            models = listOf(
                ClaudeProviderModel("nvidia/nemotron-3.5-lightning:free", "Nemotron 3.5 Lightning (free)", context_length = 1_000_000),
                ClaudeProviderModel("nvidia/nemotron-3.5-super-vl:free", "Nemotron 3.5 Super VL (free)", context_length = 1_000_000),
                ClaudeProviderModel("nvidia/nemotron-3-ultra-550b-a55b:free", "Nemotron 3 Ultra (free)", context_length = 1_000_000),
                ClaudeProviderModel("nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free", "Nemotron 3 Nano Omni (free)", context_length = 256_000),
                ClaudeProviderModel("kilo-auto/free", "Auto Free", context_length = 256_000),
                ClaudeProviderModel("baidu/ernie-5.5-flash-preview:free", "ERNIE 5.5 Flash (free)", context_length = 1_024_000),
                ClaudeProviderModel("inclusionai/ling-3.2-flash:free", "Ling 3.2 Flash (free)", context_length = 1_048_576),
                ClaudeProviderModel("particle-ai/particle-1:free", "Particle-1 (free)", context_length = 1_048_576),
                ClaudeProviderModel("dots-studio/dots-3-note-preview:free", "Dots3-Note Preview (free)", context_length = 512_000),
                ClaudeProviderModel("reflection/beam-free", "Beam 1.0 (Free)", context_length = 1_048_576),
                ClaudeProviderModel("humansand/ampersand-v0.1", "Ampersand v0.1", context_length = 1_000_000),
                ClaudeProviderModel("cohere/north-mini-code:free", "North Mini Code (free)", context_length = 256_000),
                ClaudeProviderModel("liquid/lfm-3-1.7b:free", "LFM3-1.7B (free)", context_length = 262_144),
                ClaudeProviderModel("stealth/glyph-cluster", "Glyph Cluster", context_length = 256_000),
                ClaudeProviderModel("openrouter/free", "OpenRouter Free Models Router", context_length = 200_000),
                ClaudeProviderModel("openrouter/auto", "Auto Router", context_length = 2_000_000)
            )
        )
    ),
    Preset("Custom", R.string.providers_preset_custom_note, ClaudeProvider())
)

/**
 * Custom providers: Anthropic-compatible APIs whose models show up in the Claude model picker next to Claude's own.
 * A chat on one runs with that provider's endpoint, key and limits; settings.json and other chats are not changed.
 * Changes reach a chat the next time its process starts (switch the model or reopen the chat).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProvidersPage(deps: ClaudeSettingsDeps) {
    val backend = deps.backend
    val context = LocalContext.current
    val providers by backend.providers.collectAsState()
    val settingsEndpoint by backend.settingsEndpoint.collectAsState()
    val conflicts by backend.settingsConflicts.collectAsState()
    var editing by remember { mutableStateOf<ClaudeProvider?>(null) }
    var toDelete by remember { mutableStateOf<ClaudeProvider?>(null) }
    var importing by remember { mutableStateOf(false) }
    var savedProvider by remember { mutableStateOf<ClaudeProvider?>(null) }
    var restarting by remember { mutableStateOf(false) }
    val testing = remember { mutableStateMapOf<String, Boolean>() }
    val results = remember { mutableStateMapOf<String, ClaudeProviderTestResult>() }
    var keyFor by remember { mutableStateOf<ClaudeProvider?>(null) }
    var quickAdd by remember { mutableStateOf(false) }
    val store = ModelScanStore.shared(context)
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    LaunchedEffect(Unit) { backend.refreshProviders() }

    Text(stringResource(R.string.providers_other_title), fontWeight = FontWeight.Bold, fontSize = 14.sp)
    Text(stringResource(R.string.providers_other_intro), fontSize = 11.5.sp, color = muted)

    settingsEndpoint?.let { endpoint ->
        Surface(shape = RoundedCornerShape(12.dp), color = QuotaAmber.copy(alpha = 0.1f), border = BorderStroke(1.dp, QuotaAmber.copy(alpha = 0.4f))) {
            Column(Modifier.padding(12.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.providers_settings_endpoint, endpoint), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(stringResource(R.string.providers_settings_endpoint_hint), fontSize = 11.5.sp, color = muted)
                TextButton(enabled = !importing, onClick = {
                    importing = true
                    backend.importSettingsProvider { err ->
                        importing = false
                        Toast.makeText(context, err ?: context.getString(R.string.providers_moved_into_provider), Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text(
                        if (importing) stringResource(R.string.providers_moving) else stringResource(R.string.providers_move_into_provider),
                        color = ClaudeAccent
                    )
                }
            }
        }
    }
    if (conflicts.isNotEmpty() && providers.isNotEmpty()) {
        Text(
            stringResource(R.string.providers_conflicts, conflicts.joinToString(", ")),
            fontSize = 11.sp, color = muted
        )
    }

    // quick start
    Text(stringResource(R.string.providers_add_title), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
    OutlinedButton(onClick = { quickAdd = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.providers_add_custom))
    }
    Text(stringResource(R.string.providers_or_preset), fontSize = 11.sp, color = muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PRESETS.filter { it.label != "OpenRouter" || providers.none { p -> p.openrouter } }.forEach { preset ->
            OutlinedButton(onClick = { editing = preset.provider }) {
                Text(
                    if (preset.label == "Custom") stringResource(R.string.providers_add_custom_full)
                    else stringResource(R.string.providers_add_preset, preset.label)
                )
            }
        }
    }

    if (providers.isEmpty()) {
        ClaudeCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.providers_empty_title), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(stringResource(R.string.providers_empty_hint), fontSize = 11.5.sp, color = muted)
            }
        }
    }

    providers.forEach { p ->
        ProviderCard(
            p = p,
            testing = testing[p.id] == true,
            result = results[p.id],
            scanning = store.scanning[p.id] == true,
            latencyFor = { m -> store.verdict(p.id, m) },
            fastestModel = store.fastest[p.id],
            onEdit = { editing = p },
            onDelete = { toDelete = p },
            onAddKey = { keyFor = p },
            onTest = {
                testing[p.id] = true
                results.remove(p.id)
                backend.testProvider(p, p.models.firstOrNull()?.id.orEmpty()) { res ->
                    testing[p.id] = false
                    results[p.id] = res
                }
            },
            onScan = {
                if (p.models.isEmpty()) {
                    Toast.makeText(context, context.getString(R.string.providers_no_models_toast), Toast.LENGTH_LONG).show()
                } else {
                    store.beginScan(p)
                    backend.scanProviderLatency(
                        p, p.models,
                        onProgress = { model, res -> store.recordProgress(p.id, model, res, p.base_url) },
                        onFinished = { answered, fastest ->
                            store.finishScan(p, fastest?.model)
                            val msg = if (answered == 0) {
                                context.getString(R.string.providers_scan_no_answer)
                            } else {
                                context.getString(R.string.providers_scan_answered, answered, p.models.size) +
                                    (fastest?.let { context.getString(R.string.providers_scan_fastest, it.latency_ms) } ?: "")
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    )
                }
            }
        )
    }

    editing?.let { p ->
        val preset = PRESETS.firstOrNull { it.provider === p }
        ProviderEditor(p, backend, noteRes = preset?.noteRes, onDismiss = { editing = null }) { saved, done ->
            backend.saveProvider(saved) { err ->
                done(err)
                if (err == null) {
                    editing = null
                    // chats already running keep the settings they started with
                    if (saved.id.isNotBlank()) savedProvider = saved
                }
            }
        }
    }

    keyFor?.let { p -> ProviderKeyDialog(p, backend, onDismiss = { keyFor = null }, onSaved = { savedProvider = it }) }

    if (quickAdd) {
        QuickAddProviderDialog(backend, onDismiss = { quickAdd = false }) { saved, modelId ->
            quickAdd = false
            // a chat that has not started yet can move to the new provider straight away
            if (backend.messages.value.isEmpty()) {
                backend.selectModel("@${saved.id}/$modelId")
            } else {
                savedProvider = saved
            }
        }
    }

    savedProvider?.let { p ->
        AlertDialog(
            onDismissRequest = { savedProvider = null },
            title = { Text(stringResource(R.string.providers_saved_title, p.name), fontWeight = FontWeight.Bold) },
            text = {
                Text(stringResource(R.string.providers_saved_body, p.name), fontSize = 13.5.sp)
            },
            confirmButton = {
                TextButton(enabled = !restarting, onClick = {
                    restarting = true
                    backend.restartProviderChats(p.id) { restarted, busy, err ->
                        restarting = false
                        savedProvider = null
                        val msg = err?.let { context.getString(R.string.providers_restart_error, it) } ?: buildString {
                            append(
                                if (restarted == 0) context.getString(R.string.providers_restart_none)
                                else context.getString(
                                    if (restarted == 1) R.string.providers_restarted_one else R.string.providers_restarted_many,
                                    restarted
                                )
                            )
                            if (busy > 0) {
                                append(
                                    context.getString(
                                        if (busy == 1) R.string.providers_restart_busy_one else R.string.providers_restart_busy_many,
                                        busy
                                    )
                                )
                            }
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text(
                        if (restarting) stringResource(R.string.providers_restarting)
                        else stringResource(R.string.providers_restart_now),
                        color = ClaudeAccent
                    )
                }
            },
            dismissButton = { TextButton(onClick = { savedProvider = null }) { Text(stringResource(R.string.providers_later)) } }
        )
    }

    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.providers_remove_title, p.name), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.providers_remove_body), fontSize = 13.5.sp) },
            confirmButton = {
                TextButton(onClick = { backend.deleteProvider(p.id); toDelete = null }) {
                    Text(stringResource(R.string.providers_remove), color = QuotaRed)
                }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.providers_cancel)) } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderCard(
    p: ClaudeProvider,
    testing: Boolean,
    result: ClaudeProviderTestResult?,
    scanning: Boolean,
    latencyFor: (String) -> ClaudeProviderTestResult?,
    fastestModel: String?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAddKey: () -> Unit,
    onTest: () -> Unit,
    onScan: () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    // Mobile-Harness style: the card collapses, and once a latency check has
    // results only the functional models are listed by default (chips change that).
    var collapsed by remember(p.id) { mutableStateOf(false) }
    val probes = p.models.mapNotNull { m -> latencyFor(m.id)?.let { m.id to it } }.toMap()
    val workingIds = probes.filterValues { it.ok }.keys
    val brokenIds = probes.keys - workingIds
    var filterOverride by remember(p.id) { mutableStateOf<String?>(null) }
    val filter = filterOverride ?: if (probes.isNotEmpty()) MODEL_FILTER_WORKING else MODEL_FILTER_ALL
    val visibleModels = when (filter) {
        MODEL_FILTER_WORKING -> p.models.filter { it.id in workingIds }
        MODEL_FILTER_BROKEN -> p.models.filter { it.id in brokenIds }
        else -> p.models
    }
    val avgLatencyMs = probes.values.filter { it.ok && it.latency_ms > 0 }.map { it.latency_ms }
        .takeIf { it.isNotEmpty() }?.average()

    ClaudeCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { collapsed = !collapsed }
        ) {
            Icon(
                if (collapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                stringResource(if (collapsed) R.string.providers_expand else R.string.providers_collapse),
                tint = muted, modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                Text(p.base_url, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (probes.isNotEmpty()) {
                    Text(
                        stringResource(R.string.providers_scan_answered, workingIds.size, p.models.size) +
                            (avgLatencyMs?.let { stringResource(R.string.providers_card_avg, it / 1000.0) } ?: ""),
                        fontSize = 10.5.sp, color = muted
                    )
                }
            }
            IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, stringResource(R.string.providers_edit)) }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, stringResource(R.string.providers_remove), tint = QuotaRed.copy(alpha = 0.8f))
            }
        }
        if (collapsed) return@ClaudeCard

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onAddKey) {
                Icon(Icons.Outlined.Key, null, Modifier.size(16.dp), tint = ClaudeAccent)
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(if (p.api_key_hint == null) R.string.providers_add_key else R.string.providers_replace_key),
                    color = ClaudeAccent
                )
            }
            if (p.api_key_hint != null) Badge(stringResource(R.string.providers_key_hint_label, p.api_key_hint))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Badge(if (p.auth_mode == "x-api-key") "x-api-key" else stringResource(R.string.providers_bearer_token))
            Badge(
                if (p.thinking_budget > 0) stringResource(R.string.providers_thinking_budget, tokenLabel(p.thinking_budget.toLong()))
                else stringResource(R.string.providers_no_thinking_budget)
            )
            if (p.headers.isNotEmpty()) {
                Badge(
                    stringResource(
                        if (p.headers.size == 1) R.string.providers_headers_one else R.string.providers_headers_many,
                        p.headers.size
                    )
                )
            }
            if (p.extra_env.isNotEmpty()) Badge(stringResource(R.string.providers_env_count, p.extra_env.size))
            if (p.timeout_sec > 0) Badge(stringResource(R.string.providers_timeout_count, p.timeout_sec))
            if (p.disable_betas) Badge(stringResource(R.string.providers_no_betas))
            if (p.openai_style) Badge(stringResource(R.string.prov_openai_chip))
        }
        Spacer(Modifier.size(8.dp))

        if (probes.isNotEmpty() || scanning) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(stringResource(R.string.providers_working), workingIds.size.toString(), QuotaGreen, Modifier.weight(1f))
                StatCard(stringResource(R.string.providers_broken), brokenIds.size.toString(), QuotaRed, Modifier.weight(1f))
                StatCard(
                    stringResource(R.string.providers_avg_time),
                    avgLatencyMs?.let { stringResource(R.string.providers_seconds, it / 1000.0) } ?: "–",
                    muted, Modifier.weight(1f)
                )
            }
            Spacer(Modifier.size(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                mapOf(
                    MODEL_FILTER_ALL to stringResource(R.string.providers_filter_all),
                    MODEL_FILTER_WORKING to stringResource(R.string.providers_working),
                    MODEL_FILTER_BROKEN to stringResource(R.string.providers_broken)
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filterOverride = key },
                        label = { Text(label, fontSize = 11.5.sp) }
                    )
                }
            }
            Spacer(Modifier.size(6.dp))
        }

        Text(stringResource(R.string.providers_models_count, visibleModels.size), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = muted)
        if (p.models.isEmpty()) {
            Text(stringResource(R.string.providers_models_none), fontSize = 11.5.sp, color = muted)
        } else if (visibleModels.isEmpty()) {
            Text(
                stringResource(
                    if (filter == MODEL_FILTER_WORKING) R.string.providers_models_no_answer else R.string.providers_models_no_match
                ),
                fontSize = 11.5.sp, color = muted
            )
        }
        visibleModels.forEach { m ->
            val probe = latencyFor(m.id)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                LatencyPill(probe)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(m.name?.takeIf { it.isNotBlank() } ?: m.id, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (m.id == fastestModel && probe?.ok == true) {
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.providers_fastest), fontSize = 10.sp, color = QuotaGreen)
                        }
                    }
                    Text(
                        listOfNotNull(
                            m.id.takeIf { !m.name.isNullOrBlank() },
                            m.contextLabel(p) ?: stringResource(R.string.providers_context_unknown),
                            m.thinkingLabel(p)
                        ).joinToString(" · "),
                        fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    Modifier
                        .padding(start = 8.dp)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                probe == null -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                probe.ok -> QuotaGreen
                                else -> QuotaRed
                            }
                        )
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = !testing, onClick = onTest) {
                Icon(Icons.Outlined.NetworkCheck, null, Modifier.size(16.dp), tint = ClaudeAccent)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.providers_test_connection), color = ClaudeAccent)
            }
            if (testing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = ClaudeAccent)
            TextButton(enabled = !scanning, onClick = onScan) {
                Icon(Icons.Outlined.Speed, null, Modifier.size(16.dp), tint = ClaudeAccent)
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(if (scanning) R.string.providers_measuring else R.string.providers_check_latency),
                    color = ClaudeAccent
                )
            }
            if (scanning) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = ClaudeAccent)
        }
        result?.let { TestResultView(it) }
    }
}

/** One scan-summary figure of a provider card (working / broken / average time). */
@Composable
private fun StatCard(label: String, value: String, dot: Color, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Surface(
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(6.dp))
                Text(label, fontSize = 10.5.sp, color = muted)
            }
            Spacer(Modifier.size(4.dp))
            Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

/** Answer time of one model from the last latency check: green when it answered, red when it did not. */
@Composable
private fun LatencyPill(r: ClaudeProviderTestResult?) {
    val (color, label) = when {
        r == null -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f) to "–"
        r.ok -> QuotaGreen to stringResource(R.string.providers_seconds, r.latency_ms / 1000.0)
        r.status in 400..599 -> QuotaRed to stringResource(R.string.providers_http_status, r.status)
        r.error.contains("timeout", ignoreCase = true) -> QuotaAmber to stringResource(R.string.providers_timeout_label)
        else -> QuotaRed to stringResource(R.string.providers_failed)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .widthIn(min = 52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 4.dp)
    ) {
        Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun Badge(text: String) {
    Text(
        text, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)).padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

@Composable
private fun TestResultView(r: ClaudeProviderTestResult) {
    val color = if (r.ok) QuotaGreen else QuotaRed
    Surface(shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.1f), border = BorderStroke(1.dp, color.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
            Icon(if (r.ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (r.ok) {
                    Text(stringResource(R.string.providers_connected, r.latency_ms), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    Text(
                        stringResource(R.string.providers_answered, r.model) +
                            (if (r.reply.isNotBlank()) stringResource(R.string.providers_answered_reply, r.reply.take(60)) else ""),
                        fontSize = 11.5.sp
                    )
                } else {
                    Text(stringResource(R.string.providers_connection_failed), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    Text(r.error, fontSize = 11.5.sp)
                    if (r.hint.isNotBlank()) Text(r.hint, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                }
                if (r.url.isNotBlank()) Text(r.url, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
        }
    }
}

// ---------------------------------------------------------------- editor

/** "128k" / "1.5m" / "200000" → tokens; blank → 0; null when it is not a number. */
private fun parseTokens(text: String): Long? {
    val t = text.trim().lowercase().replace(",", "").replace("_", "")
    if (t.isEmpty()) return 0
    val mult = when {
        t.endsWith("m") -> 1_000_000.0
        t.endsWith("k") -> 1000.0
        else -> 1.0
    }
    val n = t.trimEnd('k', 'm').toDoubleOrNull() ?: return null
    return (n * mult).toLong().takeIf { it >= 0 }
}

private fun headersText(h: Map<String, String>) = h.entries.joinToString("\n") { "${it.key}: ${it.value}" }
private fun envText(e: Map<String, String>) = e.entries.joinToString("\n") { "${it.key}=${it.value}" }

/** Returns the parsed pairs, or the first malformed line (the caller turns it into a localized message). */
private fun parsePairs(text: String, separator: Char): Pair<Map<String, String>, String?> {
    val out = linkedMapOf<String, String>()
    text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        val i = line.indexOf(separator)
        if (i <= 0) return emptyMap<String, String>() to line
        out[line.substring(0, i).trim()] = line.substring(i + 1).trim()
    }
    return out to null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditor(
    initial: ClaudeProvider,
    backend: ClaudeChatBackend,
    @StringRes noteRes: Int?,
    onDismiss: () -> Unit,
    onSave: (ClaudeProvider, (String?) -> Unit) -> Unit
) {
    val isNew = initial.id.isBlank()
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    var name by remember { mutableStateOf(initial.name) }
    var baseUrl by remember { mutableStateOf(initial.base_url) }
    var key by remember { mutableStateOf("") }
    var authMode by remember { mutableStateOf(initial.auth_mode.ifBlank { "bearer" }) }
    var modelsUrl by remember { mutableStateOf(initial.models_url) }
    var smallModel by remember { mutableStateOf(initial.small_model) }
    var models by remember { mutableStateOf(initial.models) }
    var sendThinking by remember { mutableStateOf(initial.thinking_budget > 0) }
    var budgetText by remember { mutableStateOf(if (initial.thinking_budget > 0) initial.thinking_budget.toString() else "16000") }
    var timeoutText by remember { mutableStateOf(if (initial.timeout_sec > 0) initial.timeout_sec.toString() else "") }
    var disableBetas by remember { mutableStateOf(initial.disable_betas) }
    var openaiStyle by remember { mutableStateOf(initial.openai_style) }
    // blank = the default (3), 0 = never retry, 1..10
    var retriesText by remember { mutableStateOf(if (initial.max_retries > 0) initial.max_retries.toString() else if (initial.max_retries < 0) "0" else "") }
    var defaultCtxText by remember { mutableStateOf(if (initial.default_context > 0) initial.default_context.toString() else "") }
    var defaultOutText by remember { mutableStateOf(if (initial.default_max_output > 0) initial.default_max_output.toString() else "") }
    var headers by remember { mutableStateOf(headersText(initial.headers)) }
    var env by remember { mutableStateOf(envText(initial.extra_env)) }
    var newModel by remember { mutableStateOf("") }
    var freeOnly by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ClaudeProviderTestResult?>(null) }
    var fetching by remember { mutableStateOf(false) }
    var fetched by remember { mutableStateOf<List<ClaudeProviderModel>?>(null) }
    var fetchRaw by remember { mutableStateOf<ClaudeFetchRaw?>(null) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    var fetchNote by remember { mutableStateOf<String?>(null) }
    var showRaw by remember { mutableStateOf(false) }
    var mapping by remember { mutableStateOf(initial.models_map) }
    var showMapping by remember { mutableStateOf(false) }
    var editingModel by remember { mutableStateOf<ClaudeProviderModel?>(null) }
    val openRouter = baseUrl.contains("openrouter.ai")
    // the provider-level defaults as typed so far: model rows and the model editor resolve their labels against it
    val draft = initial.copy(
        default_context = parseTokens(defaultCtxText) ?: 0,
        default_max_output = parseTokens(defaultOutText) ?: 0,
        thinking_budget = if (sendThinking) budgetText.trim().toIntOrNull() ?: 0 else 0
    )

    /** The provider as the form shows it, or the first problem with it. */
    fun build(map: ClaudeModelsMapping? = mapping): Pair<ClaudeProvider?, String?> {
        val (h, badHeader) = parsePairs(headers, ':')
        if (badHeader != null) {
            return null to context.getString(
                R.string.providers_pair_error,
                context.getString(R.string.providers_headers), badHeader, ":", context.getString(R.string.providers_pair_hint_colon)
            )
        }
        val (e, badEnv) = parsePairs(env, '=')
        if (badEnv != null) {
            return null to context.getString(
                R.string.providers_pair_error,
                context.getString(R.string.providers_environment), badEnv, "=", context.getString(R.string.providers_pair_hint_equal)
            )
        }
        val budget = if (sendThinking) budgetText.trim().toIntOrNull() else 0
        if (budget == null || (budget != 0 && budget < 1024)) return null to context.getString(R.string.providers_err_thinking_budget)
        val timeout = if (timeoutText.isBlank()) 0 else timeoutText.trim().toIntOrNull() ?: return null to context.getString(R.string.providers_err_timeout)
        val retriesRaw = retriesText.trim().toIntOrNull()
        if (retriesText.isNotBlank() && (retriesRaw == null || retriesRaw !in 0..10)) return null to context.getString(R.string.providers_err_retries)
        // 0 (blank) = the default, -1 = never retry
        val retries: Int = when {
            retriesText.isBlank() -> 0
            retriesRaw == 0 -> -1
            else -> retriesRaw ?: 0
        }
        val defCtx = parseTokens(defaultCtxText) ?: return null to context.getString(R.string.providers_err_default_context)
        val defOut = parseTokens(defaultOutText) ?: return null to context.getString(R.string.providers_err_default_output)
        return initial.copy(
            name = name, base_url = normaliseBaseUrl(baseUrl), api_key = key.ifBlank { null }, auth_mode = authMode,
            models_url = if (openRouter) "" else modelsUrl, small_model = smallModel, models = models,
            headers = h, extra_env = e, timeout_sec = timeout, thinking_budget = budget, disable_betas = disableBetas,
            openai_style = openaiStyle,
            default_context = defCtx, default_max_output = defOut, models_map = map, max_retries = retries
        ) to null
    }

    /** Fetches the provider's model list with the form's values; [map] overrides the saved field mapping (Apply & fetch). */
    fun runFetch(map: ClaudeModelsMapping? = mapping) {
        val (p, err) = build(map)
        if (p == null) {
            error = err
            return
        }
        error = null
        fetchError = null
        fetchNote = null
        fetching = true
        backend.fetchFormModels(p, freeOnly = openRouter && freeOnly) { out ->
            fetching = false
            fetchRaw = out.raw
            fetchError = out.error
            when {
                out.error != null -> Unit
                out.models.isNotEmpty() -> {
                    fetched = out.models
                    out.raw?.paging_error?.takeIf { it.isNotBlank() }?.let {
                        Toast.makeText(context, context.getString(R.string.providers_partial_list, it), Toast.LENGTH_LONG).show()
                    }
                }
                else -> {
                    val raw = out.raw
                    fetchNote = if (raw != null && raw.entries > 0) {
                        context.getString(
                            R.string.providers_fetch_no_usable,
                            raw.entries,
                            if (openRouter && freeOnly) context.getString(R.string.providers_fetch_free_filter) else ""
                        )
                    } else {
                        val status = raw?.status?.takeIf { it > 0 }
                            ?.let { context.getString(R.string.providers_fetch_http_suffix, it) }.orEmpty()
                        context.getString(R.string.providers_fetch_no_models, status)
                    }
                }
            }
        }
    }

    fun runTest(model: String) {
        val (p, err) = build()
        if (p == null) {
            testResult = ClaudeProviderTestResult(error = err.orEmpty())
            return
        }
        testing = true
        testResult = null
        backend.testProvider(p, model) { res ->
            testing = false
            testResult = res
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.providers_close)) }
                    Text(
                        if (isNew) stringResource(R.string.providers_add_provider) else stringResource(R.string.providers_edit_provider, initial.name),
                        fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        enabled = !saving && name.isNotBlank() && baseUrl.isNotBlank() && (!isNew || key.isNotBlank()),
                        onClick = {
                            val (p, err) = build()
                            if (p == null) {
                                error = err
                                return@TextButton
                            }
                            saving = true
                            error = null
                            onSave(p) { e ->
                                saving = false
                                error = e
                            }
                        }
                    ) {
                        Text(
                            stringResource(if (saving) R.string.providers_saving else R.string.providers_save),
                            color = ClaudeAccent, fontWeight = FontWeight.Bold
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    noteRes?.let { Text(stringResource(it), fontSize = 12.sp, color = muted) }
                    error?.let { Text(it, fontSize = 12.5.sp, color = QuotaRed, fontWeight = FontWeight.SemiBold) }

                    // ---- connection
                    EditorSection(
                        stringResource(R.string.providers_section_connection),
                        stringResource(R.string.providers_section_connection_hint)
                    ) {
                        OutlinedTextField(
                            name, { name = it }, label = { Text(stringResource(R.string.providers_field_name)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            baseUrl, { baseUrl = it }, label = { Text(stringResource(R.string.providers_base_url)) }, singleLine = true,
                            placeholder = { Text("https://api.example.com/anthropic") }, modifier = Modifier.fillMaxWidth(),
                            supportingText = {
                                Text(
                                    stringResource(
                                        if (openaiStyle) R.string.providers_base_url_hint_openai else R.string.providers_base_url_hint
                                    )
                                )
                            }
                        )
                        OutlinedTextField(
                            key, { key = it }, label = { Text(stringResource(R.string.providers_api_key)) }, singleLine = true,
                            placeholder = {
                                Text(
                                    if (isNew) stringResource(R.string.providers_key_placeholder_new)
                                    else stringResource(
                                        R.string.providers_key_placeholder_existing,
                                        initial.api_key_hint ?: stringResource(R.string.providers_saved_key_placeholder)
                                    )
                                )
                            },
                            supportingText = {
                                if (!isNew && initial.api_key_hint != null && key.isBlank()) {
                                    Text(
                                        stringResource(R.string.providers_key_saved_hint, initial.api_key_hint),
                                        fontSize = 10.5.sp, color = muted
                                    )
                                }
                            },
                            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                        )
                        Text(stringResource(R.string.providers_key_how_sent), fontSize = 12.sp, color = muted)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "bearer" to stringResource(R.string.providers_bearer_token),
                                "x-api-key" to stringResource(R.string.providers_x_api_key_header)
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = authMode == mode, onClick = { authMode = mode }, label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ClaudeAccent.copy(alpha = 0.2f))
                                )
                            }
                        }
                        Text(
                            stringResource(
                                if (authMode == "bearer") R.string.providers_auth_bearer_hint else R.string.providers_auth_x_api_key_hint
                            ),
                            fontSize = 11.sp, color = muted
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.providers_openai_compatible), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(stringResource(R.string.providers_openai_compatible_hint), fontSize = 11.sp, color = muted)
                            }
                            Switch(
                                checked = openaiStyle,
                                onCheckedChange = {
                                    openaiStyle = it
                                    // every OpenAI-only endpoint found in the field (NVIDIA, vLLM,
                                    // llama.cpp, LM Studio) takes the key as a Bearer token, and an
                                    // x-api-key left selected turns every turn into a 401.
                                    if (it) authMode = "bearer"
                                },
                                colors = SwitchDefaults.colors(checkedTrackColor = ClaudeAccent)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(enabled = !testing && baseUrl.isNotBlank(), onClick = { runTest(models.firstOrNull()?.id ?: newModel.trim()) }) {
                                Icon(Icons.Outlined.NetworkCheck, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.providers_test_connection))
                            }
                            Spacer(Modifier.width(10.dp))
                            if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = ClaudeAccent)
                        }
                        Text(
                            stringResource(
                                R.string.providers_test_explain,
                                models.firstOrNull()?.id ?: stringResource(R.string.providers_model_id_typed)
                            ),
                            fontSize = 11.sp, color = muted
                        )
                        testResult?.let { TestResultView(it) }
                    }

                    // ---- models
                    EditorSection(
                        stringResource(R.string.providers_section_models, models.size),
                        stringResource(R.string.providers_section_models_hint)
                    ) {
                        if (!openRouter) {
                            OutlinedTextField(
                                modelsUrl, { modelsUrl = it }, label = { Text(stringResource(R.string.providers_models_url)) }, singleLine = true,
                                placeholder = { Text("https://api.example.com/v1/models") }, modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(checked = freeOnly, onCheckedChange = { freeOnly = it }, colors = SwitchDefaults.colors(checkedTrackColor = ClaudeAccent))
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.providers_only_free), fontSize = 12.5.sp)
                            }
                        }
                        val canFetch = openRouter || modelsUrl.isNotBlank()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(enabled = canFetch && !fetching && baseUrl.isNotBlank(), onClick = { runFetch() }) {
                                Icon(Icons.Outlined.CloudDownload, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.providers_fetch_list))
                            }
                            Spacer(Modifier.width(4.dp))
                            if (fetching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = ClaudeAccent)
                            fetchRaw?.let { raw ->
                                IconButton(onClick = { showRaw = true }) {
                                    Icon(
                                        Icons.Outlined.Code, stringResource(R.string.providers_show_raw),
                                        tint = if (raw.status in 200..299) ClaudeAccent else QuotaAmber
                                    )
                                }
                            }
                        }
                        TextButton(enabled = canFetch, onClick = { showMapping = true }) {
                            Text(
                                stringResource(
                                    if (mapping == null) R.string.providers_field_mapping else R.string.providers_field_mapping_custom
                                ),
                                color = ClaudeAccent, fontSize = 12.sp
                            )
                        }
                        fetchError?.let { msg ->
                            Surface(shape = RoundedCornerShape(10.dp), color = QuotaRed.copy(alpha = 0.1f), border = BorderStroke(1.dp, QuotaRed.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.providers_fetch_failed), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                                    Text(msg, fontSize = 11.5.sp)
                                }
                            }
                        }
                        fetchNote?.let { msg ->
                            Surface(shape = RoundedCornerShape(10.dp), color = QuotaAmber.copy(alpha = 0.1f), border = BorderStroke(1.dp, QuotaAmber.copy(alpha = 0.4f)), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.providers_no_models_add), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                                    Text(msg, fontSize = 11.5.sp)
                                }
                            }
                        }
                        if (!canFetch) Text(stringResource(R.string.providers_set_models_url), fontSize = 11.sp, color = muted)
                        if (isNew && key.isBlank() && canFetch) Text(stringResource(R.string.providers_enter_key_first), fontSize = 11.sp, color = muted)

                        models.forEach { m ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable { editingModel = m }.padding(vertical = 4.dp)) {
                                    Text(m.name?.takeIf { it.isNotBlank() } ?: m.id, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(
                                            m.id.takeIf { !m.name.isNullOrBlank() },
                                            m.contextLabel(draft) ?: stringResource(R.string.providers_context_unknown_tap),
                                            m.thinkingLabel(draft),
                                            stringResource(R.string.providers_can_reason).takeIf { m.can_think }
                                        ).joinToString(" · "),
                                        fontSize = 10.5.sp, fontFamily = FontFamily.Monospace,
                                        color = if (m.contextLabel(draft) != null) muted else QuotaAmber, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(enabled = !testing, onClick = { runTest(m.id) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) {
                                    Text(stringResource(R.string.providers_test), color = ClaudeAccent, fontSize = 12.sp)
                                }
                                IconButton(onClick = { editingModel = m }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.Edit, stringResource(R.string.providers_edit_model), Modifier.size(16.dp))
                                }
                                IconButton(onClick = { models = models - m }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.Close, stringResource(R.string.providers_remove_model), Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newModel, onValueChange = { newModel = it }, singleLine = true, modifier = Modifier.weight(1f),
                                placeholder = { Text(stringResource(R.string.providers_model_id_placeholder), fontSize = 12.sp) },
                                textStyle = MaterialTheme.typography.bodySmall
                            )
                            IconButton(
                                enabled = newModel.isNotBlank() && newModel.none { it.isWhitespace() } && models.none { it.id == newModel.trim() },
                                onClick = {
                                    models = models + ClaudeProviderModel(newModel.trim())
                                    newModel = ""
                                }
                            ) { Icon(Icons.Outlined.Add, stringResource(R.string.providers_add_model), tint = ClaudeAccent) }
                        }
                    }

                    // ---- behaviour
                    EditorSection(stringResource(R.string.providers_section_behavior), stringResource(R.string.providers_section_behavior_hint)) {
                        ModelIdField(
                            value = smallModel, onValueChange = { smallModel = it }, models = models,
                            label = stringResource(R.string.providers_background_model),
                            placeholder = stringResource(R.string.providers_background_model_hint)
                        )
                        Text(stringResource(R.string.providers_model_mapping_hint), fontSize = 11.sp, color = muted)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.providers_send_thinking), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(stringResource(R.string.providers_send_thinking_hint), fontSize = 11.sp, color = muted)
                            }
                            Switch(checked = sendThinking, onCheckedChange = { sendThinking = it }, colors = SwitchDefaults.colors(checkedTrackColor = ClaudeAccent))
                        }
                        if (sendThinking) {
                            OutlinedTextField(
                                budgetText, { budgetText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.providers_thinking_budget_field)) }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(stringResource(R.string.providers_default_budget_hint), fontSize = 11.sp, color = muted)
                        Text(stringResource(R.string.providers_model_defaults), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        OutlinedTextField(
                            defaultCtxText, { defaultCtxText = it }, label = { Text(stringResource(R.string.providers_default_context)) }, singleLine = true,
                            isError = parseTokens(defaultCtxText) == null,
                            placeholder = { Text(stringResource(R.string.providers_default_context_placeholder)) }, modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            defaultOutText, { defaultOutText = it }, label = { Text(stringResource(R.string.providers_default_output)) }, singleLine = true,
                            isError = parseTokens(defaultOutText) == null,
                            placeholder = { Text(stringResource(R.string.providers_default_output_placeholder)) }, modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            timeoutText, { timeoutText = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.providers_request_timeout)) }, singleLine = true,
                            placeholder = { Text(stringResource(R.string.providers_default)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            retriesText, { retriesText = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.providers_retries)) }, singleLine = true,
                            placeholder = { Text(stringResource(R.string.providers_retries_default)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            supportingText = { Text(stringResource(R.string.providers_retries_hint)) }
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.providers_disable_betas), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(stringResource(R.string.providers_disable_betas_hint), fontSize = 11.sp, color = muted)
                            }
                            Switch(checked = disableBetas, onCheckedChange = { disableBetas = it }, colors = SwitchDefaults.colors(checkedTrackColor = ClaudeAccent))
                        }
                    }

                    // ---- advanced
                    EditorSection(stringResource(R.string.providers_section_advanced), stringResource(R.string.providers_section_advanced_hint)) {
                        OutlinedTextField(
                            headers, { headers = it }, label = { Text(stringResource(R.string.providers_headers_field)) }, minLines = 2, maxLines = 6,
                            placeholder = { Text("X-Title: AntiGem\nHTTP-Referer: https://example.com") },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            env, { env = it }, label = { Text(stringResource(R.string.providers_environment_field)) }, minLines = 2, maxLines = 6,
                            placeholder = { Text("CLAUDE_CODE_MAX_OUTPUT_TOKENS=8192") },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth()
                        )
                        Text(stringResource(R.string.providers_advanced_hint), fontSize = 11.sp, color = muted)
                    }
                    Text(stringResource(R.string.providers_changes_hint), fontSize = 11.sp, color = muted)
                }
            }
        }
    }

    editingModel?.let { m ->
        ModelEditDialog(m, draft, onDismiss = { editingModel = null }) { updated ->
            models = models.map { if (it.id == m.id) updated else it }
            editingModel = null
        }
    }

    if (showRaw) fetchRaw?.let { raw -> RawResponseDialog(raw, onDismiss = { showRaw = false }) }

    if (showMapping) {
        ModelsMappingDialog(
            raw = fetchRaw, initial = mapping ?: ClaudeModelsMapping(),
            onDismiss = { showMapping = false }
        ) { chosen ->
            val saved = chosen.takeIf { it != ClaudeModelsMapping() }
            mapping = saved
            showMapping = false
            runFetch(saved)
        }
    }

    fetched?.let { list ->
        FetchedModelsDialog(initial.name.ifBlank { name }, list, models, onDismiss = { fetched = null }) { picked ->
            // fill in sizes the saved models lack, then add the new ones
            val bySize = list.associateBy { it.id }
            models = models.map { m ->
                val f = bySize[m.id]
                if (f != null && (m.context_length == 0L || (f.can_think && !m.can_think))) {
                    m.copy(
                        context_length = m.context_length.takeIf { it > 0 } ?: f.context_length,
                        max_output_tokens = m.max_output_tokens.takeIf { it > 0 } ?: f.max_output_tokens,
                        can_think = m.can_think || f.can_think
                    )
                } else m
            } + picked.filter { p -> models.none { it.id == p.id } }
            fetched = null
        }
    }
}

@Composable
private fun EditorSection(title: String, subtitle: String, content: @Composable () -> Unit) {
    ClaudeCard {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelEditDialog(model: ClaudeProviderModel, provider: ClaudeProvider, onDismiss: () -> Unit, onSave: (ClaudeProviderModel) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    var name by remember { mutableStateOf(model.name.orEmpty()) }
    var ctx by remember { mutableStateOf(if (model.context_length > 0) model.context_length.toString() else "") }
    var out by remember { mutableStateOf(if (model.max_output_tokens > 0) model.max_output_tokens.toString() else "") }
    var thinkMode by remember { mutableStateOf(model.thinking_mode) }
    var budgetText by remember { mutableStateOf(if (model.thinking_budget > 0) model.thinking_budget.toString() else "16000") }
    val ctxValue = parseTokens(ctx)
    val outValue = parseTokens(out)
    val budget = budgetText.trim().toIntOrNull()
    val budgetOk = thinkMode != "budget" || (budget != null && budget >= 1024)
    val inherited = if (provider.thinking_budget > 0) {
        stringResource(R.string.providers_thinking_inherited, tokenLabel(provider.thinking_budget.toLong()))
    } else stringResource(R.string.providers_no_thinking_budget)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(model.id, fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFamily.Monospace) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text(stringResource(R.string.providers_display_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    ctx, { ctx = it }, label = { Text(stringResource(R.string.providers_context_window_field)) },
                    singleLine = true, isError = ctxValue == null,
                    placeholder = {
                        Text(
                            if (provider.default_context > 0) {
                                stringResource(R.string.providers_default_value, tokenLabel(provider.default_context))
                            } else stringResource(R.string.providers_context_placeholder)
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text(stringResource(R.string.providers_context_hint)) }
                )
                OutlinedTextField(
                    out, { out = it }, label = { Text(stringResource(R.string.providers_max_output_field)) },
                    singleLine = true, isError = outValue == null,
                    placeholder = {
                        Text(
                            if (provider.default_max_output > 0) {
                                stringResource(R.string.providers_default_value, tokenLabel(provider.default_max_output))
                            } else stringResource(R.string.providers_output_placeholder)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.providers_thinking_title), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (model.can_think) Text(stringResource(R.string.providers_model_can_reason), fontSize = 11.sp, color = muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "" to stringResource(R.string.providers_think_inherit),
                        "off" to stringResource(R.string.providers_think_never),
                        "budget" to stringResource(R.string.providers_think_custom)
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = thinkMode == mode, onClick = { thinkMode = mode }, label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ClaudeAccent.copy(alpha = 0.2f))
                        )
                    }
                }
                if (thinkMode == "") Text(stringResource(R.string.providers_think_inherits, inherited), fontSize = 11.sp, color = muted)
                if (thinkMode == "off") Text(stringResource(R.string.providers_think_never_hint), fontSize = 11.sp, color = muted)
                if (thinkMode == "budget") {
                    OutlinedTextField(
                        budgetText, { budgetText = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.providers_thinking_budget_field)) }, singleLine = true,
                        isError = !budgetOk, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text(stringResource(R.string.providers_think_budget_hint)) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ctxValue != null && outValue != null && budgetOk, onClick = {
                onSave(
                    model.copy(
                        name = name.trim().ifBlank { null }, context_length = ctxValue ?: 0, max_output_tokens = outValue ?: 0,
                        thinking_mode = thinkMode, thinking_budget = if (thinkMode == "budget") budget ?: 0 else 0
                    )
                )
            }) { Text(stringResource(R.string.providers_ok), color = ClaudeAccent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.providers_cancel)) } }
    )
}

@Composable
private fun FetchedModelsDialog(
    providerName: String,
    models: List<ClaudeProviderModel>,
    current: List<ClaudeProviderModel>,
    onDismiss: () -> Unit,
    onAdd: (List<ClaudeProviderModel>) -> Unit
) {
    val existing = remember(current) { current.map { it.id }.toSet() }
    var picked by remember { mutableStateOf(models.map { it.id }.filter { it !in existing }.toSet()) }
    var query by remember { mutableStateOf("") }
    val shown = models.filter { query.isBlank() || it.id.contains(query, true) || it.name.orEmpty().contains(query, true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.providers_fetched_title, providerName, models.size), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (models.size > 8) {
                    OutlinedTextField(
                        query, { query = it }, placeholder = { Text(stringResource(R.string.providers_search)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                }
                Row {
                    TextButton(onClick = { picked = picked + shown.map { it.id }.filter { it !in existing } }) {
                        Text(stringResource(R.string.providers_select_all))
                    }
                    TextButton(onClick = { picked = picked - shown.map { it.id }.toSet() }) {
                        Text(stringResource(R.string.providers_none))
                    }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(shown, key = { it.id }) { m ->
                        val added = m.id in existing
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !added) { picked = if (m.id in picked) picked - m.id else picked + m.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = added || m.id in picked, onCheckedChange = null, enabled = !added,
                                colors = CheckboxDefaults.colors(checkedColor = ClaudeAccent)
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                Text(m.name?.takeIf { it.isNotBlank() } ?: m.id, fontSize = 13.sp)
                                Text(
                                    listOfNotNull(
                                        m.id, m.contextLabel(),
                                        stringResource(R.string.providers_can_reason).takeIf { m.can_think },
                                        stringResource(R.string.providers_added).takeIf { added }
                                    ).joinToString(" · "),
                                    fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(models.filter { it.id in picked }) }) {
                Text(
                    if (picked.isEmpty()) stringResource(R.string.providers_update_sizes)
                    else stringResource(R.string.providers_add_count, picked.size),
                    color = ClaudeAccent
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.providers_cancel)) } }
    )
}

/** A text field for a model id with a dropdown of the provider's models (typing any id still works). */
@Composable
private fun ModelIdField(
    value: String,
    onValueChange: (String) -> Unit,
    models: List<ClaudeProviderModel>,
    label: String,
    placeholder: String
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value, onValueChange, label = { Text(label) }, singleLine = true, placeholder = { Text(placeholder) },
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                if (models.isNotEmpty()) {
                    IconButton(onClick = { open = !open }) {
                        Icon(Icons.Filled.ArrowDropDown, stringResource(R.string.providers_choose_model))
                    }
                }
            }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.providers_same_as_chat), fontSize = 13.sp) },
                onClick = { onValueChange(""); open = false }
            )
            models.forEach { m ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(m.name?.takeIf { it.isNotBlank() } ?: m.id, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!m.name.isNullOrBlank()) Text(m.id, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                        }
                    },
                    onClick = { onValueChange(m.id); open = false }
                )
            }
        }
    }
}

/** The request and the raw answer of a model fetch, so a server problem can be told from an app problem. */
@Composable
private fun RawResponseDialog(raw: ClaudeFetchRaw, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val verdict = when {
        raw.status == 0 -> stringResource(R.string.providers_raw_no_answer)
        raw.status !in 200..299 -> stringResource(R.string.providers_raw_refused, raw.status)
        raw.entries == 0 -> stringResource(R.string.providers_raw_empty, raw.status)
        raw.kept < raw.entries -> stringResource(R.string.providers_raw_kept, raw.entries, raw.kept)
        else -> stringResource(R.string.providers_raw_all, raw.entries)
    }
    val getLine = stringResource(R.string.providers_raw_get, raw.url)
    val cutLabel = stringResource(R.string.providers_raw_cut)
    val text = buildString {
        appendLine(getLine)
        raw.request_headers.forEach { appendLine(it) }
        appendLine()
        appendLine("HTTP ${raw.status}")
        append(raw.body)
        if (raw.truncated) append(cutLabel)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.providers_raw_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(verdict, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.providers_raw_get, raw.url), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                raw.request_headers.forEach { Text(it, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = muted) }
                HorizontalDivider()
                Text(
                    stringResource(R.string.providers_raw_counts, raw.status, raw.entries, raw.kept),
                    fontSize = 11.sp, color = muted
                )
                if (raw.pages > 0) {
                    Text(
                        stringResource(
                            if (raw.pages == 1) R.string.providers_pages_one else R.string.providers_pages_many,
                            raw.pages, raw.pagination.ifBlank { stringResource(R.string.providers_pagination_none) }
                        ),
                        fontSize = 11.sp, color = muted
                    )
                }
                if (raw.paging_error.isNotBlank()) {
                    Text(stringResource(R.string.providers_raw_stopped, raw.paging_error), fontSize = 11.sp, color = QuotaAmber)
                }
                Text(stringResource(R.string.providers_raw_first_page), fontSize = 10.5.sp, color = muted)
                Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                    Column(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(8.dp)) {
                        Text(
                            raw.body.ifBlank { stringResource(R.string.providers_empty_body) } +
                                if (raw.truncated) stringResource(R.string.providers_raw_cut) else "",
                            fontSize = 10.5.sp, fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(text))
                Toast.makeText(context, context.getString(R.string.providers_copied), Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(14.dp), tint = ClaudeAccent)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.providers_copy), color = ClaudeAccent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.providers_close)) } }
    )
}

/** A text field for a path / name with a dropdown of suggestions (typing anything still works). */
@Composable
private fun SuggestField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    options: List<ClaudeRawKey>,
    placeholder: String? = null,
    autoLabel: String? = null
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value, onValueChange, label = { Text(label) }, singleLine = true,
            placeholder = { Text(placeholder ?: stringResource(R.string.providers_detect_placeholder)) },
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                IconButton(onClick = { open = !open }) {
                    Icon(Icons.Filled.ArrowDropDown, stringResource(R.string.providers_choose))
                }
            }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            DropdownMenuItem(
                text = { Text(autoLabel ?: stringResource(R.string.providers_detect_auto), fontSize = 13.sp) },
                onClick = { onValueChange(""); open = false }
            )
            options.forEach { o ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                o.path.ifBlank { stringResource(R.string.providers_top_level) },
                                fontSize = 13.sp, fontFamily = FontFamily.Monospace
                            )
                            if (o.sample.isNotBlank()) Text(o.sample, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    onClick = { onValueChange(o.path); open = false }
                )
            }
        }
    }
}

/**
 * Tells the fetch how to read a provider whose model list the app does not understand by itself: where the array is,
 * which field is the id / name / size, and how the pages are chained. Suggestions come from the last fetch's answer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelsMappingDialog(
    raw: ClaudeFetchRaw?,
    initial: ClaudeModelsMapping,
    onDismiss: () -> Unit,
    onApply: (ClaudeModelsMapping) -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    var m by remember { mutableStateOf(initial) }
    val lists = raw?.lists.orEmpty()
    val topKeys = raw?.top_keys.orEmpty()
    // the keys of the list being mapped (the chosen path, else the first list found)
    val current = lists.firstOrNull { it.path == m.list_path } ?: lists.firstOrNull()
    val itemKeys = current?.keys.orEmpty()
    var sizeText by remember { mutableStateOf(if (initial.page_size > 0) initial.page_size.toString() else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.providers_mapping_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        if (raw == null || lists.isEmpty()) R.string.providers_mapping_hint_empty else R.string.providers_mapping_hint
                    ),
                    fontSize = 11.5.sp, color = muted
                )
                Text(stringResource(R.string.providers_mapping_where), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                SuggestField(
                    m.list_path, { m = m.copy(list_path = it) }, stringResource(R.string.providers_list_path),
                    lists.map {
                        ClaudeRawKey(
                            it.path,
                            stringResource(R.string.providers_items_count, it.count) +
                                if (it.strings) stringResource(R.string.providers_ids_as_text) else ""
                        )
                    }
                )
                Text(stringResource(R.string.providers_mapping_fields), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                SuggestField(m.id_field, { m = m.copy(id_field = it) }, stringResource(R.string.providers_field_id), itemKeys)
                SuggestField(
                    m.name_field, { m = m.copy(name_field = it) }, stringResource(R.string.providers_display_name),
                    itemKeys, stringResource(R.string.providers_pagination_none)
                )
                SuggestField(
                    m.context_field, { m = m.copy(context_field = it) }, stringResource(R.string.providers_context_window_field),
                    itemKeys, stringResource(R.string.providers_pagination_none)
                )
                SuggestField(
                    m.max_output_field, { m = m.copy(max_output_field = it) }, stringResource(R.string.providers_mapping_max_output),
                    itemKeys, stringResource(R.string.providers_pagination_none)
                )
                OutlinedTextField(
                    m.strip_prefix, { m = m.copy(strip_prefix = it) },
                    label = { Text(stringResource(R.string.providers_strip_prefix)) },
                    singleLine = true, placeholder = { Text(stringResource(R.string.claudepx_strip_prefix_placeholder)) }, modifier = Modifier.fillMaxWidth()
                )

                Text(stringResource(R.string.providers_pagination), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "" to stringResource(R.string.providers_page_detect),
                        "none" to stringResource(R.string.providers_page_none),
                        "cursor" to stringResource(R.string.providers_page_cursor),
                        "token" to stringResource(R.string.providers_page_token),
                        "next_url" to stringResource(R.string.providers_page_next_url)
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = m.pagination == mode, onClick = { m = m.copy(pagination = mode) }, label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ClaudeAccent.copy(alpha = 0.2f))
                        )
                    }
                }
                Text(
                    when (m.pagination) {
                        "" -> stringResource(R.string.providers_page_detect_hint) +
                            (raw?.takeIf { it.pages > 0 }?.let {
                                stringResource(
                                    R.string.providers_page_last_fetch, it.pages,
                                    it.pagination.ifBlank { stringResource(R.string.providers_pagination_none) }
                                )
                            } ?: "")
                        "none" -> stringResource(R.string.providers_page_none_hint)
                        "cursor" -> stringResource(R.string.providers_page_cursor_hint)
                        "token" -> stringResource(R.string.providers_page_token_hint)
                        else -> stringResource(R.string.providers_page_next_url_hint)
                    },
                    fontSize = 11.sp, color = muted
                )
                if (m.pagination == "cursor") {
                    SuggestField(
                        m.more_field, { m = m.copy(more_field = it) },
                        stringResource(R.string.providers_more_field), topKeys, "has_more"
                    )
                }
                if (m.pagination == "cursor" || m.pagination == "token" || m.pagination == "next_url") {
                    SuggestField(
                        m.next_field, { m = m.copy(next_field = it) },
                        when (m.pagination) {
                            "cursor" -> stringResource(R.string.providers_next_field_cursor)
                            "token" -> stringResource(R.string.providers_next_field_token)
                            else -> stringResource(R.string.providers_next_field_url)
                        },
                        topKeys, stringResource(R.string.providers_default)
                    )
                }
                if (m.pagination == "cursor" || m.pagination == "token") {
                    OutlinedTextField(
                        m.page_param, { m = m.copy(page_param = it) },
                        label = { Text(stringResource(R.string.providers_page_param)) },
                        singleLine = true, placeholder = { Text(if (m.pagination == "cursor") "after_id" else "page_token") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (m.pagination != "none") {
                    OutlinedTextField(
                        sizeText, { sizeText = it.filter(Char::isDigit); m = m.copy(page_size = sizeText.toIntOrNull() ?: 0) },
                        label = { Text(stringResource(R.string.providers_page_size)) },
                        singleLine = true, placeholder = { Text(stringResource(R.string.providers_provider_default)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
                    )
                    if (m.page_size > 0) {
                        OutlinedTextField(
                            m.limit_param, { m = m.copy(limit_param = it) },
                            label = { Text(stringResource(R.string.providers_limit_param)) },
                            singleLine = true, placeholder = { Text(stringResource(R.string.prov_limit_context)) }, modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Text(stringResource(R.string.providers_mapping_limit), fontSize = 10.5.sp, color = muted)
            }
        },
        confirmButton = { TextButton(onClick = { onApply(m) }) { Text(stringResource(R.string.providers_apply_fetch), color = ClaudeAccent) } },
        dismissButton = {
            Row {
                TextButton(onClick = { m = ClaudeModelsMapping(); sizeText = "" }) { Text(stringResource(R.string.providers_reset)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.providers_cancel)) }
            }
        }
    )
}

/**
 * Adds or replaces the API key of one provider without opening the whole editor. A blank field keeps the saved key,
 * so "Cancel" and "Save" never destroy it by accident.
 */
@Composable
private fun ProviderKeyDialog(p: ClaudeProvider, backend: ClaudeChatBackend, onDismiss: () -> Unit, onSaved: (ClaudeProvider) -> Unit) {
    val context = LocalContext.current
    var key by remember(p.id) { mutableStateOf("") }
    var saving by remember(p.id) { mutableStateOf(false) }
    var error by remember(p.id) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = {
            Text(
                stringResource(if (p.api_key_hint == null) R.string.providers_key_add_title else R.string.providers_key_replace_title)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.providers_key_for, p.name, p.base_url), fontSize = 12.sp)
                if (p.api_key_hint != null) {
                    Text(stringResource(R.string.providers_key_saved, p.api_key_hint), fontSize = 11.5.sp, color = QuotaAmber)
                }
                OutlinedTextField(
                    key, { key = it }, label = { Text(stringResource(R.string.providers_api_key)) }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.providers_sk_placeholder)) },
                    modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation()
                )
                Text(
                    stringResource(R.string.providers_key_hint),
                    fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
                error?.let { Text(it, fontSize = 11.5.sp, color = QuotaRed) }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && key.isNotBlank(), onClick = {
                saving = true
                error = null
                backend.saveProvider(p.copy(api_key = key.trim())) { err ->
                    saving = false
                    if (err == null) {
                        Toast.makeText(context, context.getString(R.string.providers_key_saved_toast), Toast.LENGTH_SHORT).show()
                        onDismiss()
                        // running chats keep the key they started with
                        onSaved(p)
                    } else {
                        error = err
                    }
                }
            }) {
                Text(stringResource(if (saving) R.string.providers_saving else R.string.providers_save_key), color = ClaudeAccent)
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.providers_cancel)) }
        }
    )
}

// ---------------------------------------------------------------- quick add

/** "api.moonshot.ai" → "moonshot", "localhost:8080" → "localhost": a name the user can keep or change. */
private fun providerNameOf(url: String): String {
    val host = url.trim().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':')
    val cleaned = host.removePrefix("www.").removePrefix("api.").ifBlank { host }
    return cleaned.substringBefore('.').replaceFirstChar { it.uppercase() }
}

private fun isLoopbackHost(url: String): Boolean {
    val host = url.trim().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':')
    return host == "localhost" || host == "127.0.0.1" || host == "[::1]" || host == "::1" || host.endsWith(".local")
}

/**
 * Quick add for a custom endpoint: paste the base URL, detect what the endpoint serves, pick a model, add the key.
 * It ends in the same saved-provider prompt as the full editor, so the chats already running can move over.
 */
@Composable
private fun QuickAddProviderDialog(backend: ClaudeChatBackend, onDismiss: () -> Unit, onSaved: (ClaudeProvider, String) -> Unit) {
    val context = LocalContext.current
    var baseUrl by remember { mutableStateOf("https://") }
    var key by remember { mutableStateOf("") }
    var keyVisible by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var nameTouched by remember { mutableStateOf(false) }
    var authMode by remember { mutableStateOf("bearer") }
    var detecting by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<ClaudeProviderModel>>(emptyList()) }
    var modelsUrl by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    val probes = remember { mutableStateMapOf<String, ClaudeProviderTestResult>() }

    val trimmed = baseUrl.trim()
    val hasScheme = trimmed.startsWith("http://") || trimmed.startsWith("https://")
    val badScheme = trimmed.contains("://") && !hasScheme
    val usableUrl = normaliseBaseUrl(when {
        trimmed.isBlank() || badScheme -> ""
        hasScheme -> trimmed
        else -> "http://$trimmed"
    })
    val needsKey = usableUrl.isNotBlank() && !isLoopbackHost(usableUrl)
    val hostOk = usableUrl.removePrefix("https://").removePrefix("http://").isNotBlank()
    val canDetect = hostOk && !detecting && (key.isNotBlank() || !needsKey)
    val preview = if (usableUrl.isBlank()) "" else usableUrl.trimEnd('/') + "/v1/messages"

    fun probe(vararg modelIds: String) {
        val draft = ClaudeProvider(
            name = name.ifBlank { providerNameOf(usableUrl) }, base_url = usableUrl,
            api_key = key.trim(), auth_mode = authMode
        )
        probing = true
        var left = modelIds.size
        for (id in modelIds) {
            backend.testProvider(draft, id) { res ->
                probes[id] = res
                left--
                if (left <= 0) probing = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving && !detecting) onDismiss() },
        title = { Text(stringResource(R.string.providers_quick_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.providers_quick_intro), fontSize = 12.sp)
                OutlinedTextField(
                    baseUrl, {
                        baseUrl = it
                        error = null
                        models = emptyList()
                        modelsUrl = null
                        picked = ""
                        probes.clear()
                        if (!nameTouched) name = providerNameOf(it)
                    },
                    label = { Text(stringResource(R.string.providers_base_url)) }, singleLine = true,
                    placeholder = { Text("https://api.example.com/anthropic") },
                    isError = badScheme, modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        Text(
                            when {
                                badScheme -> stringResource(R.string.providers_scheme_error)
                                trimmed.isNotBlank() && !hasScheme -> stringResource(R.string.providers_scheme_added)
                                preview.isNotBlank() -> stringResource(R.string.providers_chats_post, preview)
                                else -> stringResource(R.string.providers_base_url_hint)
                            },
                            fontSize = 10.5.sp
                        )
                    }
                )
                OutlinedTextField(
                    key, { key = it; error = null },
                    label = {
                        Text(stringResource(if (needsKey) R.string.providers_api_key else R.string.providers_api_key_optional))
                    },
                    singleLine = true, placeholder = { Text(stringResource(R.string.providers_sk_placeholder)) },
                    visualTransformation = if (keyVisible) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { keyVisible = !keyVisible }) {
                            Icon(
                                if (keyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                stringResource(R.string.providers_show_key), Modifier.size(18.dp)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf("bearer" to stringResource(R.string.providers_bearer_short), "x-api-key" to "x-api-key").forEach { (mode, label) ->
                        FilterChip(
                            selected = authMode == mode, onClick = { authMode = mode; error = null },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ClaudeAccent.copy(alpha = 0.2f))
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = canDetect, onClick = {
                        detecting = true
                        error = null
                        models = emptyList()
                        probes.clear()
                        backend.detectFormModels(usableUrl, key.trim()) { found, listUrl, err ->
                            detecting = false
                            models = found
                            modelsUrl = listUrl
                            if (found.isNotEmpty()) {
                                picked = found.first().id
                                if (!nameTouched && name.isBlank()) name = providerNameOf(usableUrl)
                            } else {
                                error = err ?: context.getString(R.string.providers_no_models_found)
                            }
                        }
                    }) {
                        if (detecting) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = ClaudeAccent)
                        else Icon(Icons.Outlined.CloudDownload, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (detecting) R.string.providers_detecting else R.string.providers_detect_models))
                    }
                    if (models.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(enabled = !probing, onClick = { probe(*models.map { it.id }.toTypedArray()) }) {
                            Icon(Icons.Outlined.Speed, null, Modifier.size(16.dp), tint = ClaudeAccent)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(if (probing) R.string.providers_measuring else R.string.providers_check_latency),
                                color = ClaudeAccent
                            )
                        }
                    }
                }
                error?.let { Text(it, fontSize = 11.5.sp, color = QuotaRed) }
                if (models.isNotEmpty()) {
                    Text(stringResource(R.string.providers_pick_model), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                    models.take(40).forEach { m ->
                        val probe = probes[m.id]
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { picked = m.id }.padding(vertical = 5.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(m.name?.takeIf { it.isNotBlank() } ?: m.id, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                            LatencyPill(probe)
                            Spacer(Modifier.width(6.dp))
                            RadioButton(selected = picked == m.id, onClick = { picked = m.id })
                        }
                    }
                    if (models.size > 40) {
                        Text(
                            stringResource(R.string.providers_more_models, models.size - 40),
                            fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }
                }
                OutlinedTextField(
                    name, { name = it; nameTouched = true }, label = { Text(stringResource(R.string.providers_field_name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val canAdd = !saving && !detecting && hostOk && models.isNotEmpty() && picked.isNotBlank() &&
                (key.isNotBlank() || !needsKey)
            TextButton(
                enabled = canAdd,
                onClick = {
                    saving = true
                    error = null
                    val provider = ClaudeProvider(
                        name = name.ifBlank { providerNameOf(usableUrl) },
                        base_url = usableUrl,
                        api_key = key.trim().ifBlank { null },
                        models_url = modelsUrl.orEmpty(),
                        auth_mode = authMode,
                        // the picked model first, so it is the one the chat's picker offers on top
                        models = models.sortedBy { if (it.id == picked) 0 else 1 }
                    )
                    backend.addProvider(provider) { saved, err ->
                        saving = false
                        if (saved != null) {
                            Toast.makeText(context, context.getString(R.string.providers_provider_added), Toast.LENGTH_SHORT).show()
                            onSaved(saved, picked)
                        } else {
                            error = err ?: context.getString(R.string.providers_provider_not_saved)
                        }
                    }
                }
            ) {
                Text(
                    stringResource(if (saving) R.string.providers_adding else R.string.providers_add),
                    color = ClaudeAccent, fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !saving && !detecting, onClick = onDismiss) { Text(stringResource(R.string.providers_cancel)) }
        }
    )
}
