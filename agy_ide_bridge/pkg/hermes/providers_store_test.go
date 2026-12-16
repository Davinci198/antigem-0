package hermes

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestSeedProvidersKeepsStoreIndependent(t *testing.T) {
	home := t.TempDir()
	// A legacy Claude store exists: the first run copies it, then Hermes owns its rows.
	if err := os.MkdirAll(filepath.Join(home, ".claude"), 0o700); err != nil {
		t.Fatal(err)
	}
	legacy := `{"providers":[{"id":"legacy","name":"Legacy","base_url":"https://legacy.test/v1","api_key":"sk-old","models":[{"id":"m"}]}]}`
	if err := os.WriteFile(legacyProvidersPath(home), []byte(legacy), 0o600); err != nil {
		t.Fatal(err)
	}

	SeedProviders(home)

	f := loadStore(home)
	if findID(f, "legacy") < 0 {
		t.Fatalf("legacy provider was not migrated: %+v", f.Providers)
	}
	if findID(f, "opencode-go") < 0 || findID(f, "nvidia") < 0 {
		t.Fatalf("seeded rows missing: %+v", f.Providers)
	}

	// A later edit in the Hermes store never rewrites the Claude one.
	f.Providers = append(f.Providers, storeProvider{ID: "only-hermes", Name: "Only Hermes", BaseURL: "https://only.test/v1"})
	if err := saveStore(home, f); err != nil {
		t.Fatal(err)
	}
	raw, err := os.ReadFile(legacyProvidersPath(home))
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(raw), "only-hermes") {
		t.Fatal("a Hermes row leaked into the Claude store")
	}

	// The marker makes the seed one-shot: a deleted row stays deleted.
	f = loadStore(home)
	f = removeStoreProvider(f, "opencode-go")
	if err := saveStore(home, f); err != nil {
		t.Fatal(err)
	}
	SeedProviders(home)
	if findID(loadStore(home), "opencode-go") >= 0 {
		t.Fatal("the seed resurrected a deleted row")
	}
}

func TestProvidersEndpointCRUD(t *testing.T) {
	home := t.TempDir()
	m := &Manager{homeDir: home}

	body := `{"name":"My Provider","base_url":"https://api.test/v1","api_key":"sk-secret-1234","models":[{"id":"a"},{"id":"b","name":"B"}]}`
	rec := httptest.NewRecorder()
	m.handleProviders(rec, httptest.NewRequest(http.MethodPost, "/providers", strings.NewReader(body)), "")
	if rec.Code != http.StatusOK {
		t.Fatalf("save: %d %s", rec.Code, rec.Body.String())
	}

	rec = httptest.NewRecorder()
	m.handleProviders(rec, httptest.NewRequest(http.MethodGet, "/providers", nil), "")
	var list struct {
		Providers []map[string]interface{} `json:"providers"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &list); err != nil {
		t.Fatal(err)
	}
	if len(list.Providers) != 1 {
		t.Fatalf("got %d providers", len(list.Providers))
	}
	row := list.Providers[0]
	if row["id"] != "my-provider" {
		t.Errorf("id = %v", row["id"])
	}
	if row["api_key_hint"] != "…1234" {
		t.Errorf("hint = %v", row["api_key_hint"])
	}
	if _, leaked := row["api_key"]; leaked {
		t.Error("the full key left the bridge")
	}

	// An edit with a blank key keeps the saved one.
	edit := `{"id":"my-provider","name":"My Provider","base_url":"https://api.test/v1","models":[{"id":"a"}]}`
	rec = httptest.NewRecorder()
	m.handleProviders(rec, httptest.NewRequest(http.MethodPost, "/providers", strings.NewReader(edit)), "")
	if rec.Code != http.StatusOK {
		t.Fatalf("edit: %d %s", rec.Code, rec.Body.String())
	}
	if p, _ := findStoreProvider(ptr(loadStore(home)), "my-provider"); p == nil || p.APIKey != "sk-secret-1234" {
		t.Fatalf("blank key did not keep the saved one: %+v", p)
	}

	rec = httptest.NewRecorder()
	m.handleProviders(rec, httptest.NewRequest(http.MethodDelete, "/providers/my-provider", nil), "my-provider")
	if rec.Code != http.StatusOK {
		t.Fatalf("delete: %d %s", rec.Code, rec.Body.String())
	}
	if findID(loadStore(home), "my-provider") >= 0 {
		t.Fatal("provider survived the delete")
	}
}

func TestMemoryEndpointRoundTrip(t *testing.T) {
	home := t.TempDir()
	m := &Manager{homeDir: home}

	rec := httptest.NewRecorder()
	m.handleMemory(rec, httptest.NewRequest(http.MethodPut, "/memory", strings.NewReader(`{"file":"MEMORY.md","content":"first note"}`)))
	if rec.Code != http.StatusOK {
		t.Fatalf("write: %d %s", rec.Code, rec.Body.String())
	}

	rec = httptest.NewRecorder()
	m.handleMemory(rec, httptest.NewRequest(http.MethodGet, "/memory?file=MEMORY.md", nil))
	var got struct {
		Dir     string `json:"dir"`
		Content string `json:"content"`
		Files   []struct {
			Name string `json:"name"`
		} `json:"files"`
	}
	if err := json.Unmarshal(rec.Body.Bytes(), &got); err != nil {
		t.Fatal(err)
	}
	if got.Content != "first note" {
		t.Errorf("content = %q", got.Content)
	}
	if len(got.Files) != 1 || got.Files[0].Name != "MEMORY.md" {
		t.Errorf("files = %+v", got.Files)
	}
	if !strings.Contains(got.Dir, ".hermes/memories") {
		t.Errorf("dir = %q", got.Dir)
	}

	// Path traversal is refused; the write stays inside the memories directory.
	rec = httptest.NewRecorder()
	m.handleMemory(rec, httptest.NewRequest(http.MethodPut, "/memory", strings.NewReader(`{"file":"../escape.md","content":"x"}`)))
	if rec.Code != http.StatusBadRequest {
		t.Fatalf("traversal accepted: %d %s", rec.Code, rec.Body.String())
	}
}

func findID(f storeFile, id string) int {
	_, at := findStoreProvider(&f, id)
	return at
}

func removeStoreProvider(f storeFile, id string) storeFile {
	if _, at := findStoreProvider(&f, id); at >= 0 {
		f.Providers = append(f.Providers[:at], f.Providers[at+1:]...)
	}
	return f
}

func ptr(f storeFile) *storeFile { return &f }
