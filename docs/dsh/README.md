# DeepSeek Harness in AntiGem — how it is wired, and what is still missing

This file is the short version of the audit done on 2026-12-04 against the upstream
`standalone` branch (`SantoshKurmi/antigem`). It exists so the next person does not have
to rediscover the architecture from six thousand lines of Kotlin.

## Two hosts, one contract

`DshHost` is the seam. `ProotDshHost` spawns `dsh --profile sdk` inside the app's Ubuntu
container and speaks JSON-RPC over stdin/stdout (`DshProtocol.kt`). `BridgeDshHost` would
use the Go bridge instead, so a session could outlive the app.

**The bridge does not serve DSH sessions yet.** `agy_ide_bridge/main.go` answers every
`/api/dsh/*` request with `503 unsupported`, so selecting the bridge host falls back to
the in-app host. The settings screen now says so instead of switching silently.

## Two surfaces

1. **Native chat** — `DshChatBackend` drives the `sdk` profile: `initialize`,
   `session/resume`, `session/prompt`, `session.event`, `turn/end`. Tool cards, approvals
   and questions are rendered from those events.
2. **Embedded GUI** — `DshWebServer` boots `dsh web --no-open --port 43117`, reads the
   `dsh web: <url>?token=…` line and shows it in a WebView (`DshWebScreen`). MCP, plugins
   and the provider editor live there, not in native screens.

One session has one owner at a time; `DshSessionOwner` arbitrates between the two surfaces.

## Version

`AgentProvisioner.DSH_VERSION = "0.3.0-rc.2"` is the pinned release, with Node
`v24.22.3` (`engines.node` is `^24.22.3 || >=26.13.1`). The proot rewrite in
`DshCompatPatch` (`copyfile-excl-v3`) is version-specific and throws on an unknown
source shape instead of installing a runtime that breaks on the first session write.
It rewrites the hard-link publications in session persistence, attachments
(`dsh-attachment-local`; the older `dsh-attachments` path stays for rollback), the
shared file-operations helper (`dsh-util-file-operations`), the exec-host daemon and
the free-pi plugin. `dsh-fs-local` no longer links in 0.3 (writes delegate to the
shared helper), so its site reports "not applicable" for the exact 0.3 shape.

Before either surface boots, `DshProfilePatch.migrateRemovedConfigKeys` drops config
keys DSH 0.3 rejects (`agent-loop.agents`, `tools.mode`, `tools.maxParallelSubCalls`,
`api-session-controller.nativeOpen`) from the home, `web` and `sdk` patches, keeping
comments, `!!js` tags and sibling settings byte-for-byte.

The settings screen compares the version marker written at install time with the pinned
one and shows an update line when they differ. There is no one-tap update or rollback yet.

## Workspaces

A chat started by hand runs in `/root/workspace-dsh`, so the chat and the web page share
one conversation list.

A chat dispatched by the orchestrator runs in its task worktree: the lane writes
`file:///root/dev/wt/<task>-<owner>` into the conversation, and `dshGuestWorkspace()`
turns that into the guest path DSH expects. Before this, the `file://` prefix made the
value look like "not a path" and every lane silently ran in the shared folder.

## Known gaps (measured, not guessed)

| Gap | Upstream has | Where it would go |
| --- | --- | --- |
| Paged transcript / older history | `sessions.go` pages by `seq` | implemented: last 60 messages load first, "Load older" fetches the previous page |
| Session rename / archive / delete | `/sessions/{id}/…` | implemented against the on-disk store, from Settings; a rename also appends `session/title` (`source: user`) to the log, which is what the harness folds its cache from |
| Plan mode and todos | events `plan/mode`, `todo/write` | parsed from the event stream and shown above the messages |
| Message queue | busy-enter steer/queue | implemented: a message typed during a turn waits and is delivered when it ends |
| Context meter | `context` per session | partial: live input tokens always; the window only when a custom route declares it, because DSH publishes none for built-in providers |
| Attachments and images | `/attachment` + image blocks | files by path; images written to the harness's attachment store and sent as real image blocks |
| Provider editor | `providers.go`, `DshProvidersPage` | base URL + wire protocol + key + `/models` probe + per-model context window, max output and thinking levels |
| `/api/dsh/*` management routes | `handlers.go` | **blocked by design**: the app's DSH_HOME is inside its private rootfs, unreadable from a bridge running under another uid; management is app-side |
| Plugins / MCP native pages | `DshPluginsPage`, `DshMcpPage` | MCP on/off, plugin on/off, and native install/remove through `dsh plugin --profile sdk` |
| Update / rollback | install job + version check | update button re-installs the pinned version; no rollback |
| Cancel that kills shell jobs | `/cancel` returns `killedJobs` | stop closes the process |
| Attention feed | `attention.go` | notification + toast + an in-app banner that stays until cleared |
| Subagent chats | `parent_session` in `/sessions` | shown: the chat lists the child sessions the harness recorded |
| Cancel kills shell jobs | `/cancel` returns `killedJobs` | partial: no SDK method, so stop closes the process and then sweeps leftover `--profile sdk` jobs with `pkill` (best effort; silent if the guest has no pkill) |
| Rollback | install job | implemented without keeping the payload: Settings takes a version and installs it from npm; the proot rewrite refuses a release it does not recognise |
| Idle stop | configurable, 30 min default | implemented: closes the warm process after the set idle time |

## How to test a change without a local build

CI only: push a `feat/**` branch and run `build-standard.yml`; install the signed APK from
the run artifact with `adb install -r`. A real harness run can be checked headlessly:

```bash
proot-distro login ubuntu --bind "$HOME/.dsh:/root/.dsh" -- bash -lc \
  'export PROBE_KEY=…; dsh headless "create /root/dsh_probe.txt containing OK"'
```

A passing run exits 0, streams reasoning, runs the `bash` and `read` tools, and writes the
file. That proves the runtime, not the app wiring: the Android side still has to be driven
by hand.
