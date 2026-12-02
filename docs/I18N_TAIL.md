# I18N Tail Audit — hardcoded literals in the Android UI

Scope: `app/src/main/java/com/example/gemini/ui` (all `*.kt`).
Patterns scanned: `Text("...")`, `text = "..."`, `contentDescription = "..."`,
`Toast.makeText(..., "...")`, `label = "..."`, `title = "..."`.

Verdicts:
- **translate** — a person reads this in the UI; must become a string resource.
- **keep** — the code consumes it (symbol / id / key / URL / regex / path / brand /
  log or clipboard tag / animation label / dynamic value / magic sentinel). Reason given.

Every row below corresponds to exactly one literal found in the source; line numbers are exact.

---

## agents/AccountsUi.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| agents/AccountsUi.kt:217 | `Accounts` | translate | — |
| agents/AccountsUi.kt:468 | `Rename account` | translate | — |
| agents/AccountsUi.kt:477 | `Name` | translate | — |
| agents/AccountsUi.kt:487 | `Save` | translate | — |
| agents/AccountsUi.kt:490 | `Cancel` | translate | — |

## agents/AgentApprovalPanel.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| agents/AgentApprovalPanel.kt:115 | `approval` | keep | animation label (AnimatedContent) |
| agents/AgentApprovalPanel.kt:168 | `Allow all $count` | translate | — |
| agents/AgentApprovalPanel.kt:174 | `Deny all $count` | translate | — |
| agents/AgentApprovalPanel.kt:245 | `Back` | translate | — |
| agents/AgentApprovalPanel.kt:271 | `${item.denyLabel}…` | keep | dynamic value + ellipsis glyph |
| agents/AgentApprovalPanel.kt:288 | `Always…` | translate | — |

## agents/AgentQuestionPanel.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| agents/AgentQuestionPanel.kt:139 | `${question.agent.label()} has ... questions` | translate | — |
| agents/AgentQuestionPanel.kt:158 | `${page + 1} of ${questions.size}` | translate | — |
| agents/AgentQuestionPanel.kt:175 | `question_page` | keep | animation label |
| agents/AgentQuestionPanel.kt:224 | `Your answer` | translate | — |
| agents/AgentQuestionPanel.kt:245 | `Back` | translate | — |

## agents/AgentSheetUi.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| agents/AgentSheetUi.kt:69 | `sheet_refresh` | keep | animation label |
| agents/AgentSheetUi.kt:70 | `sheet_refresh_angle` | keep | animation label |

## agents/AgentStatusUi.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| agents/AgentStatusUi.kt:178 | `Ready` | translate | — |
| agents/AgentStatusUi.kt:233 | `agent_dot` | keep | animation label |
| agents/AgentStatusUi.kt:234 | `agent_dot_alpha` | keep | animation label |
| agents/AgentStatusUi.kt:264 | `✻` | keep | glyph |
| agents/AgentStatusUi.kt:265 | `☤` | keep | glyph |
| agents/AgentStatusUi.kt:266 | `</>` | keep | glyph |
| agents/AgentStatusUi.kt:267 | `DS` | keep | glyph |
| agents/AgentStatusUi.kt:399 | `Server logs` | translate | — |
| agents/AgentStatusUi.kt:415 | `Restart server` | translate | — |

## agents/HermesModelSheet.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| agents/HermesModelSheet.kt:188 | `Modele disponibile` | translate | — |
| agents/HermesModelSheet.kt:242 | `Nous Research · gratuit` | translate | — |
| agents/HermesModelSheet.kt:243 | `Conectează contul Nous...` | translate | — |
| agents/HermesModelSheet.kt:253 | `Modele disponibile` | translate | — |
| agents/HermesModelSheet.kt:266 | `Scanare` | translate | — |

## agents/HermesSettingsScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| agents/HermesSettingsScreen.kt:108 | `Back` | translate | a11y contentDescription |
| agents/HermesSettingsScreen.kt:110 | `Hermes Agent` | translate | — |
| agents/HermesSettingsScreen.kt:124 | `Hermes Agent Binary Path` | translate | — |
| agents/HermesSettingsScreen.kt:125 | `~/.local/bin/hermes` | keep | filesystem path/technical sample |

## agents/NousLoginDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| agents/NousLoginDialog.kt:52 | `Conectare la Nous` | translate | — |
| agents/NousLoginDialog.kt:60 | `Aprobă conectarea în pagina Nous.` | translate | — |
| agents/NousLoginDialog.kt:62 | `Codul tău` | translate | — |
| agents/NousLoginDialog.kt:67 | `Deschide din nou pagina` | translate | — |
| agents/NousLoginDialog.kt:72 | `Încearcă din nou` | translate | — |
| agents/NousLoginDialog.kt:74 | `Stare autentificare: ${login.state}` | translate | — |

## browser/BrowserExtensionManager.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| browser/BrowserExtensionManager.kt:213 | `[date] starting: ...` | keep | log file content |
| browser/BrowserExtensionManager.kt:217 | `failed to launch node: ${e}` | keep | log file content |
| browser/BrowserExtensionManager.kt:231 | `host exited with code $code` | keep | log file content |

## browser/BrowserScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| browser/BrowserScreen.kt:633 | `${tabs.size.coerceAtLeast(1)}` | keep | dynamic count value |
| browser/BrowserScreen.kt:845 | `progress` | keep | animation label |
| browser/BrowserScreen.kt:1207 | `https://github.com` | keep | URL sample placeholder |
| browser/BrowserScreen.kt:1299 | `G` | keep | glyph |
| browser/BrowserScreen.kt:1308 | `▶` | keep | glyph |
| browser/BrowserScreen.kt:1461 | `${tabs.size}` | keep | dynamic count value |
| browser/BrowserScreen.kt:1931 | `[${log.level}] ${log.message}` | keep | log line formatting |

## browser/BrowserSessionManager.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| browser/BrowserSessionManager.kt:383 | `Google` | keep | brand |
| browser/BrowserSessionManager.kt:384 | `YouTube` | keep | brand |
| browser/BrowserSessionManager.kt:950 | `New Tab` | translate | — |
| browser/BrowserSessionManager.kt:967 | `New Tab` | translate | — |

