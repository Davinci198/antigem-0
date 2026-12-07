package com.example.gemini.ui.orch

import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Divider
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.gemini.R
import com.example.gemini.data.orch.OrchEnv
import com.example.gemini.data.orch.OrchResult
import com.example.gemini.data.orch.OrchTaskRow
import com.example.gemini.data.teams.ChatKind
import com.example.gemini.data.teams.ChatLine
import com.example.gemini.data.teams.Member
import com.example.gemini.data.teams.ModelChoice
import com.example.gemini.data.teams.Routine
import com.example.gemini.data.teams.TaskStatus
import com.example.gemini.data.teams.TeamTask
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.data.teams.TeamsAdminActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The five task views of the strip; each one is a predicate over [TeamTask]. */
enum class TaskFilter(val label: Int) {
    OPEN(R.string.teams_tasks_filter_open),
    /** Tasks the user asked for (the requester is "user"), not tasks owned by a member. */
    MINE(R.string.teams_tasks_filter_mine),
    NEEDS_YOU(R.string.teams_status_needs_you),
    REVIEW(R.string.teams_status_review),
    DONE(R.string.teams_status_done);

    fun matches(task: TeamTask): Boolean = when (this) {
        OPEN -> task.status !in TaskStatus.SETTLED
        MINE -> task.requester == "user"
        NEEDS_YOU -> task.status == TaskStatus.NEEDS_YOU
        REVIEW -> task.status == TaskStatus.REVIEW
        DONE -> task.status == TaskStatus.DONE
    }
}

/**
 * Match a Teams task to the orch board row that runs it: the stored [TeamTask.orchTaskId] first,
 * then the first line of the row's goal against the task title (old rows without the id).
*/
fun joinOrch(tasks: List<TeamTask>, rows: List<OrchTaskRow>): Map<String, OrchTaskRow> {
    if (tasks.isEmpty() || rows.isEmpty()) return emptyMap()
    val byId = rows.associateBy { it.id }
    val byGoal = rows.groupBy { it.goal.lineSequence().firstOrNull()?.trim().orEmpty() }
        .filterKeys { it.isNotEmpty() }
    val out = LinkedHashMap<String, OrchTaskRow>()
    tasks.forEach { task ->
        val row = task.orchTaskId?.let { byId[it] } ?: byGoal[task.title.trim()]?.firstOrNull()
        if (row != null) out[task.id] = row
    }
    return out
}

/**
 * The stateful entry [OrchestratorScreen] uses: one [OrchTeamsState] per visit, and the callbacks
 * that turn taps into the existing Teams writes and the orch dispatch.
 */
