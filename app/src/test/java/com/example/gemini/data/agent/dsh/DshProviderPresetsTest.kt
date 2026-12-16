package com.example.gemini.data.agent.dsh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A route names a provider and a model; the endpoint and the key variable belong to the provider.
 *
 * The saved route this pins had both halves mixed: provider `opencode-go`, a `custom` block pointing at
 * `integrate.api.nvidia.com`, the NVIDIA model, and therefore the OpenCode key in the NVIDIA request.
 * `llm-pi-ai` resolves the catalogue provider itself, so the custom block had to go, not the provider.
 */
class DshProviderPresetsTest {

    private fun customRoute(provider: String, model: String, baseUrl: String, apiKey: String = "") =
        DshModelRoute(
            provider = provider,
            model = model,
            apiKey = apiKey,
            custom = DshCustomRoute(name = provider, api = "openai-completions", baseUrl = baseUrl),
        )

    @Test
    fun `a custom endpoint cannot hijack a provider the catalogue describes`() {
        val saved = customRoute(
            provider = "opencode-go",
            model = "nvidia/nemotron-3-ultra-550b-a55b",
            baseUrl = "https://integrate.api.nvidia.com/v1",
            apiKey = "oc_sk_typed",
        )

        val fixed = DshProviderPresets.repairRoute(saved)

        assertEquals("opencode-go", fixed?.provider)
        // The model came with the foreign endpoint; the provider's own default is a real catalogue id.
        assertEquals("deepseek-v4.1-flash", fixed?.model)
        assertNull(fixed?.custom)
        // The key belongs to the provider id and is what the user typed: dropping it would lose the fix.
        assertEquals("oc_sk_typed", fixed?.apiKey)
    }

    @Test
    fun `a catalogue provider does not need a models list or an endpoint in a patch`() {
        assertTrue(DshProviderPresets.catalogued("nvidia"))
        assertFalse(DshProviderPresets.needsModelDeclaration("nvidia"))
    }

    @Test
    fun `opencode-go carries its own endpoint because the catalogue does not have it`() {
        // The installed pi-ai ships no `providers/opencode-go.js`. Treating it as catalogued wrote a patch
        // with only `apiKeyEnv` and `baseURL`, and the harness refused every turn with "needs an api; the
        // installed catalog does not describe it".
        assertFalse(DshProviderPresets.catalogued("opencode-go"))
        assertTrue(DshProviderPresets.needsModelDeclaration("opencode-go"))
        assertEquals(
            "https://opencode.ai/inference/go/openai/v1",
            DshProviderPresets.find("opencode-go")?.baseUrl,
        )
        assertEquals("deepseek-v4.1-flash", DshProviderPresets.catalogueDefaultModel("opencode-go"))
    }

    @Test
    fun `a genuine custom provider keeps its endpoint`() {
        val route = customRoute(
            provider = "my-proxy",
            model = "my-model",
            baseUrl = "http://10.0.0.2:8080/v1",
        )

        assertNull(DshProviderPresets.repairRoute(route))
    }

    @Test
    fun `a plain preset route is untouched`() {
        val route = DshModelRoute("nvidia", "nvidia/nemotron-3-ultra-550b-a55b", "")

        assertNull(DshProviderPresets.repairRoute(route))
    }
}
