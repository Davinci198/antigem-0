package com.example.gemini.ui.dsh

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.agent.dsh.DshApprovals
import com.example.gemini.data.agent.dsh.DshChatBackend
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.ui.claude.ClaudePickerSheet
import com.example.gemini.ui.claude.ControlChip
import com.example.gemini.ui.claude.PickerOption
import com.example.gemini.ui.components.DshAccent

/** The red the approval chip wears when nothing asks before it runs (the same idea as the page's pill). */
private val ApprovalWarn = Color(0xFFE5484D)

/**
 * The harness chat's controls, above the input, in the order the shipped page puts them: mode (Code/Plan),
 * approvals, the context meter, the turn's to-do list and the browser. Every one of them is a view of state the
 * harness itself keeps — the chip writes dsh's own `/plan`, `/compact` or its approvals file, never a parallel copy,
 * so the page and the chat cannot disagree.
 *
 * The page draws this strip from `dsh-client-ui-permission-presets` and friends; the chat is native, so it is
 * rebuilt here instead of embedded, with the same labels and the same three approval modes.
 */
@Composable
fun DshControlsStrip(
    backend: DshChatBackend,
    onOpenBrowser: () -> Unit,
    modifier: Modifier = Modifier
) {
    val plan by backend.planActive.collectAsState()
    val approval by backend.approvalMode.collectAsState()
    val effort by backend.reasoningEffort.collectAsState()
    val todos by backend.todos.collectAsState()
    val used by backend.contextTokens.collectAsState()
    val streaming by backend.isStreaming.collectAsState()
    val window = backend.contextWindow()

    var modeSheet by remember { mutableStateOf(false) }
    var approvalsSheet by remember { mutableStateOf(false) }
    var effortSheet by remember { mutableStateOf(false) }
    var contextSheet by remember { mutableStateOf(false) }
    var todosSheet by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ControlChip(
            text = stringResource(if (plan) R.string.dsh_chip_plan else R.string.dsh_chip_code),
            icon = if (plan) Icons.Outlined.Lightbulb else Icons.Outlined.Code,
            color = if (plan) DshAccent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
            highlighted = plan,
            onClick = { modeSheet = true }
        )
        ControlChip(
            text = approvalLabel(approval),
            icon = Icons.Outlined.Shield,
            color = if (approval == DshApprovals.FULL) ApprovalWarn else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
            highlighted = approval == DshApprovals.FULL,
            onClick = { approvalsSheet = true }
        )
        ControlChip(
            text = stringResource(R.string.dsh_chip_reasoning, effortLabel(effort)),
            icon = Icons.Outlined.Psychology,
            color = DshAccent,
            highlighted = effort == "high" || effort == "xhigh" || effort == "max",
            onClick = { effortSheet = true }
        )
        if (used > 0 || window > 0) {
            val share = if (window > 0 && used > 0) used * 100 / window else -1
            ControlChip(
                text = if (share >= 0) {
                    stringResource(R.string.dsh_chip_context_percent, share)
                } else {
                    stringResource(R.string.dsh_chip_context)
                },
                icon = Icons.Outlined.DataUsage,
                color = if (share >= 80) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                highlighted = share >= 80,
                onClick = { contextSheet = true }
            )
        }
        if (todos.isNotEmpty()) {
            val done = todos.count { it.status == "completed" }
            ControlChip(
                text = stringResource(R.string.dsh_chip_todos, done, todos.size),
                icon = Icons.Outlined.Checklist,
                color = if (done == todos.size) DshAccent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                onClick = { todosSheet = true }
            )
        }
        ControlChip(
            text = stringResource(R.string.dsh_chip_browser),
            icon = Icons.Outlined.Language,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
            onClick = onOpenBrowser
        )
    }

    if (modeSheet) {
        ClaudePickerSheet(
            stringResource(R.string.dsh_mode_title),
            stringResource(R.string.dsh_mode_detail),
            { modeSheet = false },
            agent = AgentKind.DEEPSEEK_HARNESS
        ) {
            PickerOption(
                title = stringResource(R.string.dsh_mode_code),
                description = stringResource(R.string.dsh_mode_code_desc),
                color = DshAccent,
                selected = !plan,
                icon = Icons.Outlined.Code,
                onClick = {
                    if (plan) backend.setPlanMode(false)
                    modeSheet = false
                }
            )
            PickerOption(
                title = stringResource(R.string.dsh_mode_plan),
                description = stringResource(R.string.dsh_mode_plan_desc),
                color = DshAccent,
                selected = plan,
                icon = Icons.Outlined.Lightbulb,
                onClick = {
                    if (!plan) backend.setPlanMode(true)
                    modeSheet = false
                }
            )
            Text(
                stringResource(R.string.dsh_mode_note),
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp)
            )
        }
    }

    if (approvalsSheet) {
        ClaudePickerSheet(
            stringResource(R.string.dsh_approvals_title),
            stringResource(R.string.dsh_approvals_detail),
            { approvalsSheet = false },
            agent = AgentKind.DEEPSEEK_HARNESS
        ) {
            DshApprovals.MODES.forEach { mode ->
                PickerOption(
                    title = approvalLabel(mode),
                    description = approvalDescription(mode),
                    color = if (mode == DshApprovals.FULL) ApprovalWarn else DshAccent,
                    selected = mode == approval,
                    icon = Icons.Outlined.Shield,
                    onClick = {
                        backend.setApprovalMode(mode)
                        approvalsSheet = false
                    }
                )
            }
            Text(
                stringResource(R.string.dsh_approvals_note),
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp)
            )
        }
    }

    if (todosSheet) {
        ClaudePickerSheet(
            stringResource(R.string.dsh_todos_title),
            stringResource(R.string.dsh_todos_detail),
            { todosSheet = false },
            agent = AgentKind.DEEPSEEK_HARNESS
        ) {
            todos.forEach { todo ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        when (todo.status) {
                            "completed" -> "☑"
                            "in_progress" -> "◐"
                            else -> "☐"
                        },
                        fontSize = 15.sp,
                        color = DshAccent
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        todo.content,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                            .copy(alpha = if (todo.status == "completed") 0.55f else 0.9f)
                    )
                }
            }
        }
    }

    if (effortSheet) {
        ClaudePickerSheet(
            stringResource(R.string.dsh_reasoning_title),
            stringResource(R.string.dsh_reasoning_detail),
            { effortSheet = false },
            agent = AgentKind.DEEPSEEK_HARNESS
        ) {
            EFFORT_CHOICES.forEach { (value, label, description) ->
                PickerOption(
                    title = stringResource(label),
                    description = stringResource(description),
                    color = DshAccent,
                    selected = value == effort,
                    icon = Icons.Outlined.Psychology,
                    onClick = {
                        backend.setReasoningEffort(value)
                        effortSheet = false
                    }
                )
            }
            Text(
                stringResource(R.string.dsh_reasoning_note),
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp)
            )
        }
    }

    if (contextSheet) {
        var confirm by remember { mutableStateOf(false) }
        if (confirm) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text(stringResource(R.string.dsh_compact_title), fontWeight = FontWeight.Bold) },
                text = { Text(stringResource(R.string.dsh_compact_text), fontSize = 13.sp) },
                confirmButton = {
                    TextButton(onClick = {
                        confirm = false
                        contextSheet = false
                        backend.compact()
                    }) { Text(stringResource(R.string.dsh_compact_now)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { contextSheet = false },
                title = { Text(stringResource(R.string.dsh_context_title), fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (used <= 0) {
                            Text(stringResource(R.string.dsh_context_none), fontSize = 13.sp)
                        } else {
                            if (window > 0) {
                                Text(
                                    stringResource(
                                        R.string.dsh_context_usage,
                                        compactTokens(used),
                                        compactTokens(window),
                                        used * 100 / window
                                    ),
                                    fontSize = 13.sp
                                )
                                LinearProgressIndicator(
                                    progress = { (used.toFloat() / window).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Text(
                                    stringResource(R.string.dsh_context_usage_no_window, compactTokens(used)),
                                    fontSize = 13.sp
                                )
                            }
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            Text(
                                stringResource(R.string.dsh_context_hint),
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
                    }
                },
                confirmButton = {
                    if (!streaming && used > 0) {
                        TextButton(onClick = { confirm = true }) {
                            Text(stringResource(R.string.dsh_compact_now))
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { contextSheet = false }) { Text(stringResource(R.string.dsh_close)) }
                }
            )
        }
    }
}

@Composable
private fun approvalLabel(mode: String): String = when (mode) {
    DshApprovals.FULL -> stringResource(R.string.dsh_approval_full)
    DshApprovals.EDITS -> stringResource(R.string.dsh_approval_edits)
    else -> stringResource(R.string.dsh_approval_ask)
}

/** The effort levels the harness knows, with their labels; the value is what the profile declares. */
private val EFFORT_CHOICES = listOf(
    Triple("", R.string.dsh_effort_default, R.string.dsh_effort_default_desc),
    Triple("low", R.string.dsh_effort_fast, R.string.dsh_effort_fast_desc),
    Triple("medium", R.string.dsh_effort_balanced, R.string.dsh_effort_balanced_desc),
    Triple("high", R.string.dsh_effort_deep, R.string.dsh_effort_deep_desc),
    Triple("max", R.string.dsh_effort_max, R.string.dsh_effort_max_desc),
)

/** The label the reasoning chip shows for the level in the profile. */
@Composable
private fun effortLabel(level: String): String =
    stringResource(EFFORT_CHOICES.firstOrNull { it.first == level }?.second ?: R.string.dsh_effort_default)

@Composable
private fun approvalDescription(mode: String): String = when (mode) {
    DshApprovals.FULL -> stringResource(R.string.dsh_approval_full_desc)
    DshApprovals.EDITS -> stringResource(R.string.dsh_approval_edits_desc)
    else -> stringResource(R.string.dsh_approval_ask_desc)
}

/** `12345` -> `12.3k`; the same shape the chat uses for its token counts. */
private fun compactTokens(tokens: Int): String =
    if (tokens >= 1000) String.format("%.1fk", tokens / 1000f) else tokens.toString()
