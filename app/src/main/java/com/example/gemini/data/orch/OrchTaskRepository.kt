package com.example.gemini.data.orch

import android.content.Context
import android.util.Log
import com.example.gemini.data.local.LocalEnvironmentManager
import org.json.JSONObject

/** The report answer: the written markdown, or an honest "not written yet". */
data class OrchReport(val ok: Boolean, val markdown: String, val error: String?)

/** The outcome of one CLI call: an answer, a protocol refusal, or an environment that cannot run the CLI at all. */
sealed class OrchResult<out T> {
    data class Ok<T>(val value: T) : OrchResult<T>()

    /** `orch` answered and refused (exit 2/3/4/5). A normal result, not an error state. */
    data class Refused(val message: String) : OrchResult<Nothing>()

    /** The exec path itself is missing: no python3, no `orch`, no `workspace/tasks`. Never faked. */
    data class Unavailable(val reason: String) : OrchResult<Nothing>()
}

/**
 * The phone half's data source, driven through the app's existing command environment.
 *
 * There is no second server and no daemon: every call runs `python3 <orch> …` through
 * [LocalEnvironmentManager.executeCommand], which is the path MainActivity and AdbConnectManager already use for
 * shell commands in this app (host shell for the `com.termux` flavor, the Ubuntu guest for `com.antigem`).
 * State is re-read from the task JSON under `workspace/tasks` on every call, so a task whose process died stays on
 * the board.
 *
 * ## Where the orchestrator lives
 *
 * The app's command environment has its own HOME (`context.filesDir/home`, bound as `/root/workspace` in the
 * guest), which is **not** Termux's home and not readable from the other app's data directory. A checkout that
 * lives under Termux's home is therefore invisible here - that was the first installed version's 503.
 *
 * So the orchestrator is published to `/sdcard/AntiGem/orch/`, which the guest binds as `/sdcard` and Termux can
 * write: `~/dev/orchestrator/orch-sync` copies `orch` there and the copy keeps its `workspace/` beside itself,
 * which makes that workspace the single board both sides read. A checkout inside the guest
 * (`/root/dev/antigem/orchestrator`) is accepted as a second candidate for a container that has its own clone.
 *
 * When no candidate has both the CLI and the tasks directory, the repository says exactly what it tried and
 * [OrchResult.Unavailable] is returned; nothing is invented.
 */
object OrchTaskRepository {
    private const val TAG = "OrchTasks"
    private const val PROBE_TIMEOUT_SECONDS = 25L

    /** `timeout(1)` and "command not found": the CLI never ran, which is not a protocol refusal. */
    private const val TIMEOUT_EXIT = 124
    private const val MISSING_EXIT = 127
    private const val BOARD_TIMEOUT_SECONDS = 40L
    private const val VERDICT_TIMEOUT_SECONDS = 90L
    private const val REPORT_TIMEOUT_SECONDS = 40L

    /** A CLI path paired with the tasks directory that belongs to it: the two must not disagree. */
    internal data class OrchRoot(val orchCli: String, val tasksDir: String) {
        /** The record file of one task; the id is validated before this is called. */
        fun record(taskId: String): String = "$tasksDir/$taskId.json"
    }

    /**
     * The pairs that can hold the orchestrator, in the order the app tries them.
     *
     * `/sdcard/AntiGem/orch` is the published copy both sides share (sdcard is the one directory a Termux session
     * and the app's guest can both read); `/root/dev/antigem/orchestrator` is a checkout inside the guest itself.
     */
    private val CANDIDATES = listOf(
        OrchRoot("/sdcard/AntiGem/orch/orch", "/sdcard/AntiGem/orch/workspace/tasks"),
        OrchRoot("/root/dev/antigem/orchestrator/orch", "/root/dev/antigem/orchestrator/workspace/tasks")
    )

    /**
     * Nothing is cached on purpose.
     *
     * A cached failure was the worse bug: after one transient probe failure every bridge caller kept
     * getting the old "not installed" answer until the app restarted, and a cached success kept pointing
     * at a published copy that had been removed. The probe is one shell invocation of a few `-f` tests,
     * so paying it per call is cheaper than answering from stale state.
     */
    fun invalidate() {
        // Kept for callers that ask for a refresh; there is no state left to drop.
    }

