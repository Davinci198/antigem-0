package hermes

// Hermes' own provider store.
//
// It used to read ~/.claude/agy_providers.json — the Claude chats' store — which made the two
// agents one setting: a provider added for Claude silently appeared in Hermes, and deleting it
// there broke every Hermes chat using it. The rows keep the same JSON shape, so the one-time
// migration below can copy the old file and the app can render both stores with one model.

import (
	"encoding/json"
	"errors"
	"net/url"
	"os"
	"path/filepath"
	"strings"
)

// storeModel is one model of a Hermes provider, the same shape the Claude store uses.
type storeModel struct {
	ID              string `json:"id"`
	Name            string `json:"name,omitempty"`
	ContextLength   int64  `json:"context_length,omitempty"`
	MaxOutputTokens int64  `json:"max_output_tokens,omitempty"`
}

// storeProvider is one provider owned by Hermes.
type storeProvider struct {
	ID               string       `json:"id"`
	Name             string       `json:"name"`
	BaseURL          string       `json:"base_url"`
	APIKey           string       `json:"api_key,omitempty"`
	ModelsURL        string       `json:"models_url,omitempty"`
	OpenAIStyle      bool         `json:"openai_style,omitempty"`
	DefaultContext   int64        `json:"default_context,omitempty"`
	DefaultMaxOutput int64        `json:"default_max_output,omitempty"`
	Models           []storeModel `json:"models,omitempty"`
}

// storeFile is the on-disk document.
type storeFile struct {
	Providers []storeProvider `json:"providers"`
}

func hermesProvidersPath(homeDir string) string {
	return filepath.Join(homeDir, ".hermes", "antigem_providers.json")
}

// legacyProvidersPath is the shared store the old builds read. Only the migration touches it.
func legacyProvidersPath(homeDir string) string {
	return filepath.Join(homeDir, ".claude", "agy_providers.json")
}

// loadStore reads Hermes' providers; a missing or unreadable store means none, not an error.
func loadStore(homeDir string) storeFile {
	raw, err := os.ReadFile(hermesProvidersPath(homeDir))
	if err != nil {
		return storeFile{}
	}
	var f storeFile
	if json.Unmarshal(raw, &f) != nil {
		return storeFile{}
	}
	return f
}

// saveStore replaces the store atomically (temp file + rename) so a kill mid-write cannot leave
// a half-written document behind.
func saveStore(homeDir string, f storeFile) error {
	if f.Providers == nil {
		f.Providers = []storeProvider{}
	}
	b, err := json.MarshalIndent(f, "", "  ")
	if err != nil {
		return err
	}
	dir := filepath.Dir(hermesProvidersPath(homeDir))
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	tmp := filepath.Join(dir, ".antigem_providers.json.tmp")
	if err := os.WriteFile(tmp, b, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, hermesProvidersPath(homeDir))
}

func findStoreProvider(f *storeFile, id string) (*storeProvider, int) {
	for i := range f.Providers {
		if f.Providers[i].ID == id {
			return &f.Providers[i], i
		}
	}
	return nil, -1
}

// migrateLegacyStore copies the shared store into Hermes' own one, once: the first build with an
// independent store must not lose the providers the user already saw in Hermes. It never
// overwrites an existing Hermes store, so later changes stay independent.
func migrateLegacyStore(homeDir string) {
	if _, err := os.Stat(hermesProvidersPath(homeDir)); err == nil {
		return
	}
	raw, err := os.ReadFile(legacyProvidersPath(homeDir))
	if err != nil {
		return
	}
	var legacy storeFile
	if json.Unmarshal(raw, &legacy) != nil || len(legacy.Providers) == 0 {
		return
	}
	_ = saveStore(homeDir, legacy)
}

