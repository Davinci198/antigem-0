package com.example.gemini.ui.agents

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.agent.hermes.HermesInstalledPlugin
import com.example.gemini.data.agent.hermes.HermesInstalledSkill
import com.example.gemini.data.agent.hermes.HermesPlugin
import com.example.gemini.data.agent.hermes.HermesPluginCatalog
import com.example.gemini.data.agent.hermes.HermesPluginsClient
import com.example.gemini.data.agent.hermes.HermesSkillResult
import com.example.gemini.data.daemon.IdeApiClient
import com.example.gemini.data.daemon.TermuxDaemonManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings → Hermes → Plugins: the plugin and skill marketplaces, read from the Hermes CLI's own
 * catalogs through the bridge (the same data the web marketplace lists, with no scraping).
 *
 * Both tabs follow the same shape: search, pick one, act on it. Installing a plugin can take a
 * couple of minutes while the bridge clones it, so every card carries its own spinner and the rest
 * of the screen stays usable.
 */
@Composable
fun HermesPluginsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.hermesp_back))
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.hermesp_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.hermesp_subtitle),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        }
        TabRow(
            selectedTabIndex = tab,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary,
            divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)) },
        ) {
            Tab(
                selected = tab == 0,
                onClick = { tab = 0 },
                text = { Text(stringResource(R.string.hermesp_tab_plugins), fontSize = 13.sp, fontWeight = if (tab == 0) FontWeight.Bold else FontWeight.Normal) },
            )
            Tab(
                selected = tab == 1,
                onClick = { tab = 1 },
                text = { Text(stringResource(R.string.hermesp_tab_skills), fontSize = 13.sp, fontWeight = if (tab == 1) FontWeight.Bold else FontWeight.Normal) },
            )
        }
        if (tab == 0) {
            PluginsTab(Modifier.weight(1f))
        } else {
            SkillsTab(Modifier.weight(1f))
        }
    }
}

// ── plugins ──────────────────────────────────────────────────────────────────