    internal suspend fun resolveRoot(context: Context): OrchResult<OrchRoot> {

        val command = buildString {
            append("py_bin=\"\$(command -v python3 2>/dev/null)\"\n")
            append("printf 'PY %s\\n' \"\$py_bin\"\n")
            CANDIDATES.forEach { root ->
                append("if [ -f \"${root.orchCli}\" ] && [ -d \"${root.tasksDir}\" ]; then\n")
                append("  printf 'FOUND ${root.orchCli}\\n'\n")
                append("fi\n")
            }
        }
        val result = runCatching {
            LocalEnvironmentManager.executeCommand(
                command = command,
                context = context,
                timeoutSeconds = PROBE_TIMEOUT_SECONDS
            )
        }.getOrElse { error ->
            return OrchResult.Unavailable(error.message ?: error.javaClass.simpleName)
        }

        val lines = result.output.lines().map { it.trim() }
        val python = lines.firstOrNull { it.startsWith("PY ") }?.removePrefix("PY ")?.trim().orEmpty()
        val found = lines.firstOrNull { it.startsWith("FOUND ") }?.removePrefix("FOUND ")?.trim()
        val root = CANDIDATES.firstOrNull { it.orchCli == found }

        if (root == null) {
            val probeFailure = buildString {
                append("no orch with a workspace/tasks directory; tried ")
                append(CANDIDATES.joinToString(", ") { "${it.orchCli} + ${it.tasksDir}" })
                append(if (python.isBlank()) "; python3 is not on PATH in the app's shell" else "; python3 is $python")
            }
            Log.i(TAG, "orchestrator not reachable: $probeFailure")
            return OrchResult.Unavailable(probeFailure)
        }
        if (python.isBlank()) {
            return OrchResult.Unavailable("the checkout is at ${root.orchCli} but python3 is not on PATH in the app's shell")
        }
        Log.i(TAG, "orchestrator via ${root.orchCli}")
        return OrchResult.Ok(root)
    }

