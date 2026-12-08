package com.example.gemini.data.agent.dsh

import android.content.Context
import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * The plugin bundles the harness loads for the `sdk` profile, and a way to switch one off.
 *
 * DSH composes a profile from the bundles listed in `profiles/sdk/package.json` under
 * `dsh.profile.bundles`, then applies `cordis.patch.yml`. Removing a bundle from that list is the
 * exact, reversible way to disable it: an `id`-targeted patch entry would need the bundle's internal
 * id, which is not the package name. The removed names are kept beside the profile so the switch can
 * be flipped back even after an update rewrote it.
 */
object DshPlugins {

    private const val DISABLED_FILE = "antigem-disabled-bundles.json"
    private const val TAG = "DshPlugins"

    /**
     * The bundles a profile cannot boot without: the base composition (agent, tools, model routes) and the app
     * surface that answers the SDK frames on stdin. Switching either off leaves a profile that composes nothing -
     * the harness prints "waiting for service: tools", never answers `initialize`, and exits 0, which looks exactly
     * like a dead chat while the web profile (a different `bundles` list) keeps working.
     */
    private val REQUIRED_BUNDLES = setOf("@deepseek-ai/dsh-base", "@deepseek-ai/dsh-sdk-app")
    private val json = Json { prettyPrint = true }

    data class Bundle(val name: String, val enabled: Boolean, val required: Boolean = false)

    fun profileDir(context: Context): File =
        File(DshMaintenance.rootfs(context), DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles/sdk")

    private fun packageFile(context: Context) = File(profileDir(context), "package.json")

    private fun disabledFile(context: Context) = File(profileDir(context), DISABLED_FILE)

    /** Every bundle the profile knows, on or off, the way DSH would load them. */
    fun bundles(context: Context): List<Bundle> {
        val enabled = readBundles(packageFile(context))
        val disabled = readDisabled(context)
        return (enabled + disabled).distinct().map { Bundle(it, it in enabled, it in REQUIRED_BUNDLES) }
    }

    /**
     * Turns a bundle on or off. Returns a line for the screen, because the change only takes effect
     * the next time the harness boots.
     */
    fun setEnabled(context: Context, name: String, enabled: Boolean): String {
        if (!enabled && name in REQUIRED_BUNDLES) {
            return "$name is required: without it the sdk profile composes nothing and the chat never answers. " +
                "Only an optional bundle (a plugin such as free-pi) can be switched off."
        }
        val file = packageFile(context)
        if (!file.isFile) return "No sdk profile yet - open a DSH chat once, then try again."
        val current = readBundles(file).toMutableList()
        val disabled = readDisabled(context).toMutableSet()
        if (enabled) {
            if (name in current) return "$name is already on."
            current += name
            disabled -= name
        } else {
            if (name !in current) return "$name is already off."
            current -= name
            disabled += name
        }
        return runCatching {
            writeBundles(file, current)
            writeDisabled(context, disabled)
            val state = if (enabled) "on" else "off"
            "$name is now $state; it applies the next time the harness starts."
        }.getOrElse { "Could not update the profile: ${it.message}" }
    }

    /**
     * Restores a required bundle that is missing from `dsh.profile.bundles`, and returns whether it had to.
     *
     * Called before a chat boots: the guard that keeps one switch in Settings from making the chat silently dead.
     * The names are removed from the disabled list too, so the page cannot put it back into that state.
     */
    fun ensureBootable(context: Context): Boolean {
        val file = packageFile(context)
        if (!file.isFile) return false
        val current = readBundles(file)
        val missing = REQUIRED_BUNDLES.filter { it !in current }
        if (missing.isEmpty()) return false
        val disabled = readDisabled(context).toMutableSet()
        val wrote = runCatching {
            writeBundles(file, current + missing)
            disabled -= missing.toSet()
            writeDisabled(context, disabled)
        }.isSuccess
        if (wrote) {
            Log.w(TAG, "the sdk profile was missing ${missing.joinToString()}; restored it (nothing composes without it)")
        } else {
            Log.w(TAG, "could not restore ${missing.joinToString()} in the sdk profile")
        }
        return wrote
    }

    /**
     * Adds [name] to the bundle list of [profileName] when that profile has neither switched it on nor off.
     *
     * A plugin whose whole content is its patch (an agent preset) composes nothing unless its name is listed in
     * `dsh.profile.bundles`. The app offers it once, at install time: a user who switched it off has it in the disabled
     * list, and that choice is not overridden on the next session.
     */
    fun offerBundle(context: Context, profileName: String, name: String): Boolean {
        val profileDir = File(
            DshMaintenance.rootfs(context),
            DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles/$profileName"
        )
        val file = File(profileDir, "package.json")
        if (!file.isFile) return false
        val current = readBundles(file)
        if (name in current || name in readDisabled(context)) return false
        return runCatching {
            writeBundles(file, current + name)
            true
        }.getOrDefault(false)
    }

    /** True when [profileName]'s bundle list already names [name]. */
    fun isBundled(context: Context, profileName: String, name: String): Boolean {
        val file = File(
            File(
                DshMaintenance.rootfs(context),
                DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles/$profileName"
            ),
            "package.json",
        )
        return name in readBundles(file)
    }

    /**
     * Records a plugin as a real dependency of [profileName], the way `dsh plugin add` does.
     *
     * The plugin manager lists a bundle as installed only when the profile's `dependencies` name it; a name
     * that lives only in `dsh.profile.bundles` composes but shows up as an orphan in the Plugins page (no
     * Install/Remove, no owner). The value is the `link:` path of the copy this app writes into the
     * profile's own `node_modules`, which is exactly what `dsh plugin add <folder>` records.
     *
     * Returns true when the manifest changed.
     */
    fun offerDependency(context: Context, profileName: String, name: String): Boolean {
        val profileDir = File(
            DshMaintenance.rootfs(context),
            DshGuestPaths.DSH_HOME.trimStart('/') + "/profiles/$profileName"
        )
        val file = File(profileDir, "package.json")
        if (!file.isFile) return false
        val spec = "link:" + DshGuestPaths.DSH_HOME.trimEnd('/') + "/profiles/$profileName/node_modules/$name"
        return runCatching {
            val root = Json.parseToJsonElement(file.readText()).jsonObject
            val deps = root["dependencies"] as? JsonObject ?: JsonObject(emptyMap())
            val recorded = (deps[name] as? JsonPrimitive)?.content
            if (recorded == spec) return@runCatching false
            val newDeps = buildJsonObject {
                deps.forEach { (key, value) -> if (key != name) put(key, value) }
                put(name, JsonPrimitive(spec))
            }
            val newRoot = buildJsonObject {
                root.forEach { (key, value) -> if (key != "dependencies") put(key, value) }
                put("dependencies", newDeps)
            }
            file.writeText(json.encodeToString(JsonObject.serializer(), newRoot) + "\n")
            true
        }.getOrDefault(false)
    }

    private fun readBundles(file: File): List<String> {
        if (!file.isFile) return emptyList()
        return runCatching {
            val root = Json.parseToJsonElement(file.readText()).jsonObject
            val dsh = root["dsh"] as? JsonObject
            val profile = dsh?.get("profile") as? JsonObject
            val list = profile?.get("bundles") as? JsonArray ?: return@runCatching emptyList()
            list.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { text -> text.isNotBlank() } }
        }.getOrDefault(emptyList())
    }

