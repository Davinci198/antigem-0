package com.example.gemini.ui.orch.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gemini.ui.orch.OrchSimpleColors

private val LOG_TEXT = Color(0xFFD6FFE8)

/** The terminal card inside section 4. Fullscreen and minimize are handled by the screen. */
@Composable
fun OrchTerminalCard(
    lines: List<String>,
    running: Boolean,
    onFullscreen: () -> Unit,
    onMinimize: () -> Unit
) {
    Surface(
        color = OrchSimpleColors.TerminalBg,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            TerminalHeader(running = running, lines = lines.size, onFullscreen = onFullscreen, onMinimize = onMinimize)
            TerminalLog(
                lines = lines,
                running = running,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            )
            Text(
                "Terminal · ${lines.size} linii · ${if (running) "rulează" else "oprit"}",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                fontSize = 11.sp,
                color = Color(0xFF8A8AA8),
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
fun TerminalFullscreen(
    lines: List<String>,
    running: Boolean,
    onExit: () -> Unit,
    onMinimize: () -> Unit,
    onClear: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(color = OrchSimpleColors.TerminalBg, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF11141D))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Dot(Color(0xFFFF5F57)); Dot(Color(0xFFFEBC2E)); Dot(Color(0xFF28C840))
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(
                        "orch - terminal",
                        modifier = Modifier.weight(1f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Text(
                        if (running) "rulează" else "oprit",
                        fontSize = 11.sp,
                        color = if (running) OrchSimpleColors.Green else Color(0xFF8A8AA8)
                    )
                }
                TerminalLog(
                    lines = lines,
                    running = running,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF11141D))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onClear, modifier = Modifier.weight(1f)) { Text("Curăță", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(lines.joinToString("\n")))
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Copiază log", fontSize = 12.sp) }
                    Button(
                        onClick = onExit,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                    ) { Text("Ieși", fontSize = 12.sp) }
                }
                OutlinedButton(
                    onClick = onMinimize,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                ) { Text("Minimizează în bară", fontSize = 12.sp) }
            }
        }
    }
}

@Composable
fun TerminalMinimizedBar(
    lines: Int,
    running: Boolean,
    onOpen: () -> Unit
) {
    Surface(color = Color(0xFF12121F), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(if (running) OrchSimpleColors.Green else Color(0xFF8A8AA8), CircleShape)
            )
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Terminal - orch • $lines linii • ${if (running) "rulează" else "oprit"}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text("Apasă pentru a redeschide", fontSize = 10.sp, color = Color(0xFF8A8AA8))
            }
            Button(onClick = onOpen, colors = ButtonDefaults.buttonColors(containerColor = OrchSimpleColors.Violet)) {
                Text("Deschide ▲", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TerminalHeader(
    running: Boolean,
    lines: Int,
    onFullscreen: () -> Unit,
    onMinimize: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF11141D))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Dot(Color(0xFFFF5F57)); Dot(Color(0xFFFEBC2E)); Dot(Color(0xFF28C840))
        }
        Spacer(Modifier.size(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "orch - terminal",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Text(
                "$lines linii · ${if (running) "rulează" else "oprit"}",
                fontSize = 10.sp,
                color = Color(0xFF8A8AA8)
            )
        }
        OutlinedButton(onClick = onFullscreen, modifier = Modifier.height(36.dp)) {
            Text("⛶ Fullscreen", fontSize = 10.5.sp, color = Color.White)
        }
        Spacer(Modifier.size(6.dp))
        OutlinedButton(onClick = onMinimize, modifier = Modifier.height(36.dp)) {
            Text("— Minimize", fontSize = 10.5.sp, color = Color.White)
        }
    }
}

@Composable
private fun TerminalLog(
    lines: List<String>,
    running: Boolean,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.sp
) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size, running) {
        val target = if (running) lines.size else lines.size - 1
        if (target >= 0) listState.scrollToItem(target)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items(lines.size) { index ->
            Text(
                lines[index],
                fontSize = fontSize,
                lineHeight = fontSize * 1.35f,
                fontFamily = FontFamily.Monospace,
                color = LOG_TEXT
            )
        }
        if (running) {
            item {
                Text(
                    "$ orch ...",
                    fontSize = fontSize,
                    fontFamily = FontFamily.Monospace,
                    color = OrchSimpleColors.Green
                )
            }
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(
        Modifier
            .size(9.dp)
            .background(color, CircleShape)
    )
}
