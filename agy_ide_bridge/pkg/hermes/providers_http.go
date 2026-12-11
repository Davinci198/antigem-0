package hermes

// HTTP surface of Hermes' own provider store: list, create/edit, delete.
// The shape follows the Claude page's endpoints so the app has one mental model,
// but every call reads and writes ~/.hermes/antigem_providers.json only.

import (
	"encoding/json"
	"net/http"
	"strings"
)

// handleProviders serves /api/hermes/providers and /api/hermes/providers/{id}.
func (m *Manager) handleProviders(w http.ResponseWriter, r *http.Request, rest string) {
	id, _, _ := strings.Cut(rest, "/")
	switch {
	case id == "" && r.Method == http.MethodGet:
		f := loadStore(m.homeDir)
		views := make([]obj, 0, len(f.Providers))
		for _, p := range f.Providers {
			views = append(views, providerView(p))
		}
		writeJSON(w, http.StatusOK, obj{"success": true, "providers": views})
	case id == "" && (r.Method == http.MethodPost || r.Method == http.MethodPut):
		var p storeProvider
		if err := json.NewDecoder(r.Body).Decode(&p); err != nil {
			writeJSON(w, http.StatusBadRequest, obj{"success": false, "error": "provider object required"})
			return
		}
		if err := cleanProvider(&p); err != nil {
			writeJSON(w, http.StatusBadRequest, obj{"success": false, "error": err.Error()})
			return
		}
		f := loadStore(m.homeDir)
		if existing, at := findStoreProvider(&f, p.ID); existing != nil {
			// A blank key in the form means "keep the saved one": the bridge never sends it back,
			// so the editor cannot pre-fill it.
			if p.APIKey == "" {
				p.APIKey = existing.APIKey
			}
			f.Providers[at] = p
		} else {
			f.Providers = append(f.Providers, p)
		}
		if err := saveStore(m.homeDir, f); err != nil {
			writeJSON(w, http.StatusInternalServerError, obj{"success": false, "error": "cannot save the provider store: " + err.Error()})
			return
		}
		writeJSON(w, http.StatusOK, obj{"success": true, "provider": providerView(p)})
	case id != "" && r.Method == http.MethodDelete:
		f := loadStore(m.homeDir)
		_, at := findStoreProvider(&f, id)
		if at < 0 {
			writeJSON(w, http.StatusNotFound, obj{"success": false, "error": "no such provider"})
			return
		}
		f.Providers = append(f.Providers[:at], f.Providers[at+1:]...)
		if err := saveStore(m.homeDir, f); err != nil {
			writeJSON(w, http.StatusInternalServerError, obj{"success": false, "error": "cannot save the provider store: " + err.Error()})
			return
		}
		writeJSON(w, http.StatusOK, obj{"success": true})
	default:
		writeJSON(w, http.StatusMethodNotAllowed, obj{"success": false, "error": "method not allowed"})
	}
}

// providerView is the row the app may see: the key never leaves the bridge, only its last four
// characters, and a nil model list is sent as an empty one so the page never has to null-check.
func providerView(p storeProvider) obj {
	v := obj{
		"id":                 p.ID,
		"name":               p.Name,
		"base_url":           p.BaseURL,
		"models_url":         p.ModelsURL,
		"openai_style":       p.OpenAIStyle,
		"default_context":    p.DefaultContext,
		"default_max_output": p.DefaultMaxOutput,
	}
	if k := p.APIKey; k != "" {
		v["api_key_hint"] = "…" + k[max(0, len(k)-4):]
	}
	models := make([]obj, 0, len(p.Models))
	for _, mm := range p.Models {
		models = append(models, obj{
			"id":                mm.ID,
			"name":              mm.Name,
			"context_length":    mm.ContextLength,
			"max_output_tokens": mm.MaxOutputTokens,
		})
	}
	v["models"] = models
	return v
}
