package com.example.gemini.data.agent.dsh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The `sdk` profile is what the in-app chat boots, and it must declare every provider
 * the `web` profile declares — otherwise the chat cannot resolve a route the harness
 * next door can. These pin both directions: the missing provider is added, and the
 * bytes the user owns are left alone.
 */
class DshProfilePatchTest {

    private val nvidia = DshConfigParser.DeclaredProvider(
        id = "nvidia",
        apiKeyEnv = "NVIDIA_API_KEY",
        api = null,
        baseUrl = null,
        models = emptyList(),
    )


    private fun tempPatch(): File =
        File(java.nio.file.Files.createTempDirectory("dsh-patch").toFile(), "cordis.patch.yml")

    @Test
    fun `apply rows rewrites the web patch and drops the placeholder`() {
        // The file the page writes before anything is added: a comment header and `[]`. The web server
        // rewrites it before the harness boots, which is the only path that ran on a fresh install.
        val file = tempPatch()
        file.writeText("# overrides, disables, and inserts\n[]\n")

        val changed = DshProfilePatch.applyRows(
            file,
            "- id: antigem-mcp-antigem\n  config:\n    command: bridge\n",
        )

        assertTrue(changed)
        val text = file.readText()
        assertFalse("the placeholder must be gone", text.lines().any { it.trim() == "[]" })
        assertTrue("the header stays", text.startsWith("# overrides"))
        assertTrue("the row is written", text.contains("- id: antigem-mcp-antigem"))
        assertTrue("the file ends with a newline", text.endsWith("\n"))
    }

    @Test
    fun `apply rows leaves the file alone without rows`() {
        // A bridge that is not listening answers no rows: stripping the file would drop the page's own tools.
        val file = tempPatch()
        val before = "# overrides, disables, and inserts\n[]\n"
        file.writeText(before)

        assertFalse(DshProfilePatch.applyRows(file, ""))
        assertEquals(before, file.readText())
    }

    @Test
    fun `apply rows creates the profile patch a fresh install does not have`() {
        // Neither profile has a patch file before the harness page has booted; refusing to write meant a
        // fresh web profile mounted none of the app's servers.
        val file = File(tempPatch().parentFile, "profiles/web/cordis.patch.yml")

        assertTrue(DshProfilePatch.applyRows(file, "- id: antigem-mcp-antigem\n  config:\n    command: bridge\n"))

        assertTrue(file.isFile)
        val text = file.readText()
        assertFalse("a created file is a top-level array, not a placeholder", text.contains("[]"))
        assertTrue(text.trimStart().startsWith("- id: antigem-mcp-antigem"))
    }

    @Test
    fun `an insert left without rows in the middle of the file is dropped`() {
        // What the harness loader read as {insert: null} and warned about: replaceMcpRows cut the rows and
        // left the header behind, with the settings entry written below it.
        val existing = """
            - insert:
                - id: antigem-mcp-old
                  config:
                    command: old
            - id: antigem-local-settings
              config:
                max_tokens: 32768
        """.trimIndent() + "\n"
        val rows = """
            - insert:
                - id: antigem-mcp-browser
                  config:
                    command: bridge
        """.trimIndent()

        val out = DshProfilePatch.replaceMcpRows(existing, rows)

        assertEquals(1, out.lines().count { it.trim() == "- insert:" })
        assertFalse(out.contains("antigem-mcp-old"))
        assertTrue(out.contains("antigem-local-settings"))
        assertTrue(out.contains("antigem-mcp-browser"))
    }

    @Test
    fun `a page with every server off generates no insert block at all`() {
        // An empty enabled set used to leave a bare `- insert:` line, which the loader rejects.
        assertEquals("", DshProfilePatch.mcpClients(port = 8767, deviceId = "abc", enabledServers = emptySet()))
    }

    @Test
    fun `a user server is written with both transports and quoted values`() {
        val http = DshMcpServer(
            name = "remote",
            transport = "streamable-http",
            url = "https://example.test/mcp?x=1&y=2",
            headers = mapOf("X-Key" to "a:b"),
        )
        val stdio = DshMcpServer(
            name = "local_one",
            transport = "stdio",
            command = "/usr/bin/node",
            args = listOf("server.js", "--flag", "a b"),
        )

        val rows = DshProfilePatch.mcpClients(port = 8767, deviceId = "abc", custom = listOf(http, stdio))

        assertTrue(rows.contains("serverName: remote"))
        assertTrue("a URL with a query is quoted", rows.contains("url: 'https://example.test/mcp?x=1&y=2'"))
        assertTrue(rows.contains("X-Key: a:b"))
        assertTrue(rows.contains("serverName: local_one"))
        assertTrue(rows.contains("transport: stdio"))
        assertTrue(rows.contains("args: [server.js, --flag, 'a b']"))
        // Both rows live under the same insert block: the built-in servers are still there.
        assertEquals(1, rows.lines().count { it.trim() == "- insert:" })
        assertTrue(rows.contains("serverName: browser"))
    }