// SeedProviders gives Hermes the endpoints the fork already understands, once, the same way the
// Claude and OpenCode stores are seeded. A marker keeps it one-shot: deleting a row later leaves
// it deleted instead of resurrecting it at the next start.
func SeedProviders(homeDir string) {
	migrateLegacyStore(homeDir)
	dir := filepath.Join(homeDir, ".hermes")
	marker := filepath.Join(dir, ".antigem_providers_seeded")
	if _, err := os.Stat(marker); err == nil {
		return
	}
	f := loadStore(homeDir)
	changed := false
	for _, p := range []storeProvider{opencodeGoProvider(), nvidiaProvider()} {
		if existing, _ := findStoreProvider(&f, p.ID); existing != nil {
			continue
		}
		f.Providers = append(f.Providers, p)
		changed = true
	}
	if changed {
		if err := saveStore(homeDir, f); err != nil {
			return
		}
	}
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return
	}
	_ = os.WriteFile(marker, []byte("1\n"), 0o600)
}

func opencodeGoProvider() storeProvider {
	return storeProvider{
		ID:               "opencode-go",
		Name:             "OpenCode Go",
		BaseURL:          "https://opencode.ai/inference/go/openai/v1",
		ModelsURL:        "https://opencode.ai/inference/go/openai/v1/models",
		OpenAIStyle:      true,
		DefaultContext:   262_144,
		DefaultMaxOutput: 8_192,
		Models: []storeModel{
			{ID: "deepseek-v4.1-flash", Name: "DeepSeek V4.1 Flash"},
			{ID: "glm-5.3-flash", Name: "GLM 5.3 Flash"},
			{ID: "kimi-k3", Name: "Kimi K3"},
			{ID: "grok-4.7", Name: "Grok 4.7"},
		},
	}
}

func nvidiaProvider() storeProvider {
	return storeProvider{
		ID:               "nvidia",
		Name:             "NVIDIA",
		BaseURL:          "https://integrate.api.nvidia.com/v1",
		ModelsURL:        "https://integrate.api.nvidia.com/v1/models",
		OpenAIStyle:      true,
		DefaultContext:   262_144,
		DefaultMaxOutput: 8_192,
		Models: []storeModel{
			{ID: "stepfun-ai/step-5-preview", Name: "Step 5 Preview", ContextLength: 1_048_576, MaxOutputTokens: 8_192},
			{ID: "minimaxai/minimax-m3.1-flash", Name: "MiniMax M3.1 Flash", ContextLength: 262_144, MaxOutputTokens: 8_192},
		},
	}
}

// cleanProvider trims the form's values and validates them; the id is derived from the name when
// the app adds a new row.
func cleanProvider(p *storeProvider) error {
	p.Name = strings.TrimSpace(p.Name)
	p.BaseURL = strings.TrimRight(strings.TrimSpace(p.BaseURL), "/")
	p.ModelsURL = strings.TrimSpace(p.ModelsURL)
	p.APIKey = strings.TrimSpace(p.APIKey)
	p.ID = strings.TrimSpace(p.ID)
	if p.ID == "" {
		p.ID = slug(p.Name)
	}
	if p.ID == "" || p.Name == "" || p.BaseURL == "" {
		return errors.New("name and base URL are required")
	}
	u, err := url.Parse(p.BaseURL)
	if err != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" {
		return errors.New("enter an http(s) base URL")
	}
	models := make([]storeModel, 0, len(p.Models))
	seen := make(map[string]bool, len(p.Models))
	for _, m := range p.Models {
		m.ID = strings.TrimSpace(m.ID)
		if m.ID == "" || seen[m.ID] {
			continue
		}
		if strings.TrimSpace(m.Name) == "" {
			m.Name = m.ID
		}
		seen[m.ID] = true
		models = append(models, m)
	}
	p.Models = models
	return nil
}

// slug turns a display name into a stable id: "OpenCode Go" -> "opencode-go".
func slug(s string) string {
	var b strings.Builder
	dash := true
	for _, r := range strings.ToLower(s) {
		switch {
		case (r >= 'a' && r <= 'z') || (r >= '0' && r <= '9'):
			b.WriteRune(r)
			dash = false
		default:
			if !dash {
				b.WriteByte('-')
				dash = true
			}
		}
	}
	return strings.Trim(b.String(), "-")
}
