package hermes

// Hermes' own memory files (~/.hermes/memories): MEMORY.md, USER.md and anything else the agent
// writes there. The app's Hermes page reads and edits them directly; the Claude memory page keeps
// editing CLAUDE.md and its auto-memory notes, so the two agents no longer share a screen.

import (
	"encoding/json"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"
)

func (m *Manager) memoryDir() string {
	return filepath.Join(m.homeDir, ".hermes", "memories")
}

// handleMemory serves /api/hermes/memory: GET lists the files and returns one file's content,
// PUT writes a file (creating it when needed).
func (m *Manager) handleMemory(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		m.listMemory(w, r)
	case http.MethodPut:
		m.writeMemory(w, r)
	default:
		writeJSON(w, http.StatusMethodNotAllowed, obj{"success": false, "error": "method not allowed"})
	}
}

func (m *Manager) listMemory(w http.ResponseWriter, r *http.Request) {
	dir := m.memoryDir()
	files := make([]obj, 0, 8)
	if entries, err := os.ReadDir(dir); err == nil {
		for _, e := range entries {
			if e.IsDir() || strings.HasPrefix(e.Name(), ".") || strings.HasSuffix(e.Name(), ".tmp") {
				continue
			}
			info, err := e.Info()
			if err != nil {
				continue
			}
			files = append(files, obj{
				"name":     e.Name(),
				"size":     info.Size(),
				"modified": info.ModTime().UnixMilli(),
			})
		}
	}
	sort.Slice(files, func(i, j int) bool {
		// MEMORY.md is the one the user usually wants; the rest follows alphabetically.
		ni, nj := files[i]["name"].(string), files[j]["name"].(string)
		if ni == "MEMORY.md" {
			return nj != "MEMORY.md"
		}
		if nj == "MEMORY.md" {
			return false
		}
		return ni < nj
	})
	name := strings.TrimSpace(r.URL.Query().Get("file"))
	if name == "" && len(files) > 0 {
		name = files[0]["name"].(string)
	}
	content := ""
	if name != "" {
		if !safeMemoryName(name) {
			writeJSON(w, http.StatusBadRequest, obj{"success": false, "error": "invalid memory file name"})
			return
		}
		if raw, err := os.ReadFile(filepath.Join(dir, name)); err == nil {
			content = string(raw)
		}
	}
	writeJSON(w, http.StatusOK, obj{
		"success": true,
		"dir":     dir,
		"files":   files,
		"file":    name,
		"content": content,
	})
}

func (m *Manager) writeMemory(w http.ResponseWriter, r *http.Request) {
	var body struct {
		File    string `json:"file"`
		Content string `json:"content"`
	}
	// A memory file is a note, not an upload: 2 MiB is far above anything the agent writes.
	if err := json.NewDecoder(io.LimitReader(r.Body, 2<<20)).Decode(&body); err != nil {
		writeJSON(w, http.StatusBadRequest, obj{"success": false, "error": "file and content are required"})
		return
	}
	body.File = strings.TrimSpace(body.File)
	if !safeMemoryName(body.File) {
		writeJSON(w, http.StatusBadRequest, obj{"success": false, "error": "invalid memory file name"})
		return
	}
	dir := m.memoryDir()
	if err := os.MkdirAll(dir, 0o700); err != nil {
		writeJSON(w, http.StatusInternalServerError, obj{"success": false, "error": "cannot create the memory directory"})
		return
	}
	path := filepath.Join(dir, body.File)
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, []byte(body.Content), 0o600); err != nil {
		writeJSON(w, http.StatusInternalServerError, obj{"success": false, "error": "cannot write the memory file"})
		return
	}
	if err := os.Rename(tmp, path); err != nil {
		_ = os.Remove(tmp)
		writeJSON(w, http.StatusInternalServerError, obj{"success": false, "error": "cannot replace the memory file"})
		return
	}
	writeJSON(w, http.StatusOK, obj{"success": true, "file": body.File, "modified": time.Now().UnixMilli()})
}

// safeMemoryName keeps the write inside ~/.hermes/memories: one plain file name, no path parts.
func safeMemoryName(name string) bool {
	return name != "" && len(name) <= 128 &&
		!strings.ContainsAny(name, `/\`) &&
		!strings.Contains(name, "..") &&
		!strings.HasPrefix(name, ".")
}
