package com.example.gemini.data.files

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Whether AntiGem's home appears in Android's file picker.
 *
 * The provider is declared disabled in the manifest, so nothing is exposed until the user turns it
 * on: enabling the component is a package-manager change, no restart needed. Turning it off removes
 * it from every app's Open/Save dialog immediately.
 */
object FilesInOtherApps {

    private fun component(context: Context) =
        ComponentName(context.packageName, HomeDocumentsProvider::class.java.name)

    fun isEnabled(context: Context): Boolean = runCatching {
        context.packageManager.getComponentEnabledSetting(component(context)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }.getOrDefault(false)

    /** Returns the new state, or null when the package manager refused the change. */
    fun setEnabled(context: Context, enabled: Boolean): Boolean? = runCatching {
        context.packageManager.setComponentEnabledSetting(
            component(context),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        enabled
    }.getOrNull()
}
