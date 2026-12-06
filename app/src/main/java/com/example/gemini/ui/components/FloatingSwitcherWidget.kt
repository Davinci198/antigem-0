package com.example.gemini.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.gemini.AppViewMode
import com.example.gemini.R
import com.example.gemini.theme.ClaudeTerracotta
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Icons the collapsed pill can show, by saved id. The first one is the default. */
val FloatingSwitcherHandleIcons: List<Pair<String, ImageVector>> = listOf(
    "grid" to Icons.Outlined.GridView,
    "apps" to Icons.Outlined.Apps,
    "dashboard" to Icons.Outlined.Dashboard,
    "widgets" to Icons.Outlined.Widgets,
    "hub" to Icons.Outlined.Hub,
    "drag" to Icons.Outlined.DragIndicator,
    "spark" to Icons.Outlined.AutoAwesome,
    // An arrow toward where the bar opens; it turns with the corner and the orientation.
    FLOATING_SWITCHER_ARROW_ICON to Icons.Outlined.ChevronLeft
)

/** Handle icon id of the direction arrow, which turns with the pill's corner and the bar's orientation. */
const val FLOATING_SWITCHER_ARROW_ICON = "arrow"

fun floatingSwitcherHandleIcon(id: String): ImageVector =
    FloatingSwitcherHandleIcons.firstOrNull { it.first == id }?.second ?: FloatingSwitcherHandleIcons.first().second

