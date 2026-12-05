package com.example.gemini.ui.orch

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.gemini.data.orch.OrchLaneHost
import com.example.gemini.ui.orch.components.AgentPicker
import com.example.gemini.ui.orch.components.FolderPicker
import com.example.gemini.ui.orch.components.OrchTerminalCard
import com.example.gemini.ui.orch.components.PermissionsCard
import com.example.gemini.ui.orch.components.SubagentProviderPicker
import com.example.gemini.ui.orch.components.TerminalFullscreen
import com.example.gemini.ui.orch.components.TerminalMinimizedBar

object OrchSimpleColors {
    val Violet = Color(0xFF8B7CF6)
    val Cyan = Color(0xFF4CC9F0)
    val Green = Color(0xFF3DDC97)
    val Red = Color(0xFFFF6B7A)
    val Amber = Color(0xFFFFC24B)
    val TerminalBg = Color(0xFF0B0E14)
}

/**
 * Beginner screen for the orchestrator: one column, seven collapsible sections, no horizontal
 * scrolling. It is separate from [OrchestratorScreen]; the old panel is untouched.
 */
@Composable
fun OrchSimpleScreen(
    laneHost: OrchLaneHost? = null,
    vm: OrchSimpleViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(laneHost) { vm.attachLaneHost(laneHost) }
    val clipboard = LocalClipboardManager.current

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ScreenHeader(state, onExpandAll = vm::expandAll, onCollapseAll = vm::collapseAll, onAdvanced = vm::setAdvanced) }
            item { EnvironmentBanner(state, onRetry = vm::reloadEnvironment) }
            item { StartAction(state, vm) }

            item {
                ExpandableSection(
                    index = 0,
                    title = "Agentul principal",
                    badge = state.agent.label,
                    expanded = 0 in state.expanded,
                    onToggle = { vm.toggleSection(0) }
                ) {
                    AgentPicker(selected = state.agent, onSelect = vm::setAgent)
                }
            }

            item {
                ExpandableSection(
                    index = 1,
                    title = "Task 1 - Subiectul",
                    badge = if (state.subject.isBlank()) "Fără subiect" else state.subject.take(28),
                    expanded = 1 in state.expanded,
                    onToggle = { vm.toggleSection(1) }
                ) {
                    TaskSection(state, vm)
                }
            }

            item {
                ExpandableSection(
                    index = 2,
                    title = "Alegerea modelelor subagenților",
                    badge = "${state.subagents.count { it.enabled }} subagenți",
                    expanded = 2 in state.expanded,
                    onToggle = { vm.toggleSection(2) }
                ) {
                    SubagentProviderPicker(
                        subagents = state.subagents,
                        modelsFor = { vm.modelsFor(it) },
                        configured = { vm.providerConfigured(it) },
                        onEnabledChange = vm::setSubagentEnabled,
                        onProviderChange = vm::setSubagentProvider,
                        onModelChange = vm::setSubagentModel,
                        onApplyToAll = vm::applyProviderToAll
                    )
                }
            }

            item {
                ExpandableSection(
                    index = 3,
                    title = "Ce are voie să facă automat?",
                    badge = permissionsBadge(state),
                    expanded = 3 in state.expanded,
                    onToggle = { vm.toggleSection(3) }
                ) {
                    PermissionsCard(
                        reviewOnly = state.reviewOnly,
                        commit = state.allowCommit,
                        push = state.allowPush,
                        merge = state.allowMerge,
                        onReviewOnly = vm::setReviewOnly,
                        onCommit = vm::setCommit,
                        onPush = vm::setPush,
                        onMerge = vm::setMerge
                    )
                }
            }

            item {
                ExpandableSection(
                    index = 4,
                    title = "Ce se întâmplă automat",
                    badge = timelineBadge(state),
                    expanded = 4 in state.expanded,
                    onToggle = { vm.toggleSection(4) }
                ) {
                    TimelineSection(state, vm)
                }
            }

            item {
                ExpandableSection(
                    index = 5,
                    title = "Dacă ceva se blochează",
                    badge = "3 situații explicate simplu",
                    expanded = 5 in state.expanded,
                    onToggle = { vm.toggleSection(5) }
                ) {
                    TroubleshootingSection()
                }
            }

            if (state.advancedMode) {
                item {
                    ExpandableSection(
                        index = 6,
                        title = "Comenzi generate automat",
                        badge = "Live",
                        expanded = 6 in state.expanded,
                        onToggle = { vm.toggleSection(6) }
                    ) {
                        CommandsSection(
                            text = vm.commandsPreview(),
                            onCopy = { clipboard.setText(AnnotatedString(vm.commandsPreview())) }
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }

        if (state.terminalState == TerminalState.MINIMIZED) {
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                TerminalMinimizedBar(
                    lines = state.terminalLines.size,
                    running = state.running,
                    onOpen = { vm.setTerminalState(TerminalState.NORMAL) }
                )
            }
        }
    }

    if (state.terminalState == TerminalState.FULLSCREEN) {
        TerminalFullscreen(
            lines = state.terminalLines,
            running = state.running,
            onExit = { vm.setTerminalState(TerminalState.NORMAL) },
            onMinimize = { vm.setTerminalState(TerminalState.MINIMIZED) },
            onClear = vm::clearTerminal
        )
    }

    val error = state.error
    if (error != null) {
        AlertDialog(
            onDismissRequest = vm::dismissMessage,
            title = { Text("Nu pot porni") },
            text = { Text(error) },
            confirmButton = {
                TextButton(onClick = vm::dismissMessage) { Text("Am înțeles") }
            }
        )
    }
}