## bubble/FloatingBubbleView.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| bubble/FloatingBubbleView.kt:55 | `bubble_press_scale` | keep | animation label |

## chat/ChatScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| chat/ChatScreen.kt:2789 | `$ ${toolCall.command}` | keep | shell prompt + dynamic command |

## chat/SlashCommandOverlay.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| chat/SlashCommandOverlay.kt:106 | `${list.size}` | keep | dynamic count value |

## claude/ClaudeProvidersPage.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| claude/ClaudeProvidersPage.kt:891 | `https://api.example.com/anthropic` | keep | URL sample placeholder |
| claude/ClaudeProvidersPage.kt:983 | `https://api.example.com/v1/models` | keep | URL sample placeholder |
| claude/ClaudeProvidersPage.kt:1139 | `X-Title: AntiGem\nHTTP-Referer: ...` | keep | HTTP header sample |
| claude/ClaudeProvidersPage.kt:1144 | `CLAUDE_CODE_MAX_OUTPUT_TOKENS=8192` | keep | env var sample |
| claude/ClaudeProvidersPage.kt:1657 | `limit` | keep | technical field/param name |
| claude/ClaudeProvidersPage.kt:1819 | `https://api.example.com/anthropic` | keep | URL sample placeholder |

## claude/ClaudeSettingsScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| claude/ClaudeSettingsScreen.kt:267 | `Claude Code CLI` | translate | — |
| claude/ClaudeSettingsScreen.kt:558 | `Bash(npm run test *)` | keep | shell/regex sample placeholder |
| claude/ClaudeSettingsScreen.kt:966 | `npx -y @modelcontextprotocol/server-...` | keep | shell command sample placeholder |
| claude/ClaudeSettingsScreen.kt:1147 | `owner/repo` | keep | repo format sample placeholder |

## components/AgentPicker.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/AgentPicker.kt:128 | `DeepSeek` | keep | brand |
| components/AgentPicker.kt:141 | `Claude` | keep | brand |
| components/AgentPicker.kt:154 | `OpenCode` | keep | brand |
| components/AgentPicker.kt:167 | `Hermes` | keep | brand |

## components/AgentToolCallCard.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/AgentToolCallCard.kt:177 | `tool_chevron_rotation` | keep | animation label |
| components/AgentToolCallCard.kt:546 | `Tool Output` | keep | clipboard (ClipData) tag |

## components/AppPermissionsDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/AppPermissionsDialog.kt:216 | `Welcome to AntiGem` | translate | — |
| components/AppPermissionsDialog.kt:226 | `Configure your permissions...` | translate | — |
| components/AppPermissionsDialog.kt:246 | `Notifications & Service` | translate | — |
| components/AppPermissionsDialog.kt:265 | `Storage & /sdcard` | translate | — |
| components/AppPermissionsDialog.kt:278 | `Microphone & Voice` | translate | — |
| components/AppPermissionsDialog.kt:299 | `👉 Please enable Notifications above to proceed` | translate | — |
| components/AppPermissionsDialog.kt:452 | `Permission active` | translate | — |
| components/AppPermissionsDialog.kt:470 | `Grant Access` | translate | — |

## components/ArtifactDownloadHelper.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ArtifactDownloadHelper.kt:37 | `No artifact file to download` | translate | toast |
| components/ArtifactDownloadHelper.kt:57 | `$fileName saved to Downloads/AntiGem` | translate | toast |
| components/ArtifactDownloadHelper.kt:60 | `Failed to download $fileName` | translate | toast |
| components/ArtifactDownloadHelper.kt:74 | `No app found to open file` | translate | toast |

## components/AttachmentSelectorBottomSheet.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/AttachmentSelectorBottomSheet.kt:46 | `Add to Chat` | translate | — |
| components/AttachmentSelectorBottomSheet.kt:56 | `Photo / Image` | translate | — |
| components/AttachmentSelectorBottomSheet.kt:57 | `Attach an image for multimodal vision & analysis` | translate | — |
| components/AttachmentSelectorBottomSheet.kt:69 | `Document / File` | translate | — |
| components/AttachmentSelectorBottomSheet.kt:70 | `Attach a PDF, text, or binary file...` | translate | — |

## components/ChatAudioPlayer.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ChatAudioPlayer.kt:257 | `playPauseIcon` | keep | animation label |
| components/ChatAudioPlayer.kt:296 | `${formatAudioMs(...)} / ${formatAudioMs(...)}` | keep | dynamic timestamp value |

## components/ChatCommandRunDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ChatCommandRunDialog.kt:109 | `Run in terminal` | translate | — |
| components/ChatCommandRunDialog.kt:110 | `Opens a new terminal session. Edit the command if needed.` | translate | — |
| components/ChatCommandRunDialog.kt:121 | `$ ` | keep | shell prompt glyph |
| components/ChatCommandRunDialog.kt:154 | `Cancel` | translate | — |
| components/ChatCommandRunDialog.kt:164 | `Run` | translate | — |

## components/ChatInputBar.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ChatInputBar.kt:613 | `recPulse` | keep | animation label |
| components/ChatInputBar.kt:621 | `recAlpha` | keep | animation label |
| components/ChatInputBar.kt:1159 | `$pct%` | keep | dynamic value |