    /** The board: one fresh JSON document per call. The model and its parser live in [OrchTaskBoard]. */
    suspend fun board(context: Context): OrchResult<OrchTaskBoard> {
        val root = when (val probed = resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        val result = exec(context, "python3 \"${root.orchCli}\" board --json", BOARD_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the board command could not be started")
        if (result.exitCode == TIMEOUT_EXIT || result.exitCode == MISSING_EXIT) {
            return OrchResult.Unavailable("orch board could not run (exit ${result.exitCode}): ${result.output.take(200)}")
        }
        if (result.exitCode != 0) {
            return OrchResult.Refused(result.output.ifBlank { "orch board exited ${result.exitCode}" })
        }
        val json = jsonObjectOf(result.output)
            ?: return OrchResult.Refused("orch board printed no JSON: ${result.output.take(200)}")
        return OrchResult.Ok(OrchTaskBoardParser.parse(json))
    }

    /** The report file a finished task wrote, or an honest "not written yet". */
    suspend fun report(context: Context, taskId: String): OrchResult<OrchReport> {
        val root = when (val probed = resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        if (!isSafeId(taskId)) return OrchResult.Refused("bad task id")
        val record = exec(context, "cat \"${root.record(taskId)}\" 2>/dev/null", REPORT_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the record could not be read")
        if (record.exitCode != 0 || record.output.isBlank()) {
            return OrchResult.Ok(OrchReport(false, "", "no task record for $taskId"))
        }
        val path = runCatching {
            JSONObject(record.output).optJSONObject("deliverable")?.optString("reportPath").orEmpty()
        }.getOrDefault("")
        if (path.isBlank()) return OrchResult.Ok(OrchReport(false, "", "the record names no report"))
        if (!path.startsWith("/sdcard/") && !path.startsWith("/storage/emulated/0/")) {
            return OrchResult.Ok(OrchReport(false, "", "the report path is outside the shared storage: $path"))
        }
        // The path comes from a task record, so it is data: a `..` segment would walk out of the shared
        // storage, and a quote or `$` would change the command. Only a plain path within the two roots
        // is accepted, and it is still single-quoted when it reaches the shell.
        if (path.contains("..") || !path.all { it.isLetterOrDigit() || it in "/._- " }) {
            return OrchResult.Ok(OrchReport(false, "", "the report path is not a plain path: $path"))
        }
        val text = exec(context, "cat ${shellQuote(path)} 2>/dev/null", REPORT_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the report could not be read")
        return if (text.exitCode == 0 && text.output.isNotBlank()) {
            OrchResult.Ok(OrchReport(true, text.output, null))
        } else {
            OrchResult.Ok(OrchReport(false, "", "report not written yet: $path"))
        }
    }

    /** Records the CI run id a `review` row must carry before `orch` accepts PASS (protocol §2). */
    suspend fun recordCi(context: Context, taskId: String, ciRunId: String): OrchResult<String> {
        val root = when (val probed = resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        if (!isSafeId(taskId)) return OrchResult.Refused("bad task id")
        val run = ciRunId.trim()
        if (run.isEmpty()) return OrchResult.Ok("")
        val command = "python3 \"${root.orchCli}\" ci \"$taskId\" --run ${shellQuote(run)}"
        val result = exec(context, command, VERDICT_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the ci command could not be started")
        if (result.exitCode == TIMEOUT_EXIT || result.exitCode == MISSING_EXIT) {
            return OrchResult.Unavailable("orch ci could not run (exit ${result.exitCode}): ${result.output.take(200)}")
        }
        if (result.exitCode != 0) {
            return OrchResult.Refused(result.output.ifBlank { "orch ci exited ${result.exitCode}" })
        }
        return OrchResult.Ok(result.output.trim())
    }

    /**
     * `orch retry <id>`: failed -> queued, the transition protocol 1.2 lets the lead make.
     *
     * The CLI clears the run's evidence and increments retryCount; nothing is invented here, and a
     * task in another state is refused by the CLI with exit 5, which surfaces as [OrchResult.Refused].
     */
    suspend fun retry(context: Context, taskId: String): OrchResult<String> {
        val root = when (val probed = resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        if (!isSafeId(taskId)) return OrchResult.Refused("bad task id")
        val result = exec(context, "python3 \"${root.orchCli}\" retry \"$taskId\"", VERDICT_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the retry command could not be started")
        if (result.exitCode == TIMEOUT_EXIT || result.exitCode == MISSING_EXIT) {
            return OrchResult.Unavailable("orch retry could not run (exit ${result.exitCode}): ${result.output.take(200)}")
        }
        val headline = result.output.trim().lineSequence().lastOrNull { it.isNotBlank() }.orEmpty()
        if (result.exitCode == 0) return OrchResult.Ok(headline.ifBlank { "requeued" })
        return OrchResult.Refused(headline.ifBlank { "orch retry exited ${result.exitCode}" })
    }

    /**
     * `orch verdict <id> --verdict PASS|FAIL --reason …`.
     *
     * PASS is refused by `orch` itself (exit 4) when the record has no `ciRunId`; the screen disables the button
     * for the same rule so the user is not sent into a refusal they cannot fix from the phone.
     */
    suspend fun verdict(
        context: Context,
        taskId: String,
        verdict: String,
        reason: String
    ): OrchResult<String> {
        val root = when (val probed = resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        if (!isSafeId(taskId)) return OrchResult.Refused("bad task id")
        val decision = verdict.trim().uppercase()
        if (decision != "PASS" && decision != "FAIL") return OrchResult.Refused("verdict must be PASS or FAIL")
        val typed = reason.trim().replace("\n", " ")
        if (decision == "FAIL" && typed.isEmpty()) return OrchResult.Refused("FAIL needs a reason")

        val command = buildString {
            append("python3 \"${root.orchCli}\" verdict \"$taskId\" --verdict $decision")
            append(" --reason ")
            append(shellQuote(typed.ifEmpty { "PASS from the phone" }))
        }
        val result = exec(context, command, VERDICT_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the verdict command could not be started")
        if (result.exitCode == TIMEOUT_EXIT || result.exitCode == MISSING_EXIT) {
            return OrchResult.Unavailable("orch verdict could not run (exit ${result.exitCode}): ${result.output.take(200)}")
        }
        val headline = result.output.trim().lineSequence().lastOrNull { it.isNotBlank() }.orEmpty()
        if (result.exitCode == 0) {
            return OrchResult.Ok(headline.ifBlank { "$decision recorded" })
        }
        return OrchResult.Refused(headline.ifBlank { "orch verdict exited ${result.exitCode}" })
    }

    internal suspend fun exec(
        context: Context,
        command: String,
        timeoutSeconds: Long,
        customEnv: Map<String, String>? = null
    ): com.example.gemini.data.local.LocalCommandResult? = runCatching {
        LocalEnvironmentManager.executeCommand(
            command = command,
            context = context,
            // The published copy derives its workspace from its own __file__, so normally nothing is
            // passed in. A caller that needs ORCH_* (the runner) supplies it explicitly.
            customEnv = customEnv,
            timeoutSeconds = timeoutSeconds
        )
    }.onFailure { Log.w(TAG, "command failed: ${it.message}") }.getOrNull()

    /** The first `{` to the last `}` of the output: stderr is merged into stdout, so the JSON is not line one. */
    internal fun jsonObjectOf(output: String): JSONObject? {
        val start = output.indexOf('{')
        val end = output.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(output.substring(start, end + 1)) }.getOrNull()
    }

    /** A UUID task id and nothing else: no shell metacharacter ever reaches the command line. */
    internal fun isSafeId(id: String): Boolean =
        id.isNotBlank() && id.length <= 64 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    /** Single-quoted for the shell, with the one quote that needs escaping escaped. */
    internal fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
