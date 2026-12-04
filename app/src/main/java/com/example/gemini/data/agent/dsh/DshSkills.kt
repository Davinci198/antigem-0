package com.example.gemini.data.agent.dsh

import android.content.Context
import java.io.File

/**
 * The skills the harness has on disk, read the same way the harness reads them.
 *
 * A skill is a folder under `$DSH_HOME/skills` with a `SKILL.md` whose frontmatter carries a name
 * and a description; the harness lists exactly those. Reading the folder needs no harness process,
 * which is what makes a native list possible at all.
 */
object DshSkills {

    data class Skill(val name: String, val description: String, val folder: String)

    private val FRONTMATTER = Regex("^---\\s*\\n([\\s\\S]*?)\\n---", RegexOption.MULTILINE)

    fun skillsDir(context: Context): File =
        File(DshMaintenance.rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/skills")

    fun list(context: Context): List<Skill> {
        val dir = skillsDir(context)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { folder ->
                val file = File(folder, "SKILL.md")
                if (!file.isFile) return@mapNotNull null
                val text = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
                val head = FRONTMATTER.find(text)?.groupValues?.get(1).orEmpty()
                val name = field(head, "name").ifBlank { folder.name }
                val description = field(head, "description")
                Skill(name, description, folder.name)
            }
            .sortedBy { it.name.lowercase() }
    }

    /** `name: value` on one frontmatter line; multi-line YAML blocks are not used by these files. */
    private fun field(frontmatter: String, key: String): String =
        frontmatter.lineSequence()
            .firstOrNull { it.trimStart().startsWith("$key:") }
            ?.substringAfter(':')
            ?.trim()
            ?.trim('"', '\'')
            .orEmpty()
}
