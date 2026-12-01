package com.example.gemini.ui.ide

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.gemini.R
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
import com.example.gemini.data.daemon.*
import com.example.gemini.theme.ClaudeTerracotta
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitSourceControlView(
    activeProject: ProjectItem?,
    onOpenFileDiff: (filePath: String, isStaged: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf<GitStatusResponse?>(null) }
    var branches by remember { mutableStateOf<List<GitBranchInfo>>(emptyList()) }
    var commitLogs by remember { mutableStateOf<List<GitCommitLog>>(emptyList()) }
    var commitDetailsCache by remember { mutableStateOf<Map<String, GitCommitDetails>>(emptyMap()) }
    var expandedCommitHash by remember { mutableStateOf<String?>(null) }
    var loadingCommitHash by remember { mutableStateOf<String?>(null) }

    var isLoading by remember { mutableStateOf(false) }
    var isOperating by remember { mutableStateOf(false) }

    var commitMessage by remember { mutableStateOf("") }
    var stagedExpanded by remember { mutableStateOf(true) }
    var changesExpanded by remember { mutableStateOf(true) }
    var untrackedExpanded by remember { mutableStateOf(true) }
    var historyExpanded by remember { mutableStateOf(true) }

    var showBranchMenu by remember { mutableStateOf(false) }
    var showNewBranchDialog by remember { mutableStateOf(false) }
    var newBranchName by remember { mutableStateOf("") }
    var showStashMenu by remember { mutableStateOf(false) }
    var showStashDialog by remember { mutableStateOf(false) }
    var stashMessage by remember { mutableStateOf("") }

    var pendingDiscardFile by remember { mutableStateOf<String?>(null) }
    var showDiscardAllDialog by remember { mutableStateOf(false) }
    var showDiscardAllUntrackedDialog by remember { mutableStateOf(false) }
    var showUnstageAllDialog by remember { mutableStateOf(false) }
    var showPullDialog by remember { mutableStateOf(false) }
    var showPushDialog by remember { mutableStateOf(false) }
    var showCommitDialog by remember { mutableStateOf(false) }

    // P9: GitHub publish (device flow)
    var showPublishDialog by remember { mutableStateOf(false) }
    var showClientIdDialog by remember { mutableStateOf(false) }
    var publishClientIdInput by remember { mutableStateOf("") }
    var publishRepoName by remember { mutableStateOf("") }
    var publishDescription by remember { mutableStateOf("") }
    var publishPrivate by remember { mutableStateOf(true) }
    var publishBusy by remember { mutableStateOf(false) }
    var publishPhase by remember { mutableIntStateOf(0) } // 0 = form, 1 = authorize, 2 = done
    var publishMessage by remember { mutableStateOf("") }
    val publishDeviceCode = remember { mutableStateOf<com.example.gemini.data.remote.GitHubDeviceFlow.DeviceCode?>(null) }



    // Git Config Dialog State
    var showConfigDialog by remember { mutableStateOf(false) }
    var configPromptReason by remember { mutableStateOf<String?>(null) }
    var configUserName by remember { mutableStateOf("") }
    var configUserEmail by remember { mutableStateOf("") }
    var configPullRebase by remember { mutableStateOf("") }
    var configRemoteUrl by remember { mutableStateOf("") }
    var configIsGlobal by remember { mutableStateOf(false) }
    var isLoadingConfig by remember { mutableStateOf(false) }

    // Error / Detailed Output Modal State
    var executionError by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun refreshGitData() {
        val projPath = activeProject?.path ?: return
        scope.launch {
            val s = GitApiClient.getStatus(projPath)
            status = s
            if (s != null && s.isGitRepo) {
                branches = GitApiClient.getBranches(projPath)
                commitLogs = GitApiClient.getLog(projPath, 20)
            } else {
                branches = emptyList()
                commitLogs = emptyList()
            }
        }
    }

    // Initial load & Project switch
    LaunchedEffect(activeProject?.path) {
        if (activeProject != null) {
            isLoading = true
            refreshGitData()
            isLoading = false
        }
    }

    // Auto-detection: smart debounced background observer while Git tab is open (every 3 seconds)
    LaunchedEffect(activeProject?.path) {
        while (true) {
            delay(3000)
            val projPath = activeProject?.path ?: continue
            val freshStatus = GitApiClient.getStatus(projPath)
            if (freshStatus != null && freshStatus != status) {
                status = freshStatus
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        // --- 1. Branch & Sync Header ---
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (status?.isGitRepo != false) {
                    Box {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ClaudeTerracotta.copy(alpha = 0.15f),
                            modifier = Modifier.clickable { showBranchMenu = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AltRoute,
                                    contentDescription = null,
                                    tint = ClaudeTerracotta,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = status?.branch ?: "HEAD",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = ClaudeTerracotta,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = ClaudeTerracotta,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showBranchMenu,
                            onDismissRequest = { showBranchMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ide_git_create_new_branch), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showBranchMenu = false
                                    newBranchName = ""
                                    showNewBranchDialog = true
                                }
                            )
                            HorizontalDivider()
                            branches.forEach { b ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (b.isCurrent) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = ClaudeTerracotta,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }
                                            Text(
                                                text = b.name,
                                                fontWeight = if (b.isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                color = if (b.isCurrent) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    },
                                    onClick = {
                                        showBranchMenu = false
                                        val projPath = activeProject?.path ?: return@DropdownMenuItem
                                        scope.launch {
                                            isOperating = true
                                            val ok = GitApiClient.checkoutBranch(projPath, b.name, create = false)
                                            if (ok) {
                                                refreshGitData()
                                                Toast.makeText(context, context.getString(R.string.ide_git_switched_to_branch, b.name), Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, context.getString(R.string.ide_git_failed_switch_branch), Toast.LENGTH_SHORT).show()
                                            }
                                            isOperating = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.ide_git_control),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                if (status?.isGitRepo != false) {
                    // Pull Button
                    IconButton(
                        onClick = { showPullDialog = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(imageVector = Icons.Default.CloudDownload, contentDescription = stringResource(R.string.ide_git_pull), modifier = Modifier.size(16.dp))
                    }

                    // Push Button with Unpushed Commit Count Badge
                    val unpushedCount = status?.unpushedCount ?: status?.ahead ?: 0
                    Box {
                        IconButton(
                            onClick = { showPushDialog = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudUpload,
                                contentDescription = stringResource(R.string.ide_git_push),
                                tint = if (unpushedCount > 0) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (unpushedCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ClaudeTerracotta,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 2.dp, y = (-2).dp)
                            ) {
                                Text(
                                    text = if (unpushedCount > 99) "99+" else "$unpushedCount",
                                    color = Color.White,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 3.5.dp, vertical = 0.5.dp)
                                )
                            }
                        }
                    }

                    // Publish to GitHub (P9)
                    IconButton(
                        onClick = {
                            publishRepoName = ""
                            publishDescription = ""
                            publishPrivate = true
                            publishPhase = 0
                            publishMessage = ""
                            showPublishDialog = true
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = stringResource(R.string.ide_git_publish_github),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Stash Menu
                    Box {
                        IconButton(
                            onClick = { showStashMenu = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Archive, contentDescription = stringResource(R.string.ide_git_stash), modifier = Modifier.size(16.dp))
                        }

                        DropdownMenu(
                            expanded = showStashMenu,
                            onDismissRequest = { showStashMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ide_git_stash_changes_emoji)) },
                                onClick = {
                                    showStashMenu = false
                                    stashMessage = ""
                                    showStashDialog = true
                                }
                            )
                            if (status?.hasStash == true) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ide_git_pop_stash)) },
                                    onClick = {
                                        showStashMenu = false
                                        val projPath = activeProject?.path ?: return@DropdownMenuItem
                                        scope.launch {
                                            isOperating = true
                                            val ok = GitApiClient.stashPop(projPath)
                                            refreshGitData()
                                            Toast.makeText(context, context.getString(if (ok) R.string.ide_git_stash_applied else R.string.ide_git_stash_pop_failed), Toast.LENGTH_SHORT).show()
                                            isOperating = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // Config / Settings Button
                IconButton(
                    onClick = {
                        val projPath = activeProject?.path ?: return@IconButton
                        scope.launch {
                            isLoadingConfig = true
                            val cfg = GitApiClient.getConfig(projPath)
                            if (cfg != null) {
                                configUserName = cfg.userName
                                configUserEmail = cfg.userEmail
                                configPullRebase = cfg.pullRebase
                                configRemoteUrl = cfg.remoteUrl
                            }
                            isLoadingConfig = false
                            showConfigDialog = true
                        }
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(imageVector = Icons.Outlined.Settings, contentDescription = stringResource(R.string.ide_git_config), modifier = Modifier.size(16.dp))
                }

                // Refresh Button
                IconButton(
                    onClick = { refreshGitData() },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = stringResource(R.string.ide_refresh), modifier = Modifier.size(16.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // --- NON-GIT REPOSITORY VIEW ---
        if (status != null && !status!!.isGitRepo) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.ide_git_not_repo),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.ide_git_init_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                val projPath = activeProject?.path ?: return@Button
                                scope.launch {
                                    isOperating = true
                                    val res = GitApiClient.initRepo(projPath)
                                    if (res.success) {
                                        Toast.makeText(context, context.getString(R.string.ide_git_init_success), Toast.LENGTH_SHORT).show()
                                        refreshGitData()
                                    } else {
                                        executionError = Pair(
                                            context.getString(R.string.ide_git_init_failed),
                                            res.error.ifBlank { context.getString(R.string.ide_git_init_failed_detail) }
                                        )
                                    }
                                    isOperating = false
                                }
                            },
                            enabled = !isOperating,
                            colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                        ) {
                            if (isOperating) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                            } else {
                                Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.ide_git_init_repo), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            // --- 2. Commit Message Box ---
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (commitMessage.isNotBlank()) ClaudeTerracotta.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = commitMessage,
                    onValueChange = { commitMessage = it },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(ClaudeTerracotta),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp, max = 90.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.TopStart) {
                            if (commitMessage.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.ide_git_commit_message_placeholder),
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Commit Button
            Button(
                onClick = {
                    if (commitMessage.isBlank()) {
                        Toast.makeText(context, context.getString(R.string.ide_git_commit_message_required), Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val projPath = activeProject?.path ?: return@Button
                    scope.launch {
                        isOperating = true
                        val cfg = GitApiClient.getConfig(projPath)
                        isOperating = false
                        if (cfg == null || cfg.userName.isBlank() || cfg.userEmail.isBlank()) {
                            if (cfg != null) {
                                configUserName = cfg.userName
                                configUserEmail = cfg.userEmail
                                configPullRebase = cfg.pullRebase
                                configRemoteUrl = cfg.remoteUrl
                            }
                            configPromptReason = context.getString(R.string.ide_git_author_required)
                            showConfigDialog = true
                        } else {
                            showCommitDialog = true
                        }
                    }
                },
                enabled = !isOperating && (status?.hasChanges == true || commitMessage.isNotBlank()),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ClaudeTerracotta,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
            ) {
                if (isOperating) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                } else {
                    Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(stringResource(R.string.ide_git_commit), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(8.dp))

            // --- 3. Changes / Staged Lists & History (Scrollable) ---
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // STAGED CHANGES SECTION
                val staged = status?.stagedFiles ?: emptyList()
                if (staged.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = stringResource(R.string.ide_git_staged_changes),
                            count = staged.size,
                            isExpanded = stagedExpanded,
                            onToggle = { stagedExpanded = !stagedExpanded },
                            actions = {
                                IconButton(
                                    onClick = { showUnstageAllDialog = true },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Remove, contentDescription = stringResource(R.string.ide_git_unstage_all), modifier = Modifier.size(14.dp))
                                }
                            }
                        )
                    }

                    if (stagedExpanded) {
                        items(staged) { file ->
                            GitFileRow(
                                file = file,
                                onClick = { onOpenFileDiff(file.path, true) },
                                onAction = {
                                    val projPath = activeProject?.path ?: return@GitFileRow
                                    scope.launch {
                                        GitApiClient.unstage(projPath, listOf(file.path))
                                        refreshGitData()
                                    }
                                },
                                actionIcon = Icons.Default.Remove,
                                actionDesc = stringResource(R.string.ide_git_unstage)
                            )
                        }
                    }
                }

                // UNSTAGED CHANGES SECTION
                val unstaged = status?.unstagedFiles ?: emptyList()
                if (unstaged.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = stringResource(R.string.ide_git_changes),
                            count = unstaged.size,
                            isExpanded = changesExpanded,
                            onToggle = { changesExpanded = !changesExpanded },
                            actions = {
                                Row {
                                    IconButton(
                                        onClick = { showDiscardAllDialog = true },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Undo, contentDescription = stringResource(R.string.ide_git_discard_all), modifier = Modifier.size(13.dp), tint = Color(0xFFE57373))
                                    }
                                    IconButton(
                                        onClick = {
                                            val projPath = activeProject?.path ?: return@IconButton
                                            scope.launch {
                                                GitApiClient.stage(projPath, emptyList())
                                                refreshGitData()
                                            }
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Add, contentDescription = stringResource(R.string.ide_git_stage_all), modifier = Modifier.size(14.dp), tint = Color(0xFF81C784))
                                    }
                                }
                            }
                        )
                    }

                    if (changesExpanded) {
                        items(unstaged) { file ->
                            GitFileRow(
                                file = file,
                                onClick = { onOpenFileDiff(file.path, false) },
                                onAction = {
                                    val projPath = activeProject?.path ?: return@GitFileRow
                                    scope.launch {
                                        GitApiClient.stage(projPath, listOf(file.path))
                                        refreshGitData()
                                    }
                                },
                                actionIcon = Icons.Default.Add,
                                actionDesc = stringResource(R.string.ide_git_stage),
                                onDiscard = {
                                    pendingDiscardFile = file.path
                                }
                            )
                        }
                    }
                }

                // UNTRACKED FILES SECTION
                val untracked = status?.untrackedFiles ?: emptyList()
                if (untracked.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = stringResource(R.string.ide_git_untracked),
                            count = untracked.size,
                            isExpanded = untrackedExpanded,
                            onToggle = { untrackedExpanded = !untrackedExpanded },
                            actions = {
                                Row {
                                    IconButton(
                                        onClick = { showDiscardAllUntrackedDialog = true },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Undo, contentDescription = stringResource(R.string.ide_git_discard_all_untracked), modifier = Modifier.size(13.dp), tint = Color(0xFFE57373))
                                    }
                                    IconButton(
                                        onClick = {
                                            val projPath = activeProject?.path ?: return@IconButton
                                            scope.launch {
                                                GitApiClient.stage(projPath, untracked.map { it.path })
                                                refreshGitData()
                                            }
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.Add, contentDescription = stringResource(R.string.ide_git_stage_all_untracked), modifier = Modifier.size(14.dp), tint = Color(0xFF81C784))
                                    }
                                }
                            }
                        )
                    }

                    if (untrackedExpanded) {
                        items(untracked) { file ->
                            GitFileRow(
                                file = file,
                                onClick = { onOpenFileDiff(file.path, false) },
                                onAction = {
                                    val projPath = activeProject?.path ?: return@GitFileRow
                                    scope.launch {
                                        GitApiClient.stage(projPath, listOf(file.path))
                                        refreshGitData()
                                    }
                                },
                                actionIcon = Icons.Default.Add,
                                actionDesc = stringResource(R.string.ide_git_stage),
                                onDiscard = {
                                    pendingDiscardFile = file.path
                                }
                            )
                        }
                    }
                }

                // Empty state if no changes
                if (status != null && status?.hasChanges == false) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF4CAF50), modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(stringResource(R.string.ide_git_clean_tree), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                // COMMIT HISTORY SECTION
                item {
                    Spacer(modifier = Modifier.height(12.dp))
                    SectionHeader(
                        title = stringResource(R.string.ide_git_commit_history),
                        count = commitLogs.size,
                        isExpanded = historyExpanded,
                        onToggle = {
                            historyExpanded = !historyExpanded
                            if (historyExpanded && commitLogs.isEmpty()) {
                                val projPath = activeProject?.path ?: return@SectionHeader
                                scope.launch { commitLogs = GitApiClient.getLog(projPath, 20) }
                            }
                        }
                    )
                }

                if (historyExpanded) {
                    items(commitLogs) { commit ->
                        val isExpanded = expandedCommitHash == commit.hash
                        val details = commitDetailsCache[commit.hash]
                        val isLoadingDetails = loadingCommitHash == commit.hash

                        CommitLogRow(
                            commit = commit,
                            isExpanded = isExpanded,
                            details = details,
                            isLoadingDetails = isLoadingDetails,
                            onToggle = {
                                if (isExpanded) {
                                    expandedCommitHash = null
                                } else {
                                    expandedCommitHash = commit.hash
                                    if (details == null && activeProject != null) {
                                        loadingCommitHash = commit.hash
                                        scope.launch {
                                            val d = GitApiClient.getCommitDetails(activeProject.path, commit.hash)
                                            if (d != null) {
                                                commitDetailsCache = commitDetailsCache + (commit.hash to d)
                                            }
                                            loadingCommitHash = null
                                        }
                                    }
                                }
                            },
                            onOpenFileDiff = { filePath ->
                                val projPath = activeProject?.path ?: return@CommitLogRow
                                scope.launch {
                                    val diffText = GitApiClient.getCommitFileDiff(projPath, commit.hash, filePath) ?: ""
                                    TermuxDaemonManager.openDiffTab(filePath, diffText, false, commit.hash)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // --- DIALOGS ---

    // 1. Git Config Dialog
    if (showConfigDialog) {
        var pullRebaseMenuOpen by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                showConfigDialog = false
                configPromptReason = null
            },
            icon = { Icon(Icons.Default.Tune, contentDescription = null, tint = ClaudeTerracotta) },
            title = {
                Text(
                    text = stringResource(if (configPromptReason != null) R.string.ide_git_author_setup else R.string.ide_git_configuration),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (configPromptReason != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFFF3E0),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFB74D)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFFE65100), modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = configPromptReason!!,
                                    fontSize = 12.sp,
                                    color = Color(0xFFBF360C),
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

                    // user.name
                    Column {
                        Text(stringResource(R.string.ide_git_author_name), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(3.dp))
                        OutlinedTextField(
                            value = configUserName,
                            onValueChange = { configUserName = it },
                            placeholder = { Text(stringResource(R.string.ide_git_author_name_example), fontSize = 12.5.sp) },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // user.email
                    Column {
                        Text(stringResource(R.string.ide_git_author_email), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(3.dp))
                        OutlinedTextField(
                            value = configUserEmail,
                            onValueChange = { configUserEmail = it },
                            placeholder = { Text(stringResource(R.string.ide_git_author_email_example), fontSize = 12.5.sp) },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // pull.rebase strategy
                    Column {
                        Text(stringResource(R.string.ide_git_pull_rebase_strategy), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(3.dp))
                        Box {
                            OutlinedCard(
                                onClick = { pullRebaseMenuOpen = true },
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val label = when (configPullRebase) {
                                        "true" -> stringResource(R.string.ide_git_rebase_true)
                                        "merges" -> stringResource(R.string.ide_git_preserve_merges)
                                        "false" -> stringResource(R.string.ide_git_merge_default)
                                        else -> if (configPullRebase.isNotBlank()) configPullRebase else stringResource(R.string.ide_git_merge_default)
                                    }
                                    Text(label, fontSize = 13.sp)
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }

                            DropdownMenu(
                                expanded = pullRebaseMenuOpen,
                                onDismissRequest = { pullRebaseMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ide_git_merge_default)) },
                                    onClick = {
                                        configPullRebase = "false"
                                        pullRebaseMenuOpen = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ide_git_rebase_true)) },
                                    onClick = {
                                        configPullRebase = "true"
                                        pullRebaseMenuOpen = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ide_git_preserve_merges)) },
                                    onClick = {
                                        configPullRebase = "merges"
                                        pullRebaseMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    // Remote Origin URL
                    Column {
                        Text(stringResource(R.string.ide_git_remote_origin_url), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(3.dp))
                        OutlinedTextField(
                            value = configRemoteUrl,
                            onValueChange = { configRemoteUrl = it },
                            placeholder = { Text("https://github.com/user/repo.git", fontSize = 12.5.sp) },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Global Checkbox
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { configIsGlobal = !configIsGlobal }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(
                            checked = configIsGlobal,
                            onCheckedChange = { configIsGlobal = it },
                            colors = CheckboxDefaults.colors(checkedColor = ClaudeTerracotta)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Column {
                            Text(stringResource(R.string.ide_git_save_global), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.ide_git_applies_all_repos), fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val projPath = activeProject?.path ?: return@Button
                        if (configUserName.trim().isBlank() || configUserEmail.trim().isBlank()) {
                            Toast.makeText(context, context.getString(R.string.ide_git_author_fields_required), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        scope.launch {
                            isOperating = true
                            val res = GitApiClient.setConfig(
                                projectPath = projPath,
                                userName = configUserName.trim(),
                                userEmail = configUserEmail.trim(),
                                pullRebase = configPullRebase.trim(),
                                remoteUrl = configRemoteUrl.trim(),
                                isGlobal = configIsGlobal
                            )
                            if (res.success) {
                                Toast.makeText(context, context.getString(R.string.ide_git_config_saved), Toast.LENGTH_SHORT).show()
                                val wasPromptedForCommit = configPromptReason != null
                                showConfigDialog = false
                                configPromptReason = null
                                if (wasPromptedForCommit) {
                                    showCommitDialog = true
                                }
                            } else {
                                executionError = Pair(
                                    context.getString(R.string.ide_git_config_update_failed),
                                    res.error.ifBlank { context.getString(R.string.ide_git_config_update_failed_detail) }
                                )
                            }
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(stringResource(if (configPromptReason != null) R.string.ide_git_save_continue else R.string.ide_save))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showConfigDialog = false
                    configPromptReason = null
                }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // 2. Execution Error / Output Dialog
    if (executionError != null) {
        AlertDialog(
            onDismissRequest = { executionError = null },
            icon = { Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFE57373)) },
            title = { Text(executionError!!.first, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        Text(
                            text = executionError!!.second,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { executionError = null }) {
                    Text(stringResource(R.string.ide_dismiss), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // 3. Create New Branch Dialog
    if (showNewBranchDialog) {
        AlertDialog(
            onDismissRequest = { showNewBranchDialog = false },
            title = { Text(stringResource(R.string.ide_git_create_checkout_branch), fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = newBranchName,
                        onValueChange = { newBranchName = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(ClaudeTerracotta),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (newBranchName.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.ide_git_branch_name_placeholder),
                                        fontSize = 13.5.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val projPath = activeProject?.path ?: return@TextButton
                        val name = newBranchName.trim()
                        if (name.isNotBlank()) {
                            scope.launch {
                                isOperating = true
                                val ok = GitApiClient.checkoutBranch(projPath, name, create = true)
                                if (ok) {
                                    refreshGitData()
                                    Toast.makeText(context, context.getString(R.string.ide_git_branch_created, name), Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, context.getString(R.string.ide_git_branch_create_failed), Toast.LENGTH_SHORT).show()
                                }
                                isOperating = false
                            }
                        }
                        showNewBranchDialog = false
                    }
                ) {
                    Text(stringResource(R.string.ide_create), fontWeight = FontWeight.Bold, color = ClaudeTerracotta)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewBranchDialog = false }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // 4. Stash Changes Dialog
    if (showStashDialog) {
        AlertDialog(
            onDismissRequest = { showStashDialog = false },
            title = { Text(stringResource(R.string.ide_git_stash_changes), fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = stashMessage,
                        onValueChange = { stashMessage = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(ClaudeTerracotta),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (stashMessage.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.ide_git_stash_message_placeholder),
                                        fontSize = 13.5.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val projPath = activeProject?.path ?: return@TextButton
                        scope.launch {
                            isOperating = true
                            val ok = GitApiClient.stash(projPath, stashMessage.trim())
                            if (ok) {
                                refreshGitData()
                                Toast.makeText(context, context.getString(R.string.ide_git_changes_stashed), Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, context.getString(R.string.ide_git_stash_failed), Toast.LENGTH_SHORT).show()
                            }
                            isOperating = false
                        }
                        showStashDialog = false
                    }
                ) {
                    Text(stringResource(R.string.ide_git_stash), fontWeight = FontWeight.Bold, color = ClaudeTerracotta)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStashDialog = false }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // 5. Discard Single File Confirmation Dialog
    if (pendingDiscardFile != null) {
        val targetPath = pendingDiscardFile!!
        val fileName = File(targetPath).name
        AlertDialog(
            onDismissRequest = { pendingDiscardFile = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFE57373)) },
            title = { Text(stringResource(R.string.ide_git_discard_changes_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.ide_git_discard_file_message, fileName)) },
            confirmButton = {
                Button(
                    onClick = {
                        val filePath = pendingDiscardFile ?: return@Button
                        pendingDiscardFile = null
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            GitApiClient.discard(projPath, listOf(filePath))
                            refreshGitData()
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text(stringResource(R.string.ide_git_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDiscardFile = null }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // 6. Discard All Unstaged Changes Confirmation Dialog
    if (showDiscardAllDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardAllDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFE57373)) },
            title = { Text(stringResource(R.string.ide_git_discard_all_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.ide_git_discard_all_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardAllDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            GitApiClient.discard(projPath, emptyList())
                            refreshGitData()
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text(stringResource(R.string.ide_git_discard_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardAllDialog = false }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // Discard All Untracked Files Confirmation Dialog
    if (showDiscardAllUntrackedDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardAllUntrackedDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFE57373)) },
            title = { Text(stringResource(R.string.ide_git_discard_untracked_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.ide_git_discard_untracked_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardAllUntrackedDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        val untrackedPaths = status?.untrackedFiles?.map { it.path } ?: emptyList()
                        scope.launch {
                            isOperating = true
                            GitApiClient.discard(projPath, untrackedPaths)
                            refreshGitData()
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text(stringResource(R.string.ide_git_discard_untracked))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardAllUntrackedDialog = false }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // Unstage All Confirmation Dialog

    if (showUnstageAllDialog) {
        AlertDialog(
            onDismissRequest = { showUnstageAllDialog = false },
            icon = { Icon(Icons.Default.RemoveCircleOutline, contentDescription = null, tint = Color(0xFFE57373)) },
            title = { Text(stringResource(R.string.ide_git_unstage_all_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.ide_git_unstage_all_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showUnstageAllDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            val stagedPaths = status?.stagedFiles?.map { it.path } ?: emptyList()
                            GitApiClient.unstage(projPath, stagedPaths)
                            refreshGitData()
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(stringResource(R.string.ide_git_unstage_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnstageAllDialog = false }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // 7. Git Pull Confirmation Dialog
    if (showPullDialog) {
        AlertDialog(
            onDismissRequest = { showPullDialog = false },
            icon = { Icon(Icons.Default.CloudDownload, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(stringResource(R.string.ide_git_pull_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.ide_git_pull_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showPullDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            val res = GitApiClient.pullDetailed(projPath)
                            refreshGitData()
                            if (res.success) {
                                Toast.makeText(context, context.getString(R.string.ide_git_pull_success), Toast.LENGTH_SHORT).show()
                            } else {
                                executionError = Pair(
                                    context.getString(R.string.ide_git_pull_failed),
                                    (res.error.ifBlank { res.output }).ifBlank { context.getString(R.string.ide_git_pull_failed_detail) }
                                )
                            }
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(stringResource(R.string.ide_git_pull))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPullDialog = false }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // 8. Git Push Confirmation Dialog
    if (showPushDialog) {
        val unpushedCount = status?.unpushedCount ?: status?.ahead ?: 0
        AlertDialog(
            onDismissRequest = { showPushDialog = false },
            icon = { Icon(Icons.Default.CloudUpload, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(stringResource(R.string.ide_git_push_title), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    if (unpushedCount > 0) {
                        Text(
                            stringResource(
                                if (unpushedCount > 1) R.string.ide_git_push_unpushed_many else R.string.ide_git_push_unpushed_one,
                                unpushedCount,
                                status?.branch ?: "HEAD"
                            )
                        )
                    } else {
                        Text(stringResource(R.string.ide_git_push_message, status?.branch ?: "HEAD"))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPushDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            val res = GitApiClient.pushDetailed(projPath)
                            refreshGitData()
                            if (res.success) {
                                Toast.makeText(context, context.getString(R.string.ide_git_push_success), Toast.LENGTH_SHORT).show()
                            } else {
                                executionError = Pair(
                                    context.getString(R.string.ide_git_push_failed),
                                    (res.error.ifBlank { res.output }).ifBlank { context.getString(R.string.ide_git_push_failed_detail) }
                                )
                            }
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(
                        if (unpushedCount > 0) stringResource(R.string.ide_git_push_with_count, unpushedCount)
                        else stringResource(R.string.ide_git_push)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showPushDialog = false }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // 9. Commit Confirmation Dialog
    if (showCommitDialog) {
        AlertDialog(
            onDismissRequest = { showCommitDialog = false },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(stringResource(R.string.ide_git_confirm_commit), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(stringResource(R.string.ide_git_confirm_commit_message))
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = commitMessage.trim(),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCommitDialog = false
                        val projPath = activeProject?.path ?: return@Button
                        scope.launch {
                            isOperating = true
                            if (status?.stagedFiles.isNullOrEmpty()) {
                                GitApiClient.stage(projPath, emptyList())
                            }
                            val res = GitApiClient.commitDetailed(projPath, commitMessage.trim())
                            if (res.success) {
                                commitMessage = ""
                                refreshGitData()
                                Toast.makeText(context, context.getString(R.string.ide_git_committed), Toast.LENGTH_SHORT).show()
                            } else {
                                val err = res.error.takeIf { it.isNotBlank() } ?: context.getString(R.string.ide_git_commit_failed)
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                            isOperating = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) {
                    Text(stringResource(R.string.ide_git_commit))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCommitDialog = false }) {
                    Text(stringResource(R.string.ide_cancel))
                }
            }
        )
    }

    // 10. Publish to GitHub (P9, device flow)
    if (showPublishDialog) {
        val authPrefs = remember { com.example.gemini.data.preferences.AuthPreferences(context) }
        AlertDialog(
            onDismissRequest = {
                if (!publishBusy) showPublishDialog = false
            },
            icon = { Icon(Icons.Default.Link, contentDescription = null, tint = ClaudeTerracotta) },
            title = { Text(stringResource(R.string.ide_git_publish_github), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    if (authPrefs.getGithubClientIdSync().isBlank()) {
                        Text(
                            stringResource(R.string.ide_git_client_id_needed),
                            fontSize = 12.5.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { showClientIdDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.ide_git_configure_client_id), fontSize = 13.sp)
                        }
                    } else {
                        when (publishPhase) {
                            0 -> {
                                OutlinedTextField(
                                    value = publishRepoName,
                                    onValueChange = { publishRepoName = it },
                                    label = { Text(stringResource(R.string.ide_git_repo_name)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = publishDescription,
                                    onValueChange = { publishDescription = it },
                                    label = { Text(stringResource(R.string.ide_git_description_optional)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = publishPrivate,
                                        onCheckedChange = { publishPrivate = it },
                                        colors = CheckboxDefaults.colors(checkedColor = ClaudeTerracotta)
                                    )
                                    Text(stringResource(R.string.ide_git_private_repo), fontSize = 13.sp)
                                }
                                if (publishMessage.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(publishMessage, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                }
                            }
                            1 -> {
                                Text(
                                    publishMessage,
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            else -> {
                                Text(publishMessage, fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (authPrefs.getGithubClientIdSync().isBlank()) {
                    Button(onClick = { showPublishDialog = false }, colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)) {
                        Text(stringResource(R.string.ide_close))
                    }
                } else if (publishPhase == 0) {
                    Button(
                        enabled = !publishBusy && publishRepoName.isNotBlank(),
                        onClick = {
                            val projPath = activeProject?.path ?: return@Button
                            publishBusy = true
                            scope.launch {
                                val codeRes = com.example.gemini.data.remote.GitHubDeviceFlow.requestDeviceCode(authPrefs.getGithubClientIdSync())
                                codeRes.fold(
                                    onSuccess = { code ->
                                        publishDeviceCode.value = code
                                        publishPhase = 1
                                        publishMessage = context.getString(R.string.ide_git_device_flow_instructions, code.verificationUri, code.userCode)
                                    },
                                    onFailure = { err ->
                                        publishMessage = err.message ?: context.getString(R.string.ide_git_device_flow_failed)
                                    }
                                )
                                publishBusy = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                    ) {
                        Text(stringResource(R.string.ide_git_start), fontWeight = FontWeight.SemiBold)
                    }
                } else if (publishPhase == 1) {
                    Button(
                        enabled = !publishBusy,
                        onClick = {
                            publishBusy = true
                            scope.launch {
                                val clientId = authPrefs.getGithubClientIdSync()
                                val code = publishDeviceCode.value
                                if (code == null) {
                                    publishMessage = context.getString(R.string.ide_git_device_flow_expired)
                                    publishPhase = 0
                                    publishBusy = false
                                    return@launch
                                }
                                val tokenRes = com.example.gemini.data.remote.GitHubDeviceFlow.pollAccessToken(clientId, code)
                                tokenRes.fold(
                                    onSuccess = { token ->
                                        val repoRes = com.example.gemini.data.remote.GitHubDeviceFlow.createRepository(
                                            token.accessToken, publishRepoName.trim(), publishDescription.trim(), publishPrivate
                                        )
                                        repoRes.fold(
                                            onSuccess = { (owner, repoName) ->
                                                val remoteUrl = com.example.gemini.data.remote.GitHubDeviceFlow.authenticatedRemoteUrl(token.accessToken, owner, repoName)
                                                val projPath = activeProject?.path ?: ""
                                                val cfg = GitApiClient.setConfig(projPath, remoteUrl = remoteUrl)
                                                if (cfg.success) {
                                                    val push = GitApiClient.pushDetailed(projPath)
                                                    if (push.success) {
                                                        publishPhase = 2
                                                        publishMessage = context.getString(R.string.ide_git_published, owner, repoName)
                                                        refreshGitData()
                                                    } else {
                                                        publishPhase = 2
                                                        publishMessage = context.getString(R.string.ide_git_repo_created_push_failed, owner, repoName, push.error)
                                                    }
                                                } else {
                                                    publishPhase = 2
                                                    publishMessage = context.getString(R.string.ide_git_repo_created_config_failed, cfg.error)
                                                }
                                            },
                                            onFailure = { err ->
                                                publishMessage = err.message ?: context.getString(R.string.ide_git_repo_creation_failed)
                                            }
                                        )
                                    },
                                    onFailure = { err ->
                                        publishMessage = err.message ?: context.getString(R.string.ide_git_authorization_failed)
                                    }
                                )
                                publishBusy = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                    ) {
                        Text(
                            stringResource(if (publishBusy) R.string.ide_git_working else R.string.ide_git_authorized_continue),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Button(onClick = { showPublishDialog = false }, colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)) {
                        Text(stringResource(R.string.ide_git_done))
                    }
                }
            },
            dismissButton = {
                if (!publishBusy && publishPhase != 1) {
                    TextButton(onClick = { showPublishDialog = false }) { Text(stringResource(R.string.ide_cancel)) }
                }
            }
        )
    }

    if (showClientIdDialog) {
        AlertDialog(
            onDismissRequest = { showClientIdDialog = false },
            title = { Text(stringResource(R.string.ide_git_oauth_client_id)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.ide_git_oauth_instructions),
                        fontSize = 12.5.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = publishClientIdInput,
                        onValueChange = { publishClientIdInput = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val authPrefs = com.example.gemini.data.preferences.AuthPreferences(context)
                        authPrefs.setGithubClientId(publishClientIdInput.trim())
                        showClientIdDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                ) { Text(stringResource(R.string.ide_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showClientIdDialog = false }) { Text(stringResource(R.string.ide_cancel)) }
            }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    actions: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(6.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                text = count.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        actions?.invoke()
    }
}

@Composable
private fun GitFileRow(
    file: GitFileStatus,
    onClick: () -> Unit,
    onAction: () -> Unit,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    actionDesc: String,
    onDiscard: (() -> Unit)? = null
) {
    val fileName = remember(file.path) { File(file.path).name }
    val parentDir = remember(file.path) { File(file.path).parent ?: "" }

    val (statusBg, statusFg) = when (file.status) {
        "M" -> Pair(Color(0xFFFFF3E0), Color(0xFFE65100))
        "A", "U" -> Pair(Color(0xFFE8F5E9), Color(0xFF2E7D32))
        "D" -> Pair(Color(0xFFFFEBEE), Color(0xFFC62828))
        "R" -> Pair(Color(0xFFE3F2FD), Color(0xFF1565C0))
        else -> Pair(Color(0xFFF5F5F5), Color(0xFF424242))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Status badge (M, A, D, U)
        Surface(
            shape = RoundedCornerShape(3.dp),
            color = statusBg
        ) {
            Text(
                text = file.status,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = statusFg,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fileName,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (parentDir.isNotBlank()) {
                Text(
                    text = parentDir,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onDiscard != null) {
            IconButton(
                onClick = onDiscard,
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Undo,
                    contentDescription = stringResource(R.string.ide_git_discard),
                    tint = Color(0xFFE57373),
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        IconButton(
            onClick = onAction,
            modifier = Modifier.size(24.dp)
        ) {
            Icon(
                imageVector = actionIcon,
                contentDescription = actionDesc,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun CommitLogRow(
    commit: GitCommitLog,
    isExpanded: Boolean = false,
    details: GitCommitDetails? = null,
    isLoadingDetails: Boolean = false,
    onToggle: () -> Unit = {},
    onOpenFileDiff: (filePath: String) -> Unit = {}
) {
    Card(
        shape = RoundedCornerShape(6.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isExpanded) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = commit.shortHash,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ClaudeTerracotta,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
                if (commit.isUnpushed) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFFFFF3E0),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, Color(0xFFFFB74D))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudOff,
                                contentDescription = null,
                                tint = Color(0xFFE65100),
                                modifier = Modifier.size(9.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = stringResource(R.string.ide_git_not_pushed),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE65100)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = commit.author,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = commit.date,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = commit.message,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (isExpanded) 4 else 2,
                overflow = TextOverflow.Ellipsis
            )

            // Expanded Commit Details
            if (isExpanded) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(6.dp))

                if (isLoadingDetails) {
                    Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = ClaudeTerracotta, strokeWidth = 2.dp)
                    }
                } else if (details != null) {
                    if (details.body.isNotBlank()) {
                        Text(
                            text = details.body,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }

                    if (details.changedFiles.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.ide_git_changed_files, details.changedFiles.size),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )

                        details.changedFiles.forEach { fileChange ->
                            val (badgeBg, badgeFg) = when (fileChange.status) {
                                "M" -> Pair(Color(0xFFFFF3E0), Color(0xFFE65100))
                                "A" -> Pair(Color(0xFFE8F5E9), Color(0xFF2E7D32))
                                "D" -> Pair(Color(0xFFFFEBEE), Color(0xFFC62828))
                                else -> Pair(Color(0xFFF5F5F5), Color(0xFF424242))
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onOpenFileDiff(fileChange.path) }
                                    .padding(vertical = 3.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(shape = RoundedCornerShape(3.dp), color = badgeBg) {
                                    Text(
                                        text = fileChange.status,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 0.5.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = fileChange.path,
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.ide_git_no_changed_files),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        }
    }
}
