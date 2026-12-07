package com.example.gemini.ui.dsh

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.gemini.data.agent.dsh.DshApprovals
import com.example.gemini.theme.AppColors
import com.example.gemini.ui.components.DshAccent

// The approval-mode labels, icons and colors the DSH chat chip and the settings pages share
// (upstream ai.antigem.ui.dsh.dshApproval*).

fun dshApprovalLabel(mode: String): String = when (mode) {
    DshApprovals.FULL -> DshL.dsh.chatUi.fullAccess
    DshApprovals.EDITS -> DshL.dsh.chatUi.autoAcceptEdits
    else -> DshL.dsh.chatUi.askFirst
}

fun dshApprovalDescription(mode: String): String = when (mode) {
    DshApprovals.FULL -> DshL.dsh.chatUi.fullDescription
    DshApprovals.EDITS -> DshL.dsh.chatUi.editsDescription
    else -> DshL.dsh.chatUi.askFirstDescription
}

fun dshApprovalIcon(mode: String): ImageVector = when (mode) {
    DshApprovals.FULL -> Icons.Outlined.WarningAmber
    DshApprovals.EDITS -> Icons.Outlined.EditNote
    else -> Icons.Outlined.PanTool
}

@Composable
fun dshApprovalColor(mode: String): Color = when (mode) {
    DshApprovals.FULL -> MaterialTheme.colorScheme.error
    DshApprovals.EDITS -> AppColors.success
    else -> DshAccent
}
