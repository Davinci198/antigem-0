package com.example.gemini.ui.orch

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.orch.OrchCli
import com.example.gemini.data.orch.OrchEnv
import com.example.gemini.data.orch.OrchLaneHost
import com.example.gemini.data.orch.OrchResult
import com.example.gemini.data.orch.OrchTaskRepository
import com.example.gemini.data.orch.OrchTaskRow
import com.example.gemini.domain.model.AgentKind
import kotlinx.coroutines.launch
import org.json.JSONObject

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OrchAgentsTab(
    env: OrchEnv?,
    laneHost: OrchLaneHost?,
    onResult: (OrchUiResult) -> Unit,
    onRan: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val enabled = laneHost?.enabledAgents?.collectAsState()?.value ?: AgentKind.entries.toSet()
    var tasks by remember { mutableStateOf<List<OrchTaskRow>>(emptyList()) }
    var selectedTask by remember { mutableStateOf("") }
    var selectedAgent by remember { mutableStateOf(AgentKind.OPENCODE) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var pendingFinish by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    LaunchedEffect(reload) {
        when (val board = OrchTaskRepository.board(context)) {
            is OrchResult.Ok -> tasks = board.value.tasks
            else -> tasks = emptyList()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("APP AGENTS AS LANES", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(
            "A lane here is a chat turn, not a headless process. The panel opens a chat, sends the task prompt and waits for the answer; you review the diff and press Finish. Only the CLI roster is headless.",
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (laneHost == null) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)) {
                Text(
                    "The chat layer is not reachable from this screen. Open Settings from a chat; the panel needs ChatViewModel to dispatch a lane.",
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        Text("TASK", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        if (tasks.isEmpty()) {
            Text("No live tasks. Create one in Task.", fontSize = 11.5.sp)
        } else {
            tasks.forEach { task ->
                Surface(
                    onClick = { selectedTask = task.id },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selectedTask == task.id) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text("${task.shortId} · ${task.state}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(task.goal, fontSize = 11.sp, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (selectedTask.isNotBlank()) {
            val selected = tasks.firstOrNull { it.id == selectedTask }
            if (selected != null && selected.state !in setOf("queued", "running")) {
                Text(
                    "This task is ${selected.state}; a lane is only dispatched while queued or running.",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        Text("AGENT", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        AgentKind.entries.forEach { agent ->
            val isEnabled = agent in enabled
            Surface(
                onClick = { if (isEnabled) selectedAgent = agent },
                shape = RoundedCornerShape(10.dp),
                color = if (selectedAgent == agent) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(agent.name, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            when (agent) {
                                AgentKind.CLAUDE, AgentKind.OPENCODE, AgentKind.DEEPSEEK_HARNESS ->
                                    "honours the task worktree (workspaceUri)"
                                AgentKind.AGY, AgentKind.CODEX, AgentKind.LOCAL ->
                                    "uses the active project; the worktree becomes that project" // CODEX/LOCAL have no dedicated orch backend yet (dispatchLane falls back to agyBackend)
                                AgentKind.HERMES -> "no per-chat directory; runs in the bridge workspace"
                            },
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        if (isEnabled) "enabled" else "off",
                        fontSize = 10.sp,
                        color = if (isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = {
                    val host = laneHost ?: return@TextButton
                    val task = tasks.firstOrNull { it.id == selectedTask } ?: return@TextButton
                    if (task.state !in setOf("queued", "running")) return@TextButton
                    busy = true
                    note = null
                    scope.launch {
                        val currentEnv = env
                        var worktree: String? = null
                        var branch = ""
                        var report = "/sdcard/AntiGem/orch/workspace/reports/${task.id}.md"
                        var goal = task.goal
                        var taskScope = ""
                        if (task.state == "queued") {
                            if (currentEnv == null || !currentEnv.repoReady) {
                                busy = false
                                onResult(OrchUiResult(false, "Dispatch", "The repository is missing; claim cannot create a worktree. Prepare it first."))
                                return@launch
                            }
                            when (val claim = OrchCli.orch(context, listOf("claim", task.id), 180L, env?.gitEnv().orEmpty())) {
                                is OrchResult.Ok -> if (claim.value.exitCode != 0) {
                                    busy = false
                                    onResult(OrchUiResult(false, "Claim", claim.value.output, claim.value.exitCode))
                                    return@launch
                                }
                                is OrchResult.Refused -> {
                                    busy = false
                                    onResult(OrchUiResult(false, "Claim", claim.message))
                                    return@launch
                                }
                                is OrchResult.Unavailable -> {
                                    busy = false
                                    onResult(OrchUiResult(false, "Claim", claim.reason))
                                    return@launch
                                }
                            }
                        }
                        when (val record = OrchCli.show(context, task.id, env)) {
                            is OrchResult.Ok -> {
                                worktree = record.value.optString("worktree").takeIf { it.isNotBlank() }
                                branch = record.value.optString("branch")
                                val deliverable = record.value.optJSONObject("deliverable")
                                report = deliverable?.optString("reportPath")?.takeIf { it.isNotBlank() } ?: report
                                goal = deliverable?.optString("goal")?.takeIf { it.isNotBlank() } ?: goal
                                taskScope = deliverable?.optString("scope")?.takeIf { it.isNotBlank() } ?: ""
                                val scopeValue = record.value.optString("scope").takeIf { it.isNotBlank() }
                                if (scopeValue != null) taskScope = scopeValue
                            }
                            is OrchResult.Refused -> {
                                busy = false
                                onResult(OrchUiResult(false, "Task record", record.message))
                                return@launch
                            }
                            is OrchResult.Unavailable -> {
                                busy = false
                                onResult(OrchUiResult(false, "Task record", record.reason))
                                return@launch
                            }
                        }
                        if (worktree != null && env != null && !worktree.startsWith(env.wtRoot)) {
                            busy = false
                            onResult(OrchUiResult(false, "Lane", "This task's worktree belongs to another environment: $worktree. Run it where it was claimed."))
                            return@launch
                        }
                        val prompt = buildLanePrompt(task.id, goal, taskScope, worktree, branch, report, selectedAgent)
                        val lane = host.dispatchLane(selectedAgent, prompt, worktree)
                        if (!lane.ok) {
                            busy = false
                            onResult(OrchUiResult(false, "Lane ${selectedAgent.name}", lane.error ?: "no answer"))
                            return@launch
                        }
                        val saved = OrchCli.writeReport(context, report, "# Lane report — ${selectedAgent.name}\n\n${lane.text}\n")
                        busy = false
                        when (saved) {
                            is OrchResult.Ok -> {
                                pendingFinish = Triple(task.id, report, selectedAgent.name)
                                note = "Turn finished. Report saved. Review the diff, then press Finish."
                                onResult(OrchUiResult(true, "Lane ${selectedAgent.name}", lane.text))
                            }
                            is OrchResult.Refused -> onResult(OrchUiResult(false, "Report", saved.message))
                            is OrchResult.Unavailable -> onResult(OrchUiResult(false, "Report", saved.reason))
                        }
                        onRan()
                    }
                },
                enabled = !busy && laneHost != null && selectedTask.isNotBlank() && selectedAgent in enabled
            ) { Text(if (busy) "Working…" else "Claim + dispatch") }
            TextButton(
                onClick = {
                    val task = tasks.firstOrNull { it.id == selectedTask } ?: return@TextButton
                    val report = task.reportPath.ifBlank { "/sdcard/AntiGem/orch/workspace/reports/${task.id}.md" }
                    val prompt = buildAgentCliPrompt(task.id, task.goal, report)
                    clipboard.setText(AnnotatedString(prompt))
                    note = "CLI prompt copied. Paste it into the agent's terminal chat."
                },
                enabled = selectedTask.isNotBlank()
            ) { Text("Copy CLI prompt") }
            TextButton(onClick = { reload += 1 }, enabled = !busy) { Text("Refresh") }
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.height(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.height(6.dp))
                Text("Waiting for the agent's turn…", fontSize = 11.sp)
            }
        }
        note?.let {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)) {
                Text(it, fontSize = 11.5.sp, modifier = Modifier.padding(12.dp))
            }
        }
        pendingFinish?.let { (taskId, report, agentName) ->
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Finish task ${taskId.take(8)}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("Report: $report", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("The lane ran as $agentName. Finish stages the worktree, commits and moves the task to review.", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        busy = true
                        scope.launch {
                            val result = OrchCli.orch(context, listOf("finish", "--report", report, taskId), 180L, env?.gitEnv().orEmpty())
                            busy = false
                            when (result) {
                                is OrchResult.Ok -> onResult(OrchUiResult(result.value.exitCode == 0, "Finish", result.value.output, result.value.exitCode))
                                is OrchResult.Refused -> onResult(OrchUiResult(false, "Finish", result.message))
                                is OrchResult.Unavailable -> onResult(OrchUiResult(false, "Finish", result.reason))
                            }
                            pendingFinish = null
                            reload += 1
                            onRan()
                        }
                    }, enabled = !busy) { Text("Finish") }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

private fun buildAgentCliPrompt(taskId: String, goal: String, report: String): String = buildString {
    appendLine("You are the AntiGem orchestrator lane for task $taskId.")
    appendLine("The orchestrator CLI is installed in this environment. Run these first:")
    appendLine("  orch show $taskId        # prints worktree, branch, scope and report path")
    appendLine("  orch board --json        # confirms the task is running")
    appendLine("Goal: $goal")
    appendLine("Report: $report")
    appendLine("Work ONLY inside the worktree printed by `orch show`; do not touch other directories or tasks.")
    appendLine("Make the change, run the relevant tests, and write the report at the path above.")
    appendLine("When done, run: orch finish $taskId --report $report")
    appendLine("This stages the worktree, commits on the task branch and moves the task to review.")
    appendLine("Do not run verdict, merge, push or adb. Do not invent success; report exact exit codes and output.")
}

private fun buildLanePrompt(
    taskId: String,
    goal: String,
    scope: String,
    worktree: String?,
    branch: String,
    report: String,
    agent: AgentKind
): String = buildString {
    appendLine("You are the AntiGem orchestrator lane for task $taskId.")
    appendLine("Goal: $goal")
    if (scope.isNotBlank()) appendLine("Scope: $scope")
    if (branch.isNotBlank()) appendLine("Branch: $branch")
    appendLine("Report path: $report")
    appendLine("The orchestrator CLI is installed here: `orch show $taskId` prints the worktree, branch and report; `orch board --json` reads the board.")
    if (worktree != null) {
        appendLine("Worktree: $worktree")
        appendLine("Work only inside that directory. Make the change on the branch, leave a non-empty diff, and write the report to the report path.")
    } else {
        appendLine("This agent has no per-task worktree; work in the active project and state that limitation in the report.")
    }
    appendLine("Do not push. Do not run adb. Do not touch other tasks. Finish with a short summary of what changed.")
    if (agent == AgentKind.HERMES) appendLine("Hermes runs in its bridge workspace; the worktree above is not its cwd.")
}
