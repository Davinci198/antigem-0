package com.example.gemini.ui.dsh

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.domain.model.QueuedMessage

/**
 * What is waiting behind the running turn, right above the composer.
 *
 * The harness chat takes a message while it answers and runs it when the current turn ends. Without this strip the
 * message simply vanished into the queue until it ran, which reads as "my message was lost". Each chip is the
 * message's first words and takes it back out of the queue when tapped.
 */
@Composable
fun DshQueuedStrip(
    items: List<QueuedMessage>,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.dsh_queued_count, items.size),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = muted,
        )
        items.take(3).forEach { message ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.clickable { onDelete(message.id) },
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp, end = 5.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = message.text.replace('\n', ' ').trim().take(28),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    )
                    if (message.attachmentCount > 0) {
                        Text("+${message.attachmentCount}", fontSize = 10.sp, color = muted)
                    }
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.dsh_queued_remove),
                        tint = muted,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        if (items.size > 3) {
            Text("+${items.size - 3}", fontSize = 11.sp, color = muted)
        }
    }
}
