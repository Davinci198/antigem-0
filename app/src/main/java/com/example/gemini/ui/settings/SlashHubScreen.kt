package com.example.gemini.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R

/**
 * The Comenzi slash hub: the orchestrator is a sibling subsection here, not a row inside the slash
 * command list. One tap opens either the existing / command editor or the orchestrator panel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlashHubScreen(onOpenSlash: () -> Unit, onOpenOrchestrator: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.slash_hub_intro),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HubCard(
            title = stringResource(R.string.settings_slash_title),
            subtitle = stringResource(R.string.settings_slash_subtitle),
            onClick = onOpenSlash
        )
        HubCard(
            title = stringResource(R.string.orch_section_title),
            subtitle = stringResource(R.string.orch_section_subtitle),
            onClick = onOpenOrchestrator
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HubCard(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