## components/ChatTelemetryDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ChatTelemetryDialog.kt:80 | `Chat Telemetry & Tokens` | translate | — |
| components/ChatTelemetryDialog.kt:89 | `Aggregated usage telemetry for "...":` | translate | — |
| components/ChatTelemetryDialog.kt:114 | `Input Tokens` | translate | — |
| components/ChatTelemetryDialog.kt:121 | `Output Tokens` | translate | — |
| components/ChatTelemetryDialog.kt:134 | `Cache Read Hits` | translate | — |
| components/ChatTelemetryDialog.kt:141 | `Total Consumption` | translate | — |
| components/ChatTelemetryDialog.kt:159 | `Conversation Stats` | translate | — |
| components/ChatTelemetryDialog.kt:166 | `Active Model` | translate | — |
| components/ChatTelemetryDialog.kt:167 | `User Turns` / `$userMessagesCount turns` | translate | — |
| components/ChatTelemetryDialog.kt:168 | `Model Responses` / `$assistantMessagesCount responses` | translate | — |
| components/ChatTelemetryDialog.kt:169 | `Tools Executed` / `$toolsExecutedCount tools` | translate | — |
| components/ChatTelemetryDialog.kt:170 | `Active Context Summary` / `Active`/`None` | translate | — |
| components/ChatTelemetryDialog.kt:171 | `Custom System Prompt` / `Configured`/`Default` | translate | — |
| components/ChatTelemetryDialog.kt:198 | `Chat System Prompt` | translate | — |
| components/ChatTelemetryDialog.kt:216 | `Edit` | translate | — |
| components/ChatTelemetryDialog.kt:231 | `Close` | translate | — |

## components/ChoiceQuestionnaireCard.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ChoiceQuestionnaireCard.kt:67 | `Questionnaire` | translate | — |
| components/ChoiceQuestionnaireCard.kt:129 | `Preferences Submitted` | translate | — |
| components/ChoiceQuestionnaireCard.kt:159 | `Q:` | keep | glyph label |
| components/ChoiceQuestionnaireCard.kt:183 | `↳ A:` | keep | glyph label |
| components/ChoiceQuestionnaireCard.kt:270 | `Cancel` | translate | — |
| components/ChoiceQuestionnaireCard.kt:294 | `Skip` | translate | — |
| components/ChoiceQuestionnaireCard.kt:410 | `Multi-select` | translate | — |
| components/ChoiceQuestionnaireCard.kt:425 | `$questionNumber of $totalQuestions` | translate | — |
| components/ChoiceQuestionnaireCard.kt:469 | `Other (write your answer)` | translate | — |
| components/ChoiceQuestionnaireCard.kt:492 | `Type your custom answer here...` | translate | — |
| components/ChoiceQuestionnaireCard.kt:552 | `$index` | keep | dynamic value |
| components/ChoiceQuestionnaireCard.kt:739 | `+${... - 3} more` | translate | — |
| components/ChoiceQuestionnaireCard.kt:742 | `Answer in the panel above the message box.` | translate | — |

## components/CodeBlock.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/CodeBlock.kt:236 | `•  $lineCount lines` | translate | — |
| components/CodeBlock.kt:271 | `Code` | translate | — |
| components/CodeBlock.kt:296 | `Preview` | translate | — |
| components/CodeBlock.kt:355 | `Copied Code` | keep | clipboard (ClipData) tag |
| components/CodeBlock.kt:365 | `Copied` | translate | a11y contentDescription |
| components/CodeBlock.kt:372 | `Copy code` | translate | a11y contentDescription |
| components/CodeBlock.kt:387 | `Run in terminal` | translate | a11y contentDescription |
| components/CodeBlock.kt:532 | `Close` | translate | a11y contentDescription |
| components/CodeBlock.kt:552 | `Code` | translate | — |
| components/CodeBlock.kt:566 | `Preview` | translate | — |
| components/CodeBlock.kt:576 | `Reload` | translate | a11y contentDescription |
| components/CodeBlock.kt:592 | `Copied Code` | keep | clipboard (ClipData) tag |
| components/CodeBlock.kt:600 | `Copy code` | translate | a11y contentDescription |

## components/ConnectionStatusBadge.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ConnectionStatusBadge.kt:72 | `Bridge Status` | translate | — |
| components/ConnectionStatusBadge.kt:78 | `Status: $labelText` | translate | — |
| components/ConnectionStatusBadge.kt:85 | `Endpoint: $bridgeUrl` | translate | — |
| components/ConnectionStatusBadge.kt:94 | `Active Worker Instances (${...}):` | translate | — |
| components/ConnectionStatusBadge.kt:103 | `No active warm processes in RAM.` | translate | — |
| components/ConnectionStatusBadge.kt:128 | `PID: ${inst.pid}` | translate | — |
| components/ConnectionStatusBadge.kt:135 | `Chat: ... ¦ Uptime: ...` | translate | — |
| components/ConnectionStatusBadge.kt:154 | `Reconnect` | translate | — |
| components/ConnectionStatusBadge.kt:159 | `Close` | translate | — |

## components/ContextSummaryCard.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ContextSummaryCard.kt:297 | `Summarize` | translate | — |
| components/ContextSummaryCard.kt:345 | `Summarizing context with $modelName...` | translate | — |
| components/ContextSummaryCard.kt:355 | `⏳ Queued: "..." (will send immediately after summary)` | translate | — |
| components/ContextSummaryCard.kt:398 | `Edit Context Memory` | translate | — |
| components/ContextSummaryCard.kt:407 | `Modify or add custom notes...` | translate | — |
| components/ContextSummaryCard.kt:435 | `Cancel` | translate | — |
| components/ContextSummaryCard.kt:443 | `Save Summary` | translate | — |

## components/ConversationExportHelper.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ConversationExportHelper.kt:126 | `No app found to open file` | translate | toast |

## components/ConversationLoadingSkeleton.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ConversationLoadingSkeleton.kt:60 | `Waking up Antigravity...` | translate | — |
| components/ConversationLoadingSkeleton.kt:70 | `The background AI engine is starting up...` | translate | — |
| components/ConversationLoadingSkeleton.kt:108 | `Waking up Antigravity...` | translate | — |
| components/ConversationLoadingSkeleton.kt:118 | `Your chats will appear as soon as the engine connects.` | translate | — |
| components/ConversationLoadingSkeleton.kt:134 | `shimmerTransition` | keep | animation label |
| components/ConversationLoadingSkeleton.kt:142 | `shimmerTranslate` | keep | animation label |
| components/ConversationLoadingSkeleton.kt:383 | `Sign in to Antigravity` | translate | — |
| components/ConversationLoadingSkeleton.kt:393 | `Please sign in to send messages...` | translate | — |
| components/ConversationLoadingSkeleton.kt:418 | `Sign In` | translate | — |
| components/ConversationLoadingSkeleton.kt:464 | `You seem to be offline` | translate | — |
| components/ConversationLoadingSkeleton.kt:471 | `No internet connection detected...` | translate | — |
| components/ConversationLoadingSkeleton.kt:512 | `Checking account status...` | translate | — |
| components/ConversationLoadingSkeleton.kt:522 | `Verifying your sign-in with Antigravity...` | translate | — |
| components/ConversationLoadingSkeleton.kt:564 | `Antigravity is stopped` | translate | — |
| components/ConversationLoadingSkeleton.kt:574 | `The local AI engine is currently stopped...` | translate | — |

