package com.example.gemini.ui.agents

import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.agent.claude.ClaudeCliStatus
import com.example.gemini.data.agent.claude.ClaudeStatus
import com.example.gemini.data.agent.opencode.OpenCodeState
import com.example.gemini.data.remote.AgyHubClient
import com.example.gemini.data.remote.SystemConnectionState
import com.example.gemini.data.remote.SystemStatus
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.ui.components.accent
import com.example.gemini.ui.components.label

/** One agent's health: drives the split status dot, its popup, the accounts dialog and the new-chat picker. */
data class AgentStatusEntry(
    val agent: AgentKind,
    val label: String,
    val color: Color,
    val detail: String? = null,
    val action: AgentStatusAction? = null,
    /** Transitional (starting, checking, signing in): the dot pulses. */
    val pending: Boolean = false,
    val isReady: Boolean = false,
    val isSignedOut: Boolean = false
)

class AgentStatusAction(val label: String, val onClick: () -> Unit)

fun agyStatusEntry(
    context: Context,
    state: SystemConnectionState,
    authInfo: AgyHubClient.AgyAuthInfo,
    isAuthBusy: Boolean,
    inStartupGrace: Boolean,
    serverRestarting: Boolean,
    onSignIn: () -> Unit,
    onCheckAuth: () -> Unit,
    onRetry: () -> Unit,
    onRestartServer: () -> Unit
): AgentStatusEntry {
    val status = state.status
    fun entry(label: String, color: Color = status.dotColor, detail: String? = null, action: AgentStatusAction? = null, pending: Boolean = false) =
        AgentStatusEntry(AgentKind.AGY, label, color, detail, action, pending, isReady = status == SystemStatus.READY && !isAuthBusy)
    return when {
        serverRestarting -> entry(context.getString(R.string.agui_restarting), SystemStatus.STARTING.dotColor, context.getString(R.string.agui_local_server_restarting), pending = true)
        isAuthBusy -> entry(context.getString(R.string.agui_signing_in), SystemStatus.ACQUIRING_CSRF.dotColor, context.getString(R.string.agui_finish_google), AgentStatusAction(context.getString(R.string.agui_check), onCheckAuth), pending = true)
        status == SystemStatus.OFFLINE && inStartupGrace -> entry(context.getString(R.string.agui_starting), SystemStatus.STARTING.dotColor, context.getString(R.string.agui_starting_local_server), pending = true)
        status == SystemStatus.OFFLINE && state is SystemConnectionState.Connected -> entry(
            context.getString(R.string.agui_offline),
            detail = context.getString(R.string.agui_agy_hub_stopped),
            action = AgentStatusAction(context.getString(R.string.agui_restart), onRestartServer)
        )
        status == SystemStatus.OFFLINE -> entry(
            context.getString(R.string.agui_offline),
            detail = context.getString(R.string.agui_server_not_running),
            action = AgentStatusAction(context.getString(R.string.agui_start), onRestartServer)
        )
        status == SystemStatus.STARTING -> entry(context.getString(R.string.agui_starting), detail = context.getString(R.string.agui_agy_hub_starting), pending = true)
        status == SystemStatus.ACQUIRING_CSRF -> entry(context.getString(R.string.agui_connecting), detail = context.getString(R.string.agui_session_token), pending = true)
        status == SystemStatus.CHECKING_AUTH -> entry(context.getString(R.string.agui_checking_signin), pending = true)
        status == SystemStatus.UNAUTHENTICATED -> entry(
            context.getString(R.string.agui_sign_in_required),
            detail = context.getString(R.string.agui_sign_in_google_agy),
            action = AgentStatusAction(context.getString(R.string.agui_sign_in), onSignIn)
        ).copy(isSignedOut = true)
        status == SystemStatus.READY -> entry(
            context.getString(R.string.agui_ready),
            detail = listOf(authInfo.email, authInfo.userTier.ifBlank { authInfo.planName })
                .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }
        )
        else -> entry(
            context.getString(R.string.agui_error),
            detail = (state as? SystemConnectionState.Connected)?.error ?: (state as? SystemConnectionState.Error)?.message,
            action = if (state is SystemConnectionState.Connected) AgentStatusAction(context.getString(R.string.agui_restart), onRestartServer) else AgentStatusAction(context.getString(R.string.agui_retry), onRetry)
        )
    }
}

