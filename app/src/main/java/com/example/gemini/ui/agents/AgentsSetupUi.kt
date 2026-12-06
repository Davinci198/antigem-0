package com.example.gemini.ui.agents

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gemini.R
import com.example.gemini.data.daemon.IdeApiClient
import com.example.gemini.data.daemon.TermuxDaemonManager
import com.example.gemini.data.file.FsRoots
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.ui.claude.SettingsGroupHeader
import com.example.gemini.ui.components.FileManagerDialog
import com.example.gemini.ui.components.accent
import kotlinx.coroutines.launch

private data class AgentInfo(val kind: AgentKind, val title: String, @StringRes val descriptionRes: Int)

/** Workspace and shared prompt paths shown in Settings → Agents. */
private data class WorkspaceEntry(@StringRes val labelRes: Int, val path: String, val isFile: Boolean = false)

private val AGENT_INFO = listOf(
    AgentInfo(AgentKind.AGY, "Antigravity", R.string.agentsetup_agent_desc_antigravity),
    AgentInfo(AgentKind.CLAUDE, "Claude Code", R.string.agentsetup_agent_desc_claude),
    AgentInfo(AgentKind.HERMES, "Hermes Agent", R.string.agentsetup_agent_desc_hermes),
    AgentInfo(AgentKind.OPENCODE, "OpenCode", R.string.agentsetup_agent_desc_opencode),
    AgentInfo(AgentKind.DEEPSEEK_HARNESS, "DeepSeek Harness", R.string.agentsetup_agent_desc_deepseek)
)

/** One independent on/off switch per agent; at least one agent always stays on. */
@Composable
fun AgentSelector(selected: Set<AgentKind>, onSelect: (Set<AgentKind>) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AGENT_INFO.forEach { info ->
            val isOn = info.kind in selected
            val accent = info.kind.accent()
            val toggle = {
                val next = if (isOn) selected - info.kind else selected + info.kind
                if (next.isNotEmpty()) onSelect(next)
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isOn) accent.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(if (isOn) 1.5.dp else 1.dp, if (isOn) accent.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { toggle() },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AgentMark(info.kind, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(info.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(info.descriptionRes), fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = isOn,
                        onCheckedChange = { toggle() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = accent,
                            checkedTrackColor = accent.copy(alpha = 0.6f),
                            uncheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                    )
                }
            }
        }
    }
}

