package com.example.gemini.data.orch

import android.content.Context
import android.util.Log
import com.example.gemini.data.local.LocalEnvironmentManager

/** One completed CLI call: the exit code is data, not an exception. */
data class OrchExec(val exitCode: Int, val output: String, val durationMs: Long, val command: String)

/** What this environment can actually do; the panel disables verbs instead of failing them later. */
data class OrchEnv(
    val orchCli: String,
    val baseDir: String,
    val workspace: String,
    val home: String,
    val repo: String,
    val wtRoot: String,
    val config: String,
    val python: String,
    val git: String,
    val gh: String,
    val timeout: String,
    val repoReady: Boolean,
    val termux: Boolean
) {
    val runner: String get() = "$baseDir/orch-runner"
    val roster: String get() = "$baseDir/orch-roster"
    val baseReady: Boolean get() = orchCli.isNotBlank()

    /** git verbs must use this checkout, even when the default ~/dev/antigem is an unrelated folder. */
    fun gitEnv(): Map<String, String> = mapOf(
        "ORCH_REPO" to repo,
        "ORCH_WT_ROOT" to wtRoot
    )
}

/**
 * The shell half of the orchestrator: argv-only command construction, a `timeout` wrapper because
 * [LocalEnvironmentManager.executeCommand] drains stdout before its own deadline, and a probe that
 * says which verbs can run here.
 *
 * No user text is ever concatenated into a shell string: every token goes through the one
 * single-quote function, ids are validated first, and enums are chosen from fixed lists in the UI.
 */
object OrchCli {
    private const val TAG = "OrchCli"
    private const val REPO_URL = "https://github.com/Davinci198/antigem-0.git"