    private fun writeBundles(file: File, bundles: List<String>) {
        val root = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return
        val dsh = root["dsh"] as? JsonObject ?: JsonObject(emptyMap())
        val profile = dsh["profile"] as? JsonObject ?: JsonObject(emptyMap())
        val newProfile = buildJsonObject {
            profile.forEach { (key, value) -> if (key != "bundles") put(key, value) }
            put("bundles", JsonArray(bundles.map { JsonPrimitive(it) }))
        }
        val newDsh = buildJsonObject {
            dsh.forEach { (key, value) -> if (key != "profile") put(key, value) }
            put("profile", newProfile)
        }
        val newRoot = buildJsonObject {
            root.forEach { (key, value) -> if (key != "dsh") put(key, value) }
            put("dsh", newDsh)
        }
        file.writeText(json.encodeToString(JsonObject.serializer(), newRoot) + "\n")
    }

    private fun readDisabled(context: Context): Set<String> {
        val file = disabledFile(context)
        if (!file.isFile) return emptySet()
        return runCatching {
            val list = Json.parseToJsonElement(file.readText()) as? JsonArray ?: return@runCatching emptySet()
            list.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { text -> text.isNotBlank() } }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun writeDisabled(context: Context, names: Set<String>) {
        val file = disabledFile(context)
        file.parentFile?.mkdirs()
        // Package names need no escaping beyond quotes; a plain array is easier to read than an encoder here.
        val body = names.sorted().joinToString(prefix = "[\n  ", postfix = "\n]\n", separator = ",\n  ") {
            "\"" + it.replace("\"", "\\\"") + "\""
        }
        file.writeText(body)
    }
}