    @Test
    fun `replacing mcp rows drops the empty list placeholder`() {
        // What the page writes before any row exists: a comment header and `[]`. Appending rows under it
        // produced a file the harness refused to parse.
        val existing = """
            # overrides, disables, and inserts
            []
        """.trimIndent() + "\n"
        val rows = """
            - id: antigem-mcp-antigem
              config:
                command: bridge
        """.trimIndent()

        val out = DshProfilePatch.replaceMcpRows(existing, rows)

        assertFalse("the placeholder must be gone", out.lines().any { it.trim() == "[]" })
        assertTrue("the header stays", out.startsWith("# overrides"))
        assertTrue("the row is there", out.contains("- id: antigem-mcp-antigem"))
    }

    @Test
    fun `replacing mcp rows keeps other entries`() {
        val existing = """
            - id: agent-default-model
              config:
                provider: nvidia
            - id: antigem-mcp-old
              config:
                command: old
        """.trimIndent() + "\n"
        val rows = """
            - id: antigem-mcp-antigem
              config:
                command: bridge
        """.trimIndent()

        val out = DshProfilePatch.replaceMcpRows(existing, rows)

        assertTrue(out.contains("agent-default-model"))
        assertFalse(out.contains("antigem-mcp-old"))
        assertTrue(out.contains("antigem-mcp-antigem"))
    }

    @Test
    fun `a provider missing from the sdk profile is added under providers`() {
        val patch = """
            - id: agent-default-model
              config:
                provider: nvidia
                model: nvidia/model
            - id: llm-pi-ai
              name: "@deepseek-ai/dsh-llm-pi-ai"
              config:
                providers:
                  groq:
                    apiKeyEnv: GROQ_API_KEY
        """.trimIndent()

        val merged = DshProfilePatch.ensureProviders(patch, listOf(nvidia))

        assertEquals(listOf("groq", "nvidia"), DshConfigParser.llmProviders(merged).map { it.id })
        // Everything the user had is still there, and in the order they had it.
        assertTrue(merged.indexOf("groq:") < merged.indexOf("nvidia:"))
        assertTrue(merged.contains("provider: nvidia"))
        assertTrue(merged.contains("apiKeyEnv: GROQ_API_KEY"))
    }

    @Test
    fun `an already declared provider leaves the file untouched`() {
        val patch = "- id: llm-pi-ai\n  config:\n    providers:\n      nvidia:\n        apiKeyEnv: NVIDIA_API_KEY\n"

        assertEquals(patch, DshProfilePatch.ensureProviders(patch, listOf(nvidia)))
    }

    @Test
    fun `a profile with no llm entry gains one without losing its entries`() {
        val patch = "- id: agent-default-model\n  config:\n    provider: nvidia\n    model: nvidia/model\n"

        val merged = DshProfilePatch.ensureProviders(patch, listOf(nvidia))

        assertTrue(merged.startsWith(patch))
        assertEquals(listOf("nvidia"), DshConfigParser.llmProviders(merged).map { it.id })
        assertEquals(DshRoute("nvidia", "nvidia/model"), DshConfigParser.defaultModel(merged))
    }

    @Test
    fun `an empty profile patch stays a top level array`() {
        val merged = DshProfilePatch.ensureProviders("[]\n", listOf(nvidia))

        assertTrue(merged.trimStart().startsWith("- id: llm-pi-ai"))
        assertFalse(merged.contains("[]"))
        assertEquals(1, DshConfigParser.llmProviders(merged).size)
    }

    @Test
    fun `a custom endpoint keeps its base url and models`() {
        val custom = DshConfigParser.DeclaredProvider(
            id = "myproxy",
            apiKeyEnv = "MYPROXY_API_KEY",
            api = "openai-responses",
            baseUrl = "http://127.0.0.1:9000/v1",
            models = listOf("acme/chat-1"),
        )

        val merged = DshProfilePatch.ensureProviders("- id: llm-pi-ai\n  config:\n    providers:\n", listOf(custom))
        val parsed = DshConfigParser.llmProviders(merged).single()

        assertEquals("myproxy", parsed.id)
        assertEquals("http://127.0.0.1:9000/v1", parsed.baseUrl)
        assertEquals("openai-responses", parsed.api)
        assertEquals(listOf("acme/chat-1"), parsed.models)
    }

