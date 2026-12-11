package com.example.gemini.ui.agents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.agent.hermes.HermesAdminClient
import com.example.gemini.data.agent.hermes.HermesProvider
import com.example.gemini.data.agent.hermes.HermesProviderModel
import com.example.gemini.ui.components.accent
import com.example.gemini.domain.model.AgentKind
import kotlinx.coroutines.launch

/**
 * Hermes → Custom providers. The store is Hermes' own (~/.hermes/antigem_providers.json), separate
 * from the Claude pages: a row added here never reaches ~/.claude, and one added there never
 * reaches Hermes.
 */
@Composable
fun HermesProvidersPage(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val accent = AgentKind.HERMES.accent()
    var rows by remember { mutableStateOf<List<HermesProvider>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<HermesProvider?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HermesProvider?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun reload() {
        HermesAdminClient.providers()
            .onSuccess { rows = it; error = null }
            .onFailure { error = it.message }
        loading = false
    }
    LaunchedEffect(Unit) { reload() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.l1_back))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { creating = true }, enabled = !loading) {
                Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.hermes_providers_add))
            }
        }
        Text(
            stringResource(R.string.hermes_providers_hint),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
        )
        Spacer(Modifier.height(12.dp))
        error?.let {
            Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
        }
        when {
            loading -> Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = accent)
            }
            rows.isEmpty() -> Text(
                stringResource(R.string.hermes_providers_empty),
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            else -> rows.forEach { p ->
                HermesProviderCard(
                    provider = p,
                    accent = accent,
                    onEdit = { editor = p },
                    onDelete = { deleting = p },
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (creating || editor != null) {
        HermesProviderEditor(
            initial = editor,
            accent = accent,
            busy = busy,
            onDismiss = { if (!busy) { creating = false; editor = null } },
            onSave = { provider, key ->
                scope.launch {
                    busy = true
                    HermesAdminClient.saveProvider(provider, key)
                        .onSuccess {
                            creating = false
                            editor = null
                            error = null
                            reload()
                        }
                        .onFailure { error = it.message }
                    busy = false
                }
            },
        )
    }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { if (!busy) deleting = null },
            title = { Text(stringResource(R.string.hermes_provider_delete_title)) },
            text = { Text(stringResource(R.string.hermes_provider_delete_body, p.name)) },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            HermesAdminClient.deleteProvider(p.id)
                                .onSuccess {
                                    deleting = null
                                    error = null
                                    reload()
                                }
                                .onFailure { error = it.message }
                            busy = false
                        }
                    },
                ) { Text(stringResource(R.string.hermes_provider_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { deleting = null }) {
                    Text(stringResource(R.string.l1_cancel))
                }
            },
        )
    }
}

@Composable
private fun HermesProviderCard(
    provider: HermesProvider,
    accent: Color,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(provider.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        provider.baseUrl,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.hermes_provider_edit), tint = accent)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.hermes_provider_delete), tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f))
                }
            }
            val parts = buildList {
                add(stringResource(R.string.hermes_providers_model_count, provider.models.size))
                if (provider.openaiStyle) add(stringResource(R.string.hermes_provider_openai_badge))
                if (provider.apiKeyHint.isNotBlank()) add(provider.apiKeyHint)
            }
            Text(
                parts.joinToString("  ·  "),
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun HermesProviderEditor(
    initial: HermesProvider?,
    accent: Color,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (HermesProvider, String) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl.orEmpty()) }
    var key by remember { mutableStateOf("") }
    var modelsUrl by remember { mutableStateOf(initial?.modelsUrl.orEmpty()) }
    var openaiStyle by remember { mutableStateOf(initial?.openaiStyle ?: false) }
    var defaultContext by remember { mutableStateOf(initial?.defaultContext?.takeIf { it > 0 }?.toString().orEmpty()) }
    var defaultOutput by remember { mutableStateOf(initial?.defaultMaxOutput?.takeIf { it > 0 }?.toString().orEmpty()) }
    var modelsText by remember { mutableStateOf(initial?.modelsText.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.hermes_provider_new_title else R.string.hermes_provider_edit_title
                )
            )
        },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.hermes_provider_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(R.string.hermes_provider_base_url)) },
                    placeholder = { Text("https://…/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text(stringResource(R.string.hermes_provider_api_key)) },
                    placeholder = { Text(initial?.apiKeyHint?.takeIf { it.isNotBlank() } ?: "") },
                    supportingText = {
                        Text(stringResource(R.string.hermes_provider_key_hint), fontSize = 10.5.sp)
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = modelsUrl,
                    onValueChange = { modelsUrl = it },
                    label = { Text(stringResource(R.string.hermes_provider_models_url)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.hermes_provider_openai_style), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.hermes_provider_openai_style_hint),
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                    }
                    Switch(checked = openaiStyle, onCheckedChange = { openaiStyle = it })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = defaultContext,
                        onValueChange = { defaultContext = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.hermes_provider_default_context)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = defaultOutput,
                        onValueChange = { defaultOutput = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.hermes_provider_default_output)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.hermes_provider_models), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.hermes_provider_models_hint),
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = modelsText,
                    onValueChange = { modelsText = it },
                    placeholder = { Text("deepseek-v4.1-flash | DeepSeek V4.1 Flash") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && name.isNotBlank() && baseUrl.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                onClick = {
                    val models = parseHermesModels(modelsText, initial?.models.orEmpty())
                    onSave(
                        HermesProvider(
                            id = initial?.id.orEmpty(),
                            name = name.trim(),
                            baseUrl = baseUrl.trim(),
                            apiKeyHint = initial?.apiKeyHint.orEmpty(),
                            modelsUrl = modelsUrl.trim(),
                            openaiStyle = openaiStyle,
                            defaultContext = defaultContext.toLongOrNull() ?: 0,
                            defaultMaxOutput = defaultOutput.toLongOrNull() ?: 0,
                            models = models,
                        ),
                        key,
                    )
                },
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                else Text(stringResource(R.string.l1_save))
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.l1_cancel)) }
        },
    )
}

/**
 * Parses the model text area: one model per line, "id" or "id | display name". A model that was
 * already on the provider keeps its context/output sizes, which the text area does not show.
 */
private fun parseHermesModels(text: String, previous: List<HermesProviderModel>): List<HermesProviderModel> {
    val known = previous.associateBy { it.id }
    return text.lines()
        .mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val id = trimmed.substringBefore('|').trim()
            if (id.isEmpty()) return@mapNotNull null
            val label = trimmed.substringAfter('|', "").trim()
            val old = known[id]
            HermesProviderModel(
                id = id,
                name = label.ifBlank { old?.name ?: id },
                contextLength = old?.contextLength ?: 0,
                maxOutputTokens = old?.maxOutputTokens ?: 0,
            )
        }
        .distinctBy { it.id }
}