## components/ConversationShareHelper.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ConversationShareHelper.kt:237 | `Shared Conversation` | translate | default share title (displayed) |

## components/CustomSystemPromptDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/CustomSystemPromptDialog.kt:186 | `Antigravity System Prompt` | keep | clipboard (ClipData) tag |

## components/FileDetailsDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/FileDetailsDialog.kt:185 | `Type` | translate | — |
| components/FileDetailsDialog.kt:193 | `Location` | translate | — |
| components/FileDetailsDialog.kt:197 | `Copy Path` | translate | a11y actionDescription |
| components/FileDetailsDialog.kt:200 | `Path copied to clipboard` | translate | toast |
| components/FileDetailsDialog.kt:209 | `Parent Directory` | translate | — |
| components/FileDetailsDialog.kt:227 | `Size` | translate | — |
| components/FileDetailsDialog.kt:235 | `Permissions` | translate | — |
| components/FileDetailsDialog.kt:245 | `Last Modified` | translate | — |
| components/FileDetailsDialog.kt:258 | `Close` | translate | — |

## components/FileManagerDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/FileManagerDialog.kt:344 | `›` | keep | glyph |

## components/FloatingDiagnosticsOverlay.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/FloatingDiagnosticsOverlay.kt:96 | `🧵 ${snapshot.activeJvmThreads}` | keep | developer telemetry (dynamic) |
| components/FloatingDiagnosticsOverlay.kt:104 | `⚡${...}r` | keep | developer telemetry (dynamic) |
| components/FloatingDiagnosticsOverlay.kt:113 | `⏳${...}q` | keep | developer telemetry (dynamic) |
| components/FloatingDiagnosticsOverlay.kt:122 | `🔌${...}c` | keep | developer telemetry (dynamic) |
| components/FloatingDiagnosticsOverlay.kt:148 | `Thread Groups: ${...}` | keep | developer telemetry HUD |
| components/FloatingDiagnosticsOverlay.kt:160 | `AgyGrpc Hub:` | keep | developer telemetry HUD |
| components/FloatingDiagnosticsOverlay.kt:167 | `Run=... ¦ Q=... ¦ Pool=...` | keep | developer telemetry HUD |
| components/FloatingDiagnosticsOverlay.kt:180 | `IDE Bridge:` | keep | developer telemetry HUD |
| components/FloatingDiagnosticsOverlay.kt:187 | `Run=... ¦ Q=... ¦ Pool=...` | keep | developer telemetry HUD |
| components/FloatingDiagnosticsOverlay.kt:197 | `Blocked Socket Reads:` | keep | developer telemetry HUD |
| components/FloatingDiagnosticsOverlay.kt:205 | `• $trace` | keep | developer telemetry HUD |
| components/FloatingDiagnosticsOverlay.kt:225 | `Hide HUD` | translate | — |

## components/FloatingNetworkInspectorBubble.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/FloatingNetworkInspectorBubble.kt:97 | `Network Inspector` | translate | a11y contentDescription |
| components/FloatingNetworkInspectorBubble.kt:105 | `${logs.size}` | keep | dynamic count value |
| components/FloatingNetworkInspectorBubble.kt:130 | `$activeStreams stream` | keep | metric widget (dynamic) |
| components/FloatingNetworkInspectorBubble.kt:146 | `$errorCount err` | keep | metric widget (dynamic) |

## components/FloatingSwitcherWidget.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/FloatingSwitcherWidget.kt:225 | `Expand Switcher` | translate | a11y contentDescription |
| components/FloatingSwitcherWidget.kt:248 | `Collapse Switcher` | translate | a11y contentDescription |
| components/FloatingSwitcherWidget.kt:385 | `Collapse Switcher` | translate | a11y contentDescription |

## components/FloatingTerminalInspector.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/FloatingTerminalInspector.kt:443 | `$` | keep | shell prompt glyph |
| components/FloatingTerminalInspector.kt:553 | `$ ${command.command}` | keep | shell prompt + dynamic command |
| components/FloatingTerminalInspector.kt:563 | `${command.durationMs}ms` | keep | dynamic value |
| components/FloatingTerminalInspector.kt:578 | `exit ${command.exitCode}` | keep | dynamic value |
| components/FloatingTerminalInspector.kt:603 | `Output` | keep | clipboard (ClipData) tag |

## components/FloatingVideoPlayerOverlay.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/FloatingVideoPlayerOverlay.kt:202 | `$posFormatted / $durFormatted` | keep | dynamic timestamp value |
| components/FloatingVideoPlayerOverlay.kt:220 | `Collapse` | translate | a11y contentDescription |
| components/FloatingVideoPlayerOverlay.kt:236 | `Stop & Close` | translate | a11y contentDescription |
| components/FloatingVideoPlayerOverlay.kt:261 | `-10s` | keep | seek offset (dynamic) |
| components/FloatingVideoPlayerOverlay.kt:299 | `+10s` | keep | seek offset (dynamic) |

## components/FullScreenImageDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/FullScreenImageDialog.kt:177 | `Close` | translate | a11y contentDescription |
| components/FullScreenImageDialog.kt:207 | `Reset Zoom` | translate | a11y contentDescription |
| components/FullScreenImageDialog.kt:232 | `Download` | translate | a11y contentDescription |

## components/GitCloneDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/GitCloneDialog.kt:226 | `https://github.com/owner/repo` | keep | URL sample placeholder |