    @Test
    fun `a preset provider is declared so the harness finds its adapter`() {
        // The sdk profile starts empty; without this entry every turn dies with
        // 'no adapter registered for provider "nvidia"'.
        val entry = DshProfilePatch.presetEntry("nvidia", "NVIDIA_API_KEY", model = "minimaxai/minimax-m3.1-flash")
        val declared = DshConfigParser.llmProviders("- id: llm-pi-ai\n  config:\n    providers:\n      nvidia:\n        apiKeyEnv: NVIDIA_API_KEY")
        assertEquals(listOf("nvidia"), declared.map { it.id })
        assertEquals("NVIDIA_API_KEY", declared.single().apiKeyEnv)
        // Without a completion budget the harness reserves the whole context window and compaction fails.
        assertTrue(entry.contains("maxTokens: ${DshProfilePatch.DEFAULT_MAX_TOKENS}"))
    }

    @Test
    fun `an empty patch gains the preset entry, and a declared one is left alone`() {
        val empty = DshProfilePatch.ensurePreset("[]\n", "nvidia", "NVIDIA_API_KEY", "minimaxai/minimax-m3.1-flash")
        assertEquals(listOf("nvidia"), DshConfigParser.llmProviders(empty).map { it.id })
        assertTrue(empty.contains("maxTokens: 8192"))

        val onDisk = """
            - id: llm-pi-ai
              config:
                providers:
                  nvidia:
                    apiKeyEnv: NVIDIA_API_KEY
        """.trimIndent()
        // Second start: the entry is already there, so the file must come back byte for byte.
        assertEquals(onDisk, DshProfilePatch.ensurePreset(onDisk, "nvidia", "NVIDIA_API_KEY", "minimaxai/minimax-m3.1-flash"))
        assertEquals("", DshProfilePatch.ensurePreset("", "", "NVIDIA_API_KEY"))
    }

    @Test
    fun `the placeholder above an entry is dropped, not left to break the yaml`() {
        // What the previous build wrote: DSH's comment header, the empty array, then the entry below it.
        val broken = """
            # Your patch layer for this dsh profile, applied after every bundle layer:
            []
            - id: llm-pi-ai
              config:
                providers:
                  nvidia:
                    apiKeyEnv: NVIDIA_API_KEY
        """.trimIndent()
        val fixed = DshProfilePatch.normalizePatch(broken)
        assertTrue("no bare [] left", fixed.lines().none { it.trim() == "[]" })
        assertEquals(listOf("nvidia"), DshConfigParser.llmProviders(fixed).map { it.id })
        // A file that is only the placeholder keeps it: dsh needs a top-level array to boot.
        assertEquals("[]\n", DshProfilePatch.normalizePatch("[]\n"))
    }

    @Test
    fun `an entry appended to the comment header does not leave the empty array behind`() {
        val header = "# Your patch layer for this dsh profile\n# a top-level YAML array\n[]\n"
        val next = DshProfilePatch.ensurePreset(header, "nvidia", "NVIDIA_API_KEY", "x/y")
        assertTrue(next.lines().none { it.trim() == "[]" })
        assertEquals(2, next.lines().count { it.trimStart().startsWith("#") })
        assertEquals(listOf("nvidia"), DshConfigParser.llmProviders(next).map { it.id })
    }

    @Test
    fun `a provider the harness does not know carries its api and endpoint`() {
        // Anything added through the harness' own Models page (a free-pi route, say) is invisible to the installed
        // catalogue, so the entry has to spell out the wire protocol.
        val entry = DshProfilePatch.presetEntry(
            provider = "inception",
            apiKeyEnv = "INCEPTION_API_KEY",
            model = "mercury-3",
            api = "openai-completions",
            baseUrl = "https://api.example.test/v1",
        )
        assertTrue(entry.contains("api: openai-completions"))
        assertTrue(entry.contains("baseURL: https://api.example.test/v1"))
        val parsed = DshConfigParser.llmProviders(entry).single()
        assertEquals("inception", parsed.id)
        assertEquals("openai-completions", parsed.api)
    }

    @Test
    fun `rewriting the sdk patch replaces a stale entry instead of stacking on it`() {
        // What an earlier build left: a key variable and a model, but no api — which failed every turn.
        val stale = """
            # Your patch layer for this dsh profile, applied after every bundle layer:
            - id: llm-pi-ai
              config:
                providers:
                  inception:
                    apiKeyEnv: INCEPTION_API_KEY
                    models:
                      - id: mercury-3
                        maxTokens: 8192
        """.trimIndent()
        val fixed = DshProfilePatch.rewriteFor(
            existing = stale,
            provider = "inception",
            apiKeyEnv = "INCEPTION_API_KEY",
            model = "mercury-3",
            api = "openai-completions",
        )
        assertEquals(1, DshConfigParser.llmProviders(fixed).size)
        assertEquals("openai-completions", DshConfigParser.llmProviders(fixed).single().api)
        assertEquals(1, fixed.lines().count { it.trimStart().startsWith("#") })
    }

