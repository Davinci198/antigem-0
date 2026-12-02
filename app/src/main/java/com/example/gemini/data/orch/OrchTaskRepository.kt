package com.example.gemini.data.orch

import android.content.Context
import android.util.Log
import com.example.gemini.data.local.LocalEnvironmentManager
import org.json.JSONObject

/** The report answer from `bin/orch-mobile.mjs report <id>`. */
data class OrchReport(val ok: Boolean, val markdown: String, val error: String?)

/** The outcome of one CLI call: an answer, a protocol refusal, or an environment that cannot run the CLI at all. */
sealed class OrchResult<out T> {
    data class Ok<T>(val value: T) : OrchResult<T>()

    /** `orch` answered and refused (exit 2/3/4/5). A normal result, not an error state. */
    data class Refused(val message: String) : OrchResult<Nothing>()

    /** The exec path itself is missing: no node, no plugin checkout, no `workspace/tasks`. Never faked. */
    data class Unavailable(val reason: String) : OrchResult<Nothing>()
}

/**
 * The phone half's data source, driven through the app's existing command environment.
 *
 * There is no second server and no daemon: every call runs
 * `node <dev>/dsh-orch-plugin/bin/orch-mobile.mjs …` through
 * [LocalEnvironmentManager.executeCommand], which is the path MainActivity and AdbConnectManager already use for
 * shell commands in this app (host shell for the `com.termux` flavor, the Ubuntu guest for `com.antigem`).
 * State is re-read from the task JSON under `workspace/tasks` on every call, so a task whose process died stays on
 * the board.
 *
 * The CLI is found by probing, not guessing: the app's command environment has its own HOME, so the orchestrator
 * checkout has to live where that environment can see it. When no candidate has both the plugin and the tasks
 * directory, the repository says exactly what it tried and [Unavailable] is returned; nothing is invented.
 */
object OrchTaskRepository {
    private const val TAG = "OrchTasks"
    private const val PROBE_TIMEOUT_SECONDS = 25L
    private const val BOARD_TIMEOUT_SECONDS = 40L
    private const val VERDICT_TIMEOUT_SECONDS = 90L
    private const val REPORT_TIMEOUT_SECONDS = 40L

    /** A probed dev root plus the node binary it will be run with. */
    data class OrchRoot(val devDir: String, val node: String) {
        val pluginCli: String get() = "$devDir/dsh-orch-plugin/bin/orch-mobile.mjs"
        val tasksDir: String get() = "$devDir/orchestrator/workspace/tasks"
        val orchCli: String get() = "$devDir/orchestrator/orch"
    }

    @Volatile private var probed = false
    @Volatile private var cachedRoot: OrchRoot? = null
    @Volatile private var probeFailure: String = ""

    /** Forget the probe: used by the screen's Refresh so a newly cloned checkout is picked up. */
    fun invalidate() {
        probed = false
        cachedRoot = null
        probeFailure = ""
    }

    /**
     * The `dev` directories that can hold both checkouts, in the order the app tries them.
     *
     * - the app's own home (`…/files/home/dev`, the host-shell HOME of this app's prefix);
     * - `/root/workspace/dev`, which is that same directory inside the Ubuntu guest (the guest binds it there);
     * - `/root/dev`, the guest's own home;
     * - `/data/data/com.termux/files/home/dev`, the real Termux home, which is this app's own home on the
     *   `com.termux` flavor and therefore only visible from the host shell of that flavor.
     */
    private fun candidateDevDirs(context: Context): List<String> {
        val appHome = runCatching { LocalEnvironmentManager.getHomeDir(context).absolutePath }.getOrDefault("")
        return listOf(
            if (appHome.isBlank()) "" else "$appHome/dev",
            "/root/workspace/dev",
            "/root/dev",
            "/data/data/com.termux/files/home/dev"
        ).filter { it.isNotBlank() }.distinct()
    }

    private suspend fun resolveRoot(context: Context): OrchResult<OrchRoot> {
        cachedRoot?.let { return OrchResult.Ok(it) }
        if (probed) return OrchResult.Unavailable(probeFailure)
        val dirs = candidateDevDirs(context)
        // sh-only: find node, then the first dev dir holding both checkouts. Nothing is written.
        val quoted = dirs.joinToString(" ") { "\"$it\"" }
        val command = buildString {
            append("node_bin=\"\$(command -v node 2>/dev/null)\"\n")
            append("for base in $quoted; do\n")
            append("  if [ -f \"\$base/dsh-orch-plugin/bin/orch-mobile.mjs\" ] && [ -d \"\$base/orchestrator/workspace/tasks\" ]; then\n")
            append("    printf 'FOUND %s\\n' \"\$base\"\n")
            append("    printf 'NODE %s\\n' \"\$node_bin\"\n")
            append("    exit 0\n")
            append("  fi\n")
            append("done\n")
            append("printf 'MISSING\\n'\n")
            append("printf 'NODE %s\\n' \"\$node_bin\"\n")
        }
        val result = runCatching {
            LocalEnvironmentManager.executeCommand(
                command = command,
                context = context,
                timeoutSeconds = PROBE_TIMEOUT_SECONDS
            )
        }.getOrElse { error ->
            probed = true
            probeFailure = error.message ?: error.javaClass.simpleName
            return OrchResult.Unavailable(probeFailure)
        }
        val lines = result.output.lines().map { it.trim() }
        val found = lines.firstOrNull { it.startsWith("FOUND ") }?.removePrefix("FOUND ")?.trim()
        val node = lines.firstOrNull { it.startsWith("NODE ") }?.removePrefix("NODE ")?.trim().orEmpty()
        if (result.exitCode != 0 || found.isNullOrBlank()) {
            probed = true
            probeFailure = buildString {
                append("no checkout with dsh-orch-plugin/bin/orch-mobile.mjs and orchestrator/workspace/tasks; tried ")
                append(dirs.joinToString(", "))
                append(if (node.isBlank()) "; node is not on PATH in the app's shell" else "; node is $node")
            }
            Log.i(TAG, "orchestrator not reachable: $probeFailure")
            return OrchResult.Unavailable(probeFailure)
        }
        if (node.isBlank()) {
            probed = true
            probeFailure = "the checkout is at $found but node is not on PATH in the app's shell"
            return OrchResult.Unavailable(probeFailure)
        }
        val root = OrchRoot(found, node)
        probed = true
        cachedRoot = root
        Log.i(TAG, "orchestrator via ${root.pluginCli} (node $node)")
        return OrchResult.Ok(root)
    }

