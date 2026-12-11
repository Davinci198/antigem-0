package hermes

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestProviderNeedsKey(t *testing.T) {
	cases := []struct {
		name string
		p    *appProvider
		want bool
	}{
		{"remote without a key", &appProvider{ID: "opencode-go", Name: "OpenCode Go",
			BaseURL: "https://opencode.ai/inference/go/openai/v1"}, true},
		{"remote with a key", &appProvider{ID: "nvidia",
			BaseURL: "https://integrate.api.nvidia.com", APIKey: "nvapi-test"}, false},
		{"blank key is not a key", &appProvider{ID: "x", BaseURL: "https://example.com/v1", APIKey: "  "}, true},
		{"loopback needs none", &appProvider{ID: "omniroute", BaseURL: "http://127.0.0.1:20128/v1"}, false},
		{"localhost needs none", &appProvider{BaseURL: "http://localhost:8080/v1"}, false},
		{"nil provider", nil, false},
	}
	for _, c := range cases {
		if got := providerNeedsKey(c.p); got != c.want {
			t.Errorf("%s: providerNeedsKey = %v, want %v", c.name, got, c.want)
		}
	}
}

// A turn on a keyless remote provider must be refused in the bridge with a message the user can
// act on, instead of going out and coming back as the provider's own 401.
func TestProviderKeyProblemRefusesKeylessRemote(t *testing.T) {
	home := t.TempDir()
	writeProviderStore(t, home, []map[string]interface{}{
		{"id": "opencode-go", "name": "OpenCode Go",
			"base_url": "https://opencode.ai/inference/go/openai/v1", "api_key": "",
			"models": []map[string]string{{"id": "deepseek-v4.1-flash"}}},
		{"id": "omniroute", "name": "OmniRoute",
			"base_url": "http://127.0.0.1:20128/v1", "api_key": ""},
	})
	m := NewManager(home, "")

	msg, problem := m.providerKeyProblem(&Session{id: "s1", gwProviderID: "opencode-go"})
	if !problem {
		t.Fatal("a keyless remote provider must be refused")
	}
	if want := "OpenCode Go has no API key"; !strings.Contains(msg, want) {
		t.Errorf("message = %q, want it to name the provider and the missing key", msg)
	}

	if _, problem := m.providerKeyProblem(&Session{id: "s2", gwProviderID: "omniroute"}); problem {
		t.Error("a loopback provider must be allowed without a key")
	}
	if _, problem := m.providerKeyProblem(&Session{id: "s3"}); problem {
		t.Error("the Hermes default (no app provider) must not be touched")
	}
}

// session.create resolves-or-creates by title, so the title is the chat's Hermes identity. Two
// app chats with the same human title must not share it, and it must not change between calls
// (a chat keeps its Hermes session across app restarts).
func TestGatewayChatTitleIsStablePerConversation(t *testing.T) {
	a := &Session{id: "a", conversationID: "11111111-1111-1111-1111-111111111111", title: "New Chat", homeDir: "/root"}
	b := &Session{id: "b", conversationID: "22222222-2222-2222-2222-222222222222", title: "New Chat", homeDir: "/root"}

	ta, tb := gatewayChatTitle(a.conversationID), gatewayChatTitle(b.conversationID)
	if ta == tb {
		t.Fatalf("two conversations with the same title share the Hermes chat key %q", ta)
	}
	if got := gatewaySessionCreateParams(a)["title"]; got != ta {
		t.Errorf("create title = %v, want %q", got, ta)
	}
	if got := gatewayChatTitle(a.conversationID); got != ta {
		t.Errorf("the key must be stable across calls: %q != %q", got, ta)
	}
	if !strings.Contains(ta, a.conversationID) {
		t.Errorf("the key must carry the conversation id, got %q", ta)
	}
}

func TestHideInternalPresetRoutes(t *testing.T) {
	// The gateway reports the session's loopback route (the Kilo proxy) as a user-defined
	// provider: "Custom endpoint" with the whole catalog. The app must never see it.
	res := obj{
		"model":    "kilo-auto/free",
		"provider": "custom",
		"providers": []interface{}{
			map[string]interface{}{
				"name": "Custom endpoint", "slug": "custom",
				"api_url": "http://127.0.0.1:46477", "is_current": true,
				"models": []interface{}{"kilo-auto/free"},
			},
		},
	}
	out := hideInternalPresetRoutes(res)
	if kept, _ := out["providers"].([]interface{}); len(kept) != 0 {
		t.Fatalf("the loopback route must be dropped, kept %d", len(kept))
	}
	if _, ok := out["provider"]; ok {
		t.Error("no provider may be named once the only one is internal")
	}
	if _, ok := out["model"]; ok {
		t.Error("no model may be named once the only provider is internal")
	}
	// A real remote provider survives untouched.
	real := obj{
		"provider": "nvidia",
		"providers": []interface{}{
			map[string]interface{}{"name": "NVIDIA", "slug": "nvidia", "api_url": "https://integrate.api.nvidia.com"},
		},
	}
	if kept, _ := hideInternalPresetRoutes(real)["providers"].([]interface{}); len(kept) != 1 {
		t.Errorf("a remote provider must be kept, got %d", len(kept))
	}
}

func writeProviderStore(t *testing.T, home string, providers []map[string]interface{}) {
	t.Helper()
	path := appProvidersPath(home)
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		t.Fatal(err)
	}
	raw, err := json.Marshal(map[string]interface{}{"providers": providers})
	if err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(path, raw, 0o600); err != nil {
		t.Fatal(err)
	}
}
