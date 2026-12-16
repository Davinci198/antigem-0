package com.example.gemini.data.agent.dsh

import java.io.File

/**
 * The provider half of a DSH profile patch.
 *
 * The `web` profile is where a user adds providers (through DSH's own settings UI),
 * while the in-app chat boots the `sdk` profile. Without this step a fresh install
 * has an `sdk` profile that declares no provider at all, so every chat route fails
 * with an unknown provider even though the harness is configured correctly next door.
 *
 * Only missing providers are added, in place, and the rest of the file is left
 * byte-for-byte alone: this file belongs to DSH and to the user.
 */
internal object DshProfilePatch {

    private const val ENTRY_ID = "llm-pi-ai"
    private const val ENTRY_NAME = "@deepseek-ai/dsh-llm-pi-ai"

    /**
     * The patch entry that declares a provider DSH already knows: its adapter and endpoint come from the harness's own
     * table, so the entry only needs the name, the variable holding the key and — for the model in use — a completion
     * budget.
     *
     * [maxTokens] is not cosmetic: with it unset the harness reserves the model's whole context window for the
     * completion (262144 of 262144 for `minimaxai/minimax-m3.1-flash`), which leaves no room for the conversation and
     * makes compaction fail with "reserves ... leaving no message budget".
     */
    fun presetEntry(
        provider: String,
        apiKeyEnv: String,
        model: String? = null,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
        api: String? = null,
        baseUrl: String? = null,
    ): String =
        buildString {
            appendLine("- id: $ENTRY_ID")
            appendLine("  config:")
            appendLine("    providers:")
            appendLine("      $provider:")
            appendLine("        apiKeyEnv: $apiKeyEnv")
            // A provider the installed harness catalogue does not describe (anything the user added through the
            // harness' own Models page, e.g. a free-pi route) has to say which wire protocol it speaks, and where,
            // or the turn dies with 'needs an api; the installed catalog does not describe it'.
            if (!api.isNullOrBlank()) appendLine("        api: $api")
            if (!baseUrl.isNullOrBlank()) appendLine("        baseURL: ${yamlQuote(baseUrl)}")
            if (!model.isNullOrBlank()) {
                appendLine("        models:")
                appendLine("          - id: ${yamlQuote(model)}")
                appendLine("            maxTokens: $maxTokens")
            }
        }.trimEnd('\n')

    /** A completion budget small enough to leave a conversation in a 262k window and large enough to be useful. */
    const val DEFAULT_MAX_TOKENS = 8192

    /** Global max_tokens in upstream's bridge config (`config.go`), and DSH's own catalog default. */
    const val DEFAULT_GLOBAL_MAX_TOKENS = 32768

    /**
     * Bridge-config settings this fork can carry in the profile patch without a bridge endpoint.
     *
     * The patch is our own file: DSH warns and skips an entry whose id it does not know, so this block
     * is a durable local mirror, not a live override of `~/.local/share/dsh/config.json`. Applying it
     * in DSH/bridge semantics still needs `POST /api/dsh/config`, which our Go bridge does not serve.
     * The one field DSH itself understands is also written into `agent-default-model` via the route.
     */
    data class LocalSettings(
        val reasoningEffort: String = "",
        val maxTokens: Int = DEFAULT_GLOBAL_MAX_TOKENS,
        val keysSet: List<String> = emptyList(),
        val customKeyEnvs: Map<String, String> = emptyMap(),
        val modelTitles: Boolean = true,
        val idleStopMinutes: Int = 30,
        val web: Boolean = false,
        val webPort: Int = 0,
    )

    /** The app-owned settings entry, in the snake_case names upstream's bridge config uses. */
    fun settingsEntry(settings: LocalSettings): String = buildString {
        appendLine("- id: antigem-local-settings")
        appendLine("  config:")
        appendLine("    reasoning_effort: ${yamlQuote(settings.reasoningEffort)}")
        appendLine("    max_tokens: ${settings.maxTokens.coerceIn(1, 1_000_000)}")
        appendLine("    keys_set: [${settings.keysSet.filter { it.isNotBlank() }.joinToString(", ")}]")
        if (settings.customKeyEnvs.isEmpty()) {
            appendLine("    custom_key_envs: {}")
        } else {
            appendLine("    custom_key_envs:")
            settings.customKeyEnvs.forEach { (id, env) ->
                appendLine("      ${yamlQuote(id)}: ${yamlQuote(env)}")
            }
        }
        appendLine("    model_titles: ${settings.modelTitles}")
        appendLine("    idle_stop_minutes: ${settings.idleStopMinutes.coerceIn(0, 24 * 60)}")
        appendLine("    web: ${settings.web}")
        appendLine("    web_port: ${settings.webPort.coerceIn(0, 65535)}")
    }.trimEnd('\n')