@Composable
fun OrchTeamsHost(
    env: OrchEnv?,
    onResult: (OrchUiResult) -> Unit,
    onOpenBoard: (String) -> Unit,
    // New callbacks with no-op defaults so nothing breaks
    onPause: (Boolean) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRoutines: () -> Unit = {},
    onImport: () -> Unit = {},
    onExport: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { OrchTeamsState.open(context, scope) }
    val state by store.state.collectAsState()
    LaunchedEffect(store) { store.refresh() }
    val dispatchFailed = stringResource(R.string.teams_dispatch_failed)
    val memberRemoved = stringResource(R.string.teams_member_removed)
    var settingsOpen by remember { mutableStateOf(false) }
    var routinesOpen by remember { mutableStateOf(false) }
    var routines by remember { mutableStateOf<List<Routine>>(emptyList()) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            runCatching {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("The file could not be read")
                TeamsAdminActions.import(context, json)
            }.onSuccess { imported ->
                store.refresh()
                onResult(
                    OrchUiResult(
                        true,
                        context.getString(R.string.teams_import_title),
                        context.getString(R.string.teams_import_done, imported.teams, imported.members),
                    )
                )
            }.onFailure { error ->
                onResult(
                    OrchUiResult(
                        false,
                        context.getString(R.string.teams_import_title),
                        error.message ?: error.javaClass.simpleName,
                    )
                )
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            runCatching {
                val json = TeamsAdminActions.export(context)
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                    ?: error("The file could not be written")
            }.onSuccess {
                onResult(
                    OrchUiResult(
                        true,
                        context.getString(R.string.teams_export_title),
                        context.getString(R.string.teams_export_done),
                    )
                )
            }.onFailure { error ->
                onResult(
                    OrchUiResult(
                        false,
                        context.getString(R.string.teams_export_title),
                        error.message ?: error.javaClass.simpleName,
                    )
                )
            }
        }
    }

    OrchTeamsTab(
        state = state,
        onRefresh = store::refresh,
        onSelectTeam = store::selectTeam,
        onToggleOwner = store::toggleOwner,
        onAddMember = store::addMember,
        onCreateTeam = store::createTeam,
        onSend = store::send,
        onDispatch = { task ->
            val member = state.members.firstOrNull { it.id == task.owner }
            if (member == null) {
                onResult(OrchUiResult(false, dispatchFailed, memberRemoved))
            } else {
                try {
                    when (val result = store.dispatch(task, member, env)) {
                        is OrchResult.Ok -> Unit // the store stored the row id and refreshed the task row
                        is OrchResult.Refused -> onResult(OrchUiResult(false, dispatchFailed, result.message))
                        is OrchResult.Unavailable -> onResult(OrchUiResult(false, dispatchFailed, result.reason))
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onResult(OrchUiResult(false, dispatchFailed, e.message ?: e.javaClass.simpleName))
                }
            }
        },
        onOpenBoard = onOpenBoard,
        onPause = { value ->
            scope.launch(Dispatchers.IO) {
                TeamsAdminActions.setPaused(context, value)
                store.refresh()
            }
            onPause(value)
        },
        onOpenSettings = {
            settingsOpen = true
            onOpenSettings()
        },
        onRoutines = {
            scope.launch(Dispatchers.IO) {
                val found = TeamsAdminActions.routines(context)
                withContext(Dispatchers.Main) {
                    routines = found
                    routinesOpen = true
                }
            }
            onRoutines()
        },
        onImport = {
            importLauncher.launch(arrayOf("application/json"))
            onImport()
        },
        onExport = {
            exportLauncher.launch("teams-export.json")
            onExport()
        },
        onBack = onBack,
        onEnsureTeam = {
            state.teams.firstOrNull()?.let { team -> store.selectTeam(team.id) }
        }
    )

    if (settingsOpen) {
        AlertDialog(
            onDismissRequest = { settingsOpen = false },
            title = { Text(stringResource(R.string.teams_settings_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.teams_settings_pause),
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = state.paused,
                            onCheckedChange = { value ->
                                scope.launch(Dispatchers.IO) {
                                    TeamsAdminActions.setPaused(context, value)
                                    store.refresh()
                                }
                            },
                        )
                    }
                    Text(
                        stringResource(R.string.teams_settings_unwired),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { settingsOpen = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }

    if (routinesOpen) {
        AlertDialog(
            onDismissRequest = { routinesOpen = false },
            title = { Text(stringResource(R.string.teams_routines_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.teams_routines_note),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (routines.isEmpty()) {
                        Text(
                            stringResource(R.string.teams_routines_empty),
                            fontSize = 12.sp,
                        )
                    } else {
                        routines.take(20).forEach { routine ->
                            Text("${routine.title} · ${routine.schedule}", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { routinesOpen = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}

/**
 * The Teams pane: header, red notice banner, four tabs, and floating + New button.
 */
@Composable
fun OrchTeamsTab(
    state: OrchTeamsState.UiState,
    onRefresh: () -> Unit,
    onSelectTeam: (String) -> Unit,
    onToggleOwner: (String) -> Unit,
    onAddMember: (name: String, role: String, agent: String, model: String) -> Boolean,
    onCreateTeam: (name: String, purpose: String) -> Boolean,
    onSend: (String) -> Unit,
    onDispatch: suspend (TeamTask) -> Unit,
    onOpenBoard: (String) -> Unit,
    // New callbacks
    onPause: (Boolean) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRoutines: () -> Unit = {},
    onImport: () -> Unit = {},
    onExport: () -> Unit = {},
    onBack: () -> Unit = {},
    onEnsureTeam: () -> Unit = {}
) {
    var addMemberOpen by remember { mutableStateOf(false) }
    var newTeamOpen by remember { mutableStateOf(false) }
    var newTaskOpen by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(TaskFilter.OPEN) }
    var expandedTaskId by remember { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=People, 1=Chats, 2=Tasks, 3=Activity

    if (state.loading && state.teams.isEmpty() && state.members.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        // Header with back arrow, title, trailing 3-dot menu
        Header(
            state = state,
            onRefresh = onRefresh,
            onBack = onBack,
            onAddMember = { addMemberOpen = true },
            onMenuExpand = { menuExpanded = true }
        )

        // Red notice banner when needsYou > 0
        if (state.needsYou > 0) {
            NeedsYouBanner(
                needsYou = state.needsYou,
                onOpen = {
                    // Open DeepSeek Harness settings page
                    onOpenSettings()
                }
            )
        }

        if (state.teams.size > 1) {
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(state.teams, key = { it.id }) { team ->
                    FilterChip(
                        selected = team.id == state.selectedTeamId,
                        onClick = { onSelectTeam(team.id) },
                        label = { Text(team.name, fontSize = 10.sp) }
                    )
                }
            }
        }

        // Four tabs
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.teams_tab_people)) },
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.teams_tab_chats)) },
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text(stringResource(R.string.teams_tab_tasks)) },
            )
            Tab(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                text = { Text(stringResource(R.string.teams_tab_activity)) },
            )
        }

        // Tab content
        when (selectedTab) {
            0 -> PeopleTab(
                state = state,
                onToggleOwner = onToggleOwner,
                onAddMember = { addMemberOpen = true },
                onOpenChat = { selectedTab = 1 },
                onCreate = { newTeamOpen = true }
            )
            1 -> ChatsTab(state = state, onSend = onSend, onEnsureTeam = onEnsureTeam)
            2 -> TasksTab(
                state = state,
                filter = filter,
                onFilter = { filter = it },
                expandedTaskId = expandedTaskId,
                onToggleTask = { id -> expandedTaskId = if (expandedTaskId == id) null else id },
                onDispatch = onDispatch,
                onOpenBoard = onOpenBoard
            )
            3 -> ActivityTab()
        }
    }

    // Header menu
    DropdownMenu(
        expanded = menuExpanded,
        onDismissRequest = { menuExpanded = false }
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.teams_menu_routines)) },
            onClick = { onRoutines(); menuExpanded = false }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.teams_menu_import)) },
            onClick = { onImport(); menuExpanded = false }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.teams_menu_export)) },
            onClick = { onExport(); menuExpanded = false }
        )
        Divider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.teams_menu_settings)) },
            onClick = { onOpenSettings(); menuExpanded = false }
        )
        DropdownMenuItem(
            text = {
                Text(
                    if (state.paused) stringResource(R.string.teams_menu_resume)
                    else stringResource(R.string.teams_menu_pause)
                )
            },
            onClick = { onPause(!state.paused); menuExpanded = false }
        )
    }

    // Floating + New button
    Box(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomEnd
    ) {
        var newMenuExpanded by remember { mutableStateOf(false) }
        FloatingActionButton(
            onClick = { newMenuExpanded = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.teams_member_add))
        }
        DropdownMenu(
            expanded = newMenuExpanded,
            onDismissRequest = { newMenuExpanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.teams_new_add_member)) },
                onClick = {
                    addMemberOpen = true
                    newMenuExpanded = false
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.teams_new_new_team)) },
                onClick = { newTeamOpen = true; newMenuExpanded = false }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.teams_new_new_task)) },
                onClick = { /* New task not implemented yet */ newMenuExpanded = false }
            )
        }
    }

    // Dialogs
    if (addMemberOpen) {
        AddMemberDialog(
            members = state.members,
            onDismiss = { addMemberOpen = false },
            onSave = { name, role, agent, model -> onAddMember(name, role, agent, model) }
        )
    }
    if (newTeamOpen) {
        NewTeamDialog(
            onDismiss = { newTeamOpen = false },
            onCreate = { name, purpose -> onCreateTeam(name, purpose) }
        )
    }
}

