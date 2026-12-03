package com.example.gemini.data.orch

import android.content.Context

/**
 * The checkout the orchestrator's git verbs must use. Chosen in the panel because the container's
 * `~/dev/antigem` is not always a git repository (it is also the agents' workspace), and the user
 * may keep the repo under a different folder in `~/dev`.
 */
object OrchRepoPreference {
    private const val FILE = "orch_panel"
    private const val KEY = "repo_path"

    fun get(context: Context): String =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()

    fun set(context: Context, path: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, path.trim())
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    /** An absolute path with no traversal segments; the shell quoting is the second line of defence. */
    fun valid(path: String): Boolean =
        path.startsWith("/") && path.length in 2..240 && !path.contains("..") &&
            path.all { it.isLetterOrDigit() || it in "/._- " }
}
