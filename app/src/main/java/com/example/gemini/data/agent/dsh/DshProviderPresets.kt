package com.example.gemini.data.agent.dsh

/**
 * The built-in provider presets offered by upstream's `GET /api/dsh/config`
 * (`agy_ide_bridge/pkg/dsh/config.go` → `Providers`), with the same ids, display
 * names and key variables.
 *
 * This fork's Go bridge answers every `/api/dsh/` path except `/api/dsh/gateway`
 * with `unsupported: true`, so none of these can be applied through the bridge
 * config API. They are reachable from the native settings screen by declaring
 * the chosen route in the SDK profile patch — the same patch path the chat host
 * already uses. A route the installed harness knows needs only its `apiKeyEnv`;
 * a route it does not know also needs the endpoint and wire protocol below.
 *
 * Endpoints are the providers' public OpenAI-compatible bases. Upstream's table
 * carries no base URL at all; we fill one in only for routes DSH cannot resolve
 * on its own, and leave DSH's own catalog untouched for the rest.
 */
internal data class DshProviderPreset(
    val id: String,
    val name: String,
    val env: String,
    val baseUrl: String? = null,
    val defaultModel: String? = null,
    val api: String = DshConfigParser.DEFAULT_API,
    /**
     * Models the app offers next to a provider without waiting for a network round-trip.
     *
     * A *suggestion*, never a declaration: writing these into the patch as `models:` would replace the
     * provider's whole catalog in `llm-pi-ai` (a configured list wins over the installed one), hiding
     * every other model of that provider. The picker adds them to the live list; the patch only ever
     * names the one model actually in use.
     */
    val suggested: List<DshSuggestedModel> = emptyList(),
)

/** A model id with the numbers the harness would otherwise guess wrongly. */
internal data class DshSuggestedModel(
    val id: String,
    val contextWindow: Int = 0,
    val maxTokens: Int = DshProfilePatch.DEFAULT_MAX_TOKENS,
)

internal object DshProviderPresets {

    val all: List<DshProviderPreset> = listOf(
        DshProviderPreset("deepseek-official", "DeepSeek", "DEEPSEEK_API_KEY", defaultModel = "deepseek-flash"),
        DshProviderPreset("openrouter", "OpenRouter", "OPENROUTER_API_KEY", defaultModel = "deepseek/deepseek-v4-flash"),
        DshProviderPreset("openai", "OpenAI", "OPENAI_API_KEY", "https://api.openai.com/v1"),
        DshProviderPreset("anthropic", "Anthropic", "ANTHROPIC_API_KEY", "https://api.anthropic.com/v1", api = "anthropic-messages"),
        DshProviderPreset("google", "Google Gemini", "GEMINI_API_KEY"),
        DshProviderPreset("xai", "xAI", "XAI_API_KEY"),
        DshProviderPreset("groq", "Groq", "GROQ_API_KEY"),
        DshProviderPreset("mistral", "Mistral", "MISTRAL_API_KEY"),
        DshProviderPreset("zai", "Z.ai", "ZAI_API_KEY", "https://api.z.ai/api/paas/v4"),
        DshProviderPreset("zai-coding-cn", "Z.ai Coding (China)", "ZAI_CODING_CN_API_KEY", "https://api.z.ai/api/coding/paas/v4"),
        DshProviderPreset("moonshotai", "Moonshot AI", "MOONSHOT_API_KEY"),
        DshProviderPreset("moonshotai-cn", "Moonshot AI (China)", "MOONSHOT_API_KEY", "https://api.moonshot.cn/v1"),
        DshProviderPreset("kimi-coding", "Kimi Coding", "KIMI_API_KEY"),
        DshProviderPreset("minimax", "MiniMax", "MINIMAX_API_KEY"),
        DshProviderPreset("minimax-cn", "MiniMax (China)", "MINIMAX_CN_API_KEY", "https://api.minimaxi.com/v1"),
        DshProviderPreset("together", "Together AI", "TOGETHER_API_KEY"),
        DshProviderPreset("fireworks", "Fireworks", "FIREWORKS_API_KEY", "https://api.fireworks.ai/inference/v1"),
        DshProviderPreset("cerebras", "Cerebras", "CEREBRAS_API_KEY"),
        DshProviderPreset(
            "nvidia", "NVIDIA", "NVIDIA_API_KEY",
            suggested = listOf(
                // Both ids are live on https://integrate.api.nvidia.com/v1/models; `step-5-preview` is also
                // in the installed pi-ai catalogue, `minimax-m3.1-flash` is not, so it needs the budget.
                DshSuggestedModel("stepfun-ai/step-5-preview", contextWindow = 1_048_576, maxTokens = 8_192),
                DshSuggestedModel("minimaxai/minimax-m3.1-flash", contextWindow = 262_144, maxTokens = 8_192),
            ),
        ),
        DshProviderPreset("huggingface", "Hugging Face", "HF_TOKEN"),
        DshProviderPreset("baseten", "Baseten", "BASETEN_API_KEY", "https://api.baseten.co/v1"),
        DshProviderPreset("vercel-ai-gateway", "Vercel AI Gateway", "AI_GATEWAY_API_KEY", "https://ai-gateway.vercel.sh/v1"),
        DshProviderPreset("opencode", "OpenCode Zen", "OPENCODE_API_KEY", "https://opencode.ai/zen/v1"),
        // Added here on request: the installed catalogue already describes it (`opencode-go.js`), so it needs
        // no endpoint or model list of its own — only the key variable, which travels with the provider name.
        DshProviderPreset("opencode-go", "OpenCode Go", "OPENCODE_GO_API_KEY", defaultModel = "deepseek-v4.1-flash"),
        DshProviderPreset("xiaomi", "Xiaomi MiMo", "XIAOMI_API_KEY", "https://api.xiaomimimo.com/v1"),
    )

