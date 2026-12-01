package com.example.gemini.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.gemini.data.remote.HubMediaResolver
import com.example.gemini.data.remote.dto.AskQuestionResponseItemDto
import com.example.gemini.domain.model.ToolCall
import com.example.gemini.domain.model.ToolType
import com.example.gemini.theme.*
import com.example.gemini.R

private val IMAGE_FILE_REGEX = Regex(".*\\.(png|jpe?g|webp|gif)(\\?.*)?$", RegexOption.IGNORE_CASE)

/**
 * Clean, professional inline tool call component matching Cursor & Claude developer UI.
 * Rendered without heavy bordered boxes — features an animated frontend chevron (->), status icon,
 * concise action description, and smoothly expandable terminal stdout output.
 */
@Composable
fun AgentToolCallCard(
    toolCall: ToolCall,
    modifier: Modifier = Modifier,
    onApprove: ((ToolCall) -> Unit)? = null,
    onReject: ((ToolCall) -> Unit)? = null,
    onTerminate: ((ToolCall) -> Unit)? = null,
    onSubmitChoices: ((ToolCall, List<AskQuestionResponseItemDto>, String) -> Unit)? = null,
    onSkipChoices: ((ToolCall, List<AskQuestionResponseItemDto>) -> Unit)? = null
) {
    val isChoice = toolCall.toolType == ToolType.ASK_CHOICE
    if (isChoice) {
        ChoiceQuestionnaireCard(
            toolCall = toolCall,
            onSubmit = { responses, summary -> onSubmitChoices?.invoke(toolCall, responses, summary) },
            onSkip = { responses -> onSkipChoices?.invoke(toolCall, responses) },
            onCancel = { onReject?.invoke(toolCall) },
            modifier = modifier
        )
        return
    }

    val context = LocalContext.current
    val isExpanded = ToolCallExpansionCache.isExpanded(toolCall, default = false)

    val isSearch = toolCall.toolType == ToolType.SEARCH_WEB
    val isReader = toolCall.toolType == ToolType.READ_URL
    val isMath = toolCall.toolType == ToolType.MATH
    val isViewFile = toolCall.toolType == ToolType.VIEW_FILE
    val isEditFile = toolCall.toolType == ToolType.EDIT_FILE
    val isListDir = toolCall.toolType == ToolType.LIST_DIR
    val isFind = toolCall.toolType == ToolType.FIND
    val isGrep = toolCall.toolType == ToolType.GREP_SEARCH
    val isGenImg = toolCall.toolType == ToolType.GENERATE_IMAGE
    val isMcp = toolCall.toolType == ToolType.MCP
    val isBash = toolCall.toolType == ToolType.BASH
    val isSystemNotice = toolCall.toolType == ToolType.SYSTEM_NOTIFICATION || toolCall.name == "system_notice"

    val isImageOutput = remember(toolCall.output, isGenImg) {
        isGenImg || toolCall.output.startsWith("data:image/") ||
        (toolCall.output.startsWith("file://") && toolCall.output.matches(IMAGE_FILE_REGEX))
    }

    var resolvedImageUri by remember(toolCall.output) {
        mutableStateOf(if (isImageOutput && toolCall.output.isNotBlank()) HubMediaResolver.getResolvedUriSync(context, toolCall.output) else "")
    }
    var isResolvingImage by remember(toolCall.output) {
        mutableStateOf(isImageOutput && toolCall.output.isNotBlank() && !HubMediaResolver.isLocalOrCached(context, toolCall.output))
    }
    var showFullScreenViewer by remember { mutableStateOf(false) }

    LaunchedEffect(toolCall.output, isImageOutput) {
        if (isImageOutput && toolCall.output.isNotBlank()) {
            if (!HubMediaResolver.isLocalOrCached(context, toolCall.output)) {
                isResolvingImage = true
                val res = HubMediaResolver.resolveMediaUri(context, toolCall.output)
                if (res.isNotBlank()) resolvedImageUri = res
                isResolvingImage = false
            } else {
                resolvedImageUri = HubMediaResolver.getResolvedUriSync(context, toolCall.output)
                isResolvingImage = false
            }
        }
    }

    val isPendingApproval = toolCall.status == "PENDING_APPROVAL"
    val isRunning = toolCall.status == "RUNNING"
    val isTerminated = toolCall.status == "TERMINATED"
    val isRejected = toolCall.status == "REJECTED"
    val isSuccess = toolCall.status == "SUCCESS" || (toolCall.status != "FAILED" && !isTerminated && !isRejected && !isPendingApproval && toolCall.exitCode == 0)
    val isFailed = toolCall.status == "FAILED" || (toolCall.exitCode != null && toolCall.exitCode != 0 && !isTerminated && !isRejected)

    val actionPrefix = when {
        isPendingApproval && isMcp -> stringResource(R.string.toolcard_approve_mcp)
        isPendingApproval -> stringResource(R.string.toolcard_approve_command)
        isRunning && isSearch -> stringResource(R.string.toolcard_searching_web)
        isRunning && isReader -> stringResource(R.string.toolcard_fetching_page)
        isRunning && isMath -> stringResource(R.string.toolcard_evaluating_math)
        isRunning && isViewFile -> stringResource(R.string.toolcard_reading_file)
        isRunning && isEditFile -> stringResource(R.string.toolcard_editing_file)
        isRunning && isListDir -> stringResource(R.string.toolcard_listing_dir)
        isRunning && (isFind || isGrep) -> stringResource(R.string.toolcard_searching_code)
        isRunning && isGenImg -> stringResource(R.string.toolcard_generating_image)
        isRunning && isMcp -> stringResource(R.string.toolcard_executing_mcp)
        isRunning && isSystemNotice -> stringResource(R.string.toolcard_system_event)
        isRunning -> stringResource(R.string.toolcard_executing_termux)

        isSuccess && isSystemNotice -> stringResource(R.string.toolcard_system)
        isSuccess && isSearch -> stringResource(R.string.toolcard_web_search)
        isSuccess && isReader -> stringResource(R.string.toolcard_read_page)
        isSuccess && isMath -> stringResource(R.string.toolcard_math_evaluated)
        isSuccess && isViewFile -> stringResource(R.string.toolcard_read_file)
        isSuccess && isEditFile -> stringResource(R.string.toolcard_edited_file)
        isSuccess && isListDir -> stringResource(R.string.toolcard_listed_dir)
        isSuccess && (isFind || isGrep) -> stringResource(R.string.toolcard_searched_code)
        isSuccess && isGenImg -> stringResource(R.string.toolcard_generated_image)
        isSuccess && isMcp -> stringResource(R.string.toolcard_mcp_tool)
        isSuccess -> stringResource(R.string.toolcard_ran_bash)

        isTerminated -> stringResource(R.string.toolcard_stopped)
        isRejected -> stringResource(R.string.toolcard_rejected)
        isFailed -> stringResource(R.string.toolcard_failed)
        else -> stringResource(R.string.toolcard_tool)
    }

    val actionColor = when {
        isPendingApproval -> Color(0xFFF59E0B)
        isRunning -> ClaudeTerracotta
        isSuccess -> MaterialTheme.colorScheme.onSurface
        isTerminated || isFailed -> Color(0xFFEF4444)
        isRejected -> Color.Gray
        else -> MaterialTheme.colorScheme.onSurface
    }

    val rotation by animateFloatAsState(
        targetValue = if (isExpanded) 90f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "tool_chevron_rotation"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        // Flat, borderless single-line Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable { ToolCallExpansionCache.setExpanded(toolCall, !isExpanded) }
                .padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Frontend Expand Chevron (-> / rotating arrow)
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (isExpanded) stringResource(R.string.tool_collapse) else stringResource(R.string.tool_expand),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .size(16.dp)
                    .rotate(rotation)
            )

            Spacer(modifier = Modifier.width(4.dp))

            val isTimer = toolCall.command.contains("timer", ignoreCase = true) || toolCall.command.contains("schedule", ignoreCase = true)
            val toolIcon = when {
                isSystemNotice -> if (isTimer) Icons.Outlined.Schedule else Icons.Outlined.Notifications
                isSearch -> Icons.Outlined.Search
                isReader -> Icons.Outlined.Language
                isMath -> Icons.Outlined.Functions
                isViewFile -> Icons.Default.Description
                isEditFile -> Icons.Default.Edit
                isListDir -> Icons.Default.Folder
                isFind || isGrep -> Icons.Default.Search
                isGenImg -> Icons.Default.Image
                isMcp -> Icons.Default.Build
                else -> Icons.Default.Terminal
            }

            // Tool / State Icon
            if (isPendingApproval) {
                Icon(
                    imageVector = Icons.Default.HourglassEmpty,
                    contentDescription = stringResource(R.string.tool_pending_approval),
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(14.dp)
                )
            } else if (isRunning) {
                Icon(
                    imageVector = toolIcon,
                    contentDescription = stringResource(R.string.tool_running),
                    tint = ClaudeTerracotta,
                    modifier = Modifier.size(14.dp)
                )
            } else if (isSuccess) {
                Icon(
                    imageVector = toolIcon,
                    contentDescription = null,
                    tint = QuotaGreen,
                    modifier = Modifier.size(14.dp)
                )
            } else if (isTerminated) {
                Icon(
                    imageVector = Icons.Default.Cancel,
                    contentDescription = stringResource(R.string.tool_terminated),
                    tint = Color(0xFFEF4444),
                    modifier = Modifier.size(14.dp)
                )
            } else if (isRejected) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.tool_rejected),
                    tint = Color.Gray,
                    modifier = Modifier.size(14.dp)
                )
            } else if (isFailed) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = stringResource(R.string.toolcard_failed_cd),
                    tint = Color.Red,
                    modifier = Modifier.size(14.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Action Verb
            Text(
                text = actionPrefix,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = actionColor
            )

            Spacer(modifier = Modifier.width(6.dp))

            // Command / Target argument
            Text(
                text = toolCall.command,
                fontFamily = if (isBash || isMcp || isViewFile || isEditFile) FontFamily.Monospace else FontFamily.Default,
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            // Pristine Circular Terminate (Stop) Button while Running
            if (isRunning && onTerminate != null && isBash) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444).copy(alpha = 0.18f))
                        .clickable(
                            role = androidx.compose.ui.semantics.Role.Button,
                            onClick = { onTerminate(toolCall) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = stringResource(R.string.toolcard_stop_command),
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(12.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            // Duration
            if (toolCall.durationMs != null && toolCall.durationMs > 0) {
                Text(
                    text = formatDuration(toolCall.durationMs),
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // Exit Code Badge
            if (isTerminated) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Red.copy(alpha = 0.12f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = stringResource(R.string.toolcard_stopped_badge),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Red
                    )
                }
            } else if (toolCall.exitCode != null && !isRunning && !isPendingApproval && !isRejected) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isSuccess) QuotaGreen.copy(alpha = 0.12f) else Color.Red.copy(alpha = 0.12f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = stringResource(R.string.toolcard_exit_code, toolCall.exitCode ?: 0),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSuccess) QuotaGreen else Color.Red
                    )
                }
            }
        }

        // Always-visible Image Preview for Generate Image tool (once generated)
        if (isImageOutput && !isRunning && (toolCall.output.isNotBlank() || isSuccess)) {
            val displayUri = resolvedImageUri.ifBlank { toolCall.output }
            val coilData: Any? = remember(displayUri, resolvedImageUri) {
                    val memKey = HubMediaResolver.normalizeKey(toolCall.output)
                    val cachedBytes = HubMediaResolver.getImageBytes(memKey)
                    when {
                        cachedBytes != null -> cachedBytes
                        displayUri.startsWith("data:image/") -> {
                            try {
                                val b64 = displayUri.substringAfter("base64,")
                                if (b64.isNotBlank()) {
                                    android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                                } else null
                            } catch (_: Exception) { displayUri }
                        }
                        displayUri.startsWith("file://") -> {
                            val f = java.io.File(displayUri.removePrefix("file://"))
                            if (f.exists() && f.canRead()) f else displayUri
                        }
                        displayUri.isNotBlank() -> {
                            val f = java.io.File(displayUri)
                            if (f.exists() && f.canRead()) f else displayUri
                        }
                        else -> null
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF090A10),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF13151F))
                                .clickable {
                                    if (displayUri.isNotBlank()) showFullScreenViewer = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isResolvingImage) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(180.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.toolcard_loading_image),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(coilData)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = toolCall.command,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 140.dp, max = 340.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.toolcard_image_zoom_hint),
                                fontSize = 11.sp,
                                color = Color.Gray,
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(
                                onClick = { showFullScreenViewer = true },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = stringResource(R.string.toolcard_full_view),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            val snackbarHostState = LocalSnackbarHostState.current
                            val coroutineScope = rememberCoroutineScope()
                            IconButton(
                                onClick = {
                                    ImageDownloadHelper.downloadImage(
                                        context = context,
                                        imageSource = displayUri,
                                        title = toolCall.command,
                                        coroutineScope = coroutineScope,
                                        snackbarHostState = snackbarHostState
                                    )
                                },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = stringResource(R.string.toolcard_download_image),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

        // Expanded Terminal / Tool Output
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF0D0E15),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp)
                ) {
                    // Command Bar with copy
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val commandPrefix = when {
                            isSystemNotice -> stringResource(R.string.toolcard_notification_prefix, toolCall.command)
                            isSearch -> stringResource(R.string.toolcard_search_query_prefix, toolCall.command)
                            isReader -> stringResource(R.string.toolcard_url_prefix, toolCall.command)
                            isMath -> stringResource(R.string.toolcard_cas_expr_prefix, toolCall.command)
                            isViewFile -> stringResource(R.string.toolcard_file_prefix, toolCall.command)
                            isEditFile -> stringResource(R.string.toolcard_file_prefix, toolCall.command)
                            isListDir -> stringResource(R.string.toolcard_directory_prefix, toolCall.command)
                            isGrep -> stringResource(R.string.toolcard_grep_prefix, toolCall.command)
                            isFind -> stringResource(R.string.toolcard_find_prefix, toolCall.command)
                            isGenImg -> stringResource(R.string.toolcard_prompt_prefix, toolCall.command)
                            isMcp -> stringResource(R.string.toolcard_mcp_prefix, toolCall.command)
                            else -> if (isBash) stringResource(R.string.toolcard_bash_prefix, toolCall.command) else toolCall.command
                        }
                        Text(
                            text = commandPrefix,
                            fontFamily = if (isBash || isMcp) FontFamily.Monospace else FontFamily.Default,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = ClaudeTerracotta,
                            modifier = Modifier.weight(1f)
                        )

                        if (toolCall.durationMs != null && toolCall.durationMs > 0) {
                            Text(
                                text = stringResource(R.string.toolcard_duration, formatDuration(toolCall.durationMs ?: 0)),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Tool Output", toolCall.output)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, context.getString(R.string.toolcard_output_copied), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.toolcard_copy_output),
                                tint = Color.Gray,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (toolCall.output.isEmpty()) {
                        val emptyMessage = when {
                            isRunning && isViewFile -> stringResource(R.string.toolcard_reading_file_contents)
                            isRunning && isEditFile -> stringResource(R.string.toolcard_applying_modifications)
                            isRunning && isListDir -> stringResource(R.string.toolcard_scanning_directory)
                            isRunning && (isFind || isGrep) -> stringResource(R.string.toolcard_searching)
                            isRunning && isGenImg -> stringResource(R.string.toolcard_generating_image)
                            isRunning && isMcp -> stringResource(R.string.toolcard_executing_mcp)
                            isRunning && isBash -> stringResource(R.string.toolcard_running_termux)
                            isRunning -> stringResource(R.string.toolcard_processing)
                            isPendingApproval -> stringResource(R.string.toolcard_waiting_approval)
                            isViewFile -> stringResource(R.string.toolcard_file_inspected)
                            isEditFile -> stringResource(R.string.toolcard_file_modification_completed)
                            isListDir -> stringResource(R.string.toolcard_directory_scanned)
                            isFind || isGrep -> stringResource(R.string.toolcard_search_no_output)
                            isGenImg -> stringResource(R.string.toolcard_image_generation_completed)
                            isMcp -> stringResource(R.string.toolcard_mcp_no_output)
                            else -> stringResource(R.string.toolcard_no_output)
                        }
                        Text(
                            text = emptyMessage,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = Color.Gray
                        )
                    } else {
                        Text(
                            text = toolCall.output,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = Color(0xFFE2E8F0),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        )
                    }
                }
            }
        }
    }

    if (showFullScreenViewer) {
        val displayUri = resolvedImageUri.ifBlank { toolCall.output }
        FullScreenImageDialog(
            imageUrl = displayUri,
            title = toolCall.command,
            onDismiss = { showFullScreenViewer = false }
        )
    }
}
