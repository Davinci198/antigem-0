package com.example.gemini.ui.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.gemini.data.file.FsRoots
import com.example.gemini.data.local.LocalEnvironmentManager
import java.io.File
import java.util.Locale

/**
 * Hands a Files item to another app: "Open with another app" (ACTION_VIEW) and "Share"
 * (ACTION_SEND), both through a chooser and both over a content:// URI.
 *
 * ## Why the paths need translating
 * [FilesScreen] holds the paths the IDE bridge printed, and the bridge runs inside the app's
 * proot rootfs (see [FsRoots]). The same bytes sit elsewhere on the Android host:
 *
 * - `/sdcard/…` is shared storage, bound into the rootfs at `/sdcard` and spelled
 *   `/storage/emulated/0/…` on the host (`--bind=/storage/emulated/0:/sdcard` in
 *   LocalEnvironmentManager.buildProotInvocation).
 * - `/root/…` is the rootfs home, `filesDir/ubuntu/root/…` on the host — the rootfs is
 *   `filesDir/ubuntu` (LocalEnvironmentManager.getUbuntuRootDir) and the bridge itself
 *   names that tree when it explains where DSH lives.
 * - `/root/workspace/…` is the one exception: the app's own Termux home is bound over it
 *   (`filesDir/home:/root/workspace`), so those files are the host home, not the rootfs copy.
 *   That bind is why the workspace prefix is checked before the generic `/root` one.
 * - The `termux` flavor runs the bridge without proot, so its paths are already host paths
 *   under `filesDir/home` ([FsRoots.homePath]); those are used as they are.
 *
 * Everything else maps to null, and the caller shows `files_share_unavailable` instead of an
 * intent that would fail in the other app: paths outside the two trees (system directories,
 * `/data`, another app's sandbox), paths carrying a `..` segment, and volumes other than the
 * primary emulated one.
 *
 * ## Why content:// and never file://
 * Android refuses `file://` URI grants to other apps, so a `FileProvider` URI is the only
 * form that actually reaches the target. [contentUri] therefore never falls back to
 * [Uri.fromFile]; when FileProvider has no matching `<paths>` root the action is refused.
 */
object FileShare {

    private const val TAG = "FileShare"

    /** Shared storage as the Android host spells it. */
    private const val HOST_STORAGE = "/storage/emulated/0"

    /** The host file behind a Files path, or null when this app has no host file for it. */
    fun hostFile(context: Context, path: String): File? {
        val expanded = FsRoots.expandHome(context, path).trim()
        if (expanded.isEmpty()) return null
        // The bridge lists `filepath.Clean(dir)`; a ".." would make the prefix checks below
        // lie, so the segment is refused outright — the same rule FsRoots.isAllowed applies.
        if (expanded.split('/').any { it == ".." }) return null

        val home = FsRoots.homePath(context)
        // Only the standard flavor keeps its home inside the rootfs; the termux one answers
        // with a real host path, which is taken verbatim.
        val rootfsHome = home == FsRoots.BRIDGE_HOME

        if (!rootfsHome && (expanded == home || expanded.startsWith("$home/"))) return File(expanded)

        storageFile(expanded)?.let { return it }

        if (rootfsHome) {
            val workspace = "${FsRoots.BRIDGE_HOME}/workspace"
            if (expanded == workspace || expanded.startsWith("$workspace/")) {
                return File(
                    LocalEnvironmentManager.getHomeDir(context),
                    expanded.removePrefix(workspace).trimStart('/')
                )
            }
            if (expanded == FsRoots.BRIDGE_HOME || expanded.startsWith("${FsRoots.BRIDGE_HOME}/")) {
                return File(
                    File(LocalEnvironmentManager.getUbuntuRootDir(context), "root"),
                    expanded.removePrefix(FsRoots.BRIDGE_HOME).trimStart('/')
                )
            }
        }
        return null
    }

    /**
     * The file's MIME type from its extension; the wildcard type is used only when the
     * extension says nothing, so an unknown suffix still reaches the open-with chooser.
     * The bridge sends the extension with its dot (".png"), so both forms are accepted.
     */
    fun mimeType(name: String, ext: String): String {
        val suffix = ext.trim().removePrefix(".").ifBlank {
            name.substringAfterLast('.', "").trim()
        }
        if (suffix.isEmpty()) return "*/*"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(suffix.lowercase(Locale.US)) ?: "*/*"
    }

    /**
     * ACTION_VIEW through a chooser titled [title], so the picker really lists the apps that
     * can take this file. Returns false when nothing was started.
     */
    fun openWith(context: Context, path: String, name: String, ext: String, title: String): Boolean {
        val file = readableFile(context, path) ?: return false
        val uri = contentUri(context, file) ?: return false
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType(name, ext))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launch(context, view, title)
    }

    /**
     * ACTION_SEND with the file as EXTRA_STREAM, through a chooser titled [title]. Returns
     * false when nothing was started.
     */
    fun share(context: Context, path: String, name: String, ext: String, title: String): Boolean {
        val file = readableFile(context, path) ?: return false
        val uri = contentUri(context, file) ?: return false
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType(name, ext)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launch(context, send, title)
    }

    /** Shared storage in either spelling, as the host path. */
    private fun storageFile(path: String): File? = when {
        path == FsRoots.DEVICE_STORAGE || path.startsWith("${FsRoots.DEVICE_STORAGE}/") ->
            File(HOST_STORAGE + path.removePrefix(FsRoots.DEVICE_STORAGE))
        path == HOST_STORAGE || path.startsWith("$HOST_STORAGE/") -> File(path)
        path == "/storage/self/primary" || path.startsWith("/storage/self/primary/") ->
            File(HOST_STORAGE + path.removePrefix("/storage/self/primary"))
        else -> null
    }

    /** Refuses anything this app could not read itself, so the target app never gets a dead URI. */
    private fun readableFile(context: Context, path: String): File? {
        val file = hostFile(context, path) ?: return null
        if (!file.isFile || !file.canRead()) {
            Log.w(TAG, "Refusing a path this app cannot read: ${file.absolutePath}")
            return null
        }
        return file
    }

    /** The content:// URI for [file], or null when FileProvider has no root for it. */
    private fun contentUri(context: Context, file: File): Uri? = try {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "No FileProvider root covers ${file.absolutePath}: ${e.message}")
        null
    }

    private fun launch(context: Context, intent: Intent, title: String): Boolean {
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No app can handle ${intent.action}: ${e.message}")
            false
        }
    }
}
