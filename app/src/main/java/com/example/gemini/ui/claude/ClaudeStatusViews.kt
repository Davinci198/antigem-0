package com.example.gemini.ui.claude

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.agent.claude.ClaudeStatus
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.ui.agents.AgentActionPill
import com.example.gemini.ui.agents.AgentSetupPrompt
import com.example.gemini.ui.agents.AgentStatusDot
import com.example.gemini.ui.components.ClaudeAccent

/** Empty Claude chat when Claude Code is not ready: what is wrong and the one action that fixes it. */
@Composable
fun ClaudeStatusPrompt(
    state: ClaudeStatus,
    error: String?,
    onSignIn: () -> Unit,
    onSetup: () -> Unit,
    onRestartServer: () -> Unit,
    onRetry: () -> Unit,
    onServerLogs: () -> Unit,
    modifier: Modifier = Modifier,
    /** The local server is (re)starting: wait instead of reporting it offline. */
    serverStarting: Boolean = false
) {
    val dot = state.dotColor
    if (serverStarting) {
        AgentSetupPrompt(
            AgentKind.CLAUDE,
            stringResource(R.string.prov_status_starting),
            stringResource(R.string.prov_status_starting_detail),
            modifier, ClaudeStatus.CHECKING.dotColor
        )
        return
    }
    when (state) {
        ClaudeStatus.CHECKING -> AgentSetupPrompt(
            AgentKind.CLAUDE,
            stringResource(R.string.prov_status_checking),
            stringResource(R.string.prov_status_checking_detail),
            modifier, dot
        )
        ClaudeStatus.SIGNED_OUT -> AgentSetupPrompt(
            AgentKind.CLAUDE,
            stringResource(R.string.prov_status_signed_in),
            stringResource(R.string.prov_status_sign_in_body),
            modifier, dot,
            actionLabel = stringResource(R.string.prov_status_sign_in_action), onAction = onSignIn
        )
        ClaudeStatus.SIGNING_IN -> AgentSetupPrompt(
            AgentKind.CLAUDE,
            stringResource(R.string.prov_status_signing_in),
            stringResource(R.string.prov_status_signing_in_detail),
            modifier, dot,
            actionLabel = stringResource(R.string.prov_status_sign_in_open), onAction = onSignIn
        )
        ClaudeStatus.NOT_INSTALLED -> AgentSetupPrompt(
            AgentKind.CLAUDE,
            stringResource(R.string.prov_status_not_installed),
            stringResource(R.string.prov_status_not_installed_body),
            modifier, dot,
            actionLabel = stringResource(R.string.prov_status_setup_action), onAction = onSetup,
            secondaryLabel = stringResource(R.string.prov_status_check_again), onSecondary = onRetry
        )
        ClaudeStatus.BRIDGE_OUTDATED -> AgentSetupPrompt(
            AgentKind.CLAUDE,
            stringResource(R.string.prov_status_restart_server),
            error ?: stringResource(R.string.prov_status_restart_body),
            modifier, dot,
            actionLabel = stringResource(R.string.prov_status_restart_action), onAction = onRestartServer,
            secondaryLabel = stringResource(R.string.prov_status_check_again), onSecondary = onRetry
        )
        ClaudeStatus.BRIDGE_OFFLINE -> AgentSetupPrompt(
            AgentKind.CLAUDE,
            stringResource(R.string.prov_status_offline),
            stringResource(R.string.prov_status_offline_body),
            modifier, dot,
            actionLabel = stringResource(R.string.prov_status_retry_action), onAction = onRetry,
            secondaryLabel = stringResource(R.string.prov_status_logs_action), onSecondary = onServerLogs
        )
        ClaudeStatus.ERROR -> AgentSetupPrompt(
            AgentKind.CLAUDE,
            stringResource(R.string.prov_status_check_failed),
            error ?: stringResource(R.string.prov_status_check_failed_body),
            modifier, dot,
            actionLabel = stringResource(R.string.prov_status_check_again), onAction = onRetry
        )
        ClaudeStatus.READY -> Unit
    }
}

/** One-line notice above the input of a Claude chat that has messages but Claude Code is not ready. */
@Composable
fun ClaudeStatusBanner(
    state: ClaudeStatus,
    onSignIn: () -> Unit,
    onSetup: () -> Unit,
    onRestartServer: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (text, action) = when (state) {
        ClaudeStatus.SIGNED_OUT -> stringResource(R.string.prov_status_signed_out_banner) to (stringResource(R.string.prov_status_sign_in_action) to onSignIn)
        ClaudeStatus.SIGNING_IN -> stringResource(R.string.prov_status_signing_in_banner) to (stringResource(R.string.prov_status_sign_in_open) to onSignIn)
        ClaudeStatus.NOT_INSTALLED -> stringResource(R.string.prov_status_not_found_banner) to (stringResource(R.string.prov_status_setup_action) to onSetup)
        ClaudeStatus.BRIDGE_OUTDATED -> stringResource(R.string.prov_status_restart_banner) to (stringResource(R.string.prov_status_restart_action) to onRestartServer)
        ClaudeStatus.BRIDGE_OFFLINE -> stringResource(R.string.prov_status_offline_banner) to (stringResource(R.string.prov_status_retry_action) to onRetry)
        else -> return
    }
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, state.dotColor.copy(alpha = 0.45f)),
        shadowElevation = 2.dp
    ) {
        Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            AgentStatusDot(state.dotColor, null, size = 9.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            AgentActionPill(action.first, ClaudeAccent, action.second)
        }
    }
}

/** Above the input while a sent message waits for the claude process to boot. */
@Composable
fun ClaudeStartupNotice(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = ClaudeAccent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, ClaudeAccent.copy(alpha = 0.3f))
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.padding(end = 10.dp).size(14.dp),
                strokeWidth = 2.dp,
                color = ClaudeAccent
            )
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.prov_status_startup_detail),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
    }
}
