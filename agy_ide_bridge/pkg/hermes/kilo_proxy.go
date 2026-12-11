package hermes

// Kilo Free runs on https://api.kilo.ai/api/gateway and answers 200 only when the request
// carries NO Authorization header: any non-empty bearer (including the "no-key-required"
// placeholder Hermes uses for a keyless custom provider) is rejected with 401 INVALID_TOKEN.
// Hermes' OpenAI client always sends the bearer it was given, so the gateway can never talk to
// Kilo directly. This file starts a loopback-only proxy that forwards the few OpenAI endpoints
// Hermes needs and drops the Authorization header on the way out.

import (
	"io"
	"log"
	"net"
	"net/http"
	"sync"
	"time"
)

const kiloGatewayBase = "https://api.kilo.ai/api/gateway"

// kiloProxyPaths are the only suffixes the proxy will forward. A fixed allowlist (instead of
// "anything after the prefix") keeps this from becoming an open relay to arbitrary paths.
// Both spellings are listed because Hermes' OpenAI client appends /chat/completions to the base
// URL while the bridge's own probe helper appends /v1/chat/completions.
var kiloProxyPaths = map[string]bool{
	"/chat/completions":    true,
	"/v1/chat/completions": true,
	"/models":              true,
	"/v1/models":           true,
	"/embeddings":          true,
	"/v1/embeddings":       true,
}

// kiloProxy owns the lazy loopback listener and the upstream client.
type kiloProxy struct {
	once sync.Once
	base string // http://127.0.0.1:<port>, "" when the listener could not start
	err  error

	client *http.Client
}

func newKiloProxy() *kiloProxy {
	return &kiloProxy{
		client: &http.Client{
			// No overall timeout: a streamed completion can legitimately run for minutes.
			// Only the wait for response headers is bounded.
			Transport: &http.Transport{
				Proxy:                 nil, // loopback -> Kilo must never ride a device proxy
				MaxIdleConnsPerHost:   4,
				IdleConnTimeout:       90 * time.Second,
				ResponseHeaderTimeout: 120 * time.Second,
				ForceAttemptHTTP2:     true,
			},
		},
	}
}

// URL returns the base URL Hermes should use for a Kilo route, starting the listener on first
// use. An empty string means the proxy is unavailable and the caller must keep the old route.
func (p *kiloProxy) URL() string {
	p.once.Do(p.start)
	if p.err != nil {
		return ""
	}
	return p.base
}

func (p *kiloProxy) start() {
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		p.err = err
		log.Printf("[hermes-kilo] proxy listener failed: %v", err)
		return
	}
	p.base = "http://" + ln.Addr().String()
	mux := http.NewServeMux()
	mux.HandleFunc("/", p.serve)
	go func() {
		// Loopback only, no TLS: the gateway and this process share the app's network namespace.
		if err := http.Serve(ln, mux); err != nil {
			log.Printf("[hermes-kilo] proxy stopped: %v", err)
		}
	}()
	log.Printf("[hermes-kilo] proxy listening on %s", p.base)
}

func (p *kiloProxy) serve(w http.ResponseWriter, r *http.Request) {
	if !kiloProxyPaths[r.URL.Path] {
		http.NotFound(w, r)
		return
	}
	if r.Method != http.MethodPost && !(r.Method == http.MethodGet && r.URL.Path == "/models") {
		w.Header().Set("Allow", "POST, GET")
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}
	target := kiloGatewayBase + r.URL.Path
	req, err := http.NewRequestWithContext(r.Context(), r.Method, target, r.Body)
	if err != nil {
		http.Error(w, "bad request", http.StatusBadRequest)
		return
	}
	// Forward only what an OpenAI-compatible endpoint needs. In particular the Authorization
	// header is intentionally absent: that is the whole point of this proxy.
	for _, h := range []string{"Content-Type", "Accept", "User-Agent"} {
		if v := r.Header.Get(h); v != "" {
			req.Header.Set(h, v)
		}
	}
	resp, err := p.client.Do(req)
	if err != nil {
		log.Printf("[hermes-kilo] upstream error for %s: %v", r.URL.Path, err)
		http.Error(w, "upstream request failed", http.StatusBadGateway)
		return
	}
	defer resp.Body.Close()
	for _, h := range []string{"Content-Type", "Cache-Control"} {
		if v := resp.Header.Get(h); v != "" {
			w.Header().Set(h, v)
		}
	}
	w.WriteHeader(resp.StatusCode)
	// Stream straight through and flush each chunk: Hermes renders SSE tokens as they arrive.
	flusher, _ := w.(http.Flusher)
	buf := make([]byte, 32*1024)
	for {
		n, readErr := resp.Body.Read(buf)
		if n > 0 {
			if _, writeErr := w.Write(buf[:n]); writeErr != nil {
				return
			}
			if flusher != nil {
				flusher.Flush()
			}
		}
		if readErr != nil {
			if readErr != io.EOF {
				log.Printf("[hermes-kilo] stream copy ended: %v", readErr)
			}
			return
		}
	}
}

// kiloProxyBaseURL starts (once) and returns the proxy base URL for a Kilo route.
func (m *Manager) kiloProxyBaseURL() string {
	m.kiloOnce.Do(func() { m.kilo = newKiloProxy() })
	return m.kilo.URL()
}

// routeForProvider returns the provider as the gateway should use it. Kilo Free is the one
// endpoint that cannot be called with a bearer token, so it is routed through the loopback
// proxy that strips it; every other provider is returned unchanged.
func (m *Manager) routeForProvider(p *appProvider) *appProvider {
	if !isKiloRoute(p) {
		return p
	}
	base := m.kiloProxyBaseURL()
	if base == "" {
		return p // proxy unavailable: keep the old (broken) route rather than none at all
	}
	route := *p
	route.BaseURL = base
	return &route
}

func isKiloRoute(p *appProvider) bool {
	return p != nil && hermesBuiltinProvider(p.BaseURL) != ""
}

// gatewayRoute is the (provider, base_url, api_key) triple a gateway session must carry for this
// app provider. Kilo rides "custom" pointing at the loopback proxy; anything else keeps the old
// mapping (a Hermes builtin slug with no wire key, or a plain custom endpoint).
func (m *Manager) gatewayRoute(p *appProvider) (provider, baseURL, apiKey string) {
	if !isKiloRoute(p) {
		return "custom", p.BaseURL, p.APIKey
	}
	if base := m.kiloProxyBaseURL(); base != "" {
		return "custom", base, "no-key-required"
	}
	return hermesBuiltinProvider(p.BaseURL), "", ""
}
