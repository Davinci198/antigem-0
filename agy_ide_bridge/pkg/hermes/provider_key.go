package hermes

// A provider with no credential is not a routing problem: Hermes answers such a turn with the
// provider's own 401 ("custom rejected your API key… Invalid credential"), which reads like the
// app is broken and cannot be acted on. The bridge knows the key it would send, so it can refuse
// the turn up front and say exactly what is missing.
//
// A keyless provider is legitimate when the endpoint is local: a loopback OpenAI-compatible
// server (omni-route, llama.cpp, a harness on 127.0.0.1) takes no key by design. Everything
// remote needs one.

import (
	"net/url"
	"strings"
)

// providerNeedsKey reports whether an app provider cannot be called without a credential.
func providerNeedsKey(p *appProvider) bool {
	if p == nil || strings.TrimSpace(p.APIKey) != "" {
		return false
	}
	u, err := url.Parse(p.BaseURL)
	if err != nil {
		return false
	}
	switch strings.ToLower(u.Hostname()) {
	case "127.0.0.1", "localhost", "::1", "0.0.0.0":
		return false
	}
	return true
}

// providerDisplayName is what the app's provider page calls this provider.
func providerDisplayName(p *appProvider) string {
	if p == nil {
		return "This provider"
	}
	if strings.TrimSpace(p.Name) != "" {
		return p.Name
	}
	return p.ID
}

// providerKeyProblem returns the message a turn shows instead of calling the provider, and
// whether there is such a problem.
func (m *Manager) providerKeyProblem(s *Session) (string, bool) {
	s.mu.Lock()
	providerID := s.gwProviderID
	s.mu.Unlock()
	if providerID == "" || providerID == "nous" {
		return "", false
	}
	p := findAppProvider(m.homeDir, providerID)
	if !providerNeedsKey(p) {
		return "", false
	}
	return "⚠️ " + providerDisplayName(p) + " has no API key, so this model can't be reached. " +
		"Add the key in Settings → Providers, then send again — or pick a model from another provider.", true
}
