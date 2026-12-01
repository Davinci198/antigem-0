package com.example.gemini.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.gemini.R
import com.example.gemini.ui.browser.PluginRepo
import com.example.gemini.ui.browser.PluginRepositories
import com.example.gemini.ui.browser.PluginVersions
import com.example.gemini.ui.browser.RepoPlugin
import kotlinx.coroutines.launch

/**
 * Settings → Custom AntiGem Plugins → Repositories: GitHub repositories of plugin folders, their plugins with
 * install/update status, and the guide for hosting one. [runOperation]'s result is shown as a notice.
 */
@Composable
fun PluginRepositoriesTab(busy: Boolean, runOperation: (suspend () -> String?) -> Unit, folderTaken: (String) -> Boolean, freeFolder: (String) -> String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var addError by remember { mutableStateOf<String?>(null) }
    var guide by remember { mutableStateOf<String?>(null) }
    // A new install whose default folder name is taken waits here for another name
    var pending by remember { mutableStateOf<Pair<PluginRepo, RepoPlugin>?>(null) }
    var folder by remember { mutableStateOf("") }

    fun install(repo: PluginRepo, plugin: RepoPlugin, name: String) = runOperation {
        val installed = PluginRepositories.install(repo, plugin, name, updateId = null)
        context.getString(R.string.prepos_installed_success, installed.folderName, PluginVersions.label(installed.version), repo.label)
    }
    fun installOrUpdate(repo: PluginRepo, plugin: RepoPlugin) {
        val installed = PluginRepositories.installedFor(repo, plugin)
        if (installed != null) runOperation {
            val updated = PluginRepositories.install(repo, plugin, installed.folderName, installed.id)
            context.getString(R.string.prepos_updated_success, updated.folderName, PluginVersions.label(installed.version), PluginVersions.label(updated.version))
        } else {
            val name = plugin.path.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "-").trimStart('.', '-', '_').take(64).ifBlank { "plugin" }
            if (folderTaken(name)) { pending = repo to plugin; folder = freeFolder(name) } else install(repo, plugin, name)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.prepos_host_repo_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.prepos_host_repo_desc, PluginRepositories.INDEX), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { guide = runCatching { readBundledGuide(context) }.getOrElse { context.getString(R.string.prepos_guide_not_found, it.message) } }) { Icon(Icons.Outlined.Visibility, stringResource(R.string.prepos_view_guide_cd)) }
                IconButton(onClick = { scope.launch { saveToDownloads(context, "antigem-plugin-repository.md", readBundledGuide(context)) } }) { Icon(Icons.Outlined.Download, stringResource(R.string.prepos_download_guide_cd)) }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.prepos_sdk_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.prepos_sdk_desc), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { scope.launch { saveToDownloads(context, "antigem-plugin-sdk.zip", bundledSdkZip(context), "application/zip") } }) { Icon(Icons.Outlined.FolderZip, stringResource(R.string.prepos_download_sdk_zip_cd)) }
            }
        }
        OutlinedTextField(value = input, onValueChange = { input = it; addError = null }, label = { Text(stringResource(R.string.prepos_github_repository)) },
            placeholder = { Text(stringResource(R.string.prepos_repo_placeholder)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            isError = addError != null, supportingText = { Text(addError ?: stringResource(R.string.prepos_trust_note)) })
        Button(enabled = input.isNotBlank(), onClick = {
            runCatching { PluginRepositories.parse(input).also { PluginRepositories.add(it) } }
                .onSuccess { repo -> input = ""; scope.launch { PluginRepositories.refresh(repo) } }
                .onFailure { addError = it.message }
        }) { Text(stringResource(R.string.prepos_add_repository)) }

        if (PluginRepositories.repos.isEmpty()) Text(stringResource(R.string.prepos_no_repositories), style = MaterialTheme.typography.bodySmall)
        PluginRepositories.repos.forEach { repo ->
            val listing = PluginRepositories.listings[repo.label]
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(listing?.title ?: repo.label, style = MaterialTheme.typography.titleMedium)
                            if (listing?.title != null && listing.title != repo.label) Text(repo.label, style = MaterialTheme.typography.bodySmall)
                        }
                        if (repo.label in PluginRepositories.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else IconButton(onClick = { scope.launch { PluginRepositories.refresh(repo) } }) { Icon(Icons.Outlined.Refresh, stringResource(R.string.prepos_check_updates_cd)) }
                        IconButton(onClick = { PluginRepositories.remove(repo) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.prepos_remove_repository_cd)) }
                    }
                    PluginRepositories.errors[repo.label]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (listing != null && listing.plugins.isEmpty()) Text(stringResource(R.string.prepos_no_plugins_in_repo), style = MaterialTheme.typography.bodySmall)
                    listing?.plugins?.forEach { plugin -> RepoPluginRow(repo, plugin, busy) { installOrUpdate(repo, plugin) } }
                }
            }
        }
    }

    guide?.let { MarkdownViewerDialog(stringResource(R.string.prepos_repo_guide_title), it, "antigem-plugin-repository.md") { guide = null } }
    pending?.let { (repo, plugin) ->
        val taken = folderTaken(folder)
        AlertDialog(
            onDismissRequest = { pending = null }, title = { Text(stringResource(R.string.prepos_install_plugin_title, plugin.name)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.prepos_folder_taken_message, plugin.path.substringAfterLast('/')))
                OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text(stringResource(R.string.prepos_folder_name)) }, singleLine = true,
                    isError = taken, supportingText = if (taken) {{ Text(stringResource(R.string.prepos_folder_name_taken)) }} else null)
            } },
            confirmButton = { TextButton(enabled = folder.isNotBlank() && !taken, onClick = { val name = folder.trim(); pending = null; install(repo, plugin, name) }) { Text(stringResource(R.string.prepos_install)) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.prepos_cancel)) } }
        )
    }
}

