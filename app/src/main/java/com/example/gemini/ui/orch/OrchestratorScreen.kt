package com.example.gemini.ui.orch

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.data.orch.OrchCli
import com.example.gemini.data.orch.OrchEnv
import com.example.gemini.data.orch.OrchLaneHost
import com.example.gemini.data.orch.OrchRepoPreference
import com.example.gemini.data.orch.OrchResult
import com.example.gemini.R
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch

/**
 * The central orchestrator surface: the live board, every `orch` verb, the roster and its models,
 * the app's five agents as supervised lanes, and the offline guide. It reads the environment once
 * and disables what this flavor cannot do instead of failing commands the user cannot fix.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OrchestratorScreen(
    laneHost: OrchLaneHost? = null,
    /** The Teams entry point lands directly on the Teams tab instead of Board. */
    startTab: Int = 0,
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableIntStateOf(startTab) }
    var env by remember { mutableStateOf<OrchEnv?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var preparing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<OrchUiResult?>(null) }
    var showRepoPicker by remember { mutableStateOf(false) }
    var repoCandidates by remember { mutableStateOf<List<String>>(emptyList()) }
    val tabs = listOf(
        stringResource(R.string.orch_tab_board) to 0,
        stringResource(R.string.orch_tab_task) to 1,
        stringResource(R.string.orch_tab_roster) to 2,
        stringResource(R.string.orch_tab_agents) to 3,
        stringResource(R.string.teams_tab_title) to 4,
        stringResource(R.string.orch_tab_guide) to 5
    )

    LaunchedEffect(reload) {
        error = null
        when (val probed = OrchCli.env(context)) {
            is OrchResult.Ok -> {
                env = probed.value
                error = null
            }
            is OrchResult.Refused -> {
                env = null
                error = probed.message
            }
            is OrchResult.Unavailable -> {
                env = null
                error = probed.reason
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.orch_panel_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    stringResource(R.string.orch_panel_subtitle),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        OrchEnvBanner(
            env = env,
            error = error,
            preparing = preparing,
            onPrepare = {
                val current = env ?: return@OrchEnvBanner
                preparing = true
                scope.launch {
                    val prepared = OrchCli.prepareRepo(context, current)
                    preparing = false
                    result = when (prepared) {
                        is OrchResult.Ok -> OrchUiResult(
                            prepared.value.exitCode == 0,
                            "Repository",
                            prepared.value.output,
                            prepared.value.exitCode
                        )
                        is OrchResult.Refused -> OrchUiResult(false, "Repository refused", prepared.message)
                        is OrchResult.Unavailable -> OrchUiResult(false, "Repository unavailable", prepared.reason)
                    }
                    reload += 1
                }
            },
            onChooseRepo = {
                scope.launch {
                    repoCandidates = when (val list = OrchCli.repoCandidates(context)) {
                        is OrchResult.Ok -> list.value
                        else -> emptyList()
                    }
                    showRepoPicker = true
                }
            },
            onRefresh = { reload += 1 }
        )
        ScrollableTabRow(
            selectedTabIndex = selected,
            edgePadding = 12.dp,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            tabs.forEach { (label, index) ->
                Tab(
                    selected = selected == index,
                    onClick = { selected = index },
                    text = { Text(label, fontSize = 12.sp, maxLines = 1) }
                )
            }
        }
        Column(Modifier.fillMaxSize().weight(1f)) {
            when (selected) {
                0 -> OrchTasksScreen()
                1 -> OrchCommandsTab(env, onRan = { reload += 1 })
                2 -> OrchRosterTab(env, onResult = { result = it }, onEnvReload = { reload += 1 })
                3 -> OrchAgentsTab(env, laneHost, onResult = { result = it }, onRan = { reload += 1 })
                4 -> OrchTeamsHost(
                    env,
                    onResult = { result = it },
                    onOpenBoard = { selected = 0 },
                    onBack = onBack
                )
                else -> OrchGuideTab()
            }
        }
    }
    result?.let { OrchResultDialog(it) { result = null } }
    if (showRepoPicker) {
        OrchRepoDialog(
            current = env?.repo.orEmpty(),
            candidates = repoCandidates,
            onDismiss = { showRepoPicker = false },
            onSave = { path ->
                OrchRepoPreference.set(context, path)
                showRepoPicker = false
                reload += 1
            }
        )
    }
}
