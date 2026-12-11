package claude

import (
	"encoding/json"
	"os"
	"path/filepath"
)

// Kilo Free: Kilo's keyless gateway (https://api.kilo.ai/api/gateway). The
// wire rejects any non-empty Bearer, so chats run with auth_mode "x-api-key"
// and a placeholder key; Hermes reaches the same endpoint through its builtin
// "kilo" provider (see pkg/hermes hermesBuiltinProvider).
const (
	kiloFreeID             = "kilo-free"
	kiloFreeName           = "Kilo Free"
	kiloFreeBaseURL        = "https://api.kilo.ai/api/gateway"
	kiloFreeModelsURL      = "https://api.kilo.ai/api/gateway/v1/models"
	kiloFreePlaceholderKey = "no-key-required"
)

// kiloFreeModels is the curated tool-capable free catalog (models.dev cost 0/0,
// audio-only Lyria rows excluded). Shared shape with the OpenCode seed and the
// Claude PRESETS entry.
var kiloFreeModels = []ProviderModel{
	{ID: "nvidia/nemotron-3.5-lightning:free", Name: "Nemotron 3.5 Lightning (free)", ContextLength: 1_000_000},
	{ID: "nvidia/nemotron-3.5-super-vl:free", Name: "Nemotron 3.5 Super VL (free)", ContextLength: 1_000_000},
	{ID: "nvidia/nemotron-3-ultra-550b-a55b:free", Name: "Nemotron 3 Ultra (free)", ContextLength: 1_000_000},
	{ID: "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free", Name: "Nemotron 3 Nano Omni (free)", ContextLength: 256_000},
	{ID: "kilo-auto/free", Name: "Auto Free", ContextLength: 256_000},
	{ID: "baidu/ernie-5.5-flash-preview:free", Name: "ERNIE 5.5 Flash (free)", ContextLength: 1_024_000},
	{ID: "inclusionai/ling-3.2-flash:free", Name: "Ling 3.2 Flash (free)", ContextLength: 1_048_576},
	{ID: "particle-ai/particle-1:free", Name: "Particle-1 (free)", ContextLength: 1_048_576},
	{ID: "dots-studio/dots-3-note-preview:free", Name: "Dots3-Note Preview (free)", ContextLength: 512_000},
	{ID: "reflection/beam-free", Name: "Beam 1.0 (Free)", ContextLength: 1_048_576},
	{ID: "humansand/ampersand-v0.1", Name: "Ampersand v0.1", ContextLength: 1_000_000},
	{ID: "cohere/north-mini-code:free", Name: "North Mini Code (free)", ContextLength: 256_000},
	{ID: "liquid/lfm-3-1.7b:free", Name: "LFM3-1.7B (free)", ContextLength: 262_144},
	{ID: "stealth/glyph-cluster", Name: "Glyph Cluster", ContextLength: 256_000},
	{ID: "openrouter/free", Name: "OpenRouter Free Models Router", ContextLength: 200_000},
	{ID: "openrouter/auto", Name: "Auto Router", ContextLength: 2_000_000},
}

// SeedKiloFree inserts the Kilo Free provider into ~/.claude/agy_providers.json
// on first run so the Claude chats list it without the user pasting a URL.
// (Hermes has its own store now and is seeded separately.) A marker file makes the seed one-shot: if the user
// deletes the entry later, it stays deleted. An already-present entry (or an
// unreadable store) is left untouched; a failed write does not drop the marker,
// so the next start retries.
func SeedKiloFree(homeDir string) {
	seedProvider(homeDir, ".kilo_free_seeded", Provider{
		ID:        kiloFreeID,
		Name:      kiloFreeName,
		BaseURL:   kiloFreeBaseURL,
		APIKey:    kiloFreePlaceholderKey,
		ModelsURL: kiloFreeModelsURL,
		AuthMode:  authXAPIKey,
		Models:    append([]ProviderModel(nil), kiloFreeModels...),
	})
}

