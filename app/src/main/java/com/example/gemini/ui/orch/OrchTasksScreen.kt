package com.example.gemini.ui.orch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.gemini.R
import com.example.gemini.data.orch.OrchResult
import com.example.gemini.data.orch.OrchTaskRepository
import com.example.gemini.data.orch.OrchTaskRow
import com.example.gemini.theme.QuotaGreen
import kotlinx.coroutines.launch

/**
 * Settings → Utilities → Orchestrator tasks: the orchestrator's board, read from the task records under
 * `workspace/tasks` through the plugin CLI every time this screen is opened or refreshed.
 *
 * One action per row, exactly as the phone half of `dsh-orch-plugin` documents it: tap a row to read its report,
 * and on a `review` row PASS (disabled until the record carries a CI run id) or FAIL with the reason typed.
 * Nothing here starts an agent, runs CI or merges: it calls `orch`, which only records.
 */
@Composable
fun OrchTasksScreen(onClose: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var tasks by remember { mutableStateOf<List<OrchTaskRow>>(emptyList()) }
    var generatedAt by remember { mutableStateOf("") }
    var unreachable by remember { mutableStateOf<String?>(null) }
    // ok = the verdict was recorded; the text is either orch's summary or its refusal rule.
    var verdictNote by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var openTask by remember { mutableStateOf<OrchTaskRow?>(null) }

    LaunchedEffect(reload) {
        loading = true
        OrchTaskRepository.invalidate()
        when (val result = OrchTaskRepository.board(context)) {
            is OrchResult.Ok -> {
                tasks = result.value.tasks
                generatedAt = result.value.generatedAt
                unreachable = null
            }
            is OrchResult.Unavailable -> {
                tasks = emptyList()
                unreachable = result.reason
            }
            is OrchResult.Refused -> {
                tasks = emptyList()
                unreachable = result.message
            }
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        stringResource(R.string.orch_close),
                        Modifier.size(20.dp)
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.orch_tasks_title),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (generatedAt.isNotBlank()) {
                    Text(
                        stringResource(R.string.orch_generated_at, shortStamp(generatedAt)),
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = { reload += 1 }) {
                Icon(Icons.Default.Refresh, stringResource(R.string.orch_refresh), Modifier.size(20.dp))
            }
        }

        verdictNote?.let { (ok, text) ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = (if (ok) QuotaGreen else MaterialTheme.colorScheme.error).copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    stringResource(if (ok) R.string.orch_verdict_recorded else R.string.orch_verdict_refused, text),
                    fontSize = 12.sp,
                    color = if (ok) QuotaGreen else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        when {
            loading -> Row(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.orch_loading), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            unreachable != null -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                ) {
                    Text(
                        stringResource(R.string.orch_unreachable, unreachable.orEmpty()),
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            tasks.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                Text(stringResource(R.string.orch_empty), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            else -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                tasks.forEach { task ->
                    OrchTaskCard(task) { openTask = task }
                }
            }
        }
    }

    openTask?.let { task ->
        OrchReportDialog(
            task = task,
            onDismiss = { openTask = null },
            onRetry = {
                openTask = null
                scope.launch {
                    val outcome = OrchTaskRepository.retry(context, task.id)
                    verdictNote = when (outcome) {
                        is OrchResult.Ok -> true to outcome.value
                        is OrchResult.Refused -> false to outcome.message
                        is OrchResult.Unavailable -> false to outcome.reason
                    }
                    reload += 1
                }
            },
            onVerdict = { decision, reason ->
                openTask = null
                scope.launch {
                    val outcome = OrchTaskRepository.verdict(context, task.id, decision, reason)
                    verdictNote = when (outcome) {
                        is OrchResult.Ok -> true to outcome.value
                        is OrchResult.Refused -> false to outcome.message
                        is OrchResult.Unavailable -> false to outcome.reason
                    }
                    reload += 1
                }
            }
        )
    }
}

/** One board row: state, the goal on two lines, its age and the budget it has left. */
@Composable
private fun OrchTaskCard(task: OrchTaskRow, onClick: () -> Unit) {
    // resolved outside the lambda: stringResource is a composition call and ifBlank's block is not composition
    val goalText = if (task.goal.isBlank()) stringResource(R.string.orch_no_goal) else task.goal
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onClick() }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(stateColor(task.state).copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        stateLabel(task.state),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = stateColor(task.state)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    task.shortId,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.orch_budget_left, duration(task.budgetLeftSeconds)),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                goalText,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(task.owner.ifBlank { task.lane }, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.orch_age, duration(task.ageSeconds)),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** The row's report plus the one primary action its state allows. */
@Composable
private fun OrchReportDialog(
    task: OrchTaskRow,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onVerdict: (String, String) -> Unit
) {
    val context = LocalContext.current
    // resolved here: stringResource is a composition call and LaunchedEffect's block is not composition
    val notWritten = stringResource(R.string.orch_report_missing)
    var markdown by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var askingReason by remember { mutableStateOf(false) }

    LaunchedEffect(task.id) {
        when (val result = OrchTaskRepository.report(context, task.id)) {
            is OrchResult.Ok -> {
                markdown = result.value.markdown
                error = if (result.value.ok) null else result.value.error ?: notWritten
            }
            is OrchResult.Refused -> error = result.message
            is OrchResult.Unavailable -> error = result.reason
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    stringResource(R.string.orch_report_title),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val stateText = stateLabel(task.state)
                Text(
                    "${task.shortId} · $stateText",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(Modifier.height(10.dp))
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    val text = markdown
                    when {
                        error != null -> Text(
                            error.orEmpty(),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                        text == null -> Text(
                            stringResource(R.string.orch_report_loading),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        text.isBlank() -> Text(
                            stringResource(R.string.orch_report_missing),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        else -> SelectionContainer {
                            Text(text, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (askingReason) {
                    var reason by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(stringResource(R.string.orch_fail_reason_title), fontSize = 12.sp) },
                        placeholder = { Text(stringResource(R.string.orch_fail_reason_hint), fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { askingReason = false }) { Text(stringResource(R.string.orch_cancel)) }
                        TextButton(
                            onClick = { if (reason.isNotBlank()) onVerdict("FAIL", reason.trim()) },
                            enabled = reason.isNotBlank()
                        ) { Text(stringResource(R.string.orch_send)) }
                    }
                } else {
                    Text(
                        if (task.canPass) "${task.owner} · CI ${task.ciRunId}"
                        else stringResource(R.string.orch_pass_needs_ci),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (task.state == "failed") {
                            TextButton(onClick = onRetry) { Text(stringResource(R.string.orch_retry_action)) }
                        }
                        TextButton(onClick = { askingReason = true }) { Text(stringResource(R.string.orch_fail)) }
                        TextButton(
                            onClick = { onVerdict("PASS", "") },
                            enabled = task.canPass
                        ) { Text(stringResource(R.string.orch_pass)) }
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.orch_close)) }
                    }
                }
            }
        }
    }
}

/**
 * `2026-12-02T03:00:00.000Z` -> `05:00:00` in a UTC+2 device.
 *
 * The board's `generatedAt` is UTC, so slicing the string printed the UTC clock and the screen read
 * hours behind the phone (07:03 on the status bar, 05:02 on the line). Parse it and format it in the
 * device's zone; when the value is not a timestamp, keep the raw text rather than inventing a time.
 */
private fun shortStamp(iso: String): String {
    val trimmed = iso.trim()
    val withoutZulu = trimmed.removeSuffix("Z")
    val pattern = if (withoutZulu.contains('.')) "yyyy-MM-dd'T'HH:mm:ss.SSS" else "yyyy-MM-dd'T'HH:mm:ss"
    val parsed = try {
        java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
            isLenient = false
        }.parse(withoutZulu)
    } catch (_: Exception) {
        null
    } ?: return trimmed
    return java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(parsed)
}

@Composable
private fun stateLabel(state: String): String = stringResource(
    when (state) {
        "queued" -> R.string.orch_state_queued
        "running" -> R.string.orch_state_running
        "review" -> R.string.orch_state_review
        "merged" -> R.string.orch_state_merged
        "failed" -> R.string.orch_state_failed
        else -> R.string.orch_state_queued
    }
)

private fun stateColor(state: String): Color = when (state) {
    "running" -> Color(0xFF0288D1)
    "review" -> Color(0xFFF59E0B)
    "merged" -> QuotaGreen
    "failed" -> Color(0xFFD32F2F)
    else -> Color(0xFF6B7280)
}

/** Seconds rendered the way the row needs it: `3d 4h`, `1h 05m`, `12m`, `9s`. */
@Composable
private fun duration(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    val days = s / 86_400
    val hours = (s % 86_400) / 3_600
    val minutes = (s % 3_600) / 60
    return when {
        days > 0 -> stringResource(R.string.orch_age_days_hours, days.toInt(), hours.toInt())
        hours > 0 -> stringResource(R.string.orch_age_hours_minutes, hours.toInt(), minutes.toInt())
        minutes > 0 -> stringResource(R.string.orch_age_minutes, minutes.toInt())
        else -> stringResource(R.string.orch_age_seconds, s.toInt())
    }
}