@Composable
fun FloatingSwitcherWidget(
    currentViewMode: AppViewMode,
    orientation: String, // "VERTICAL" or "HORIZONTAL"
    items: List<String>, // e.g. ["chat", "ide", "terminal", "browser"]
    autoCollapseTimeoutSec: Int, // 0 = never, >0 = seconds
    savedPosXRatio: Float, // 0.0 .. 1.0 (default ~0.95f)
    savedPosYRatio: Float, // 0.0 .. 1.0 (default ~0.50f)
    handleIcon: String = "grid", // collapsed pill icon id, see FloatingSwitcherHandleIcons
    scale: Float = 1f, // size of the pill and its panel together, 1 = normal
    keepAboveInput: Boolean = true,
    positionLocked: Boolean = false,
    onPositionLockedChange: ((Boolean) -> Unit)? = null,
    tapOpensOverview: Boolean = false,
    onOpenOverview: () -> Unit = {},
    onNavigateBack: () -> Unit = {},
    bottomAreaTopPx: () -> Float? = { null },
    onOrientationChange: (String) -> Unit = {}, // long-press on the collapsed pill flips VERTICAL/HORIZONTAL
    onNavigateToChat: () -> Unit,
    onNavigateToIde: () -> Unit,
    onNavigateToBrowser: () -> Unit,
    onNavigateToTerminal: () -> Unit,
    onNavigateToNotes: () -> Unit = {},
    onNavigateToFiles: () -> Unit = {},
    onNavigateToRun: () -> Unit = {},
    onNavigateToPrivateSpace: () -> Unit = {},
    onNavigateToTeams: () -> Unit = {},
    onPositionSaved: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    // The vault is always reachable. Its item is new, so a switcher list saved by an older
    // install does not contain it — and a screen with no door is the same as no screen.
    val shownItems = if (items.any { it.equals("private", ignoreCase = true) }) items else items + "private"

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

    var widgetSize by remember { mutableStateOf(IntSize.Zero) }
    var isExpanded by remember { mutableStateOf(false) }
    var lastInteractionTimestamp by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isDragging by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current

    // Double-tap "go back": a quick second tap on the collapsed pill (or in overview mode) collapses
    // and calls onNavigateBack. Reuses upstream's timing idea (~300 ms).
    var tapExpandPending by remember { mutableStateOf(false) }
    var tapUpTimeMillis by remember { mutableLongStateOf(0L) }
    val doubleTapTimeoutMillis = 300L

    // Auto-collapse timer
    if (autoCollapseTimeoutSec > 0 && isExpanded && !isDragging) {
        LaunchedEffect(isExpanded, lastInteractionTimestamp, autoCollapseTimeoutSec) {
            delay(autoCollapseTimeoutSec * 1000L)
            isExpanded = false
        }
    }

    // Stable in-memory pixel offset position & anchors
    var isPositionInitialized by remember { mutableStateOf(false) }
    var anchorRightX by remember { mutableFloatStateOf(0f) }
    var anchorLeftX by remember { mutableFloatStateOf(0f) }
    var anchorBottomY by remember { mutableFloatStateOf(0f) }
    var anchorTopY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(screenWidthPx, screenHeightPx) {
        if (screenWidthPx > 0 && screenHeightPx > 0 && (!isPositionInitialized || !isDragging)) {
            val posX = (savedPosXRatio * screenWidthPx).coerceIn(0f, (screenWidthPx - 50f).coerceAtLeast(0f))
            val posY = (savedPosYRatio * screenHeightPx).coerceIn(0f, (screenHeightPx - 80f).coerceAtLeast(0f))
            anchorLeftX = posX
            anchorRightX = posX + (if (widgetSize.width > 0) widgetSize.width else 40)
            anchorTopY = posY
            anchorBottomY = posY + (if (widgetSize.height > 0) widgetSize.height else 40)
            isPositionInitialized = true
        }
    }

    var shownOrientation by remember(orientation) { mutableStateOf(orientation) }
    val isVertical = shownOrientation.equals("VERTICAL", ignoreCase = true)
    val toggleOrientation: () -> Unit = {
        lastInteractionTimestamp = System.currentTimeMillis()
        val next = if (isVertical) "HORIZONTAL" else "VERTICAL"
        shownOrientation = next
        onOrientationChange(next)
    }
    val isNearRightEdge = anchorRightX > (screenWidthPx / 2)
    val isNearBottom = anchorBottomY > (screenHeightPx / 2)

    // Directional arrows:
    // Vertical layout extends vertically -> UP / DOWN arrows (^ / v)
    // Horizontal layout extends horizontally -> LEFT / RIGHT arrows (< / >)
    val expandArrowIcon: ImageVector = if (isVertical) {
        if (isNearBottom) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore
    } else {
        if (isNearRightEdge) Icons.Outlined.ChevronLeft else Icons.Outlined.ChevronRight
    }

    val collapseArrowIcon: ImageVector = if (isVertical) {
        if (isNearBottom) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess
    } else {
        if (isNearRightEdge) Icons.Outlined.ChevronRight else Icons.Outlined.ChevronLeft
    }

    val imeBottomPx = WindowInsets.ime.getBottom(density).toFloat()
    val navBarsBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val bottomAreaTop = bottomAreaTopPx()
    val bottomAreaInsetPx = if (bottomAreaTop != null) (screenHeightPx - bottomAreaTop + with(density) { 8.dp.toPx() }).coerceAtLeast(0f) else 0f
    val effectiveBottomInset = if (keepAboveInput) maxOf(imeBottomPx, navBarsBottomPx, bottomAreaInsetPx) else maxOf(navBarsBottomPx, bottomAreaInsetPx)

    // Scale resizes the pill and its panel together without touching the saved position: the screen
    // size and the insets above are read with the real density, only the widget itself is drawn denser.
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale.coerceIn(0.6f, 1.6f), density.fontScale)
    ) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(999f)
    ) {
        Box(
            modifier = Modifier
                .offset {
                    val maxX = (screenWidthPx - widgetSize.width).coerceAtLeast(0f)
                    val maxY = (screenHeightPx - widgetSize.height - effectiveBottomInset).coerceAtLeast(0f)
                    val targetX = if (isNearRightEdge) (anchorRightX - widgetSize.width) else anchorLeftX
                    val targetY = if (isNearBottom) (anchorBottomY - widgetSize.height) else anchorTopY
                    val clampedX = targetX.coerceIn(0f, maxX)
                    val clampedY = targetY.coerceIn(0f, maxY)
                    IntOffset(clampedX.roundToInt(), clampedY.roundToInt())
                }
                .onSizeChanged { newSize ->
                    if (newSize.width > 0 && newSize.height > 0) {
                        if (!isDragging) {
                            if (isNearRightEdge) {
                                anchorLeftX = anchorRightX - newSize.width
                            } else {
                                anchorRightX = anchorLeftX + newSize.width
                            }
                            if (isNearBottom) {
                                anchorTopY = anchorBottomY - newSize.height
                            } else {
                                anchorBottomY = anchorTopY + newSize.height
                            }
                        }
                        widgetSize = newSize
                    }
                }
                .pointerInput(positionLocked, context) {
                    if (!positionLocked) detectDragGestures(
                        onDragStart = {
                            isDragging = true
                            lastInteractionTimestamp = System.currentTimeMillis()
                            val maxX = (screenWidthPx - widgetSize.width).coerceAtLeast(0f)
                            val maxY = (screenHeightPx - widgetSize.height - effectiveBottomInset).coerceAtLeast(0f)
                            val currentX = (if (isNearRightEdge) (anchorRightX - widgetSize.width) else anchorLeftX).coerceIn(0f, maxX)
                            val currentY = (if (isNearBottom) (anchorBottomY - widgetSize.height) else anchorTopY).coerceIn(0f, maxY)
                            anchorLeftX = currentX
                            anchorRightX = currentX + widgetSize.width
                            anchorTopY = currentY
                            anchorBottomY = currentY + widgetSize.height
                        },
                        onDragEnd = {
                            isDragging = false
                            val maxX = (screenWidthPx - widgetSize.width).coerceAtLeast(0f)
                            val maxY = (screenHeightPx - widgetSize.height - effectiveBottomInset).coerceAtLeast(0f)
                            val targetX = if (isNearRightEdge) (anchorRightX - widgetSize.width) else anchorLeftX
                            val targetY = if (isNearBottom) (anchorBottomY - widgetSize.height) else anchorTopY
                            val clampedX = targetX.coerceIn(0f, maxX)
                            val clampedY = targetY.coerceIn(0f, maxY)
                            anchorLeftX = clampedX
                            anchorRightX = clampedX + widgetSize.width
                            anchorTopY = clampedY
                            anchorBottomY = clampedY + widgetSize.height
                            val ratioX = if (screenWidthPx > 0) (clampedX / screenWidthPx).coerceIn(0f, 1f) else 0.95f
                            val ratioY = if (screenHeightPx > 0) (clampedY / screenHeightPx).coerceIn(0f, 1f) else 0.50f
                            onPositionSaved(ratioX, ratioY)
                        },
                        onDragCancel = {
                            isDragging = false
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            lastInteractionTimestamp = System.currentTimeMillis()
                            val maxX = (screenWidthPx - widgetSize.width).coerceAtLeast(0f)
                            val maxY = (screenHeightPx - widgetSize.height - effectiveBottomInset).coerceAtLeast(0f)
                            anchorLeftX = (anchorLeftX + dragAmount.x).coerceIn(0f, maxX)
                            anchorRightX = anchorLeftX + widgetSize.width
                            anchorTopY = (anchorTopY + dragAmount.y).coerceIn(0f, maxY)
                            anchorBottomY = anchorTopY + widgetSize.height
                        }
                    ) else detectDragGestures(
                        onDragStart = {
                            android.widget.Toast.makeText(context, "Position locked", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onDrag = { change, _ -> change.consume() }
                    )
                }
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)),
                shadowElevation = 8.dp,
            ) {
                if (!isExpanded) {
                    // Collapsed Compact Pill with Directional Arrow
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .combinedClickable(
                                onClick = {
                                    lastInteractionTimestamp = System.currentTimeMillis()
                                    val now = System.currentTimeMillis()
                                    if (tapExpandPending && now - tapUpTimeMillis <= doubleTapTimeoutMillis) {
                                        tapExpandPending = false
                                        isExpanded = false
                                        onNavigateBack()
                                    } else {
                                        tapUpTimeMillis = now
                                        tapExpandPending = true
                                        if (tapOpensOverview) onOpenOverview() else isExpanded = true
                                    }
                                },
                                onLongClick = {
                                    lastInteractionTimestamp = System.currentTimeMillis()
                                    val next = if (isVertical) "HORIZONTAL" else "VERTICAL"
                                    shownOrientation = next
                                    onOrientationChange(next)
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (handleIcon == FLOATING_SWITCHER_ARROW_ICON) expandArrowIcon else floatingSwitcherHandleIcon(handleIcon),
                            contentDescription = if (tapOpensOverview) "Open page overview" else stringResource(R.string.l4_expand_switcher),
                            tint = ClaudeTerracotta,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    // Expanded Full Switcher Pill
                    if (isVertical) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (!isNearBottom) {
                                // Collapse Arrow Button (Up / Down for vertical)
                                IconButton(
                                    onClick = {
                                        lastInteractionTimestamp = System.currentTimeMillis()
                                        tapExpandPending = false
                                        isExpanded = false
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = collapseArrowIcon,
                                        contentDescription = stringResource(R.string.l4_collapse_switcher),
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                if (onPositionLockedChange != null) {
                                    IconButton(
                                        onClick = {
                                            lastInteractionTimestamp = System.currentTimeMillis()
                                            onPositionLockedChange(!positionLocked)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (positionLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                            contentDescription = if (positionLocked) "Unlock position" else "Lock position",
                                            tint = if (positionLocked) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                HorizontalDivider(
                                    modifier = Modifier
                                        .width(22.dp)
                                        .padding(vertical = 2.dp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                )
                            }

                            // Configured Items
                            shownItems.forEach { itemId ->
                                val isSelected = when (itemId.lowercase()) {
                                    "chat" -> currentViewMode == AppViewMode.CHAT
                                    "ide" -> currentViewMode == AppViewMode.IDE
                                    "browser" -> currentViewMode == AppViewMode.BROWSER
                                    "terminal" -> currentViewMode == AppViewMode.TERMINAL
                                    "notes" -> currentViewMode == AppViewMode.NOTES
                                    "files" -> currentViewMode == AppViewMode.FILES
                                    "run" -> currentViewMode == AppViewMode.RUN
                                    "private" -> currentViewMode == AppViewMode.PRIVATE_SPACE
                                    "teams" -> currentViewMode == AppViewMode.TEAMS
                                    else -> false
                                }

                                val iconVector: ImageVector = when (itemId.lowercase()) {
                                    "chat" -> Icons.Outlined.ChatBubbleOutline
                                    "ide" -> Icons.Outlined.Code
                                    "terminal" -> Icons.Outlined.Terminal
                                    "browser" -> Icons.Outlined.Language
                                    "notes" -> Icons.Outlined.EditNote
                                    "files" -> Icons.Outlined.FolderOpen
                                    "run" -> Icons.Outlined.PlayArrow
                                    "private" -> Icons.Outlined.Shield
                                    "teams" -> Icons.Outlined.Groups
                                    else -> Icons.Outlined.ChatBubbleOutline
                                }

                                val contentDesc = when (itemId.lowercase()) {
                                    "chat" -> stringResource(R.string.comp_switcher_chat)
                                    "ide" -> stringResource(R.string.comp_switcher_ide)
                                    "terminal" -> stringResource(R.string.comp_switcher_terminal)
                                    "browser" -> stringResource(R.string.comp_switcher_browser)
                                    "notes" -> stringResource(R.string.comp_switcher_notes)
                                    "files" -> stringResource(R.string.comp_switcher_files)
                                    "run" -> stringResource(R.string.comp_switcher_run)
                                    "private" -> stringResource(R.string.comp_switcher_private)
                                    "teams" -> stringResource(R.string.comp_switcher_teams)
                                    else -> itemId
                                }

                                FloatingSwitcherItemButton(
                                    icon = iconVector,
                                    contentDescription = contentDesc,
                                    isSelected = isSelected,
                                    onLongClick = toggleOrientation,
                                    onClick = {
                                        lastInteractionTimestamp = System.currentTimeMillis()
                                        tapExpandPending = false
                                        when (itemId.lowercase()) {
                                            "chat" -> onNavigateToChat()
                                            "ide" -> onNavigateToIde()
                                            "browser" -> onNavigateToBrowser()
                                            "terminal" -> onNavigateToTerminal()
                                            "notes" -> onNavigateToNotes()
                                            "files" -> onNavigateToFiles()
                                            "run" -> onNavigateToRun()
                                            "private" -> onNavigateToPrivateSpace()
                                            "teams" -> onNavigateToTeams()
                                        }
                                    }
                                )
                            }
                            if (isNearBottom) {
                                HorizontalDivider(
                                    modifier = Modifier
                                        .width(22.dp)
                                        .padding(vertical = 2.dp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                )
                                if (onPositionLockedChange != null) {
                                    IconButton(
                                        onClick = {
                                            lastInteractionTimestamp = System.currentTimeMillis()
                                            onPositionLockedChange(!positionLocked)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (positionLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                            contentDescription = if (positionLocked) "Unlock position" else "Lock position",
                                            tint = if (positionLocked) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        lastInteractionTimestamp = System.currentTimeMillis()
                                        tapExpandPending = false
                                        isExpanded = false
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = collapseArrowIcon,
                                        contentDescription = stringResource(R.string.l4_collapse_switcher),
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        // Horizontal Layout: Icons on left, collapse arrow on right
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (!isNearRightEdge) {
                                // Collapse Arrow Button on the Left Side
                                IconButton(
                                    onClick = {
                                        lastInteractionTimestamp = System.currentTimeMillis()
                                        tapExpandPending = false
                                        isExpanded = false
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = collapseArrowIcon,
                                        contentDescription = stringResource(R.string.l4_collapse_switcher),
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (onPositionLockedChange != null) {
                                    IconButton(
                                        onClick = {
                                            lastInteractionTimestamp = System.currentTimeMillis()
                                            onPositionLockedChange(!positionLocked)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (positionLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                            contentDescription = if (positionLocked) "Unlock position" else "Lock position",
                                            tint = if (positionLocked) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                VerticalDivider(
                                    modifier = Modifier
                                        .height(22.dp)
                                        .padding(horizontal = 2.dp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                )
                            }

                            // Configured Items
                            shownItems.forEach { itemId ->
                                val isSelected = when (itemId.lowercase()) {
                                    "chat" -> currentViewMode == AppViewMode.CHAT
                                    "ide" -> currentViewMode == AppViewMode.IDE
                                    "browser" -> currentViewMode == AppViewMode.BROWSER
                                    "terminal" -> currentViewMode == AppViewMode.TERMINAL
                                    "notes" -> currentViewMode == AppViewMode.NOTES
                                    "files" -> currentViewMode == AppViewMode.FILES
                                    "run" -> currentViewMode == AppViewMode.RUN
                                    "private" -> currentViewMode == AppViewMode.PRIVATE_SPACE
                                    "teams" -> currentViewMode == AppViewMode.TEAMS
                                    else -> false
                                }

                                val iconVector: ImageVector = when (itemId.lowercase()) {
                                    "chat" -> Icons.Outlined.ChatBubbleOutline
                                    "ide" -> Icons.Outlined.Code
                                    "terminal" -> Icons.Outlined.Terminal
                                    "browser" -> Icons.Outlined.Language
                                    "notes" -> Icons.Outlined.EditNote
                                    "files" -> Icons.Outlined.FolderOpen
                                    "run" -> Icons.Outlined.PlayArrow
                                    "private" -> Icons.Outlined.Shield
                                    "teams" -> Icons.Outlined.Groups
                                    else -> Icons.Outlined.ChatBubbleOutline
                                }

                                val contentDesc = when (itemId.lowercase()) {
                                    "chat" -> stringResource(R.string.comp_switcher_chat)
                                    "ide" -> stringResource(R.string.comp_switcher_ide)
                                    "terminal" -> stringResource(R.string.comp_switcher_terminal)
                                    "browser" -> stringResource(R.string.comp_switcher_browser)
                                    "notes" -> stringResource(R.string.comp_switcher_notes)
                                    "files" -> stringResource(R.string.comp_switcher_files)
                                    "run" -> stringResource(R.string.comp_switcher_run)
                                    "private" -> stringResource(R.string.comp_switcher_private)
                                    "teams" -> stringResource(R.string.comp_switcher_teams)
                                    else -> itemId
                                }

                                FloatingSwitcherItemButton(
                                    icon = iconVector,
                                    contentDescription = contentDesc,
                                    isSelected = isSelected,
                                    onLongClick = toggleOrientation,
                                    onClick = {
                                        lastInteractionTimestamp = System.currentTimeMillis()
                                        tapExpandPending = false
                                        when (itemId.lowercase()) {
                                            "chat" -> onNavigateToChat()
                                            "ide" -> onNavigateToIde()
                                            "browser" -> onNavigateToBrowser()
                                            "terminal" -> onNavigateToTerminal()
                                            "notes" -> onNavigateToNotes()
                                            "files" -> onNavigateToFiles()
                                            "run" -> onNavigateToRun()
                                            "private" -> onNavigateToPrivateSpace()
                                            "teams" -> onNavigateToTeams()
                                        }
                                    }
                                )
                            }

                            if (isNearRightEdge) {
                                VerticalDivider(
                                    modifier = Modifier
                                        .height(22.dp)
                                        .padding(horizontal = 2.dp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                )
                                if (onPositionLockedChange != null) {
                                    IconButton(
                                        onClick = {
                                            lastInteractionTimestamp = System.currentTimeMillis()
                                            onPositionLockedChange(!positionLocked)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (positionLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                            contentDescription = if (positionLocked) "Unlock position" else "Lock position",
                                            tint = if (positionLocked) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                // Collapse Arrow Button on the Right Side
                                IconButton(
                                    onClick = {
                                        lastInteractionTimestamp = System.currentTimeMillis()
                                        tapExpandPending = false
                                        isExpanded = false
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = collapseArrowIcon,
                                        contentDescription = stringResource(R.string.l4_collapse_switcher),
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun FloatingSwitcherItemButton(
    icon: ImageVector,
    contentDescription: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    Surface(
        shape = CircleShape,
        color = if (isSelected) ClaudeTerracotta.copy(alpha = 0.20f) else Color.Transparent,
        border = if (isSelected) BorderStroke(1.dp, ClaudeTerracotta.copy(alpha = 0.5f)) else null,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .semantics { selected = isSelected }
            .combinedClickable(
                onLongClick = onLongClick,
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isSelected) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
