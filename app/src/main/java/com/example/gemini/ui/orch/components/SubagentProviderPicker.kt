package com.example.gemini.ui.orch.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.ui.orch.OrchSimpleColors
import com.example.gemini.ui.orch.SubagentConfig
import com.example.gemini.ui.orch.SubagentProvider

/** Four subagents, each with a cascading provider -> model pair. */
@Composable
fun SubagentProviderPicker(
    subagents: List<SubagentConfig>,
    modelsFor: (SubagentProvider) -> List<String>,
    configured: (SubagentProvider) -> Boolean,
    onEnabledChange: (String, Boolean) -> Unit,
    onProviderChange: (String, SubagentProvider) -> Unit,
    onModelChange: (String, String) -> Unit,
    onApplyToAll: (SubagentProvider) -> Unit
) {
    var applyToAll by remember { mutableStateOf(SubagentProvider.AUTO) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = OrchSimpleColors.Cyan.copy(alpha = 0.10f)
            )
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    "Fiecare subagent poate folosi alt provider și alt model.",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "„Auto” lasă orchestratorul să aleagă din ce e configurat în Setări.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "Notă: `orch new` primește un singur --model, luat de la primul subagent cu provider fix. Diferențele per subagent se aplică la fan-out, încă TODO.",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Text("Aplică același provider la toți subagenții", fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProviderDropdown(
                        provider = applyToAll,
                        configured = configured,
                        modifier = Modifier.weight(1f),
                        onSelect = { applyToAll = it }
                    )
                    OutlinedButton(
                        onClick = { onApplyToAll(applyToAll) },
                        enabled = configured(applyToAll)
                    ) {
                        Text("Aplică", fontSize = 12.sp)
                    }
                }
            }
        }

        subagents.forEach { subagent ->
            SubagentRow(
                subagent = subagent,
                modelsFor = modelsFor,
                configured = configured,
                onEnabledChange = onEnabledChange,
                onProviderChange = onProviderChange,
                onModelChange = onModelChange
            )
        }
    }
}

@Composable
private fun SubagentRow(
    subagent: SubagentConfig,
    modelsFor: (SubagentProvider) -> List<String>,
    configured: (SubagentProvider) -> Boolean,
    onEnabledChange: (String, Boolean) -> Unit,
    onProviderChange: (String, SubagentProvider) -> Unit,
    onModelChange: (String, String) -> Unit
) {
    val models = modelsFor(subagent.provider)
    val providerReady = configured(subagent.provider)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (subagent.enabled) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
            }
        )
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = subagent.enabled,
                    onCheckedChange = { onEnabledChange(subagent.id, it) }
                )
                Column(Modifier.weight(1f)) {
                    Text(subagent.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(subagent.role, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(
                    color = OrchSimpleColors.Violet.copy(alpha = 0.15f),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        if (subagent.enabled) subagent.summary else "Oprit",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = OrchSimpleColors.Violet
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Provider / Agent", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    ProviderDropdown(
                        provider = subagent.provider,
                        configured = configured,
                        enabled = subagent.enabled,
                        onSelect = { onProviderChange(subagent.id, it) }
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("Model", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    ModelDropdown(
                        model = subagent.model,
                        models = models,
                        enabled = subagent.enabled && providerReady,
                        onSelect = { onModelChange(subagent.id, it) }
                    )
                }
            }
            if (!providerReady) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Neconfigurat în Setări - alege alt provider sau Auto.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun ProviderDropdown(
    provider: SubagentProvider,
    configured: (SubagentProvider) -> Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelect: (SubagentProvider) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled
        ) {
            Text(provider.label, fontSize = 11.5.sp, maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SubagentProvider.entries.forEach { entry ->
                val ready = configured(entry)
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(entry.label, fontSize = 13.sp)
                            Text(
                                if (ready) entry.hint else "Neconfigurat în Setări",
                                fontSize = 11.sp,
                                color = if (ready) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }
                    },
                    enabled = ready,
                    onClick = {
                        open = false
                        onSelect(entry)
                    }
                )
            }
        }
    }
}

@Composable
private fun ModelDropdown(
    model: String,
    models: List<String>,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled
        ) {
            Text(model.ifBlank { "Auto" }, fontSize = 11.5.sp, maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            models.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(entry, fontSize = 12.sp) },
                    onClick = {
                        open = false
                        onSelect(entry)
                    }
                )
            }
        }
    }
}
