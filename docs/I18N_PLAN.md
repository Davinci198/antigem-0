# i18n plan — English default + full Romanian

Status (2026-12-01): steps 1-3 are done, 108 keys on top of the original 27.
  - step 1 — the 14 missing Romanian keys and the two hardcoded manifest labels;
  - step 2 — leaf components: CodeBlock, ContextSummaryCard, AgentToolCallCard (24 keys);
  - step 3 — small screens: CrashActivity, AgentMemoryScreen (19), DshSettingsScreen (31),
    AppUpdateDialog (14), NotesScreen (34, plus the filter enum now carries a string resource
    and relativeTime stays pure);
  - generic Cancel/Save/Clear/Close live in `common_*` and are reused instead of re-invented.
Next: AdbConnectScreen (~35 strings, several with interpolation), CustomSlashCommandsScreen
(19), then the big ones — SettingsDialog and the IDE — section by section, one commit each.

Repo: /data/data/com.termux/files/home/dev/antigem (Compose, minSdk 24, targetSdk 28 — app/build.gradle.kts:26-27)

## 1. Current state

| | values/ (English) | values-ro/ |
|---|---|---|
| strings | **27** (values/strings.xml:2-28) | **13** (values-ro/strings.xml:5-17) |
| plurals | 0 | 0 |
| string-array / integer-array | 0 / 0 | 0 / 0 |
| coverage | baseline | **48%** — only `dsh_web_*` |
| manifest-only | app_name, anti_term_name, termux_name, accessibility_service_name/_description | — |

Missing in values-ro (14): app_name, anti_term_name, termux_name, accessibility_service_name, accessibility_service_description (values/strings.xml:2-6), copy_text, paste_text, text_selection_more, select_all, share_text, select_url, share_transcript, reset_terminal, no_urls_found (:7-15). All 13 ro keys exist in en; 0 orphans, 0 stale keys.

Resource plumbing is essentially unused: `stringResource()` appears **9×** (DshWebScreen.kt:587,610,620,634,641,690,707,720; MainActivity.kt:474); `getString(R.string…)` = **0** of 172 `getString(` calls. No `android:text=` anywhere; no `res/layout` at all. No locale override code (`setApplicationLocales` absent) and no `resourceConfigurations` filter (app/build.gradle.kts:114 is `noCompress` only).

Hardcoded manifest labels (bypass resources): AndroidManifest.xml:308 `"AntiGem Space Manager"`, :340 `"Scheduled prompts"`. Correct `@string` refs at :55, :74, :150, :165, :181, :273.

## 2. Hardcoded user-visible strings (Kotlin)

~**2,330 literal UI sites in 105–121 files** (`Text("…")` 1134 + 218 multi-line, `contentDescription="…"` 269, literal `Toast.makeText` 119 of 152, `text=/label=/title=/placeholder=` 693, `Hint(/SettingsGroupHeader(/Badge(` 80). ~**1,765 unique** raw literals.

| File | Count | Examples |
|---|---|---|
| ui/settings/SettingsDialog.kt | 161 (9,070 LOC) | :695 `title = "Agents"`, :800 `"Commands & Permissions"`, :5470 |
| ui/claude/ClaudeProvidersPage.kt | 120 | :986 `Text("Thinking budget (tokens)")` |
| ui/ide/GitSourceControlView.kt | 93 | :1255 delete-confirm body |
| ui/settings/ServersSettingsScreen.kt | 76 | :245 toast, :534 `"Choose key file"` |
| ui/ide/IdeScreen.kt | 69 | :1514 `"The file '…' has been modified…"`, :395 toast |
| ui/claude/ClaudeSettingsScreen.kt | 48 | — |
| ui/components/FileManagerDialog.kt | 47 | :526 `"Termux files"` |
| ui/browser/BrowserScreen.kt | 44 | 30 `Text("…")` |
| ui/drawer/ChatHistoryDrawer.kt | 42 | :411 `"Cancel"`, :491 `"Exit App"` |
| ui/claude/ClaudeChatControls.kt | 33 | :732 token counter |
| ui/settings/WebViewExtensionsScreen.kt, GitHubScreen.kt | 32 / 32 | :93 long body copy |
| data/updater/UpdateCheckWorker.kt, data/notifications/ApprovalNotification.kt, data/receiver/ScheduleAlarmReceiver.kt, data/plugin/AntigemMcp.kt | 2 / 2 / 2 / 1 | :67-68, :73-74, :54, :242 (notification titles + channel names) |
| crash/CrashActivity.kt | 5 | :239-258 buttons |
| ui/dsh/DshWebScreen.kt | 10 | :738 `"Manage DSH sessions"` (screen already localized elsewhere) |

Top repeats (dedupe targets): `"Cancel"` 88, `"Close"` 47, `"Refresh"` 17, `"Delete"` 15, `"Save"` 13, `"Back"` 13.

## 3. Not a simple string resource

