package com.example.gemini.ui.orch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.orch.OrchCli
import com.example.gemini.data.orch.OrchEnv
import com.example.gemini.data.orch.OrchExec
import com.example.gemini.data.orch.OrchResult
import com.example.gemini.data.orch.OrchRoster
import com.example.gemini.data.orch.OrchRosterRepository
import com.example.gemini.data.orch.RosterAgent
import kotlinx.coroutines.launch

@Composable
fun OrchRosterTab(env: OrchEnv?, onResult: (OrchUiResult) -> Unit, onEnvReload: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var roster by remember { mutableStateOf<OrchRoster?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<RosterAgent?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        val current = env ?: return@LaunchedEffect
        loading = true
        when (val read = OrchRosterRepository.read(context, current)) {
            is OrchResult.Ok -> { roster = read.value; error = null }
            is OrchResult.Refused -> { roster = null; error = read.message }
            is OrchResult.Unavailable -> { roster = null; error = read.reason }
        }
        loading = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (env == null) {
            Text("The orchestrator environment is not available yet.", fontSize = 12.5.sp)
        } else when {
            loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.height(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.height(8.dp))
                Text("Reading the roster…", fontSize = 12.sp)
            }
            error != null -> Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)) {
                Text(error.orEmpty(), fontSize = 11.5.sp, modifier = Modifier.padding(12.dp))
            }
            roster != null -> {
                val document = roster!!
                Text("ROSTER", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("${document.agents.size} agents · ${document.providers.size} providers", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("digest ${document.digest.take(16)}…", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (document.overrides.isNotEmpty()) {
                            Text(
                                "overrides: ${document.overrides.entries.joinToString { "${it.key}=${it.value}" }}",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = {
                                scope.launch {
                                    busy = true
                                    val result = OrchRosterRepository.verify(context, env)
                                    busy = false
                                    onResult(result.toRosterUi("Verify roster"))
                                }
                            }, enabled = !busy) { Text("Verify") }
                            if (env.termux) {
                                TextButton(onClick = {
                                    scope.launch {
                                        busy = true
                                        val result = OrchRosterRepository.publish(context, env)
                                        busy = false
                                        onResult(result.toRosterUi("Publish roster"))
                                        reload += 1
                                    }
                                }, enabled = !busy) { Text("Publish") }
                                TextButton(onClick = {
                                    scope.launch {
                                        busy = true
                                        val result = OrchCli.syncTools(context, env)
                                        busy = false
                                        onResult(result.toRosterUi("Sync tools"))
                                        onEnvReload()
                                    }
                                }, enabled = !busy) { Text("Sync tools") }
                            }
                            if (!env.termux) {
                                TextButton(onClick = {
                                    scope.launch {
                                        busy = true
                                        val result = OrchRosterRepository.apply(context, env)
                                        busy = false
                                        onResult(result.toRosterUi("Apply roster"))
                                        reload += 1
                                    }
                                }, enabled = !busy) { Text("Apply to container") }
                            }
                            TextButton(onClick = { reload += 1 }, enabled = !busy) { Text("Refresh") }
                            TextButton(onClick = {
                                scope.launch {
                                    busy = true
                                    val installed = OrchCli.installCli(context, env)
                                    busy = false
                                    onResult(installed.toRosterUi("Install CLI"))
                                }
                            }, enabled = !busy) { Text("Install CLI") }
                        }
                        Text(
                            "Install CLI copies orch, orch-roster and orch-runner into /usr/local/lib and puts wrappers in /usr/local/bin. Deleting the /sdcard copy does not break them.",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!env.repoReady && env.git.isNotBlank()) {
                            TextButton(onClick = {
                                scope.launch {
                                    busy = true
                                    val prepared = OrchCli.prepareRepo(context, env)
                                    busy = false
                                    onResult(prepared.toRosterUi("Prepare repository"))
                                    onEnvReload()
                                }
                            }, enabled = !busy) { Text("Prepare repository") }
                        }
                    }
                }
                Text(
                    if (env.termux) {
                        "Source of truth: this Termux config. A saved model is written here, then published to /sdcard."
                    } else {
                        "Source of truth: the Termux config. Here the model is written to the published roster as an override (models.local.json) and applied to ${env.config.ifBlank { "the container config" }}."
                    },
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("MODELS", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                document.agents.forEach { agent ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(agent.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    agent.model.ifBlank { "(no model)" },
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (agent.overridden) {
                                    Text("override from the app", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            TextButton(onClick = { editing = agent }, enabled = !busy) { Text("Change") }
                        }
                    }
                }
            }
        }
    }

    editing?.let { agent ->
        OrchModelDialog(
            agent = agent,
            suggestions = roster?.modelSuggestions.orEmpty(),
            onDismiss = { editing = null },
            onSave = { model ->
                val current = env
                if (current != null) {
                    editing = null
                    scope.launch {
                        busy = true
                        val result = OrchRosterRepository.setModel(context, current, agent.name, model)
                        busy = false
                        onResult(result.toRosterUi("Set ${agent.name}"))
                        reload += 1
                    }
                }
            }
        )
    }
    if (busy) {
        Box(Modifier.fillMaxWidth().padding(4.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun OrchModelDialog(
    agent: RosterAgent,
    suggestions: List<String>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var model by remember { mutableStateOf(agent.model) }
    var open by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Model for ${agent.name}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("provider/model", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Box {
                    TextButton(onClick = { open = true }) { Text("Suggestions") }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        suggestions.take(40).forEach { suggestion ->
                            DropdownMenuItem(
                                text = { Text(suggestion, fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                                onClick = { model = suggestion; open = false }
                            )
                        }
                    }
                }
                Text(
                    "A model id is provider/model. The list is built from the published roster; type a custom one if the provider is built in (opencode-go).",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(model.trim()) }, enabled = model.isNotBlank()) { Text("Save and apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun OrchResult<*>.toRosterUi(title: String): OrchUiResult = when (this) {
    is OrchResult.Ok<*> -> {
        val value = value
        if (value is OrchExec) OrchUiResult(value.exitCode == 0, title, value.output, value.exitCode)
        else OrchUiResult(true, title, value.toString())
    }
    is OrchResult.Refused -> OrchUiResult(false, title, message)
    is OrchResult.Unavailable -> OrchUiResult(false, title, reason)
}