// ---------------------------------------------------------------------- sections

@Composable
private fun Header(
    state: OrchTeamsState.UiState,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onAddMember: () -> Unit,
    onMenuExpand: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Back arrow (placeholder - no navigation yet)
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.teams_tab_title),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                state.team?.name ?: stringResource(R.string.teams_no_team),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val purpose = state.team?.purpose.orEmpty()
            if (purpose.isNotBlank()) {
                Text(
                    purpose,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onRefresh) {
            Icon(Icons.Filled.Refresh, stringResource(R.string.orch_refresh), Modifier.size(18.dp))
        }
        IconButton(onClick = onAddMember) {
            Icon(Icons.Filled.Add, stringResource(R.string.teams_member_add), Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = onMenuExpand) {
            Icon(Icons.Filled.MoreVert, "Menu", Modifier.size(18.dp))
        }
    }
}

@Composable
private fun NeedsYouBanner(needsYou: Int, onOpen: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            stringResource(R.string.teams_needs_you_banner),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onErrorContainer
        )
    }
}

@Composable
private fun PeopleTab(
    state: OrchTeamsState.UiState,
    onToggleOwner: (String) -> Unit,
    onAddMember: () -> Unit,
    onOpenChat: () -> Unit,
    onCreate: () -> Unit
) {
    if (state.team == null) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(
                stringResource(R.string.teams_no_team),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onCreate) { Text(stringResource(R.string.teams_new_new_team)) }
        }
        return
    }

    val team = state.team!!
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        // Team title and purpose
        Text(
            team.name,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (team.purpose.isNotBlank()) {
            Text(
                team.purpose,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        // Team chat link
        TextButton(
            onClick = onOpenChat,
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Text(
                stringResource(R.string.teams_team_chat_link),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 14.sp
            )
        }

        Spacer(Modifier.height(16.dp))

        // Team members
        Text(
            stringResource(R.string.teams_members_title),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            state.teamMembers.forEach { member ->
                TeamMemberRow(member = member, onToggle = { onToggleOwner(member.id) })
            }
        }
    }
}

@Composable
private fun TeamMemberRow(member: Member, onToggle: (String) -> Unit) {
    val roleText = buildString {
        append(member.name)
        append(" · ")
        append(member.role.ifBlank { "Member" })
    }
    val secondaryText = buildString {
        append(member.role.ifBlank { "Member" })
        append(" · ")
        append("DeepSeek Harness")
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = { onToggle(member.id) })
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Round colored avatar
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(faceColor(member.id)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                initials(member.name),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                roleText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                secondaryText,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChatsTab(
    state: OrchTeamsState.UiState,
    onSend: (String) -> Unit,
    onEnsureTeam: () -> Unit
) {
    if (state.teams.isEmpty()) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(R.string.teams_no_team),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    LaunchedEffect(state.team?.id) {
        if (state.team == null && state.teams.isNotEmpty()) onEnsureTeam()
    }
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }

    LaunchedEffect(state.lines.size, state.chat?.id) {
        if (state.lines.isNotEmpty()) listState.scrollToItem(state.lines.lastIndex)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.lines.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.teams_chat_empty),
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                }
                items(state.lines, key = { it.seq }) { line -> ChatLineRow(state, line) }
            }

            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text(stringResource(R.string.teams_chat_placeholder), fontSize = 11.5.sp) },
                    textStyle = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onSend(draft); draft = "" }, enabled = draft.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.teams_chat_send), Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun TasksTab(
    state: OrchTeamsState.UiState,
    filter: TaskFilter,
    onFilter: (TaskFilter) -> Unit,
    expandedTaskId: String?,
    onToggleTask: (String) -> Unit,
    onDispatch: suspend (TeamTask) -> Unit,
    onOpenBoard: (String) -> Unit
) {
    val joined = state.joined
    val visible = state.tasks.filter { task ->
        (task.team == null || task.team == state.selectedTeamId) &&
            (state.ownerFilter == null || task.owner == state.ownerFilter) &&
            filter.matches(task)
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.teams_tasks_title),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(TaskFilter.entries.toList()) { entry ->
                FilterChip(
                    selected = filter == entry,
                    onClick = { onFilter(entry) },
                    label = { Text(stringResource(entry.label), fontSize = 10.sp) }
                )
            }
        }
        if (visible.isEmpty()) {
            Text(
                stringResource(R.string.teams_tasks_empty),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp)
            )
        } else {
            Column(Modifier.fillMaxWidth().heightIn(max = 130.dp).verticalScroll(rememberScrollState())) {
                visible.forEach { task ->
                    TaskRow(
                        task = task,
                        joined = joined[task.id],
                        member = state.members.firstOrNull { it.id == task.owner },
                        expanded = expandedTaskId == task.id,
                        onToggle = { onToggleTask(task.id) },
                        onDispatch = { onDispatch(task) },
                        onOpenBoard = onOpenBoard
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityTab() {
    Box(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            stringResource(R.string.teams_activity_empty),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun TaskRow(
    task: TeamTask,
    joined: OrchTaskRow?,
    member: Member?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDispatch: suspend () -> Unit,
    onOpenBoard: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val statusColor = when (task.status) {
        TaskStatus.NEEDS_YOU, TaskStatus.FAILED -> MaterialTheme.colorScheme.error
        TaskStatus.REVIEW -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusWord = stringResource(statusRes(task.status))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onToggle).padding(vertical = 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (member != null) {
                Box(
                    Modifier.size(18.dp).clip(CircleShape).background(faceColor(member.id)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(initials(member.name), fontSize = 8.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
            } else {
                Box(Modifier.size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "#${task.num} ${task.title}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val second = buildString {
                    append(member?.name ?: task.owner.take(8))
                    append(" · ")
                    append(statusWord)
                    if (task.note.isNotBlank()) {
                        append(" · ")
                        append(task.note)
                    }
                    if (joined != null) {
                        append(" · ")
                        append(joined.state)
                        append(' ')
                        append("${joined.budgetLeftSeconds / 60}m")
                    }
                }
                Text(second, fontSize = 10.sp, color = statusColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (expanded) {
            Column(Modifier.padding(start = 26.dp, top = 4.dp)) {
                if (task.brief.isNotBlank()) {
                    Text(task.brief, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                task.doneWhen?.takeIf { it.isNotBlank() }?.let {
                    Text("✓ $it", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                task.question?.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
                if (joined != null) {
                    Text(
                        "${joined.state} · ${joined.budgetLeftSeconds / 60}m",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { scope.launch { busy = true; try { onDispatch() } finally { busy = false } } },
                        enabled = member != null && !busy
                    ) { Text(stringResource(R.string.teams_dispatch), fontSize = 11.sp) }
                    if (joined != null) {
                        TextButton(onClick = { onOpenBoard(joined.id) }) {
                            Text(stringResource(R.string.teams_orch_open_board), fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatLineRow(state: OrchTeamsState.UiState, line: ChatLine) {
    val isUser = line.speaker == "user"
    val name = if (isUser) {
        stringResource(R.string.teams_chat_you)
    } else {
        state.members.firstOrNull { it.id == line.speaker }?.name ?: line.speaker.take(8)
    }
    val num = line.taskRef?.let { ref -> state.tasks.firstOrNull { it.id == ref }?.num }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(10.dp))
                .background(
                    if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surface
                )
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
                Spacer(Modifier.width(6.dp))
                Text(DateFormat.format("HH:mm", line.createdAt).toString(), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(line.text, fontSize = 12.sp, lineHeight = 16.sp)
            line.digest?.takeIf { it.isNotBlank() }?.let {
                Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            line.taskRef?.let { ref ->
                Spacer(Modifier.height(2.dp))
                Text(
                    "#${num ?: ref.take(6)}",
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// ---------------------------------------------------------------------- dialogs

@Composable
private fun AddMemberDialog(
    members: List<Member>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Boolean
) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    var agent by remember { mutableStateOf(AgentKind.CLAUDE.name) }
    var model by remember { mutableStateOf("") }
    var rejected by remember { mutableStateOf(false) }
    val taken = members.any { it.name.equals(name.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.teams_member_add), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; rejected = false },
                    label = { Text(stringResource(R.string.teams_member_name), fontSize = 11.sp) },
                    singleLine = true,
                    isError = taken || rejected,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = role,
                    onValueChange = { role = it },
                    label = { Text(stringResource(R.string.teams_member_role), fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource(R.string.teams_member_agent),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AgentKind.entries.forEach { kind ->
                        FilterChip(
                            selected = agent == kind.name,
                            onClick = { agent = kind.name },
                            label = { Text(kind.name, fontSize = 9.5.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text(stringResource(R.string.teams_member_model), fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (!onSave(name, role, agent, model)) rejected = true else onDismiss() },
                enabled = name.isNotBlank() && !taken
            ) { Text(stringResource(R.string.teams_member_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.teams_cancel)) } }
    )
}

@Composable
private fun NewTeamDialog(onDismiss: () -> Unit, onCreate: (String, String) -> Boolean) {
    var name by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("") }
    var rejected by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.teams_team_create), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; rejected = false },
                    label = { Text(stringResource(R.string.teams_team_name), fontSize = 11.sp) },
                    singleLine = true,
                    isError = rejected,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = purpose,
                    onValueChange = { purpose = it },
                    label = { Text(stringResource(R.string.teams_team_purpose), fontSize = 11.sp) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (!onCreate(name, purpose)) rejected = true else onDismiss() },
                enabled = name.isNotBlank()
            ) { Text(stringResource(R.string.teams_team_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.teams_cancel)) } }
    )
}

// ---------------------------------------------------------------------- small helpers

private fun statusRes(status: String): Int = when (status) {
    TaskStatus.TODO -> R.string.teams_status_todo
    TaskStatus.DOING -> R.string.teams_status_doing
    TaskStatus.WAITING -> R.string.teams_status_waiting
    TaskStatus.NEEDS_YOU -> R.string.teams_status_needs_you
    TaskStatus.REVIEW -> R.string.teams_status_review
    TaskStatus.DONE -> R.string.teams_status_done
    TaskStatus.FAILED -> R.string.teams_status_failed
    TaskStatus.CANCELLED -> R.string.teams_status_cancelled
    else -> R.string.teams_status_todo
}

@Composable
private fun faceColor(id: String): Color {
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.error
    )
    return palette[(id.hashCode() and Int.MAX_VALUE) % palette.size]
}

private fun initials(name: String): String =
    name.trim().split(Regex("[\\s_-]+")).filter { it.isNotEmpty() }.take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifEmpty { "?" }