- **Inline plurals (8 sites, no `pluralStringResource` anywhere):** ApprovalNotification.kt:73; ClaudeProvidersPage.kt:348, :440, :1288; OpenCodeSettingsScreen.kt:355; ProjectPickerBottomSheet.kt:126; NetworkInspectorDialog.kt:131; AndroidDevScreen.kt:301.
- **Number interpolation (105 `$`-interpolated `Text`):** ChatHistoryDrawer.kt:323-327, NotesScreen.kt:494, ClaudeChatControls.kt:732, IdeScreen.kt:395 → need positional args `%1$d`.
- **Locale-formatted values (30 `SimpleDateFormat` sites):** MessageBubble.kt:782,789-790; NetworkInspectorDialog.kt:307,537; FileManagerDialog.kt:1298; AppUpdateDialog.kt:421 `"%.1f MB"`; SchedulesActivity.kt:102; FileDetailsDialog.kt:242. These need `Locale.getDefault()` formatters, not resources.
- **Escaping:** 28 literals contain `'` (→ `\'`), 6 contain escaped `\"`.

## 4. Migration order (low → high risk)

1. **Fill values-ro (14 keys) + manifest labels** → move AndroidManifest.xml:308,:340 to `@string`. Risk: **none**.
2. **Leaf components** (MessageBubble, CodeBlock, AgentToolCallCard, ContextSummaryCard, MarkdownContent :792-814): only `contentDescription`/`Text`, pure. Risk: **low** — do not touch MarkdownContent's 62 `Regex("…")` literals.
3. **Small standalone screens** (NotesScreen, ThemeColorsScreen, AdbConnectScreen, AgentMemoryScreen, DshSettingsScreen, CustomSlashCommandsScreen, ManageSpaceActivity, CrashActivity, AppUpdateDialog, onboarding). Risk: **low**.
4. **Toasts/snackbars (119)** → central `UiMessage` mapper or `context.getString`; needs pass-through of resource ids out of composables. Risk: **medium** (non-composable call sites in `data/`).
5. **Provider screens** (ClaudeProvidersPage 120, ClaudeSettingsScreen 48, OpenCode* 54) — dense forms, `label = { Text(...) }`. Risk: **medium**.
6. **Settings hub SettingsDialog.kt (161/9,070 LOC)** — largest; migrate section-by-section (its own commits) to keep diffs reviewable. Risk: **high** (single-file merge churn, preview/lint).
7. **IDE** (GitSourceControlView 93, IdeScreen 69, ProjectSidebar 26) — toasts need `context`, dialogs with computed text. Risk: **high** (most logic-coupled).
8. **Browser + WebViewExtensions** (76) — string arrays for guides; keep URLs/selectors hardcoded. Risk: **medium**.
9. **Drawer + ChatScreen** (62) — confirm every default-string key matches (`"Cancel"` 88×) to avoid 88 keys.
10. **Plurals pass + notification channels** last: channel names (AntigemMcp.kt:242, ApprovalNotification.kt:32, UpdateCheckWorker.kt:52, PluginUpdateCheckWorker.kt:59) are immutable after first creation. Risk: **medium**.

Each step: add keys to `values/` (English, unchanged text) and `values-ro/` together; run `./gradlew :app:lint` for `HardcodedText`/`MissingTranslation` (note: existing AGENTS.md forbids release/gradle-install, not lint).

## 5. Stays hardcoded

Log/debug (`Log.*`, CrashHandler.kt:65), 62 `Regex` patterns (MarkdownContent.kt), config/JSON keys and env names (LocalEnvironmentManager.kt:328-381 `writeText`/`appendText`), shell commands & paths (`/data/data/…`, IdeScreen.kt:1901 `${file}` snippets), MCP/tool identifiers and protocol payloads (AgentToolCallCard.kt), backend-served text (Go bridge, rendered by InteractiveUiView.kt), notification **channel IDs**, brand names (AntiGem/Termux/Claude/OpenCode/Hermes/DeepSeek — `dsh_web_title` is intentionally identical in both files), and agent-produced chat markdown.

## 5b. Stays English in every locale

`app/src/main/res/protected-strings.txt` lists the strings a person reads while deciding access or
confirming something irreversible: allow/deny (and the reason boxes), delete forever, empty trash, erase,
replace backup, and the words typed to confirm. A wrong translation there is not a wording problem -
"Deny" reading "Allow" grants a tool, "Delete forever" reading "Keep" destroys data - so these keys exist
only in `values/` and Android falls back to the English text whatever language is chosen.

Enforced twice, from the same file: `scripts/check-protected-strings.py` runs first in both workflows
(present in `values/`, absent in every `values-*`), and `antigem-verify` exempts the same keys from the
EN/RO parity check. Navigation words ("Back", "Cancel", "Close") stay translatable: a wrong one can only
lead to a refusal.

## 6. Estimate

- **~1,150–1,300 new keys** (from ~1,765 raw literals after dedupe; "Cancel"/"Close"/"Refresh"/"Delete" alone collapse 167 sites).
- **~25 plural keys** (8 sites × up to 3 forms) → `values/plurals.xml` + `values-ro/plurals.xml`.
- **~40 formatted strings** with positional args; **~30** date/size sites should switch to locale-aware formatters instead of resources.
- Placement: split by domain — `strings_common.xml` (~200), `_settings` (~450), `_chat` (~200), `_ide` (~180), `_browser` (~90), `_providers` (~200), `_agents` (~120), `_notifications` (~25); each mirrored under `values-ro/`. Romanian target: ~100% of the above; brand strings excluded.
