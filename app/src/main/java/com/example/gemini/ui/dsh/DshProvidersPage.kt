package com.example.gemini.ui.dsh

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.agent.dsh.DshBuiltinProvider
import com.example.gemini.data.agent.dsh.DshConfig
import com.example.gemini.data.agent.dsh.DshCustomModel
import com.example.gemini.data.agent.dsh.DshCustomProvider
import com.example.gemini.data.agent.dsh.DshModel
import com.example.gemini.data.agent.dsh.DshProviderTestResult
import com.example.gemini.data.agent.dsh.DshSettings
import com.example.gemini.theme.QuotaAmber
import com.example.gemini.theme.QuotaGreen
import com.example.gemini.theme.QuotaRed
import com.example.gemini.ui.claude.ClaudeCard
import com.example.gemini.ui.components.AppToastHelper
import com.example.gemini.ui.components.ChatToastType
import com.example.gemini.ui.components.DshAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private fun providersToast(msg: String, ok: Boolean = true) =
    AppToastHelper.showToast(msg, if (ok) ChatToastType.SUCCESS else ChatToastType.ERROR)

private fun countText(n: Int) = if (n > 0) n.toString() else ""

private fun headersToText(h: Map<String, String>) = h.entries.joinToString("\n") { "${it.key}: ${it.value}" }

private fun apiLabel(api: String): String = when (api.ifBlank { DshCustomProvider.API_CHAT }) {
    DshCustomProvider.API_RESPONSES -> "OpenAI Responses"
    DshCustomProvider.API_ANTHROPIC -> "Anthropic"
    DshCustomProvider.API_GEMINI -> "Gemini"
    else -> "OpenAI chat"
}

private fun providerDisplayName(cfg: DshConfig, id: String, models: List<DshModel>): String =
    cfg.providers.firstOrNull { it.id == id }?.name
        ?: cfg.custom_providers.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() }
        ?: models.firstOrNull { it.provider == id }?.providerName?.takeIf { it.isNotBlank() }
        ?: id.ifBlank { "deepseek" }

private fun liveModelDetails(m: DshModel): String {
    val parts = mutableListOf<String>()
    if (m.contextWindow > 0) parts += "context ${m.contextWindow}"
    if (m.maxTokens > 0) parts += "max ${m.maxTokens}"
    if (m.efforts.isNotEmpty()) parts += "effort ${m.efforts.joinToString("/")}"
    return parts.joinToString(" · ")
}

/**
 * Settings → DeepSeek Harness → Providers & models.
 *
 * This is the upstream page's structure and its main cards (default model, built-in providers and their key, custom
 * providers). The upstream provider editor is much larger; this one keeps the fields that the fork's profile patch
 * actually writes (name, endpoint, API type and key) instead of the per-model editor.
 */
@Composable
fun DshProvidersPage(ctl: DshSettingsController) {
    val settings = ctl.settings
    val scope = rememberCoroutineScope()
    val config by settings.config.collectAsState()
    val loadError by settings.error.collectAsState()
    val restartPending by settings.restartPending.collectAsState()
    val models by ctl.models.collectAsState()
    var editing by remember { mutableStateOf<DshCustomProvider?>(null) }
    var keyFor by remember { mutableStateOf<DshBuiltinProvider?>(null) }
    var toDelete by remember { mutableStateOf<DshCustomProvider?>(null) }
    var picking by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)

    LaunchedEffect(Unit) {
        settings.refresh()
        if (ctl.models.value.isEmpty()) ctl.refreshModels()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(DshL.dsh.providers.providersAndKeys, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(DshL.dsh.providers.whereDeepseekHarnessGetsItsModels, fontSize = 11.5.sp, lineHeight = 15.sp, color = muted)
            }
            if (config == null && loadError == null) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = DshAccent)
            } else {
                IconButton(onClick = {
                    settings.refresh()
                    scope.launch { ctl.refreshModels() }
                }) { Icon(Icons.Outlined.Refresh, DshL.common.refresh) }
            }
        }
        if (restartPending) ProvNote(DshL.dsh.providers.savedDeepseekHarnessRestartsWithIt, DshAccent)
        loadError?.let { ProvNote(it, QuotaRed) }
        val cfg = config
        if (cfg != null) {
            ProvDefaultModelCard(cfg, models, settings, onChange = { picking = true })
            ProvBuiltinCard(cfg, onOpen = { keyFor = it })
            ProvCustomCard(cfg, onAdd = { editing = DshCustomProvider() }, onEdit = { editing = it }, onDelete = { toDelete = it })
        }
    }

    val loaded = config ?: return
    keyFor?.let { p -> ProvKeyDialog(p, loaded, settings, onDismiss = { keyFor = null }) }
    if (picking) {
        ProvDefaultModelSheet(
            loaded, models,
            onRefresh = { scope.launch { ctl.refreshModels() } },
            onDismiss = { picking = false }
        ) { provider, model, efforts ->
            picking = false
            val keep = loaded.reasoning_effort.takeIf { it.isNotBlank() && it in efforts }.orEmpty()
            settings.setDefaultModel(provider, model, keep) { err ->
                if (err == null) providersToast(DshL.dsh.providers.defaultModelModel(model)) else providersToast(err, ok = false)
            }
        }
    }
    editing?.let { p -> ProvEditor(p, loaded, ctl, onDismiss = { editing = null }) }
    toDelete?.let { p -> ProvDeleteDialog(p, loaded, settings, onDismiss = { toDelete = null }) }
}

