package com.example.gemini.ui.orch.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PRESET_FOLDERS = listOf(
    "/root/dev/antigem-0",
    "~/dev/antigem",
    "/root/dev/wt",
    "/sdcard/AntiGem/orch/workspace",
    "/root/dev/antigem-0/app",
    "/root/dev/antigem-0/tools/orchestrator"
)

/** Folder + scope picker. The chosen path is the one that lands in `--scope`. */
@Composable
fun FolderPicker(
    folder: String,
    onFolderChange: (String) -> Unit,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(folder) }
    val base = repoBase(folder)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "În ce folder lucrează task-ul? Subagenții lucrează DOAR aici.",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        OutlinedTextField(
            value = folder,
            onValueChange = onFolderChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = enabled,
            label = { Text("Folder") },
            placeholder = { Text("/root/dev/antigem-0") }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { manual = folder; showDialog = true },
                modifier = Modifier.weight(1f),
                enabled = enabled
            ) { Text("Alege folder") }
            Button(
                onClick = {
                    manual = folder
                    showDialog = true
                },
                modifier = Modifier.weight(1f),
                enabled = enabled
            ) { Text("Schimbă") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = { onFolderChange(base) },
                label = { Text("Tot repo-ul", fontSize = 12.sp) },
                enabled = enabled
            )
            AssistChip(
                onClick = { onFolderChange("$base/app") },
                label = { Text("Doar app/", fontSize = 12.sp) },
                enabled = enabled
            )
            AssistChip(
                onClick = { onFolderChange("$base/tools/orchestrator") },
                label = { Text("Doar tools/", fontSize = 12.sp) },
                enabled = enabled
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.small
        ) {
            Text(
                "Scope: ${folder.ifBlank { "—" }}",
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (folder.isBlank()) {
            Text(
                "Fără folder, Pornește rămâne dezactivat.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.error
            )
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Alege folder") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PRESET_FOLDERS.forEach { path ->
                        OutlinedButton(
                            onClick = { onFolderChange(path); showDialog = false },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(path, fontSize = 12.sp) }
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = manual,
                        onValueChange = { manual = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Alt folder...") },
                        placeholder = { Text("/root/dev/alt-proiect") }
                    )
                    Button(
                        onClick = {
                            if (manual.isNotBlank()) {
                                onFolderChange(manual.trim())
                                showDialog = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = manual.isNotBlank()
                    ) { Text("Folosește acest folder") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Închide") }
            }
        )
    }
}

private fun repoBase(folder: String): String {
    val trimmed = folder.trimEnd('/')
    return when {
        trimmed.endsWith("/tools/orchestrator") -> trimmed.removeSuffix("/tools/orchestrator")
        trimmed.endsWith("/app") -> trimmed.removeSuffix("/app")
        trimmed.isBlank() -> "/root/dev/antigem-0"
        else -> trimmed
    }
}
