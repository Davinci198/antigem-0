package com.example.gemini.ui.agents

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import com.example.gemini.data.agent.dsh.DshPendingApproval
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.domain.model.ToolCall
import com.example.gemini.domain.model.ToolType

/**
 * DeepSeek Harness approval requests as approval-panel items.
 *
 * Unlike Antigravity, the harness has no notion of per-scope rules on this path, so there is no
 * "always allow" menu: one allow (once), or a deny with an optional reason that fails the turn
 * instead of leaving it hanging.
 */
fun dshApprovalItems(
    pending: List<DshPendingApproval>,
    onApprove: (toolCall: ToolCall, messageId: String) -> Unit,
    onReject: (toolCall: ToolCall, messageId: String, reason: String?) -> Unit,
): List<ApprovalItem> = pending.map { approval ->
    val call = approval.toolCall
    val isCommand = call.toolType == ToolType.BASH
    ApprovalItem(
        key = call.id,
        agent = AgentKind.DEEPSEEK_HARNESS,
        icon = if (isCommand) Icons.Outlined.Terminal else Icons.Outlined.Shield,
        title = if (isCommand) "Run a command?" else "Allow the harness tool?",
        subtitle = call.name,
        preview = if (isCommand) "$ ${call.command}" else call.command.ifBlank { null },
        primary = ApprovalChoice("Allow") { onApprove(call, approval.messageId) },
        denyLabel = "Deny",
        denyPlaceholder = "Tell DeepSeek Harness what to do instead (optional)",
        onDeny = { reason -> onReject(call, approval.messageId, reason) },
    )
}
