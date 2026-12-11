package com.example.gemini.ui.chat

import com.example.gemini.ui.components.ChatToast
import com.example.gemini.ui.components.ChatToastType
import com.example.gemini.ui.components.AppToastHelper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.gemini.data.preferences.AuthPreferences
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.collectAsState
import com.example.gemini.R
import com.example.gemini.data.daemon.FileNode
import com.example.gemini.data.daemon.IdeApiClient
import com.example.gemini.data.daemon.ProjectItem
import com.example.gemini.data.daemon.TermuxDaemonManager
import com.example.gemini.domain.model.AiModel
import com.example.gemini.domain.model.ChatMessage
import com.example.gemini.domain.model.MessageRole
import com.example.gemini.domain.model.ToolType
import com.example.gemini.domain.model.ToolOutcome
import com.example.gemini.data.security.ExternalLinks
import com.example.gemini.data.security.LinkOrigin
import com.example.gemini.theme.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.gemini.ui.components.ActiveContextSummaryCard
import com.example.gemini.ui.components.AttachmentSelectorBottomSheet
import com.example.gemini.ui.components.ChatInputBar
import com.example.gemini.ui.components.ChatTelemetryDialog
import com.example.gemini.ui.components.LiveSummarizingCard
import com.example.gemini.ui.components.MessageBubble
import com.example.gemini.ui.components.RawPayloadDialog
import com.example.gemini.ui.components.TerminalInspectorDialog
import com.example.gemini.ui.components.LocalTerminalDialog
import com.example.gemini.ui.components.LocalTerminalContent
import com.example.gemini.ui.settings.LocalToolsInstallDialog
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.ui.drawer.ChatHistoryDrawer
import com.example.gemini.ui.models.ModelSelectorBottomSheet
import com.example.gemini.ui.models.ThinkingSelectorBottomSheet
import com.example.gemini.ui.settings.SettingsDialog
import com.example.gemini.ui.components.MarkdownBlock
import com.example.gemini.ui.components.MarkdownBlockView
import com.example.gemini.ui.components.parseMarkdownBlocks
import com.example.gemini.ui.components.UserMessageBubble
import com.example.gemini.ui.components.AssistantMessageFooter
import com.example.gemini.ui.components.ThinkingAccordion
import com.example.gemini.ui.components.ModelTypingIndicator
import com.example.gemini.ui.components.ConnectionStatusBadge
import com.example.gemini.ui.components.FileLinkHandler
import com.example.gemini.ui.components.LocalFileLinkHandler
import com.example.gemini.ui.components.FileDetailsDialog
import com.example.gemini.ui.components.MarkdownDocViewerModal
import com.example.gemini.ui.components.SharedChatViewerModal
import com.example.gemini.ui.components.SharedChatLoadingDialog
import com.example.gemini.ui.components.ProjectPickerDialog
import com.example.gemini.ui.components.FileManagerDialog
import com.example.gemini.ui.components.ToolCallExpansionCache
import com.example.gemini.ui.components.CodeBlockExpansionCache
import com.example.gemini.ui.bubble.FloatingChatActivity
import android.app.Activity
import com.example.gemini.ui.drawer.ArtifactsDrawerContent
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.interaction.MutableInteractionSource
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

enum class ScrollDirection { UP, DOWN }