    /** Routes the installed pi-ai catalogue already describes: the patch must not override their endpoint. */
    private val HARNESS_CATALOG = setOf(
        "nvidia", "openrouter", "deepseek-official", "groq", "google", "huggingface",
        "minimax", "meta", "kimi-coding", "github-copilot", "xai", "cerebras",
        "together", "mistral", "moonshotai", "zhipu",
        // Installed as `@earendil-works/pi-ai/dist/providers/opencode-go.js`: endpoint
        // https://opencode.ai/inference/go/openai/v1, wire protocol and models included. Writing a
        // `baseURL` or a `models:` list for it replaces the catalogue (and is how an NVIDIA endpoint
        // ended up under the OpenCode Go provider, sending it the wrong key).
        "opencode-go",
    )

    /**
     * Providers the installed catalogue resolves itself but upstream's 24-row picker table does not list,
     * with the model `llm-pi-ai` serves by default. Only used to repair a route that lost its endpoint.
     */
    private val CATALOGUE_DEFAULT_MODELS = mapOf("opencode-go" to "deepseek-v4.1-flash")

    fun catalogued(id: String): Boolean = id in HARNESS_CATALOG

    fun catalogueDefaultModel(id: String): String? = CATALOGUE_DEFAULT_MODELS[id]

    /**
     * A route that points a provider the installed catalogue describes at a foreign endpoint.
     *
     * `llm-pi-ai` resolves a catalogue provider (endpoint, wire protocol, models) by itself, and the key
     * variable travels with the *provider name*. A `custom` block under the same id overrides the endpoint
     * while keeping that name, so the other endpoint receives this provider's key. The saved route did
     * exactly that — provider `opencode-go`, base `integrate.api.nvidia.com`, model
     * `nvidia/nemotron-3-ultra-550b-a55b`, key `OPENCODE_GO_API_KEY` — and every turn came back 401.
     *
     * The key is kept: it belongs to the provider id, and discarding what the user typed is worse than
     * asking them to fix one value. A custom endpoint under an id the catalogue does not know is a genuine
     * provider and is left alone.
     *
     * @return the corrected route, or null when the saved route is already coherent.
     */
    fun repairRoute(route: DshModelRoute): DshModelRoute? {
        if (route.custom == null) return null
        if (!catalogued(route.provider) && find(route.provider) == null) return null
        val model = (find(route.provider)?.defaultModel ?: catalogueDefaultModel(route.provider))
            ?.takeIf { it.isNotBlank() }
            ?: route.model
        return route.copy(model = model, custom = null)
    }


    fun find(id: String): DshProviderPreset? = all.firstOrNull { it.id == id }

    fun envFor(id: String): String? = find(id)?.env

    /**
     * The variable DSH actually reads for this route. Several ids do not map to their own uppercased
     * name (`deepseek-official` reads `DEEPSEEK_API_KEY`, `google` reads `GEMINI_API_KEY`,
     * `huggingface` reads `HF_TOKEN`), so the derived fallback used by the chat and the web harness
     * must be the last resort, not the first.
     */
    fun keyEnvFor(id: String): String =
        envFor(id) ?: id.uppercase().replace(Regex("[^A-Z0-9]"), "_") + "_API_KEY"

    fun labelFor(id: String): String = find(id)?.name ?: id

    /** The models this provider advertises without a network call (see [DshProviderPreset.suggested]). */
    fun suggestionsFor(id: String): List<DshSuggestedModel> = find(id)?.suggested.orEmpty()

    /** The budget the app knows for [model] on [provider], or null when it is not one of the curated ids. */
    fun suggestionFor(provider: String, model: String): DshSuggestedModel? =
        suggestionsFor(provider).firstOrNull { it.id == model }

    /**
     * True when a patch has to name the model itself: the installed catalogue does not describe this
     * provider, so `llm-pi-ai` cannot resolve the id without a `models:` entry.
     *
     * For a provider the catalogue does describe (nvidia, openrouter, …) a `models:` list would *replace*
     * its catalogue — exactly what must not be written into the profile the harness UI shows.
     */
    fun needsModelDeclaration(id: String): Boolean = id !in HARNESS_CATALOG

    /** The budget map `DshProfilePatch.ensureProviders` expects, keyed by the model ids it declares. */
    fun budgetsFor(provider: String, models: List<String>): Map<String, DshProfilePatch.ModelBudget> =
        models.mapNotNull { model -> suggestionFor(provider, model) }
            .associate { it.id to DshProfilePatch.ModelBudget(it.contextWindow, it.maxTokens) }

    /** What `DshProfilePatch.ensureProviders` needs to declare this preset in the SDK profile. */
    fun declared(id: String): DshConfigParser.DeclaredProvider? {
        val preset = find(id) ?: return null
        val known = id in HARNESS_CATALOG
        return DshConfigParser.DeclaredProvider(
            id = id,
            apiKeyEnv = preset.env,
            api = if (known) null else preset.api,
            baseUrl = if (known) null else preset.baseUrl,
            // Only the provider's own default model: the suggestions stay out of the patch (see above).
            models = listOfNotNull(preset.defaultModel),
        )
    }
}
