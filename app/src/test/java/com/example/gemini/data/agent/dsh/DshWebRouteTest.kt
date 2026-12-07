package com.example.gemini.data.agent.dsh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The native provider picker and the DSH web page are two profiles of the same harness.
 * A route saved in Settings must be visible to the page, and the variable that carries
 * its key must be the one DSH actually reads — not one derived from the provider id.
 */
class DshWebRouteTest {

    @Test
    fun `preset routes read the picker table key variable`() {
        assertEquals("DEEPSEEK_API_KEY", DshProviderPresets.keyEnvFor("deepseek-official"))
        assertEquals("GEMINI_API_KEY", DshProviderPresets.keyEnvFor("google"))
        assertEquals("HF_TOKEN", DshProviderPresets.keyEnvFor("huggingface"))
        assertEquals("AI_GATEWAY_API_KEY", DshProviderPresets.keyEnvFor("vercel-ai-gateway"))
        assertEquals("NVIDIA_API_KEY", DshProviderPresets.keyEnvFor("nvidia"))
        assertEquals("OPENROUTER_API_KEY", DshProviderPresets.keyEnvFor("openrouter"))
    }

    @Test
    fun `unknown routes fall back to the derived variable`() {
        assertEquals("MY_LOCAL_LLM_API_KEY", DshProviderPresets.keyEnvFor("my-local-llm"))
    }

    @Test
    fun `a native provider added to the web patch survives the boot rewrite`() {
        // What a fresh web profile contains before anything is added.
        val webPatch = "# overrides, disables, and inserts\n[]\n"
        val declared = DshConfigParser.DeclaredProvider(
            id = "deepseek-official",
            apiKeyEnv = "DEEPSEEK_API_KEY",
            api = null,
            baseUrl = null,
            models = listOf("deepseek-flash"),
        )

        val withProvider = DshProfilePatch.ensureProviders(webPatch, listOf(declared))
        assertFalse("the [] placeholder must be gone", withProvider.lines().any { it.trim() == "[]" })
        assertTrue(withProvider.contains("deepseek-official:"))
        assertTrue(withProvider.contains("apiKeyEnv: DEEPSEEK_API_KEY"))

        // DshWebServer does this on every boot; it must not drop the route the user just saved.
        val rewritten = DshProfilePatch.replaceMcpRows(
            withProvider,
            "- id: antigem-mcp-antigem\n  config:\n    command: bridge\n",
        )
        assertTrue(rewritten.contains("deepseek-official:"))
        assertTrue(rewritten.contains("- id: antigem-mcp-antigem"))
        assertTrue(rewritten.endsWith("\n"))
    }

    @Test
    fun `adding the same native provider twice does not duplicate it`() {
        val provider = DshProviderPresets.declared("nvidia")!!
        val once = DshProfilePatch.ensureProviders("# profile\n[]\n", listOf(provider))
        val twice = DshProfilePatch.ensureProviders(once, listOf(provider))
        assertEquals(once, twice)
        assertEquals(1, twice.lines().count { it.trim() == "nvidia:" })
    }
}
