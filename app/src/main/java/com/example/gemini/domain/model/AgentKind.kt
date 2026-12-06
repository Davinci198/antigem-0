package com.example.gemini.domain.model

/** Which coding agent owns a conversation. Fixed when the conversation is created. */
enum class AgentKind {
    AGY,
    CLAUDE,
    HERMES,
    OPENCODE,

    /** DeepSeek Harness (`dsh`), driven over its SDK profile. */
    DEEPSEEK_HARNESS,

    /** Codex agent (no in-app backend yet; name reserved for Teams/orch interop). */
    CODEX,

    /** Local/non-remote agent marker (no in-app backend yet; name reserved for interop). */
    LOCAL
}
