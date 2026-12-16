package com.example.gemini.data.agent.dsh

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Installs the plugins this app ships into the harness profiles it boots.
 *
 * Both travel in the APK's assets, built from `dsh-plugins/` by the Gradle Sync task, so there is one copy of each
 * bundle in the repository and not two that drift:
 *
 * - `@local/dsh-antigem` — the app's own MCP servers as a *thing*: its manifest, locale, docs and icon in the
 *   harness's plugin list. Its rows work without it (DshProfilePatch writes them with this launch's port and key), so
 *   its name stays out of the profile's bundle list.
 * - `@local/dsh-full-persistent-preset` — an agent preset: the "Full" composition plus a persistent bash shell. A
 *   preset is only composed when its bundle is listed, so the first install offers it to the web profile (the GUI that
 *   has the preset picker); a user who switched it off in Settings has it in the disabled list and that choice wins.
 *
 * A marker file carries each plugin's version, and a matching marker means the copy is skipped: this runs before
 * every session.
 */
object DshPluginInstaller {

    private const val TAG = "DshPluginInstaller"
    private const val MARKER = ".antigem-plugin-version"

    /** Written beside [MARKER] when this copy's bundle was offered; the copy deletes both on a version change. */
    private const val MARKER_OFFERED = ".antigem-bundle-offered"

    /** One bundle copied from assets into `<profile>/node_modules/<packageName>`. */
    private data class BundledPlugin(
        val assetDir: String,
        val packageName: String,
        val version: String,
        /**
         * The profiles whose `dsh.profile.bundles` should list this plugin. A preset only composes when listed, and
         * only the profile that brings `dsh-agent-preset-registry` can mount it — the web profile (the GUI's preset
         * picker). Listing it in the sdk profile would add a row that waits for a service that profile never has.
         */
        val bundles: Set<String> = emptySet()
    )

    private val plugins = listOf(
        BundledPlugin("dsh-antigem", "@local/dsh-antigem", DshPluginVersion.VERSION),
        BundledPlugin(
            "dsh-full-persistent-preset",
            "@local/dsh-full-persistent-preset",
            DshPluginVersion.PRESET_VERSION,
            bundles = setOf("web")
        )
    )

    /** The installed `dsh-antigem` version, or null when it is not there. */
    fun installedVersion(context: Context): String? = markerVersion(context, "@local/dsh-antigem")

    fun installed(context: Context): Boolean = installedVersion(context) != null

    /**
     * Copies every shipped plugin into every profile the app starts, unless that plugin's marker already says its
     * version. Returns true when files were written.
     */
    fun install(context: Context, force: Boolean = false): Boolean {
        val profiles = listOf("sdk", "web")
            .map { File(root(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles/$it") }
            .filter { it.isDirectory }
        if (profiles.isEmpty()) {
            Log.i(TAG, "no harness profile on disk yet; the plugins wait for the first session")
            return false
        }
        var wrote = false
        profiles.forEach { profile ->
            plugins.forEach { plugin ->
                val target = File(profile, "node_modules/${plugin.packageName}")
                val marker = File(target, MARKER)
                val upToDate = !force && runCatching { marker.readText().trim() }.getOrNull() == plugin.version
                if (!upToDate) {
                    runCatching {
                        if (target.exists() && !target.deleteRecursively()) error("cannot replace $target")
                        copyAssets(context, plugin.assetDir, target)
                        marker.writeText(plugin.version)
                        wrote = true
                        Log.i(TAG, "installed ${plugin.packageName} ${plugin.version} into ${profile.name}")
                    }.onFailure { Log.w(TAG, "could not install ${plugin.packageName} into ${profile.name}: ${it.message}") }
                }
                // A bundle is offered once per copied version: the plugin manager "disables" one by dropping it
                // from `dsh.profile.bundles`, so re-offering every boot would silently undo the user's switch.
                // The copy deletes this marker with the rest of the directory, which is what a new version is.
                // Nothing is offered unless the copy is really on disk: a bundle whose files are missing makes
                // the harness refuse to boot, which is far worse than a plugin that shows up late.
                val offeredMarker = File(target, MARKER_OFFERED)
                val firstOffer = !offeredMarker.isFile
                val listed = DshPlugins.isBundled(context, profile.name, plugin.packageName)
                val present = File(target, "package.json").isFile
                if (profile.name in plugin.bundles && present && (listed || firstOffer)) {
                    if (DshPlugins.offerBundle(context, profile.name, plugin.packageName)) {
                        wrote = true
                        Log.i(TAG, "offered ${plugin.packageName} to the ${profile.name} profile")
                    }
                    // The bundle list makes it compose; the dependency entry is what makes the plugin
                    // manager show it as installed (and removable) instead of an orphan row, which is what
                    // `dsh plugin add` writes when one installs a bundle from a folder.
                    if (DshPlugins.offerDependency(context, profile.name, plugin.packageName)) {
                        wrote = true
                        Log.i(TAG, "recorded ${plugin.packageName} as a dependency of the ${profile.name} profile")
                    }
                    runCatching { offeredMarker.writeText(plugin.version) }
                }
            }
        }
        return wrote
    }

    private fun root(context: Context): File = File(context.filesDir, "ubuntu")

    private fun markerVersion(context: Context, packageName: String): String? {
        val profiles = File(root(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles")
        return listOf("sdk", "web").firstNotNullOfOrNull { name ->
            runCatching { File(profiles, "$name/node_modules/$packageName/$MARKER").readText().trim() }
                .getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    private fun copyAssets(context: Context, from: String, to: File) {
        val assets = context.assets
        val children = assets.list(from).orEmpty()
        if (children.isEmpty()) {
            // A file, not a directory: assets.list returns nothing for both, so the stream decides.
            to.parentFile?.mkdirs()
            assets.open(from).use { input -> to.outputStream().use { input.copyTo(it) } }
            return
        }
        to.mkdirs()
        children.forEach { child -> copyAssets(context, "$from/$child", File(to, child)) }
    }
}

/** One place for each plugin's version: the bundle's manifest and the app must not disagree. */
object DshPluginVersion {
    const val VERSION = "1.1.0"

    /**
     * `@local/dsh-full-persistent-preset`, the agent preset copied from the original app.
     *
     * 1.1.0 drops the plain `tool-bash`/`tool-pwsh` rows: the persistent group registers the same tool names in
     * the same scope, and 0.2.2-rc.5 refuses the whole preset with `tool "bash" is already registered`.
     * 1.2.0 makes it the Romanian preset (name, description and a persona that answers in Romanian).
     */
    const val PRESET_VERSION = "1.2.0"
}
