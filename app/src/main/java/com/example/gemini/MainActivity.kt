package com.example.gemini

import android.content.Intent
import android.os.Bundle
import com.example.gemini.data.attention.AttentionHub
import com.example.gemini.data.homescreen.HomeLinks
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.example.gemini.theme.GeminiTheme
import com.example.gemini.ui.chat.ChatScreen
import com.example.gemini.ui.browser.BrowserScreen
import com.example.gemini.ui.chat.ChatViewModel
import com.example.gemini.ui.chat.ChatViewModelHolder
import com.example.gemini.data.attention.AgentNotifier
import com.example.gemini.data.attention.TeamReplyHook
import com.example.gemini.ui.attention.AttentionBanner
import com.example.gemini.ui.ide.IdeScreen
import com.example.gemini.ui.components.LocalCoveredForTalkBack
import com.example.gemini.ui.components.hiddenWhileOffscreen
import com.example.gemini.ui.components.pageSnapshotSource
import com.example.gemini.ui.components.rememberTalkBackOn

enum class AppViewMode {
    CHAT,
    IDE,
    TERMINAL,
    BROWSER,
    NOTES,
    FILES,
    RUN,
    DSH_WEB,
    PRIVATE_SPACE,
    TEAMS
}

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.example.gemini.data.preferences.LocaleManager.wrap(newBase))
        com.example.gemini.theme.AppFontScale.applyTo(this, newBase)
    }


    companion object {
        private var instanceRef: java.lang.ref.WeakReference<MainActivity>? = null

        /** Process-wide: the all-files dialog is asked once, never again after returning. */
        @Volatile
        private var allFilesAccessAsked = false

        val currentInstance: MainActivity?
            get() = instanceRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }

        fun showToast(message: String) {
            com.example.gemini.ui.components.AppToastHelper.showToast(message)
        }
    }

    /**
     * The manifest declares MANAGE_EXTERNAL_STORAGE, but Android 11+ never shows that dialog on its
     * own: the app has to open the settings screen explicitly. Without it the container cannot read
     * the shared storage (`/sdcard`) even though the permission is declared.
     *
     * Asked once per process: coming back from Settings without granting must not re-open it in a
     * loop (the user can still grant it later from Settings > Apps > Special access).
     */
    private fun maybeRequestAllFilesAccess() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return
        if (allFilesAccessAsked) return
        if (com.example.gemini.data.local.LocalEnvironmentManager.isTermuxPackage(this)) return
        if (android.os.Environment.isExternalStorageManager()) return
        allFilesAccessAsked = true
        val appSettings = Intent(
            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            android.net.Uri.parse("package:$packageName")
        )
        val fallback = Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        try {
            startActivity(appSettings)
        } catch (e: Exception) {
            try {
                startActivity(fallback)
            } catch (ignored: Exception) {
                android.util.Log.w("MainActivity", "All-files access settings unavailable: ${e.message}")
            }
        }
    }

    private val chatViewModel: ChatViewModel by lazy { ChatViewModelHolder.get(application) }

    /** A two-finger tap anywhere opens/closes the page overview (only while the overview is in use). */
    private val twoFingerTaps = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    @Volatile private var twoFingerTapEnabled = false
    private val twoFingerTapDetector by lazy {
        com.example.gemini.ui.components.TwoFingerTapDetector(
            android.view.ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        )
    }
    private var twoFingerTapSwallowing = false

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) twoFingerTapSwallowing = false
        val tap = twoFingerTapDetector.onTouch(ev)
        if (twoFingerTapSwallowing) {
            if (tap) twoFingerTaps.tryEmit(Unit)
            val action = ev.actionMasked
            if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                twoFingerTapSwallowing = false
            }
            return true
        }
        // The first lift of a two-finger tap: the page gets a cancel, so it can't take it as its own tap.
        if (ev.actionMasked == android.view.MotionEvent.ACTION_POINTER_UP && twoFingerTapDetector.isTapCandidate(ev) &&
            twoFingerTapEnabled && chatViewModel.authPreferences.getPageOverviewTwoFingerTapSync() &&
            (getSystemService(ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)
                ?.isTouchExplorationEnabled != true
        ) {
            val cancel = android.view.MotionEvent.obtain(ev).apply { action = android.view.MotionEvent.ACTION_CANCEL }
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            twoFingerTapSwallowing = true
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // One schedule per install; the worker reads the orchestrator board and announces reviews.
        com.example.gemini.data.orch.OrchReviewWorker.schedule(this)
        enableEdgeToEdge()
        instanceRef = java.lang.ref.WeakReference(this)
        // Settings → Agents → Global context: read the saved entries before the first chat is opened.
        com.example.gemini.data.context.GlobalContext.init(this)
        // Chat & agent notifications: start the ported notifier (it reads its chat_alerts prefs here) and
        // wire the shade-reply engine into the normal chat send path. The notifier's collectors live on the
        // application-scope AttentionHub, so there is nothing to stop on exit: they die with the process.
        AgentNotifier.start(application, chatViewModel)
        // The in-app banner's Open action: switch to the chat and select it (same as a HomeLinks chat tap).
        AttentionHub.openHandler = { chatId, _ ->
            chatViewModel.requestViewMode("CHAT")
            chatViewModel.selectConversation(chatId)
        }
        com.example.gemini.data.diagnostics.MainThreadWatchdog.start()
        com.example.gemini.data.remote.inspector.NetworkInspectorManager.isEnabled =
            chatViewModel.authPreferences.getNetworkInspectorEnabledSync()
        com.example.gemini.data.remote.inspector.NetworkInspectorManager.isFloatingBubbleEnabled =
            chatViewModel.authPreferences.getFloatingNetworkInspectorEnabledSync()

        try {
            android.webkit.WebView.enableSlowWholeDocumentDraw()
        } catch (_: Exception) {
        }

        if (com.example.gemini.ui.components.PermissionUtils.hasNotificationPermission(this)) {
            com.example.gemini.data.service.TermuxService.start(this)
            com.example.gemini.data.local.LocalServerManager.autoStartOnAppLaunch(this)
        }
        com.example.gemini.data.daemon.TermuxDaemonManager.init(this)
        com.example.gemini.ui.browser.BrowserSessionManager.instance.init(this)
        com.example.gemini.data.local.LocalTerminalBridge.instance.init(this)
        com.example.gemini.data.notes.NotesRepository.init(this)
        com.example.gemini.data.remote.AndroidLocalBridgeServer.instance.start(this)
        // Home-screen widgets: persist a small chat snapshot and refresh widgets on change.
        com.example.gemini.data.homescreen.ChatWidgetSnapshot.start(this, chatViewModel)

        // the pet over other apps (Settings → Pets → Outside AntiGem)
        com.example.gemini.ui.components.pet.PetFloating.attach(this, chatViewModel)
        handleIncomingFileIntent(intent)
        // Home links arrive as explicit ACTION_OPEN intents; on a cold start only (rotation must not replay).
        if (savedInstanceState == null) routeHomeLink(intent)
        maybeRequestAllFilesAccess()
        // Automation hook: `adb shell am start -n ro.antigem/com.example.gemini.MainActivity
        // --es cmd "<command>"` runs one command inside the Ubuntu container and appends its output
        // to files/exec.log, which adb can read without root. Nothing else lets a script look
        // inside the container.
        intent.getStringExtra("cmd")?.takeIf { it.isNotBlank() }?.let { runGuestDebugCommand(it) }

        setContent {
            val initialThemeMode = remember { chatViewModel.authPreferences.getThemeModeSync() }
            val themeMode by chatViewModel.themeMode.collectAsState(initial = initialThemeMode)
            val isSystemDark = com.example.gemini.theme.isSystemInDarkThemeRobust()
            val useDarkTheme = when (themeMode) {
                "DARK" -> true
                "LIGHT" -> false
                else -> isSystemDark
            }

            val requestedMode by chatViewModel.requestedViewMode.collectAsState()
            val initialViewMode = remember {
                when (chatViewModel.requestedViewMode.value) {
                    "IDE" -> AppViewMode.IDE
                    "TERMINAL" -> AppViewMode.TERMINAL
                    "BROWSER" -> AppViewMode.BROWSER
                    "NOTES" -> AppViewMode.NOTES
                    "FILES" -> AppViewMode.FILES
                    "RUN" -> AppViewMode.RUN
                    "TEAMS" -> AppViewMode.TEAMS
                    else -> AppViewMode.CHAT
                }
            }
            var showPageOverview by remember { mutableStateOf(false) }
            // Every page change goes through here: the page being left is pictured for its overview card.
            var currentViewMode by remember {
                com.example.gemini.ui.components.PageChangeState(initialViewMode) { left ->
                    if (!showPageOverview && chatViewModel.authPreferences.isPageOverviewInUseSync()) {
                        com.example.gemini.ui.components.PageSnapshots.capture(this@MainActivity, left)
                    }
                }
            }
            // The harness page is hidden, not closed: the chip brings it back as it was.
            var dshWebMinimized by remember { mutableStateOf(false) }
            var previousViewMode by remember { mutableStateOf(AppViewMode.CHAT) }

            LaunchedEffect(requestedMode) {
                requestedMode?.let { mode ->
                    when (mode) {
                        "IDE" -> {
                            previousViewMode = currentViewMode
                            currentViewMode = AppViewMode.IDE
                        }

                        "CHAT" -> {
                            previousViewMode = currentViewMode
                            currentViewMode = AppViewMode.CHAT
                        }

                        "TERMINAL" -> {
                            previousViewMode = currentViewMode
                            currentViewMode = AppViewMode.TERMINAL
                        }

                        "BROWSER" -> {
                            previousViewMode = currentViewMode
                            currentViewMode = AppViewMode.BROWSER
                        }

                        "NOTES" -> {
                            previousViewMode = currentViewMode
                            currentViewMode = AppViewMode.NOTES
                        }

                        "FILES" -> {
                            previousViewMode = currentViewMode
                            currentViewMode = AppViewMode.FILES
                        }

                        "RUN" -> {
                            previousViewMode = currentViewMode
                            currentViewMode = AppViewMode.RUN
                        }
                    }
                    chatViewModel.consumeRequestedViewMode()
                }
            }

            // Double-tap "back": the page shown just before the current one, however we got here.
            var switcherBackTarget by remember { mutableStateOf<AppViewMode?>(null) }
            var switcherLastSeenMode by remember { mutableStateOf(currentViewMode) }
            LaunchedEffect(currentViewMode) {
                if (currentViewMode != switcherLastSeenMode) {
                    switcherBackTarget = switcherLastSeenMode
                    switcherLastSeenMode = currentViewMode
                }
            }
            val switcherNavigateBack: () -> Unit = {
                val target = switcherBackTarget
                if (target != null && target != currentViewMode) {
                    previousViewMode = currentViewMode
                    currentViewMode = target
                }
                showPageOverview = false
            }

            // Page-overview lifecycle effects are placed below, after the mode prefs are read.
            val isFloatingSwitcherEnabled by chatViewModel.isFloatingSwitcherEnabled.collectAsState()
            val floatingSwitcherOrientation by chatViewModel.floatingSwitcherOrientation.collectAsState()
            val floatingSwitcherItems by chatViewModel.floatingSwitcherItems.collectAsState()
            val floatingSwitcherAutoCollapseSec by chatViewModel.floatingSwitcherAutoCollapseSec.collectAsState()
            val floatingSwitcherPosX by chatViewModel.floatingSwitcherPosX.collectAsState()
            val floatingSwitcherPosY by chatViewModel.floatingSwitcherPosY.collectAsState()
            val floatingSwitcherHandleIcon by chatViewModel.floatingSwitcherHandleIcon.collectAsState()
            val switcherPrefs = chatViewModel.authPreferences
            // Page overview: "SWITCHER" (pill tap), "OWN_PILL" (a second pill) or "OFF".
            val pageOverviewMode by switcherPrefs.pageOverviewMode
                .collectAsState(initial = switcherPrefs.getPageOverviewModeSync())
            val pageOverviewKeepScroll by switcherPrefs.pageOverviewKeepScroll
                .collectAsState(initial = switcherPrefs.getPageOverviewKeepScrollSync())
            val pageOverviewLayout by switcherPrefs.pageOverviewLayout
                .collectAsState(initial = switcherPrefs.getPageOverviewLayoutSync())
            val switcherKeepAboveInput by switcherPrefs.floatingSwitcherKeepAboveInput
                .collectAsState(initial = switcherPrefs.getFloatingSwitcherKeepAboveInputSync())
            val switcherLocked by switcherPrefs.floatingSwitcherLocked
                .collectAsState(initial = switcherPrefs.getFloatingSwitcherLockedSync())
            val floatingSwitcherScale by switcherPrefs.floatingSwitcherScale
                .collectAsState(initial = switcherPrefs.getFloatingSwitcherScaleSync())
            val overviewPillScale by switcherPrefs.overviewPillScale
                .collectAsState(initial = switcherPrefs.getOverviewPillScaleSync())
            val overviewPillPosX by switcherPrefs.overviewPillPosX
                .collectAsState(initial = switcherPrefs.getOverviewPillPositionSync().first)
            val overviewPillPosY by switcherPrefs.overviewPillPosY
                .collectAsState(initial = switcherPrefs.getOverviewPillPositionSync().second)
            val switcherTapOpensOverview = pageOverviewMode == "SWITCHER"
            val overviewPillEnabled = pageOverviewMode == "OWN_PILL"
            val pageOverviewInUse = switcherTapOpensOverview || overviewPillEnabled
            // Any page change closes the page overview; a two-finger tap toggles it like a pill tap.
            LaunchedEffect(currentViewMode) { showPageOverview = false }
            SideEffect { twoFingerTapEnabled = pageOverviewInUse }
            LaunchedEffect(pageOverviewInUse) {
                if (!pageOverviewInUse) com.example.gemini.ui.components.PageSnapshots.shots.clear()
            }
            // Where the chat's bottom input area starts (root px), read only inside the switcher.
            val chatBottomAreaTop = remember { mutableStateOf<Float?>(null) }
            val isFloatingDiagnosticsEnabled by chatViewModel.isFloatingDiagnosticsEnabled.collectAsState()
            val isNetworkInspectorEnabled by chatViewModel.isNetworkInspectorEnabled.collectAsState()
            val isFloatingNetworkInspectorEnabled by chatViewModel.isFloatingNetworkInspectorEnabled.collectAsState()
            var showNetworkInspectorDialog by remember { mutableStateOf(false) }

            var pendingUpdateInfo by remember { mutableStateOf<com.example.gemini.data.updater.AppUpdateInfo?>(null) }
            val updateManager = remember { com.example.gemini.data.updater.AppUpdateManager(this@MainActivity) }

            LaunchedEffect(Unit) {
                updateManager.checkForUpdates().onSuccess { info ->
                    pendingUpdateInfo = info
                }
            }

            LaunchedEffect(isFloatingDiagnosticsEnabled) {
                if (isFloatingDiagnosticsEnabled) {
                    com.example.gemini.data.remote.core.AntiGemLiveDiagnostics.start()
                } else {
                    com.example.gemini.data.remote.core.AntiGemLiveDiagnostics.stop()
                }
            }

            val context = androidx.compose.ui.platform.LocalContext.current
            val view = androidx.compose.ui.platform.LocalView.current
            DisposableEffect(currentViewMode, useDarkTheme) {
                val window = (context as? android.app.Activity)?.window
                if (window != null && !view.isInEditMode) {
                    val insetsController = androidx.core.view.WindowCompat.getInsetsController(window, view)
                    if (currentViewMode == AppViewMode.TERMINAL) {
                        window.statusBarColor = android.graphics.Color.TRANSPARENT
                        window.navigationBarColor = android.graphics.Color.TRANSPARENT
                        insetsController.isAppearanceLightStatusBars = false
                        insetsController.isAppearanceLightNavigationBars = false
                    } else {
                        val bgArgb =
                            if (useDarkTheme) com.example.gemini.theme.ClaudeDarkBg.toArgb() else com.example.gemini.theme.ClaudeCream.toArgb()
                        window.statusBarColor = bgArgb
                        window.navigationBarColor = bgArgb
                        insetsController.isAppearanceLightStatusBars = !useDarkTheme
                        insetsController.isAppearanceLightNavigationBars = !useDarkTheme
                    }
                }
                onDispose {}
            }

            var showPermissionsDialog by remember {
                mutableStateOf(!com.example.gemini.ui.components.PermissionUtils.hasNotificationPermission(context))
            }

            val isTermuxPackage =
                remember { com.example.gemini.data.local.LocalEnvironmentManager.isTermuxPackage(context) }
            var isInstalledState by remember {
                mutableStateOf(
                    com.example.gemini.data.local.LocalEnvironmentManager.isInstalled(
                        context
                    )
                )
            }
            var hasSkippedInstaller by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

            // Remote mode runs everything on the server: nothing to install on the phone
            val showFullScreenInstaller = !isInstalledState && !hasSkippedInstaller &&
                !com.example.gemini.data.preferences.AuthPreferences.currentRemoteMode

            GeminiTheme(darkTheme = useDarkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (showPermissionsDialog) {
                        com.example.gemini.ui.components.AppPermissionsDialog(
                            onDismissOrCompleted = {
                                showPermissionsDialog = false
                                com.example.gemini.data.service.TermuxService.start(context)
                                com.example.gemini.data.local.LocalServerManager.autoStartOnAppLaunch(context)
                            }
                        )
                    } else if (showFullScreenInstaller) {
                        BackHandler {
                            hasSkippedInstaller = true
                        }
                        com.example.gemini.ui.settings.FullScreenLocalToolsInstaller(
                            authPreferences = chatViewModel.authPreferences,
                            onSkip = { hasSkippedInstaller = true },
                            onComplete = {
                                isInstalledState = true
                                hasSkippedInstaller = true
                                // before the first agent choice the server waits (the choice dialog starts it)
                                if (com.example.gemini.data.local.LocalServerManager.hasServerScript(context) &&
                                    com.example.gemini.data.agent.AgentPreferences.hasChosenSync(context)
                                ) {
                                    com.example.gemini.data.local.LocalServerManager.startServer(
                                        context,
                                        forceRestart = false
                                    )
                                }
                            }
                        )
                    } else {
                        BackHandler(enabled = showPageOverview) {
                            showPageOverview = false
                        }
                        BackHandler(enabled = !showPageOverview && currentViewMode != AppViewMode.CHAT && currentViewMode != AppViewMode.BROWSER) {
                            currentViewMode =
                                if (previousViewMode != currentViewMode && previousViewMode != AppViewMode.BROWSER) previousViewMode else AppViewMode.CHAT
                        }

                        val terminalSessions by com.example.gemini.data.local.LocalTerminalManager.sessions.collectAsState()
                        var hasEverOpenedTerminal by remember { mutableStateOf(false) }
                        if (currentViewMode == AppViewMode.TERMINAL) {
                            hasEverOpenedTerminal = true
                        }

                        val focusCoordinator = remember { com.example.gemini.ui.components.AppFocusCoordinator() }
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val imeInsets = androidx.compose.foundation.layout.WindowInsets.ime

                        var previousModeForFocus by remember { mutableStateOf(currentViewMode) }

                        LaunchedEffect(currentViewMode) {
                            if (previousModeForFocus != currentViewMode) {
                                val isKeyboardOpen = imeInsets.getBottom(density) > 0
                                focusCoordinator.onScreenLeaving(previousModeForFocus, isKeyboardOpen)
                                focusCoordinator.onScreenEntering(currentViewMode, isKeyboardOpen)
                                previousModeForFocus = currentViewMode
                            }
                        }

                        val talkBackOn = rememberTalkBackOn()
                        CompositionLocalProvider(
                            com.example.gemini.ui.components.LocalAppFocusCoordinator provides focusCoordinator,
                            // Native views (terminal, editor, browser WebView) leave TalkBack under the overview.
                            LocalCoveredForTalkBack provides (showPageOverview && talkBackOn)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                // Persistent Chat Screen (Never destroyed on toggle)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.CHAT
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else -20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.CHAT, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.CHAT && !showPageOverview)
                                ) {
                                    ChatScreen(
                                        viewModel = chatViewModel,
                                        onBottomAreaTopChanged = { chatBottomAreaTop.value = it },
                                        onNavigateToIde = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.IDE
                                        },
                                        onNavigateToTerminal = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.TERMINAL
                                        },
                                        onNavigateToBrowser = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.BROWSER
                                        },
                                        onNavigateToDshWeb = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.DSH_WEB
                                        }
                                    )
                                }

                                // Persistent IDE Screen (Retains open tabs, daemon connection & state)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.IDE
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else 20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.IDE, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.IDE && !showPageOverview)
                                ) {
                                    IdeScreen(
                                        viewModel = chatViewModel,
                                        isVisible = currentViewMode == AppViewMode.IDE,
                                        onNavigateToChat = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.CHAT
                                        },
                                        onExecuteRunCommand = { cmd ->
                                            // Connect with terminal / chat execution
                                        },
                                        onNavigateToTerminal = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.TERMINAL
                                        },
                                        onNavigateToBrowser = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.BROWSER
                                        }
                                    )
                                }

                                // The floating pet (Gemmy and friends). Shown after its one-time intro was answered
                                // and while on in Settings → Pets.
                                com.example.gemini.ui.components.PetOverlay(
                                    prefs = chatViewModel.authPreferences,
                                    agentWorking = chatViewModel.isCurrentChatActivelyRunning,
                                    onOpenSettings = {}
                                )

                                // Persistent Terminal Screen (Retains terminal tmux sessions & state)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.TERMINAL
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else 20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.TERMINAL, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.TERMINAL && !showPageOverview)
                                ) {
                                    if (currentViewMode == AppViewMode.TERMINAL || (hasEverOpenedTerminal && terminalSessions.isNotEmpty())) {
                                        com.example.gemini.ui.components.LocalTerminalContent(
                                            onClose = {
                                                currentViewMode =
                                                    if (previousViewMode == AppViewMode.TERMINAL) AppViewMode.CHAT else previousViewMode
                                            }
                                        )
                                    }
                                }

                                // Persistent Web Preview Browser Screen (Retains open tabs, WebViews, state & navigation)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.BROWSER
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else 20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.BROWSER, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.BROWSER && !showPageOverview)
                                ) {
                                    BrowserScreen(
                                        isVisible = currentViewMode == AppViewMode.BROWSER,
                                        onClose = {
                                            currentViewMode =
                                                if (previousViewMode == AppViewMode.BROWSER) AppViewMode.CHAT else previousViewMode
                                        }
                                    )
                                }

                                // DeepSeek Harness web GUI (free-pi lives there): the guest process
                                // belongs to this screen and dies with it.
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        // The keyboard is drawn over the page: without this the harness's
                                        // composer sits underneath it and what is typed cannot be seen.
                                        // adjustResize alone does nothing while the window is edge-to-edge.
                                        .imePadding()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.DSH_WEB
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else 20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.DSH_WEB, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.DSH_WEB && !showPageOverview)
                                ) {
                                    com.example.gemini.ui.dsh.DshWebScreen(
                                        isVisible = currentViewMode == AppViewMode.DSH_WEB,
                                        onClose = {
                                            dshWebMinimized = false
                                            currentViewMode =
                                                if (previousViewMode == AppViewMode.DSH_WEB) AppViewMode.CHAT else previousViewMode
                                        },
                                        // Minimize keeps the harness and the page loaded; the chip
                                        // below returns to exactly this state.
                                        onMinimize = {
                                            dshWebMinimized = true
                                            currentViewMode = AppViewMode.CHAT
                                        }
                                    )
                                }

                                // Private Space: an encrypted vault the user unlocks. It has no
                                // agent surface by design, so it is a plain screen over the app.
                                if (currentViewMode == AppViewMode.PRIVATE_SPACE) {
                                    androidx.compose.material3.Surface(
                                        modifier = Modifier.fillMaxSize().hiddenWhileOffscreen(!showPageOverview),
                                        color = MaterialTheme.colorScheme.background
                                    ) {
                                        com.example.gemini.ui.privatespace.PrivateSpaceScreen(
                                            onClose = {
                                                currentViewMode =
                                                    if (previousViewMode == AppViewMode.PRIVATE_SPACE) AppViewMode.CHAT
                                                    else previousViewMode
                                            }
                                        )
                                    }
                                }

                                // Return to a minimized harness page without reloading it.
                                if (dshWebMinimized && currentViewMode != AppViewMode.DSH_WEB) {
                                    Surface(
                                        onClick = {
                                            dshWebMinimized = false
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.DSH_WEB
                                        },
                                        shape = MaterialTheme.shapes.large,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shadowElevation = 6.dp,
                                        modifier = Modifier
                                            // Exactly where he had it the first time: low, over the
                                            // strip just above the composer.
                                            .align(Alignment.BottomEnd)
                                            .padding(end = 16.dp, bottom = 96.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            androidx.compose.material3.Text(
                                                text = stringResource(R.string.dsh_web_restore),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }

                                // Persistent Notes Screen (Notes & to-do lists; open note and scroll survive switching away)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.NOTES
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else 20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.NOTES, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.NOTES && !showPageOverview)
                                ) {
                                    com.example.gemini.ui.notes.NotesScreen(
                                        isVisible = currentViewMode == AppViewMode.NOTES,
                                        onClose = {
                                            currentViewMode =
                                                if (previousViewMode == AppViewMode.NOTES) AppViewMode.CHAT else previousViewMode
                                        }
                                    )
                                }

                                // Persistent Files Screen (home and shared storage; the folder stays open while switching away)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.FILES
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else 20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.FILES, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.FILES && !showPageOverview)
                                ) {
                                    com.example.gemini.ui.files.FilesScreen(
                                        isVisible = currentViewMode == AppViewMode.FILES,
                                        onClose = {
                                            currentViewMode =
                                                if (previousViewMode == AppViewMode.FILES) AppViewMode.CHAT else previousViewMode
                                        },
                                        onOpenInIde = { path, name, content ->
                                            if (com.example.gemini.data.daemon.TermuxDaemonManager.openOrSelectTab(
                                                    path = path,
                                                    name = name,
                                                    content = content,
                                                    isExternal = true
                                                )
                                            ) {
                                                previousViewMode = currentViewMode
                                                currentViewMode = AppViewMode.IDE
                                            }
                                        }
                                    )
                                }

                                // Persistent Run Screen (a command and its output survive switching away)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.RUN
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else 20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.RUN, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.RUN && !showPageOverview)
                                ) {
                                    com.example.gemini.ui.run.RunScreen(
                                        isVisible = currentViewMode == AppViewMode.RUN,
                                        onClose = {
                                            currentViewMode =
                                                if (previousViewMode == AppViewMode.RUN) AppViewMode.CHAT else previousViewMode
                                        }
                                    )
                                }

                                // Persistent Teams Screen (orchestrator + teams; survives switching away)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val isVisible = currentViewMode == AppViewMode.TEAMS
                                            alpha = if (isVisible) 1f else 0f
                                            translationX = if (isVisible) 0f else 20000f
                                        }
                                        .pageSnapshotSource(AppViewMode.TEAMS, pageOverviewInUse)
                                        .hiddenWhileOffscreen(currentViewMode == AppViewMode.TEAMS && !showPageOverview)
                                ) {
                                    com.example.gemini.ui.orch.OrchestratorScreen(
                                        laneHost = chatViewModel,
                                        startTab = 4,
                                        onBack = { currentViewMode = AppViewMode.CHAT }
                                    )
                                }

                                // Floating App Switcher and its page overview, drawn over every page.
                                val togglePageOverview: () -> Unit = {
                                    if (showPageOverview) {
                                        showPageOverview = false
                                    } else {
                                        com.example.gemini.ui.components.PageSnapshots.capture(this@MainActivity, currentViewMode)
                                        showPageOverview = true
                                    }
                                }
                                val currentTogglePageOverview by rememberUpdatedState(togglePageOverview)
                                LaunchedEffect(Unit) { twoFingerTaps.collect { currentTogglePageOverview() } }
                                val openPageFromOverview: (String) -> Unit = { id ->
                                    val mode = when (id) {
                                        "chat" -> AppViewMode.CHAT
                                        "ide" -> AppViewMode.IDE
                                        "browser" -> AppViewMode.BROWSER
                                        "notes" -> AppViewMode.NOTES
                                        "files" -> AppViewMode.FILES
                                        "run" -> AppViewMode.RUN
                                        "private" -> AppViewMode.PRIVATE_SPACE
                                        "teams" -> AppViewMode.TEAMS
                                        else -> null
                                    }
                                    when {
                                        id == "terminal" -> {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.TERMINAL
                                        }
                                        mode != null && mode != currentViewMode -> {
                                            previousViewMode = currentViewMode
                                            currentViewMode = mode
                                        }
                                    }
                                    showPageOverview = false
                                }
                                val overviewScope = rememberCoroutineScope()
                                com.example.gemini.ui.components.PageOverview(
                                    visible = showPageOverview,
                                    currentViewMode = currentViewMode,
                                    items = floatingSwitcherItems,
                                    layout = pageOverviewLayout,
                                    chatWorking = chatViewModel.isStreaming,
                                    chatConversation = chatViewModel.currentConversation,
                                    onOpenPage = openPageFromOverview,
                                    onLayoutChange = { layout ->
                                        overviewScope.launch { switcherPrefs.savePageOverviewLayout(layout) }
                                    },
                                    onReorder = { order -> chatViewModel.setFloatingSwitcherItems(order) },
                                    onDismiss = { showPageOverview = false },
                                    keepScroll = pageOverviewKeepScroll
                                )

                                if (isFloatingSwitcherEnabled) {
                                    com.example.gemini.ui.components.FloatingSwitcherWidget(
                                        currentViewMode = currentViewMode,
                                        orientation = floatingSwitcherOrientation,
                                        items = floatingSwitcherItems,
                                        autoCollapseTimeoutSec = floatingSwitcherAutoCollapseSec,
                                        savedPosXRatio = floatingSwitcherPosX,
                                        savedPosYRatio = floatingSwitcherPosY,
                                        handleIcon = floatingSwitcherHandleIcon,
                                        scale = floatingSwitcherScale,
                                        tapOpensOverview = switcherTapOpensOverview,
                                        onOpenOverview = togglePageOverview,
                                        positionLocked = switcherLocked,
                                        onPositionLockedChange = { locked ->
                                            lifecycleScope.launch { switcherPrefs.saveFloatingSwitcherLocked(locked) }
                                        },
                                        bottomAreaTopPx = {
                                            if (currentViewMode == AppViewMode.CHAT && switcherKeepAboveInput) chatBottomAreaTop.value else null
                                        },
                                        onNavigateBack = switcherNavigateBack,
                                        onOrientationChange = { chatViewModel.setFloatingSwitcherOrientation(it) },
                                        onNavigateToChat = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.CHAT
                                        },
                                        onNavigateToIde = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.IDE
                                        },
                                        onNavigateToBrowser = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.BROWSER
                                        },
                                        onNavigateToTerminal = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.TERMINAL
                                        },
                                        onNavigateToNotes = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.NOTES
                                        },
                                        onNavigateToFiles = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.FILES
                                        },
                                        onNavigateToRun = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.RUN
                                        },
                                        onNavigateToPrivateSpace = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.PRIVATE_SPACE
                                        },
                                        onNavigateToTeams = {
                                            previousViewMode = currentViewMode
                                            currentViewMode = AppViewMode.TEAMS
                                        },
                                        onPositionSaved = { x, y ->
                                            chatViewModel.saveFloatingSwitcherPosition(x, y)
                                        }
                                    )
                                }

                                // Its own pill opens the overview while the switcher keeps its icon panel.
                                if (overviewPillEnabled) {
                                    val overviewPillScope = rememberCoroutineScope()
                                    com.example.gemini.ui.components.FloatingSwitcherWidget(
                                        currentViewMode = currentViewMode,
                                        orientation = floatingSwitcherOrientation,
                                        items = floatingSwitcherItems,
                                        autoCollapseTimeoutSec = 0,
                                        savedPosXRatio = overviewPillPosX,
                                        savedPosYRatio = overviewPillPosY,
                                        handleIcon = floatingSwitcherHandleIcon,
                                        handleIconOverride = com.example.gemini.ui.components.PageOverviewPillIcon,
                                        scale = overviewPillScale,
                                        tapOpensOverview = true,
                                        onOpenOverview = togglePageOverview,
                                        positionLocked = switcherLocked,
                                        bottomAreaTopPx = {
                                            if (currentViewMode == AppViewMode.CHAT && switcherKeepAboveInput) chatBottomAreaTop.value else null
                                        },
                                        onNavigateBack = switcherNavigateBack,
                                        onNavigateToChat = {},
                                        onNavigateToIde = {},
                                        onNavigateToBrowser = {},
                                        onNavigateToTerminal = {},
                                        onPositionSaved = { x, y ->
                                            overviewPillScope.launch { switcherPrefs.saveOverviewPillPosition(x, y) }
                                        }
                                    )
                                }

                                // Floating Video Player Overlay for active background/in-app playback controls
                                com.example.gemini.ui.components.FloatingVideoPlayerOverlay()

                                // Real-time floating live diagnostics overlay (JVM Threads, OkHttp queues, connections, lag)
                                if (isFloatingDiagnosticsEnabled) {
                                    com.example.gemini.ui.components.FloatingDiagnosticsOverlay(
                                        onDismiss = {
                                            chatViewModel.setFloatingDiagnosticsEnabled(false)
                                        }
                                    )
                                }

                                // Floating Network Inspector Bubble (In-app draggable bubble across all screens)
                                if (isNetworkInspectorEnabled && isFloatingNetworkInspectorEnabled) {
                                    com.example.gemini.ui.components.FloatingNetworkInspectorBubble(
                                        onClick = { showNetworkInspectorDialog = true }
                                    )
                                }

                                // Global Network Inspector Dialog
                                if (showNetworkInspectorDialog) {
                                    com.example.gemini.ui.components.NetworkInspectorDialog(
                                        onDismiss = { showNetworkInspectorDialog = false }
                                    )
                                }

                                // In-app Chat notifications banner (drawn over whatever screen is current)
                                AttentionBanner()

                                // Centralized In-App Update Dialog
                                pendingUpdateInfo?.let { updateInfo ->
                                    com.example.gemini.ui.updater.AppUpdateDialog(
                                        updateInfo = updateInfo,
                                        onDismiss = { pendingUpdateInfo = null }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }


    override fun onResume() {
        super.onResume()
        AttentionHub.setAppVisible(true)
        com.example.gemini.data.AppVisibility.onResume()
        val finished = com.example.gemini.data.notifications.AgentNotifications.takePending()
        if (finished.isNotEmpty()) {
            android.widget.Toast.makeText(this, finished.joinToString("\n"), android.widget.Toast.LENGTH_LONG).show()
        }
        instanceRef = java.lang.ref.WeakReference(this)
        if (com.example.gemini.ui.components.PermissionUtils.hasNotificationPermission(this)) {
            com.example.gemini.data.service.TermuxService.start(this)
            com.example.gemini.data.local.LocalServerManager.autoStartOnAppLaunch(this)
        }
    }

    override fun onPause() {
        AttentionHub.setAppVisible(false)
        com.example.gemini.data.AppVisibility.onPause()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingFileIntent(intent)
        routeShadeApproval(intent)
        routeScheduledPrompt(intent)
        routeHomeLink(intent)
        // The guest hook also works while the app is already running, so a scripted check does not
        // have to force-stop the app first.
        intent.getStringExtra("cmd")?.takeIf { it.isNotBlank() }?.let { runGuestDebugCommand(it) }
    }

    /**
     * A home/shortcut/notification link: parse, pass the trust gate, switch the view, and consume the intent.
     * Script/voice/jarvis/miniapps only pass the gate for our own signed explicit intents (see HomeLinks.isAllowed).
     */
    private fun routeHomeLink(intent: Intent?) {
        val action = intent?.action
        if (action != HomeLinks.ACTION_OPEN && action != HomeLinks.ACTION_SHOW) return
        val target = HomeLinks.parse(intent.data)
        val allowed = target != null && HomeLinks.isAllowed(this, intent, target)
        // Consume once: a rotation/recreate must not re-open a chat or replay a link.
        intent.action = Intent.ACTION_MAIN
        intent.data = null
        intent.removeExtra(HomeLinks.EXTRA_KEY)
        intent.removeExtra(HomeLinks.EXTRA_SIG)
        val t = target ?: return
        if (!allowed) return

        fun openChat(id: String) {
            chatViewModel.requestViewMode("CHAT")
            chatViewModel.selectConversation(id)
        }
        when (t) {
            is HomeLinks.Target.Chat -> openChat(t.id)
            is HomeLinks.Target.Reply -> openChat(t.id) // no floating chat in this fork
            is HomeLinks.Target.NewChat -> {
                chatViewModel.requestViewMode("CHAT")
                if (t.agent == null) chatViewModel.startNewChat() else chatViewModel.startNewChat(t.agent)
            }
            is HomeLinks.Target.OpenPage -> chatViewModel.requestViewMode(t.page.viewMode)
            is HomeLinks.Target.Web -> {
                com.example.gemini.ui.browser.BrowserSessionManager.instance.openUrl(t.url, newTab = true)
                chatViewModel.requestViewMode("BROWSER")
            }
            is HomeLinks.Target.Script -> Unit // no HomeScripts here; never run a shell path from an unsigned link
            is HomeLinks.Target.RunEntry -> chatViewModel.requestViewMode("RUN")
            HomeLinks.Target.TerminalWindow -> chatViewModel.requestViewMode("TERMINAL")
            is HomeLinks.Target.Settings -> chatViewModel.requestViewMode("CHAT") // section nav absent
            is HomeLinks.Target.TeamChat, HomeLinks.Target.TeamNeeds,
            HomeLinks.Target.VoiceCall, HomeLinks.Target.Jarvis,
            HomeLinks.Target.FloatingChat, HomeLinks.Target.MiniApps -> Unit // absent until Teams/Jarvis/voice ports
        }
    }

    private fun routeScheduledPrompt(intent: Intent?) {
        if (intent?.action != com.example.gemini.data.receiver.ScheduleAlarmReceiver.ACTION_RUN_PROMPT) return
        val text = intent.getStringExtra(com.example.gemini.data.receiver.ScheduleAlarmReceiver.EXTRA_PROMPT_TEXT) ?: return
        chatViewModel.sendMessage(text)
    }

    private fun routeShadeApproval(intent: Intent?) {
        val action = intent?.action ?: return
        if (action == com.example.gemini.data.notifications.ApprovalNotification.ACTION_ALLOW_ALL ||
            action == com.example.gemini.data.notifications.ApprovalNotification.ACTION_DENY_ALL
        ) {
            chatViewModel.handleShadeApproval(action)
        }
    }

    /** Runs one command in the container for the adb hook and appends the output to exec.log. */
    private fun runGuestDebugCommand(cmd: String) {
        val log = java.io.File(getExternalFilesDir(null), "exec.log")
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                log.appendText("$ $cmd\n")
                val result = com.example.gemini.data.local.LocalEnvironmentManager.executeCommand(
                    command = cmd,
                    context = this@MainActivity,
                    timeoutSeconds = 300,
                )
                log.appendText(result.output + "\n(exit ${result.exitCode})\n")
            } catch (e: Exception) {
                log.appendText("hook failed: ${e.message}\n")
            }
        }
    }

    private fun handleIncomingFileIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        val uri: android.net.Uri? = when (action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }

            else -> null
        }

        if (uri != null) {
            val intentMime = intent.type?.lowercase() ?: ""
            val crMime = try {
                contentResolver.getType(uri)?.lowercase()
            } catch (_: Exception) {
                null
            } ?: ""
            val resolvedMime = intentMime.ifBlank { crMime }
            val uriPath = uri.path?.lowercase() ?: ""

            var fileName: String? = null
            if (uri.scheme == "content") {
                try {
                    contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                if (nameIdx != -1) {
                                    fileName = cursor.getString(nameIdx)?.lowercase()
                                }
                            }
                        }
                } catch (_: Exception) {
                }
            }
            val displayName =
                fileName ?: uri.lastPathSegment?.substringAfterLast('/')?.lowercase() ?: uriPath.substringAfterLast('/')

            val isMarkdown =
                resolvedMime.contains("markdown") || displayName.endsWith(".md") || displayName.endsWith(".markdown") || uriPath.endsWith(
                    ".md"
                ) || uriPath.endsWith(".markdown")
            val isAntigem =
                displayName.endsWith(".antigem") || displayName.endsWith(".jsonl.antigem") || uriPath.endsWith(".antigem") || uriPath.endsWith(
                    ".jsonl.antigem"
                )

            when {
                isMarkdown -> {
                    chatViewModel.loadMarkdownFromUri(this, uri)
                }

                isAntigem -> {
                    chatViewModel.loadSharedConversationFromUri(this, uri)
                }

                resolvedMime.startsWith("text/") || resolvedMime.contains("json") || resolvedMime.contains("javascript") ||
                        resolvedMime.contains("xml") || resolvedMime.contains("sql") || resolvedMime.contains("html") ||
                        resolvedMime.contains("css") || resolvedMime.contains("x-sh") || resolvedMime.contains("script") ||
                        resolvedMime.contains("code") || displayName.endsWith(".html") || displayName.endsWith(".htm") ||
                        displayName.endsWith(".js") || displayName.endsWith(".ts") || displayName.endsWith(".py") ||
                        displayName.endsWith(".json") || displayName.endsWith(".txt") || displayName.endsWith(".xml") -> {
                    chatViewModel.openFileInIdeDirectly(this, uri)
                }

                else -> {
                    // Probe if text or antigem trajectory header
                    try {
                        val headerSample = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            val chars = CharArray(150)
                            val read = it.read(chars, 0, 150)
                            if (read > 0) String(chars, 0, read) else ""
                        } ?: ""
                        if (headerSample.contains("\"antigem_trajectory\"")) {
                            chatViewModel.loadSharedConversationFromUri(this, uri)
                        } else {
                            chatViewModel.openFileInIdeDirectly(this, uri)
                        }
                    } catch (_: Exception) {
                        chatViewModel.openFileInIdeDirectly(this, uri)
                    }
                }
            }
        }
    }
}