@Composable
private fun PluginsTab(modifier: Modifier = Modifier) {
    var installedView by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var catalog by remember { mutableStateOf(HermesPluginCatalog()) }
    var loadingCatalog by remember { mutableStateOf(true) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var installed by remember { mutableStateOf<List<HermesInstalledPlugin>>(emptyList()) }
    var updates by remember { mutableStateOf<Set<String>>(emptySet()) }
    // The name of the plugin whose action is running: its card shows a spinner, nothing else blocks.
    var busy by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun run(name: String, block: suspend () -> Result<String>) {
        busy = name
        scope.launch {
            block()
                .onSuccess { output ->
                    // The CLI's own last line is the best confirmation ("✓ Plugin installed", "already …").
                    toast(context, output.ifBlank { context.getString(R.string.hermesp_done, name) })
                    reload++
                }
                .onFailure { toast(context, it.message ?: context.getString(R.string.hermesp_could_not_finish, name)) }
            busy = null
        }
    }

    // The catalog lives in the bridge's cache, so a keystroke costs one filtered copy, not a CLI call.
    LaunchedEffect(query, category, reload) {
        loadingCatalog = true
        catalogError = null
        if (query.isNotBlank()) delay(300)
        HermesPluginsClient.searchPlugins(query, category)
            .onSuccess { catalog = it }
            .onFailure { catalogError = it.message ?: context.getString(R.string.hermesp_ide_bridge_no_answer) }
        loadingCatalog = false
    }
    LaunchedEffect(reload) {
        HermesPluginsClient.installedPlugins().onSuccess { installed = it }
        HermesPluginsClient.pluginUpdates().onSuccess { updates = it }
    }

    val installedByName = remember(installed) { installed.associateBy { it.name } }

    Column(modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = !installedView,
                onClick = { installedView = false },
                label = { Text(stringResource(R.string.hermesp_catalog), fontSize = 12.sp) },
            )
            FilterChip(
                selected = installedView,
                onClick = { installedView = true },
                label = { Text(stringResource(R.string.hermesp_installed_count, installed.size), fontSize = 12.sp) },
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { reload++ }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.hermesp_refresh), modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(10.dp))

        if (installedView) {
            InstalledPluginsView(
                pluginCount = installed.size,
                installed = installed,
                updates = updates,
                busy = busy,
                onToggle = { plugin, enabled -> run(plugin.target) { HermesPluginsClient.setPluginEnabled(plugin, enabled) } },
                onRemove = { plugin -> run(plugin.target) { HermesPluginsClient.removePlugin(plugin) } },
                onUpdate = { plugin -> run(plugin.target) { HermesPluginsClient.updatePlugin(plugin) } },
            )
        } else {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.hermesp_search_plugin_catalog), fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.hermesp_clear), modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            if (catalog.categories.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = category.isEmpty(),
                            onClick = { category = "" },
                            label = { Text(stringResource(R.string.hermesp_all), fontSize = 12.sp) },
                        )
                    }
                    items(catalog.categories, key = { it.name }) { chip ->
                        FilterChip(
                            selected = category == chip.name,
                            onClick = { category = if (category == chip.name) "" else chip.name },
                            label = { Text(stringResource(R.string.hermesp_category_count, chip.name, chip.count), fontSize = 12.sp) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                loadingCatalog && catalog.entries.isEmpty() ->
                    CenteredLoader(stringResource(R.string.hermesp_loading_catalog))
                catalogError != null ->
                    CenteredMessage(catalogError!!, isError = true)
                catalog.entries.isEmpty() ->
                    CenteredMessage(stringResource(R.string.hermesp_no_plugin_matches, query))
                else -> LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            text = if (catalog.truncated) {
                                stringResource(R.string.hermesp_showing_matches, catalog.entries.size, catalog.matched)
                            } else {
                                stringResource(R.string.hermesp_plugins_count, catalog.matched)
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                    }
                    // The name alone is not unique: bundled plugins ship an image backend and a
                    // video backend under the same name (deepinfra, fal, openrouter, xai), and a
                    // registry page may repeat one too. Keying by name crashed the screen with
                    // "Key ... was already used" the moment two of them landed in one column.
                    items(catalog.entries.size, key = { "catalog:$it:${catalog.entries[it].name}" }) { index ->
                        val plugin = catalog.entries[index]
                        val installedRow = installedByName[plugin.name]
                        CatalogPluginCard(
                            plugin = plugin,
                            installedState = installedRow,
                            busy = busy == (installedRow?.target ?: plugin.name),
                            onInstall = { run(plugin.name) { HermesPluginsClient.installPlugin(plugin.name) } },
                            // The installed row carries the CLI key: enable/disable must target it, not the
                            // shared display name (two bundled backends can be both "deepinfra").
                            onEnable = { installedRow?.let { run(it.target) { HermesPluginsClient.setPluginEnabled(it, true) } } },
                            onDisable = { installedRow?.let { run(it.target) { HermesPluginsClient.setPluginEnabled(it, false) } } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogPluginCard(
    plugin: HermesPlugin,
    installedState: HermesInstalledPlugin?,
    busy: Boolean,
    onInstall: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
) {
    MarketplaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = plugin.title.ifBlank { plugin.name },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(plugin.name, plugin.maintainer, plugin.version)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (plugin.category.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                AssistChip(onClick = {}, label = { Text(plugin.category, fontSize = 11.sp) })
            }
        }
        if (plugin.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = plugin.description,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                busy -> {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.hermesp_working), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
                installedState == null -> ActionText(stringResource(R.string.hermesp_install), primary = true, onClick = onInstall)
                // Portable Agent Plugins packages land disabled: the useful next step is Enable, not Install.
                !installedState.enabled -> {
                    Text(stringResource(R.string.hermesp_installed), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    ActionText(stringResource(R.string.hermesp_enable), primary = true, onClick = onEnable)
                }
                else -> {
                    Text(stringResource(R.string.hermesp_enabled), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    ActionText(stringResource(R.string.hermesp_disable), primary = false, onClick = onDisable)
                }
            }
        }
    }
}

@Composable
private fun InstalledPluginsView(
    pluginCount: Int,
    installed: List<HermesInstalledPlugin>,
    updates: Set<String>,
    busy: String?,
    onToggle: (HermesInstalledPlugin, Boolean) -> Unit,
    onRemove: (HermesInstalledPlugin) -> Unit,
    onUpdate: (HermesInstalledPlugin) -> Unit,
) {
    if (installed.isEmpty()) {
        CenteredMessage(stringResource(R.string.hermesp_no_plugin_installed))
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                stringResource(R.string.hermesp_installed_plugins_count, pluginCount),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
        // Two installed plugins can share a name (image vs video backend), so the row position is
        // part of the key; keying by name alone crashed the list. The target (the CLI key when the
        // bridge provides one) is what the actions act on, so busy tracks it too.
        items(installed.size, key = { "installed:$it:${installed[it].target}" }) { index ->
            val plugin = installed[index]
            InstalledPluginCard(
                plugin = plugin,
                hasUpdate = !plugin.bundled && plugin.name in updates,
                busy = busy == plugin.target,
                onToggle = { onToggle(plugin, it) },
                onRemove = { onRemove(plugin) },
                onUpdate = { onUpdate(plugin) },
            )
        }
    }
}

@Composable
private fun InstalledPluginCard(
    plugin: HermesInstalledPlugin,
    hasUpdate: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onUpdate: () -> Unit,
) {
    var confirmRemove by remember { mutableStateOf(false) }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.hermesp_remove_plugin_title, plugin.name)) },
            text = {
                Text(stringResource(R.string.hermesp_remove_plugin_text))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemove = false
                        onRemove()
                    },
                ) { Text(stringResource(R.string.hermesp_remove), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.hermesp_cancel)) } },
        )
    }

    MarketplaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    plugin.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        plugin.version.takeIf { it.isNotBlank() }?.let { "v$it" },
                        if (plugin.bundled) stringResource(R.string.hermesp_bundled) else stringResource(R.string.hermesp_installed_state),
                        if (plugin.enabled) stringResource(R.string.hermesp_enabled_state) else stringResource(R.string.hermesp_disabled),
                    ).joinToString(" · "),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Switch(checked = plugin.enabled, onCheckedChange = onToggle)
            }
        }
        if (plugin.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                plugin.description,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        // Bundled plugins live in the read-only tree: the CLI can only enable/disable them, so the
        // row shows just the switch.
        if (!plugin.bundled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hasUpdate) ActionText(stringResource(R.string.hermesp_update), primary = true, enabled = !busy, onClick = onUpdate)
                ActionText(stringResource(R.string.hermesp_remove), primary = false, enabled = !busy, onClick = { confirmRemove = true })
            }
        }
    }
}

