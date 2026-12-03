package com.example.gemini.data.orch

import android.content.Context
import org.json.JSONObject

/** One agent as the published roster carries it; `overridden` means the model came from the app. */
data class RosterAgent(
    val name: String,
    val model: String,
    val description: String,
    val promptSha: String,
    val overridden: Boolean
)

data class RosterProvider(val id: String, val name: String, val models: List<String>)

data class OrchRoster(
    val digest: String,
    val generatedAt: Long,
    val agents: List<RosterAgent>,
    val providers: List<RosterProvider>,
    val overrides: Map<String, String>
) {
    /** Every model the picker can suggest: provider catalogues, current agent models, overrides. */
    val modelSuggestions: List<String>
        get() = (providers.flatMap { it.models } + agents.map { it.model } + overrides.values)
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
}

/**
 * The roster half: read the published document, change one model, apply it to the container and
 * prove parity. The digest is never recomputed here; `orch-roster --set-model --published` does it
 * with the one canonical implementation in Python, so the app cannot invent a second one.
 */
object OrchRosterRepository {
    suspend fun read(context: Context, env: OrchEnv): OrchResult<OrchRoster> {
        val path = "${env.baseDir}/roster/roster.json"
        val result = runCatching {
            OrchTaskRepository.exec(context, "cat ${OrchTaskRepository.shellQuote(path)} 2>/dev/null", 30L)
        }.getOrElse { return OrchResult.Unavailable(it.message ?: it.javaClass.simpleName) }
            ?: return OrchResult.Unavailable("the published roster could not be read")
        if (result.exitCode != 0 || result.output.isBlank()) {
            return OrchResult.Refused("no published roster at $path; run orch-roster in Termux")
        }
        val json = OrchTaskRepository.jsonObjectOf(result.output)
            ?: return OrchResult.Refused("the published roster is not JSON")
        val overrides = readOverrides(context, env)
        return runCatching { OrchResult.Ok(parse(json, overrides)) }
            .getOrElse { OrchResult.Refused("the published roster could not be parsed: ${it.message}") }
    }

    private suspend fun readOverrides(context: Context, env: OrchEnv): Map<String, String> {
        val path = "${env.baseDir}/roster/models.local.json"
        val result = runCatching {
            OrchTaskRepository.exec(context, "cat ${OrchTaskRepository.shellQuote(path)} 2>/dev/null", 20L)
        }.getOrNull() ?: return emptyMap()
        if (result.exitCode != 0 || result.output.isBlank()) return emptyMap()
        val json = runCatching { JSONObject(result.output) }.getOrNull() ?: return emptyMap()
        return json.keys().asSequence().associateWith { json.optString(it) }.filterValues { it.isNotBlank() }
    }

    private fun parse(json: JSONObject, overrides: Map<String, String>): OrchRoster {
        val agents = mutableListOf<RosterAgent>()
        val array = json.optJSONArray("agents") ?: org.json.JSONArray()
        for (index in 0 until array.length()) {
            val agent = array.optJSONObject(index) ?: continue
            val name = agent.optString("name")
            if (name.isBlank()) continue
            agents += RosterAgent(
                name = name,
                model = agent.optString("model"),
                description = agent.optString("description"),
                promptSha = agent.optString("promptSha"),
                overridden = overrides.containsKey(name)
            )
        }
        val providers = mutableListOf<RosterProvider>()
        val providerArray = json.optJSONArray("providers") ?: org.json.JSONArray()
        for (index in 0 until providerArray.length()) {
            val provider = providerArray.optJSONObject(index) ?: continue
            val models = mutableListOf<String>()
            val modelArray = provider.optJSONArray("models") ?: org.json.JSONArray()
            for (modelIndex in 0 until modelArray.length()) {
                val model = modelArray.optString(modelIndex)
                if (model.isNotBlank()) models += model
            }
            providers += RosterProvider(
                id = provider.optString("id"),
                name = provider.optString("name").ifBlank { provider.optString("id") },
                models = models
            )
        }
        return OrchRoster(
            digest = json.optString("digest"),
            generatedAt = json.optLong("generatedAt", 0L),
            agents = agents.sortedBy { it.name },
            providers = providers.sortedBy { it.id },
            overrides = overrides
        )
    }