@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel = viewModel(),
    isInFloatingWindow: Boolean = false,
    onOpenFullScreen: () -> Unit = {},
    onMinimizeWindow: () -> Unit = {},
    onNavigateToIde: () -> Unit = {},
    onNavigateToTerminal: () -> Unit = {},
    onNavigateToBrowser: () -> Unit = {},
    onBottomAreaTopChanged: (Float?) -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var showArtifactsDrawer by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.onAppForegrounded()
                    // A release scheduled while the app was away no longer applies.
                    viewModel.dshBackend.cancelWarmRelease()
                    com.example.gemini.data.agent.dsh.DshWebServer.cancelScheduledStop()
                }
                Lifecycle.Event.ON_STOP -> {
                    // Hundreds of megabytes for a chat nobody is looking at: the warm harness is released
                    // after five minutes. The web profile is not stopped here — its page is in a browser now,
                    // and stopping it two minutes after the user switches to that browser would break it. It
                    // keeps its own idle stop.
                    viewModel.dshBackend.releaseWarmSoon()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val conversations by viewModel.conversations.collectAsState()
    val currentConv by viewModel.currentConversation.collectAsState()
    val newChatAgent by viewModel.newChatAgent.collectAsState()
    val activeAgent by viewModel.activeAgent.collectAsState()
    val isClaudeChat = activeAgent == com.example.gemini.domain.model.AgentKind.CLAUDE
    val isHermesChat = activeAgent == com.example.gemini.domain.model.AgentKind.HERMES
    val isOpenCodeChat = activeAgent == com.example.gemini.domain.model.AgentKind.OPENCODE
    val isDshChat = activeAgent == com.example.gemini.domain.model.AgentKind.DEEPSEEK_HARNESS
    // The chat's Browser chip asks for the harness link, the way upstream's chat does (its chip opens the same
    // dialog). It used to jump to the browser page with nothing loaded, which read as a dead button.
    var showDshBrowserLink by remember { mutableStateOf(false) }
    val dshHasOlder by viewModel.dshHasOlder.collectAsState()
    val dshSubagents by viewModel.dshSubagents.collectAsState()
    val attention by viewModel.attention.collectAsState()
    // the Antigravity hub's connection state only speaks for Antigravity chats; each other agent has its own
    val isAgyChat = activeAgent == com.example.gemini.domain.model.AgentKind.AGY
    val openCodeBackend = viewModel.openCodeBackend
    val openCodePending by openCodeBackend.pendingPermissions.collectAsState()
    val openCodeState by openCodeBackend.state.collectAsState()
    val openCodeStatus by openCodeBackend.status.collectAsState()
    val openCodeModelsError by openCodeBackend.modelsError.collectAsState()
    val openCodeConnected by openCodeBackend.connectedProviders.collectAsState()
    val openCodeModelCount = openCodeBackend.availableModels.collectAsState().value.size
    // the OpenCode page Settings opens on: Server & install for an Install button, Providers to sign in / add a key
    var openCodeSettingsPage by remember { mutableStateOf<com.example.gemini.ui.opencode.OpenCodeSettingsPage?>(null) }
    LaunchedEffect(Unit) {
        openCodeBackend.toasts.collect {
            com.example.gemini.ui.components.AppToastHelper.showToast(it, com.example.gemini.ui.components.ChatToastType.INFO)
        }
    }
    // A DSH chat that just took focus: boot its sdk process in the background so the first message skips the cold boot.
    LaunchedEffect(isDshChat) {
        if (isDshChat) viewModel.prewarmDsh()
    }
    val hermesBackend = viewModel.hermesBackend
    val hermesModels by hermesBackend.models.collectAsState()
    val hermesSelectedModelId by hermesBackend.selectedModelId.collectAsState()
    val hermesSelectedProviderId by hermesBackend.selectedProviderId.collectAsState()
    val hermesModelsRefreshing by hermesBackend.isRefreshingModels.collectAsState()
    val isFreshNewChat = currentConv == null || currentConv?.title == "New Chat"
    val dshBackend = viewModel.dshBackend
    val dshPending by dshBackend.pendingApprovals.collectAsState()
    val dshRoute by dshBackend.prefs.route.collectAsState()
    val dshHost by dshBackend.prefs.host.collectAsState()
    val claudeBackend = viewModel.claudeBackend
    val claudePending by claudeBackend.pendingPermissions.collectAsState()
    val claudeStatus by viewModel.claudeAccount.status.collectAsState()
    val claudeSlashCommands by claudeBackend.slashCommands.collectAsState()
    var showClaudeLogin by remember { mutableStateOf(false) }
    var claudeSettingsPage by remember { mutableStateOf<com.example.gemini.ui.claude.ClaudeSettingsPage?>(null) }
    var restoreCodeOnEdit by remember { mutableStateOf(false) }
    val claudeSettingsDeps = remember(viewModel) {
        com.example.gemini.ui.claude.ClaudeSettingsDeps(viewModel.claudeAccount, viewModel.claudeConfig, viewModel.claudeBackend, viewModel.claudePrefs)
    }
    LaunchedEffect(Unit) {
        viewModel.claudeAccount.messages.collect {
            com.example.gemini.ui.components.AppToastHelper.showToast(it, com.example.gemini.ui.components.ChatToastType.INFO)
        }
    }
    val messages by viewModel.messages.collectAsState()
    val artifacts by viewModel.artifacts.collectAsState()
    val selectedModelId by viewModel.selectedModelId.collectAsState()
    val availableModels by viewModel.availableModels.collectAsState()
    val enabledModels by viewModel.enabledModels.collectAsState()
    val enabledModelIds by viewModel.enabledModelIds.collectAsState()
    val isRefreshingModels by viewModel.isRefreshingModels.collectAsState()
    val quotas by viewModel.quotas.collectAsState()
    val summarizingModelName by viewModel.summarizingModelName.collectAsState()
    val pendingQueuedUserMessage by viewModel.pendingQueuedUserMessage.collectAsState()
    val contextWindowLimit by viewModel.contextWindowLimit.collectAsState()

    val summaryModelIdPref by viewModel.summaryModelIdPref.collectAsState()
    val sharedConversationPreview by viewModel.sharedConversationPreview.collectAsState()
    val isSharedConversationLoading by viewModel.isSharedConversationLoading.collectAsState()
    val incomingMarkdownPreview by viewModel.incomingMarkdownPreview.collectAsState()
    val isDevModeEnabled by viewModel.isDevModeEnabled.collectAsState()
    val chatFontScale by viewModel.chatFontScale.collectAsState(initial = 1.0f)
    val workingAnimationEnabled by viewModel.authPreferences.workingAnimationEnabled.collectAsState(initial = true)
    val chatDividersEnabled by viewModel.authPreferences.chatDividersEnabled.collectAsState(initial = true)
    val claudeCompacting by claudeBackend.isCompacting.collectAsState()
    val bridgeStatusMessage by viewModel.bridgeStatusMessage.collectAsState()
    // keep Hermes' model picker warm for this chat: the fetch is session-scoped
    // once a bridge session exists, so it also reflects the running model
    LaunchedEffect(isHermesChat, currentConv?.id) {
        if (isHermesChat) hermesBackend.refreshModels()
    }
    val isServerOnline by viewModel.isServerOnline.collectAsState()
    val isReconnecting by viewModel.isReconnecting.collectAsState()
    val isBridgeOnline by viewModel.isBridgeOnline.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val conversationError by viewModel.conversationError.collectAsState()
    val activeInstances by viewModel.activeInstances.collectAsState()
    val isActivelyRunning by viewModel.isCurrentChatActivelyRunning.collectAsState()
    val isBackgroundActive by viewModel.isCurrentChatBackgroundActive.collectAsState()
    val quotaSummary by viewModel.quotaSummary.collectAsState()
    val preferredModelName by viewModel.preferredModelName.collectAsState()
    val isLocalToolsEnabled by viewModel.isLocalToolsEnabled.collectAsState(initial = false)
    val isLocalToolsInstalled by viewModel.isLocalToolsInstalled.collectAsState(initial = false)
    val useSshTerminal by viewModel.useSshTerminal.collectAsState(initial = false)
    val sshHost by viewModel.termuxSshHost.collectAsState(initial = "127.0.0.1")
    val sshPort by viewModel.termuxSshPort.collectAsState(initial = 8022)
    val sshUser by viewModel.termuxSshUser.collectAsState(initial = "root")
    val sshPass by viewModel.termuxSshPass.collectAsState(initial = "root")
    val themeMode by viewModel.themeMode.collectAsState(initial = viewModel.authPreferences.getThemeModeSync())
    val agyHubUrl by viewModel.agyHubUrl.collectAsState(initial = AuthPreferences.currentHubUrl)
    val agyBridgeHttpUrl by viewModel.agyBridgeHttpUrl.collectAsState(initial = AuthPreferences.currentBridgeHttpUrl)
    val terminalFontSize by viewModel.terminalFontSize.collectAsState(initial = 14)
    val terminalCursorStyle by viewModel.terminalCursorStyle.collectAsState(initial = "BAR")
    val terminalBufferSize by viewModel.terminalBufferSize.collectAsState(initial = 20000)
    val terminalTheme by viewModel.terminalTheme.collectAsState(initial = "DEFAULT")
    val commandAutoExecutionPolicy by viewModel.commandAutoExecutionPolicy.collectAsState(initial = "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER")
    val commandSandboxEnabled by viewModel.commandSandboxEnabled.collectAsState(initial = false)
    val requireApprovalForFileEdits by viewModel.requireApprovalForFileEdits.collectAsState(initial = false)
    val defaultApprovalScope by viewModel.defaultApprovalScope.collectAsState(initial = "PERMISSION_SCOPE_ONCE")
    val globalSecuritySettings by viewModel.globalSecuritySettings.collectAsState()
    val globalSettingsError by viewModel.globalSettingsError.collectAsState()
    val isGlobalSettingsLoading by viewModel.isGlobalSettingsLoading.collectAsState()
    val projectsList by viewModel.projectsList.collectAsState()
    val isProjectsLoading by viewModel.isProjectsLoading.collectAsState()
    val groupChatsByWorkspace by viewModel.groupChatsByWorkspace.collectAsState()
    val isFloatingSwitcherEnabled by viewModel.isFloatingSwitcherEnabled.collectAsState()
    val floatingSwitcherOrientation by viewModel.floatingSwitcherOrientation.collectAsState()
    val floatingSwitcherItems by viewModel.floatingSwitcherItems.collectAsState()
    val floatingSwitcherAutoCollapseSec by viewModel.floatingSwitcherAutoCollapseSec.collectAsState()
    val floatingSwitcherHandleIcon by viewModel.floatingSwitcherHandleIcon.collectAsState()
    val floatingSwitcherScale by viewModel.floatingSwitcherScale.collectAsState()
    val floatingSwitcherOverviewEnabled by viewModel.floatingSwitcherOverviewEnabled.collectAsState()
    val floatingSwitcherKeepAboveInput by viewModel.floatingSwitcherKeepAboveInput.collectAsState()
    val floatingSwitcherLocked by viewModel.floatingSwitcherLocked.collectAsState()
    val isFloatingDiagnosticsEnabled by viewModel.isFloatingDiagnosticsEnabled.collectAsState()
    val isNetworkInspectorEnabled by viewModel.isNetworkInspectorEnabled.collectAsState()
    val isFloatingNetworkInspectorEnabled by viewModel.isFloatingNetworkInspectorEnabled.collectAsState()
    var showNetworkInspectorDialog by remember { mutableStateOf(false) }
    val hasSeenTerminalLauncherOnboarding by viewModel.authPreferences.hasSeenTerminalLauncherOnboarding.collectAsState(initial = true)
    val isTerminalLauncherEnabledPref by viewModel.authPreferences.isTerminalLauncherEnabled.collectAsState(initial = true)
    val terminalLauncherStylePref by viewModel.authPreferences.terminalLauncherStyle.collectAsState(initial = com.example.gemini.data.preferences.TerminalLauncherManager.STYLE_ANTITERM)
    val isTranscribingAudio by viewModel.isTranscribingAudio.collectAsState()
    val pendingLoginUrl by viewModel.pendingLoginUrl.collectAsState()
    val agyLoginIssue by viewModel.agyLoginIssue.collectAsState()
    val hubStatus by viewModel.hubStatus.collectAsState()
    val systemConnectionState by viewModel.systemConnectionState.collectAsState()
    val isNetworkConnected by viewModel.isNetworkConnectedState.collectAsState()
    val isAnyGenerationOrTaskActive by viewModel.isAnyGenerationOrTaskActive.collectAsState()

    DisposableEffect(isAnyGenerationOrTaskActive) {
        val window = (context as? Activity)?.window
        if (isAnyGenerationOrTaskActive) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            viewModel.onDrawerOpened()
        }
    }

    var showModelSelector by remember { mutableStateOf(false) }
    var showThinkingSelector by remember { mutableStateOf(false) }
    var showTerminalInspector by remember { mutableStateOf(false) }
    var showLocalTerminalDialog by rememberSaveable { mutableStateOf(false) }
    var showLocalToolsInstallDialog by remember { mutableStateOf(false) }
    var showLocalServerOutputDialog by remember { mutableStateOf(false) }
    val serverStatus by com.example.gemini.data.local.LocalServerManager.status.collectAsState()
    val isLocalRunning = serverStatus is com.example.gemini.data.local.LocalServerStatus.Running
    val isLocalStarting = serverStatus is com.example.gemini.data.local.LocalServerStatus.Starting
    val isLocalStopped = serverStatus is com.example.gemini.data.local.LocalServerStatus.Stopped
    val isLocalError = serverStatus is com.example.gemini.data.local.LocalServerStatus.Error
    var showRawPayloadDialog by remember { mutableStateOf<String?>(null) }
    var showChatTelemetryDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showThemePanel by remember { mutableStateOf(false) }
    // Settings opened on one section from outside (the DeepSeek Harness card in Accounts); cleared with the dialog
    var settingsSectionRequest by remember { mutableStateOf<com.example.gemini.ui.settings.SettingsSection?>(null) }
    // A /mcp or the picker's "Providers & keys" asks for the DeepSeek Harness page directly, not its list.
    var dshSettingsPageRequest by remember { mutableStateOf<com.example.gemini.ui.dsh.DshSettingsPage?>(null) }
    // an error card's "Reconnect in Settings" (an OpenCode account the provider rejected)
    LaunchedEffect(Unit) {
        com.example.gemini.ui.opencode.OpenCodeUiEvents.openProviders.collect {
            openCodeSettingsPage = com.example.gemini.ui.opencode.OpenCodeSettingsPage.PROVIDERS
            showSettingsDialog = true
        }
    }
    var showAttachmentSelector by remember { mutableStateOf(false) }
    var showProjectPickerDialog by remember { mutableStateOf(false) }
    var showGitCloneDialog by remember { mutableStateOf(false) }
    var showWorkspaceFolderBrowserDialog by remember { mutableStateOf(false) }
    var showStopConfirmDialog by remember { mutableStateOf(false) }
    var isInitialGracePeriod by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3500)
        isInitialGracePeriod = false
    }

    LaunchedEffect(showSettingsDialog) {
        if (showSettingsDialog) {
            viewModel.loadSecurityAndProjectSettings()
        }
    }

    val pendingApprovals by viewModel.pendingApprovals.collectAsState()

    SideEffect {
        com.example.gemini.ui.components.ScreenshotSink.sink = { bytes ->
            viewModel.addAttachment(
                com.example.gemini.domain.model.ChatAttachment(
                    name = "preview-${System.currentTimeMillis()}.png",
                    path = "preview.png",
                    isImage = true,
                    size = bytes.size.toLong(),
                    mimeType = "image/png",
                    base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP),
                )
            )
        }
    }

    var currentToast by remember { mutableStateOf<ChatToast?>(null) }

    fun showToast(message: String, type: ChatToastType? = null) {
        val trimmed = message.trim()
        if (trimmed.isBlank()) return
        val resolvedType = type ?: run {
            val lower = trimmed.lowercase()
            when {
                lower.contains("success") || lower.contains("signed in") || lower.contains("logged in") ||
                lower.contains("saved") || lower.contains("switched") || lower.contains("copied") ||
                lower.contains("connected") || lower.contains("ready") -> ChatToastType.SUCCESS

                lower.contains("error") || lower.contains("fail") || lower.contains("cannot") ||
                lower.contains("can't") || lower.contains("invalid") || lower.contains("refused") ||
                lower.contains("timeout") || lower.contains("exception") || lower.contains("denied") -> ChatToastType.ERROR

                else -> ChatToastType.INFO
            }
        }
        currentToast = ChatToast(message = trimmed, type = resolvedType)
    }

    LaunchedEffect(currentToast) {
        if (currentToast != null) {
            delay(3500)
            currentToast = null
        }
    }

    val agyAuthInfo by viewModel.agyAuthInfo.collectAsState()
    val isAuthBusy by viewModel.isAuthBusy.collectAsState()
    val agyAccounts by viewModel.agyAccounts.collectAsState()
    val agyAccountsBusy by viewModel.agyAccountsBusy.collectAsState()

    // Per-agent health for the status dot, accounts, new-chat picker and empty chat (only enabled agents)
    val enabledAgents by viewModel.enabledAgents.collectAsState()
    val hasChosenAgents by viewModel.hasChosenAgents.collectAsState()
    val isApplyingAgents by viewModel.isApplyingAgents.collectAsState()
    val claudeStartup by claudeBackend.startupStatus.collectAsState()
    val claudeModelList by claudeBackend.availableModels.collectAsState()
    val claudeModelsError by claudeBackend.modelsError.collectAsState()
    val claudeModelsRefreshing by claudeBackend.isRefreshingModels.collectAsState()
    var showClaudeUsage by remember { mutableStateOf(false) }
    var showClaudeContext by remember { mutableStateOf(false) }
    val claudeState by viewModel.claudeAccount.state.collectAsState()
    // a chat on a custom provider's model needs no Claude login: it can send (and shows no sign-in prompt) signed out
    val claudeChatState = if (
        com.example.gemini.data.agent.claude.ClaudeChatBackend.providerOf(selectedModelId).isNotEmpty() &&
        (claudeState == com.example.gemini.data.agent.claude.ClaudeStatus.SIGNED_OUT || claudeState == com.example.gemini.data.agent.claude.ClaudeStatus.SIGNING_IN)
    ) com.example.gemini.data.agent.claude.ClaudeStatus.READY else claudeState
    val claudeStatusError by viewModel.claudeAccount.statusError.collectAsState()
    val openClaudeSetup = {
        claudeSettingsPage = com.example.gemini.ui.claude.ClaudeSettingsPage.ACCOUNT
        showSettingsDialog = true
    }
    val serverRestarting = serverStatus is com.example.gemini.data.local.LocalServerStatus.Starting ||
        serverStatus is com.example.gemini.data.local.LocalServerStatus.Stopping
    val restartLocalServer = {
        com.example.gemini.ui.components.AppToastHelper.showToast(if (AuthPreferences.currentRemoteMode) context.getString(R.string.chat_restart_server_ssh) else context.getString(R.string.chat_restart_server_local), com.example.gemini.ui.components.ChatToastType.INFO)
        com.example.gemini.data.local.LocalServerManager.restartServer(context)
    }
    val recheckClaude = {
        com.example.gemini.ui.components.AppToastHelper.showToast(context.getString(R.string.chat_checking_claude), com.example.gemini.ui.components.ChatToastType.INFO)
        viewModel.claudeAccount.refreshStatus()
    }
    val agyEntry = if (com.example.gemini.domain.model.AgentKind.AGY in enabledAgents) {
        com.example.gemini.ui.agents.agyStatusEntry(
            context = context,
            state = systemConnectionState,
            authInfo = agyAuthInfo,
            isAuthBusy = isAuthBusy,
            inStartupGrace = isInitialGracePeriod,
            serverRestarting = serverRestarting,
            onSignIn = { viewModel.loginToAgyHub(force = true) },
            onCheckAuth = { viewModel.checkAgyAuthStatus(userInitiated = true) },
            onRetry = {
                com.example.gemini.ui.components.AppToastHelper.showToast(context.getString(R.string.chat_reconnecting_agy), com.example.gemini.ui.components.ChatToastType.INFO)
                viewModel.retryConnections()
            },
            onRestartServer = restartLocalServer
        )
    } else null
    val claudeEntry = if (com.example.gemini.domain.model.AgentKind.CLAUDE in enabledAgents) {
        com.example.gemini.ui.agents.claudeStatusEntry(
            context = context,
            state = claudeState,
            status = claudeStatus,
            error = claudeStatusError,
            serverRestarting = serverRestarting,
            onSignIn = { showClaudeLogin = true },
            onSetup = openClaudeSetup,
            onRestartServer = restartLocalServer,
            onRetry = recheckClaude
        )
    } else null
    val openCodeEntry = if (com.example.gemini.domain.model.AgentKind.OPENCODE in enabledAgents) {
        com.example.gemini.ui.agents.openCodeStatusEntry(
            context = context,
            state = openCodeState,
            status = openCodeStatus,
            serverRestarting = serverRestarting,
            // installs right away; Settings → OpenCode shows the progress
            onSetup = {
                viewModel.openCodeBackend.startCliJob("install")
                openCodeSettingsPage = com.example.gemini.ui.opencode.OpenCodeSettingsPage.SERVER
                showSettingsDialog = true
            },
            onRestartServer = restartLocalServer,
            onRetry = { viewModel.openCodeBackend.retryConnections() }
        )
    } else null
    val hermesEntry = if (com.example.gemini.domain.model.AgentKind.HERMES in enabledAgents) {
        com.example.gemini.ui.agents.hermesStatusEntry(
            serverRestarting = serverRestarting,
            onRestartServer = restartLocalServer
        )
    } else null
    val dshEntry = if (com.example.gemini.domain.model.AgentKind.DEEPSEEK_HARNESS in enabledAgents) {
        com.example.gemini.ui.agents.dshStatusEntry(
            context = context,
            route = dshRoute,
            serverRestarting = serverRestarting,
            onSetup = {
                settingsSectionRequest = com.example.gemini.ui.settings.SettingsSection.DSH
                showSettingsDialog = true
            }
        )
    } else null
    val agentEntries = listOfNotNull(agyEntry, claudeEntry, hermesEntry, openCodeEntry, dshEntry)

    // Slash commands Claude's CLI only shows in a terminal: the app opens its own screen instead
    val handleClaudeCommand: (com.example.gemini.data.agent.claude.ClaudeAppCommand) -> Unit = { cmd ->
        when (cmd) {
            com.example.gemini.data.agent.claude.ClaudeAppCommand.Usage -> showClaudeUsage = true
            com.example.gemini.data.agent.claude.ClaudeAppCommand.Context -> showClaudeContext = true
            com.example.gemini.data.agent.claude.ClaudeAppCommand.ModelPicker -> showModelSelector = true
            com.example.gemini.data.agent.claude.ClaudeAppCommand.Mcp -> {
                claudeSettingsPage = com.example.gemini.ui.claude.ClaudeSettingsPage.MCP
                showSettingsDialog = true
            }
            com.example.gemini.data.agent.claude.ClaudeAppCommand.Settings -> {
                claudeSettingsPage = com.example.gemini.ui.claude.ClaudeSettingsPage.DEFAULTS
                showSettingsDialog = true
            }
            com.example.gemini.data.agent.claude.ClaudeAppCommand.NewChat -> viewModel.startNewChat(com.example.gemini.domain.model.AgentKind.CLAUDE)
            is com.example.gemini.data.agent.claude.ClaudeAppCommand.Done ->
                com.example.gemini.ui.components.AppToastHelper.showToast(cmd.message, com.example.gemini.ui.components.ChatToastType.SUCCESS)
        }
    }
    // The DeepSeek Harness commands that belong to the app, not to the model: they open a screen. Sent to the
    // harness they would be prose (its web API has no command route), so they are answered here and never sent.
    val handleDshCommand: (String) -> Boolean = { raw ->
        when (raw.trim().substringBefore(' ').substringBefore('\n').lowercase()) {
            "/model", "/models" -> {
                showModelSelector = true
                true
            }
            "/settings", "/status", "/providers", "/keys", "/plugins" -> {
                dshSettingsPageRequest = null
                settingsSectionRequest = com.example.gemini.ui.settings.SettingsSection.DSH
                showSettingsDialog = true
                true
            }
            "/mcp" -> {
                dshSettingsPageRequest = com.example.gemini.ui.dsh.DshSettingsPage.MCP
                settingsSectionRequest = com.example.gemini.ui.settings.SettingsSection.DSH_PAGE
                showSettingsDialog = true
                true
            }
            "/new", "/clear" -> {
                viewModel.startNewChat(com.example.gemini.domain.model.AgentKind.DEEPSEEK_HARNESS)
                true
            }
            else -> false
        }
    }
    var showAccountsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.authFeedbackMessage.collect { msg ->
            showToast(msg)
        }
    }

    LaunchedEffect(Unit) {
        com.example.gemini.ui.components.AppToastHelper.toastFlow.collect { toast ->
            currentToast = toast
        }
    }

    val attachments by viewModel.attachments.collectAsState()
    val isUploadingAttachment by viewModel.isUploadingAttachment.collectAsState()

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.addAttachmentsFromUris(uris, context)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.addAttachmentsFromUris(uris, context)
        }
    }
    var activeConversationKey by remember { mutableStateOf(currentConv?.id ?: "new") }
    var textFieldValue by remember {
        mutableStateOf(viewModel.getDraft(currentConv?.id ?: "new"))
    }

    LaunchedEffect(currentConv?.id) {
        val newKey = currentConv?.id ?: "new"
        if (newKey != activeConversationKey) {
            viewModel.setDraft(activeConversationKey, textFieldValue)
            activeConversationKey = newKey
            textFieldValue = viewModel.getDraft(newKey)
            ToolCallExpansionCache.setChat(newKey)
            CodeBlockExpansionCache.setChat(newKey)
        }
    }
    val inputText = textFieldValue.text
    var pendingMessageAction by remember { mutableStateOf<PendingMessageAction?>(null) }
    // Project checkpoints: the open chat's restore points, the "go back" sheet, and the one-time "track this project?"
    val messageCheckpoints by viewModel.messageCheckpoints.collectAsState()
    val checkpointSettings by com.example.gemini.data.checkpoint.ProjectCheckpoints.settings.collectAsState()
    var restoreSheetFor by remember { mutableStateOf<Pair<ChatMessage, com.example.gemini.data.checkpoint.CheckpointSummary>?>(null) }
    var trackProjectAsk by remember { mutableStateOf<com.example.gemini.data.checkpoint.CheckpointProjectState?>(null) }
    val askedTrackProjects = remember { mutableSetOf<String>() }
    val newChatProjectPath = com.example.gemini.data.checkpoint.ProjectCheckpoints.pathOf(currentConv?.workspaceUri)
    val newChatEmpty = messages.isEmpty()
    LaunchedEffect(newChatProjectPath, newChatEmpty, checkpointSettings?.mode) {
        val path = newChatProjectPath ?: return@LaunchedEffect
        if (!newChatEmpty) return@LaunchedEffect
        if (checkpointSettings?.mode != com.example.gemini.data.checkpoint.CheckpointSettings.MODE_SELECTED) return@LaunchedEffect
        if (path in askedTrackProjects) return@LaunchedEffect
        kotlinx.coroutines.delay(400) // the project picker closes first
        val st = com.example.gemini.data.checkpoint.ProjectCheckpoints.projectState(path).getOrNull() ?: return@LaunchedEffect
        if (st.shouldAsk) {
            askedTrackProjects.add(path)
            trackProjectAsk = st
        }
    }
    val thinkingPref by viewModel.thinkingPreference.collectAsState()
    val terminatedToolDialogState by viewModel.terminatedToolDialog.collectAsState()
    val isConversationsLoading by viewModel.isConversationsLoading.collectAsState()
    val hasReceivedInitialSync by viewModel.hasReceivedInitialSync.collectAsState()
    val isLoadingConversation by viewModel.isLoadingConversation.collectAsState()
    val mcpServers by viewModel.mcpServers.collectAsState()
    val isMcpLoading by viewModel.isMcpLoading.collectAsState()
    val isMcpRefreshing by viewModel.isMcpRefreshing.collectAsState()
    val refreshingMcpServer by viewModel.refreshingMcpServer.collectAsState()
    val mcpErrorMessage by viewModel.mcpErrorMessage.collectAsState()
    val mcpStatusMessage by viewModel.mcpStatusMessage.collectAsState()

    val availableCascadePlugins by viewModel.availableCascadePlugins.collectAsState()
    val isCascadePluginsLoading by viewModel.isCascadePluginsLoading.collectAsState()
    val installingCascadePluginId by viewModel.installingCascadePluginId.collectAsState()

    val allSkills by viewModel.allSkills.collectAsState()
    val isSkillsLoading by viewModel.isSkillsLoading.collectAsState()
    val skillsFilterScope by viewModel.skillsFilterScope.collectAsState()

    val installedPlugins by viewModel.installedPlugins.collectAsState()
    val isInstalledPluginsLoading by viewModel.isInstalledPluginsLoading.collectAsState()

    val googlePluginsCatalog by viewModel.googlePluginsCatalog.collectAsState()
    val isGooglePluginsLoading by viewModel.isGooglePluginsLoading.collectAsState()
    val installingGooglePluginId by viewModel.installingGooglePluginId.collectAsState()
    val deletingPluginId by viewModel.deletingPluginId.collectAsState()

    val pluginActionStatusMessage by viewModel.pluginActionStatusMessage.collectAsState()
    val pluginActionErrorMessage by viewModel.pluginActionErrorMessage.collectAsState()

    var allSlashCommands by remember { mutableStateOf(com.example.gemini.data.remote.SlashCommandsCache.getCachedSync()) }
    // Claude's live command list belongs to a Claude chat only: it used to be offered in every chat.
    val effectiveSlashCommands = if (isClaudeChat) claudeSlashCommands else emptyList()
    // The harness's skills wait as folders on disk, so the menu can list them without starting anything.
    val dshSkills = remember(isDshChat) {
        if (isDshChat) com.example.gemini.data.agent.dsh.DshSkills.list(context) else emptyList()
    }

    LaunchedEffect(agyHubUrl, systemConnectionState) {
        if (systemConnectionState.isHubOnline) {
            val fetched = com.example.gemini.data.remote.SlashCommandsCache.getCommands(agyHubUrl)
            if (fetched.isNotEmpty()) {
                allSlashCommands = fetched
            }
            val curId = currentConv?.id
            val isExisting = currentConv != null && currentConv?.title != "New Chat" && conversations.any { it.id == currentConv?.id }
            if (!curId.isNullOrBlank() && curId != "new" && isExisting && messages.isEmpty()) {
                viewModel.startPersistentStream(curId)
            }
        }
    }

    // Granular block-level feed item expansion from pre-warmed background cache (0ms UI thread work)
    // model ids → display names for the "Switched to …" dividers (Claude: resolved ids; Antigravity: enum names)
    val claudeModelInfos by claudeBackend.modelInfos.collectAsState()
    val modelNameOf: (String) -> String = remember(isClaudeChat, claudeModelInfos, availableModels) {
        { id ->
            if (isClaudeChat) {
                (claudeModelInfos.firstOrNull { it.resolvedModel == id && it.value != "default" } ?: claudeModelInfos.firstOrNull { it.value == id })
                    ?.displayName?.takeIf { it.isNotBlank() } ?: id.removePrefix("claude-")
            } else {
                availableModels.firstOrNull { it.id == id || it.key == id }?.displayName ?: id
            }
        }
    }
    val feedItems = remember(messages, selectedModelId, chatDividersEnabled, modelNameOf) {
        ChatFeedCache.buildFeedItems(context, messages, selectedModelId, dividers = chatDividersEnabled, modelName = modelNameOf)
    }

    // Fresh LazyListState per conversation — restores saved position if returning, or initializes directly at bottom
    val convKey = currentConv?.id ?: "empty"
    val hasFeedItems = feedItems.isNotEmpty()
    val initialSavedPos = remember(convKey) { ConversationScrollCache.get(convKey) }
    val listState = remember(convKey, hasFeedItems) {
        val savedPos = ConversationScrollCache.get(convKey)
        if (savedPos != null) {
            LazyListState(
                firstVisibleItemIndex = savedPos.index.coerceIn(0, maxOf(0, feedItems.size)),
                firstVisibleItemScrollOffset = savedPos.offset
            )
        } else {
            val initialIdx = if (feedItems.isNotEmpty()) feedItems.size else 0
            LazyListState(firstVisibleItemIndex = initialIdx)
        }
    }

    // Determine whether user is scrolled near the bottom (within the last item)
    val isAtBottom by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems <= 1) true
            else {
                val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
                if (lastVisibleItem == null) false
                else {
                    lastVisibleItem.index >= totalItems - 2
                }
            }
        }
    }

    val isAtTop by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }

    var scrollDirection by remember { mutableStateOf(ScrollDirection.DOWN) }
    var showScrollButton by remember { mutableStateOf(false) }
    var shouldAutoScroll by remember(convKey) { mutableStateOf(initialSavedPos?.isNearBottom ?: true) }
    var isUserDragging by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val imeInsets = WindowInsets.imeAnimationTarget
    var isKeyboardAnimating by remember { mutableStateOf(false) }

    val focusCoordinator = com.example.gemini.ui.components.LocalAppFocusCoordinator.current
    val chatInputFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }

    DisposableEffect(focusCoordinator) {
        focusCoordinator.registerScreen(
            mode = com.example.gemini.AppViewMode.CHAT,
            onRequestFocus = {
                try {
                    chatInputFocusRequester.requestFocus()
                } catch (_: Exception) {}
            },
            onClearFocus = {
                focusManager.clearFocus(force = true)
            }
        )
        onDispose {
            focusCoordinator.unregisterScreen(com.example.gemini.AppViewMode.CHAT)
        }
    }

    val emptyScrollState = rememberScrollState()

    // Track user drag interactions so programmatic scrolling never turns off shouldAutoScroll
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    isUserDragging = true
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    isUserDragging = false
                }
            }
        }
    }

    // Synchronized Chat & Keyboard movement:
    // When keyboard rises, scroll list / empty state up in lockstep with the rising input bar so messages and recent workspaces stay visible.
    // When it hides, undo exactly the amount this screen scrolled for it: the input bar's ime padding already expands the
    // layout back, so keeping the extra offset leaves the chat shifted up and the next auto-scroll snaps it down — the
    // jump the model sheet triggers, because opening it closes the keyboard.
    var imeScrollCompensation by remember { mutableStateOf(0f) }
    LaunchedEffect(imeInsets, density, listState, emptyScrollState) {
        var previousIme = imeInsets.getBottom(density)

        snapshotFlow { imeInsets.getBottom(density) }
            .collect { currentIme ->
                val delta = currentIme - previousIme
                if (delta > 0) {
                    isKeyboardAnimating = true
                    if (feedItems.isNotEmpty()) {
                        // Messages list: scroll up
                        listState.scrollBy(delta.toFloat())
                    } else {
                        // Empty state in new chat: scroll up so recent workspaces remain visible
                        emptyScrollState.scrollBy(delta.toFloat())
                    }
                    imeScrollCompensation += delta.toFloat()
                } else if (delta < 0) {
                    // Keyboard closing: give back only what we added, so a user's own drags stay where they left them.
                    val undo = minOf(-delta.toFloat(), imeScrollCompensation)
                    if (undo > 0f) {
                        if (feedItems.isNotEmpty()) {
                            listState.scrollBy(-undo)
                        } else {
                            emptyScrollState.scrollBy(-undo)
                        }
                        imeScrollCompensation -= undo
                    }
                }
                if (currentIme == 0) {
                    isKeyboardAnimating = false
                    imeScrollCompensation = 0f
                    if (feedItems.isEmpty()) {
                        emptyScrollState.scrollTo(0)
                    }
                }
                previousIme = currentIme
            }
    }

    // Decoupled asynchronous scroll observer - only user drags can change autoscroll state
    LaunchedEffect(listState) {
        var prevIdx = listState.firstVisibleItemIndex
        var prevOff = listState.firstVisibleItemScrollOffset

        snapshotFlow {
            Triple(listState.isScrollInProgress, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }.collect { (isScrolling, currentIndex, currentOffset) ->
            if (isScrolling && !isKeyboardAnimating) {
                showScrollButton = true
                val newDir = if (currentIndex < prevIdx || (currentIndex == prevIdx && currentOffset < prevOff)) {
                    ScrollDirection.UP
                } else if (currentIndex > prevIdx || (currentIndex == prevIdx && currentOffset > prevOff)) {
                    ScrollDirection.DOWN
                } else null

                if (newDir != null && newDir != scrollDirection) {
                    scrollDirection = newDir
                }
                // ONLY disable auto-scroll if the USER is actively dragging/swiping upwards
                if (isUserDragging && newDir == ScrollDirection.UP) {
                    shouldAutoScroll = false
                }
                prevIdx = currentIndex
                prevOff = currentOffset
            }
        }
    }

    // Re-enable auto-scroll whenever the user scrolls back to the bottom
    LaunchedEffect(isAtBottom) {
        if (isAtBottom) {
            shouldAutoScroll = true
        }
    }

    // Hide scroll button after scroll stops
    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress && showScrollButton) {
            delay(4000)
            showScrollButton = false
        }
    }

    DisposableEffect(convKey) {
        onDispose {
            if (convKey != "empty" && feedItems.isNotEmpty()) {
                ConversationScrollCache.save(convKey, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, isAtBottom)
            }
        }
    }



    var userSentMessageTrigger by remember { mutableStateOf(0) }

    val isDarkTheme = com.example.gemini.theme.isAppInDarkTheme()

    // Background prewarm to ensure zero UI-thread lag during scroll (recent window of 12 messages)
    LaunchedEffect(messages.size, isDarkTheme) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            ChatFeedCache.prewarm(messages, windowSize = 12, isDark = isDarkTheme)
        }
    }


    // Scroll to bottom when user explicitly sends a message (instant)
    LaunchedEffect(userSentMessageTrigger) {
        if (userSentMessageTrigger > 0 && feedItems.isNotEmpty()) {
            shouldAutoScroll = true
            listState.scrollToItem(feedItems.size)
        }
    }

    // Smart auto-scroll during streaming & tool execution: follows live stream and tool calls smoothly without getting stuck
    val lastMsg = messages.lastOrNull()
    val lastToolCalls = lastMsg?.toolCalls.orEmpty()
    val isRunningOrStreaming = isActivelyRunning || (lastMsg?.isStreaming == true)

    // The end of a turn is one step: the working row stays until the reply's footer (tokens, actions) exists, then
    // the two cross-fade in place while the end of the chat stays pinned (no animated scroll afterwards)
    val lastIsAssistantWithText = lastMsg?.role == com.example.gemini.domain.model.MessageRole.ASSISTANT && lastMsg.content.isNotEmpty()
    val footerShown = feedItems.lastOrNull() is ChatFeedItem.AssistantFooter
    var tailFinishing by remember(convKey) { mutableStateOf(false) }
    var wasRunning by remember(convKey) { mutableStateOf(isRunningOrStreaming) }
    LaunchedEffect(convKey, isRunningOrStreaming) {
        val finished = wasRunning && !isRunningOrStreaming
        wasRunning = isRunningOrStreaming
        if (!finished) {
            tailFinishing = false
            return@LaunchedEffect
        }
        tailFinishing = true
        delay(1_000) // safety: never hold the end longer than this
        tailFinishing = false
    }
    LaunchedEffect(tailFinishing, footerShown, lastIsAssistantWithText) {
        if (tailFinishing && (footerShown || !lastIsAssistantWithText)) {
            // keep pinning for the frames in which the footer is laid out and fades in
            delay(300)
            tailFinishing = false
        }
    }
    val holdingTail = tailFinishing && lastIsAssistantWithText && !footerShown

    // Applied in the same layout pass as the new content (not a frame later), so the end of the chat (the working
    // row) never drops below the screen while the reply grows: the output grows above it
    val followTail = feedItems.isNotEmpty() && (isRunningOrStreaming || tailFinishing) && shouldAutoScroll && !isUserDragging
    if (followTail) {
        SideEffect { listState.requestScrollToItem(feedItems.size) }
    }

    // The Claude Code-style working row: under the reply for as long as the agent works, but not while it waits for
    // the user (an approval or a question)
    val waitingForUser = (isClaudeChat && claudePending.isNotEmpty()) || (isOpenCodeChat && openCodePending.isNotEmpty()) ||
        (isDshChat && dshPending.isNotEmpty()) ||
        lastToolCalls.any { it.status == "PENDING_APPROVAL" || it.status == "AWAITING_CHOICE" }
    val showWorkingRow = workingAnimationEnabled && (isRunningOrStreaming || holdingTail) && !waitingForUser && !footerShown

    val currentModel = when {
        isClaudeChat -> claudeModelList.find { it.id == selectedModelId } ?: AiModel(
            id = selectedModelId.ifBlank { "default" },
            displayName = when {
                claudeModelsRefreshing -> stringResource(R.string.chat_loading_models)
                claudeModelsError != null -> stringResource(R.string.chat_models_unavailable)
                else -> stringResource(R.string.chat_choose_model)
            },
            family = com.example.gemini.domain.model.ModelFamily.CLAUDE
        )
        isOpenCodeChat -> enabledModels.find { it.id == selectedModelId } ?: AiModel(
            id = selectedModelId.ifBlank { "default" },
            displayName = when {
                isRefreshingModels -> stringResource(R.string.chat_loading_models)
                openCodeModelsError != null -> stringResource(R.string.chat_no_models)
                selectedModelId.isNotBlank() -> selectedModelId.substringAfter('/')
                else -> stringResource(R.string.chat_choose_model)
            }
        )
        isHermesChat -> {
            // the pill shows the picked model: a preset id, "@provider/model"
            // for a custom provider, or what Hermes is actually running
            val data = hermesModels
            val label = when {
                hermesSelectedProviderId.isNotBlank() -> "@${hermesSelectedProviderId}/${hermesSelectedModelId}"
                hermesSelectedModelId.isNotBlank() -> hermesSelectedModelId
                data?.currentModel?.isNotBlank() == true -> data.currentModel
                hermesModelsRefreshing -> stringResource(R.string.chat_loading_models)
                else -> stringResource(R.string.chat_choose_model)
            }
            AiModel(id = hermesSelectedModelId.ifBlank { "hermes-default" }, displayName = label)
        }
        else -> AiModel.findInList(availableModels, selectedModelId, preferredModelName)
    }
    val currentQuota = quotas.find { it.modelId == selectedModelId }

    val activeChatProject by TermuxDaemonManager.activeProject.collectAsState()
    val usedProjects by TermuxDaemonManager.projects.collectAsState()
    var showProjectDropdown by remember { mutableStateOf(false) }
    var chatProjectFiles by remember { mutableStateOf<List<com.example.gemini.data.daemon.FileNode>>(emptyList()) }

    LaunchedEffect(Unit) {
        TermuxDaemonManager.loadProjects(conversations)
    }

    LaunchedEffect(Unit) {
        TermuxDaemonManager.serverReconnectedEvent.collect {
            TermuxDaemonManager.loadProjects(conversations)
        }
    }

    LaunchedEffect(activeChatProject) {
        if (activeChatProject != null) {
            scope.launch {
                val tree = IdeApiClient.getFileTree(activeChatProject?.path)
                chatProjectFiles = flattenFileNodes(tree)
            }
        }
    }

    var activeMarkdownDoc by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activeFileDetailsPath by remember { mutableStateOf<String?>(null) }

    val conversationBackStack = rememberSaveable(
        saver = androidx.compose.runtime.saveable.listSaver(
            save = { it.toList() },
            restore = { mutableStateListOf<String>().apply { addAll(it) } }
        )
    ) {
        mutableStateListOf<String>()
    }

    val navigateBackConversation: () -> Unit = {
        while (conversationBackStack.isNotEmpty()) {
            val prevId = conversationBackStack.removeAt(conversationBackStack.lastIndex)
            if (conversations.isEmpty() || conversations.any { it.id.equals(prevId, ignoreCase = true) }) {
                val currentId = currentConv?.id
                if (!currentId.isNullOrBlank() && feedItems.isNotEmpty()) {
                    ConversationScrollCache.save(currentId, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, isAtBottom)
                }
                viewModel.selectConversation(prevId)
                break
            }
        }
    }

    BackHandler(enabled = showArtifactsDrawer) {
        showArtifactsDrawer = false
    }

    BackHandler(enabled = conversationBackStack.isNotEmpty() && !drawerState.isOpen && drawerState.targetValue != DrawerValue.Open && !showArtifactsDrawer) {
        navigateBackConversation()
    }

    val currentUriHandler = androidx.compose.ui.platform.LocalUriHandler.current

    val fileLinkHandler = remember(scope, conversations, currentConv?.id, listState, feedItems.size, isAtBottom) {
        FileLinkHandler(
            onOpenFile = { rawUrl ->
                try {
                    val decoded = try { java.net.URLDecoder.decode(rawUrl, "UTF-8") } catch (_: Exception) { rawUrl }
                    val cleanPath = decoded.removePrefix("file://").substringBefore("#")
                    val isMd = cleanPath.endsWith(".md", ignoreCase = true) || cleanPath.endsWith(".markdown", ignoreCase = true)
                    if (isMd) {
                        scope.launch {
                            val content = try {
                                val f = File(cleanPath)
                                if (f.exists()) f.readText() else (IdeApiClient.readFile(cleanPath) ?: "")
                            } catch (e: Exception) {
                                IdeApiClient.readFile(cleanPath) ?: ""
                            }
                            activeMarkdownDoc = cleanPath to content
                        }
                    } else {
                        scope.launch {
                            val content = TermuxDaemonManager.readEditorText(File(cleanPath))
                                ?: (IdeApiClient.readFile(cleanPath) ?: "")
                            val fileName = File(cleanPath).name.ifBlank { context.getString(R.string.chat_file) }
                            TermuxDaemonManager.openOrSelectTab(cleanPath, fileName, content)
                            onNavigateToIde()
                        }
                    }
                } catch (e: Exception) {
                    Log.e("ChatScreen", "Error opening file link $rawUrl", e)
                }
            },
            onShowDetails = { rawUrl ->
                val decoded = try { java.net.URLDecoder.decode(rawUrl, "UTF-8") } catch (_: Exception) { rawUrl }
                val cleanPath = decoded.removePrefix("file://").substringBefore("#")
                activeFileDetailsPath = cleanPath
            },
            onOpenConversation = { convId ->
                val cleanId = convId.trim()
                val target = conversations.find { it.id.equals(cleanId, ignoreCase = true) }
                if (target != null) {
                    val currentId = currentConv?.id
                    if (!currentId.isNullOrBlank() && !currentId.equals(target.id, ignoreCase = true)) {
                        if (feedItems.isNotEmpty()) {
                            ConversationScrollCache.save(currentId, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, isAtBottom)
                        }
                        conversationBackStack.add(currentId)
                    }
                    viewModel.selectConversation(target.id)
                    if (drawerState.isOpen) {
                        scope.launch { drawerState.close() }
                    }
                } else {
                    android.widget.Toast.makeText(context, context.getString(R.string.chat_conversation_missing), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    LaunchedEffect(fileLinkHandler) {
        com.example.gemini.ui.components.ActiveFileLinkHandlerHolder.current = fileLinkHandler
    }

    val safeUriHandler = remember(currentUriHandler, fileLinkHandler) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                if (uri.startsWith("file://", ignoreCase = true) || uri.startsWith("/")) {
                    fileLinkHandler.onOpenFile(uri)
                } else if (uri.startsWith("conversation://", ignoreCase = true)) {
                    val convId = uri.removePrefix("conversation://").substringBefore("#").substringBefore("/").trim()
                    fileLinkHandler.onOpenConversation(convId)
                } else {
                    try {
                        currentUriHandler.openUri(uri)
                    } catch (e: Exception) {
                        Log.e("ChatScreen", "Failed to open external URI: $uri", e)
                    }
                }
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }

    CompositionLocalProvider(
        LocalFileLinkHandler provides fileLinkHandler,
        androidx.compose.ui.platform.LocalUriHandler provides safeUriHandler,
        com.example.gemini.ui.components.LocalSnackbarHostState provides snackbarHostState
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ModalNavigationDrawer(
                drawerState = drawerState,
        drawerContent = {
            ChatHistoryDrawer(
                conversations = conversations,
                currentConversationId = currentConv?.id,
                activeInstances = activeInstances,
                isLoading = isConversationsLoading,
                hasReceivedInitialSync = hasReceivedInitialSync,
                systemConnectionState = systemConnectionState,
                errorMessage = conversationError,
                isStreaming = isActivelyRunning,
                groupByWorkspace = groupChatsByWorkspace,
                onToggleGroupByWorkspace = { viewModel.setGroupChatsByWorkspace(it) },
                onRetry = { viewModel.retryConnections() },
                isOpen = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open,
                onSelectConversation = { id ->
                    Log.d("CHAT_OPEN_DEBUG", "🎯 [ChatScreen] User selected conversation: id=$id")
                    val currentId = currentConv?.id
                    if (!currentId.isNullOrBlank() && feedItems.isNotEmpty()) {
                        ConversationScrollCache.save(currentId, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, isAtBottom)
                    }
                    conversationBackStack.clear()
                    viewModel.selectConversation(id)
                    scope.launch { drawerState.close() }
                },
                onNewChat = {
                    val currentId = currentConv?.id
                    if (!currentId.isNullOrBlank() && feedItems.isNotEmpty()) {
                        ConversationScrollCache.save(currentId, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, isAtBottom)
                    }
                    conversationBackStack.clear()
                    viewModel.startNewChat()
                    scope.launch { drawerState.close() }
                },
                onRenameConversation = { id, title -> viewModel.renameConversation(id, title) },
                onDeleteConversation = { id ->
                    ConversationScrollCache.clear(id)
                    conversationBackStack.removeAll { it.equals(id, ignoreCase = true) }
                    viewModel.deleteConversation(id)
                },
                onForkConversation = { id ->
                    conversationBackStack.clear()
                    viewModel.forkConversation(id)
                    scope.launch { drawerState.close() }
                },
                onTerminateInstance = { id ->
                    viewModel.terminateInstance(id)
                },
                onSearchQueryChange = { query ->
                    viewModel.searchConversations(query)
                },
                authInfo = agyAuthInfo,
                isAuthBusy = isAuthBusy,
                onLogin = {
                    viewModel.loginToAgyHub(force = true)
                },
                onLogout = {
                    viewModel.logoutFromAgyHub()
                },
                onCheckAuth = {
                    viewModel.checkAgyAuthStatus(userInitiated = true)
                },
                onCancelLogin = {
                    viewModel.cancelAgyLogin()
                },
                onOpenSettings = {
                    showSettingsDialog = true
                    scope.launch { drawerState.close() }
                },
                onOpenThemes = { showThemePanel = !showThemePanel },
                agyEnabled = com.example.gemini.domain.model.AgentKind.AGY in enabledAgents,
                accountsButton = {
                    com.example.gemini.ui.agents.AccountsButton(
                        agy = agyEntry,
                        claude = claudeEntry,
                        agyAuth = agyAuthInfo,
                        claudeStatus = claudeStatus,
                        openCode = openCodeEntry,
                        dsh = dshEntry,
                        onClick = {
                            showAccountsDialog = true
                            viewModel.refreshAgyAccounts()
                        }
                    )
                },
                claudeActions = remember(viewModel) {
                    com.example.gemini.ui.drawer.ClaudeDrawerActions(
                        loadMessages = { id ->
                            if (viewModel.openCodeBackend.conversations.value.any { it.id == id }) viewModel.loadOpenCodeMessages(id)
                            else viewModel.loadClaudeMessages(id)
                        },
                        rename = { id, title -> viewModel.renameConversation(id, title) },
                        restart = { id, onDone -> viewModel.claudeBackend.restartChat(id, onDone) }
                    )
                },
                enabledAgents = enabledAgents,
                onContinueConversation = { source, target ->
                    viewModel.continueConversationIn(source, target)
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        if (pendingLoginUrl != null) {
            val targetUrl = pendingLoginUrl!!
            val remoteSignIn = AuthPreferences.currentRemoteMode
            var pastedCallback by remember(targetUrl) { mutableStateOf("") }
            var callbackStatus by remember(targetUrl) { mutableStateOf<String?>(null) }
            var callbackOutcome by remember(targetUrl) { mutableStateOf(ToolOutcome.Unknown) }
            var callbackBusy by remember(targetUrl) { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { viewModel.clearPendingLoginUrl() },
                title = {
                    Text(
                        text = stringResource(R.string.chat_sign_in_browser),
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Column {
                        Text(
                            text = stringResource(R.string.chat_agy_auth_required),
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        if (!remoteSignIn) {
                            Text(
                                text = stringResource(R.string.chat_open_browser_question),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.chat_remote_signin_steps),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = pastedCallback,
                                onValueChange = { pastedCallback = it; callbackStatus = null; callbackOutcome = ToolOutcome.Unknown },
                                label = { Text(stringResource(R.string.chat_callback_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            callbackStatus?.let {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = it,
                                    fontSize = 12.sp,
                                    color = if (callbackOutcome == ToolOutcome.Success) Color(0xFF22C55E) else Color.Red
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (remoteSignIn) {
                            Button(
                                onClick = {
                                    callbackBusy = true
                                    callbackStatus = context.getString(R.string.chat_sending_callback)
                                    callbackOutcome = ToolOutcome.Unknown
                                    viewModel.forwardLoginCallback(pastedCallback) { result ->
                                        callbackBusy = false
                                        result.fold(
                                            {
                                                callbackStatus = context.getString(R.string.chat_callback_sent)
                                                callbackOutcome = ToolOutcome.Success
                                                viewModel.clearPendingLoginUrl()
                                            },
                                            { callbackStatus = context.getString(R.string.chat_callback_error, it.message); callbackOutcome = ToolOutcome.Failure }
                                        )
                                    }
                                },
                                enabled = pastedCallback.isNotBlank() && !callbackBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                            ) {
                                Text(stringResource(R.string.chat_finish), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = {
                                ExternalLinks.open(context, targetUrl, LinkOrigin.ServerContent)
                                // a remote sign-in stays open for the paste step
                                if (!remoteSignIn) viewModel.clearPendingLoginUrl()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                        ) {
                            Text(stringResource(R.string.chat_open_browser), fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.clearPendingLoginUrl() }) {
                        Text(stringResource(R.string.chat_cancel))
                    }
                }
            )
        }
        agyLoginIssue?.let { issue ->
            AlertDialog(
                onDismissRequest = { viewModel.clearAgyLoginIssue() },
                title = {
                    Text(
                        text = stringResource(R.string.chat_verify_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Text(
                        text = issue.message,
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            ExternalLinks.open(context, issue.verificationUrl, LinkOrigin.ServerContent)
                            viewModel.clearAgyLoginIssue()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
                    ) {
                        Text(stringResource(R.string.chat_verify_account), fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.clearAgyLoginIssue() }) {
                        Text(stringResource(R.string.chat_cancel))
                    }
                }
            )
        }
        Scaffold(
            snackbarHost = {},
            topBar = {
                TopAppBar(
                    title = {
                        val displayedChatTitle = remember(currentConv?.title, conversations, currentConv?.id) {
                            val fromList = conversations.firstOrNull { it.id == currentConv?.id }
                            val listTitle = fromList?.title?.takeIf {
                                it.isNotBlank() && it != "New Chat" && it != "Conversation"
                            }
                            val activeTitle = currentConv?.title?.takeIf {
                                it.isNotBlank() && it != "New Chat" && it != "Conversation"
                            }
                            listTitle ?: activeTitle ?: currentConv?.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.chat_agy_chat)
                        }

                        Column {
                            Text(
                                text = displayedChatTitle,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val isChatStarted = messages.isNotEmpty()
                                val displayedProjectName = remember(currentConv?.workspaceUri, isChatStarted) {
                                    val convUri = currentConv?.workspaceUri
                                    if (!convUri.isNullOrBlank()) {
                                        val clean = convUri.removePrefix("file://").trimEnd('/')
                                        File(clean).name.ifBlank { context.getString(R.string.chat_workspace) }
                                    } else {
                                        if (isChatStarted) context.getString(R.string.chat_outside_project) else context.getString(R.string.chat_select_project)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isChatStarted) 0.4f else 0.6f),
                                    modifier = if (isChatStarted) Modifier else Modifier.clickable {
                                        showProjectPickerDialog = true
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = null,
                                            modifier = Modifier.size(11.dp),
                                            tint = if (isChatStarted) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = displayedProjectName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 11.sp,
                                            color = if (isChatStarted) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (!isChatStarted) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowDropDown,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        if (conversationBackStack.isNotEmpty()) {
                            IconButton(onClick = navigateBackConversation) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.chat_back),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        } else {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = stringResource(R.string.chat_open_drawer),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    },
                    actions = {
                        if (isInFloatingWindow) {
                            IconButton(onClick = onMinimizeWindow) {
                                Icon(
                                    imageVector = Icons.Default.Remove,
                                    contentDescription = stringResource(R.string.chat_minimize_bubble),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                )
                            }
                            IconButton(onClick = onOpenFullScreen) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = stringResource(R.string.chat_full_screen),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                )
                            }
                        }
                        if (isLocalToolsInstalled || AuthPreferences.currentRemoteMode || com.example.gemini.data.local.LocalEnvironmentManager.isInstalled(context) || systemConnectionState.status != com.example.gemini.data.remote.SystemStatus.OFFLINE) {
                            // upper half Antigravity, lower half Claude Code (one solid dot when they agree)
                            com.example.gemini.ui.agents.AgentStatusIndicator(
                                entries = agentEntries,
                                onOpenServerLogs = { showLocalServerOutputDialog = true },
                                onRestartServer = { com.example.gemini.data.local.LocalServerManager.restartServer(context) }
                            )
                        }
                        IconButton(onClick = onNavigateToBrowser) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = stringResource(R.string.chat_browser_preview),
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                            )
                        }
                        IconButton(onClick = {
                            if (useSshTerminal || AuthPreferences.currentRemoteMode || (isLocalToolsInstalled && isLocalToolsEnabled)) {
                                onNavigateToTerminal()
                            } else if (isLocalToolsInstalled) {
                                viewModel.setLocalToolsEnabled(true)
                                onNavigateToTerminal()
                            } else {
                                showLocalToolsInstallDialog = true
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.Terminal,
                                contentDescription = stringResource(R.string.chat_terminal),
                                tint = if (useSshTerminal || AuthPreferences.currentRemoteMode || (isLocalToolsInstalled && isLocalToolsEnabled)) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                            )
                        }
                        IconButton(onClick = onNavigateToIde) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = stringResource(R.string.chat_code_editor),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (isDevModeEnabled) {
                            IconButton(onClick = { showChatTelemetryDialog = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.Analytics,
                                    contentDescription = stringResource(R.string.chat_telemetry),
                                    tint = ClaudeTerracotta
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.statusBars
        ) { paddingValues ->
            // Synchronized container that moves seamlessly with the IME keyboard
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.imeAnimationTarget)
            ) {
                val inputDensity = LocalDensity.current
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            // The messages box ends where the input area starts. Y only: hidden pages move sideways.
                            val bottomY = coords.localToRoot(Offset(0f, coords.size.height.toFloat())).y
                            onBottomAreaTopChanged(bottomY - with(inputDensity) { 50.dp.toPx() })
                        }
                        .chatWallpaper()
                ) {
                    val sysStatus = systemConnectionState.status
                    val isServerInitializing = sysStatus == com.example.gemini.data.remote.SystemStatus.STARTING || sysStatus == com.example.gemini.data.remote.SystemStatus.ACQUIRING_CSRF || (sysStatus == com.example.gemini.data.remote.SystemStatus.OFFLINE && isInitialGracePeriod)
                    val isServerStopped = sysStatus == com.example.gemini.data.remote.SystemStatus.OFFLINE && !isInitialGracePeriod
                    val isExistingConversation = currentConv != null && currentConv?.title != "New Chat" && conversations.any { it.id == currentConv?.id }
                    val isExistingChat = messages.isEmpty() && isExistingConversation && isLoadingConversation
                    Log.d("CHAT_OPEN_DEBUG", "🖥️ [ChatScreen Render] convId=${currentConv?.id}, title='${currentConv?.title}', isLoading=$isLoadingConversation, isExisting=$isExistingChat, msgCount=${messages.size}, error=$conversationError, isServerStopped=$isServerStopped")

                    if (isAgyChat && isServerStopped && messages.isEmpty()) {
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val minHeight = maxHeight
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(emptyScrollState)
                                    .heightIn(min = minHeight)
                                    .padding(horizontal = 24.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                if (isFreshNewChat) {
                                    com.example.gemini.ui.components.AgentPicker(
                                        selected = currentConv?.agent ?: newChatAgent,
                                        onSelect = { viewModel.setNewChatAgent(it) },
                                        modifier = Modifier.padding(bottom = 20.dp),
                                        agents = enabledAgents,
                                        statusColors = agentEntries.associate { it.agent to it.color }
                                    )
                                }
                                com.example.gemini.ui.components.ServerStoppedPromptCard()
                            }
                        }
                    } else if (isAgyChat && isServerInitializing && messages.isEmpty()) {
                        if (isFreshNewChat && enabledAgents.size > 1) {
                            // a new chat keeps its agent picker while Antigravity starts (Claude can be picked and used
                            // meanwhile); before, the whole view was replaced and the picker vanished until the hub was up
                            BoxWithConstraints(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                val minHeight = maxHeight
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(emptyScrollState)
                                        .heightIn(min = minHeight)
                                        .padding(horizontal = 24.dp, vertical = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    com.example.gemini.ui.components.AgentPicker(
                                        selected = currentConv?.agent ?: newChatAgent,
                                        onSelect = { viewModel.setNewChatAgent(it) },
                                        modifier = Modifier.padding(bottom = 20.dp),
                                        agents = enabledAgents,
                                        statusColors = agentEntries.associate { it.agent to it.color }
                                    )
                                    com.example.gemini.ui.components.EngineWarmingUpView()
                                }
                            }
                        } else {
                            com.example.gemini.ui.components.EngineWarmingUpView()
                        }
                    } else if (!conversationError.isNullOrBlank() && messages.isEmpty() && (isExistingConversation || currentConv != null)) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.chat_load_chat_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            SelectionContainer {
                                Text(
                                    text = conversationError ?: stringResource(R.string.chat_load_chat_error),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.9f),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    val convId = currentConv?.id
                                    if (!convId.isNullOrBlank()) {
                                        viewModel.selectConversation(convId)
                                    } else {
                                        viewModel.retryConnections()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.chat_retry), fontSize = 13.5.sp)
                            }
                        }
                    } else if (isExistingChat) {
                        com.example.gemini.ui.components.ConversationLoadingSkeleton()
                    } else if (messages.isEmpty()) {
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val minHeight = maxHeight
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(emptyScrollState)
                                    .heightIn(min = minHeight)
                                    .padding(horizontal = 24.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                if (isFreshNewChat) {
                                    com.example.gemini.ui.components.AgentPicker(
                                        selected = currentConv?.agent ?: newChatAgent,
                                        onSelect = { viewModel.setNewChatAgent(it) },
                                        modifier = Modifier.padding(bottom = 20.dp),
                                        agents = enabledAgents,
                                        statusColors = agentEntries.associate { it.agent to it.color }
                                    )
                                }

                                if (!isNetworkConnected) {
                                    com.example.gemini.ui.components.NewChatOfflinePromptCard(
                                        modifier = Modifier.padding(bottom = 20.dp)
                                    )
                                }

                                if (isClaudeChat && claudeChatState != com.example.gemini.data.agent.claude.ClaudeStatus.READY) {
                                    com.example.gemini.ui.claude.ClaudeStatusPrompt(
                                        state = claudeChatState,
                                        error = claudeStatusError,
                                        onSignIn = { showClaudeLogin = true },
                                        onSetup = openClaudeSetup,
                                        onRestartServer = { com.example.gemini.data.local.LocalServerManager.restartServer(context) },
                                        onRetry = { viewModel.claudeAccount.refreshStatus() },
                                        onServerLogs = { showLocalServerOutputDialog = true },
                                        serverStarting = serverRestarting
                                    )
                                } else if (isOpenCodeChat && openCodeState != com.example.gemini.data.agent.opencode.OpenCodeState.READY) {
                                    com.example.gemini.ui.agents.AgentSetupPrompt(
                                        agent = com.example.gemini.domain.model.AgentKind.OPENCODE,
                                        title = when (openCodeState) {
                                            com.example.gemini.data.agent.opencode.OpenCodeState.CHECKING -> stringResource(R.string.chat_opencode_starting)
                                            com.example.gemini.data.agent.opencode.OpenCodeState.NOT_INSTALLED -> stringResource(R.string.chat_opencode_not_installed)
                                            else -> stringResource(R.string.chat_opencode_unavailable)
                                        },
                                        message = if (openCodeState == com.example.gemini.data.agent.opencode.OpenCodeState.CHECKING)
                                            stringResource(R.string.chat_waiting_server)
                                        else openCodeEntry?.detail ?: stringResource(com.example.gemini.ui.agents.openCodeStateLabelRes(openCodeState)),
                                        statusColor = openCodeEntry?.color,
                                        actionLabel = openCodeEntry?.action?.label,
                                        onAction = { openCodeEntry?.action?.onClick?.invoke() },
                                        secondaryLabel = if (openCodeState == com.example.gemini.data.agent.opencode.OpenCodeState.CHECKING) null else stringResource(R.string.chat_server_logs),
                                        onSecondary = { showLocalServerOutputDialog = true }
                                    )
                                } else when (if (isAgyChat) systemConnectionState.status else null) {
                                    com.example.gemini.data.remote.SystemStatus.CHECKING_AUTH -> {
                                        com.example.gemini.ui.components.NewChatCheckingAuthPromptCard()
                                    }
                                    com.example.gemini.data.remote.SystemStatus.UNAUTHENTICATED -> {
                                        if (isNetworkConnected) {
                                            com.example.gemini.ui.components.NewChatSignInPromptCard(
                                                onSignInClick = { viewModel.loginToAgyHub(force = true) }
                                            )
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = stringResource(R.string.chat_greeting),
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = stringResource(R.string.chat_greeting_hint),
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val currentDensity = androidx.compose.ui.platform.LocalDensity.current
                        val appFontScale = com.example.gemini.theme.LocalAppFontScale.current
                        val customDensity = remember(currentDensity, chatFontScale, appFontScale) {
                            androidx.compose.ui.unit.Density(
                                density = currentDensity.density,
                                // The activity's font scale already carries the app text size; take it
                                // back out so chat keeps Android's size × its own slider.
                                fontScale = currentDensity.fontScale / appFontScale.coerceAtLeast(0.5f) * chatFontScale
                            )
                        }

                        // web views of this chat's blocks stay alive while the chat is open; all destroyed when it is left
                        val chatWebViewCache = remember(currentConv?.id) { com.example.gemini.ui.components.ChatWebViewCache(context) }
                        DisposableEffect(chatWebViewCache) { onDispose { chatWebViewCache.close() } }

                        CompositionLocalProvider(
                            androidx.compose.ui.platform.LocalDensity provides customDensity,
                            com.example.gemini.ui.components.LocalQuestionPanelActive provides true,
                            com.example.gemini.ui.components.LocalChatWebViewCache provides chatWebViewCache
                        ) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp)
                                ) {
                                    if (attention.isNotEmpty()) {
                                        item(key = "attention") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        stringResource(R.string.chat_attention, attention.size),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    TextButton(onClick = { viewModel.clearAttention() }) {
                                                        Text(stringResource(R.string.chat_attention_clear), fontSize = 11.sp)
                                                    }
                                                }
                                                attention.takeLast(3).forEach { item ->
                                                    Text(
                                                        "• " + item.agent + ": " + item.text,
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    // The harness records subagent chats as their own sessions; without this
                                    // row the work they did is invisible in the app.
                                    if (isDshChat && dshSubagents.isNotEmpty()) {
                                        item(key = "dsh-subagents") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    stringResource(R.string.chat_dsh_subagents, dshSubagents.size),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                dshSubagents.forEach { child ->
                                                    Text(
                                                        "• " + (child.title ?: child.id.take(8)),
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (isDshChat && dshHasOlder) {
                                        item(key = "dsh-load-older") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                FilledTonalButton(onClick = { viewModel.loadOlderDsh() }) {
                                                    Text(stringResource(R.string.chat_load_older), fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                    items(
                                        items = feedItems,
                                        key = { it.key },
                                        contentType = { it.contentType }
                                    ) { feedItem ->
                                        com.example.gemini.ui.components.WithWebViewSlot(feedItem.key) {
                                        when (feedItem) {
                                        is ChatFeedItem.Summary -> {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                if (feedItem.message.isStreaming) {
                                                    LiveSummarizingCard(
                                                        modelName = summarizingModelName,
                                                        pendingQueuedMessage = pendingQueuedUserMessage
                                                    )
                                                } else {
                                                    ActiveContextSummaryCard(
                                                        summaryText = feedItem.message.content,
                                                        onEditSummary = { viewModel.updateSummaryMessage(feedItem.message.id, it) },
                                                        onDeleteSummary = { viewModel.deleteSummaryMessage(feedItem.message.id) }
                                                    )
                                                }
                                            }
                                        }
                                        is ChatFeedItem.Divider -> com.example.gemini.ui.components.WaveDivider(label = feedItem.label)
                                        is ChatFeedItem.User -> {
                                            val msgIndex = messages.indexOfFirst { it.id == feedItem.message.id }
                                            val willDeleteOutput = msgIndex < messages.lastIndex
                                            UserMessageBubble(
                                                message = feedItem.message,
                                                isLastUserMessage = true,
                                                isDevModeEnabled = isDevModeEnabled,
                                                onEdit = { targetMsg ->
                                                    if (willDeleteOutput) {
                                                        pendingMessageAction = PendingMessageAction(MessageActionType.EDIT, targetMsg)
                                                    } else {
                                                        viewModel.revertAndEditLastUserMessage(targetMsg) { restoredText ->
                                                            val tfv = TextFieldValue(restoredText, selection = TextRange(restoredText.length))
                                                            textFieldValue = tfv
                                                            viewModel.setDraft(activeConversationKey, tfv)
                                                        }
                                                    }
                                                },
                                                onViewRawPayload = { payloadJson ->
                                                    showRawPayloadDialog = payloadJson
                                                },
                                                checkpoint = messageCheckpoints[feedItem.message.id],
                                                onRestoreCheckpoint = { msg ->
                                                    messageCheckpoints[msg.id]?.let { restoreSheetFor = msg to it }
                                                }
                                            )
                                        }
                                        is ChatFeedItem.AssistantThinking -> {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 2.dp)
                                            ) {
                                                ThinkingAccordion(
                                                    thoughtText = feedItem.thoughtText,
                                                    durationMs = feedItem.durationMs,
                                                    isStreaming = feedItem.isStreaming
                                                )
                                            }
                                        }
                                        is ChatFeedItem.AssistantBlock -> {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 2.dp)
                                            ) {
                                                val isTool = feedItem.block is MarkdownBlock.AgentTool
                                                val blockView: @Composable () -> Unit = {
                                                    MarkdownBlockView(
                                                        block = feedItem.block,
                                                        onApproveTool = if (isTool) { { toolCall -> viewModel.approveAndExecuteTerminalTool(toolCall, feedItem.messageId) } } else null,
                                                        onRejectTool = if (isTool) { { toolCall -> if (toolCall.toolType == ToolType.ASK_CHOICE) viewModel.cancelUserChoices(toolCall, feedItem.messageId) else viewModel.rejectTerminalTool(toolCall, feedItem.messageId) } } else null,
                                                        onTerminateTool = if (isTool) { { toolCall -> viewModel.terminateRunningTerminalTool(toolCall, feedItem.messageId) } } else null,
                                                        onSubmitChoices = if (isTool) { { toolCall, responses, summaryPayload -> viewModel.submitUserChoices(toolCall, feedItem.messageId, responses, summaryPayload) } } else null,
                                                        onSkipChoices = if (isTool) { { toolCall, responses -> viewModel.skipUserChoices(toolCall, feedItem.messageId, responses) } } else null
                                                    )
                                                }
                                                // Text is selectable per block: each list item has its own selection container, so a
                                                // selection never outlives the item when it scrolls away (one container spanning many
                                                // items crashed). Interactive blocks (tool cards, web views, media) keep their own gestures.
                                                val selectable = when (feedItem.block) {
                                                    is MarkdownBlock.Paragraph, is MarkdownBlock.Header, is MarkdownBlock.Bullet,
                                                    is MarkdownBlock.Numbered, is MarkdownBlock.Task, is MarkdownBlock.Blockquote,
                                                    is MarkdownBlock.Alert, is MarkdownBlock.Table -> true
                                                    else -> false
                                                }
                                                if (selectable) SelectionContainer { blockView() } else blockView()
                                            }
                                        }
                                        // with the working animation on, the working row below replaces these dots
                                        is ChatFeedItem.AssistantTyping -> if (!workingAnimationEnabled) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                            ) {
                                                ModelTypingIndicator(modelId = feedItem.modelId)
                                            }
                                        }
                                        is ChatFeedItem.AssistantFooter -> {
                                            AssistantMessageFooter(
                                                message = feedItem.message,
                                                // fades in where the working row fades out (no pop-in at the end of a turn)
                                                modifier = Modifier.animateItem(fadeInSpec = tween(220), placementSpec = null, fadeOutSpec = null),
                                                isDevModeEnabled = isDevModeEnabled,
                                                onRetry = { targetMsg ->
                                                    viewModel.retryMessage(targetMsg.id)
                                                    userSentMessageTrigger++
                                                },
                                                onViewRawPayload = { payloadJson ->
                                                    showRawPayloadDialog = payloadJson
                                                },
                                                onShowArtifacts = { showArtifactsDrawer = true },
                                                artifactsCount = artifacts.size
                                            )
                                        }
                                        is ChatFeedItem.StreamingMessage -> {
                                            MessageBubble(
                                                message = feedItem.message,
                                                modelId = selectedModelId,
                                                isDevModeEnabled = isDevModeEnabled,
                                                onApproveTool = { toolCall, msgId ->
                                                    viewModel.approveAndExecuteTerminalTool(toolCall, msgId)
                                                },
                                                onRejectTool = { toolCall, msgId ->
                                                    if (toolCall.toolType == ToolType.ASK_CHOICE) {
                                                        viewModel.cancelUserChoices(toolCall, msgId)
                                                    } else {
                                                        viewModel.rejectTerminalTool(toolCall, msgId)
                                                    }
                                                },
                                                onTerminateTool = { toolCall, msgId ->
                                                    viewModel.terminateRunningTerminalTool(toolCall, msgId)
                                                },
                                                onSubmitChoices = { toolCall, msgId, responses, summaryPayload ->
                                                    viewModel.submitUserChoices(toolCall, msgId, responses, summaryPayload)
                                                },
                                                onSkipChoices = { toolCall, msgId, responses ->
                                                    viewModel.skipUserChoices(toolCall, msgId, responses)
                                                },
                                                summarizingModelName = summarizingModelName,
                                                pendingQueuedUserMessage = pendingQueuedUserMessage,
                                                onShowArtifacts = { showArtifactsDrawer = true },
                                                artifactsCount = artifacts.size
                                            )
                                        }
                                        }
                                        }
                                    }

                                    if (showWorkingRow) {
                                        item(key = "working_spinner", contentType = "working_spinner") {
                                            com.example.gemini.ui.components.AgentWorkingSpinner(
                                                color = if (isClaudeChat) com.example.gemini.ui.components.ClaudeAccent else if (isOpenCodeChat) com.example.gemini.ui.components.OpenCodeAccent else com.example.gemini.ui.components.AgyAccent,
                                                compacting = isClaudeChat && claudeCompacting,
                                                // leaves in the frame the reply's footer arrives, which fades in in its place
                                                modifier = Modifier.animateItem(fadeInSpec = tween(180), placementSpec = null, fadeOutSpec = null)
                                            )
                                        }
                                    }

                                    // Bottom spacer to ensure scrolling reaches comfortably above the input box
                                    item(key = "bottom_anchor") {
                                        Spacer(modifier = Modifier.height(16.dp))
                                    }
                                }
                        }
                    }

                    // Floating Scroll Up / Scroll Down Button (Instant Movement)
                    val showUpArrow = showScrollButton && scrollDirection == ScrollDirection.UP && !isAtTop
                    val showDownArrow = showScrollButton && scrollDirection == ScrollDirection.DOWN && !isAtBottom
                    val isVisible = (showUpArrow || showDownArrow) && feedItems.size > 2
                                            
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isVisible,
                        enter = fadeIn() + scaleIn(initialScale = 0.8f),
                        exit = fadeOut() + scaleOut(targetScale = 0.8f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 12.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable {
                                    showScrollButton = false
                                    scope.launch {
                                        if (showUpArrow) {
                                            listState.scrollToItem(0)
                                        } else {
                                            listState.scrollToItem(feedItems.size)
                                        }
                                    }
                                },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 6.dp,
                            shadowElevation = 6.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = if (showUpArrow) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = if (showUpArrow) stringResource(R.string.chat_jump_top) else stringResource(R.string.chat_jump_bottom),
                                    tint = ClaudeTerracotta,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    // Floating Slash Commands & Skills Autocomplete Suggestions
                    val slashIndex = inputText.lastIndexOf('/')
                    val isSlashCommand = slashIndex == 0 || (slashIndex > 0 && inputText.getOrNull(slashIndex - 1)?.isWhitespace() == true)
                    val isSlashActive = isSlashCommand && !inputText.substring(slashIndex).contains(" ")
                    val slashQuery = if (isSlashActive) inputText.substring(slashIndex + 1) else ""

                    // `/plu:` browses custom AntiGem plugins and their skills; custom commands join the normal list
                    val customCommands = com.example.gemini.data.remote.CustomSlashCommands.commands.toList()
                    val installedPlugins = com.example.gemini.ui.browser.BrowserExtensionManager.instance.extensions.toList()
                    val slashSuggestions = remember(slashQuery, effectiveSlashCommands, isSlashActive, customCommands, installedPlugins, dshSkills) {
                        if (!isSlashActive) emptyList()
                        else if (slashQuery.startsWith("plu:", ignoreCase = true)) com.example.gemini.data.remote.PromptExpansion.pluginSuggestions(slashQuery.substring(4))
                        else {
                            (com.example.gemini.data.remote.PromptExpansion.baseSlashItems() +
                                effectiveSlashCommands +
                                if (isDshChat) dshSlashItems(context, dshSkills) else emptyList()).filter { item ->
                                slashQuery.isBlank() ||
                                item.name.contains(slashQuery, ignoreCase = true) ||
                                item.command.removePrefix("/").contains(slashQuery, ignoreCase = true) ||
                                item.description.contains(slashQuery, ignoreCase = true)
                            }
                        }
                    }

                    // A command that needs no argument runs on tap (when nothing else is typed and no turn runs):
                    // Claude's own commands, and the harness's `/compact` / `/plan`.
                    val slashRunsOnTap: (com.example.gemini.data.remote.SlashCommandItem) -> Boolean = { item ->
                        inputText.substring(0, slashIndex.coerceAtLeast(0)).isBlank() && !isActivelyRunning && attachments.isEmpty() &&
                            (
                                (isClaudeChat && item.type != "app" && item.type != "plugin" && item.type != "custom" && item.argumentHint.isBlank()) ||
                                    (isDshChat && item.type == "command" && item.argumentHint.isBlank())
                                )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = slashSuggestions.isNotEmpty(),
                        enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        SlashCommandOverlay(
                            items = slashSuggestions,
                            query = slashQuery,
                            runsOnTap = slashRunsOnTap,
                            onPick = { item ->
                                val before = inputText.substring(0, slashIndex)
                                val appCmd = if (isClaudeChat && item.type == "app") claudeBackend.appCommand(item.command) else null
                                when {
                                    appCmd != null -> {
                                        val tfv = TextFieldValue(before, selection = TextRange(before.length))
                                        textFieldValue = tfv
                                        viewModel.setDraft(activeConversationKey, tfv)
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                        handleClaudeCommand(appCmd)
                                    }
                                    isDshChat && item.type == "app" -> {
                                        // Take the typed "/..." back out and open the screen it names.
                                        val tfv = TextFieldValue(before, selection = TextRange(before.length))
                                        textFieldValue = tfv
                                        viewModel.setDraft(activeConversationKey, tfv)
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                        handleDshCommand(item.command)
                                    }
                                    slashRunsOnTap(item) -> {
                                        // e.g. /compact: Claude Code runs a command sent as a message
                                        viewModel.sendMessage(item.command)
                                        userSentMessageTrigger++
                                        viewModel.clearDraft(activeConversationKey)
                                        textFieldValue = TextFieldValue("")
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                    }
                                    else -> {
                                        // "/plu:" and "/plu:<plugin>:" keep the picker open for the next level
                                        val newText = if (item.command.endsWith(":")) "$before${item.command}" else "$before${item.command} "
                                        val tfv = TextFieldValue(newText, selection = TextRange(newText.length))
                                        textFieldValue = tfv
                                        viewModel.setDraft(activeConversationKey, tfv)
                                    }
                                }
                            }
                        )
                    }

                    // Floating File Autocomplete Suggestions when user types @
                    val atIndex = inputText.lastIndexOf('@')
                    val isAtMentioning = atIndex >= 0 && (atIndex == inputText.length - 1 || !inputText.substring(atIndex + 1).contains(" "))
                    val atQuery = if (atIndex >= 0 && atIndex < inputText.length) inputText.substring(atIndex + 1) else ""

                    val fileSuggestions = remember(atQuery, chatProjectFiles, isAtMentioning) {
                        if (!isAtMentioning || chatProjectFiles.isEmpty()) emptyList()
                        else {
                            chatProjectFiles.filter { file ->
                                !file.isDir && (atQuery.isBlank() || file.name.contains(atQuery, ignoreCase = true) || file.path.contains(atQuery, ignoreCase = true))
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = fileSuggestions.isNotEmpty(),
                        enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            shadowElevation = 8.dp,
                            tonalElevation = 6.dp
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .padding(vertical = 4.dp)
                            ) {
                                items(fileSuggestions, key = { file -> file.path }) { file ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val newText = inputText.substring(0, atIndex) + "@${file.path} "
                                                val tfv = TextFieldValue(
                                                    text = newText,
                                                    selection = TextRange(newText.length)
                                                )
                                                textFieldValue = tfv
                                                viewModel.setDraft(activeConversationKey, tfv)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Description,
                                            contentDescription = null,
                                            tint = ClaudeTerracotta,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = file.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = file.path,
                                            fontSize = 11.sp,
                                            color = Color.Gray,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Dynamic Bridge / Project / Model Initialization Banner
                AnimatedVisibility(
                    visible = !isClaudeChat && !bridgeStatusMessage.isNullOrBlank(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 3.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, ClaudeTerracotta.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = ClaudeTerracotta
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = bridgeStatusMessage ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Disconnection / Reconnecting Inline Banner (Compact, non-intrusive with Reconnect action)
                AnimatedVisibility(
                    visible = isAgyChat && (isServerOnline == false || isReconnecting) && messages.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 3.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isReconnecting) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, if (isReconnecting) MaterialTheme.colorScheme.outline.copy(alpha = 0.2f) else MaterialTheme.colorScheme.error.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                if (isReconnecting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(MaterialTheme.colorScheme.error, CircleShape)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isReconnecting) stringResource(R.string.chat_connecting_agy) else stringResource(R.string.chat_agy_disconnected),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isReconnecting) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isReconnecting) {
                                TextButton(
                                    onClick = { viewModel.retryConnections() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.chat_reconnect),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                // Agent prompts docked above the input (both agents): permission requests, then questions
                val approvalItems = remember(pendingApprovals, claudePending, openCodePending, dshPending, isClaudeChat, isOpenCodeChat, isDshChat) {
                    if (isDshChat) {
                        com.example.gemini.ui.agents.dshApprovalItems(
                            context,
                            dshPending,
                            onApprove = { toolCall, msgId -> viewModel.approveAndExecuteTerminalTool(toolCall, msgId) },
                            onReject = { toolCall, msgId, reason -> viewModel.rejectTerminalTool(toolCall, msgId, reason) }
                        )
                    } else if (isOpenCodeChat) {
                        com.example.gemini.ui.opencode.openCodeApprovalItems(openCodePending, openCodeBackend, context)
                    } else if (isClaudeChat) {
                        com.example.gemini.ui.claude.claudeApprovalItems(context, claudePending, claudeBackend)
                    } else {
                        com.example.gemini.ui.agents.agyApprovalItems(
                            context,
                            pendingApprovals,
                            onApprove = { toolCall, msgId, scope -> viewModel.approveAndExecuteTerminalTool(toolCall, msgId, scope) },
                            onReject = { toolCall, msgId, reason -> viewModel.rejectTerminalTool(toolCall, msgId, reason) }
                        )
                    }
                }
                // keep the last requests on screen while the panel animates away
                val lastApprovalItems = remember { arrayOf(emptyList<com.example.gemini.ui.agents.ApprovalItem>()) }
                SideEffect { if (approvalItems.isNotEmpty()) lastApprovalItems[0] = approvalItems }
                AnimatedVisibility(
                    visible = approvalItems.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    com.example.gemini.ui.agents.AgentApprovalPanel(
                        items = approvalItems.ifEmpty { lastApprovalItems[0] },
                        onAllowAll = if (isDshChat) {
                            { dshBackend.approveAll() }
                        } else if (isOpenCodeChat) {
                            { openCodePending.forEach { openCodeBackend.replyPermission(it.id, "once") } }
                        } else if (isClaudeChat) {
                            { claudePending.filter { it.toolName != "ExitPlanMode" }.forEach { claudeBackend.approveToolAlways(it.toolUseId, -1) } }
                        } else {
                            { viewModel.approveAllPendingTools(pendingApprovals) }
                        },
                        onDenyAll = if (isDshChat) {
                            { dshBackend.rejectAll() }
                        } else if (isOpenCodeChat) {
                            { openCodePending.forEach { openCodeBackend.replyPermission(it.id, "reject") } }
                        } else if (isClaudeChat) {
                            { claudePending.forEach { claudeBackend.rejectToolById(it.toolUseId, null) } }
                        } else {
                            { viewModel.rejectAllPendingTools(pendingApprovals) }
                        }
                    )
                }

                val pendingQuestion = remember(messages, isClaudeChat, isOpenCodeChat, isDshChat) {
                    com.example.gemini.ui.agents.findPendingQuestion(
                        when {
                            isDshChat -> com.example.gemini.domain.model.AgentKind.DEEPSEEK_HARNESS
                            isOpenCodeChat -> com.example.gemini.domain.model.AgentKind.OPENCODE
                            isClaudeChat -> com.example.gemini.domain.model.AgentKind.CLAUDE
                            else -> com.example.gemini.domain.model.AgentKind.AGY
                        },
                        messages
                    )
                }
                AnimatedVisibility(
                    visible = pendingQuestion != null && approvalItems.isEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    pendingQuestion?.let { q ->
                        com.example.gemini.ui.agents.AgentQuestionPanel(
                            question = q,
                            onSubmit = { responses, summary -> viewModel.submitUserChoices(q.toolCall, q.messageId, responses, summary) },
                            onSkip = { responses -> viewModel.skipUserChoices(q.toolCall, q.messageId, responses) },
                            onCancel = { viewModel.cancelUserChoices(q.toolCall, q.messageId) }
                        )
                    }
                }

                // Claude Code chat: status notice (the empty chat shows the full prompt instead) and chat controls
                if (isClaudeChat) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = claudeStartup != null,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        com.example.gemini.ui.claude.ClaudeStartupNotice(claudeStartup ?: "")
                    }
                    if (messages.isNotEmpty() && !serverRestarting) {
                        com.example.gemini.ui.claude.ClaudeStatusBanner(
                            state = claudeChatState,
                            onSignIn = { showClaudeLogin = true },
                            onSetup = openClaudeSetup,
                            onRestartServer = { com.example.gemini.data.local.LocalServerManager.restartServer(context) },
                            onRetry = { viewModel.claudeAccount.refreshStatus() }
                        )
                    }
                    com.example.gemini.ui.claude.ClaudeControlsStrip(claudeBackend, viewModel.claudePrefs)
                }
                if (isOpenCodeChat) {
                    com.example.gemini.ui.opencode.OpenCodeControlsStrip(openCodeBackend)
                }

                if (isDshChat) {
                    com.example.gemini.ui.dsh.DshControlsStrip(
                        backend = viewModel.dshBackend,
                        // Upstream's chip opens the "Open in a browser" dialog; the page itself has no address
                        // to show until the harness prints its token, so jumping there looked like a no-op.
                        onOpenBrowser = { showDshBrowserLink = true }
                    )
                    // What is waiting behind the running turn, so a message typed while it answers is visible
                    // instead of seeming lost until it runs.
                    val dshQueued by viewModel.dshBackend.queuedMessages.collectAsState()
                    com.example.gemini.ui.dsh.DshQueuedStrip(
                        items = dshQueued,
                        onDelete = { viewModel.dshBackend.deleteQueued(it) }
                    )
                    if (showDshBrowserLink) {
                        val dshBrowserPrefs = remember { com.example.gemini.data.agent.dsh.DshPreferences(context) }
                        com.example.gemini.ui.dsh.DshBrowserLinkDialog(
                            prefs = dshBrowserPrefs,
                            loadLink = { runCatching { com.example.gemini.data.agent.dsh.DshWebServer.link(context) } },
                            onDismiss = { showDshBrowserLink = false },
                        )
                    }
                }

                // Chat Input Bar with Bottom Model & Thinking Selector Pills (Claude Android Style)
                ChatInputBar(
                    isOnline = when {
                        isOpenCodeChat -> !openCodeState.isBlocking
                        isClaudeChat -> !claudeState.isBlocking
                        isHermesChat -> systemConnectionState.isBridgeOnline
                        // The harness runs in the container and reports its own failures (not installed, no provider
                        // key) in the chat, so there is no hub state to wait for here.
                        isDshChat -> true
                        else -> systemConnectionState.canSend
                    },
                    isAuth = when {
                        isOpenCodeChat -> true
                        isClaudeChat -> claudeChatState != com.example.gemini.data.agent.claude.ClaudeStatus.SIGNED_OUT && claudeChatState != com.example.gemini.data.agent.claude.ClaudeStatus.SIGNING_IN
                        isHermesChat -> true
                        isDshChat -> true
                        else -> systemConnectionState.isAuth
                    },
                    offlineMessage = if (isOpenCodeChat) when (openCodeState) {
                        com.example.gemini.data.agent.opencode.OpenCodeState.NOT_INSTALLED -> stringResource(R.string.chat_opencode_server_not_installed)
                        com.example.gemini.data.agent.opencode.OpenCodeState.DISABLED, com.example.gemini.data.agent.opencode.OpenCodeState.OUTDATED -> stringResource(R.string.chat_opencode_restart_server)
                        else -> stringResource(R.string.chat_server_offline_send)
                    } else if (isClaudeChat) when (claudeState) {
                        com.example.gemini.data.agent.claude.ClaudeStatus.NOT_INSTALLED -> stringResource(R.string.chat_claude_not_installed)
                        com.example.gemini.data.agent.claude.ClaudeStatus.BRIDGE_OUTDATED -> stringResource(R.string.chat_claude_restart_server)
                        else -> stringResource(R.string.chat_local_server_offline_send)
                    } else stringResource(R.string.chat_server_offline_start),
                    selectedModel = currentModel,
                    quota = currentQuota,
                    thinkingPreference = thinkingPref,
                    textFieldValue = textFieldValue,
                    onTextFieldValueChange = {
                        textFieldValue = it
                        viewModel.setDraft(activeConversationKey, it)
                        if (it.text.isNotEmpty()) {
                            viewModel.onUserStartedTyping()
                        }
                    },
                    onOpenModelSelector = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        showModelSelector = true
                    },
                    onOpenThinkingSelector = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        showThinkingSelector = true
                    },
                    isStreaming = isActivelyRunning,
                    // The harness takes a message while it answers and runs it when the turn ends; every other
                    // agent here has no queue of its own, so their composer keeps showing Stop during a turn.
                    canSendWhileStreaming = isDshChat,
                    isBackgroundActive = isBackgroundActive,
                    onSendMessage = { text ->
                        // `/model`, `/settings`, `/mcp`, `/new`: the app answers these, the harness never sees them.
                        if (isDshChat && attachments.isEmpty() && handleDshCommand(text)) {
                            viewModel.clearDraft(activeConversationKey)
                            textFieldValue = TextFieldValue("")
                            return@ChatInputBar
                        }
                        val appCmd = if (isClaudeChat && attachments.isEmpty()) claudeBackend.appCommand(text) else null
                        val unreadable = if (isClaudeChat) attachments.filter { a ->
                            a.isAudio || a.mimeType?.startsWith("audio/") == true || a.mimeType?.startsWith("video/") == true
                        } else emptyList()
                        if (unreadable.isNotEmpty()) {
                            // Claude models cannot read audio or video: say so instead of sending a file it would reject
                            com.example.gemini.ui.components.AppToastHelper.showToast(
                                context.getString(R.string.chat_claude_media_unsupported),
                                com.example.gemini.ui.components.ChatToastType.ERROR
                            )
                            return@ChatInputBar
                        }
                        if (appCmd != null) {
                            handleClaudeCommand(appCmd)
                        } else {
                            viewModel.sendMessage(text)
                            userSentMessageTrigger++
                        }
                        viewModel.clearDraft(activeConversationKey)
                        textFieldValue = TextFieldValue("")
                    },
                    onStopStreaming = { showStopConfirmDialog = true },
                    attachments = attachments,
                    isUploadingAttachment = isUploadingAttachment,
                    onRemoveAttachment = { viewModel.removeAttachment(it) },
                    onAddAttachment = { viewModel.addAttachment(it) },
                    onAttachClick = { showAttachmentSelector = true },
                    onTranscribeAudioFile = { file, onDone, onError ->
                        viewModel.transcribeAudioFile(file, onDone, onError)
                    },
                    isTranscribingAudio = isTranscribingAudio,
                    speechManager = if (isClaudeChat) viewModel.claudeVoice else viewModel.speechManager,
                    voiceNotesAsText = isClaudeChat,
                    cascadeId = activeConversationKey,
                    focusRequester = chatInputFocusRequester
                )
            }
        }
    }

    // Model Selector Bottom Sheet (Active Model at Top & Expandable Categories)
    if (isClaudeChat) com.example.gemini.ui.claude.ClaudeProviderSwitchDialog(claudeBackend)
    if (showModelSelector && isHermesChat) {
        com.example.gemini.ui.agents.HermesModelSheet(hermesBackend) { showModelSelector = false }
    } else if (showModelSelector && isClaudeChat) {
        com.example.gemini.ui.claude.ClaudeModelSheet(
            backend = claudeBackend,
            account = viewModel.claudeAccount,
            onDismiss = { showModelSelector = false }
        )
    } else if (showModelSelector && isOpenCodeChat) {
        com.example.gemini.ui.opencode.OpenCodeModelSheet(
            openCodeBackend,
            onOpenSettings = { openCodeSettingsPage = com.example.gemini.ui.opencode.OpenCodeSettingsPage.PROVIDERS; showSettingsDialog = true }
        ) { showModelSelector = false }
    } else if (showModelSelector && isDshChat) {
        // Only the routes this DSH home can run, grouped by provider: the generic sheet's Claude/Gemini split does
        // not describe a harness that resolves provider + key itself.
        com.example.gemini.ui.dsh.DshModelSheet(
            backend = viewModel.dshBackend,
            onOpenSettings = {
                dshSettingsPageRequest = com.example.gemini.ui.dsh.DshSettingsPage.PROVIDERS
                settingsSectionRequest = com.example.gemini.ui.settings.SettingsSection.DSH_PAGE
                showSettingsDialog = true
            }
        ) { showModelSelector = false }
    } else if (showModelSelector) {
        ModelSelectorBottomSheet(
            selectedModelId = selectedModelId,
            // every model the agent offers, not the legacy "enabled" subset: that stored
            // filter has no UI any more and used to hide models from the picker
            availableModels = availableModels,
            quotas = quotas,
            quotaSummary = quotaSummary,
            isRefreshing = isRefreshingModels,
            onRefresh = { viewModel.refreshQuotas(force = true, showToastFeedback = true) },
            onSelectModel = { modelId -> viewModel.selectModel(modelId) },
            onDismiss = { showModelSelector = false }
        )
    }

    // Thinking Selector Bottom Sheet
    if (showThinkingSelector) {
        ThinkingSelectorBottomSheet(
            currentPreference = thinkingPref,
            onPreferenceSelected = { pref -> viewModel.setThinkingPreference(pref) },
            onDismiss = { showThinkingSelector = false }
        )
    }

    // Settings Full-Screen Animated Overlay
    AnimatedVisibility(
        visible = showSettingsDialog,
        enter = slideInHorizontally(
            initialOffsetX = { it },
            animationSpec = tween(320, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(250)),
        exit = slideOutHorizontally(
            targetOffsetX = { it },
            animationSpec = tween(280, easing = FastOutLinearInEasing)
        ) + fadeOut(animationSpec = tween(200)),
        modifier = Modifier.fillMaxSize()
    ) {
        SettingsDialog(
            availableModels = availableModels,
            enabledModelIds = enabledModelIds,
            quotas = quotas,
            contextWindowLimit = contextWindowLimit,
            summaryModelId = summaryModelIdPref,
            isDevModeEnabled = isDevModeEnabled,
            orchLaneHost = viewModel,
            chatFontScale = chatFontScale,
            themeMode = themeMode,
            agyHubUrl = agyHubUrl,
            agyBridgeHttpUrl = agyBridgeHttpUrl,
            isServerOnline = isServerOnline == true,
            isBridgeOnline = isBridgeOnline == true,
            useSshTerminal = useSshTerminal,
            sshHost = sshHost,
            sshPort = sshPort,
            sshUser = sshUser,
            sshPass = sshPass,
            terminalFontSize = terminalFontSize,
            terminalCursorStyle = terminalCursorStyle,
            terminalBufferSize = terminalBufferSize,
            terminalTheme = terminalTheme,
            isLocalToolsEnabled = isLocalToolsEnabled,
            isLocalToolsInstalled = isLocalToolsInstalled,
            onToggleModelEnabled = { modelId, isEnabled ->
                viewModel.setModelEnabled(modelId, isEnabled)
            },
            onEnableAllModels = {
                viewModel.enableAllModels()
            },
            onRefreshQuotas = {
                viewModel.refreshQuotas(force = true, showToastFeedback = true)
            },
            onSetContextWindowLimit = { viewModel.setContextWindowLimit(it) },
            onSetSummaryModelId = { viewModel.setSummaryModelId(it) },
            onSetChatFontScale = { viewModel.setChatFontScale(it) },
            onSetThemeMode = { viewModel.setThemeMode(it) },
            onSaveServerUrls = { hub, bridge -> viewModel.saveServerUrls(hub, bridge) },
            onSaveTerminalPreferences = { size, cursor, buf, thm -> viewModel.saveTerminalPreferences(size, cursor, buf, thm) },
            onToggleDevMode = { viewModel.setDevModeEnabled(it) },
            onToggleUseSshTerminal = { viewModel.setUseSshTerminal(it) },
            onSaveSshSettings = { h, p, u, pass -> viewModel.saveSshSettings(h, p, u, pass) },
            onToggleLocalTools = { viewModel.setLocalToolsEnabled(it) },
            onInstallLocalTools = { showLocalToolsInstallDialog = true },
            onOpenLocalTerminal = onNavigateToTerminal,
            onResetLocalTools = {
                LocalEnvironmentManager.launchReset(context) {
                    viewModel.setLocalToolsEnabled(false)
                    scope.launch { viewModel.authPreferences.setLocalToolsInstalled(false) }
                }
            },
            mcpServers = mcpServers,
            isMcpLoading = isMcpLoading,
            isMcpRefreshing = isMcpRefreshing,
            refreshingMcpServer = refreshingMcpServer,
            mcpErrorMessage = mcpErrorMessage,
            mcpStatusMessage = mcpStatusMessage,
            onClearMcpStatus = { viewModel.clearMcpStatus() },
            onRefreshMcpServers = { viewModel.refreshMcpServers() },
            onRefreshMcpServer = { name -> viewModel.refreshMcpServers(name) },
            onToggleMcpServer = { name, enabled -> viewModel.toggleMcpServer(name, enabled) },
            onSaveMcpServer = { spec, rawJson -> viewModel.saveMcpServer(spec, rawJson) },
            onDeleteMcpServer = { name -> viewModel.deleteMcpServer(name) },
            availableCascadePlugins = availableCascadePlugins,
            isCascadePluginsLoading = isCascadePluginsLoading,
            installingCascadePluginId = installingCascadePluginId,
            onSearchCascadePlugins = { q -> viewModel.loadAvailableCascadePlugins(q) },
            onInstallCascadePlugin = { p -> viewModel.installCascadeMcpPlugin(p) },
            allSkills = allSkills,
            isSkillsLoading = isSkillsLoading,
            skillsFilterScope = skillsFilterScope,
            onSetSkillsFilterScope = { s -> viewModel.setSkillsFilterScope(s) },
            onRefreshSkills = { viewModel.loadAllSkills() },
            installedPlugins = installedPlugins,
            isInstalledPluginsLoading = isInstalledPluginsLoading,
            onRefreshInstalledPlugins = { viewModel.loadAllInstalledPlugins() },
            googlePluginsCatalog = googlePluginsCatalog,
            isGooglePluginsLoading = isGooglePluginsLoading,
            installingGooglePluginId = installingGooglePluginId,
            deletingPluginId = deletingPluginId,
            onRefreshGooglePlugins = { viewModel.loadGooglePluginsCatalog() },
            onInstallGooglePlugin = { id, name -> viewModel.installGooglePlugin(id, name) },
            onDeletePlugin = { id, name -> viewModel.deleteInstalledPlugin(id, name) },
            pluginActionStatusMessage = pluginActionStatusMessage,
            pluginActionErrorMessage = pluginActionErrorMessage,
            onClearPluginStatus = { viewModel.clearPluginActionStatus() },
            isFloatingSwitcherEnabled = isFloatingSwitcherEnabled,
            floatingSwitcherOrientation = floatingSwitcherOrientation,
            floatingSwitcherItems = floatingSwitcherItems,
            floatingSwitcherAutoCollapseSec = floatingSwitcherAutoCollapseSec,
            floatingSwitcherHandleIcon = floatingSwitcherHandleIcon,
            floatingSwitcherScale = floatingSwitcherScale,
            floatingSwitcherOverviewEnabled = floatingSwitcherOverviewEnabled,
            floatingSwitcherKeepAboveInput = floatingSwitcherKeepAboveInput,
            floatingSwitcherLocked = floatingSwitcherLocked,
            onToggleFloatingSwitcher = { viewModel.setFloatingSwitcherEnabled(it) },
            onSetFloatingSwitcherOrientation = { viewModel.setFloatingSwitcherOrientation(it) },
            onSetFloatingSwitcherItems = { viewModel.setFloatingSwitcherItems(it) },
            onSetFloatingSwitcherAutoCollapseSec = { viewModel.setFloatingSwitcherAutoCollapseSec(it) },
            onSetFloatingSwitcherHandleIcon = { viewModel.setFloatingSwitcherHandleIcon(it) },
            onSetFloatingSwitcherScale = { viewModel.setFloatingSwitcherScale(it) },
            onToggleFloatingSwitcherOverview = { viewModel.setFloatingSwitcherOverviewEnabled(it) },
            onToggleFloatingSwitcherKeepAboveInput = { viewModel.setFloatingSwitcherKeepAboveInput(it) },
            onToggleFloatingSwitcherLocked = { viewModel.setFloatingSwitcherLocked(it) },
            onResetFloatingSwitcherPosition = { viewModel.resetFloatingSwitcherPosition() },
            commandAutoExecutionPolicy = commandAutoExecutionPolicy,
            commandSandboxEnabled = commandSandboxEnabled,
            requireApprovalForFileEdits = requireApprovalForFileEdits,
            defaultApprovalScope = defaultApprovalScope,
            globalSecuritySettings = globalSecuritySettings,
            globalSettingsError = globalSettingsError,
            isGlobalSettingsLoading = isGlobalSettingsLoading,
            projectsList = projectsList,
            isProjectsLoading = isProjectsLoading,
            onSetGlobalArtifactReviewMode = { viewModel.updateGlobalArtifactReviewMode(it) },
            onSetGlobalSecurityPreset = { autoExec, fileAccess -> viewModel.updateGlobalSecurityPreset(autoExec, fileAccess) },
            onSetGlobalCustomTerminalPolicy = { viewModel.updateGlobalCustomTerminalPolicy(it) },
            onSetGlobalCustomFileAccessPolicy = { viewModel.updateGlobalCustomFileAccessPolicy(it) },
            onSetGlobalTerminalSandbox = { viewModel.updateGlobalTerminalSandbox(it) },
            onSetProjectInheritGlobal = { viewModel.setProjectInheritGlobal(it) },
            onSetProjectPreset = { proj, autoExec, fileAccess -> viewModel.updateProjectPreset(proj, autoExec, fileAccess) },
            onRefreshSecurityAndProjects = { viewModel.loadSecurityAndProjectSettings() },
            onSetCommandAutoExecutionPolicy = { viewModel.setCommandAutoExecutionPolicy(it) },
            onSetCommandSandboxEnabled = { viewModel.setCommandSandboxEnabled(it) },
            onSetRequireApprovalForFileEdits = { viewModel.setRequireApprovalForFileEdits(it) },
            onSetDefaultApprovalScope = { viewModel.setDefaultApprovalScope(it) },
            onAddPermissionRule = { action, pattern, decision -> viewModel.addGlobalPermissionGrant(action, pattern, decision) },
            onRemovePermissionRule = { rawRule -> viewModel.removeGlobalPermissionGrant(rawRule) },
            onChangePermissionRuleDecision = { rawRule, newDecision -> viewModel.changeGlobalPermissionGrantDecision(rawRule, newDecision) },
            groupChatsByWorkspace = groupChatsByWorkspace,
            onToggleGroupChatsByWorkspace = { viewModel.setGroupChatsByWorkspace(it) },
            isFloatingDiagnosticsEnabled = isFloatingDiagnosticsEnabled,
            onToggleFloatingDiagnostics = { viewModel.setFloatingDiagnosticsEnabled(it) },
            isNetworkInspectorEnabled = isNetworkInspectorEnabled,
            onToggleNetworkInspector = { viewModel.setNetworkInspectorEnabled(it) },
            isFloatingNetworkInspectorEnabled = isFloatingNetworkInspectorEnabled,
            onToggleFloatingNetworkInspector = { viewModel.setFloatingNetworkInspectorEnabled(it) },
            onOpenNetworkInspector = { showNetworkInspectorDialog = true },
            claude = claudeSettingsDeps,
            initialClaudePage = claudeSettingsPage,
            openCode = viewModel.openCodeBackend,
            initialOpenCodePage = openCodeSettingsPage,
            initialSection = settingsSectionRequest,
            initialDshPage = dshSettingsPageRequest,
            enabledAgents = enabledAgents,
            isApplyingAgents = isApplyingAgents,
            onApplyAgents = { viewModel.applyAgents(it) },
            onDismiss = {
                showSettingsDialog = false
                claudeSettingsPage = null
                openCodeSettingsPage = null
                settingsSectionRequest = null
                dshSettingsPageRequest = null
            }
        )
    }

    if (showClaudeLogin) {
        com.example.gemini.ui.claude.ClaudeLoginDialog(viewModel.claudeAccount) { showClaudeLogin = false }
    }

    // asked once the local environment (rootfs) is installed, before the local server starts
    if (!hasChosenAgents && (isLocalToolsInstalled || com.example.gemini.data.local.LocalEnvironmentManager.isInstalled(context) || AuthPreferences.currentRemoteMode)) {
        com.example.gemini.ui.agents.AgentChoiceDialog { viewModel.applyAgents(it) }
    }
    if (isApplyingAgents) {
        com.example.gemini.ui.agents.AgentsApplyingDialog()
    }
    if (showClaudeUsage) {
        com.example.gemini.ui.claude.ClaudeUsageDialog(viewModel.claudeAccount, claudeBackend) { showClaudeUsage = false }
    }
    if (showClaudeContext) {
        com.example.gemini.ui.claude.ClaudeContextDialog(claudeBackend) { showClaudeContext = false }
    }

    if (showAccountsDialog) {
        com.example.gemini.ui.agents.AccountsDialog(
            agy = agyEntry,
            claude = claudeEntry,
            agyAuth = agyAuthInfo,
            claudeStatus = claudeStatus,
            onAgySignOut = { viewModel.logoutFromAgyHub() },
            onAgyCancelSignIn = { viewModel.cancelAgyLogin() },
            onClaudeSignOut = { viewModel.claudeAccount.logout() },
            onClaudeSettings = {
                scope.launch { drawerState.close() }
                openClaudeSetup()
            },
            openCode = openCodeEntry,
            openCodeFacts = listOfNotNull(
                openCodeStatus?.version?.let { stringResource(R.string.chat_open_code_version, it) },
                openCodeConnected.takeIf { it.isNotEmpty() }?.let { if (it.size <= 2) it.joinToString(", ") else stringResource(R.string.chat_providers, it.size) },
                openCodeModelCount.takeIf { it > 0 }?.let { stringResource(R.string.chat_models_count, it) }
            ),
            onOpenCodeSettings = {
                scope.launch { drawerState.close() }
                openCodeSettingsPage = com.example.gemini.ui.opencode.OpenCodeSettingsPage.PROVIDERS
                showSettingsDialog = true
            },
            dsh = dshEntry,
            dshFacts = listOfNotNull(
                listOf(dshRoute.provider, dshRoute.model).filter { it.isNotBlank() }.joinToString("/").takeIf { it.isNotBlank() },
                stringResource(
                    if (dshHost == com.example.gemini.data.agent.dsh.DshHostKind.BRIDGE) R.string.agui_dsh_host_bridge
                    else R.string.agui_dsh_host_proot
                )
            ),
            onDshSettings = {
                scope.launch { drawerState.close() }
                settingsSectionRequest = com.example.gemini.ui.settings.SettingsSection.DSH
                showSettingsDialog = true
            },
            agyAccounts = agyAccounts,
            agyAccountsBusy = agyAccountsBusy,
            agySwitchBlocked = isActivelyRunning,
            onAgyAddAccount = { viewModel.addAgyAccount() },
            onAgySwitchAccount = { viewModel.switchAgyAccount(it) },
            onAgyDeleteAccount = { viewModel.deleteAgyAccount(it) },
            onAgyRenameAccount = { account, label -> viewModel.renameAgyAccount(account, label) },
            onAgyRefreshAccounts = { viewModel.refreshAgyAccounts() },
            onAgySaveCurrentAccount = { viewModel.saveCurrentAgyAccount() },
            onDismiss = { showAccountsDialog = false }
        )
    }



    // Project checkpoints: go back to before a message (files, chat, or both), with a preview
    restoreSheetFor?.let { (msg, cp) ->
        val path = com.example.gemini.data.checkpoint.ProjectCheckpoints.pathOf(currentConv?.workspaceUri)
        if (path == null) {
            restoreSheetFor = null
        } else {
            com.example.gemini.ui.checkpoint.CheckpointRestoreSheet(
                projectPath = path,
                checkpoint = cp,
                onDismiss = { restoreSheetFor = null },
                onRestoreChat = if (false) null else {
                    {
                        viewModel.revertAndEditLastUserMessage(msg) { restoredText ->
                            val tfv = TextFieldValue(restoredText, selection = TextRange(restoredText.length))
                            textFieldValue = tfv
                            viewModel.setDraft(activeConversationKey, tfv)
                        }
                    }
                },
                agentBusy = isActivelyRunning,
                otherRunningChats = remember(path) { viewModel.runningChatsInProject(path) }
            )
        }
    }
    trackProjectAsk?.let { st ->
        com.example.gemini.ui.checkpoint.TrackProjectDialog(st) { answer ->
            trackProjectAsk = null
            if (answer != null) scope.launch { com.example.gemini.data.checkpoint.ProjectCheckpoints.setDecision(st.path, answer) }
        }
    }

    // Confirmation Dialog for Edit / Retry when deleting subsequent output
    pendingMessageAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingMessageAction = null },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = if (action.type == MessageActionType.EDIT) stringResource(R.string.chat_edit_message_title) else stringResource(R.string.chat_regenerate_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = when {
                            isClaudeChat && action.type == MessageActionType.EDIT ->
                                stringResource(R.string.chat_edit_claude_desc)
                            isClaudeChat ->
                                stringResource(R.string.chat_regen_claude_desc)
                            action.type == MessageActionType.EDIT ->
                                stringResource(R.string.chat_edit_desc)
                            else ->
                                stringResource(R.string.chat_retry_desc)
                        },
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                    if (isClaudeChat && action.type == MessageActionType.EDIT) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(top = 10.dp)
                                .clickable { restoreCodeOnEdit = !restoreCodeOnEdit }
                        ) {
                            androidx.compose.material3.Checkbox(checked = restoreCodeOnEdit, onCheckedChange = { restoreCodeOnEdit = it })
                            Text(stringResource(R.string.chat_restore_code), fontSize = 13.5.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = action.message
                        if (isClaudeChat && action.type == MessageActionType.EDIT) {
                            viewModel.editClaudeMessage(target, restoreCodeOnEdit) { restoredText ->
                                val tfv = TextFieldValue(restoredText, selection = TextRange(restoredText.length))
                                textFieldValue = tfv
                                viewModel.setDraft(activeConversationKey, tfv)
                            }
                            restoreCodeOnEdit = false
                        } else if (action.type == MessageActionType.EDIT) {
                            viewModel.revertAndEditLastUserMessage(target) { restoredText ->
                                val tfv = TextFieldValue(restoredText, selection = TextRange(restoredText.length))
                                textFieldValue = tfv
                                viewModel.setDraft(activeConversationKey, tfv)
                            }
                        } else {
                            viewModel.retryMessage(target.id)
                            userSentMessageTrigger++
                        }
                        pendingMessageAction = null
                    }
                ) {
                    Text(
                        text = when {
                            isClaudeChat && action.type == MessageActionType.EDIT -> stringResource(R.string.chat_edit)
                            action.type == MessageActionType.EDIT -> stringResource(R.string.chat_edit_delete)
                            else -> stringResource(R.string.chat_regenerate)
                        },
                        color = ClaudeTerracotta,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMessageAction = null }) {
                    Text(text = stringResource(R.string.chat_cancel), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
            }
        )
    }

    // Confirmation Dialog before stopping active model generation
    if (showStopConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showStopConfirmDialog = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Cancel,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.chat_stop_generation_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.5.sp
                    )
                }
            },
            text = {
                Text(
                    text = stringResource(R.string.chat_stop_generation_desc),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStopConfirmDialog = false
                        viewModel.stopStreaming()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.chat_stop_output),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onError
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirmDialog = false }) {
                    Text(text = stringResource(R.string.chat_cancel), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
            }
        )
    }

    // Command Terminated Action Dialog (When user clicks Stop during command execution)
    terminatedToolDialogState?.let { (toolCall, msgId) ->
        var userFeedback by remember(toolCall.id) { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { viewModel.dismissTerminatedToolDialog() },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Cancel,
                        contentDescription = null,
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.chat_command_terminated),
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.chat_you_stopped_command),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF0D0E15),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "$ ${toolCall.command}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ClaudeTerracotta,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.chat_feedback_prompt),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = userFeedback,
                        onValueChange = { userFeedback = it },
                        placeholder = { Text(stringResource(R.string.chat_feedback_hint), fontSize = 12.5.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3,
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.proceedAfterTermination(toolCall, msgId, userFeedback)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(text = stringResource(R.string.chat_send_proceed), fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissTerminatedToolDialog() }
                ) {
                    Text(text = stringResource(R.string.chat_stop_here), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), fontSize = 12.5.sp)
                }
            }
        )
    }




    // Termux Terminal Inspector Dialog
    if (showTerminalInspector) {
        TerminalInspectorDialog(
            authPreferences = viewModel.authPreferences,
            onDismiss = { showTerminalInspector = false }
        )
    }



    // Fully Working Local Terminal (Termux Shell with close button above)
    if (showLocalTerminalDialog) {
        if (isInFloatingWindow) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(100f),
                color = MaterialTheme.colorScheme.background
            ) {
                LocalTerminalContent(
                    onClose = { showLocalTerminalDialog = false }
                )
            }
        } else {
            LocalTerminalDialog(
                onDismiss = { showLocalTerminalDialog = false }
            )
        }
    }

    // Local Server Output & Logs Dialog
    if (showLocalServerOutputDialog) {
        com.example.gemini.ui.components.LocalServerOutputDialog(
            onDismiss = { showLocalServerOutputDialog = false }
        )
    }

    // Local Tools Setup & Progress Dialog
    if (showLocalToolsInstallDialog) {
        LocalToolsInstallDialog(
            authPreferences = viewModel.authPreferences,
            onOpenTerminal = onNavigateToTerminal,
            onDismiss = { showLocalToolsInstallDialog = false }
        )
    }

    // Raw Request Payload Inspector Dialog (Developer Mode)
    if (showRawPayloadDialog != null) {
        RawPayloadDialog(
            payloadJson = showRawPayloadDialog!!,
            onDismiss = { showRawPayloadDialog = null }
        )
    }

    // Terminal Launcher First-Launch Onboarding Dialog
    if (!hasSeenTerminalLauncherOnboarding && !isInFloatingWindow) {
        com.example.gemini.ui.onboarding.TerminalLauncherOnboardingDialog(
            initialEnabled = remember(context) { com.example.gemini.data.preferences.TerminalLauncherManager.isLauncherEnabled(context) },
            initialStyle = remember(context) { com.example.gemini.data.preferences.TerminalLauncherManager.getLauncherStyle(context) },
            onConfirm = { enabled, style ->
                scope.launch {
                    viewModel.authPreferences.setTerminalLauncherEnabled(enabled)
                    viewModel.authPreferences.setTerminalLauncherStyle(style)
                    viewModel.authPreferences.setHasSeenTerminalLauncherOnboarding(true)
                    com.example.gemini.data.preferences.TerminalLauncherManager.applyLauncherSetting(
                        context = context,
                        enabled = enabled,
                        style = style
                    )
                }
            },
            onDismiss = {
                scope.launch {
                    viewModel.authPreferences.setHasSeenTerminalLauncherOnboarding(true)
                }
            }
        )
    }



    // Attachment Selector Bottom Sheet
    if (showAttachmentSelector) {
        AttachmentSelectorBottomSheet(
            onPickImage = { photoPickerLauncher.launch("image/*") },
            onPickFile = { filePickerLauncher.launch("*/*") },
            onDismiss = { showAttachmentSelector = false }
        )
    }

    // Chat Telemetry & Tokens Dialog (Developer Mode)
    if (showChatTelemetryDialog) {
        ChatTelemetryDialog(
            conversation = currentConv,
            messages = messages,
            onDismiss = { showChatTelemetryDialog = false }
        )
    }

    // Markdown Document Fullscreen Viewer Modal (.md files)
    activeMarkdownDoc?.let { (docPath, docContent) ->
        MarkdownDocViewerModal(
            filePath = docPath,
            content = docContent,
            onDismiss = { activeMarkdownDoc = null },
            onOpenInIde = { path ->
                activeMarkdownDoc = null
                scope.launch {
                    val content = TermuxDaemonManager.readEditorText(File(path)) ?: docContent
                    TermuxDaemonManager.openOrSelectTab(path, File(path).name, content)
                    onNavigateToIde()
                }
            }
        )
    }

    // External / Shared Incoming Markdown Document Viewer
    incomingMarkdownPreview?.let { (docPath, docContent) ->
        MarkdownDocViewerModal(
            filePath = docPath,
            content = docContent,
            onDismiss = { viewModel.dismissIncomingMarkdownPreview() },
            onOpenInIde = { path ->
                viewModel.dismissIncomingMarkdownPreview()
                scope.launch {
                    val content = TermuxDaemonManager.readEditorText(File(path)) ?: docContent
                    TermuxDaemonManager.openOrSelectTab(path, File(path).name, content)
                    onNavigateToIde()
                }
            }
        )
    }

    // Shared Conversation Viewer Modal (.antigem / .jsonl shared chats)
    sharedConversationPreview?.let { previewData ->
        SharedChatViewerModal(
            data = previewData,
            onDismiss = { viewModel.dismissSharedConversation() }
        )
    }

    if (isSharedConversationLoading) {
        SharedChatLoadingDialog(
            onCancel = { viewModel.cancelSharedConversationLoading() }
        )
    }

    // File Details & Quick Action Dialog (Long press / metadata)
    activeFileDetailsPath?.let { path ->
        FileDetailsDialog(
            filePath = path,
            onDismiss = { activeFileDetailsPath = null },
            onOpenInIde = { filePath ->
                activeFileDetailsPath = null
                scope.launch {
                    val content = TermuxDaemonManager.readEditorText(File(filePath))
                        ?: (IdeApiClient.readFile(filePath) ?: "")
                    TermuxDaemonManager.openOrSelectTab(filePath, File(filePath).name, content)
                    onNavigateToIde()
                }
            },
            onOpenMarkdownViewer = { filePath ->
                activeFileDetailsPath = null
                scope.launch {
                    val content = TermuxDaemonManager.readEditorText(File(filePath))
                        ?: (IdeApiClient.readFile(filePath) ?: "")
                    activeMarkdownDoc = filePath to content
                }
            }
        )
    }

    if (showProjectPickerDialog) {
        val currentConvPath = currentConv?.workspaceUri?.removePrefix("file://")?.trimEnd('/') ?: ""
        val activeProj = if (currentConvPath.isNotBlank()) {
            usedProjects.find { it.path == currentConvPath } ?: ProjectItem(File(currentConvPath).name, currentConvPath)
        } else null

        ProjectPickerDialog(
            projects = usedProjects,
            activeProject = activeProj,
            onSelectProject = { proj ->
                TermuxDaemonManager.setActiveProject(proj)
                viewModel.onProjectChanged(proj?.path ?: "")
                showProjectPickerDialog = false
            },
            onBrowseFolder = {
                showProjectPickerDialog = false
                showWorkspaceFolderBrowserDialog = true
            },
            onCloneRepo = {
                showProjectPickerDialog = false
                showGitCloneDialog = true
            },
            onRefresh = {
                scope.launch {
                    TermuxDaemonManager.loadProjects(conversations)
                }
            },
            onDismiss = { showProjectPickerDialog = false }
        )
    }

    if (showGitCloneDialog) {
        com.example.gemini.ui.components.GitCloneDialog(
            onCloned = { clonedProj ->
                showGitCloneDialog = false
                TermuxDaemonManager.setActiveProject(clonedProj)
                viewModel.onProjectChanged(clonedProj.path)
            },
            onDismiss = { showGitCloneDialog = false }
        )
    }

    if (showWorkspaceFolderBrowserDialog) {
        FileManagerDialog(
            initialPath = "~",
            onOpenAsProject = { selectedProj ->
                showWorkspaceFolderBrowserDialog = false
                TermuxDaemonManager.setActiveProject(selectedProj)
                viewModel.onProjectChanged(selectedProj.path)
            },
            onDismiss = { showWorkspaceFolderBrowserDialog = false }
        )
    }

    // Right-side Artifacts Drawer Modal Overlay (Opened via topbar/message button, 0 gesture conflicts, standard LTR)
    AnimatedVisibility(
        visible = showArtifactsDrawer,
        enter = fadeIn(animationSpec = tween(220)),
        exit = fadeOut(animationSpec = tween(200)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(90000f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { showArtifactsDrawer = false }
        ) {
            AnimatedVisibility(
                visible = showArtifactsDrawer,
                enter = slideInHorizontally(
                    initialOffsetX = { it },
                    animationSpec = tween(260, easing = FastOutSlowInEasing)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { it },
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.85f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* Absorb clicks */ }
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 16.dp
                ) {
                    ArtifactsDrawerContent(
                        artifacts = artifacts,
                        onClose = { showArtifactsDrawer = false }
                    )
                }
            }
        }
    }

    // Bottom-Level Floating Toast Banner (Renders above all drawers, sidebar, dialogs, and scaffolds)
    AnimatedVisibility(
        visible = currentToast != null,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(99999f)
    ) {
        currentToast?.let { toast ->
            ChatToastBanner(
                toast = toast,
                onDismiss = { currentToast = null },
                modifier = Modifier
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.imeAnimationTarget)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }

    // Bottom-Level SnackbarHost (Renders above all drawers, sidebar, dialogs, and scaffolds with Open button)
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.imeAnimationTarget)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .zIndex(99999f)
    ) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(12.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
            actionColor = ClaudeTerracotta,
            actionContentColor = ClaudeTerracotta,
            dismissActionContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // Network Inspector Dialog (DevTools from Settings)
    if (showNetworkInspectorDialog) {
        com.example.gemini.ui.components.NetworkInspectorDialog(
            onDismiss = { showNetworkInspectorDialog = false }
        )
    }

    // Floating theme picker: above the sidebar and the chat, touches outside it still reach them
    if (showThemePanel) {
        com.example.gemini.ui.settings.ThemeQuickPanel(
            themeMode = themeMode,
            onSetThemeMode = { viewModel.setThemeMode(it) },
            onClose = { showThemePanel = false },
            modifier = Modifier.align(Alignment.BottomCenter).zIndex(9999f)
        )
    }
    } // End of Box
    } // End of CompositionLocalProvider
} // End of fun ChatScreen

@Composable
fun ChatToastBanner(
    toast: ChatToast,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when (toast.type) {
        ChatToastType.SUCCESS -> Color(0xFF143324)
        ChatToastType.ERROR -> Color(0xFF381919)
        ChatToastType.INFO -> Color(0xFF1F222A)
    }
    val borderColor = when (toast.type) {
        ChatToastType.SUCCESS -> Color(0xFF34D399).copy(alpha = 0.7f)
        ChatToastType.ERROR -> Color(0xFFF87171).copy(alpha = 0.7f)
        ChatToastType.INFO -> ClaudeTerracotta.copy(alpha = 0.7f)
    }
    val iconColor = when (toast.type) {
        ChatToastType.SUCCESS -> Color(0xFF34D399)
        ChatToastType.ERROR -> Color(0xFFF87171)
        ChatToastType.INFO -> ClaudeTerracotta
    }
    val icon = when (toast.type) {
        ChatToastType.SUCCESS -> Icons.Outlined.CheckCircle
        ChatToastType.ERROR -> Icons.Outlined.ErrorOutline
        ChatToastType.INFO -> Icons.Outlined.Info
    }
    val textColor = Color(0xFFF9FAFB)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 12.dp, shape = RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = toast.message,
                color = textColor,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.chat_dismiss),
                    tint = textColor.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

enum class MessageActionType { EDIT, RETRY }
data class PendingMessageAction(val type: MessageActionType, val message: ChatMessage)

/**
 * The commands DeepSeek Harness registers itself. Everything else that starts with `/` reaches it as prose, so the chat
 * suggests exactly these four instead of the app's own list.
 */
private fun dshSlashItems(
    context: android.content.Context,
    skills: List<com.example.gemini.data.agent.dsh.DshSkills.Skill> = emptyList(),
) = buildList {
    // The harness's own commands: it runs these through session/query, and `/compact` / `/plan` run on a tap.
    add(com.example.gemini.data.remote.SlashCommandItem(
        name = "compact",
        command = "/compact",
        description = context.getString(R.string.chat_dsh_compact),
        type = "command"
    ))
    add(com.example.gemini.data.remote.SlashCommandItem(
        name = "permission",
        command = "/permission",
        description = context.getString(R.string.chat_dsh_permission),
        type = "command",
        argumentHint = "[mode]"
    ))
    add(com.example.gemini.data.remote.SlashCommandItem(
        name = "plan",
        command = "/plan",
        description = context.getString(R.string.chat_plan_active),
        type = "command"
    ))
    add(com.example.gemini.data.remote.SlashCommandItem(
        name = "goal",
        command = "/goal",
        description = context.getString(R.string.chat_dsh_goal),
        type = "command",
        argumentHint = "[goal]"
    ))
    // The app's own: they open a screen and are answered before the text reaches the harness.
    add(com.example.gemini.data.remote.SlashCommandItem(
        name = "model",
        command = "/model",
        description = context.getString(R.string.chat_dsh_model),
        type = "app"
    ))
    add(com.example.gemini.data.remote.SlashCommandItem(
        name = "settings",
        command = "/settings",
        description = context.getString(R.string.chat_dsh_settings),
        type = "app"
    ))
    add(com.example.gemini.data.remote.SlashCommandItem(
        name = "mcp",
        command = "/mcp",
        description = context.getString(R.string.chat_dsh_mcp),
        type = "app"
    ))
    add(com.example.gemini.data.remote.SlashCommandItem(
        name = "new",
        command = "/new",
        description = context.getString(R.string.chat_dsh_new),
        type = "app"
    ))
    // Skills on disk are commands to the harness: `/verification-loop` with an argument hint, so a tap inserts it.
    skills.forEach { skill ->
        add(com.example.gemini.data.remote.SlashCommandItem(
            name = skill.name,
            command = "/${skill.name}",
            description = skill.description.ifBlank { context.getString(R.string.chat_dsh_skill) },
            type = "skill",
            argumentHint = "[…]"
        ))
    }
}

private fun flattenFileNodes(nodes: List<com.example.gemini.data.daemon.FileNode>): List<com.example.gemini.data.daemon.FileNode> {
    val result = mutableListOf<com.example.gemini.data.daemon.FileNode>()
    for (node in nodes) {
        if (!node.isDir) {
            result.add(node)
        }
        if (node.children.isNotEmpty()) {
            result.addAll(flattenFileNodes(node.children))
        }
    }
    return result
}