@Composable
private fun ProvNote(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.1f), border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
    }
}

@Composable
private fun ProvTag(text: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(
        text, fontSize = 10.5.sp, color = color.copy(alpha = 0.8f),
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.08f)).padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

// ---------------------------------------------------------------- default model

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProvDefaultModelCard(cfg: DshConfig, models: List<DshModel>, settings: DshSettings, onChange: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val chipColors = FilterChipDefaults.filterChipColors(selectedContainerColor = DshAccent.copy(alpha = 0.2f))
    val live = models.firstOrNull { it.provider == cfg.provider && it.id == cfg.model }
    val custom = cfg.custom_providers.firstOrNull { it.id == cfg.provider }?.models?.firstOrNull { it.id == cfg.model }
    val providerName = providerDisplayName(cfg, cfg.provider, models)
    val modelName = live?.name?.takeIf { it.isNotBlank() } ?: custom?.name?.takeIf { it.isNotBlank() } ?: cfg.model
    val efforts = live?.efforts?.takeIf { it.isNotEmpty() } ?: custom?.efforts.orEmpty()
    val effortChoices = if (cfg.reasoning_effort.isNotBlank() && cfg.reasoning_effort !in efforts) efforts + cfg.reasoning_effort else efforts
    val defaultEffort = live?.defaultEffort.orEmpty()
    var effortSaving by remember { mutableStateOf(false) }
    var titles by remember(cfg.model_titles) { mutableStateOf(cfg.model_titles) }
    val savedMax = cfg.max_tokens
    var maxText by remember(savedMax) { mutableStateOf(countText(savedMax)) }
    var maxSaving by remember { mutableStateOf(false) }
    val maxValue = if (maxText.isBlank()) 0 else maxText.toIntOrNull()

    fun setEffort(e: String) {
        if (effortSaving || e == cfg.reasoning_effort) return
        effortSaving = true
        settings.setDefaultModel(cfg.provider, cfg.model, e) { err ->
            effortSaving = false
            if (err != null) providersToast(err, ok = false)
        }
    }

    fun setTitles(on: Boolean) {
        titles = on
        settings.setModelTitles(on) { err ->
            if (err != null) {
                titles = !on
                providersToast(err, ok = false)
            }
        }
    }

    ClaudeCard(Modifier.searchableSetting(
        com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.providers.defaultModel,
        hint = DshL.dsh.providers.usedWhenDeepseekHarnessStartsAnd,
        keywords = "model picker new chats", page = "PROVIDERS"
    )) {
        Text(DshL.dsh.providers.defaultModel, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(DshL.dsh.providers.usedWhenDeepseekHarnessStartsAnd, fontSize = 11.5.sp, lineHeight = 15.sp, color = muted)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onChange).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(modelName.ifBlank { providerName }, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val modelId = cfg.model
                Text(
                    if (modelName != modelId && modelId.isNotBlank()) "$providerName · $modelId" else providerName,
                    fontSize = 11.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onChange) { Text(DshL.dsh.providers.change, color = DshAccent) }
        }
        if (cfg.providers.any { it.id == cfg.provider } && !cfg.hasKey(cfg.provider)) {
            Text(DshL.dsh.providers.noKeySavedForProvidernameAdd(providerName), fontSize = 11.5.sp, color = QuotaAmber)
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                DshL.dsh.providers.reasoningEffort, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp,
                modifier = Modifier.searchableSetting(
                    com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.providers.reasoningEffort,
                    keywords = "thinking level", page = "PROVIDERS"
                )
            )
            if (effortSaving) {
                Spacer(Modifier.width(8.dp))
                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = DshAccent)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = cfg.reasoning_effort.isBlank(), onClick = { setEffort("") }, colors = chipColors,
                label = { Text(if (defaultEffort.isNotBlank()) DshL.dsh.providers.defaultDefaulteffort(defaultEffort) else DshL.common.default) }
            )
            effortChoices.forEach { e ->
                FilterChip(selected = cfg.reasoning_effort == e, onClick = { setEffort(e) }, colors = chipColors, label = { Text(e) })
            }
        }
        if (efforts.isEmpty()) {
            Text(
                if (models.isEmpty()) DshL.dsh.providers.theModelsEffortLevelsShowWhile else DshL.dsh.providers.thisModelHasNoEffortLevels,
                fontSize = 11.sp, color = muted
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                maxText, { maxText = it.filter(Char::isDigit).take(9) }, label = { Text(DshL.dsh.providers.maxOutputTokens) }, singleLine = true,
                isError = maxValue == null, placeholder = { Text("32768") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.searchableSetting(
                    com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.providers.maxOutputTokens,
                    hint = DshL.dsh.providers.theMostOneReplyMayWrite, keywords = "limit length reply", page = "PROVIDERS"
                ).weight(1f),
                supportingText = { Text(DshL.dsh.providers.theMostOneReplyMayWrite) }
            )
            if (maxValue != null && maxValue != savedMax) {
                Spacer(Modifier.width(6.dp))
                TextButton(enabled = !maxSaving, onClick = {
                    maxSaving = true
                    settings.setMaxTokens(maxValue) { err ->
                        maxSaving = false
                        if (err == null) {
                            maxText = countText(settings.config.value?.max_tokens ?: maxValue)
                            providersToast(DshL.dsh.providers.maxOutputTokensSaved)
                        } else {
                            providersToast(err, ok = false)
                        }
                    }
                }) { Text(if (maxSaving) DshL.common.saving else DshL.common.save, color = DshAccent) }
            }
        }

        Row(
            Modifier.searchableSetting(
                com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.providers.chatTitlesByTheModel,
                hint = DshL.dsh.providers.oneSmallExtraRequestPerChat, keywords = "name rename automatic", page = "PROVIDERS"
            ).fillMaxWidth().padding(top = 4.dp).toggleRowSemantics(titles, { setTitles(it) }),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(DshL.dsh.providers.chatTitlesByTheModel, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(DshL.dsh.providers.oneSmallExtraRequestPerChat, fontSize = 11.sp, color = muted)
            }
            Switch(
                checked = titles, onCheckedChange = { setTitles(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = DshAccent), modifier = Modifier.mergedIntoRow()
            )
        }
    }
}

