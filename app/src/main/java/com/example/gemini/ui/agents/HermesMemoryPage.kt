package com.example.gemini.ui.agents

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.agent.hermes.HermesAdminClient
import com.example.gemini.data.agent.hermes.HermesMemory
import com.example.gemini.ui.components.accent
import com.example.gemini.domain.model.AgentKind
import kotlinx.coroutines.launch

/**
 * Hermes → Memory. Edits the files under ~/.hermes/memories (MEMORY.md, USER.md, …) — Hermes' own
 * memory, not the CLAUDE.md and auto-memory notes the Claude page edits.
 */
@Composable
fun HermesMemoryPage(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val accent = AgentKind.HERMES.accent()
    var listing by remember { mutableStateOf<HermesMemory?>(null) }
    var selected by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var original by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var newFile by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    suspend fun open(file: String?) {
        busy = true
        HermesAdminClient.memory(file)
            .onSuccess {
                listing = it
                selected = it.file
                text = it.content
                original = it.content
                saved = false
                error = null
            }
            .onFailure { error = it.message }
        busy = false
    }
    LaunchedEffect(Unit) { open(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.l1_back))
            }
            Spacer(Modifier.weight(1f))
            IconButton(enabled = !busy, onClick = { scope.launch { open(selected.ifBlank { null }) } }) {
                Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.providers_refresh))
            }
            IconButton(enabled = !busy, onClick = { newName = ""; newFile = true }) {
                Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.hermes_memory_new))
            }
        }
        Text(
            listing?.dir ?: stringResource(R.string.hermes_memory_hint),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(10.dp))
        error?.let {
            Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
        }
        val files = listing?.files.orEmpty()
        if (files.isEmpty() && !busy) {
            Text(
                stringResource(R.string.hermes_memory_empty),
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(10.dp))
        } else {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                files.forEach { f ->
                    FilterChip(
                        selected = f.name == selected,
                        onClick = { scope.launch { open(f.name) } },
                        enabled = !busy,
                        label = { Text(f.name, fontSize = 11.5.sp) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (busy && listing == null) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = accent)
            }
        }
        if (selected.isNotBlank()) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; saved = false },
                placeholder = { Text(stringResource(R.string.hermes_memory_placeholder)) },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (saved) {
                    Text(
                        stringResource(R.string.l1_saved),
                        fontSize = 12.sp,
                        color = accent,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Button(
                    enabled = !busy && text != original,
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                    onClick = {
                        scope.launch {
                            busy = true
                            HermesAdminClient.saveMemory(selected, text)
                                .onSuccess {
                                    original = text
                                    saved = true
                                    error = null
                                    HermesAdminClient.memory(selected).onSuccess { listing = it }
                                }
                                .onFailure { error = it.message }
                            busy = false
                        }
                    },
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    else Text(stringResource(R.string.l1_save))
                }
            }
        }
    }

    if (newFile) {
        AlertDialog(
            onDismissRequest = { newFile = false },
            title = { Text(stringResource(R.string.hermes_memory_new_title)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.hermes_memory_file_name)) },
                    placeholder = { Text("NOTES.md") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName.trim()
                        newFile = false
                        scope.launch {
                            busy = true
                            HermesAdminClient.saveMemory(name, "")
                                .onSuccess {
                                    error = null
                                    open(name)
                                }
                                .onFailure { error = it.message }
                            busy = false
                        }
                    },
                ) { Text(stringResource(R.string.l1_save)) }
            },
            dismissButton = {
                TextButton(onClick = { newFile = false }) { Text(stringResource(R.string.l1_cancel)) }
            },
        )
    }
}
