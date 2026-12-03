package com.example.gemini.ui.orch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.orch.OrchEnv
import com.example.gemini.data.orch.OrchRepoPreference
import com.example.gemini.data.orch.OrchTaskRow
import com.example.gemini.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch

/** Exit code and output, shown verbatim. A refusal is a result, not an error to hide. */
data class OrchUiResult(
    val ok: Boolean,
    val title: String,
    val output: String,
    val exitCode: Int? = null
)

@Composable
fun OrchResultDialog(result: OrchUiResult, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                result.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (result.exitCode != null) {
                    Text(
                        "exit ${result.exitCode}",
                        fontSize = 11.sp,
                        color = if (result.ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    result.output.ifBlank { "—" },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    )
}

@Composable
fun OrchTypedConfirmDialog(
    title: String,
    word: String,
    warning: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                if (warning.isNotBlank()) {
                    Text(warning, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(10.dp))
                }
                Text(
                    "Type $word to confirm",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = typed.trim() == word) {
                Text("Run")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun OrchEnvBanner(
    env: OrchEnv?,
    error: String?,
    preparing: Boolean,
    onPrepare: () -> Unit,
    onChooseRepo: () -> Unit,
    onRefresh: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (env?.termux == true) "Termux" else "Container",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    env?.orchCli ?: error ?: "probing…",
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onRefresh, enabled = !preparing) { Text(stringResource(R.string.orch_refresh)) }
            }
            if (env != null) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "repo: ${env.repo}",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onChooseRepo) { Text("Choose") }
                }
                Text(
                    buildString {
                        append("python ")
                        append(if (env.python.isBlank()) "missing" else "ok")
                        append(" · git ")
                        append(if (env.git.isBlank()) "missing" else "ok")
                        append(" · repo ")
                        append(if (env.repoReady) "ready" else "missing")
                        append(" · config ")
                        append(if (env.config.isBlank()) "missing" else env.config.substringAfterLast('/'))
                    },
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!env.repoReady && env.git.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.orch_repo_missing, env.repo),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(6.dp))
                    if (preparing) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.orch_cloning), fontSize = 11.5.sp)
                        }
                    } else {
                        TextButton(onClick = onPrepare) { Text(stringResource(R.string.orch_prepare_repo)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrchRepoDialog(
    current: String,
    candidates: List<String>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var path by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Repository", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth().height(300.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Choose a folder under dev that contains .git, or type an absolute path.",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                candidates.forEach { candidate ->
                    Surface(
                        onClick = { path = candidate },
                        shape = RoundedCornerShape(8.dp),
                        color = if (path == candidate) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    ) {
                        Text(
                            candidate,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                if (candidates.isEmpty()) {
                    Text("No .git folder found under dev.", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Absolute path", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "The folder must contain .git. It is stored locally for this app; nothing is moved.",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(path.trim()) },
                enabled = OrchRepoPreference.valid(path.trim())
            ) { Text("Use this repository") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

enum class OrchFieldKind { TEXT, NUMBER, BOOL, CHOICE, TASK }

data class OrchField(
    val key: String,
    val label: String,
    val kind: OrchFieldKind,
    val required: Boolean = false,
    val choices: List<String> = emptyList(),
    val default: String = "",
    val hint: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrchFieldInput(
    field: OrchField,
    value: String,
    tasks: List<OrchTaskRow>,
    onChange: (String) -> Unit
) {
    when (field.kind) {
        OrchFieldKind.BOOL -> Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Switch(checked = value == "true", onCheckedChange = { onChange(if (it) "true" else "false") })
            Spacer(Modifier.width(10.dp))
            Text(field.label, fontSize = 12.5.sp)
        }
        OrchFieldKind.CHOICE -> {
            var open by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(field.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    onClick = { open = true },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                ) {
                    Text(
                        value.ifBlank { field.choices.firstOrNull().orEmpty() },
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    field.choices.forEach { choice ->
                        DropdownMenuItem(
                            text = { Text(choice.ifBlank { "(none)" }, fontSize = 12.5.sp) },
                            onClick = { onChange(choice); open = false }
                        )
                    }
                }
            }
        }
        OrchFieldKind.TASK -> {
            var open by remember { mutableStateOf(false) }
            val selected = tasks.firstOrNull { it.id == value }
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(field.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    onClick = { open = true },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                ) {
                    Text(
                        selected?.let { "${it.shortId} · ${it.state} · ${it.goal.take(40)}" }
                            ?: if (tasks.isEmpty()) "no live tasks" else "choose a task",
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    tasks.forEach { task ->
                        DropdownMenuItem(
                            text = { Text("${task.shortId} · ${task.state} · ${task.goal.take(48)}", fontSize = 12.sp) },
                            onClick = { onChange(task.id); open = false }
                        )
                    }
                }
            }
        }
        else -> OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(field.label, fontSize = 12.sp) },
            placeholder = { if (field.hint.isNotBlank()) Text(field.hint, fontSize = 11.sp) },
            singleLine = field.kind == OrchFieldKind.TEXT,
            keyboardOptions = if (field.kind == OrchFieldKind.NUMBER) {
                KeyboardOptions(keyboardType = KeyboardType.Number)
            } else KeyboardOptions.Default,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        )
    }
}
