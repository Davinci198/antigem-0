package com.example.gemini.ui.settings.search

import androidx.compose.runtime.Composable
import com.example.gemini.ui.settings.SettingsSection

/**
 * The fork has no Settings search screen yet. This keeps the upstream-style tagged rows compiling:
 * the tags stay where the row is written, and the row is rendered unchanged.
 */
@Composable
fun SearchableSetting(
    section: SettingsSection,
    title: String,
    hint: String? = null,
    keywords: String? = null,
    page: String? = null,
    jarvis: String? = null,
    content: @Composable () -> Unit
) {
    content()
}
