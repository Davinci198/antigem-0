package com.example.gemini.debug

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.util.Log

/**
 * Starts [DebugServer] before the app's own code runs.
 *
 * A `ContentProvider` is created by the system ahead of `Application.onCreate`, which is exactly when the failures
 * worth inspecting happen. It is shipped in every build of this fork on purpose: the app on the phone is the release
 * one, and asking for a second, debuggable APK just to look at its state is a step nobody takes when something is
 * broken. The endpoint itself is loopback-only and needs a per-launch token (see [DebugServer]).
 */
class DebugBootstrapProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val ctx = context?.applicationContext ?: return false
        // Only the main process serves: the app also starts short-lived helper processes, and a second server would
        // fight the first for the port.
        val process = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName() else ctx.packageName
        if (process != ctx.packageName) return false
        return runCatching {
            DebugServer.start(ctx)
            true
        }.getOrElse {
            Log.w(DebugServer.TAG, "could not start: ${it.message}")
            false
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