    /** The board: one fresh JSON document per call. The model and its parser live in [OrchTaskBoard]. */
    suspend fun board(context: Context): OrchResult<OrchTaskBoard> {
        val root = when (val probed = resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        val command = "\"${root.node}\" \"${root.pluginCli}\" board"
        val result = exec(context, root, command, BOARD_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the board command could not be started")
        if (result.exitCode != 0) {
            return OrchResult.Refused(result.output.ifBlank { "orch board exited ${result.exitCode}" })
        }
        val json = jsonObjectOf(result.output)
            ?: return OrchResult.Refused("orch board printed no JSON: ${result.output.take(200)}")
        return OrchResult.Ok(OrchTaskBoardParser.parse(json))
    }

    /** `bin/orch-mobile.mjs report <id>`: the written report, or an honest "not written yet". */
    suspend fun report(context: Context, taskId: String): OrchResult<OrchReport> {
        val root = when (val probed = resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        if (!isSafeId(taskId)) return OrchResult.Refused("bad task id")
        val command = "\"${root.node}\" \"${root.pluginCli}\" report \"$taskId\""
        val result = exec(context, root, command, REPORT_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the report command could not be started")
        val json = jsonObjectOf(result.output)
            ?: return OrchResult.Refused(result.output.ifBlank { "orch report exited ${result.exitCode}" })
        val ok = json.optBoolean("ok", false)
        val error = json.optString("error").takeIf { it.isNotBlank() }
        return OrchResult.Ok(OrchReport(ok, json.optString("markdown"), error))
    }

    /**
     * `bin/orch-mobile.mjs verdict <id> PASS|FAIL [reason]`.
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
        val typed = reason.trim().replace("\"", "'").replace("\n", " ")
        if (decision == "FAIL" && typed.isEmpty()) {
            return OrchResult.Refused("FAIL needs a reason")
        }
        val command = buildString {
            append("\"${root.node}\" \"${root.pluginCli}\" verdict \"$taskId\" $decision")
            if (typed.isNotEmpty()) append(" \"$typed\"")
        }
        val result = exec(context, root, command, VERDICT_TIMEOUT_SECONDS)
            ?: return OrchResult.Unavailable("the verdict command could not be started")
        val json = jsonObjectOf(result.output)
        val ok = json?.optBoolean("ok", false) ?: false
        // `headline` is the CLI's one-line answer ("unknown task: … (rule: …)"); `summary` is its longer form.
        val headline = json?.optString("headline").orEmpty()
            .ifBlank { json?.optString("summary").orEmpty() }
            .ifBlank { result.output.trim() }
        if (result.exitCode == 0 && ok) return OrchResult.Ok(headline)
        return OrchResult.Refused(headline)
    }

    private suspend fun exec(
        context: Context,
        root: OrchRoot,
        command: String,
        timeoutSeconds: Long
    ): com.example.gemini.data.local.LocalCommandResult? = runCatching {
        LocalEnvironmentManager.executeCommand(
            command = command,
            context = context,
            customEnv = mapOf(
                // The CLI re-reads these every call; both are documented overrides of the plugin default
                // ($HOME/dev/orchestrator/workspace/tasks and $HOME/dev/orchestrator/orch).
                "DSH_ORCH_TASKS" to root.tasksDir,
                "DSH_ORCH_PATH" to root.orchCli
            ),
            timeoutSeconds = timeoutSeconds
        )
    }.onFailure { Log.w(TAG, "command failed: ${it.message}") }.getOrNull()

    /** The first `{` to the last `}` of the output: stderr is merged into stdout, so the JSON is not line one. */
    private fun jsonObjectOf(output: String): JSONObject? {
        val start = output.indexOf('{')
        val end = output.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(output.substring(start, end + 1)) }.getOrNull()
    }

    /** A UUID v4 task id and nothing else: no shell metacharacter ever reaches the command line. */
    private fun isSafeId(id: String): Boolean =
        id.isNotBlank() && id.length <= 64 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }
}