    @Test
    fun `the sdk patch swaps the plain bash tool for the persistent one`() {
        // The chat has no preset picker, so the shipped preset's shell is written into its profile: the base
        // `tool-bash` is disabled (it registers "bash") and the persistent group registers that name instead.
        val fixed = DshProfilePatch.rewriteFor(
            existing = "",
            provider = "inception",
            apiKeyEnv = "INCEPTION_API_KEY",
            model = "mercury-3",
            api = "openai-completions",
        )
        assertTrue(fixed.contains("id: persistent-bash"))
        assertTrue(fixed.contains("id: tool-bash\n  disabled: true"))
        assertFalse(fixed.contains("name: '@deepseek-ai/dsh-tool-bash'"))
    }

    @Test
    fun `a declared model carries the context window and budget the app knows`() {
        // minimaxai/minimax-m3.1-flash is not in the installed pi-ai catalog: without these numbers the
        // harness reserves its whole 262144-token window for the completion.
        val declared = DshConfigParser.DeclaredProvider(
            id = "nvidia",
            apiKeyEnv = "NVIDIA_API_KEY",
            api = null,
            baseUrl = null,
            models = listOf("minimaxai/minimax-m3.1-flash"),
        )
        val merged = DshProfilePatch.ensureProviders(
            "- id: agent-default-model\n  config:\n    provider: nvidia\n    model: x\n",
            listOf(declared),
            mapOf("minimaxai/minimax-m3.1-flash" to DshProfilePatch.ModelBudget(262_144, 8192)),
        )

        assertTrue(merged.contains("contextWindow: 262144"))
        assertTrue(merged.contains("maxTokens: 8192"))
        // The id is declared once, under its own provider, next to the catalog the file already had.
        assertEquals(listOf("nvidia"), DshConfigParser.llmProviders(merged).map { it.id })
    }

    @Test
    fun `the app's MCP servers ride along with the route`() {
        val patch = DshProfilePatch.rewriteFor(
            existing = "",
            provider = "nvidia",
            apiKeyEnv = "NVIDIA_API_KEY",
            model = "nvidia/x",
            mcpPort = 8767,
            deviceId = "abc123",
        )
        assertTrue(patch.contains("name: '@deepseek-ai/dsh-mcp-client'"))
        assertTrue(patch.contains("url: 'http://127.0.0.1:8767/browser'"))
        assertTrue(patch.contains("X-Device-Id: 'abc123'"))
        assertTrue(patch.contains("/extension_developer"))
        assertEquals(8, patch.lines().count { it.trimStart().startsWith("- id: antigem-mcp-") })
        // Without a bridge there are no rows at all: a session started outside the app must still boot.
        val bare = DshProfilePatch.rewriteFor("", "nvidia", "NVIDIA_API_KEY", "x")
        assertTrue(!bare.contains("dsh-mcp-client"))
    }

    @Test
    fun `mirroring the web declaration keeps the curated model budgets`() {
        // AgentProvisioner.mirrorProviderConfig copies the web providers into sdk. minimax-m3.1-flash is
        // not in the installed pi-ai catalog, so the mirrored entry must carry the numbers or llm-pi-ai
        // reserves its whole 262144-token window for the completion.
        val providers = listOf(
            DshConfigParser.DeclaredProvider(
                id = "nvidia",
                apiKeyEnv = "NVIDIA_API_KEY",
                api = null,
                baseUrl = null,
                models = listOf("minimaxai/minimax-m3.1-flash"),
            ),
        )
        val budgets = providers.flatMap { p -> DshProviderPresets.budgetsFor(p.id, p.models).entries }
            .associate { it.key to it.value }

        val merged = DshProfilePatch.ensureProviders(
            "- id: agent-default-model\n  config:\n    provider: nvidia\n    model: x\n",
            providers,
            budgets,
        )

        assertTrue(merged.contains("contextWindow: 262144"))
        assertTrue(merged.contains("maxTokens: 8192"))
    }

