package com.example.gemini.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Paid
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.domain.model.TokenUsage
import java.util.Locale

/**
 * What a reply cost, in the shape the original app shows: the model, the tokens it read and wrote, the cache it
 * reused, the total and the wall time.
 *
 * Exists because the chat's one-line pill answers "how big was this?" and nothing more, while a cached reply is
 * mostly cache: the percentage is the only number that explains why a 15k-token prompt felt instant. The rows the
 * agent did not report are left out instead of being printed as zero.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TokenUsageDetailsSheet(
    usage: TokenUsage,
    onViewPayload: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
    val info = MaterialTheme.colorScheme.primary
    val success = MaterialTheme.colorScheme.tertiary
    val warning = MaterialTheme.colorScheme.secondary
    val plain = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = stringResource(R.string.msg_reply_details),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.msg_reply_details_sub),
                fontSize = 12.sp,
                color = muted,
            )
            Spacer(Modifier.height(16.dp))

            val model = usage.model?.takeIf { it.isNotBlank() }
            if (model != null) {
                SurfaceCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Memory, contentDescription = null, tint = muted, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.msg_token_model), fontSize = 11.sp, color = muted)
                            Text(
                                text = model.substringAfterLast('/'),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                            )
                            if (model.contains('/')) {
                                Text(
                                    text = stringResource(R.string.msg_token_provider, model.substringBeforeLast('/')),
                                    fontSize = 11.5.sp,
                                    color = muted,
                                )
                            }
                        }
                        IconButton(onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Model", model))
                            Toast.makeText(context, context.getString(R.string.msg_token_model_copied), Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.msg_token_copy_model),
                                tint = muted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            SurfaceCard {
                val rows = buildList {
                    add(Triple(Icons.Outlined.Download, stringResource(R.string.msg_token_input) to grouped(usage.promptTokens), info))
                    add(Triple(Icons.Outlined.Upload, stringResource(R.string.msg_token_output) to grouped(usage.outputTokens), success))
                    if (usage.cachedTokens > 0) {
                        val cachePct = if (usage.promptTokens + usage.cachedTokens > 0) {
                            (usage.cachedTokens * 100.0 / (usage.promptTokens + usage.cachedTokens)).toInt()
                        } else 0
                        add(
                            Triple(
                                Icons.Outlined.Bolt,
                                stringResource(R.string.msg_token_cache) to stringResource(
                                    R.string.msg_token_cache_pct,
                                    grouped(usage.cachedTokens),
                                    cachePct,
                                ),
                                warning,
                            )
                        )
                    }
                    if (usage.cacheCreationTokens > 0) {
                        add(Triple(Icons.Outlined.Bolt, stringResource(R.string.msg_token_cache_write) to grouped(usage.cacheCreationTokens), warning))
                    }
                    val total = usage.totalTokens.takeIf { it > 0 }
                        ?: (usage.promptTokens + usage.outputTokens + usage.cachedTokens + usage.cacheCreationTokens)
                    add(Triple(Icons.Outlined.Functions, stringResource(R.string.msg_token_total) to grouped(total), plain))
                    if (usage.durationMs > 0) {
                        add(Triple(Icons.Outlined.Timer, stringResource(R.string.msg_token_time) to durationText(usage.durationMs), plain))
                    }
                    val cost = usage.costUsd
                    if (cost != null && cost > 0) {
                        add(Triple(Icons.Outlined.Paid, stringResource(R.string.msg_token_cost) to formatCostFull(cost), plain))
                    }
                }
                Column {
                    rows.forEachIndexed { index, (icon, labelToValue, color) ->
                        if (index > 0) {
                            androidx.compose.foundation.layout.Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                            Text(
                                text = labelToValue.first,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = labelToValue.second,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = plain,
                            )
                        }
                    }
                }
            }

            if (onViewPayload != null) {
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        onDismiss()
                        onViewPayload()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.msg_token_view_payload))
                }
            }
        }
    }
}

/** The rounded container the sheet's two blocks share. */
@Composable
private fun SurfaceCard(content: @Composable () -> Unit) {
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) { content() }
    }
}

/** US grouping for every count, exactly like the original sheet: 8,574 never 8.574. */
private fun grouped(n: Int): String = String.format(Locale.US, "%,d", n)

/** `850 ms` / `2.6 s` / `1 min 5 s`, truncated the way the original formats it. */
private fun durationText(ms: Long): String = when {
    ms < 1_000 -> "$ms ms"
    ms < 60_000 -> String.format(Locale.US, "%.1f s", ms / 1000.0)
    else -> String.format(Locale.US, "%d min %d s", ms / 60_000, (ms % 60_000) / 1000)
}

/** Costs under a cent keep their significant digits instead of collapsing to $0.00. */
internal fun formatCostFull(cost: Double): String {
    if (!(cost > 0)) return "$0.00"
    val decimals = (kotlin.math.ceil(-kotlin.math.log10(cost)).toInt() + 1).coerceIn(6, 12)
    val text = String.format(Locale.US, "%.${decimals}f", cost).trimEnd('0')
    val shown = text.length - text.indexOf('.') - 1
    return "$" + text + "0".repeat((2 - shown).coerceAtLeast(0))
}
