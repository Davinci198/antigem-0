package com.example.gemini.ui.files

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.daemon.IdeApiClient
import java.util.Locale

/** Characters shown before the preview is cut off; the whole file still goes to the IDE. */
private const val PREVIEW_CHAR_LIMIT = 20_000

private sealed class PreviewState {
    object Loading : PreviewState()
    data class Text(val content: String) : PreviewState()
    data class Binary(val size: Long) : PreviewState()
    data class TooLarge(val size: Long) : PreviewState()
    object Failed : PreviewState()
}

/**
 * Read-only preview of one file, shown over the Files screen so a tap does not lose the folder.
 * It reuses `readFileDetailed`, so it inherits the same 5 MB read cap and category detection as
 * the IDE editor; nothing here writes to the file.
 */
@Composable
fun FilePreviewSheet(
    path: String,
    name: String,
    onOpenInIde: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current

    var state by remember(path) { mutableStateOf<PreviewState>(PreviewState.Loading) }

    LaunchedEffect(path) {
        state = PreviewState.Loading
        val read = IdeApiClient.readFileDetailed(path)
        state = when {
            read == null -> PreviewState.Failed
            read.category == "text" -> PreviewState.Text(read.content)
            read.category == "too-large" -> PreviewState.TooLarge(read.size)
            else -> PreviewState.Binary(read.size)
        }
    }

    // Local delegated state cannot be smart-cast, so keep a snapshot for the branches below.
    val snapshot = state
    val text = snapshot as? PreviewState.Text
    val truncated = text != null && text.content.length > PREVIEW_CHAR_LIMIT

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                when (snapshot) {
                    is PreviewState.Loading -> {
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 72.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                    }

                    is PreviewState.Failed -> {
                        Text(
                            text = stringResource(R.string.files_preview_failed),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                        )
                    }

                    is PreviewState.Binary -> {
                        Text(
                            text = previewProblem(
                                stringResource(R.string.files_preview_binary),
                                (snapshot as PreviewState.Binary).size
                            ),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                        )
                    }

                    is PreviewState.TooLarge -> {
                        Text(
                            text = previewProblem(
                                stringResource(R.string.files_preview_too_large),
                                (snapshot as PreviewState.TooLarge).size
                            ),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                        )
                    }

                    is PreviewState.Text -> {
                        val previewText = snapshot as PreviewState.Text
                        Column(Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 420.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = previewText.content.take(PREVIEW_CHAR_LIMIT),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            if (truncated) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.files_preview_truncated),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                text?.let { previewText ->
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(previewText.content.take(PREVIEW_CHAR_LIMIT)))
                        }
                    ) {
                        Text(stringResource(R.string.files_preview_copy))
                    }
                    TextButton(
                        onClick = {
                            onOpenInIde(path, name, previewText.content)
                            onDismiss()
                        }
                    ) {
                        Text(stringResource(R.string.files_screen_open_in_ide))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        }
    )
}

/** One-line problem message, with the size appended when the bridge reported one. */
private fun previewProblem(message: String, size: Long): String =
    if (size > 0) "$message (${formatPreviewSize(size)})" else message

private fun formatPreviewSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.1f GB", mb / 1024.0)
}