/** First launch: which agents the app should run (Antigravity preselected). */
@Composable
fun AgentChoiceDialog(onConfirm: (Set<AgentKind>) -> Unit) {
    var selected by remember { mutableStateOf(setOf(AgentKind.AGY)) }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // one mark per agent, stepping down the row; four marks stay inside the card at 36 dp
                Box(Modifier.size(width = 116.dp, height = 64.dp)) {
                    AgentMark(AgentKind.AGY, size = 36.dp)
                    AgentMark(AgentKind.CLAUDE, size = 36.dp, modifier = Modifier.offset(x = 20.dp, y = 6.dp))
                    AgentMark(AgentKind.HERMES, size = 36.dp, modifier = Modifier.offset(x = 40.dp, y = 12.dp))
                    AgentMark(AgentKind.OPENCODE, size = 36.dp, modifier = Modifier.offset(x = 60.dp, y = 18.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.agentsetup_choose_agent), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.agentsetup_choose_agent_desc),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                Spacer(Modifier.height(18.dp))
                AgentSelector(selected, { selected = it })
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = { onConfirm(selected) },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.agentsetup_continue), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** Settings → Agents: change the selection; applying restarts the local server with the new agents. */
@Composable
fun AgentsSettingsPage(
    enabled: Set<AgentKind>,
    isApplying: Boolean,
    onApply: (Set<AgentKind>) -> Unit,
    modifier: Modifier = Modifier,
    onOpenGlobalContext: (() -> Unit)? = null,
    onOpenAgentMemory: (() -> Unit)? = null,
    onOpenDsh: (() -> Unit)? = null,
    onOpenAgentTools: (() -> Unit)? = null,
    onOpenChatNotifications: (() -> Unit)? = null,
) {
    var selected by remember(enabled) { mutableStateOf(enabled) }
    var confirm by remember { mutableStateOf(false) }
    var browsePath by remember { mutableStateOf<String?>(null) }
    var openContextFile by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(
            stringResource(R.string.agentsetup_agents_off_desc),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
        )
        Spacer(Modifier.height(14.dp))
        AgentSelector(selected, { selected = it })
        Spacer(Modifier.height(18.dp))

        SettingsGroupHeader(stringResource(R.string.agentsetup_workspace_prompt_header), MaterialTheme.colorScheme.primary, stringResource(R.string.agentsetup_workspace_paths_desc))
        // Paths stay in "~" form: the bridge expands them inside its own home, which the app cannot know.
        val workspacePaths = listOf(
            WorkspaceEntry(R.string.agentsetup_workspace_repo, "~/dev/antigem/workspace"),
            WorkspaceEntry(R.string.agentsetup_tmp_repo, "~/dev/antigem/tmp"),
            WorkspaceEntry(R.string.agentsetup_tmp_global, "~/dev/tmp"),
            WorkspaceEntry(R.string.agentsetup_prompt_comun, "~/dev/antigem/CONTEXT.md", isFile = true)
        )
        workspacePaths.forEach { entry ->
            Surface(
                onClick = {
                    if (entry.isFile) {
                        openContextFile = entry.path
                    } else {
                        // The file manager gate only takes concrete paths, so expand `~` here.
                        browsePath = FsRoots.expandHome(context, entry.path)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(entry.labelRes), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(entry.path, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                    Text(if (entry.isFile) stringResource(R.string.agentsetup_edit) else stringResource(R.string.agentsetup_open), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (onOpenAgentTools != null) {
            com.example.gemini.ui.settings.AgentToolsEntryRow(onClick = onOpenAgentTools)
            Spacer(Modifier.height(10.dp))
        }
        if (onOpenDsh != null) {
            com.example.gemini.ui.settings.DshSettingsEntryRow(onClick = onOpenDsh)
            Spacer(Modifier.height(10.dp))
        }
        if (onOpenGlobalContext != null) {
            com.example.gemini.ui.settings.GlobalContextEntryRow(onClick = onOpenGlobalContext)
            Spacer(Modifier.height(10.dp))
        }
        if (onOpenAgentMemory != null) {
            com.example.gemini.ui.settings.AgentMemoryEntryRow(onClick = onOpenAgentMemory)
            Spacer(Modifier.height(10.dp))
        }
        if (onOpenChatNotifications != null) {
            com.example.gemini.ui.settings.ChatNotificationsEntryRow(onClick = onOpenChatNotifications)
            Spacer(Modifier.height(10.dp))
        }
        Button(
            onClick = { confirm = true },
            enabled = selected != enabled && !isApplying,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isApplying) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.agentsetup_starting_agents))
            } else {
                Text(if (selected == enabled) stringResource(R.string.agentsetup_no_changes) else stringResource(R.string.agentsetup_apply_agents), fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.agentsetup_apply_changes_title), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    stringResource(R.string.agentsetup_apply_changes_desc),
                    fontSize = 13.5.sp
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirm = false
                    onApply(selected)
                }) { Text(stringResource(R.string.agentsetup_apply)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.agentsetup_cancel)) } }
        )
    }
    browsePath?.let { path ->
        val scope = rememberCoroutineScope()
        FileManagerDialog(
            initialPath = path,
            onOpenFileInEditor = { filePath, name ->
                scope.launch {
                    val res = IdeApiClient.readFileDetailed(filePath)
                    if (res == null) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.agentsetup_cannot_open, name),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    } else {
                        TermuxDaemonManager.openOrSelectTab(filePath, name, res.content)
                        browsePath = null
                    }
                }
            },
            onDismiss = { browsePath = null }
        )
    }
    openContextFile?.let { filePath ->
        LaunchedEffect(filePath) {
            val localCopy = java.io.File(context.filesDir, "CONTEXT.md")
            // Holds the content we last downloaded, so an edit made in the external editor is recognised as such.
            val lastSynced = java.io.File(context.filesDir, "CONTEXT.md.synced")
            var syncedNote: String? = null
            var failure: String? = null

            // The editor saves into our local copy: if that copy differs from what we last downloaded, the user
            // edited it, and it goes back to the shared workspace before we overwrite anything.
            val edited = runCatching { localCopy.takeIf { it.exists() }?.readText() }.getOrNull()
            val synced = runCatching { lastSynced.takeIf { it.exists() }?.readText() }.getOrNull()
            if (edited != null && synced != null && edited != synced && edited.isNotBlank()) {
                if (IdeApiClient.saveFile(filePath, edited, force = true)) {
                    syncedNote = context.getString(R.string.agentsetup_saved_context)
                } else {
                    // Keep the edit instead of silently replacing it with the workspace version.
                    failure = context.getString(R.string.agentsetup_save_failed)
                }
            }

            if (failure != null) {
                android.widget.Toast.makeText(context, failure, android.widget.Toast.LENGTH_LONG).show()
            } else {
                val res = IdeApiClient.readFileDetailed(filePath)
                if (res == null) {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.agentsetup_cannot_open_offline),
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                } else {
                    try {
                        localCopy.writeText(res.content)
                        lastSynced.writeText(res.content)
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context,
                            context.packageName + ".fileprovider",
                            localCopy
                        )
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "text/plain")
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                        }
                        context.startActivity(intent)
                        syncedNote?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.agentsetup_cannot_open_error, e.message),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            openContextFile = null
        }
    }
}

/** Shown while the server stops before the app restarts for a new agent selection. */
@Composable
fun AgentsApplyingDialog() {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Row(Modifier.padding(horizontal = 22.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(stringResource(R.string.agentsetup_applying_agents), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        stringResource(R.string.agentsetup_applying_desc),
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}
