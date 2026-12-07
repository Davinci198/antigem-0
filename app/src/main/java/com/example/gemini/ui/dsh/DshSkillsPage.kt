package com.example.gemini.ui.dsh

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.agent.dsh.DshSkills
import com.example.gemini.ui.claude.ClaudeCard
import com.example.gemini.ui.components.DshAccent

/**
 * Settings → DeepSeek Harness → Skills.
 *
 * The upstream page is the shared AgentSkillsPanel (add from GitHub, update, turn off), which is built on the
 * app-wide skills client this fork does not have. What the fork can read itself is `$DSH_HOME/skills` on disk,
 * which is what this page lists: the same folder dsh loads its skills from.
 */
@Composable
fun DshSkillsSectionPage(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val skills = remember(tick) { DshSkills.list(context) }
    val dir = remember(tick) { DshSkills.skillsDir(context) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(DshL.dsh.settings.skillsTitle, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    DshMuted(DshL.dsh.settings.skillsSubtitle)
                }
                IconButton(onClick = { tick++ }) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh") }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                dir.path,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Psychology, null, tint = DshAccent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (skills.isEmpty()) "No skills yet" else "${skills.size} skill${if (skills.size == 1) "" else "s"} on disk",
                    fontWeight = FontWeight.Bold, fontSize = 14.sp
                )
            }
            if (skills.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "A skill is a folder with a SKILL.md in the harness's skills folder; dsh lists exactly those.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            skills.forEachIndexed { i, skill ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                Column(Modifier.fillMaxWidth().padding(top = if (i == 0) 8.dp else 0.dp)) {
                    Text(skill.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    if (skill.description.isNotBlank()) {
                        Text(
                            skill.description, fontSize = 11.5.sp, lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            maxLines = 3, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        skill.folder, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    )
                }
            }
        }
    }
}