## components/ImageDownloadHelper.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ImageDownloadHelper.kt:41 | `No image to download` | translate | toast |
| components/ImageDownloadHelper.kt:61 | `Image saved to Downloads/AntiGem` | translate | toast |
| components/ImageDownloadHelper.kt:64 | `Failed to save image` | translate | toast |
| components/ImageDownloadHelper.kt:74 | `No video to download` | translate | toast |
| components/ImageDownloadHelper.kt:80 | `Video saved to Downloads/AntiGem` | translate | toast |
| components/ImageDownloadHelper.kt:82 | `Failed to save video` | translate | toast |
| components/ImageDownloadHelper.kt:147 | `No app found to open image` | translate | toast |

## components/InteractiveUiView.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/InteractiveUiView.kt:58 | `Interactive UI` | keep | clipboard (ClipData) tag |

## components/LocalServerOutputDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/LocalServerOutputDialog.kt:178 | `Server log` | keep | clipboard (ClipData) tag |
| components/LocalServerOutputDialog.kt:186 | `Copy log` | translate | a11y contentDescription |
| components/LocalServerOutputDialog.kt:200 | `Restart Server` | translate | a11y contentDescription |
| components/LocalServerOutputDialog.kt:214 | `Stop Server` | translate | a11y contentDescription |
| components/LocalServerOutputDialog.kt:228 | `Close` | translate | a11y contentDescription |
| components/LocalServerOutputDialog.kt:361 | `No bridge process running.\nTap 'Restart' above to run agy_ide_bridge` | translate | — |

## components/LocalTerminalDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/LocalTerminalDialog.kt:660 | `ESC` | keep | key cap |
| components/LocalTerminalDialog.kt:663 | `/` | keep | key cap |
| components/LocalTerminalDialog.kt:666 | `-` | keep | key cap |
| components/LocalTerminalDialog.kt:669 | `HOME` | keep | key cap |
| components/LocalTerminalDialog.kt:672 | `↑` | keep | glyph |
| components/LocalTerminalDialog.kt:675 | `END` | keep | key cap |
| components/LocalTerminalDialog.kt:678 | `PGUP` | keep | key cap |
| components/LocalTerminalDialog.kt:688 | `↹` | keep | glyph |
| components/LocalTerminalDialog.kt:692 | `CTRL` | keep | key cap |
| components/LocalTerminalDialog.kt:704 | `ALT` | keep | key cap |
| components/LocalTerminalDialog.kt:715 | `←` | keep | glyph |
| components/LocalTerminalDialog.kt:718 | `↓` | keep | glyph |
| components/LocalTerminalDialog.kt:721 | `→` | keep | glyph |
| components/LocalTerminalDialog.kt:724 | `PGDN` | keep | key cap |

## components/MarkdownContent.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/MarkdownContent.kt:287 | `${block.number} ` | keep | dynamic value |
| components/MarkdownContent.kt:1283 | `details_arrow` | keep | animation label |
| components/MarkdownContent.kt:2051 | `YouTube` | keep | brand |

## components/MessageBubble.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/MessageBubble.kt:767 | `$phrase$dots` | keep | dynamic value |

## components/ModelScanSheet.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ModelScanSheet.kt:284 | `Search models` | translate | — |
| components/ModelScanSheet.kt:363 | `fastest` | translate | — |

## components/ProjectPickerBottomSheet.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ProjectPickerBottomSheet.kt:120 | `Select Workspace` | translate | — |
| components/ProjectPickerBottomSheet.kt:126 | `${projects.size} available workspace...` | translate | — |
| components/ProjectPickerBottomSheet.kt:141 | `Refresh` | translate | a11y contentDescription |
| components/ProjectPickerBottomSheet.kt:154 | `Close` | translate | a11y contentDescription |
| components/ProjectPickerBottomSheet.kt:212 | `General (No Workspace)` | translate | — |
| components/ProjectPickerBottomSheet.kt:224 | `Active` | translate | — |
| components/ProjectPickerBottomSheet.kt:234 | `Chat without attaching to a directory` | translate | — |
| components/ProjectPickerBottomSheet.kt:249 | `Selected` | translate | a11y contentDescription |
| components/ProjectPickerBottomSheet.kt:315 | `Active` | translate | — |
| components/ProjectPickerBottomSheet.kt:342 | `Selected` | translate | a11y contentDescription |
| components/ProjectPickerBottomSheet.kt:376 | `Use Git Repository...` | translate | — |
| components/ProjectPickerBottomSheet.kt:405 | `Browse or Open Other Folder...` | translate | — |

## components/RawPayloadDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/RawPayloadDialog.kt:91 | `Raw Request Payload` | translate | — |
| components/RawPayloadDialog.kt:106 | `Toggle Wrap` | translate | a11y contentDescription |
| components/RawPayloadDialog.kt:123 | `Formatted JSON payload transmitted to Google CloudCode API:` | translate | — |
| components/RawPayloadDialog.kt:175 | `Raw Payload JSON` | keep | clipboard (ClipData) tag |
| components/RawPayloadDialog.kt:176 | `Formatted JSON copied to clipboard!` | translate | toast |
| components/RawPayloadDialog.kt:183 | `Copy` | translate | a11y contentDescription |
| components/RawPayloadDialog.kt:188 | `Copy JSON` | translate | — |
| components/RawPayloadDialog.kt:196 | `Close` | translate | — |

## components/SelectTextSheet.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/SelectTextSheet.kt:67 | `Select text` | translate | — |
| components/SelectTextSheet.kt:70 | `Copied Response` | keep | clipboard (ClipData) tag |
| components/SelectTextSheet.kt:71 | `Copied response` | translate | toast |

## components/SharedChatViewerModal.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/SharedChatViewerModal.kt:81 | `READ-ONLY` | translate | — |
| components/SharedChatViewerModal.kt:91 | `${data.messages.size} messages · AntiGem Shared Trajectory` | translate | — |
| components/SharedChatViewerModal.kt:105 | `Close` | translate | a11y contentDescription |
| components/SharedChatViewerModal.kt:123 | `No messages found in this trajectory` | translate | — |
| components/SharedChatViewerModal.kt:195 | `Opening Shared Chat` | translate | — |
| components/SharedChatViewerModal.kt:205 | `Reading trajectory steps and conversation messages...` | translate | — |
| components/SharedChatViewerModal.kt:221 | `Don't Open` | translate | — |

