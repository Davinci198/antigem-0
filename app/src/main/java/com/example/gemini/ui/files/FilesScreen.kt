package com.example.gemini.ui.files

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.daemon.FsFindResult
import com.example.gemini.data.daemon.FsItemNode
import com.example.gemini.data.daemon.IdeApiClient
import com.example.gemini.data.daemon.SearchMatch
import com.example.gemini.data.file.FsRoot
import com.example.gemini.data.file.FsRoots
import com.example.gemini.theme.ClaudeTerracotta
import com.example.gemini.ui.components.FullScreenImageDialog
import com.example.gemini.ui.components.SwitcherPageState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.io.File

/**
 * The Files screen: the app's own home and shared storage, browsed through the IDE bridge.
 *
 * It exists because the floating switcher offers a Files entry (upstream has one since Notes
 * and Files were added as switcher items) — an item with no screen behind it is a dead button.
 * It reuses the same bridge calls the folder manager uses, so `~` means the same tree in both.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    isVisible: Boolean,
    onClose: () -> Unit,
    onOpenInIde: (path: String, name: String, content: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var currentPath by rememberSaveable { mutableStateOf("~") }
    // The page overview shows where the user left Files (same live signal as upstream).
    LaunchedEffect(currentPath) { SwitcherPageState.filesPath.value = currentPath }
    var parentPath by rememberSaveable { mutableStateOf("") }
    var homePath by rememberSaveable { mutableStateOf("") }
    var items by remember { mutableStateOf<List<FsItemNode>>(emptyList()) }
    var search by rememberSaveable(currentPath) { mutableStateOf<String?>(null) }
    var manageHere by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("files_screen", Context.MODE_PRIVATE) }
    var sort by rememberSaveable { mutableStateOf(prefs.getString("sort", SORT_NAME) ?: SORT_NAME) }
    var sortDesc by rememberSaveable { mutableStateOf(prefs.getBoolean("sort_desc", false)) }
    var sortMenu by remember { mutableStateOf(false) }
    var showHidden by rememberSaveable { mutableStateOf(prefs.getBoolean("show_hidden", true)) }
    var deepSearch by remember { mutableStateOf(false) }
    var deepSearchResults by remember { mutableStateOf<FsFindResult?>(null) }
    var deepSearchLoading by remember { mutableStateOf(false) }
    // Find-in-file-contents dialog state (bridge ripgrep search, shown over this screen).
    var findContentOpen by remember { mutableStateOf(false) }
    var findContentResults by remember { mutableStateOf<List<SearchMatch>?>(null) }
    var findContentLoading by remember { mutableStateOf(false) }
    var findContentError by remember { mutableStateOf(false) }
    var findContentNotice by remember { mutableStateOf(false) }
    var findContentOpening by remember { mutableStateOf<String?>(null) }
    // Each run takes a number; a late answer for a dismissed dialog is dropped.
    var findContentSeq by remember { mutableIntStateOf(0) }
    val deepQuery = search.orEmpty().trim()
    val deepMode = deepSearch && deepQuery.length >= 2
    val deepShown = deepMode && deepSearchResults != null
    val visibleItems = remember(items, search, sort, sortDesc, showHidden, deepSearch, deepSearchResults) {
        val query = search.orEmpty().trim()
        val deep = deepSearch && deepSearchResults != null && query.length >= 2
        val base = if (deep) deepSearchResults!!.matches else items
        val listed = if (showHidden) base else base.filterNot { it.name.startsWith(".") }
        val filtered = if (query.isEmpty() || deep) listed else listed.filter { it.name.contains(query, ignoreCase = true) }
        val order: Comparator<FsItemNode> = when (sort) {
            SORT_SIZE -> compareByDescending { it.size }
            SORT_MODIFIED -> compareByDescending { it.modTime }
            SORT_TYPE -> compareBy<FsItemNode> { it.ext.trimStart('.').lowercase().ifBlank { "\uFFFF" } }
                .thenBy { it.name.lowercase() }
            else -> compareBy { it.name.lowercase() }
        }
        // Direction reverses only the order, after the folders-first grouping, so folders stay first.
        val directed = if (sortDesc) order.reversed() else order
        filtered.sortedWith(compareByDescending<FsItemNode> { it.isDir }.thenComparing(directed))
    }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadedOnce by remember { mutableStateOf(false) }

    var selected by remember { mutableStateOf<FsItemNode?>(null) }
    val selectedPaths = remember(currentPath) { mutableStateListOf<String>() }
    val selecting = selectedPaths.isNotEmpty()
    val allSelected by derivedStateOf { visibleItems.isNotEmpty() && visibleItems.all { it.path in selectedPaths } }
    fun togglePath(path: String) {
        if (!selectedPaths.remove(path)) selectedPaths.add(path)
    }
    fun toggleSelectAll() {
        if (allSelected) selectedPaths.clear() else selectedPaths.addAll(visibleItems.map { it.path })
    }
    var renaming by remember { mutableStateOf<FsItemNode?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<FsItemNode?>(null) }
    var details by remember { mutableStateOf<FsItemNode?>(null) }
    var preview by remember { mutableStateOf<FsItemNode?>(null) }
    var imagePreview by remember { mutableStateOf<File?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    var folderName by remember { mutableStateOf("") }
    var creatingFile by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // Every load takes a generation; a slower, older answer must not overwrite a newer one.
    var loadGeneration by remember { mutableIntStateOf(0) }

    suspend fun load(path: String) {
        val generation = ++loadGeneration
        // The gate every navigation goes through; a stale saved path must not reach the bridge.
        val safePath = if (FsRoots.isAllowed(context, path)) FsRoots.normalize(path) else "~"
        isLoading = true
        error = null
        // Recursive results belong to the folder they were found in; drop them before the new listing.
        deepSearchResults = null
        deepSearchLoading = false
        val result = IdeApiClient.browseDirectory(safePath)
        if (generation != loadGeneration) return
        if (result == null) {
            // A stale path from an older build can point outside the trees the bridge serves.
            if (safePath != "~") {
                val home = IdeApiClient.browseDirectory("~")
                if (generation != loadGeneration) return
                if (home != null) {
                    currentPath = home.currentPath
                    parentPath = home.parentPath
                    homePath = home.homePath
                    items = home.items
                    error = context.getString(R.string.files_err_dir_not_found, safePath)
                } else {
                    error = context.getString(R.string.files_err_cannot_browse)
                }
            } else {
                error = context.getString(R.string.files_err_cannot_browse)
            }
        } else if (!FsRoots.isAllowed(context, result.currentPath)) {
            // The bridge answered with a path outside the two trees (or a stale saved one).
            // Do not adopt it, and do not let later actions work on it.
            error = context.getString(R.string.files_err_cannot_browse)
        } else {
            currentPath = result.currentPath
            parentPath = if (FsRoots.isAllowed(context, result.parentPath)) result.parentPath else ""
            homePath = result.homePath
            items = result.items.sortedWith(compareByDescending<FsItemNode> { it.isDir }.thenBy { it.name.lowercase() })
        }
        isLoading = false
        // A recursive result can be selected without ever being in `items`; keep those while that mode is on.
        if (!deepMode) selectedPaths.retainAll(items.map { it.path }.toSet())
        loadedOnce = true
    }

    fun navigate(path: String) {
        if (!FsRoots.isAllowed(context, path)) return
        scope.launch { load(FsRoots.normalize(path)) }
    }

    LaunchedEffect(isVisible) {
        if (isVisible && !loadedOnce) load(currentPath)
    }

    val canGoUp = parentPath.isNotBlank() && FsRoots.isAllowed(context, parentPath)

    // One handler, explicit priority: selection, then search, then up, then leave.
    BackHandler(enabled = isVisible) {
        when {
            selecting -> selectedPaths.clear()
            search != null -> {
                search = null
                deepSearch = false
                deepSearchResults = null
            }
            canGoUp -> navigate(parentPath)
            else -> onClose()
        }
    }

    // Deep search effect
    val searchQuery = search?.trim().orEmpty()
    LaunchedEffect(searchQuery, deepSearch, currentPath) {
        if (deepSearch && searchQuery.length >= 2) {
            val queryToSearch = searchQuery.trim()
            deepSearchLoading = true
            delay(500)
            val result = IdeApiClient.findFiles(currentPath, queryToSearch)
            // The coroutine above is cancelled on a new keystroke, but a blocking HTTP call can
            // still return; only the answer for what the field says now may be shown.
            if (search?.trim() == queryToSearch) {
                deepSearchResults = result
                deepSearchLoading = false
            }
        } else {
            deepSearchResults = null
            deepSearchLoading = false
        }
    }

    fun openFile(item: FsItemNode) {
        scope.launch {
            // Check if it's an image file first
            val ext = item.ext.trimStart('.').lowercase()
            if (ext in IMAGE_EXTENSIONS && !item.isDir) {
                val hostFile = FileShare.hostFile(context, item.path)
                if (hostFile != null && hostFile.isFile && hostFile.canRead()) {
                    imagePreview = hostFile
                    return@launch
                } else {
                    snackbar.showSnackbar(context.getString(R.string.files_preview_image_unavailable))
                    return@launch
                }
            }
            busy = true
            try {
                val read = IdeApiClient.readFileDetailed(item.path)
                if (read == null || read.category != "text") {
                    snackbar.showSnackbar(context.getString(R.string.files_screen_cannot_open))
                    return@launch
                }
                onOpenInIde(item.path, item.name, read.content)
            } finally {
                busy = false
            }
        }
    }

    fun openContentMatch(match: SearchMatch) {
        scope.launch {
            findContentOpening = match.path
            findContentNotice = false
            try {
                val read = IdeApiClient.readFileDetailed(match.path)
                if (read == null || read.category != "text") {
                    findContentNotice = true
                } else {
                    findContentOpen = false
                    onOpenInIde(match.path, match.path.substringAfterLast('/'), read.content)
                }
            } catch (e: Exception) {
                findContentNotice = true
            } finally {
                findContentOpening = null
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        when {
                            selecting -> selectedPaths.clear()
                            search != null -> {
                                search = null
                                deepSearch = false
                                deepSearchResults = null
                            }
                            canGoUp -> navigate(parentPath)
                            else -> onClose()
                        }
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (canGoUp) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                        contentDescription = stringResource(if (selecting) R.string.files_end_selection else R.string.files_screen_close),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
                Spacer(Modifier.width(2.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (selecting) stringResource(R.string.files_selected_count, selectedPaths.size)
                            else stringResource(R.string.files_screen_title),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (currentPath == "~") stringResource(R.string.files_screen_home) else currentPath,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ClaudeTerracotta)
                    Spacer(Modifier.width(8.dp))
                }
                if (selecting) {
                    IconButton(onClick = {
                        clipboard.setText(AnnotatedString(selectedPaths.joinToString("\n")))
                        selectedPaths.clear()
                    }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.files_copy_paths))
                    }
                    IconButton(onClick = { toggleSelectAll() }) {
                        Icon(
                            imageVector = if (allSelected) Icons.Filled.CheckBox else Icons.Outlined.CheckBox,
                            contentDescription = stringResource(if (allSelected) R.string.files_select_all_deselect else R.string.files_select_all),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                IconButton(
                    onClick = { scope.launch { load(currentPath) } },
                    enabled = !isLoading,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.files_screen_refresh), modifier = Modifier.size(19.dp))
                }
                Box {
                    IconButton(
                        onClick = { sortMenu = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.files_sort), modifier = Modifier.size(19.dp))
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        listOf(
                            SORT_NAME to R.string.files_sort_name,
                            SORT_SIZE to R.string.files_sort_size,
                            SORT_TYPE to R.string.files_sort_type,
                            SORT_MODIFIED to R.string.files_sort_modified
                        ).forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(stringResource(label), fontSize = 13.sp) },
                                leadingIcon = if (sort == key) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = {
                                    sort = key
                                    prefs.edit().putString("sort", key).apply()
                                    sortMenu = false
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        val next = !sortDesc
                        sortDesc = next
                        prefs.edit().putBoolean("sort_desc", next).apply()
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (sortDesc) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward,
                        contentDescription = stringResource(if (sortDesc) R.string.files_sort_descending else R.string.files_sort_ascending),
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = {
                        val next = !showHidden
                        showHidden = next
                        prefs.edit().putBoolean("show_hidden", next).apply()
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (showHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(if (showHidden) R.string.files_hidden_hide else R.string.files_hidden_show),
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = { newFileName = ""; creatingFile = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = stringResource(R.string.files_new_file), modifier = Modifier.size(19.dp))
                }
                IconButton(
                    onClick = { folderName = ""; creatingFolder = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Outlined.CreateNewFolder, contentDescription = stringResource(R.string.files_screen_new_folder), modifier = Modifier.size(19.dp))
                }
                IconButton(
                    onClick = { manageHere = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Outlined.Folder, contentDescription = stringResource(R.string.files_manage_here), modifier = Modifier.size(19.dp))
                }
            }

            if (search == null) {
                TextButton(onClick = { search = "" }) {
                    Icon(Icons.Outlined.Search, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.files_screen_search))
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = search.orEmpty(),
                        onValueChange = { search = it },
                        label = { Text(stringResource(R.string.files_screen_search)) },
                        trailingIcon = {
                            IconButton(onClick = { search = null; deepSearch = false; deepSearchResults = null }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.files_screen_close_search))
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val query = search.orEmpty().trim()
                            findContentResults = null
                            findContentError = false
                            findContentNotice = false
                            findContentOpening = null
                            findContentLoading = true
                            findContentOpen = true
                            val seq = ++findContentSeq
                            scope.launch {
                                val found = try {
                                    IdeApiClient.searchCode(query, currentPath)
                                } catch (e: Exception) {
                                    null
                                }
                                if (seq != findContentSeq) return@launch
                                if (found == null) {
                                    findContentError = true
                                } else {
                                    findContentResults = found.take(100)
                                }
                                findContentLoading = false
                            }
                        },
                        enabled = search.orEmpty().trim().length >= 2,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.files_find_content))
                    }
                    FilterChip(
                        selected = deepSearch,
                        onClick = { deepSearch = !deepSearch },
                        label = { Text(stringResource(R.string.files_search_subfolders)) }
                    )
                }
            }

            // Roots
            val roots = remember { FsRoots.all(context) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                roots.forEach { root ->
                    val isCurrent = FsRoots.normalize(currentPath) == FsRoots.normalize(root.path) ||
                        (root.path == "~" && (currentPath == homePath || currentPath == "~"))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isCurrent) ClaudeTerracotta.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (isCurrent) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                        modifier = Modifier.clickable { navigate(root.path) }
                    ) {
                        Text(
                            text = root.label,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            fontSize = 11.5.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            color = if (isCurrent) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            // Breadcrumbs for the current path, below the roots strip.
            val breadcrumbs = remember(currentPath, roots) { breadcrumbEntries(context, roots, currentPath) }
            if (breadcrumbs.isNotEmpty()) {
                val shown = if (breadcrumbs.size > MAX_BREADCRUMBS) breadcrumbs.takeLast(MAX_BREADCRUMBS) else breadcrumbs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (shown.size < breadcrumbs.size) {
                        Text(text = "…", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                        Text(text = "/", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
                    }
                    shown.forEachIndexed { index, crumb ->
                        if (index > 0) {
                            Text(text = "/", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
                        }
                        val isLast = index == shown.lastIndex
                        val canOpen = !isLast && FsRoots.isAllowed(context, crumb.target)
                        Text(
                            text = crumb.label,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isLast) MaterialTheme.colorScheme.onSurface else ClaudeTerracotta,
                            modifier = Modifier
                                .clickable(enabled = canOpen) { navigate(crumb.target) }
                                .padding(horizontal = 2.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            when {
                deepSearchLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ClaudeTerracotta, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                }

                isLoading && items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ClaudeTerracotta, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                }

                error != null && items.isEmpty() -> Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = error.orEmpty(),
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = ClaudeTerracotta,
                        modifier = Modifier.clickable { scope.launch { load(currentPath) } }
                    ) {
                        Text(
                            text = stringResource(R.string.files_screen_retry),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }

                visibleItems.isEmpty() -> Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f), modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(
                            if (deepShown) R.string.files_search_empty_deep
                            else if (items.isEmpty()) R.string.files_screen_empty
                            else R.string.files_screen_no_matches
                        ),
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // Truncated message
                    if (deepShown && deepSearchResults?.truncated == true) {
                        item {
                            Text(
                                text = stringResource(R.string.files_search_truncated, deepSearchResults!!.matches.size),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    items(visibleItems, key = { it.path }) { item ->
                        FileRow(
                            item = item,
                            checked = if (selecting) item.path in selectedPaths else null,
                            onClick = {
                                when {
                                    selecting -> togglePath(item.path)
                                    item.isDir -> navigate(item.path)
                                    else -> openFile(item)
                                }
                            },
                            onLongClick = {
                                if (selecting) togglePath(item.path) else {
                                    selected = item
                                    renameText = item.name
                                }
                            },
                            showParentPath = deepShown
                        )
                    }
                }
            }
        }
    }

    // Find in file contents (bridge ripgrep search over the current folder).
    if (findContentOpen) {
        AlertDialog(
            onDismissRequest = {
                findContentOpen = false
                findContentSeq++
                findContentLoading = false
                findContentResults = null
            },
            title = {
                Text(
                    stringResource(R.string.files_find_content),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                when {
                    findContentLoading -> Box(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = ClaudeTerracotta, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                    }
                    findContentError -> Text(
                        stringResource(R.string.files_find_content_failed),
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    findContentResults == null -> Unit
                    findContentResults!!.isEmpty() -> Text(
                        stringResource(R.string.files_find_content_empty),
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    else -> Column(Modifier.fillMaxWidth()) {
                        if (findContentNotice) {
                            Text(
                                stringResource(R.string.files_find_content_cannot_open),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                            items(findContentResults!!, key = { "${it.path}:${it.lineNumber}" }) { match ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = findContentOpening == null) { openContentMatch(match) }
                                        .padding(vertical = 6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            match.path.substringAfterLast('/'),
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (findContentOpening == match.path) {
                                            CircularProgressIndicator(
                                                color = ClaudeTerracotta,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Text(
                                                ":${match.lineNumber}",
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                            )
                                        }
                                    }
                                    Text(
                                        match.lineText,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { findContentOpen = false }) { Text(stringResource(R.string.files_screen_cancel)) }
            }
        )
    }

    // Item actions
    selected?.let { item ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(item.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    ActionRow(Icons.Outlined.OpenInNew, stringResource(if (item.isDir) R.string.files_screen_open_folder else R.string.files_screen_open_in_ide)) {
                        selected = null
                        if (item.isDir) navigate(item.path) else openFile(item)
                    }
                    if (!item.isDir) {
                        ActionRow(Icons.Outlined.OpenInNew, stringResource(R.string.files_open_with)) {
                            selected = null
                            val launched = FileShare.openWith(
                                context, item.path, item.name, item.ext,
                                context.getString(R.string.files_open_with)
                            )
                            if (!launched) scope.launch {
                                snackbar.showSnackbar(context.getString(R.string.files_share_unavailable))
                            }
                        }
                        ActionRow(Icons.Outlined.Share, stringResource(R.string.files_share)) {
                            selected = null
                            val launched = FileShare.share(
                                context, item.path, item.name, item.ext,
                                context.getString(R.string.files_share)
                            )
                            if (!launched) scope.launch {
                                snackbar.showSnackbar(context.getString(R.string.files_share_unavailable))
                            }
                        }
                        ActionRow(Icons.Outlined.Visibility, stringResource(R.string.files_preview)) {
                            preview = item
                            selected = null
                        }
                        if (!item.isDir && item.ext.trimStart('.').lowercase() in IMAGE_EXTENSIONS) {
                            ActionRow(Icons.Outlined.Image, stringResource(R.string.files_preview_image)) {
                                val hostFile = FileShare.hostFile(context, item.path)
                                if (hostFile != null && hostFile.isFile && hostFile.canRead()) {
                                    imagePreview = hostFile
                                } else {
                                    scope.launch { snackbar.showSnackbar(context.getString(R.string.files_preview_image_unavailable)) }
                                }
                                selected = null
                            }
                        }
                    }
                    if (item.name.endsWith(".zip", ignoreCase = true)) {
                        ActionRow(Icons.Outlined.Unarchive, stringResource(R.string.files_extract)) {
                            selected = null
                            scope.launch {
                                busy = true
                                try {
                                    val extracted = IdeApiClient.extractArchive(item.path)
                                    if (extracted == null) {
                                        snackbar.showSnackbar(context.getString(R.string.files_extract_failed))
                                    } else {
                                        load(currentPath)
                                        snackbar.showSnackbar(context.getString(R.string.files_extract_done, extracted))
                                    }
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    } else {
                        // Any entry that is not already a zip can be compressed, folders included.
                        ActionRow(Icons.Outlined.FolderZip, stringResource(R.string.files_compress)) {
                            selected = null
                            scope.launch {
                                busy = true
                                try {
                                    val created = IdeApiClient.compressPath(item.path)
                                    if (created == null) {
                                        snackbar.showSnackbar(context.getString(R.string.files_compress_failed))
                                    } else {
                                        load(currentPath)
                                        snackbar.showSnackbar(context.getString(R.string.files_compress_done, created))
                                    }
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                    ActionRow(Icons.Outlined.ContentCopy, stringResource(R.string.files_screen_copy_path)) {
                        clipboard.setText(AnnotatedString(item.path))
                        selected = null
                    }
                    ActionRow(Icons.Outlined.CheckBox, stringResource(R.string.files_select_multiple)) {
                        if (item.path !in selectedPaths) selectedPaths.add(item.path)
                        selected = null
                    }
                    ActionRow(Icons.Outlined.Info, stringResource(R.string.files_details_title)) {
                        details = item
                        selected = null
                    }
                    ActionRow(Icons.Outlined.DriveFileRenameOutline, stringResource(R.string.files_screen_rename)) {
                        renameText = item.name
                        renaming = item
                        selected = null
                    }
                    ActionRow(Icons.Outlined.DeleteOutline, stringResource(R.string.files_screen_delete), isDestructive = true) {
                        deleting = item
                        selected = null
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selected = null }) { Text(stringResource(R.string.files_screen_cancel)) }
            }
        )
    }

    // Details
    details?.let { item ->
        val exactBytes = String.format(Locale.getDefault(), "%,d", item.size)
        AlertDialog(
            onDismissRequest = { details = null },
            title = { Text(item.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    DetailLine(stringResource(R.string.files_details_path), item.path)
                    DetailLine(
                        stringResource(R.string.files_details_kind),
                        if (item.isDir) stringResource(R.string.files_details_folder)
                        else if (item.ext.isBlank()) stringResource(R.string.files_details_file)
                        else item.ext.trimStart('.').uppercase(Locale.getDefault())
                    )
                    if (!item.isDir) {
                        DetailLine(
                            stringResource(R.string.files_details_size),
                            stringResource(R.string.files_details_size_value, formatSize(item.size), exactBytes)
                        )
                    }
                    if (item.modTime > 0) {
                        DetailLine(stringResource(R.string.files_details_modified), formatDate(item.modTime))
                    }
                    if (item.mode.isNotBlank()) {
                        DetailLine(
                            stringResource(R.string.files_details_permissions),
                            if (item.modeOctal.isNotBlank()) "${item.mode} (${item.modeOctal})" else item.mode
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { clipboard.setText(AnnotatedString(item.path)) }) {
                    Text(stringResource(R.string.files_details_copy_path))
                }
            },
            dismissButton = {
                TextButton(onClick = { details = null }) { Text(stringResource(R.string.files_screen_cancel)) }
            }
        )
    }

    // Rename
    renaming?.let { item ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.files_screen_rename), fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = isValidEntryName(renameText.trim()) && renameText.trim() != item.name,
                    onClick = {
                        val newName = renameText.trim()
                        renaming = null
                        val parent = item.path.substringBeforeLast('/', "")
                        val target = if (parent.isEmpty()) newName else "$parent/$newName"
                        if (!isValidEntryName(newName) || !FsRoots.isAllowed(context, target)) {
                            // A name with a separator or ".." would leave the folder; refuse it here.
                            scope.launch { snackbar.showSnackbar(context.getString(R.string.files_screen_invalid_name)) }
                        } else {
                            scope.launch {
                                val ok = IdeApiClient.renameFileOrDir(item.path, target)
                                if (!ok) snackbar.showSnackbar(context.getString(R.string.files_screen_rename_failed))
                                load(currentPath)
                            }
                        }
                    }
                ) { Text(stringResource(R.string.files_screen_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.files_screen_cancel)) }
            }
        )
    }

    // Delete
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.files_screen_delete_title), fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.files_screen_delete_body, item.name), fontSize = 13.sp) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        if (!FsRoots.isAllowed(context, item.path)) {
                            scope.launch { snackbar.showSnackbar(context.getString(R.string.files_screen_delete_failed)) }
                        } else {
                            scope.launch {
                                val ok = IdeApiClient.deleteFileOrDir(item.path)
                                if (!ok) snackbar.showSnackbar(context.getString(R.string.files_screen_delete_failed))
                                load(currentPath)
                            }
                        }
                    }
                ) { Text(stringResource(R.string.files_screen_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.files_screen_cancel)) }
            }
        )
    }

    // New folder
    if (creatingFolder) {
        AlertDialog(
            onDismissRequest = { creatingFolder = false },
            title = { Text(stringResource(R.string.files_screen_new_folder), fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = isValidEntryName(folderName.trim()),
                    onClick = {
                        val name = folderName.trim()
                        creatingFolder = false
                        val base = if (currentPath == "~" || currentPath.isBlank()) "~" else currentPath.trimEnd('/')
                        val target = if (base == "~") "~/$name" else "$base/$name"
                        if (!isValidEntryName(name) || !FsRoots.isAllowed(context, target)) {
                            scope.launch { snackbar.showSnackbar(context.getString(R.string.files_screen_invalid_name)) }
                        } else {
                            scope.launch {
                                val ok = IdeApiClient.createDirectory(target)
                                if (!ok) snackbar.showSnackbar(context.getString(R.string.files_screen_create_failed))
                                load(currentPath)
                            }
                        }
                    }
                ) { Text(stringResource(R.string.files_screen_create)) }
            },
            dismissButton = {
                TextButton(onClick = { creatingFolder = false }) { Text(stringResource(R.string.files_screen_cancel)) }
            }
        )
    }

    // New file
    if (creatingFile) {
        AlertDialog(
            onDismissRequest = { creatingFile = false },
            title = { Text(stringResource(R.string.files_new_file), fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = isValidEntryName(newFileName.trim()),
                    onClick = {
                        val name = newFileName.trim()
                        creatingFile = false
                        val base = if (currentPath == "~" || currentPath.isBlank()) "~" else currentPath.trimEnd('/')
                        val target = if (base == "~") "~/$name" else "$base/$name"
                        if (!isValidEntryName(name) || !FsRoots.isAllowed(context, target)) {
                            scope.launch { snackbar.showSnackbar(context.getString(R.string.files_screen_invalid_name)) }
                        } else {
                            scope.launch {
                                val ok = IdeApiClient.createFileOrDir(target, isDir = false)
                                if (!ok) snackbar.showSnackbar(context.getString(R.string.files_new_file_failed))
                                load(currentPath)
                            }
                        }
                    }
                ) { Text(stringResource(R.string.files_screen_create)) }
            },
            dismissButton = {
                TextButton(onClick = { creatingFile = false }) { Text(stringResource(R.string.files_screen_cancel)) }
            }
        )
    }

    // Read-only preview, layered over Files so the folder does not change underneath.
    preview?.let { item ->
        FilePreviewSheet(
            path = item.path,
            name = item.name,
            onOpenInIde = onOpenInIde,
            onDismiss = { preview = null }
        )
    }
    imagePreview?.let { file ->
        FullScreenImageDialog(
            imageUrl = file.absolutePath,
            title = file.name,
            onDismiss = { imagePreview = null }
        )
    }
    // Manage here: FileManagerDialog already has cut/copy/paste, rename, delete and details.
    if (manageHere) {
        com.example.gemini.ui.components.FileManagerDialog(
            initialPath = currentPath,
            onDismiss = { manageHere = false; scope.launch { load(currentPath) } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    item: FsItemNode,
    checked: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    showParentPath: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (checked != null) Checkbox(checked = checked, onCheckedChange = null)
            else Icon(
                imageVector = if (item.isDir) Icons.Outlined.Folder else fileIcon(item.ext),
                contentDescription = null,
                tint = if (item.isDir) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    fontSize = 13.sp,
                    fontWeight = if (item.isDir) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val secondLine = if (showParentPath) {
                    item.path.substringBeforeLast('/', ".")
                } else {
                    buildString {
                        if (!item.isDir) {
                            append(formatSize(item.size))
                            if (item.modTime > 0) append(" · ")
                        }
                        if (item.modTime > 0) append(formatDate(item.modTime))
                    }
                }
                if (secondLine.isNotEmpty()) {
                    Text(
                        text = secondLine,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
        Text(
            text = value,
            fontSize = 12.5.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, isDestructive: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** A single path segment: no separators, no "." or "..", not blank. */
