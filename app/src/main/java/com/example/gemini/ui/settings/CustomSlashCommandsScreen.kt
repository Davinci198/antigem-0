package com.example.gemini.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.gemini.data.remote.CustomSlashCommand
import com.example.gemini.data.remote.CustomSlashCommands
import com.example.gemini.ui.browser.BrowserExtensionManager
import com.example.gemini.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomSlashCommandsScreen(onOpenOrchestrator: (() -> Unit)? = null) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { CustomSlashCommands.init(context) }
    var editing by remember { mutableStateOf<CustomSlashCommand?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CustomSlashCommand?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onOpenOrchestrator != null) {
            Surface(
                onClick = onOpenOrchestrator,
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Orchestrator", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tablou, comenzi, roster și modele, agenți și ghidul de utilizare",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        Text(stringResource(R.string.misc_slash_intro), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.misc_slash_args_hint), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { creating = true }) { Text(stringResource(R.string.misc_slash_add)) }
            OutlinedButton(onClick = { CustomSlashCommands.restoreDefaults() }) { Text(stringResource(R.string.misc_slash_restore)) }
        }
        if (CustomSlashCommands.commands.isEmpty()) Text(stringResource(R.string.misc_slash_empty), style = MaterialTheme.typography.bodySmall)
        CustomSlashCommands.commands.forEach { command ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("/${command.name}", style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                        if (CustomSlashCommands.isDefault(command.name)) Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(stringResource(R.string.misc_slash_builtin), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                    if (command.description.isNotBlank()) Text(command.description, style = MaterialTheme.typography.bodySmall)
                    if (command.pluginId.isNotBlank()) Text(
                        if (command.skill.isNotBlank()) stringResource(R.string.misc_slash_plugin_skill_info, command.pluginId, command.skill)
                        else stringResource(R.string.misc_slash_plugin_info, command.pluginId),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (command.expansion.isNotBlank()) Text(command.expansion, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { editing = command }) { Text(stringResource(R.string.misc_slash_edit)) }
                        TextButton(onClick = { deleting = command }) { Text(stringResource(R.string.misc_slash_delete), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }

    if (creating || editing != null) CustomSlashCommandDialog(
        initial = editing,
        onDismiss = { creating = false; editing = null }
    )
    deleting?.let { command -> AlertDialog(
        onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.misc_slash_delete_title, command.name)) },
        confirmButton = { TextButton(onClick = { CustomSlashCommands.delete(command.name); deleting = null }) { Text(stringResource(R.string.misc_slash_delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.misc_slash_cancel)) } }
    ) }
}

@Composable
private fun CustomSlashCommandDialog(initial: CustomSlashCommand?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var expansion by remember { mutableStateOf(initial?.expansion.orEmpty()) }
    var pluginId by remember { mutableStateOf(initial?.pluginId.orEmpty()) }
    var skill by remember { mutableStateOf(initial?.skill.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val plugins = BrowserExtensionManager.instance.extensions.filter { it.isEnabled || it.id == pluginId }
    val plugin = plugins.firstOrNull { it.id == pluginId }
    val skills = plugin?.skills.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) stringResource(R.string.misc_slash_new_title) else stringResource(R.string.misc_slash_edit_title, initial.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.removePrefix("/").trim() }, label = { Text(stringResource(R.string.misc_slash_name)) }, prefix = { Text("/") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text(stringResource(R.string.misc_slash_description)) }, singleLine = true)
                OutlinedTextField(value = expansion, onValueChange = { expansion = it }, label = { Text(stringResource(R.string.misc_slash_expands)) },
                    placeholder = { Text(stringResource(R.string.misc_slash_example)) }, minLines = 4, maxLines = 10)
                Choice(stringResource(R.string.misc_slash_plugin),
                    plugin?.let { context.getString(R.string.misc_slash_option, it.folderName, it.name) } ?: context.getString(R.string.misc_slash_none),
                    listOf("" to context.getString(R.string.misc_slash_none)) + plugins.map { it.id to context.getString(R.string.misc_slash_option, it.folderName, it.name) }) { pluginId = it; skill = "" }
                if (plugin != null && skills.isNotEmpty()) Choice(stringResource(R.string.misc_slash_skill), skill.ifBlank { context.getString(R.string.misc_slash_none_skill) },
                    listOf("" to context.getString(R.string.misc_slash_none_skill)) + skills.map { it.name to it.name }) { skill = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = {
            runCatching { CustomSlashCommands.save(CustomSlashCommand(name, description.trim(), expansion.trim(), pluginId, skill), initial?.name) }
                .onSuccess { onDismiss() }.onFailure { error = it.message }
        }) { Text(stringResource(R.string.misc_slash_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.misc_slash_cancel)) } }
    )
}

@Composable
private fun Choice(label: String, current: String, options: List<Pair<String, String>>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(current, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (value, text) -> DropdownMenuItem(text = { Text(text) }, onClick = { onPick(value); open = false }) }
            }
        }
    }
}
