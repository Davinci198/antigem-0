package com.example.gemini.ui.attention

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.attention.AgentNotifier
import com.example.gemini.data.attention.AttentionHub
import kotlinx.coroutines.launch

/**
 * In-app banner, ported from upstream ui/attention/AttentionBanner.kt. The ported backend already exposes the
 * banner state ([AgentNotifier.banner]); this composable renders it over whatever screen is current, driven by
 * the same AttentionHub state as the shade notifications (no new notification system).
 *
 * It shows the waiting item's Approve / Deny or question options in-line (AttentionHub.answer), plus an Open
 * action. Open goes through AttentionHub.openInApp (MainActivity installs the handler: switch to CHAT and
 * select the conversation) and then dismisses the banner.
 */
@Composable
fun AttentionBanner(modifier: Modifier = Modifier) {
    val banner by AgentNotifier.banner.collectAsState()
    val b = banner ?: return
    val scope = rememberCoroutineScope()
    val onSurface = MaterialTheme.colorScheme.onSurface

    Surface(
        modifier = modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        tonalElevation = 2.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    b.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { AgentNotifier.dismissBanner(b.key) }) {
                    Text("✕", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                b.text,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = onSurface.copy(alpha = 0.75f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            val item = b.item
            if (item != null && b.canAnswer) {
                if (AttentionHub.isYesNo(item)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val r = AttentionHub.answer(b.chatId, item.id, "approve", agentHint = b.agent)
                                    if (r.isSuccess) AgentNotifier.dismissBanner(b.key)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.notif_approve))
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val r = AttentionHub.answer(b.chatId, item.id, "deny", agentHint = b.agent)
                                    if (r.isSuccess) AgentNotifier.dismissBanner(b.key)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.notif_deny))
                        }
                    }
                } else if (item.options.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item.options.take(2).forEach { option ->
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val r = AttentionHub.answer(b.chatId, item.id, "answer", answer = option, agentHint = b.agent)
                                        if (r.isSuccess) AgentNotifier.dismissBanner(b.key)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(option, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = {
                        AttentionHub.openInApp(b.chatId, b.agent)
                        AgentNotifier.dismissBanner(b.key)
                    }
                ) {
                    Text(stringResource(R.string.notif_open), fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