    suspend fun env(context: Context): OrchResult<OrchEnv> {
        val root = when (val probed = OrchTaskRepository.resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        val base = root.orchCli.substringBeforeLast('/')
        val requested = OrchRepoPreference.get(context)
        val command = buildString {
            append("printf 'HOME %s\\n' \"\$HOME\"\n")
            append("printf 'PY %s\\n' \"\$(command -v python3 2>/dev/null)\"\n")
            append("printf 'GIT %s\\n' \"\$(command -v git 2>/dev/null)\"\n")
            append("printf 'GH %s\\n' \"\$(command -v gh 2>/dev/null)\"\n")
            append("printf 'TIMEOUT %s\\n' \"\$(command -v timeout 2>/dev/null)\"\n")
            if (requested.isNotBlank() && OrchRepoPreference.valid(requested)) {
                append("repo=")
                append(OrchTaskRepository.shellQuote(requested))
                append("\n")
            } else {
                append("repo=\"\$HOME/dev/antigem\"\n")
                append("if [ -e \"\$repo\" ] && [ ! -d \"\$repo/.git\" ] && [ -n \"\$(ls -A \"\$repo\" 2>/dev/null)\" ]; then repo=\"\$HOME/dev/antigem-repo\"; fi\n")
            }
            append("if [ -d \"\$repo/.git\" ]; then printf 'REPO yes\\n'; else printf 'REPO no\\n'; fi\n")
            append("printf 'REPOPATH %s\\n' \"\$repo\"\n")
            append("cfg=\"\"\n")
            append("for p in /root/.antigem_bridge/opencode/opencode.json /root/.config/opencode/opencode.json \"\$HOME/.config/opencode/opencode.json\"; do\n")
            append("  if [ -f \"\$p\" ]; then cfg=\"\$p\"; break; fi\n")
            append("done\n")
            append("printf 'CFG %s\\n' \"\$cfg\"\n")
        }
        val result = runCatching {
            OrchTaskRepository.exec(context, command, 25L)
        }.getOrElse { return OrchResult.Unavailable(it.message ?: it.javaClass.simpleName) }
            ?: return OrchResult.Unavailable("the environment probe could not be started")
        val values = result.output.lines().mapNotNull { line ->
            val index = line.indexOf(' ')
            if (index <= 0) null else line.substring(0, index) to line.substring(index + 1).trim()
        }.toMap()
        val home = values["HOME"].orEmpty()
        return OrchResult.Ok(
            OrchEnv(
                orchCli = root.orchCli,
                baseDir = base,
                workspace = "$base/workspace",
                home = home,
                repo = values["REPOPATH"]?.takeIf { it.isNotBlank() } ?: "$home/dev/antigem",
                wtRoot = "$home/dev/wt",
                config = values["CFG"].orEmpty(),
                python = values["PY"].orEmpty(),
                git = values["GIT"].orEmpty(),
                gh = values["GH"].orEmpty(),
                timeout = values["TIMEOUT"].orEmpty(),
                repoReady = values["REPO"] == "yes",
                termux = LocalEnvironmentManager.isTermuxPackage(context)
            )
        )
    }

    /** Run `orch` with an argv. Flags and values are separate tokens; every token is quoted. */
    suspend fun orch(
        context: Context,
        args: List<String>,
        timeoutSeconds: Long,
        env: Map<String, String> = emptyMap()
    ): OrchResult<OrchExec> = runPython(context, "orch", args, timeoutSeconds, env)

    /** Run a sibling Python tool (`orch-roster`, `orch-runner`) the same way. */
    suspend fun tool(
        context: Context,
        tool: String,
        args: List<String>,
        timeoutSeconds: Long,
        env: Map<String, String> = emptyMap()
    ): OrchResult<OrchExec> = runPython(context, tool, args, timeoutSeconds, env)

    private suspend fun runPython(
        context: Context,
        tool: String,
        args: List<String>,
        timeoutSeconds: Long,
        env: Map<String, String>
    ): OrchResult<OrchExec> {
        val root = when (val probed = OrchTaskRepository.resolveRoot(context)) {
            is OrchResult.Ok -> probed.value
            is OrchResult.Refused -> return OrchResult.Unavailable(probed.message)
            is OrchResult.Unavailable -> return probed
        }
        val base = root.orchCli.substringBeforeLast('/')
        val path = if (tool == "orch") root.orchCli else "$base/$tool"
        val python = if (tool == "orch") root.orchCli else path
        val script = if (tool == "orch") path else python
        val argv = if (tool == "orch") args else args
        val command = buildString {
            append("timeout -k 5 ")
            append(timeoutSeconds)
            append("s python3 ")
            append(OrchTaskRepository.shellQuote(script))
            for (arg in argv) {
                append(' ')
                append(OrchTaskRepository.shellQuote(arg))
            }
        }
        val result = runCatching {
            OrchTaskRepository.exec(context, command, timeoutSeconds + 10, env)
        }.onFailure { Log.w(TAG, "cannot run $tool: ${it.message}") }
            .getOrElse { return OrchResult.Unavailable(it.message ?: it.javaClass.simpleName) }
            ?: return OrchResult.Unavailable("$tool could not be started")
        return OrchResult.Ok(OrchExec(result.exitCode, result.output, result.durationMs, command))
    }

    /** Git checkouts under ~/dev, so the panel can offer the folder the user actually keeps. */
    suspend fun repoCandidates(context: Context): OrchResult<List<String>> {
        val command = "find \"\$HOME/dev\" -maxdepth 4 -type d -name .git 2>/dev/null | " +
            "sed 's#/.git$##' | sort | head -50"
        val result = runCatching {
            OrchTaskRepository.exec(context, command, 30L)
        }.getOrElse { return OrchResult.Unavailable(it.message ?: it.javaClass.simpleName) }
            ?: return OrchResult.Unavailable("the checkout list could not be read")
        return OrchResult.Ok(result.output.lines().map { it.trim() }.filter { it.isNotBlank() }.distinct())
    }

    /**
     * A container that has no checkout cannot claim, finish, merge or harvest. The panel offers
     * this explicit clone instead of silently presenting commands that would fail.
     */
    suspend fun prepareRepo(context: Context, env: OrchEnv): OrchResult<OrchExec> {
        if (env.repoReady) return OrchResult.Ok(OrchExec(0, "repository already present: ${env.repo}", 0L, ""))
        val quoted = OrchTaskRepository.shellQuote(env.repo)
        val check = runCatching {
            OrchTaskRepository.exec(
                context,
                "if [ -e $quoted ] && [ ! -d $quoted/.git ] && [ -n \"\$(ls -A $quoted 2>/dev/null)\" ]; then echo BLOCKED; else echo OK; fi",
                20L
            )
        }.getOrNull()
        if (check?.output?.contains("BLOCKED") == true) {
            return OrchResult.Refused(
                "${env.repo} exists and is not a git repository. Choose a folder that contains .git, " +
                    "or an empty/new path for a fresh clone."
            )
        }
        val script = buildString {
            append("set -e\n")
            append("mkdir -p ")
            append(OrchTaskRepository.shellQuote(env.repo.substringBeforeLast('/')))
            append("\n")
            append("mkdir -p ")
            append(OrchTaskRepository.shellQuote(env.wtRoot))
            append("\nif [ ! -d ")
            append(OrchTaskRepository.shellQuote("${env.repo}/.git"))
            append(" ]; then git clone --depth 1 ")
            append(OrchTaskRepository.shellQuote(REPO_URL))
            append(' ')
            append(OrchTaskRepository.shellQuote(env.repo))
            append("; fi\n")
            append("git -C ")
            append(OrchTaskRepository.shellQuote(env.repo))
            append(" config user.email orch@localhost\n")
            append("git -C ")
            append(OrchTaskRepository.shellQuote(env.repo))
            append(" config user.name orch\n")
            append("git -C ")
            append(OrchTaskRepository.shellQuote(env.repo))
            append(" rev-parse --short HEAD\n")
        }
        val result = runCatching {
            OrchTaskRepository.exec(context, script, 900L)
        }.getOrElse { return OrchResult.Unavailable(it.message ?: it.javaClass.simpleName) }
            ?: return OrchResult.Unavailable("git could not be started")
        return OrchResult.Ok(OrchExec(result.exitCode, result.output, result.durationMs, "git clone"))
    }

    /** Publish the CLI tools from the Termux checkout to /sdcard (what the panel executes). */
    suspend fun syncTools(context: Context, env: OrchEnv): OrchResult<OrchExec> {
        if (!env.termux) return OrchResult.Refused("the checkout lives in Termux; run orch-sync there")
        val script = "${env.repo}/tools/orchestrator/orch-sync"
        val command = "sh ${OrchTaskRepository.shellQuote(script)}"
        val result = runCatching {
            OrchTaskRepository.exec(context, command, 120L)
        }.getOrElse { return OrchResult.Unavailable(it.message ?: it.javaClass.simpleName) }
            ?: return OrchResult.Unavailable("orch-sync could not be started")
        return OrchResult.Ok(OrchExec(result.exitCode, result.output, result.durationMs, command))
    }

    /**
     * Install stable `orch`, `orch-roster` and `orch-runner` commands in the container's PATH.
     * The binaries are copied to /usr/local/lib, so deleting the published /sdcard copy does not
     * break them; the wrappers keep the shared workspace and the chosen checkout.
     */
    suspend fun installCli(context: Context, env: OrchEnv): OrchResult<OrchExec> {
        val lib = if (env.termux) "${env.home}/.local/lib/antigem-orch" else "/usr/local/lib/antigem-orch"
        val bin = if (env.termux) "${env.home}/.local/bin" else "/usr/local/bin"
        val q = OrchTaskRepository::shellQuote
        val source = env.baseDir
        val wrapper = """
            #!/bin/sh
            LIB=${'$'}(CDPATH= cd -- "${'$'}(dirname -- "${'$'}0")/../lib/antigem-orch" && pwd)
            [ -f ${q(env.workspace)}/repo.env ] && . ${q(env.workspace)}/repo.env
            export ORCH_WORKSPACE=${q(env.workspace)}
            export ORCH="${'$'}LIB/orch"
            if [ "${'$'}(basename -- "${'$'}0")" = "orch-roster" ] && [ -f /root/.antigem_bridge/opencode/opencode.json ]; then
              export ORCH_ROSTER_CONFIG=/root/.antigem_bridge/opencode/opencode.json
            fi
            exec python3 "${'$'}LIB/${'$'}(basename -- "${'$'}0")" "${'$'}@"
        """.trimIndent()
        val script = buildString {
            append("set -e\n")
            append("mkdir -p "); append(q(lib)); append(' '); append(q(bin)); append("\n")
            listOf("orch", "orch-roster", "orch-runner").forEach { tool ->
                append("cp "); append(q("$source/$tool")); append(' '); append(q("$lib/$tool")); append("\n")
            }
            append("chmod 755 "); append(q(lib)); append("/*\n")
            append("cat > "); append(q("$bin/orch")); append(" <<'ANTIGEM_ORCH_WRAPPER'\n")
            append(wrapper); append("\nANTIGEM_ORCH_WRAPPER\n")
            append("cp "); append(q("$bin/orch")); append(' '); append(q("$bin/orch-roster")); append("\n")
            append("cp "); append(q("$bin/orch")); append(' '); append(q("$bin/orch-runner")); append("\n")
            append("chmod 755 "); append(q("$bin")); append("/orch "); append(q("$bin")); append("/orch-roster "); append(q("$bin")); append("/orch-runner\n")
            append("mkdir -p "); append(q(env.workspace)); append("\n")
            append("printf \"ORCH_REPO=%s\\nORCH_WT_ROOT=%s\\n\" ")
            append(q(env.repo)); append(' '); append(q(env.wtRoot))
            append(" > "); append(q("${env.workspace}/repo.env")); append("\n")
            append(q("$bin/orch")); append(" board --json >/dev/null\n")
            append("command -v orch || true\n")
        }
        val result = runCatching {
            OrchTaskRepository.exec(context, script, 120L)
        }.getOrElse { return OrchResult.Unavailable(it.message ?: it.javaClass.simpleName) }
            ?: return OrchResult.Unavailable("the CLI installer could not be started")
        return OrchResult.Ok(OrchExec(result.exitCode, result.output, result.durationMs, "install-cli"))
    }

    /** Write a report with base64 so no quote, newline or `$` in the model's text reaches the shell. */
    suspend fun writeReport(context: Context, path: String, text: String): OrchResult<String> {
        val safe = path.startsWith("/sdcard/AntiGem/orch/workspace/reports/") && !path.contains("..")
        if (!safe) return OrchResult.Refused("the report path must be under the shared reports directory")
        val encoded = android.util.Base64.encodeToString(text.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val script = "mkdir -p ${OrchTaskRepository.shellQuote(path.substringBeforeLast('/'))} && " +
            "printf %s ${OrchTaskRepository.shellQuote(encoded)} | base64 -d > ${OrchTaskRepository.shellQuote(path)}"
        val result = runCatching {
            OrchTaskRepository.exec(context, script, 30L)
        }.getOrElse { return OrchResult.Unavailable(it.message ?: it.javaClass.simpleName) }
            ?: return OrchResult.Unavailable("the report could not be written")
        return if (result.exitCode == 0) OrchResult.Ok("report written: $path") else OrchResult.Refused(result.output)
    }

    /** The task record as JSON, for the worktree/report fields the board row does not carry. */
    suspend fun show(context: Context, taskId: String, env: OrchEnv? = null): OrchResult<org.json.JSONObject> {
        if (!OrchTaskRepository.isSafeId(taskId)) return OrchResult.Refused("bad task id")
        return when (val result = orch(context, listOf("show", taskId), 30L, env?.gitEnv().orEmpty())) {
            is OrchResult.Ok -> {
                val parsed = OrchTaskRepository.jsonObjectOf(result.value.output)
                if (parsed == null) OrchResult.Refused("orch show printed no JSON")
                else OrchResult.Ok(parsed)
            }
            is OrchResult.Refused -> result
            is OrchResult.Unavailable -> result
        }
    }
}