fun claudeStatusEntry(
    context: Context,
    state: ClaudeStatus,
    status: ClaudeCliStatus?,
    error: String?,
    serverRestarting: Boolean,
    onSignIn: () -> Unit,
    onSetup: () -> Unit,
    onRestartServer: () -> Unit,
    onRetry: () -> Unit
): AgentStatusEntry {
    if (serverRestarting) {
        return AgentStatusEntry(AgentKind.CLAUDE, context.getString(R.string.agui_restarting), ClaudeStatus.CHECKING.dotColor, context.getString(R.string.agui_local_server_restarting), pending = true)
    }
    val auth = status?.auth
    fun entry(detail: String? = null, action: AgentStatusAction? = null) = AgentStatusEntry(
        AgentKind.CLAUDE, state.label, state.dotColor, detail, action,
        pending = state == ClaudeStatus.CHECKING || state == ClaudeStatus.SIGNING_IN,
        isReady = state == ClaudeStatus.READY,
        isSignedOut = state == ClaudeStatus.SIGNED_OUT
    )
    return when (state) {
        ClaudeStatus.CHECKING -> entry(context.getString(R.string.agui_looking_claude))
        ClaudeStatus.BRIDGE_OFFLINE -> entry(error ?: context.getString(R.string.agui_server_not_running), AgentStatusAction(context.getString(R.string.agui_start), onRestartServer))
        ClaudeStatus.BRIDGE_OUTDATED -> entry(error, AgentStatusAction(context.getString(R.string.agui_restart), onRestartServer))
        ClaudeStatus.NOT_INSTALLED -> entry(context.getString(R.string.agui_claude_not_installed), AgentStatusAction(context.getString(R.string.agui_set_up), onSetup))
        ClaudeStatus.SIGNED_OUT -> entry(context.getString(R.string.agui_claude_signin_hint), AgentStatusAction(context.getString(R.string.agui_sign_in), onSignIn))
        ClaudeStatus.SIGNING_IN -> entry(context.getString(R.string.agui_finish_browser), AgentStatusAction(context.getString(R.string.agui_open), onSignIn))
        ClaudeStatus.READY -> entry(
            listOfNotNull(auth?.email, auth?.subscriptionType?.let { claudePlanLabel(it) }, status?.version?.substringBefore(" "))
                .joinToString(" · ").ifBlank { null }
        )
        ClaudeStatus.ERROR -> entry(error, AgentStatusAction(context.getString(R.string.agui_retry), onRetry))
    }
}

fun claudePlanLabel(raw: String): String = when (raw.lowercase()) {
    "pro" -> "Pro"
    "max" -> "Max"
    "team" -> "Team"
    "enterprise" -> "Enterprise"
    else -> raw.replaceFirstChar { it.uppercase() }
}

/** Hermes' status: the app never starts or stops its process (the bridge does), so it is ready when the server is. */
@Composable
fun hermesStatusEntry(
    serverRestarting: Boolean = false,
    onRestartServer: () -> Unit = {}
): AgentStatusEntry {
    if (serverRestarting) {
        return AgentStatusEntry(AgentKind.HERMES, stringResource(R.string.agui_restarting), Color(0xFFF59E0B), stringResource(R.string.agui_local_server_restarting), pending = true)
    }
    return AgentStatusEntry(
        agent = AgentKind.HERMES,
        label = stringResource(R.string.l4_ready),
        color = Color(0xFF10B981),
        detail = stringResource(R.string.agui_hermes_active),
        action = null,
        pending = false,
        isReady = true
    )
}

/**
 * DSH's status from what is on disk: the version marker an install writes, plus the saved model route.
 * Nothing here starts the harness (the chat does), so a run that fails shows in the chat, not in this dot.
 */
@Composable
fun dshStatusEntry(
    context: Context,
    route: com.example.gemini.data.agent.dsh.DshModelRoute,
    serverRestarting: Boolean = false,
    onSetup: () -> Unit = {}
): AgentStatusEntry {
    // the install writes the marker last, so a finished install flips this without restarting the app
    val installing by com.example.gemini.data.local.AgentProvisioner.busy.collectAsState()
    val version = remember(installing) { com.example.gemini.data.local.AgentProvisioner.installedDshVersion(context) }
    if (serverRestarting) {
        return AgentStatusEntry(
            AgentKind.DEEPSEEK_HARNESS,
            stringResource(R.string.agui_restarting),
            SystemStatus.STARTING.dotColor,
            stringResource(R.string.agui_local_server_restarting),
            pending = true
        )
    }
    if (version.isNullOrBlank()) {
        return AgentStatusEntry(
            agent = AgentKind.DEEPSEEK_HARNESS,
            label = stringResource(R.string.agui_dsh_not_installed),
            color = ClaudeStatus.ERROR.dotColor,
            detail = stringResource(R.string.agui_dsh_not_installed_hint),
            action = AgentStatusAction(stringResource(R.string.agui_install), onSetup)
        )
    }
    val modelRoute = listOf(route.provider, route.model).filter { it.isNotBlank() }.joinToString("/")
    return AgentStatusEntry(
        agent = AgentKind.DEEPSEEK_HARNESS,
        label = stringResource(R.string.agui_installed),
        color = SystemStatus.READY.dotColor,
        detail = listOfNotNull(version, modelRoute.takeIf { it.isNotBlank() }).joinToString(" · "),
        isReady = true
    )
}

