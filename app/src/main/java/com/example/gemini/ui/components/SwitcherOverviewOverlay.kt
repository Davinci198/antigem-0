package com.example.gemini.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.gemini.AppViewMode
import com.example.gemini.R
import com.example.gemini.theme.ClaudeTerracotta

data class OverviewEntry(
    val mode: AppViewMode,
    val labelRes: Int,
    val icon: ImageVector
)

@Composable
fun SwitcherOverviewOverlay(
    currentViewMode: AppViewMode,
    onDismiss: () -> Unit,
    onSelect: (AppViewMode) -> Unit
) {
    val entries = listOf(
        OverviewEntry(AppViewMode.CHAT, R.string.comp_switcher_chat, Icons.Outlined.ChatBubbleOutline),
        OverviewEntry(AppViewMode.IDE, R.string.comp_switcher_ide, Icons.Outlined.Code),
        OverviewEntry(AppViewMode.TERMINAL, R.string.comp_switcher_terminal, Icons.Outlined.Terminal),
        OverviewEntry(AppViewMode.BROWSER, R.string.comp_switcher_browser, Icons.Outlined.Language),
        OverviewEntry(AppViewMode.NOTES, R.string.comp_switcher_notes, Icons.Outlined.EditNote),
        OverviewEntry(AppViewMode.FILES, R.string.comp_switcher_files, Icons.Outlined.FolderOpen),
        OverviewEntry(AppViewMode.RUN, R.string.comp_switcher_run, Icons.Outlined.PlayArrow),
        OverviewEntry(AppViewMode.DSH_WEB, R.string.comp_switcher_dsh, Icons.Outlined.Code),
        OverviewEntry(AppViewMode.PRIVATE_SPACE, R.string.comp_switcher_private, Icons.Outlined.Shield),
        OverviewEntry(AppViewMode.TEAMS, R.string.comp_switcher_teams, Icons.Outlined.Groups)
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(1000f)
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onDismiss)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 12.dp,
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(min = 220.dp, max = 320.dp)
                .clickable(enabled = false, onClick = {})
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.comp_switcher_overview_title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                entries.forEach { entry ->
                    val selected = entry.mode == currentViewMode
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) ClaudeTerracotta.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(entry.mode)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = entry.icon,
                                contentDescription = null,
                                tint = if (selected) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = androidx.compose.ui.res.stringResource(entry.labelRes),
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