## components/SpeechToTextModeDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/SpeechToTextModeDialog.kt:53 | `Speech to Text` | translate | — |
| components/SpeechToTextModeDialog.kt:60 | `Select speech recognition method` | translate | — |
| components/SpeechToTextModeDialog.kt:72 | `Close` | translate | a11y contentDescription |
| components/SpeechToTextModeDialog.kt:83 | `Auto Transcribe` | translate | — |
| components/SpeechToTextModeDialog.kt:84 | `Record a voice clip and convert it into text using AGY transcription` | translate | — |
| components/SpeechToTextModeDialog.kt:94 | `Live Dictation` | translate | — |
| components/SpeechToTextModeDialog.kt:95 | `Stream words in real-time as you speak directly into the chat prompt` | translate | — |
| components/SpeechToTextModeDialog.kt:109 | `Cancel` | translate | — |

## components/SummaryModelPickerDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/SummaryModelPickerDialog.kt:68 | `Summarize Conversation` | translate | — |
| components/SummaryModelPickerDialog.kt:77 | `Select model for summarization:` | translate | — |
| components/SummaryModelPickerDialog.kt:102 | `Failed: $errorMessage` | translate | — |
| components/SummaryModelPickerDialog.kt:163 | `Cancel` | translate | — |
| components/SummaryModelPickerDialog.kt:171 | `Start Summarize` | translate | — |

## components/ThinkingAccordion.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| components/ThinkingAccordion.kt:49 | `thought_chevron_rotation` | keep | animation label |
| components/ThinkingAccordion.kt:89 | `Thinking` | translate | a11y contentDescription |
| components/ThinkingAccordion.kt:105 | `Thinking...` | translate | — |
| components/ThinkingAccordion.kt:122 | `·` | keep | glyph |
| components/ThinkingAccordion.kt:174 | `⏱️ Thought for ${formatDuration(durationMs)}` | translate | — |

## drawer/ArtifactsDrawerContent.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| drawer/ArtifactsDrawerContent.kt:90 | `Artifacts` | translate | — |
| drawer/ArtifactsDrawerContent.kt:102 | `${artifacts.size}` | keep | dynamic count value |
| drawer/ArtifactsDrawerContent.kt:111 | `Generated files, plans & media` | translate | — |
| drawer/ArtifactsDrawerContent.kt:123 | `Close` | translate | a11y contentDescription |
| drawer/ArtifactsDrawerContent.kt:156 | `No artifacts generated yet` | translate | — |
| drawer/ArtifactsDrawerContent.kt:163 | `Plans, walkthroughs, and generated images will appear here.` | translate | — |
| drawer/ArtifactsDrawerContent.kt:336 | `Download to Downloads/AntiGem` | translate | a11y contentDescription |

## drawer/ChatHistoryDrawer.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| drawer/ChatHistoryDrawer.kt:887 | `drawerChatListFade` | keep | animation label |
| drawer/ChatHistoryDrawer.kt:1048 | `${chats.size}` | keep | dynamic count value |
| drawer/ChatHistoryDrawer.kt:1575 | `${subagents.size}` | keep | dynamic count value |

## drawer/ProfileDetailDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| drawer/ProfileDetailDialog.kt:199 | `•  ${authInfo.planName}` | keep | dynamic value |

## ide/DaemonLogsDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| ide/DaemonLogsDialog.kt:60 | `Go Daemon Status & Logs` | translate | — |
| ide/DaemonLogsDialog.kt:64 | `Close` | translate | a11y contentDescription |
| ide/DaemonLogsDialog.kt:128 | `Retry` | translate | a11y contentDescription |
| ide/DaemonLogsDialog.kt:132 | `Retry` | translate | — |
| ide/DaemonLogsDialog.kt:138 | `Live Log Output:` | translate | — |
| ide/DaemonLogsDialog.kt:190 | `Close` | translate | — |

## ide/GitSourceControlView.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| ide/GitSourceControlView.kt:933 | `https://github.com/user/repo.git` | keep | URL sample placeholder |

## ide/IdeExecutionRunner.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| ide/IdeExecutionRunner.kt:211 | `Restart` | translate | a11y contentDescription |
| ide/IdeExecutionRunner.kt:230 | `Stop` | translate | a11y contentDescription |
| ide/IdeExecutionRunner.kt:248 | `Clear` | translate | a11y contentDescription |
| ide/IdeExecutionRunner.kt:261 | `Close` | translate | a11y contentDescription |
| ide/IdeExecutionRunner.kt:410 | `ESC` | keep | key cap |
| ide/IdeExecutionRunner.kt:413 | `TAB` | keep | key cap |
| ide/IdeExecutionRunner.kt:417 | `CTRL` | keep | key cap |
| ide/IdeExecutionRunner.kt:429 | `ALT` | keep | key cap |
| ide/IdeExecutionRunner.kt:440 | `↑` | keep | glyph |
| ide/IdeExecutionRunner.kt:443 | `↓` | keep | glyph |
| ide/IdeExecutionRunner.kt:446 | `←` | keep | glyph |
| ide/IdeExecutionRunner.kt:449 | `→` | keep | glyph |

## ide/IdeScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| ide/IdeScreen.kt:1168 | `Aa` | keep | glyph (font-size sample) |
| ide/IdeScreen.kt:1905 | `python3 "${file}"` | keep | shell command sample placeholder |
| ide/IdeScreen.kt:1915 | `${workspaceFolder}` | keep | token reference placeholder |
| ide/IdeScreen.kt:1936 | `${file} • ${fileBasename} • ...` | keep | token reference legend |