private fun isValidEntryName(name: String): Boolean =
    name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name

private data class Breadcrumb(val label: String, val target: String)

private const val MAX_BREADCRUMBS = 5

/**
 * Breadcrumb entries for [path]: the label of the root that contains it first, then one
 * entry per remaining segment, each carrying the concrete prefix it navigates to.
 */
private fun breadcrumbEntries(context: Context, roots: List<FsRoot>, path: String): List<Breadcrumb> {
    val normalized = FsRoots.normalize(path).trimEnd('/')
    if (normalized.isEmpty()) return emptyList()
    val root = FsRoots.rootFor(context, roots, normalized) ?: return emptyList()
    if (normalized == "~") return listOf(Breadcrumb(root.label, root.path))
    val base = (if (root.path == "~") FsRoots.homePath(context) else root.path).trimEnd('/')
    if (base.isEmpty() || (normalized != base && !normalized.startsWith("$base/"))) return emptyList()
    val rest = normalized.removePrefix(base).trim('/')
    val entries = mutableListOf(Breadcrumb(root.label, root.path))
    var prefix = base
    if (rest.isNotEmpty()) {
        rest.split('/').filter { it.isNotEmpty() }.forEach { segment ->
            prefix = "$prefix/$segment"
            entries += Breadcrumb(segment, prefix)
        }
    }
    return entries
}

private fun fileIcon(ext: String): ImageVector = when (ext.trimStart('.').lowercase()) {
    in IMAGE_EXTENSIONS -> Icons.Outlined.Image
    else -> Icons.AutoMirrored.Filled.InsertDriveFile
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.1f GB", mb / 1024.0)
}

private const val SORT_NAME = "NAME"
private const val SORT_SIZE = "SIZE"
private const val SORT_TYPE = "TYPE"
private const val SORT_MODIFIED = "MODIFIED"
private val dateFormat = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())

private fun formatDate(epochMillis: Long): String = dateFormat.format(Date(epochMillis))

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg")