@Composable
private fun StartAction(state: SimpleOrchState, vm: OrchSimpleViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = vm::start,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            enabled = state.subject.isNotBlank() && state.folder.isNotBlank() && !state.running
        ) {
            Text(if (state.running) "Se rulează..." else "Pornește automat", fontSize = 15.sp)
        }
        if (!state.subject.isNotBlank()) {
            Text("Scrie mai întâi subiectul.", fontSize = 11.5.sp, color = OrchSimpleColors.Amber)
        }
        if (!state.folder.isNotBlank()) {
            Text("Alege un folder ca să pornești.", fontSize = 11.5.sp, color = OrchSimpleColors.Red)
        }
    }
}

@Composable
private fun ScreenHeader(
    state: SimpleOrchState,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onAdvanced: (Boolean) -> Unit
) {
    Column(Modifier.padding(top = 10.dp)) {
        Text(
            "Orchestrator",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            "Mod simplu pentru începători. Alegi, scrii subiectul, restul merge automat.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onExpandAll, modifier = Modifier.weight(1f)) {
                Text("Deschide tot", fontSize = 12.sp)
            }
            OutlinedButton(onClick = onCollapseAll, modifier = Modifier.weight(1f)) {
                Text("Închide tot", fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = { onAdvanced(!state.advancedMode) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "Mod avansat: ${if (state.advancedMode) "PORNIT" else "OPRIT"}",
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun EnvironmentBanner(state: SimpleOrchState, onRetry: () -> Unit) {
    val ready = state.orchReady
    Surface(
        color = if (ready) OrchSimpleColors.Green.copy(alpha = 0.12f) else OrchSimpleColors.Amber.copy(alpha = 0.12f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (ready) "Orchestrator disponibil" else "Orchestrator indisponibil",
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (ready) OrchSimpleColors.Green else OrchSimpleColors.Amber
                )
                TextButton(onClick = onRetry) { Text("Reîncearcă", fontSize = 11.sp) }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                "Agent: ${state.agent.label} · Mediu: ${state.agent.environment}",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Repo: ${state.env?.repo ?: state.folder} · Scope: ${state.folder}",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!ready && !state.envError.isNullOrBlank()) {
                Text(
                    state.envError,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun TaskSection(state: SimpleOrchState, vm: OrchSimpleViewModel) {
    var exampleIndex by remember { mutableIntStateOf(0) }
    val examples = listOf(
        "Adaugă un buton Test rapid în panoul Orchestrator",
        "Repară eroarea când folderul e gol",
        "Scrie un ghid scurt pentru roster"
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = state.subject,
            onValueChange = vm::setSubject,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Subiectul task-ului") },
            placeholder = { Text("Ex: Adaugă un buton Test rapid în panoul Orchestrator...") },
            minLines = 2,
            maxLines = 4
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    vm.setSubject(examples[exampleIndex % examples.size])
                    exampleIndex += 1
                },
                modifier = Modifier.weight(1f)
            ) { Text("Exemple", fontSize = 12.sp) }
            Text(
                "${state.subject.length} caractere",
                modifier = Modifier.align(Alignment.CenterVertically),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text("Ce trebuie să facă?", fontSize = 13.sp, fontWeight = FontWeight.Medium)
        SimpleTaskType.entries.forEach { type ->
            val selected = state.taskType == type
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { vm.setTaskType(type) },
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) {
                        OrchSimpleColors.Violet.copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    }
                ),
                border = BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) OrchSimpleColors.Violet else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(type.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "owner: ${type.owner}",
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(type.hint, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        HorizontalDivider()
        FolderPicker(folder = state.folder, onFolderChange = vm::setFolder)
    }
}

@Composable
private fun TimelineSection(state: SimpleOrchState, vm: OrchSimpleViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Fluxul complet, pas cu pas. Fiecare pas are comanda lui `orch`.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.steps.forEachIndexed { index, step ->
            Row(verticalAlignment = Alignment.Top) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .background(stepColor(step.status), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (step.status == StepStatus.DONE) "✓" else "${index + 1}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    if (index < state.steps.lastIndex) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .height(26.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).padding(bottom = 6.dp)) {
                    Text(step.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "${step.command} · ${stepLabel(step.status)}",
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (step.note.isNotBlank()) {
                        Text(
                            step.note,
                            fontSize = 11.sp,
                            color = OrchSimpleColors.Amber
                        )
                    }
                }
            }
        }

        if (!state.allowMerge && !state.reviewOnly && state.taskId != null) {
            Card(colors = CardDefaults.cardColors(containerColor = OrchSimpleColors.Amber.copy(alpha = 0.12f))) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        "Gata de review - Merge NU a fost făcut",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = OrchSimpleColors.Amber
                    )
                    Text(
                        "Task-ul se oprește la Verdict / Review. Alege mai jos ce faci.",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        ActiveSubagents(state)

        if (state.terminalState == TerminalState.NORMAL) {
            OrchTerminalCard(
                lines = state.terminalLines,
                running = state.running,
                onFullscreen = { vm.setTerminalState(TerminalState.FULLSCREEN) },
                onMinimize = { vm.setTerminalState(TerminalState.MINIMIZED) }
            )
        } else {
            OutlinedButton(
                onClick = { vm.setTerminalState(TerminalState.NORMAL) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (state.terminalState == TerminalState.MINIMIZED) "Terminalul e minimizat - redeschide" else "Terminalul e pe tot ecranul",
                    fontSize = 12.sp
                )
            }
        }
        if (!state.allowMerge && !state.reviewOnly && state.taskId != null) {
            Text(
                "În terminal: Merge: SĂRIT - așteaptă decizia ta.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.taskId != null && state.steps.getOrNull(1)?.status == StepStatus.BLOCKED) {
            OutlinedButton(onClick = vm::cancelStuckTask, modifier = Modifier.fillMaxWidth()) {
                Text("Anulează taskul blocat (eliberează folderul)", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ActiveSubagents(state: SimpleOrchState) {
    val enabled = state.subagents.filter { it.enabled }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Subagenți activi", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (enabled.isEmpty()) {
            Text(
                "Alege cel puțin un subagent din secțiunea 3.",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        enabled.forEach { subagent ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(OrchSimpleColors.Violet.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        subagent.title.take(1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = OrchSimpleColors.Violet
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(subagent.title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "${subagent.provider.label} · ${subagent.modelLabel}",
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "Pregătit",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TroubleshootingSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InfoCard(
            title = "Raport lipsă",
            text = "Orchestratorul cere raportul înainte să continue. Fără raport, task-ul rămâne în așteptare.",
            action = "Ce face automat: oprește pasul și îți cere raportul.",
            color = OrchSimpleColors.Violet
        )
        InfoCard(
            title = "CI roșu",
            text = "Verificarea automată nu a trecut. Ceva nu funcționează cum trebuie.",
            action = "Ce face automat: nu dă merge, îți arată opțiunea de retry.",
            color = OrchSimpleColors.Red
        )
        InfoCard(
            title = "Mediu greșit (Termux vs Container)",
            text = "Task-ul și agentul trebuie să fie în același mediu, altfel fișierele nu se găsesc.",
            action = "Regula: același mediu pentru task și pentru agent.",
            color = OrchSimpleColors.Cyan
        )
    }
}

@Composable
private fun InfoCard(title: String, text: String, action: String, color: Color) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))) {
        Column(Modifier.padding(10.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
            Spacer(Modifier.height(3.dp))
            Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(action, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun CommandsSection(text: String, onCopy: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Se actualizează când schimbi subiectul, folderul, providerii sau permisiunile.",
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(color = OrchSimpleColors.TerminalBg, shape = RoundedCornerShape(12.dp)) {
            Text(
                text,
                modifier = Modifier.padding(12.dp),
                fontSize = 11.sp,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFC8C6EE)
            )
        }
        OutlinedButton(onClick = onCopy, modifier = Modifier.fillMaxWidth()) {
            Text("Copiază tot", fontSize = 12.sp)
        }
        if (text.contains("Merge nebifat")) {
            Text(
                "Merge nebifat: comanda `orch merge` nu se generează.",
                fontSize = 11.sp,
                color = OrchSimpleColors.Amber
            )
        }
    }
}

@Composable
private fun ExpandableSection(
    index: Int,
    title: String,
    badge: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(OrchSimpleColors.Violet.copy(alpha = 0.20f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (expanded) "−" else "+",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = OrchSimpleColors.Violet
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        badge,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                TextButton(onClick = onToggle) {
                    Text(if (expanded) "Ascunde" else "Deschide", fontSize = 11.sp)
                }
            }
            if (expanded) {
                HorizontalDivider()
                Column(Modifier.padding(12.dp)) { content() }
            }
        }
    }
}

private fun permissionsBadge(state: SimpleOrchState): String {
    if (state.reviewOnly) return "Doar review și opinii"
    val commit = if (state.allowCommit) "Commit ON" else "Commit OFF"
    val push = if (state.allowPush) "Push ON" else "Push OFF"
    val merge = if (state.allowMerge) "Merge ON" else "Merge OFF"
    return "$commit · $push · $merge"
}

private fun timelineBadge(state: SimpleOrchState): String = when {
    state.running -> "Rulează · pas ${currentStep(state)}/7"
    state.steps.any { it.status == StepStatus.BLOCKED } -> "Blocat"
    state.steps.all { it.status == StepStatus.DONE } -> "Gata"
    else -> "În așteptare"
}

private fun currentStep(state: SimpleOrchState): Int =
    state.steps.indexOfFirst { it.status == StepStatus.RUNNING || it.status == StepStatus.BLOCKED }
        .let { if (it < 0) 1 else it + 1 }

private fun stepColor(status: StepStatus): Color = when (status) {
    StepStatus.WAITING -> Color(0xFF6B6B80)
    StepStatus.RUNNING -> OrchSimpleColors.Violet
    StepStatus.DONE -> OrchSimpleColors.Green
    StepStatus.BLOCKED -> OrchSimpleColors.Red
    StepStatus.SKIPPED -> OrchSimpleColors.Amber
}

private fun stepLabel(status: StepStatus): String = when (status) {
    StepStatus.WAITING -> "în așteptare"
    StepStatus.RUNNING -> "rulează"
    StepStatus.DONE -> "gata"
    StepStatus.BLOCKED -> "blocat"
    StepStatus.SKIPPED -> "sărit"
}
