package com.example.gemini.ui.run

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.daemon.TermuxDaemonManager
import com.example.gemini.data.local.LocalTerminalBridge
import com.example.gemini.theme.ClaudeTerracotta
import com.example.gemini.ui.components.SwitcherPageState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Run screen: one command at a time in the project folder, with its output kept while the user
 * switches to another screen. It drives a dedicated terminal session through LocalTerminalBridge,
 * so it runs in the same environment the terminal and the IDE use.
 */
@Composable
fun RunScreen(
    isVisible: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeProject by TermuxDaemonManager.activeProject.collectAsState()
    val projectPath = activeProject?.path?.takeIf { it.isNotBlank() } ?: "~"

    var command by rememberSaveable { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var sessionId by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(loadHistory(context)) }
    val consoleScroll = rememberScrollState()

    val templates = listOf(
        "./gradlew assembleDebug",
        "npm run build",
        "python -m pytest",
        "ls -la"
    )

    fun remember(commandText: String) {
        val next = (listOf(commandText) + history).distinct().take(12)
        history = next
        context.getSharedPreferences("run_screen", android.content.Context.MODE_PRIVATE)
            .edit().putString("history", next.joinToString("\u0000")).apply()
    }

    fun start() {
        val cmd = command.trim()
        if (cmd.isEmpty() || running) return
        remember(cmd)
        running = true
        output = ""
        scope.launch {
            val sid = sessionId ?: LocalTerminalBridge.instance
                .createSession(workingDir = projectPath)
                .getOrNull()?.id
                ?.also { sessionId = it }
            if (sid == null) {
                output = context.getString(R.string.run_no_session)
                running = false
                return@launch
            }
            SwitcherPageState.startRun(cmd)
            // A marker line with the exit code tells us when the command finished and how it ended.
            LocalTerminalBridge.instance.sendCommand(sid, "clear; $cmd; ${'$'}__rc=${'$'}?; echo __ANTIGEM_RUN_DONE__:${'$'}__rc")
            var last = ""
            var stableTicks = 0
            while (running) {
                delay(600)
                val text = LocalTerminalBridge.instance.readTranscript(sid, 600).getOrNull().orEmpty()
                if (text != last) {
                    last = text
                    stableTicks = 0
                    output = text
                    consoleScroll.scrollTo(consoleScroll.maxValue)
                } else {
                    stableTicks++
                }
                if (text.contains("__ANTIGEM_RUN_DONE__")) {
                    val afterMarker = text.substringAfterLast("__ANTIGEM_RUN_DONE__").trim()
                    val exitCode = Regex("""^\s*(-?\d+)""").find(afterMarker)?.groupValues?.get(1)?.toIntOrNull()
                    output = text.substringBeforeLast("__ANTIGEM_RUN_DONE__").trimEnd()
                    SwitcherPageState.finishRun(
                        if (exitCode == 0) SwitcherPageState.RunStatus.SUCCEEDED
                        else SwitcherPageState.RunStatus.FAILED
                    )
                    running = false
                    break
                }
                // A command that never prints the marker (a REPL that exited, or a killed shell) still ends.
                if (stableTicks > 20) {
                    SwitcherPageState.finishRun(SwitcherPageState.RunStatus.STOPPED)
                    running = false
                    break
                }
            }
        }
    }

    fun stop() {
        scope.launch {
            sessionId?.let { LocalTerminalBridge.instance.sendControlKey(it, "SIGINT") }
            SwitcherPageState.finishRun(SwitcherPageState.RunStatus.STOPPED)
            running = false
        }
    }

    BackHandler(enabled = isVisible) { onClose() }

    Column(modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.run_close),
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.run_title),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = projectPath,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
            if (output.isNotEmpty()) {
                IconButton(onClick = { output = "" }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Outlined.DeleteSweep,
                        contentDescription = stringResource(R.string.run_clear),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Command row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = command,
                onValueChange = { command = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                placeholder = { Text(stringResource(R.string.run_placeholder), fontSize = 12.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { start() })
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (running) MaterialTheme.colorScheme.error else ClaudeTerracotta,
                modifier = Modifier.clickable(enabled = running || command.isNotBlank()) { if (running) stop() else start() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (running) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(if (running) R.string.run_stop else R.string.run_start),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Templates + history
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (if (history.isEmpty()) templates else history).take(8).forEach { t ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                    modifier = Modifier.clickable { command = t }
                ) {
                    Text(
                        text = t,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
            }
        }

        // Console
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp)
        ) {
            Box(Modifier.fillMaxSize().padding(10.dp)) {
                if (output.isBlank()) {
                    Text(
                        text = stringResource(if (running) R.string.run_waiting else R.string.run_empty),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(consoleScroll)
                ) {
                    Text(
                        text = output,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }
}

private fun loadHistory(context: android.content.Context): List<String> =
    context.getSharedPreferences("run_screen", android.content.Context.MODE_PRIVATE)
        .getString("history", "")
        ?.split("\u0000")
        ?.filter { it.isNotBlank() }
        .orEmpty()