@Composable
private fun RepoPluginRow(repo: PluginRepo, plugin: RepoPlugin, busy: Boolean, onInstall: () -> Unit) {
    val installed = PluginRepositories.installedFor(repo, plugin)
    val comparison = installed?.let { PluginVersions.compare(plugin.version, it.version) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PluginIcon(plugin.iconUrl, 36.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.prepos_plugin_name_version, plugin.name, PluginVersions.label(plugin.version)), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (plugin.description.isNotBlank()) Text(plugin.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (installed != null) Text(when {
                comparison == null -> stringResource(R.string.prepos_installed_as, PluginVersions.label(installed.version), installed.folderName)
                comparison > 0 -> stringResource(R.string.prepos_update_available, PluginVersions.label(installed.version), PluginVersions.label(plugin.version))
                comparison == 0 -> stringResource(R.string.prepos_installed_up_to_date)
                else -> stringResource(R.string.prepos_installed_newer, PluginVersions.label(installed.version))
            }, style = MaterialTheme.typography.labelSmall, color = if (comparison != null && comparison > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(6.dp))
        when {
            installed == null -> Button(enabled = !busy, onClick = onInstall, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(stringResource(R.string.prepos_install)) }
            comparison != null && comparison > 0 -> Button(enabled = !busy, onClick = onInstall, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(stringResource(R.string.prepos_update)) }
            else -> TextButton(enabled = !busy, onClick = onInstall) { Text(stringResource(R.string.prepos_reinstall)) }
        }
    }
}

/** Real progress of a repository install or update; the bar only moves without a percentage while the size is unknown. */
@Composable
internal fun PluginInstallProgress(progress: com.example.gemini.ui.browser.RepoInstallProgress, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes)
    val fraction = progress.fraction
    val files = if (progress.filesTotal > 0) stringResource(R.string.prepos_files_progress, progress.filesDone, progress.filesTotal) else null
    val label = when (progress.phase) {
        "listing" -> stringResource(R.string.prepos_phase_listing)
        "downloading" -> listOfNotNull(
            stringResource(R.string.prepos_downloading), files,
            if (progress.bytesTotal > 0) "${size(progress.bytesDone)} / ${size(progress.bytesTotal)}" else size(progress.bytesDone)
        ).joinToString(" · ")
        "extracting" -> listOfNotNull(stringResource(R.string.prepos_phase_extracting), files).joinToString(" · ")
        "installing" -> stringResource(R.string.prepos_phase_installing)
        else -> stringResource(R.string.prepos_phase_starting)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (fraction != null) Text(stringResource(R.string.prepos_percent, (fraction * 100).toInt()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}
