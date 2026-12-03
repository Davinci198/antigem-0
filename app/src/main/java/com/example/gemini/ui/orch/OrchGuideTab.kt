package com.example.gemini.ui.orch

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.gemini.R
import com.example.gemini.ui.components.MarkdownContent

/** The offline guide that ships with the app; no WebView and no network. */
@Composable
fun OrchGuideTab() {
    val context = LocalContext.current
    val text = remember {
        runCatching {
            context.resources.openRawResource(R.raw.orch_guide_ro).bufferedReader().use { it.readText() }
        }.getOrDefault("The guide could not be read.")
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        MarkdownContent(content = text, modifier = Modifier.fillMaxWidth())
    }
}
