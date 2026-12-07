package com.example.gemini.data.agent.dsh

/**
 * The 24 built-in provider presets offered by upstream's `GET /api/dsh/config`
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
        DshProviderPreset("nvidia", "NVIDIA", "NVIDIA_API_KEY"),
        DshProviderPreset("huggingface", "Hugging Face", "HF_TOKEN"),
        DshProviderPreset("baseten", "Baseten", "BASETEN_API_KEY", "https://api.baseten.co/v1"),
        DshProviderPreset("vercel-ai-gateway", "Vercel AI Gateway", "AI_GATEWAY_API_KEY", "https://ai-gateway.vercel.sh/v1"),
        DshProviderPreset("opencode", "OpenCode Zen", "OPENCODE_API_KEY", "https://opencode.ai/zen/v1"),
        DshProviderPreset("xiaomi", "Xiaomi MiMo", "XIAOMI_API_KEY", "https://api.xiaomimimo.com/v1"),
    )

    /** Routes the installed pi-ai catalogue already describes: the patch must not override their endpoint. */
    private val HARNESS_CATALOG = setOf(
        "nvidia", "openrouter", "deepseek-official", "groq", "google", "huggingface",
        "minimax", "meta", "kimi-coding", "github-copilot", "xai", "cerebras",
        "together", "mistral", "moonshotai", "zhipu",
    )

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

    /** What `DshProfilePatch.ensureProviders` needs to declare this preset in the SDK profile. */
    fun declared(id: String): DshConfigParser.DeclaredProvider? {
        val preset = find(id) ?: return null
        val known = id in HARNESS_CATALOG
        return DshConfigParser.DeclaredProvider(
            id = id,
            apiKeyEnv = preset.env,
            api = if (known) null else preset.api,
            baseUrl = if (known) null else preset.baseUrl,
            models = listOfNotNull(preset.defaultModel),
        )
    }
}