    @Test
    fun `a custom model keeps its reasoning efforts in the sdk entry`() {
        // The old settings.yaml writer emitted reasoningEfforts under the provider's model. The schema
        // accepts the same field in the profile patch, so the declaration must carry it there.
        val patch = DshProfilePatch.rewriteFor(
            existing = "",
            provider = "myproxy",
            apiKeyEnv = "MYPROXY_API_KEY",
            model = "acme-1",
            api = "openai-completions",
            baseUrl = "http://127.0.0.1:9000/v1",
            reasoningEfforts = mapOf("off" to "off", "high" to "high"),
        )

        assertTrue(patch.contains("reasoningEfforts:"))
        // Always quoted: an unquoted `off`/`true` wire value would parse as a boolean.
        assertTrue(patch.contains("'off': 'off'"))
        assertTrue(patch.contains("'high': 'high'"))
        assertEquals(1, patch.lines().count { it.trim() == "reasoningEfforts:" })
    }

    @Test
    fun `migrates removed 0 3 config keys and keeps comments js tags and sibling keys`() {
        val existing = """
            # keep user comment
            - id: sandbox-policy
              config:
                mode: !!js process.env.DSH_PERMISSION_MODE ?? "workspace-write"
            - id: agent-loop
              name: "@deepseek-ai/dsh-agent-loop"
              config:
                agents: []
                maxParallelToolCalls: 20
            - id: tools
              config:
                mode: native

        """.trimIndent()

        val migrated = DshProfilePatch.migrateRemovedConfigKeys(existing)

        assertTrue(migrated.startsWith("# keep user comment"))
        assertTrue(migrated.contains("!!js"))
        assertTrue(migrated.contains("maxParallelToolCalls: 20"))
        assertTrue(!migrated.contains("agents:"))
        assertTrue(!migrated.contains("mode: native"))
        assertTrue(!migrated.contains("- id: tools"))
        assertTrue(migrated.contains("- id: agent-loop"))
        assertEquals(migrated, DshProfilePatch.migrateRemovedConfigKeys(migrated))
    }

    @Test
    fun `drops the whole entry when only id and name remain after removing its config`() {
        val existing = "- id: agent-loop\n  name: \"@deepseek-ai/dsh-agent-loop\"\n  config:\n    agents: []\n"

        val migrated = DshProfilePatch.migrateRemovedConfigKeys(existing)

        assertEquals("[]\n", migrated)
    }

    @Test
    fun `keeps an entry that has other properties when its config becomes empty`() {
        val existing = "- id: api-session-controller\n  disabled: true\n  config:\n    nativeOpen: true\n"

        val migrated = DshProfilePatch.migrateRemovedConfigKeys(existing)

        assertEquals("- id: api-session-controller\n  disabled: true\n", migrated)
    }

    @Test
    fun `migrates a home patch whose only entry held nativeOpen into an empty array`() {
        val existing = "# home\n- id: api-session-controller\n  config:\n    nativeOpen: true\n"

        val migrated = DshProfilePatch.migrateRemovedConfigKeys(existing)

        assertEquals("# home\n[]\n", migrated)
    }

    @Test
    fun `migration ignores insert rows and unrelated entries`() {
        val existing = """
            - insert:
                - id: tools
                  config:
                    mode: native
            - id: other
              config:
                mode: keep
        """.trimIndent() + "\n"

        assertEquals(existing, DshProfilePatch.migrateRemovedConfigKeys(existing))
    }

    @Test
    fun `file migration reports changes and runs over the home and both profiles`() {
        val home = java.nio.file.Files.createTempDirectory("dsh-home").toFile()
        val homePatch = File(home, "cordis.patch.yml").apply {
            writeText("- id: api-session-controller\n  config:\n    nativeOpen: true\n")
        }
        val webPatch = File(home, "profiles/web/cordis.patch.yml").apply {
            parentFile?.mkdirs()
            writeText("- id: tools\n  config:\n    maxParallelSubCalls: 4\n    mode: native\n")
        }
        val sdkPatch = File(home, "profiles/sdk/cordis.patch.yml").apply {
            parentFile?.mkdirs()
            writeText("- id: llm-pi-ai\n  config:\n    providers: {}\n")
        }

        val changed = DshProfilePatch.migrateRemovedConfigKeysInHome(home)

        assertEquals(listOf("cordis.patch.yml", "profiles/web/cordis.patch.yml"), changed)
        assertEquals("[]\n", homePatch.readText())
        assertEquals("[]\n", webPatch.readText())
        assertEquals("- id: llm-pi-ai\n  config:\n    providers: {}\n", sdkPatch.readText())
        assertEquals(emptyList<String>(), DshProfilePatch.migrateRemovedConfigKeysInHome(home))
        assertFalse(DshProfilePatch.migrateRemovedConfigKeys(File(home, "absent.yml")))
    }
}