## ide/ImageAssetViewer.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| ide/ImageAssetViewer.kt:190 | `Failed to load image` | translate | a11y contentDescription |
| ide/ImageAssetViewer.kt:196 | `Could not preview image asset` | translate | — |
| ide/ImageAssetViewer.kt:243 | `$dimText$sizeText$zoomText` | keep | dynamic value |
| ide/ImageAssetViewer.kt:260 | `Toggle Background` | translate | a11y contentDescription |
| ide/ImageAssetViewer.kt:275 | `Zoom Out` | translate | a11y contentDescription |
| ide/ImageAssetViewer.kt:289 | `1:1` | keep | zoom ratio glyph |
| ide/ImageAssetViewer.kt:301 | `Zoom In` | translate | a11y contentDescription |
| ide/ImageAssetViewer.kt:314 | `View SVG XML Source` | translate | a11y contentDescription |

## ide/NewProjectDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| ide/NewProjectDialog.kt:43 | `Create New Project` | translate | — |
| ide/NewProjectDialog.kt:79 | `Project Name (e.g. my-awesome-app)` | translate | — |
| ide/NewProjectDialog.kt:164 | `Create` | translate | — |
| ide/NewProjectDialog.kt:169 | `Cancel` | translate | — |

## ide/UnifiedDiffViewer.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| ide/UnifiedDiffViewer.kt:148 | `+$additionsCount` | keep | dynamic value |
| ide/UnifiedDiffViewer.kt:150 | `-$deletionsCount` | keep | dynamic value |
| ide/UnifiedDiffViewer.kt:162 | `Open Current File (Editable)` | translate | a11y contentDescription |
| ide/UnifiedDiffViewer.kt:175 | `Open Revision File (Read-Only)` | translate | a11y contentDescription |
| ide/UnifiedDiffViewer.kt:188 | `Close Diff` | translate | a11y contentDescription |
| ide/UnifiedDiffViewer.kt:206 | `No changes detected or binary file.` | translate | — |

## models/ModelSelectorBottomSheet.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| models/ModelSelectorBottomSheet.kt:108 | `category_transition` | keep | animation label |
| models/ModelSelectorBottomSheet.kt:340 | `Google Gemini` | keep | brand |
| models/ModelSelectorBottomSheet.kt:374 | `Anthropic Claude` | keep | brand |
| models/ModelSelectorBottomSheet.kt:786 | `$count` | keep | dynamic value |

## notes/NotesScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| notes/NotesScreen.kt:423 | `""` | keep | empty-string default |

## onboarding/TerminalLauncherOnboardingDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| onboarding/TerminalLauncherOnboardingDialog.kt:197 | `AntiGem` | keep | brand |
| onboarding/TerminalLauncherOnboardingDialog.kt:203 | `AntiGem` | keep | brand |
| onboarding/TerminalLauncherOnboardingDialog.kt:217 | `+` | keep | glyph |
| onboarding/TerminalLauncherOnboardingDialog.kt:248 | `Termux` | keep | brand |
| onboarding/TerminalLauncherOnboardingDialog.kt:254 | `AntiTerm` | keep | brand |
| onboarding/TerminalLauncherOnboardingDialog.kt:368 | `AntiTerm` | keep | brand |
| onboarding/TerminalLauncherOnboardingDialog.kt:377 | `AntiTerm` | keep | brand |
| onboarding/TerminalLauncherOnboardingDialog.kt:428 | `Termux` | keep | brand |
| onboarding/TerminalLauncherOnboardingDialog.kt:437 | `Termux` | keep | brand |

## opencode/OpenCodeMcpPage.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| opencode/OpenCodeMcpPage.kt:300 | `https://example.com/mcp` | keep | URL sample placeholder |

## opencode/OpenCodeModelSheet.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| opencode/OpenCodeModelSheet.kt:87 | `Select model` | translate | — |
| opencode/OpenCodeModelSheet.kt:96 | `Search models or providers` | translate | — |
| opencode/OpenCodeModelSheet.kt:103 | `Scan: $it` | translate | — |
| opencode/OpenCodeModelSheet.kt:194 | `Connect providers or add an OpenAI-compatible endpoint` | translate | — |

## opencode/OpenCodeProvidersPage.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| opencode/OpenCodeProvidersPage.kt:577 | `http://127.0.0.1:…/callback?code=…` | keep | URL sample placeholder |

## opencode/OpenCodeSettingsScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| opencode/OpenCodeSettingsScreen.kt:208 | `OpenCode` | keep | brand (heading) |
| opencode/OpenCodeSettingsScreen.kt:474 | `Anthropic` | keep | brand |

## privatespace/PrivateSpaceScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| privatespace/PrivateSpaceScreen.kt:763 | `XXXX-XXXX-XXXX-…` | keep | token-mask sample placeholder |

## privatespace/SpaceCommon.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| privatespace/SpaceCommon.kt:402 | `strength` | keep | animation label |

## privatespace/SpaceItemsUi.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| privatespace/SpaceItemsUi.kt:631 | `${code.secondsLeft}` | keep | dynamic value |

## settings/AdbConnectScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/AdbConnectScreen.kt:283 | `$number` | keep | dynamic value |

## settings/AgentMemoryScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/AgentMemoryScreen.kt:163 | `${source.agent} · ${source.label}` | keep | dynamic value |
| settings/AgentMemoryScreen.kt:201 | `${source.agent} · ${source.label}` | keep | dynamic value |

## settings/AgentsInstallScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/AgentsInstallScreen.kt:135 | `Install everything missing` | translate | — |
| settings/AgentsInstallScreen.kt:183 | `Agent tools` | translate | — |

## settings/CustomSlashCommandsScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/CustomSlashCommandsScreen.kt:39 | `/${command.name}` | keep | dynamic slash-command |
| settings/CustomSlashCommandsScreen.kt:90 | `/` | keep | glyph (command prefix) |

## settings/FullScreenLocalToolsInstaller.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/FullScreenLocalToolsInstaller.kt:614 | `$pct%` | keep | dynamic value |
| settings/FullScreenLocalToolsInstaller.kt:620 | `progress` | keep | animation label |
| settings/FullScreenLocalToolsInstaller.kt:636 | `$downloadedStr / $totalStr` | keep | dynamic value |
| settings/FullScreenLocalToolsInstaller.kt:656 | `$pct%` | keep | dynamic value |
| settings/FullScreenLocalToolsInstaller.kt:662 | `extract_progress` | keep | animation label |