/** The short OpenCode state word shown next to the agent's name, in the app's language. */
@androidx.annotation.StringRes
fun openCodeStateLabelRes(state: OpenCodeState): Int = when (state) {
    OpenCodeState.CHECKING -> R.string.oc_state_checking
    OpenCodeState.READY -> R.string.oc_state_ready
    OpenCodeState.NOT_INSTALLED -> R.string.oc_state_not_installed
    OpenCodeState.DISABLED -> R.string.oc_state_disabled
    OpenCodeState.OUTDATED -> R.string.oc_state_outdated
    OpenCodeState.OFFLINE -> R.string.oc_state_offline
    OpenCodeState.ERROR -> R.string.oc_state_error
}

fun openCodeStatusEntry(
    context: Context,
    state: com.example.gemini.data.agent.opencode.OpenCodeState,
    status: com.example.gemini.data.agent.opencode.OpenCodeStatus?,
    serverRestarting: Boolean,
    onSetup: () -> Unit,
    onRestartServer: () -> Unit,
    onRetry: () -> Unit
): AgentStatusEntry {
    val color = when (state) {
        OpenCodeState.READY -> SystemStatus.READY.dotColor
        OpenCodeState.CHECKING -> SystemStatus.STARTING.dotColor
        OpenCodeState.OFFLINE, OpenCodeState.DISABLED, OpenCodeState.OUTDATED -> SystemStatus.OFFLINE.dotColor
        else -> ClaudeStatus.ERROR.dotColor
    }
    if (serverRestarting) {
        return AgentStatusEntry(AgentKind.OPENCODE, context.getString(R.string.agui_restarting), SystemStatus.STARTING.dotColor, context.getString(R.string.agui_local_server_restarting), pending = true)
    }
    fun entry(detail: String? = null, action: AgentStatusAction? = null) = AgentStatusEntry(
        AgentKind.OPENCODE, context.getString(openCodeStateLabelRes(state)), color, detail, action,
        pending = state == OpenCodeState.CHECKING,
        isReady = state == OpenCodeState.READY
    )
    return when (state) {
        OpenCodeState.CHECKING -> entry(context.getString(R.string.agui_opencode_waiting))
        OpenCodeState.READY -> entry(listOfNotNull(status?.version?.let { context.getString(R.string.agui_opencode_version, it) }, if (status?.running == true) context.getString(R.string.agui_running) else context.getString(R.string.agui_starts_first_message)).joinToString(" · "))
        OpenCodeState.NOT_INSTALLED -> entry(context.getString(R.string.agui_opencode_not_installed), AgentStatusAction(context.getString(R.string.agui_install), onSetup))
        OpenCodeState.DISABLED -> entry(context.getString(R.string.agui_opencode_disabled), AgentStatusAction(context.getString(R.string.agui_restart), onRestartServer))
        OpenCodeState.OUTDATED -> entry(context.getString(R.string.agui_opencode_outdated), AgentStatusAction(context.getString(R.string.agui_restart), onRestartServer))
        OpenCodeState.OFFLINE -> entry(context.getString(R.string.agui_server_not_running), AgentStatusAction(context.getString(R.string.agui_start), onRestartServer))
        OpenCodeState.ERROR -> entry(status?.error, AgentStatusAction(context.getString(R.string.agui_retry), onRetry))
    }
}

/** The two-agent form: [top] (Antigravity) over [bottom] (Claude Code). */
@Composable
fun AgentStatusDot(top: Color, bottom: Color?, modifier: Modifier = Modifier, size: Dp = 11.dp, pulsing: Boolean = false) =
    AgentStatusDot(listOfNotNull(top, bottom), modifier, size, pulsing)

/**
 * Connection dot for up to five agents, one slice each in the order given (Antigravity, Claude Code, Hermes,
 * OpenCode, DeepSeek Harness): one agent is a solid dot, two are an upper and a lower half, three or more are
 * equal slices (top, then clockwise). Agents in the same state draw one solid dot.
 */
@Composable
fun AgentStatusDot(colors: List<Color>, modifier: Modifier = Modifier, size: Dp = 11.dp, pulsing: Boolean = false) {
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "agent_dot")
        transition.animateFloat(1f, 0.4f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "agent_dot_alpha").value
    } else 1f
    val slices = colors.ifEmpty { listOf(SystemStatus.OFFLINE.dotColor) }
    Canvas(modifier.size(size).graphicsLayer { this.alpha = alpha }) {
        when {
            slices.distinct().size == 1 -> drawCircle(slices.first())
            slices.size == 2 -> {
                drawArc(slices[0], startAngle = 180f, sweepAngle = 180f, useCenter = true)
                drawArc(slices[1], startAngle = 0f, sweepAngle = 180f, useCenter = true)
            }
            else -> {
                // the first slice is centred on top (-90°), then clockwise
                val sweep = 360f / slices.size
                slices.forEachIndexed { i, c -> drawArc(c, startAngle = -90f - sweep / 2 + i * sweep, sweepAngle = sweep, useCenter = true) }
            }
        }
    }
}

