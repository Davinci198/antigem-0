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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.orch.OrchCli
import com.example.gemini.data.orch.OrchEnv
import com.example.gemini.data.orch.OrchResult
import com.example.gemini.data.orch.OrchTaskRepository
import com.example.gemini.data.orch.OrchTaskRow
import kotlinx.coroutines.launch

private data class OrchCommand(
    val id: String,
    val title: String,
    val description: String,
    val group: String,
    val timeoutSeconds: Long,
    val fields: List<OrchField> = emptyList(),
    val needsRepo: Boolean = false,
    val typedWord: (Map<String, String>) -> String? = { null },
    val warning: String = "",
    val build: (Map<String, String>) -> List<String>
)

private val owners = listOf("lead", "reviewer", "specialist:code", "specialist:bug", "specialist:i18n", "specialist:research")
private val failReasons = listOf("budget", "idle", "crash", "reviewer", "ci", "gate")

private val commands: List<OrchCommand> = listOf(
    OrchCommand(
        "new", "New task", "Create a queued task. Scope is a comma-separated list of absolute paths.",
        "Create", 90L, needsRepo = true,
        fields = listOf(
            OrchField("goal", "Goal", OrchFieldKind.TEXT, required = true, hint = "what must be done"),
            OrchField("owner", "Owner", OrchFieldKind.CHOICE, required = true, choices = owners, default = "specialist:code"),
            OrchField("scope", "Scope", OrchFieldKind.TEXT, required = true, hint = "/absolute/path,/other"),
            OrchField("budget", "Budget (minutes)", OrchFieldKind.NUMBER, required = true, default = "30"),
            OrchField("model", "Model hint", OrchFieldKind.TEXT, required = true, default = "opencode-go/deepseek-v4.1-flash"),
            OrchField("acceptance", "Acceptance", OrchFieldKind.TEXT, hint = "comma-separated predicates"),
            OrchField("autoMerge", "Auto-merge after PASS + green", OrchFieldKind.BOOL)
        ),
        typedWord = { if (it["autoMerge"] == "true") "AUTO" else null },
        warning = "Auto-merge lets the runner merge without a human verdict.",
    ) { v ->
        buildList {
            add("new"); add("--goal"); add(v["goal"].orEmpty())
            add("--owner"); add(v["owner"].orEmpty())
            add("--scope"); add(v["scope"].orEmpty())
            add("--budget"); add(v["budget"].orEmpty())
            add("--model"); add(v["model"].orEmpty())
            if (!v["acceptance"].isNullOrBlank()) { add("--acceptance"); add(v["acceptance"].orEmpty()) }
            if (v["autoMerge"] == "true") add("--auto-merge")
        }
    },
    OrchCommand(
        "claim", "Claim", "Create the task worktree and branch (or reuse them after a retry).",
        "Run", 180L, needsRepo = true,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("reuse", "Reuse the existing worktree", OrchFieldKind.BOOL)
        )
    ) { v -> buildList { add("claim"); if (v["reuse"] == "true") add("--reuse"); add(v["task"].orEmpty()) } },
    OrchCommand(
        "finish", "Finish", "Hand the written report to the protocol. Refuses without a report, worktree or diff.",
        "Run", 180L, needsRepo = true,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("report", "Report path", OrchFieldKind.TEXT, required = true, hint = "/sdcard/AntiGem/orch/workspace/reports/<id>.md")
        )
    ) { v -> listOf("finish", "--report", v["report"].orEmpty(), v["task"].orEmpty()) },
    OrchCommand(
        "ci", "Record CI", "Pin the run id the PASS gate checks. Use success only when the run built the branch tip.",
        "Review", 90L,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("run", "CI run id", OrchFieldKind.TEXT, required = true),
            OrchField("conclusion", "Conclusion", OrchFieldKind.CHOICE, choices = listOf("", "success", "failure"))
        )
    ) { v ->
        buildList {
            add("ci"); add("--run"); add(v["run"].orEmpty())
            if (!v["conclusion"].isNullOrBlank()) { add("--conclusion"); add(v["conclusion"].orEmpty()) }
            add(v["task"].orEmpty())
        }
    },
    OrchCommand(
        "ci-sync", "CI sync", "Read the recorded run; --apply writes the transition a red run calls for.",
        "Review", 180L,
        fields = listOf(
            OrchField("task", "Task (optional)", OrchFieldKind.TASK),
            OrchField("all", "Every review task", OrchFieldKind.BOOL),
            OrchField("apply", "Apply the transition", OrchFieldKind.BOOL)
        ),
        typedWord = { if (it["apply"] == "true") "APPLY" else null },
        warning = "Apply moves the task according to the CI result."
    ) { v ->
        buildList {
            add("ci-sync")
            if (v["all"] == "true") add("--all")
            if (v["apply"] == "true") add("--apply")
            if (!v["task"].isNullOrBlank()) add(v["task"].orEmpty())
        }
    },
    OrchCommand(
        "merge", "Merge", "Fast-forward master onto the approved, green tip. Check first; --no-push keeps it local.",
        "Review", 240L, needsRepo = true,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("check", "Check only", OrchFieldKind.BOOL),
            OrchField("noPush", "Do not push", OrchFieldKind.BOOL)
        ),
        typedWord = { if (it["check"] == "true") null else "MERGE" },
        warning = "Without --check this moves master and pushes the commit."
    ) { v ->
        buildList {
            add("merge"); if (v["check"] == "true") add("--check")
            if (v["noPush"] == "true") add("--no-push")
            add(v["task"].orEmpty())
        }
    },
    OrchCommand(
        "verdict", "Verdict", "PASS is approval, not a merge. FAIL needs a reason.",
        "Review", 120L,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("verdict", "Verdict", OrchFieldKind.CHOICE, required = true, choices = listOf("PASS", "FAIL"), default = "PASS"),
            OrchField("reason", "Reason", OrchFieldKind.TEXT, required = true, hint = "what the diff proves or lacks")
        )
    ) { v -> listOf("verdict", "--verdict", v["verdict"].orEmpty(), "--reason", v["reason"].orEmpty(), v["task"].orEmpty()) },
    OrchCommand(
        "fail", "Fail", "Mark a running or review task failed with a protocol reason.",
        "Review", 90L,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("reason", "Reason", OrchFieldKind.CHOICE, required = true, choices = failReasons, default = "crash")
        )
    ) { v -> listOf("fail", "--reason", v["reason"].orEmpty(), v["task"].orEmpty()) },
    OrchCommand(
        "fanout", "Fan-out", "Split the task across candidates; each gets its own worktree.",
        "Fan-out", 120L, needsRepo = true,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("agents", "Agents", OrchFieldKind.TEXT, required = true, hint = "beam,flash,mercury"),
            OrchField("budget", "Minutes per candidate", OrchFieldKind.NUMBER)
        ),
        typedWord = { if (it["agents"].orEmpty().split(',').count { a -> a.isNotBlank() } >= 3) "FANOUT" else null },
        warning = "Fan-out creates one worktree per candidate."
    ) { v ->
        buildList {
            add("fanout"); add("--agents"); add(v["agents"].orEmpty())
            if (!v["budget"].isNullOrBlank()) { add("--budget"); add(v["budget"].orEmpty()) }
            add(v["task"].orEmpty())
        }
    },
    OrchCommand(
        "hunks", "Hunks", "Read a candidate's hunks; no change is made.",
        "Fan-out", 90L, needsRepo = true,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("agent", "Candidate (optional)", OrchFieldKind.TEXT)
        )
    ) { v ->
        buildList { add("hunks"); if (!v["agent"].isNullOrBlank()) { add("--agent"); add(v["agent"].orEmpty()) }; add(v["task"].orEmpty()) }
    },
    OrchCommand(
        "harvest", "Harvest", "Apply the chosen candidates or a written plan. Drop records a candidate and its reason.",
        "Fan-out", 300L, needsRepo = true,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("mode", "Mode", OrchFieldKind.CHOICE, choices = listOf("agents", "pick", "drop", "plan"), default = "agents"),
            OrchField("value", "Value", OrchFieldKind.TEXT, required = true, hint = "agents: beam,flash · pick: beam:id,id · drop: beam=reason · plan: /path.json")
        ),
        typedWord = { if (it["mode"] == "drop") "DROP" else "HARVEST" },
        warning = "Harvest writes the combined diff into the harvested branch."
    ) { v ->
        buildList {
            add("harvest")
            when (v["mode"]) {
                "pick" -> { add("--pick"); add(v["value"].orEmpty()) }
                "drop" -> { add("--drop"); add(v["value"].orEmpty()) }
                "plan" -> { add("--plan"); add(v["value"].orEmpty()) }
                else -> { add("--agents"); add(v["value"].orEmpty()) }
            }
            add(v["task"].orEmpty())
        }
    },
    OrchCommand(
        "retry", "Retry", "failed -> queued, optionally with a narrower scope.",
        "Maintain", 90L,
        fields = listOf(
            OrchField("task", "Task", OrchFieldKind.TASK, required = true),
            OrchField("scope", "Narrower scope (optional)", OrchFieldKind.TEXT)
        )
    ) { v ->
        buildList { add("retry"); if (!v["scope"].isNullOrBlank()) { add("--scope"); add(v["scope"].orEmpty()) }; add(v["task"].orEmpty()) }
    },
    OrchCommand(
        "archive", "Archive", "Move a merged or failed task out of the live board.",
        "Maintain", 90L,
        fields = listOf(OrchField("task", "Task", OrchFieldKind.TASK, required = true))
    ) { v -> listOf("archive", v["task"].orEmpty()) },
    OrchCommand("stats", "Stats", "State counts, median age and failure reasons.", "Maintain", 60L) { listOf("stats") },
    OrchCommand(
        "show", "Show record", "The full task JSON, including worktree, branch and report path.",
        "Maintain", 60L,
        fields = listOf(OrchField("task", "Task", OrchFieldKind.TASK, required = true))
    ) { v -> listOf("show", v["task"].orEmpty()) }
)