## settings/GitHubScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/GitHubScreen.kt:237 | `ghp_… or github_pat_…` | keep | token sample placeholder |
| settings/GitHubScreen.kt:327 | `Git` | translate | — |
| settings/GitHubScreen.kt:343 | `user.name` | keep | git config key |
| settings/GitHubScreen.kt:345 | `user.email` | keep | git config key |

## settings/GlobalContextScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/GlobalContextScreen.kt:164 | `""` / `""` | keep | empty-string default |

## settings/LocalToolsInstallDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/LocalToolsInstallDialog.kt:607 | `$pct%` | keep | dynamic value |
| settings/LocalToolsInstallDialog.kt:619 | `progress` | keep | animation label |
| settings/LocalToolsInstallDialog.kt:639 | `$downloadedStr / $totalStr` | keep | dynamic value |
| settings/LocalToolsInstallDialog.kt:668 | `$pct%` | keep | dynamic value |
| settings/LocalToolsInstallDialog.kt:680 | `extract_progress` | keep | animation label |

## settings/ManageSpaceActivity.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/ManageSpaceActivity.kt:463 | `iknowwhatiamdoing` | keep | magic sentinel (compared) |

## settings/PluginUi.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/PluginUi.kt:69 | `Installed: ... → $incomingLabel: ...` | translate | — |
| settings/PluginUi.kt:138 | `Close` | translate | — |

## settings/ServersSettingsScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/ServersSettingsScreen.kt:529 | `-----BEGIN OPENSSH PRIVATE KEY-----` | keep | key sample placeholder |
| settings/ServersSettingsScreen.kt:917 | `adb connect 127.0.0.1:${adb.serverPort}` | keep | shell command + dynamic port |

## settings/SettingsDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/SettingsDialog.kt:374 | `SettingsSectionTransition` | keep | animation label |
| settings/SettingsDialog.kt:1270 | `A` | keep | glyph (font-size sample) |
| settings/SettingsDialog.kt:1284 | `A` | keep | glyph (font-size sample) |
| settings/SettingsDialog.kt:1901 | `AntiTerm` | keep | brand |
| settings/SettingsDialog.kt:1910 | `AntiTerm` | keep | brand |
| settings/SettingsDialog.kt:1981 | `Termux` | keep | brand |
| settings/SettingsDialog.kt:1990 | `Termux` | keep | brand |
| settings/SettingsDialog.kt:3269 | `{ "command": "npx", "args": [...] }` | keep | JSON example |
| settings/SettingsDialog.kt:3321 | `API_KEY=xyz\nDEBUG=true` | keep | env sample placeholder |
| settings/SettingsDialog.kt:3345 | `X-Goog-Api-Key: ...\nAuthorization: Bearer token` | keep | header sample placeholder |
| settings/SettingsDialog.kt:4230 | `iknowwhatiamdoing` | keep | magic sentinel (compared) |
| settings/SettingsDialog.kt:5015 | `/sdcard/Download/agy_chats_backup_....zip` | keep | path sample placeholder |
| settings/SettingsDialog.kt:5587 | `└──` | keep | glyph (tree line) |
| settings/SettingsDialog.kt:5747 | `/sdcard/Download/Antigem/backups/projects_backup_....zip` | keep | path sample placeholder |
| settings/SettingsDialog.kt:5901 | `/data/data/com.termux/files/home/restored_projects` | keep | path sample placeholder |
| settings/SettingsDialog.kt:8410 | `Run=... ¦ Q=...` | keep | diagnostic status shorthand |
| settings/SettingsDialog.kt:8576 | `X-Chat-Token` | keep | clipboard (ClipData) tag |
| settings/SettingsDialog.kt:8682 | `AntiGem` | keep | brand |
| settings/SettingsDialog.kt:9059 | `Downloads: ${bridgeFile.absolutePath}` | translate | toast |
| settings/SettingsDialog.kt:9128 | `github.com/santoshkurmi/antigem` | keep | repo URL |

## settings/SkillsAndPluginsSubScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/SkillsAndPluginsSubScreen.kt:352 | `/${skill.name}` | keep | dynamic slash-command |
| settings/SkillsAndPluginsSubScreen.kt:657 | `/${s.name}` | keep | dynamic slash-command |
| settings/SkillsAndPluginsSubScreen.kt:897 | `/${skill.name}` | keep | dynamic slash-command |

## settings/ThemeColorsScreen.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| settings/ThemeColorsScreen.kt:191 | `DeepSeek Harness` | keep | brand |
| settings/ThemeColorsScreen.kt:331 | `""` | keep | empty label |

## updater/AppUpdateDialog.kt
| file:line | literal | verdict | reason |
|---|---|---|---|
| updater/AppUpdateDialog.kt:137 | `v${updateInfo.currentVersionName}` | keep | dynamic version value |
| updater/AppUpdateDialog.kt:151 | `v${updateInfo.versionName}` | keep | dynamic version value |
| updater/AppUpdateDialog.kt:207 | `${index + 1}.` | keep | dynamic value |
| updater/AppUpdateDialog.kt:242 | `${(state.progress * 100).toInt()}%` | keep | dynamic value |
| updater/AppUpdateDialog.kt:260 | `${formatSize(...)} / ${formatSize(...)}` | keep | dynamic value |
| updater/AppUpdateDialog.kt:344 | `GitHub` | keep | brand |
| updater/AppUpdateDialog.kt:348 | `GitHub` | keep | brand |

---

## Summary

| verdict | count |
|---|---|
| translate | 239 |
| keep | 200 |
| **total rows** | **439** |

Note: rows = 438 scanned-pattern hits + 1 additional hardcoded a11y label found
(`components/FileDetailsDialog.kt:197`, `actionDescription="Copy Path"`) that was outside the
listed patterns but is still user-visible to screen readers.