    /**
     * [existing] plus the entry for a preset provider — or [existing] untouched when it already declares that
     * provider. Never returns a blank string for a non-blank input: blanking this file is how the declaration the
     * previous turn wrote gets lost again.
     */
    /**
     * The `sdk` profile patch for exactly one route, keeping the file's comment header.
     *
     * The sdk profile belongs to the app: the harness UI only ever writes the `web` one, and a chat runs one route at a
     * time. Rewriting it instead of appending is what keeps a provider declaration from an older build (one that named
     * a key variable but no api) from surviving and failing every turn with "needs an api".
     */
    fun rewriteFor(
        existing: String,
        provider: String,
        apiKeyEnv: String,
        model: String?,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
        api: String? = null,
        baseUrl: String? = null,
        mcpPort: Int? = null,
        deviceId: String? = null,
        bridgeKey: String? = null,
        enabledServers: Set<String>? = null,
        settings: LocalSettings? = null,
    ): String {
        val header = existing.lines().filter { it.trimStart().startsWith("#") }.joinToString("\n")
        val entry = presetEntry(provider, apiKeyEnv, model, maxTokens, api, baseUrl)
        val mcp = mcpClients(mcpPort, deviceId, bridgeKey, enabledServers)
        val local = settings?.let { settingsEntry(it) }.orEmpty()
        return listOf(header, entry, mcp, local).filter { it.isNotBlank() }.joinToString("\n") + "\n"
    }

    /**
     * The app's own MCP servers, handed to the harness session.
     *
     * Same rows the `dsh-plugins/dsh-antigem` bundle declares, written out here with the port and the device id the
     * app actually has: the bridge binds whatever port is free, and its `X-Device-Id` check compares against the value
     * only the app can read. Without a port the rows are skipped entirely, so a session started without the bridge
     * still boots.
     */
    fun mcpClients(
        port: Int?,
        deviceId: String?,
        bridgeKey: String? = null,
        enabledServers: Set<String>? = null,
    ): String {
        if (port == null || port <= 0) return ""
        val id = deviceId.orEmpty()
        val key = bridgeKey.orEmpty()
        // The plugin's own tools first: when something else fails, this is the one row that can still answer.
        val servers = listOf(
            Triple("antigem", "/antigem", 60_000),
            Triple("browser", "/browser", 120_000),
            Triple("terminal", "/terminal", 120_000),
            Triple("google_flow", "/google_flow", 180_000),
            Triple("custom_plugin_developer", "/extension_developer", 120_000),
            Triple("android_automation", "/android", 180_000),
            Triple("notes", "/notes", 120_000),
            Triple("theme", "/theme", 120_000),
        ).filter { enabledServers == null || it.first in enabledServers }
        return buildString {
            appendLine("- insert:")
            servers.forEach { (name, path, timeout) ->
                appendLine("    - id: antigem-mcp-${name.replace('_', '-')}")
                appendLine("      name: '@deepseek-ai/dsh-mcp-client'")
                appendLine("      config:")
                appendLine("        serverName: $name")
                appendLine("        transport: streamable-http")
                appendLine("        url: 'http://127.0.0.1:$port$path'")
                appendLine("        headers:")
                appendLine("          X-Device-Id: '$id'")
                // Dies with the process; the device id above is accepted only so older rows keep working.
                if (key.isNotBlank()) appendLine("          X-Bridge-Token: '$key'")
                appendLine("        toolCallTimeoutMs: $timeout")
                appendLine("        startupTimeoutMs: 15000")
                // One server failing to start must not take the session down with it.
                appendLine("        failOnStartupError: false")
            }
        }.trimEnd('\n')
    }