private val groups = listOf("Create", "Run", "Review", "Fan-out", "Maintain")

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OrchCommandsTab(env: OrchEnv?, onRan: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tasks by remember { mutableStateOf<List<OrchTaskRow>>(emptyList()) }
    var boardError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<OrchCommand?>(null) }
    var result by remember { mutableStateOf<OrchUiResult?>(null) }
    var laneCommand by remember { mutableStateOf("free-pi run") }
    var runnerConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        when (val board = OrchTaskRepository.board(context)) {
            is OrchResult.Ok -> { tasks = board.value.tasks; boardError = null }
            is OrchResult.Refused -> { tasks = emptyList(); boardError = board.message }
            is OrchResult.Unavailable -> { tasks = emptyList(); boardError = board.reason }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (boardError != null) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)) {
                Text(boardError.orEmpty(), fontSize = 11.5.sp, modifier = Modifier.padding(12.dp))
            }
        }
        groups.forEach { group ->
            Text(
                group.uppercase(),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp)
            )
            commands.filter { it.group == group }.forEach { command ->
                val repoMissing = command.needsRepo && env?.repoReady == false
                Surface(
                    onClick = { if (!repoMissing) open = command },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (repoMissing) 0.25f else 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(command.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (repoMissing) "Needs the repository in this environment (see the banner above)."
                            else command.description,
                            fontSize = 11.sp,
                            color = if (repoMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Text(
            "RUNNER",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp)
        )
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
            Column(Modifier.padding(12.dp)) {
                Text("Runner", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Dry run is safe: it lists what would run without claiming anything. A real run claims, starts lanes and stops at review.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = laneCommand,
                    onValueChange = { laneCommand = it },
                    label = { Text("ORCH_LANE_CMD", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        scope.launch {
                            val current = env ?: return@launch
                            val res = OrchCli.tool(
                                context, "orch-runner", listOf("--dry-run"), 120L,
                                mapOf("ORCH" to current.orchCli, "ORCH_MAX_TASKS" to "1") + current.gitEnv()
                            )
                            result = res.toUi("Runner dry run", "orch-runner")
                        }
                    }, enabled = env != null) { Text("Dry run") }
                    TextButton(onClick = { runnerConfirm = true }, enabled = env != null) { Text("Run one task") }
                }
                Text(
                    "A real run starts agents and can last minutes; nothing is left in the background after it returns.",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    open?.let { command ->
        OrchCommandDialog(
            command = command,
            tasks = tasks,
            env = env,
            onDismiss = { open = null },
            onResult = { result = it; onRan(); reload += 1 }
        )
    }
    if (runnerConfirm) {
        OrchTypedConfirmDialog(
            title = "Runner",
            word = "RUN",
            warning = "This starts a real lane and can merge autoMerge tasks. It runs in the foreground and stops at review or on its timeout.",
            onDismiss = { runnerConfirm = false },
            onConfirm = {
                runnerConfirm = false
                scope.launch {
                    val runner = env ?: return@launch
                    if (!runner.repoReady) {
                        result = OrchUiResult(false, "Runner", "No repository in this environment; prepare it first.")
                        return@launch
                    }
                    val res = OrchCli.tool(
                        context, "orch-runner", emptyList(), 1800L,
                        mapOf(
                            "ORCH" to runner.orchCli,
                            "ORCH_MAX_TASKS" to "1",
                            "ORCH_LANE_CMD" to laneCommand
                        ) + runner.gitEnv()
                    )
                    result = res.toUi("Runner", "orch-runner")
                    onRan()
                }
            }
        )
    }
    result?.let { OrchResultDialog(it) { result = null } }
}

@Composable
private fun OrchCommandDialog(
    command: OrchCommand,
    tasks: List<OrchTaskRow>,
    env: OrchEnv?,
    onDismiss: () -> Unit,
    onResult: (OrchUiResult) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initial = remember(command.id) {
        command.fields.associate { it.key to it.default }.toMutableMap()
    }
    var values by remember(command.id) { mutableStateOf(initial) }
    var typed by remember(command.id) { mutableStateOf<String?>(null) }
    var pending by remember(command.id) { mutableStateOf<List<String>?>(null) }
    var running by remember { mutableStateOf(false) }

    fun start(args: List<String>) {
        running = true
        scope.launch {
            val res = OrchCli.orch(context, args, command.timeoutSeconds, env?.gitEnv().orEmpty())
            running = false
            onResult(res.toUi(command.title, "orch ${command.id}"))
        }
    }

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text(command.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                Modifier.fillMaxWidth().height(420.dp).verticalScroll(rememberScrollState())
            ) {
                Text(command.description, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (command.warning.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(command.warning, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(8.dp))
                command.fields.forEach { field ->
                    val value = values[field.key].orEmpty()
                    OrchFieldInput(field, value, tasks) { newValue ->
                        val next = values.toMutableMap()
                        next[field.key] = newValue
                        if (field.key == "task" && command.id == "finish") {
                            val task = tasks.firstOrNull { it.id == newValue }
                            if (task != null && next["report"].isNullOrBlank()) next["report"] = task.reportPath
                            if (task != null && next["report"].orEmpty().isBlank()) {
                                next["report"] = "/sdcard/AntiGem/orch/workspace/reports/${task.id}.md"
                            }
                        }
                        values = next
                    }
                }
            }
        },
        confirmButton = {
            if (running) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.height(16.dp).padding(end = 8.dp), strokeWidth = 2.dp)
                    Text("Running…", fontSize = 12.sp)
                }
            } else {
                TextButton(onClick = {
                    val missing = command.fields.filter { it.required && values[it.key].orEmpty().isBlank() }
                    if (missing.isNotEmpty()) {
                        onResult(OrchUiResult(false, command.title, "Missing: ${missing.joinToString { it.label }}"))
                        return@TextButton
                    }
                    if (command.needsRepo && env?.repoReady == false) {
                        onResult(OrchUiResult(false, command.title, "The repository is missing in this environment."))
                        return@TextButton
                    }
                    val args = command.build(values)
                    val word = command.typedWord(values)
                    if (word != null) {
                        typed = word
                        pending = args
                    } else {
                        start(args)
                    }
                }) { Text("Run") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !running) { Text("Cancel") } }
    )

    typed?.let { word ->
        OrchTypedConfirmDialog(
            title = command.title,
            word = word,
            warning = command.warning,
            onDismiss = { typed = null; pending = null },
            onConfirm = {
                val args = pending
                typed = null
                pending = null
                if (args != null) start(args)
            }
        )
    }
}

private fun OrchResult<*>.toUi(title: String, tool: String): OrchUiResult = when (this) {
    is OrchResult.Ok<*> -> {
        val exec = value
        if (exec is com.example.gemini.data.orch.OrchExec) {
            OrchUiResult(exec.exitCode == 0, title, exec.output, exec.exitCode)
        } else {
            OrchUiResult(true, title, value.toString())
        }
    }
    is OrchResult.Refused -> OrchUiResult(false, title, message)
    is OrchResult.Unavailable -> OrchUiResult(false, title, reason)
}