    /**
     * Change one agent's model. In Termux this edits the source config and republishes; in the
     * container it edits the published roster (digest recomputed by Python), writes an override and
     * applies it to the container config. Both print the tool's own output.
     */
    suspend fun setModel(context: Context, env: OrchEnv, name: String, model: String): OrchResult<String> {
        if (name.isBlank()) return OrchResult.Refused("choose an agent")
        val trimmed = model.trim()
        if (!Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._:/-]+$").matches(trimmed)) {
            return OrchResult.Refused("the model must look like provider/model")
        }
        val args = mutableListOf("--set-model", "$name=$trimmed")
        if (!env.termux) args += "--published"
        return when (val result = OrchCli.tool(context, "orch-roster", args, 120L)) {
            is OrchResult.Ok -> {
                if (result.value.exitCode != 0) {
                    return OrchResult.Refused(result.value.output.ifBlank { "orch-roster exited ${result.value.exitCode}" })
                }
                if (env.termux) {
                    OrchResult.Ok(result.value.output.trim() + "\n\nThe container applies this published roster separately.")
                } else {
                    apply(context, env, result.value.output)
                }
            }
            is OrchResult.Refused -> result
            is OrchResult.Unavailable -> result
        }
    }

    /** Apply the published roster to the container config, then prove the agent block matches. */
    suspend fun apply(context: Context, env: OrchEnv, prefix: String = ""): OrchResult<String> {
        if (env.termux) return OrchResult.Refused("the container config is not visible in Termux; run this in the app")
        if (env.config.isBlank()) return OrchResult.Refused("no OpenCode config found in the container")
        val output = StringBuilder(prefix.trim())
        val applied = OrchCli.tool(context, "orch-roster", listOf("--apply", env.config), 120L)
        val appliedValue = when (applied) {
            is OrchResult.Ok -> applied.value
            is OrchResult.Refused -> return applied
            is OrchResult.Unavailable -> return applied
        }
        if (output.isNotEmpty()) output.append('\n')
        output.append(appliedValue.output.trim())
        if (appliedValue.exitCode != 0) return OrchResult.Refused(output.toString())
        val verified = OrchCli.tool(context, "orch-roster", listOf("--verify-agents", env.config), 120L)
        val verifiedValue = when (verified) {
            is OrchResult.Ok -> verified.value
            is OrchResult.Refused -> return verified
            is OrchResult.Unavailable -> return verified
        }
        output.append('\n').append(verifiedValue.output.trim())
        return if (verifiedValue.exitCode == 0) OrchResult.Ok(output.toString())
        else OrchResult.Refused(output.toString())
    }

    /** Publish from the Termux source config; the container cannot do this, it only applies. */
    suspend fun publish(context: Context, env: OrchEnv): OrchResult<String> {
        if (!env.termux) return OrchResult.Refused("publishing reads the Termux config; run this in the Termux build")
        return when (val result = OrchCli.tool(context, "orch-roster", emptyList(), 120L)) {
            is OrchResult.Ok -> if (result.value.exitCode == 0) OrchResult.Ok(result.value.output.trim())
            else OrchResult.Refused(result.value.output.ifBlank { "orch-roster exited ${result.value.exitCode}" })
            is OrchResult.Refused -> result
            is OrchResult.Unavailable -> result
        }
    }

    /** Verify the agent block (container) or the source config against the published roster (Termux). */
    suspend fun verify(context: Context, env: OrchEnv): OrchResult<String> {
        val args = if (env.termux) listOf("--verify") else {
            if (env.config.isBlank()) return OrchResult.Refused("no OpenCode config found in the container")
            listOf("--verify-agents", env.config)
        }
        return when (val result = OrchCli.tool(context, "orch-roster", args, 120L)) {
            is OrchResult.Ok -> if (result.value.exitCode == 0) OrchResult.Ok(result.value.output.trim())
            else OrchResult.Refused(result.value.output.ifBlank { "orch-roster exited ${result.value.exitCode}" })
            is OrchResult.Refused -> result
            is OrchResult.Unavailable -> result
        }
    }
}
