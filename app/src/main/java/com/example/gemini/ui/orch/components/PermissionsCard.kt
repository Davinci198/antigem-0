package com.example.gemini.ui.orch.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.ui.orch.OrchSimpleColors

/** Commit / Push / Merge, each a card with its own switch and warning. */
@Composable
fun PermissionsCard(
    reviewOnly: Boolean,
    commit: Boolean,
    push: Boolean,
    merge: Boolean,
    onReviewOnly: (Boolean) -> Unit,
    onCommit: (Boolean) -> Unit,
    onPush: (Boolean) -> Unit,
    onMerge: (Boolean) -> Unit
) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        Text(
            "Tu decizi. Nimic nu se face fără bifa ta.",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        PermissionRow(
            title = "Doar review și opinii",
            on = reviewOnly,
            subtitle = "Subagenții citesc codul și scriu opinii. Fără modificări, fără commit, fără push, fără merge.",
            accent = OrchSimpleColors.Cyan,
            onChange = onReviewOnly
        )
        PermissionRow(
            title = "Commit",
            on = commit,
            subtitle = "Salvează munca în branch-ul task-ului (feat/orch-...). Sigur, nu atinge branch-ul principal.",
            accent = OrchSimpleColors.Green,
            enabled = !reviewOnly,
            onChange = onCommit
        )
        PermissionRow(
            title = "Push",
            on = push,
            subtitle = "Trimite branch-ul pe GitHub. Lasă nebifat dacă vrei să verifici tu mai întâi.",
            accent = OrchSimpleColors.Cyan,
            enabled = !reviewOnly,
            onChange = onPush
        )
        PermissionRow(
            title = "Merge",
            on = merge,
            subtitle = "Unește branch-ul în principal. Fără bifă, task-ul se oprește la Verdict / Review.",
            accent = OrchSimpleColors.Red,
            danger = true,
            enabled = !reviewOnly,
            onChange = onMerge
        )

        if (reviewOnly) {
            Warning(
                "Doar review: niciun fișier nu se modifică, nu se face commit, push sau merge. Rezultatul e un set de opinii.",
                OrchSimpleColors.Cyan
            )
        }
        if (!reviewOnly) {
            if (!commit) {
                Warning("Fără Commit, munca nu se salvează. Finish va fi blocat.", OrchSimpleColors.Red)
            }
            if (!commit && (push || merge)) {
                Warning(
                    "Push sau Merge bifate fără Commit: nu există branch salvat, deci nu au ce trimite sau uni.",
                    OrchSimpleColors.Amber
                )
            }
            if (merge) {
                Warning(
                    "Ai bifat Merge automat. După Verdict PASS, branch-ul va fi unit în principal și, dacă Push e bifat, trimis pe GitHub.",
                    OrchSimpleColors.Amber
                )
            }
            if (merge && !push) {
                Warning(
                    "Merge bifat dar Push nebifat -> merge-ul rămâne doar local (--no-push). Bifează și Push dacă vrei să ajungă pe GitHub.",
                    OrchSimpleColors.Cyan
                )
            }
            if (!merge) {
                Text(
                    "Cu Merge nebifat, fluxul se oprește la Verdict / Review. Tu alegi apoi dacă faci merge manual sau arhivezi fără merge.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    on: Boolean,
    subtitle: String,
    accent: Color,
    danger: Boolean = false,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (danger && on) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        border = androidx.compose.foundation.BorderStroke(
            if (danger) 2.dp else 1.dp,
            if (on) accent.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(0.dp))
                    Text(
                        if (on) "  PORNIT" else "  OPRIT",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (on) accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = on, onCheckedChange = onChange, enabled = enabled)
        }
    }
}

@Composable
private fun Warning(text: String, color: Color) {
    Card(colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))) {
        Text(
            text,
            modifier = Modifier.padding(10.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = color
        )
    }
}