// ── skills ───────────────────────────────────────────────────────────────────

private val SKILL_SOURCES = listOf(
    "" to R.string.hermesp_all,
    "official" to R.string.hermesp_official,
    "skills-sh" to R.string.hermesp_source_skills_sh,
    "github" to R.string.hermesp_source_github,
    "clawhub" to R.string.hermesp_source_clawhub,
)

@Composable
private fun SkillsTab(modifier: Modifier = Modifier) {
    var installedView by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<HermesSkillResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var installed by remember { mutableStateOf<List<HermesInstalledSkill>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun run(target: String, block: suspend () -> Result<String>) {
        busy = target
        scope.launch {
            block()
                .onSuccess { output ->
                    toast(context, output.ifBlank { context.getString(R.string.hermesp_done, target) })
                    reload++
                }
                .onFailure { toast(context, it.message ?: context.getString(R.string.hermesp_could_not_finish, target)) }
            busy = null
        }
    }

    LaunchedEffect(query, source) {
        if (query.isBlank()) {
            results = emptyList()
            searchError = null
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(350)
        HermesPluginsClient.searchSkills(query, source)
            .onSuccess {
                results = it
                searchError = null
            }
            .onFailure { searchError = it.message ?: context.getString(R.string.hermesp_ide_bridge_no_answer) }
        searching = false
    }
    LaunchedEffect(reload) {
        HermesPluginsClient.installedSkills().onSuccess { installed = it }
    }

    val installedNames = remember(installed) { installed.map { it.name }.toSet() }

    Column(modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = !installedView,
                onClick = { installedView = false },
                label = { Text(stringResource(R.string.hermesp_search), fontSize = 12.sp) },
            )
            FilterChip(
                selected = installedView,
                onClick = { installedView = true },
                label = { Text(stringResource(R.string.hermesp_installed_count, installed.size), fontSize = 12.sp) },
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { reload++ }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.hermesp_refresh), modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(10.dp))

        if (installedView) {
            if (installed.isEmpty()) {
                CenteredMessage(stringResource(R.string.hermesp_no_skill_installed))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(installed, key = { it.path }) { skill ->
                        InstalledSkillCard(
                            skill = skill,
                            busy = busy == skill.name,
                            onInspect = {
                                scope.launch {
                                    val res = IdeApiClient.readFileDetailed(skill.path)
                                    if (res == null) {
                                        toast(context, context.getString(R.string.hermesp_cannot_open_skill, skill.name))
                                    } else {
                                        TermuxDaemonManager.openOrSelectTab(skill.path, "${skill.name}/SKILL.md", res.content)
                                    }
                                }
                            },
                            onUninstall = { run(skill.name) { HermesPluginsClient.uninstallSkill(skill.name) } },
                        )
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.hermesp_search_skills), fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.hermesp_clear), modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SKILL_SOURCES) { (value, labelRes) ->
                    FilterChip(
                        selected = source == value,
                        onClick = { source = value },
                        label = { Text(stringResource(labelRes), fontSize = 12.sp) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            when {
                query.isBlank() -> CenteredMessage(
                    stringResource(R.string.hermesp_search_hint)
                )
                searching && results.isEmpty() -> CenteredLoader(stringResource(R.string.hermesp_searching))
                searchError != null -> CenteredMessage(searchError!!, isError = true)
                results.isEmpty() -> CenteredMessage(stringResource(R.string.hermesp_no_skill_matches, query))
                else -> LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(results.size, key = { "result:$it:${results[it].identifier.ifBlank { results[it].name }}" }) { index ->
                        val skill = results[index]
                        val alreadyInstalled = skill.name in installedNames
                        MarketplaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(skill.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = listOf(skill.identifier.ifBlank { skill.name }, skill.source)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (skill.trustLevel.isNotBlank()) {
                                    Spacer(Modifier.width(8.dp))
                                    AssistChip(onClick = {}, label = { Text(skill.trustLevel, fontSize = 11.sp) })
                                }
                            }
                            if (skill.description.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    skill.description,
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (busy == skill.name) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text(stringResource(R.string.hermesp_installing), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                } else if (alreadyInstalled) {
                                    Text(stringResource(R.string.hermesp_installed), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                } else {
                                    ActionText(
                                        stringResource(R.string.hermesp_install),
                                        primary = true,
                                        onClick = { run(skill.name) { HermesPluginsClient.installSkill(skill.identifier.ifBlank { skill.name }) } },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledSkillCard(
    skill: HermesInstalledSkill,
    busy: Boolean,
    onInspect: () -> Unit,
    onUninstall: () -> Unit,
) {
    var confirmUninstall by remember { mutableStateOf(false) }

    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text(stringResource(R.string.hermesp_uninstall_skill_title, skill.name)) },
            text = { Text(stringResource(R.string.hermesp_uninstall_skill_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUninstall = false
                        onUninstall()
                    },
                ) { Text(stringResource(R.string.hermesp_uninstall), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = false }) { Text(stringResource(R.string.hermesp_cancel)) } },
        )
    }

    MarketplaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(skill.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = skill.category.ifBlank { stringResource(R.string.hermesp_skill_label) },
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        if (skill.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                skill.description,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionText(stringResource(R.string.hermesp_inspect), primary = true, enabled = !busy, onClick = onInspect)
            ActionText(stringResource(R.string.hermesp_uninstall), primary = false, enabled = !busy, onClick = { confirmUninstall = true })
        }
    }
}

// ── shared bits ──────────────────────────────────────────────────────────────

@Composable
private fun MarketplaceCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) { content() }
    }
}

@Composable
private fun ActionText(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, enabled = enabled) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
        )
    }
}

@Composable
private fun CenteredLoader(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            Spacer(Modifier.height(10.dp))
            Text(text, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun CenteredMessage(text: String, isError: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            fontSize = 13.sp,
            color = if (isError) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            },
        )
    }
}

private fun toast(context: android.content.Context, message: String) {
    val text = message.lineSequence().map { it.trim() }.lastOrNull { it.isNotBlank() } ?: message
    Toast.makeText(context, text.take(300), Toast.LENGTH_SHORT).show()
}