// OpenCode Go and NVIDIA Integrate: both speak OpenAI's chat/completions, so a Claude chat on them
// runs through the bridge's loopback translator (OpenAIStyle). They need a key, which the user pastes
// in the provider's page; the seed only saves the endpoints, the model lists and the translator flag —
// without it the same row had to be typed by hand and the flag remembered.
const (
	opencodeGoID        = "opencode-go"
	opencodeGoName      = "OpenCode Go"
	opencodeGoBaseURL   = "https://opencode.ai/inference/go/openai/v1"
	opencodeGoModelsURL = "https://opencode.ai/inference/go/openai/v1/models"

	nvidiaID        = "nvidia"
	nvidiaName      = "NVIDIA"
	nvidiaBaseURL   = "https://integrate.api.nvidia.com/v1"
	nvidiaModelsURL = "https://integrate.api.nvidia.com/v1/models"
)

// The models both endpoints serve and the app already knows (the pickers fetch the rest).
var opencodeGoModels = []ProviderModel{
	{ID: "deepseek-v4.1-flash", Name: "DeepSeek V4.1 Flash"},
	{ID: "glm-5.3-flash", Name: "GLM 5.3 Flash"},
	{ID: "kimi-k3", Name: "Kimi K3"},
	{ID: "grok-4.7", Name: "Grok 4.7"},
}

var nvidiaModels = []ProviderModel{
	{ID: "stepfun-ai/step-5-preview", Name: "Step 5 Preview", ContextLength: 1_048_576},
	{ID: "minimaxai/minimax-m3.1-flash", Name: "MiniMax M3.1 Flash", ContextLength: 262_144},
}

// SeedOpencodeGo adds OpenCode Go to the Claude provider store.
func SeedOpencodeGo(homeDir string) {
	seedProvider(homeDir, ".opencode_go_seeded", Provider{
		ID:               opencodeGoID,
		Name:             opencodeGoName,
		BaseURL:          opencodeGoBaseURL,
		ModelsURL:        opencodeGoModelsURL,
		OpenAIStyle:      true,
		DefaultContext:   262_144,
		DefaultMaxOutput: 8_192,
		Models:           append([]ProviderModel(nil), opencodeGoModels...),
	})
}

// SeedNvidia adds NVIDIA Integrate to the Claude provider store, the same way.
func SeedNvidia(homeDir string) {
	seedProvider(homeDir, ".nvidia_seeded", Provider{
		ID:               nvidiaID,
		Name:             nvidiaName,
		BaseURL:          nvidiaBaseURL,
		ModelsURL:        nvidiaModelsURL,
		OpenAIStyle:      true,
		DefaultContext:   262_144,
		DefaultMaxOutput: 8_192,
		Models:           append([]ProviderModel(nil), nvidiaModels...),
	})
}

// seedProvider is the write shared by the seeds above: one entry, one marker, never an overwrite.
func seedProvider(homeDir, marker string, p Provider) {
	dir := filepath.Join(homeDir, ".claude")
	markerPath := filepath.Join(dir, marker)
	if _, err := os.Stat(markerPath); err == nil {
		return
	}
	path := filepath.Join(dir, "agy_providers.json")
	var f providersFile
	if raw, err := os.ReadFile(path); err == nil {
		if json.Unmarshal(raw, &f) != nil {
			return // corrupt store: never overwrite what we cannot parse
		}
	}
	for _, existing := range f.Providers {
		if existing.ID == p.ID {
			// Already there: write the marker so this never runs again, but leave the row alone.
			if err := os.MkdirAll(dir, 0755); err == nil {
				_ = os.WriteFile(markerPath, []byte("1\n"), 0600)
			}
			return
		}
	}
	f.Providers = append(f.Providers, p)
	if err := writeJSONFile(path, f); err != nil {
		return
	}
	if err := os.MkdirAll(dir, 0755); err != nil {
		return
	}
	_ = os.WriteFile(markerPath, []byte("1\n"), 0600)
}