    /**
     * The same table in a patch that is already written: every `antigem-mcp-*` row is dropped and [rows] takes its place.
     *
     * Used by the Settings screen's rewrite action, where the provider entry above the rows must survive untouched — it
     * holds the route the user chose, which this function knows nothing about.
     */
    fun replaceMcpRows(existing: String, rows: String): String {
        val kept = mutableListOf<String>()
        val lines = existing.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.trimStart().startsWith("- id: antigem-mcp-")) {
                val indent = line.takeWhile { it == ' ' }.length
                i++
                while (i < lines.size) {
                    val next = lines[i]
                    if (next.isBlank()) { i++; continue }
                    if (next.takeWhile { it == ' ' }.length <= indent) break
                    i++
                }
                continue
            }
            kept += line
            i++
        }
        // An `- insert:` with nothing under it is what is left after the rows were cut; it is not valid on its own.
        while (kept.isNotEmpty() && kept.last().isBlank()) kept.removeAt(kept.size - 1)
        if (kept.isNotEmpty() && kept.last().trim() == "- insert:") kept.removeAt(kept.size - 1)
        // The file the page writes is a comment header plus an empty `[]` until something is added. Appending the
        // rows under that placeholder makes `[]` followed by a block item, which is not YAML at all - the harness
        // then dies with "end of the stream or a document separator is expected". Drop the placeholder whenever
        // real rows are about to be written.
        val head = kept.filterNot { it.trim() == "[]" }.joinToString("\n").trimEnd()
        return listOf(head, rows.trimEnd()).filter { it.isNotBlank() }.joinToString("\n\n") + "\n"
    }

    /**
     * Writes [rows] into [file] — a profile's own cordis.patch.yml — and returns whether the file changed.
     *
     * Called from two places: the chat session, when it rewrites the profile it owns, and the web server,
     * *before* the harness boots. The second call is the one that matters on a fresh install: the page's file
     * starts as a comment header and an empty `[]`, nothing has run the chat path yet, and rows appended under
     * that placeholder make the harness die at boot with "end of the stream or a document separator is expected".
     *
     * Blank [rows] (a bridge that is not listening) leaves the file alone rather than stripping the page's own
     * tools down to nothing, and a file that does not exist yet is left to whoever creates the profile.
     */
    fun applyRows(file: File, rows: String): Boolean {
        if (!file.isFile || rows.isBlank()) return false
        val raw = runCatching { file.readText() }.getOrNull() ?: return false
        val next = replaceMcpRows(raw, rows)
        val padded = if (next.endsWith("\n")) next else next + "\n"
        if (padded == raw) return false
        return runCatching { file.writeText(padded) }.isSuccess
    }

    fun ensurePreset(
        existing: String,
        provider: String,
        apiKeyEnv: String,
        model: String? = null,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
        api: String? = null,
        baseUrl: String? = null,
    ): String {
        if (provider.isBlank()) return existing
        val declared = DshConfigParser.llmProviders(existing).map { it.id }.toSet()
        if (provider in declared) return existing
        val entry = presetEntry(provider, apiKeyEnv, model, maxTokens, api, baseUrl)
        val cleaned = normalizePatch(existing)
        // The file DSH writes carries a comment header and an empty `[]` until something is added; appending below
        // that `[]` would produce a file with a flow array and a block item, which is not YAML at all.
        val body = cleaned.lines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n").trim()
        val header = cleaned.lines().filter { it.trimStart().startsWith("#") }.joinToString("\n")
        return when {
            body.isBlank() || body == "[]" -> listOf(header, entry).filter { it.isNotBlank() }.joinToString("\n")
            else -> cleaned.trimEnd() + "\n" + entry
        }
    }

    /**
     * Drops a lone `[]` placeholder that sits above real entries.
     *
     * An earlier build wrote the placeholder and then appended the entry under it, and `[]` followed by a block
     * sequence item does not parse. A file whose only content is the placeholder is left alone.
     */
    fun normalizePatch(existing: String): String {
        if (existing.lines().none { it.trimStart().startsWith("- id:") }) return existing
        return existing.lines().filterNot { it.trim() == "[]" }.joinToString("\n")
    }

    /** Config keys DSH 0.3 removed; a profile or home patch that still declares one fails config validation. */
    private val REMOVED_CONFIG_KEYS: Map<String, Set<String>> = mapOf(
        "agent-loop" to setOf("agents"),
        "tools" to setOf("mode", "maxParallelSubCalls"),
        "api-session-controller" to setOf("nativeOpen"),
    )

    private val PROFILE_PATCH_PATHS = listOf(
        "cordis.patch.yml",
        "profiles/web/cordis.patch.yml",
        "profiles/sdk/cordis.patch.yml",
    )

    /**
     * Removes config keys that DSH 0.3 rejects at boot from the loader entries in [existing].
     *
     * Mirrors DSH's desktop wrapper migration:
     *  - only top-level `- id: <id>` entries in [REMOVED_CONFIG_KEYS], never `insert` rows;
     *  - drops the listed keys from that entry's `config` map;
     *  - drops `config` when it becomes empty, and the whole entry when only `id`/`name` remain.
     *
     * Text-based and field-preserving on purpose: the user and DSH's own settings page share this file,
     * so untouched entries, comments and `!!js` tags stay byte-for-byte. Returns [existing] unchanged
     * when nothing matched.
     */
    fun migrateRemovedConfigKeys(existing: String): String {
        if (REMOVED_CONFIG_KEYS.keys.none { existing.contains(it) }) return existing
        val lines = existing.split("\n")
        val starts = lines.indices.filter { isTopLevelEntry(lines[it]) }
        if (starts.isEmpty()) return existing

        val out = mutableListOf<String>()
        out += lines.subList(0, starts.first())
        var changed = false
        for (index in starts.indices) {
            val start = starts[index]
            val end = if (index + 1 < starts.size) starts[index + 1] else lines.size
            val block = lines.subList(start, end)
            val migrated = migrateEntry(block)
            if (migrated != block) changed = true
            out += migrated
        }
        if (!changed) return existing

        // Dropping the only entry would leave an empty file, which DSH also rejects: a patch
        // must stay a top-level YAML array. Keep any comment header and add the `[]` placeholder.
        val hasContent = out.any { isContentLine(it) }
        if (!hasContent) {
            val lastComment = out.indexOfLast { it.trimStart().startsWith("#") }
            out.add(lastComment + 1, "[]")
        }
        return out.joinToString("\n")
    }

    /** Runs [migrateRemovedConfigKeys] on one file; true only when the file actually changed. */
    fun migrateRemovedConfigKeys(file: File): Boolean {
        if (!file.isFile) return false
        val before = runCatching { file.readText() }.getOrNull() ?: return false
        val after = migrateRemovedConfigKeys(before)
        if (after == before) return false
        return runCatching { file.writeText(after) }.isSuccess
    }

    /**
     * Migrates the home overlay and the `web`/`sdk` profile patches under [home] (`$DSH_HOME`).
     * Returns the relative paths that changed, so callers can log or decide whether to restart.
     */
    fun migrateRemovedConfigKeysInHome(home: File): List<String> =
        PROFILE_PATCH_PATHS.filter { relative ->
            val file = File(home, relative)
            val before = if (file.isFile) runCatching { file.readText() }.getOrNull() else null
            if (before == null) return@filter false
            val after = migrateRemovedConfigKeys(before)
            if (after == before) return@filter false
            runCatching { file.writeText(after) }.isSuccess
        }

    private fun migrateEntry(block: List<String>): List<String> {
        val propIndent = detectPropertyIndent(block)
        val props = parseEntryProperties(block, propIndent)
        if (props.isEmpty()) return block
        if (props.any { it.key == "insert" }) return block
        val id = props.firstOrNull { it.key == "id" }?.value?.let(::scalarValue) ?: return block
        val drop = REMOVED_CONFIG_KEYS[id] ?: return block
        val config = props.firstOrNull { it.key == "config" } ?: return block
        // Only a block map is understood; an inline `config: {...}` is left for the caller to see.
        if (config.value.isNotBlank() && !config.value.startsWith("#")) return block
        val configStart = config.lineIndex + 1
        val configEnd = props.filter { it.lineIndex > config.lineIndex }.minOfOrNull { it.lineIndex } ?: block.size
        if (configStart >= configEnd) return block

        val childIndent = (configStart until configEnd)
            .filter { isContentLine(block[it]) }
            .map { indentOf(block[it]) }
            .filter { it > propIndent }
            .minOrNull() ?: return block

        val removed = BooleanArray(block.size)
        var removedKey = false
        var i = configStart
        while (i < configEnd) {
            val trimmed = block[i].trim()
            // A sequence item at childIndent belongs to the previous key's value, not to a new key.
            if (!isContentLine(block[i]) || indentOf(block[i]) != childIndent || trimmed.startsWith("-")) {
                i++
                continue
            }
            val key = keyOf(block[i])
            val keyStart = i
            var lastContent = i
            var next = i + 1
            while (next < configEnd) {
                val nextTrimmed = block[next].trim()
                val nextIndent = indentOf(block[next])
                if (isContentLine(block[next]) &&
                    (nextIndent < childIndent || (nextIndent == childIndent && !nextTrimmed.startsWith("-")))
                ) {
                    break
                }
                if (isContentLine(block[next])) lastContent = next
                next++
            }
            if (key != null && key in drop) {
                for (index in keyStart..lastContent) removed[index] = true
                removedKey = true
            }
            i = next
        }
        if (!removedKey) return block

        val configEmpty = (configStart until configEnd).none { !removed[it] && isContentLine(block[it]) }
        if (configEmpty) removed[config.lineIndex] = true
        val remainingProps = props.filterNot { removed[it.lineIndex] }
        // Same rule as DSH's migration: an entry left with only id/name (the config is gone)
        // carries no meaning and is removed entirely.
        if (configEmpty && remainingProps.all { it.key == "id" || it.key == "name" }) {
            val lastContent = block.indexOfLast { isContentLine(it) }
            return if (lastContent < 0) emptyList() else block.subList(lastContent + 1, block.size)
        }
        return block.filterIndexed { index, _ -> !removed[index] }
    }

    private data class EntryProperty(val key: String, val value: String, val lineIndex: Int)

    private fun isTopLevelEntry(line: String): Boolean = line == "-" || line.startsWith("- ")

    private fun isContentLine(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.isNotEmpty() && !trimmed.startsWith("#")
    }

    private fun indentOf(raw: String): Int = raw.length - raw.trimStart().length

    private fun detectPropertyIndent(block: List<String>): Int {
        for (index in 1 until block.size) {
            if (isContentLine(block[index])) return indentOf(block[index]).coerceAtLeast(1)
        }
        return 2
    }

    private fun parseEntryProperties(block: List<String>, propIndent: Int): List<EntryProperty> {
        val props = mutableListOf<EntryProperty>()
        val header = block.firstOrNull() ?: return props
        val headerContent = header.removePrefix("-").trim()
        if (headerContent.isNotEmpty() && ':' in headerContent) {
            props += parseProperty(headerContent, 0)
        }
        for (index in 1 until block.size) {
            val raw = block[index]
            if (!isContentLine(raw) || indentOf(raw) != propIndent) continue
            val content = raw.trim()
            if (content.startsWith("-") || ':' !in content) continue
            props += parseProperty(content, index)
        }
        return props
    }

    private fun parseProperty(content: String, lineIndex: Int): EntryProperty =
        EntryProperty(
            key = content.substringBefore(':').trim().trim('"', '\''),
            value = content.substringAfter(':', "").trim(),
            lineIndex = lineIndex,
        )

    private fun keyOf(line: String): String? {
        val trimmed = line.trim()
        if (':' !in trimmed) return null
        return trimmed.substringBefore(':').trim().trim('"', '\'').takeIf { it.isNotEmpty() }
    }

    private fun scalarValue(value: String): String {
        val trimmed = value.trim()
        if (trimmed.startsWith("\"") || trimmed.startsWith("'")) {
            val quote = trimmed.first()
            val close = trimmed.indexOf(quote, 1)
            if (close > 0) return trimmed.substring(1, close)
        }
        return trimmed.substringBefore(" #").trim()
    }

    private fun yamlQuote(value: String): String =
        if (value.matches(Regex("[A-Za-z0-9_./:@-]+"))) value else "'${value.replace("'", "''")}'"

    /**
     * [existing] with every provider in [providers] that it does not declare yet.
     *
     * Returns [existing] untouched when there is nothing to add, so the caller can
     * skip the write (and the install can stay idempotent).
     */
    fun ensureProviders(
        existing: String,
        providers: List<DshConfigParser.DeclaredProvider>,
    ): String {
        if (providers.isEmpty()) return existing
        val declared = DshConfigParser.llmProviders(existing).map { it.id }.toSet()
        val missing = providers.filter { it.id !in declared }.distinctBy { it.id }
        if (missing.isEmpty()) return existing

        val lines = existing.lines().toMutableList()
        val insertAt = providersInsertIndex(lines)
        if (insertAt == null) {
            val block = buildEntry(missing)
            val body = existing.trimEnd()
            return if (body.isBlank() || body.trim() == "[]") {
                block
            } else {
                // An existing entry list stays an entry list: append one entry.
                body + "\n" + block
            }
        }

        val indent = " ".repeat(insertAt.indent + 2)
        val block = missing.joinToString("\n") { provider ->
            buildString {
                append(indent).append(provider.id.trim()).append(":")
                append("\n")
                if (!provider.apiKeyEnv.isNullOrBlank()) {
                    append(indent).append("  apiKeyEnv: ").append(provider.apiKeyEnv)
                    append("\n")
                }
                if (!provider.api.isNullOrBlank() && provider.api != DshConfigParser.DEFAULT_API) {
                    append(indent).append("  api: ").append(provider.api)
                    append("\n")
                }
                if (!provider.baseUrl.isNullOrBlank()) {
                    append(indent).append("  baseURL: \"").append(provider.baseUrl).append("\"")
                    append("\n")
                }
                if (provider.models.isNotEmpty()) {
                    append(indent).append("  models:")
                    append("\n")
                    provider.models.forEach { append(indent).append("    - id: ").append(it).append("\n") }
                }
            }.trimEnd('\n')
        }
        lines.add(insertAt.line + 1, block)
        return lines.joinToString("\n")
    }

    /** Where a new provider block goes: after the last provider the entry already lists. */
    private fun providersInsertIndex(lines: List<String>): Insert? {
        var inEntry = false
        for (index in lines.indices) {
            val raw = lines[index]
            val line = raw.trim()
            val indent = raw.length - raw.trimStart().length
            if (indent == 0 && line.startsWith("-")) {
                val header = line.removePrefix("-").trim()
                inEntry = header.startsWith("id:") &&
                    header.substringAfter(':').trim().trim('"', '\'') == ENTRY_ID
                continue
            }
            if (!inEntry || line != "providers:") continue
            // Walk the block: everything deeper than `providers:` is a provider.
            var last = index
            for (next in index + 1 until lines.size) {
                val nextRaw = lines[next]
                val nextLine = nextRaw.trim()
                val nextIndent = nextRaw.length - nextRaw.trimStart().length
                if (nextLine.isNotEmpty() && nextIndent <= indent) break
                last = next
            }
            return Insert(last, indent)
        }
        return null
    }

    private fun buildEntry(providers: List<DshConfigParser.DeclaredProvider>): String = buildString {
        appendLine("- id: $ENTRY_ID")
        appendLine("  name: \"$ENTRY_NAME\"")
        appendLine("  config:")
        appendLine("    providers:")
        providers.forEach { provider ->
            appendLine("      ${provider.id.trim()}:")
            if (!provider.apiKeyEnv.isNullOrBlank()) appendLine("        apiKeyEnv: ${provider.apiKeyEnv}")
            if (!provider.api.isNullOrBlank() && provider.api != DshConfigParser.DEFAULT_API) {
                appendLine("        api: ${provider.api}")
            }
            if (!provider.baseUrl.isNullOrBlank()) appendLine("        baseURL: \"${provider.baseUrl}\"")
            if (provider.models.isNotEmpty()) {
                appendLine("        models:")
                provider.models.forEach { appendLine("          - id: $it") }
            }
        }
    }

    private data class Insert(val line: Int, val indent: Int)
}