package com.example.gemini.data.agent.dsh

/**
 * The 15 MCP quick presets from upstream's `DshMcpPage`, with the exact names.
 *
 * [serverId] is non-null only when this fork's own bridge already serves the
 * endpoint (`AndroidLocalBridgeServer`): those presets are real toggles over
 * the existing `disabled_servers` store and `DshProfilePatch.mcpClients` rows.
 * The rest need upstream's `POST /api/dsh/config {"mcp":[...]}` and custom
 * server CRUD; our bridge does not implement it, so the screen shows them as
 * unavailable instead of pretending a tile added a server.
 */
internal data class DshMcpPreset(
    val name: String,
    val subtitle: String,
    val serverId: String? = null,
)

internal object DshMcpPresets {
    val all: List<DshMcpPreset> = listOf(
        DshMcpPreset("Custom plugin (MCP)", "Pick an installed plugin"),
        DshMcpPreset("Plugin developer", "Build and test AntiGem plugins", "custom_plugin_developer"),
        DshMcpPreset("Mini app developer", "Build and test signed mini apps"),
        DshMcpPreset("Browser", "Control the in-app browser", "browser"),
        DshMcpPreset("Terminal", "Run commands in the terminal", "terminal"),
        DshMcpPreset("Android automation", "Tap, type and read this phone", "android_automation"),
        DshMcpPreset("Network Interceptor", "Capture and inspect network traffic"),
        DshMcpPreset("Notes & To-Dos", "Read and edit your notes", "notes"),
        DshMcpPreset("Jarvis", "Voice control of this app"),
        DshMcpPreset("Theme", "Create and switch app themes", "theme"),
        DshMcpPreset("Language", "Translate the app and add languages"),
        DshMcpPreset("Pet packs", "Install pet tool packs"),
        DshMcpPreset("Stitch", "Google Stitch UI design (needs API key)"),
        DshMcpPreset("REA", "Reverse engineering for APKs and native code"),
        DshMcpPreset("Custom server", "Any remote HTTP or local command"),
    )

    /** True when the preset can be applied through the local profile patch, no bridge config needed. */
    fun isLocal(name: String): Boolean = all.firstOrNull { it.name == name }?.serverId != null
}
