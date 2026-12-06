package com.example.gemini.data.teams

import android.content.Context
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.data.teams.store.TeamFiles
import com.example.gemini.data.teams.store.TeamsDb
import kotlinx.serialization.Serializable

/**
 * The real work behind the Teams ⋮ menu. The screen owns no files; every action here goes through
 * the same [TeamFiles] / [TeamsDb] the rest of Teams uses, so nothing is a decorative toggle.
 *
 * Import merges: it never deletes the teams or members already on disk. Routines are listed from
 * the database but no scheduler exists yet, so the UI must label that screen as read-only.
 */
object TeamsAdminActions {

    @Serializable
    data class Bundle(
        val schema: Int = 1,
        val exportedAt: Long = System.currentTimeMillis(),
        val company: CompanySettings = CompanySettings(),
        val teams: List<Team> = emptyList(),
        val members: List<Member> = emptyList(),
    )

    data class Imported(val teams: Int, val members: Int)

    private fun files(context: Context): TeamFiles =
        TeamFiles.under(LocalEnvironmentManager.getHomeDir(context.applicationContext))

    fun settings(context: Context): CompanySettings = files(context).readCompany()

    fun updateSettings(context: Context, change: (CompanySettings) -> CompanySettings): CompanySettings {
        val store = files(context)
        val next = change(store.readCompany())
        store.writeCompany(next)
        return next
    }

    /** Pause everyone is only meaningful when dispatch checks it; see OrchTeamsState.dispatch. */
    fun paused(context: Context): Boolean = settings(context).paused

    fun setPaused(context: Context, value: Boolean): Boolean =
        updateSettings(context) { it.copy(paused = value) }.paused

    fun export(context: Context): String {
        val store = files(context)
        return TeamJson.encodeToString(
            Bundle.serializer(),
            Bundle(
                company = store.readCompany(),
                teams = store.listTeams(),
                members = store.listMembers(),
            ),
        )
    }

    fun import(context: Context, json: String): Imported {
        val bundle = TeamJson.decodeFromString<Bundle>(json)
        require(bundle.schema == 1) { "Unsupported Teams export schema: ${bundle.schema}" }
        require(bundle.teams.isNotEmpty() || bundle.members.isNotEmpty()) { "The export contains no teams or members" }
        val store = files(context)
        // Local settings are never replaced by an import: an export can carry them for reference, but a
        // bundle from someone else must not silently reset this device's pause / tools / fresh-chat rules.
        bundle.members.forEach { member ->
            val capped = member.copy(
                access = if (Access.rank(member.access) > Access.rank(Access.EDIT)) Access.EDIT else member.access,
                accessCeiling = if (Access.rank(member.accessCeiling) > Access.rank(Access.EDIT)) Access.EDIT else member.accessCeiling,
            )
            store.writeMember(capped)
        }
        bundle.teams.forEach(store::writeTeam)
        return Imported(bundle.teams.size, bundle.members.size)
    }

    /** Read-only: a routine has a stored schedule, but this build has no runner to fire it. */
    fun routines(context: Context): List<Routine> {
        val db = TeamsDb(context.applicationContext, files(context).dbFile)
        return try {
            db.routines()
        } finally {
            db.close()
        }
    }
}