/** Round agent mark (tinted with the agent's color) with an optional status badge. */
@Composable
fun AgentMark(agent: AgentKind, modifier: Modifier = Modifier, size: Dp = 32.dp, statusColor: Color? = null) {
    val accent = agent.accent()
    Box(modifier.size(size)) {
        Box(
            Modifier.size(size).clip(CircleShape).background(accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            when (agent) {
                AgentKind.AGY -> Icon(Icons.Outlined.RocketLaunch, null, tint = accent, modifier = Modifier.size(size * 0.52f))
                AgentKind.CLAUDE -> Text("✻", color = accent, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.5f).sp)
                AgentKind.HERMES -> Text("☤", color = accent, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.5f).sp)
                AgentKind.OPENCODE -> Text("</>", color = accent, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.3f).sp, maxLines = 1)
                AgentKind.DEEPSEEK_HARNESS -> Text("DS", color = accent, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.34f).sp, maxLines = 1)
            }
        }
        if (statusColor != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.34f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
        }
    }
}

/** One agent row: mark, name, state, detail and its action. */
@Composable
fun AgentStatusRow(entry: AgentStatusEntry, modifier: Modifier = Modifier, onActionDone: () -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AgentMark(entry.agent, size = 34.dp, statusColor = entry.color)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.agent.label(), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(6.dp))
                Text(entry.label, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = entry.color, maxLines = 1)
            }
            entry.detail?.let {
                Text(
                    it,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        entry.action?.let { action ->
            Spacer(Modifier.width(8.dp))
            AgentActionPill(action.label, entry.agent.accent()) {
                action.onClick()
                onActionDone()
            }
        }
    }
}

@Composable
fun AgentActionPill(text: String, color: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

/**
 * Top-bar status: the (split) dot; tapping opens each agent's state with its fix (sign in, set up, restart),
 * the server logs and, with [onRestartServer], a restart of the server (many did not find it inside the logs).
 */
@Composable
fun AgentStatusIndicator(
    entries: List<AgentStatusEntry>,
    onOpenServerLogs: () -> Unit,
    onRestartServer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    val agy = entries.find { it.agent == AgentKind.AGY }
    val claude = entries.find { it.agent == AgentKind.CLAUDE }
    val hermes = entries.find { it.agent == AgentKind.HERMES }
    val openCode = entries.find { it.agent == AgentKind.OPENCODE }
    val dsh = entries.find { it.agent == AgentKind.DEEPSEEK_HARNESS }
    // one slice per agent that has an entry (an agent the app does not run has none)
    val colors = listOfNotNull(agy, claude, hermes, openCode, dsh).map { it.color }
    // the dot draws no text, so TalkBack gets the agents and their state words from here
    val statusSummary = entries.joinToString(", ") { "${it.agent.label()}: ${it.label}" }
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = stringResource(R.string.agui_status_menu_open)) { open = true }
            .semantics { contentDescription = statusSummary },
        contentAlignment = Alignment.Center
    ) {
        AgentStatusDot(
            colors = colors,
            size = if (colors.distinct().size > 1) 12.dp else 11.dp,
            pulsing = entries.any { it.pending }
        )
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
            shadowElevation = 8.dp,
            modifier = Modifier.width(300.dp)
        ) {
            Text(
                stringResource(R.string.agui_agents_header),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp)
            )
            Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                entries.forEach { AgentStatusRow(it) { open = false } }
            }
            HorizontalDivider(
                Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        open = false
                        onOpenServerLogs()
                    }
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Terminal, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.l4_server_logs), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), modifier = Modifier.size(18.dp))
            }
            if (onRestartServer != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            open = false
                            onRestartServer()
                        }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.RestartAlt, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.l4_restart_server), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Centered prompt for an agent that is not ready (empty chat screen). */
@Composable
fun AgentSetupPrompt(
    agent: AgentKind,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    statusColor: Color? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    secondaryLabel: String? = null,
    onSecondary: () -> Unit = {}
) {
    val accent = agent.accent()
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AgentMark(agent, size = 60.dp, statusColor = statusColor)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 20.sp
        )
        if (actionLabel != null) {
            Spacer(Modifier.height(20.dp))
            androidx.compose.material3.Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
            ) { Text(actionLabel, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
        }
        if (secondaryLabel != null) {
            androidx.compose.material3.TextButton(onClick = onSecondary) {
                Text(secondaryLabel, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
            }
        }
    }
}
