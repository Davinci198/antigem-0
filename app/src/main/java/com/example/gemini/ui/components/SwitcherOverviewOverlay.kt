package com.example.gemini.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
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

private enum class OverviewLayout { GRID_2, GRID_3, LIST }

/** Three small drawn buttons rather than icon-pack names: the core icon set does not guarantee ViewList. */
@Composable
private fun LayoutGlyph(layout: OverviewLayout) {
    val tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
    when (layout) {
        OverviewLayout.LIST -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (i in 0 until 3) Box(Modifier.size(width = 14.dp, height = 2.dp).background(tint))
        }
        OverviewLayout.GRID_2, OverviewLayout.GRID_3 -> {
            val cells = if (layout == OverviewLayout.GRID_2) 2 else 3
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (row in 0 until cells) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (col in 0 until cells) Box(Modifier.size(3.dp).background(tint))
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewCard(entry: OverviewEntry, selected: Boolean, onClick: () -> Unit) {
    val accent = ClaudeTerracotta
    val foreground = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) accent else foreground.copy(alpha = 0.12f),
        ),
        modifier = Modifier
            .padding(4.dp)
            .aspectRatio(0.72f)
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxSize()) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = muted.copy(alpha = 0.30f),
                modifier = Modifier.align(Alignment.Center).size(56.dp),
            )
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = entry.icon,
                        contentDescription = null,
                        tint = if (selected) accent else muted,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(entry.labelRes),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) accent else foreground,
                    )
                }
                Text(
                    text = stringResource(R.string.comp_switcher_card_hint),
                    fontSize = 10.sp,
                    color = muted,
                )
            }
        }
    }
}

@Composable
private fun OverviewRow(entry: OverviewEntry, selected: Boolean, onClick: () -> Unit) {
    val accent = ClaudeTerracotta
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        ),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(entry.labelRes),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.comp_switcher_card_hint),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The full-screen page overview opened from the floating switcher. Cards are a single ordered set in
 * three layouts (2-column, 3-column, list), with the selected page marked by the app's accent. Tapping
 * a card selects the page and closes the overview; the X does only the latter.
 */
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
    var layout by remember { mutableStateOf(OverviewLayout.GRID_3) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(1000f)
            .background(MaterialTheme.colorScheme.background)
            .clickable(enabled = false, onClick = {})
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.comp_switcher_overview_title),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.comp_switcher_hint_tap),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            RoundedCornerShape(12.dp),
                        )
                        .padding(4.dp),
                ) {
                    for (item in OverviewLayout.entries) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (item == layout) ClaudeTerracotta.copy(alpha = 0.22f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                            modifier = Modifier.clickable { layout = item },
                        ) {
                            Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                LayoutGlyph(item)
                            }
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.comp_switcher_overview_close),
                    )
                }
            }

            when (layout) {
                OverviewLayout.LIST -> LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(entries.size) { index ->
                        val entry = entries[index]
                        OverviewRow(
                            entry = entry,
                            selected = entry.mode == currentViewMode,
                            onClick = { onSelect(entry.mode); onDismiss() },
                        )
                    }
                }
                OverviewLayout.GRID_2, OverviewLayout.GRID_3 -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (layout == OverviewLayout.GRID_2) 2 else 3),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(entries.size) { index ->
                        val entry = entries[index]
                        OverviewCard(
                            entry = entry,
                            selected = entry.mode == currentViewMode,
                            onClick = { onSelect(entry.mode); onDismiss() },
                        )
                    }
                }
            }
        }
    }
}
