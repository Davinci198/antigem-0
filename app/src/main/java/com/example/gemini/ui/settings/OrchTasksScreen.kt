package com.example.gemini.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.gemini.data.orch.OrchTaskBoardParser
import com.example.gemini.data.orch.OrchTaskRow
import com.example.gemini.data.remote.AndroidLocalBridgeServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun OrchTasksScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bridge = AndroidLocalBridgeServer.instance
    val port = bridge.boundPort.takeIf { it > 0 } ?: AndroidLocalBridgeServer.DEFAULT_PORT
    val token = bridge.chatToken()

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<OrchTaskRow>>(emptyList()) }
    var selected by remember { mutableStateOf<OrchTaskRow?>(null) }
    var reasonText by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun fetchBoard() {
        loading = true
        error = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    fetchBoardHttp(port, token)
                }
                rows = result.tasks
                loading = false
            } catch (t: Throwable) {
                error = t.message ?: "unknown error"
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { fetchBoard() }

    if (toast != null) {
        LaunchedEffect(toast) {
            android.widget.Toast.makeText(context, toast, android.widget.Toast.LENGTH_SHORT).show()
            toast = null
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_title),
                style = MaterialTheme.typography.titleLarge
            )
            TextButton(onClick = { fetchBoard() }) {
                Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_refresh))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        when {
            loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            error != null -> {
                Text(
                    text = androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_unreachable, error!!),
                    color = MaterialTheme.colorScheme.error
                )
            }
            rows.isEmpty() -> {
                Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_empty))
            }
            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows, key = { it.id }) { row ->
                        OrchTaskRowCard(row) { selected = row }
                    }
                }
            }
        }
    }

    selected?.let { row ->
        AlertDialog(
            onDismissRequest = { if (!submitting) selected = null },
            title = { Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_detail_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(row.goal, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Text("state: ${row.state}")
                    Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_age, row.ageSeconds))
                    Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_budget, row.budgetLeftSeconds))
                    if (row.reportPath.isNotBlank()) {
                        Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_report_path, row.reportPath), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reasonText,
                        onValueChange = { reasonText = it },
                        label = { Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_fail_reason_label)) },
                        placeholder = { Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_fail_reason_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            submitting = true
                            scope.launch {
                                try {
                                    val res = withContext(Dispatchers.IO) {
                                        postVerdict(port, token, row.id, "PASS", "PASS from the phone", row.ciRunId)
                                    }
                                    if (res.first) {
                                        toast = androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_verdict_ok)
                                        selected = null
                                        fetchBoard()
                                    } else {
                                        toast = androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_verdict_failed, res.second)
                                    }
                                } finally {
                                    submitting = false
                                }
                            }
                        },
                        enabled = !submitting && row.ciRunId.isNotBlank()
                    ) {
                        Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_pass))
                    }
                    Button(
                        onClick = {
                            submitting = true
                            scope.launch {
                                try {
                                    val res = withContext(Dispatchers.IO) {
                                        postVerdict(port, token, row.id, "FAIL", reasonText, row.ciRunId)
                                    }
                                    if (res.first) {
                                        toast = androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_verdict_ok)
                                        selected = null
                                        reasonText = ""
                                        fetchBoard()
                                    } else {
                                        toast = androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_verdict_failed, res.second)
                                    }
                                } finally {
                                    submitting = false
                                }
                            }
                        },
                        enabled = !submitting
                    ) {
                        Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_fail))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!submitting) selected = null }, enabled = !submitting) {
                    Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_cancel))
                }
            }
        )
    }
}

@Composable
private fun OrchTaskRowCard(row: OrchTaskRow, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AssistChip(onClick = {}, label = { Text(row.state) })
                Text(row.goal, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_age, row.ageSeconds))
            Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_budget, row.budgetLeftSeconds))
            if (row.ciRunId.isBlank()) {
                Text(androidx.compose.ui.res.stringResource(com.example.gemini.R.string.orch_tasks_pass_needs_ci), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun fetchBoardHttp(port: Int, token: String): com.example.gemini.data.orch.OrchTaskBoard {
    val url = URL("http://127.0.0.1:$port/orch/board")
    val conn = url.openConnection() as HttpURLConnection
    conn.requestMethod = "GET"
    conn.setRequestProperty("X-Chat-Token", token)
    conn.connectTimeout = 10000
    conn.readTimeout = 30000
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val text = stream?.bufferedReader()?.readText().orEmpty()
    if (code !in 200..299) throw RuntimeException("HTTP $code: $text")
    return OrchTaskBoardParser.parse(text)
}

private fun postVerdict(port: Int, token: String, id: String, verdict: String, reason: String, ciRunId: String): Pair<Boolean, String> {
    val url = URL("http://127.0.0.1:$port/orch/verdict")
    val conn = url.openConnection() as HttpURLConnection
    conn.requestMethod = "POST"
    conn.setRequestProperty("Content-Type", "application/json")
    conn.setRequestProperty("X-Chat-Token", token)
    conn.doOutput = true
    conn.connectTimeout = 10000
    conn.readTimeout = 30000
    val body = JSONObject().apply {
        put("id", id)
        put("verdict", verdict)
        put("reason", reason)
        put("ciRunId", ciRunId)
    }.toString()
    conn.outputStream.use { it.write(body.toByteArray()) }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val text = stream?.bufferedReader()?.readText().orEmpty()
    return if (code in 200..299) Pair(true, text) else Pair(false, text.ifBlank { "HTTP $code" })
}