/** Picks dsh's default model: every provider's models (from the running dsh), or a typed model id. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProvDefaultModelSheet(
    cfg: DshConfig,
    models: List<DshModel>,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    onPick: (provider: String, model: String, efforts: List<String>) -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val chipColors = FilterChipDefaults.filterChipColors(selectedContainerColor = DshAccent.copy(alpha = 0.2f))
    val listed = remember(models) { models.filter { it.error.isNullOrBlank() && it.id.isNotBlank() }.groupBy { it.provider } }
    val errors = remember(models) { models.filter { !it.error.isNullOrBlank() }.associate { it.provider to it.error.orEmpty() } }
    val order = cfg.providers.map { it.id } + cfg.custom_providers.map { it.id }
    val ids = (order.filter { id -> id in listed || cfg.hasKey(id) || id == cfg.provider || cfg.custom_providers.any { it.id == id } } +
        listed.keys.filter { it !in order }).distinct()
    var provider by remember { mutableStateOf(if (cfg.provider in ids) cfg.provider else ids.firstOrNull().orEmpty()) }
    var query by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf("") }
    val all = listed[provider].orEmpty()
    val shown = all.filter { query.isBlank() || it.id.contains(query, true) || it.name.contains(query, true) }.distinctBy { it.id }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(DshL.dsh.providers.defaultModel, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onRefresh) { Icon(Icons.Outlined.Refresh, DshL.common.refresh) }
            }
            if (ids.isEmpty()) Text(DshL.dsh.providers.addAKeyToAProvider, fontSize = 12.5.sp, color = muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ids.forEach { id ->
                    FilterChip(
                        selected = provider == id, onClick = { provider = id; query = "" }, colors = chipColors,
                        label = { Text(providerDisplayName(cfg, id, models)) }
                    )
                }
            }
            if (all.size > 8) {
                OutlinedTextField(
                    query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
                    placeholder = { Text(DshL.common.search) }
                )
            }
            errors[provider]?.let { e -> Text(DshL.dsh.providers.itsModelsCouldNotBeListed(e), fontSize = 11.5.sp, color = QuotaAmber) }
            if (all.isEmpty() && provider.isNotBlank()) {
                Text(
                    if (models.isEmpty()) DshL.dsh.providers.theModelListIsKnownWhile
                    else DshL.dsh.providers.noModelsListedForThisProvider,
                    fontSize = 12.sp, color = muted
                )
            }
            if (shown.isNotEmpty()) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(shown, key = { it.id }) { m ->
                        val selected = m.provider == cfg.provider && m.id == cfg.model
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(m.provider.ifBlank { provider }, m.id, m.efforts) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    m.name.ifBlank { m.id }, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(liveModelDetails(m), fontSize = 10.5.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (selected) Icon(Icons.Outlined.CheckCircle, null, tint = DshAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            if (provider.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                val providerName = providerDisplayName(cfg, provider, models)
                Text(DshL.dsh.providers.orTypeAModelIdOf(providerName), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                val example = cfg.providers.firstOrNull { it.id == provider }?.default_model.orEmpty()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        typed, { typed = it.trim() }, singleLine = true, modifier = Modifier.weight(1f),
                        placeholder = { Text(example.ifBlank { DshL.dsh.providers.modelId }) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                    TextButton(enabled = typed.isNotBlank(), onClick = {
                        val known = cfg.custom_providers.firstOrNull { it.id == provider }?.models?.firstOrNull { it.id == typed }?.efforts
                            ?: listed[provider]?.firstOrNull { it.id == typed }?.efforts
                        onPick(provider, typed, known.orEmpty())
                    }) { Text(DshL.dsh.providers.use, color = DshAccent) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- built-in providers

@Composable
private fun ProvBuiltinCard(cfg: DshConfig, onOpen: (DshBuiltinProvider) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    var showAll by remember { mutableStateOf(false) }
    val all = cfg.providers
    // the bridge lists DeepSeek and OpenRouter first; the rest open on demand (those with a key stay in view)
    val short = all.filterIndexed { i, p -> i < 6 || cfg.hasKey(p.id) || p.id == cfg.provider }
    val shown = if (showAll) all else short
    ClaudeCard(Modifier.searchableSetting(
        com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.providers.builtInProviders,
        hint = DshL.dsh.providers.tapOneToAddItsKey, keywords = "api key deepseek openrouter", page = "PROVIDERS"
    )) {
        Text(DshL.dsh.providers.builtInProviders, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(DshL.dsh.providers.tapOneToAddItsKey, fontSize = 11.5.sp, lineHeight = 15.sp, color = muted)
        if (all.isEmpty()) Text(DshL.dsh.providers.theServerListedNoProvidersUpdate, fontSize = 12.sp, color = muted, modifier = Modifier.padding(top = 8.dp))
        shown.forEach { p ->
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            val has = cfg.hasKey(p.id)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpen(p) }.padding(horizontal = 2.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Key, null, tint = if (has) QuotaGreen else muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            p.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (p.id == cfg.provider) {
                            Spacer(Modifier.width(6.dp))
                            ProvTag(DshL.common.default, DshAccent)
                        }
                    }
                    Text(p.env, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = muted)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (has) DshL.dsh.providers.keySet else DshL.dsh.providers.noKey, fontSize = 11.5.sp,
                    color = if (has) QuotaGreen else muted,
                    fontWeight = if (has) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
        if (all.size > short.size) {
            TextButton(onClick = { showAll = !showAll }) {
                Text(if (showAll) DshL.dsh.providers.showFewer else DshL.dsh.providers.showAllAllcountProviders(all.size), color = DshAccent, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ProvKeyDialog(p: DshBuiltinProvider, cfg: DshConfig, settings: DshSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val has = p.env in cfg.keys_set
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val sharedWith = cfg.providers.filter { it.env == p.env && it.id != p.id }.joinToString(", ") { it.name }
    val name = p.name
    val env = p.env

    fun saveKey(value: String) {
        busy = true
        error = null
        settings.setKey(env, value) { err ->
            busy = false
            if (err == null) {
                providersToast(if (value.isBlank()) DshL.dsh.providers.removedTheNameKey(name) else DshL.dsh.providers.savedTheNameKey(name))
                onDismiss()
            } else {
                error = err
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (has) DshL.dsh.providers.aKeyIsSavedPasteA else DshL.dsh.providers.noKeySavedYet, fontSize = 13.sp)
                OutlinedTextField(
                    key, { key = it }, label = { Text(DshL.common.apiKey) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(DshL.dsh.providers.keptOnTheServerAsEnv(env), fontSize = 11.sp, color = muted)
                if (sharedWith.isNotEmpty()) Text(DshL.dsh.providers.alsoUsedBySharedwith(sharedWith), fontSize = 11.sp, color = muted)
                if (p.id == "anthropic") {
                    Text(DshL.dsh.providers.theRightChoiceForAnthropicsOwn, fontSize = 11.5.sp, color = DshAccent)
                }
                if (p.key_url.isNotBlank()) {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.key_url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure { providersToast(DshL.dsh.providers.noAppCanOpenThePage, ok = false) }
                        },
                        contentPadding = PaddingValues(horizontal = 0.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp), tint = DshAccent)
                        Spacer(Modifier.width(6.dp))
                        Text(DshL.dsh.providers.getAKey, color = DshAccent)
                    }
                }
                error?.let { Text(it, fontSize = 12.sp, color = QuotaRed) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && key.isNotBlank(), onClick = { saveKey(key) }) {
                Text(if (busy) DshL.common.saving else DshL.common.save, color = DshAccent)
            }
        },
        dismissButton = {
            Row {
                if (has) TextButton(enabled = !busy, onClick = { saveKey("") }) { Text(DshL.dsh.providers.removeKey, color = QuotaRed) }
                TextButton(onClick = onDismiss) { Text(DshL.common.cancel) }
            }
        }
    )
}

// ---------------------------------------------------------------- custom providers

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProvCustomCard(
    cfg: DshConfig,
    onAdd: () -> Unit,
    onEdit: (DshCustomProvider) -> Unit,
    onDelete: (DshCustomProvider) -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    ClaudeCard(Modifier.searchableSetting(
        com.example.gemini.ui.settings.SettingsSection.DSH, DshL.dsh.providers.customProviders,
        hint = DshL.dsh.providers.anyOtherEndpointAGatewaySail,
        keywords = "endpoint base url gateway", page = "PROVIDERS"
    )) {
        Text(DshL.dsh.providers.customProviders, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(DshL.dsh.providers.anyOtherEndpointAGatewaySail, fontSize = 11.5.sp, lineHeight = 15.sp, color = muted)
        if (cfg.custom_providers.isEmpty()) {
            Text(DshL.dsh.providers.noneYet, fontSize = 12.sp, color = muted, modifier = Modifier.padding(top = 8.dp))
        }
        cfg.custom_providers.forEach { p ->
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            val title = p.name.ifBlank { p.id }
            val count = p.models.size
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onEdit(p) }) {
                    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(p.base_url, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    FlowRow(
                        Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ProvTag(apiLabel(p.api))
                        ProvTag(if (count == 1) "1 model" else "$count models")
                        if (cfg.hasKey(p.id)) ProvTag(DshL.dsh.providers.keySet, QuotaGreen) else ProvTag(DshL.dsh.providers.noKey)
                        if (cfg.provider == p.id) ProvTag(DshL.common.default, DshAccent)
                    }
                }
                IconButton(onClick = { onEdit(p) }) { Icon(Icons.Outlined.Edit, DshL.common.edit) }
                IconButton(onClick = { onDelete(p) }) { Icon(Icons.Outlined.Delete, DshL.common.delete, tint = QuotaRed.copy(alpha = 0.8f)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onAdd) {
            Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(DshL.dsh.providers.addAProvider)
        }
    }
}

@Composable
private fun ProvDeleteDialog(p: DshCustomProvider, cfg: DshConfig, settings: DshSettings, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val title = p.name.ifBlank { p.id }
    // the bridge refuses a default route whose provider is gone
    val isDefault = cfg.provider == p.id
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove $title?", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                if (isDefault) DshL.dsh.providers.itIsTheDefaultModelsProvider
                else DshL.dsh.providers.itsModelsAndItsSavedKey,
                fontSize = 13.5.sp
            )
        },
        confirmButton = {
            TextButton(enabled = !isDefault && !busy, onClick = {
                busy = true
                val list = (settings.config.value ?: cfg).custom_providers.filter { it.id != p.id }
                // saveCustomProviders turns the list into JSON: keep that off the main thread
                scope.launch(Dispatchers.Default) {
                    settings.saveCustomProviders(list) { err ->
                        busy = false
                        if (err == null) {
                            providersToast(DshL.dsh.providers.removedTitle(title))
                            onDismiss()
                        } else {
                            providersToast(err, ok = false)
                        }
                    }
                }
            }) { Text(DshL.common.remove, color = QuotaRed) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(DshL.common.cancel) } }
    )
}

@Composable
private fun ProvTestResult(r: DshProviderTestResult) {
    val color = if (r.ok) QuotaGreen else QuotaRed
    val faint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    Surface(
        shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.1f), border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
            Icon(if (r.ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val ms = r.latency_ms
                if (r.ok) {
                    Text(DshL.dsh.providers.connectedInMsMs(ms), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    val model = r.model
                    val reply = r.reply.take(120).ifBlank { "…" }
                    Text(DshL.dsh.providers.modelAnsweredReply(model, reply), fontSize = 11.5.sp)
                } else {
                    Text(DshL.dsh.providers.connectionFailed, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    if (r.status > 0) {
                        val status = r.status
                        Text(DshL.dsh.providers.httpStatusAfterMsMs(status, ms), fontSize = 11.5.sp)
                    }
                    if (r.error.isNotBlank()) Text(r.error, fontSize = 11.5.sp)
                    if (r.hint.isNotBlank()) Text(r.hint, fontSize = 11.5.sp, color = faint)
                }
                if (r.url.isNotBlank()) Text(r.url, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = faint)
            }
        }
    }
}

/** Adds or edits one custom provider; saving replaces the bridge's whole custom provider list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProvEditor(initial: DshCustomProvider, cfg: DshConfig, ctl: DshSettingsController, onDismiss: () -> Unit) {
    val settings = ctl.settings
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial.name) }
    var baseUrl by remember { mutableStateOf(initial.base_url) }
    var api by remember { mutableStateOf(initial.api) }
    var key by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf<DshProviderTestResult?>(null) }
    val isNew = initial.id.isBlank()
    val id = initial.id.ifBlank { DshSettings.customIdFor(name, cfg.custom_providers.map { it.id }.toSet()) }
    val draft = DshCustomProvider(
        id = id, name = name.trim(), base_url = baseUrl.trim(), api = api,
        models = initial.models, default_context = initial.default_context, default_max_tokens = initial.default_max_tokens,
        default_images = initial.default_images, cache_retention = initial.cache_retention,
        timeout_sec = initial.timeout_sec, idle_timeout_sec = initial.idle_timeout_sec,
        headers = initial.headers, compat = initial.compat
    )
    val canSave = name.isNotBlank() && baseUrl.trim().startsWith("http") && !saving

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) DshL.dsh.providers.addAProvider else name, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(DshL.common.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    baseUrl, { baseUrl = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("https://api.example.com/v1") }
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DshCustomProvider.APIS.forEach { a ->
                        FilterChip(selected = api.ifBlank { DshCustomProvider.API_CHAT } == a, onClick = { api = a }, label = { Text(apiLabel(a), fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(
                    key, { key = it }, label = { Text(DshL.common.apiKey) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = {
                        Text(
                            if (cfg.hasKey(initial.id)) "A key is saved. Leave blank to keep it."
                            else "Saved under ${DshSettings.customKeyEnv(id)}."
                        )
                    }
                )
                if (initial.models.isNotEmpty()) {
                    Text("${initial.models.size} model(s) saved: ${initial.models.joinToString { it.id }}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
                test?.let { ProvTestResult(it) }
            }
        },
        confirmButton = {
            Row {
                TextButton(enabled = canSave, onClick = {
                    testing = true
                    scope.launch {
                        settings.client.testProvider(draft, key)
                            .onSuccess { test = it }
                            .onFailure { providersToast(it.message ?: "test failed", ok = false) }
                        testing = false
                    }
                }) { Text(if (testing) "Testing…" else "Test", color = DshAccent) }
                TextButton(enabled = canSave, onClick = {
                    saving = true
                    val list = (settings.config.value ?: cfg).custom_providers.filter { it.id != initial.id } + draft
                    settings.saveCustomProviders(list, if (key.isBlank()) emptyMap() else mapOf(id to key)) { err ->
                        saving = false
                        if (err == null) {
                            providersToast("${draft.name.ifBlank { id }} saved")
                            onDismiss()
                        } else {
                            providersToast(err, ok = false)
                        }
                    }
                }) { Text(if (saving) DshL.common.saving else DshL.common.save, color = DshAccent) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(DshL.common.cancel) } }
    )
}
