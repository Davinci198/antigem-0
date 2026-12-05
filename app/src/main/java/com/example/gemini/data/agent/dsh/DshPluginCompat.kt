package com.example.gemini.data.agent.dsh

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Rewrites the one call that cannot work inside AntiGem's container.
 *
 * The dsh-our-free-model plugin asks os.networkInterfaces() on every /summary to offer a LAN relay
 * address. Under AntiGem's proot that syscall answers EACCES (errno 13), the handler throws, the
 * route returns 500 and the panel shows "Cannot reach the plugin backend". The relay is a desktop
 * convenience, so a container has no addresses to offer; the plugin is patched upstream too, and
 * this keeps an already-installed copy working.
 *
 * Version-guarded like DshCompatPatch: an unknown source shape is left alone and logged, never
 * half-patched.
 */
internal object DshPluginCompat {

    private const val TAG = "DshPluginCompat"
    private const val PACKAGE = "dsh-our-free-model"

    private const val ORIGINAL = "    return rankLanAddresses(os.networkInterfaces())"

    private val PATCHED = listOf(
        "    let interfaces = {}",
        "    try {",
        "      interfaces = os.networkInterfaces()",
        "    } catch {",
        "      interfaces = {}",
        "    }",
        "    try {",
        "      return rankLanAddresses(interfaces)",
        "    } catch {",
        "      return []",
        "    }",
    ).joinToString("\n")

    /** Patches every installed copy; returns how many files it changed. */
    fun apply(context: Context): Int = applyIn(DshMaintenance.rootfs(context))

    internal fun applyIn(rootfs: File): Int {
        val file = File(rootfs, "root/.dsh/profiles/sdk/node_modules/$PACKAGE/index.js")
        if (!file.isFile) return 0
        val source = runCatching { file.readText() }.getOrNull() ?: return 0
        if (source.contains("let interfaces = {}")) return 0
        if (!source.contains(ORIGINAL)) {
            Log.w(TAG, "unknown $PACKAGE source shape; leaving it untouched")
            return 0
        }
        return runCatching {
            file.writeText(source.replace(ORIGINAL, PATCHED))
            Log.i(TAG, "patched $PACKAGE for the container (network interfaces)")
            1
        }.getOrElse { error ->
            Log.w(TAG, "could not patch $PACKAGE: ${error.message}")
            0
        }
    }
}
