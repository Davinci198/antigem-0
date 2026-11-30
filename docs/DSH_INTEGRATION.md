# DSH integration — invariants and moving parts

DeepSeek Harness (DSH) runs inside the app's Ubuntu guest under PRoot. Two
surfaces use it: the chat (an SDK process per turn) and the web page
(`dsh web` + a WebView). They share one session, and the harness lets **one
client own a session at a time**. Almost every bug in this area came from
forgetting one of those two facts, so the rules below are not style: breaking
one reproduces a known failure.

## The two processes

| Surface | Process | Lifetime |
|---|---|---|
| Chat | `dsh` SDK process, resumed per conversation | Kept warm after a turn; closed on page-open or page send |
| Page | `dsh web` (fixed port preferred) | Kept while the screen exists; restarted only when its profile changes, while hidden |

The chat keeps its process warm because a proot boot costs 20–40 s. The page
harness is separate; it does not share memory with the chat's process, only the
session files on disk.

## Session ownership

- A session has **one client**. Taking it while the other side still holds it
  makes the harness answer "already exists" / "owned by another client".
- Before the page opens, the chat **always** drops its warm process, even when
  its local bookkeeping says it claims nothing. The harness keeps claims of its
  own, and a process the app believed idle still blocked the page.
- Before a chat turn, the page is **parked on `about:blank`**. A reload is not
  enough: the GUI re-claims the conversation on load. Parking closes the client
  connection, which is what actually releases the session.
- A page send asks for the same handover (`page-hook`).

## Which conversation the page opens

The GUI has **no route for a session**. It keeps the open conversation in the
origin's storage:

- `dsh.sessions.current` — `{"sessionId": "<id>"}` (the `session-` prefix is
  optional; comparisons ignore it),
- `dsh.conversation.<id>`, `dsh.sidebar-right.v1.<id>`, `dsh.workspace.view.v5`
  — per-conversation drafts/panels and the sidebar view.

So the app pins the conversation:

1. at `onPageFinished` (before the GUI mounts, so it restores the chat's session),
2. 4 s later, verify what the GUI actually stored and re-pin up to **two**
   times (a GUI that refuses an id must not spin),
3. on every entry into the screen for an already-loaded page.

Everything is keyed on `DshSessionOwner.activeSessionId()`, published by the
chat backend.

## Freshness: the harness caches sessions in memory

A browser reload does **not** make `dsh web` re-read a session from disk. A turn
written by the chat was still missing in the page after a full reload; only a
fresh profile showed it. Therefore:

- when the page harness is up and shows this conversation, a chat turn **runs in
  the page's own process** (write-through), so there is nothing to refresh;
- a turn that takes the SDK path anyway (page down, another conversation) leaves
  the page's in-memory copy one turn behind. The page keeps its state; it shows
  the turn after a profile restart (a model/MCP change, applied while it is
  hidden) or the toolbar refresh;
- a profile change cannot reach a running harness, so it is applied the moment
  the page is not on screen, never on the way back in.

Cost: one background boot per *profile change*, not per turn. Returning to the
page is ~1.2 s when that boot finished while the chat was open.

## Ports and authorisation

- Fixed port `43117` is preferred so the GUI origin (and its storage) is stable.
- Before reusing it, wait up to 8 s for the previous node to release the socket;
  otherwise start on an OS-picked port. A build that binds an occupied port dies
  with `EADDRINUSE` ~50 s later, when the slow boot reaches the listener.
- If the harness dies without announcing a URL (bind failure detected from its
  output), retry once on a free port.
- The harness authorises a tab with a **303 that sets `dsh-auth-<host:port>`**
  (30 days). Those pile up on `127.0.0.1` across restarts; too many headers make
  the harness answer **HTTP 431** and the WebView shows an error page. Every load
  prunes the old `dsh-auth-*` cookies (the token request sets the current one).
- A main-frame 401/403/431 triggers one auth reload against the freshest URL.

## Threading

`DshWebServer.start` blocks while it spawns and waits for the URL. It must run on
an IO dispatcher. The spawn lock is held only around spawning; `isRunning()` is a
volatile read and `stopNow()` never takes the lock (a stop during a boot bumps an
epoch, and the booting caller kills its own fresh profile). Holding that lock on
the main thread produced a real ANR ("waited 5000ms for MotionEvent").

## Workspaces

DSH uses **one workspace** (`/root/workspace-dsh`). The page groups conversations
by workspace and restores its own open conversation per origin, so one folder per
chat split the chat and the page across workspaces and produced the whole class of
"page shows another conversation / session already in use" failures. Claude and
OpenCode keep per-chat workspaces; they have no shared GUI.

Existing DSH chats keep the folder they were created in (their sessions live
under `~/.dsh/sessions/--root-chats-<slug>--`); only new chats use the shared one.

## Code map

| File | Owns |
|---|---|
| `DshChatBackend.kt` | Chat turns, warm process, handover, background page-harness restart, merges from disk |
| `DshWebServer.kt` / `DshWebServerInstance` | Spawn/stop, port policy, URL announce, bind-race retry |
| `DshWebScreen.kt` (`DshWebRetained`) | Retained WebView, pin/verify, park/restore, cookie pruning, renderer recovery |
| `DshSessionOwner.kt` | The two surfaces' handshake (release, prewarm, page visible/restarting, active session) |
| `DshPageBridge.kt` | JS bridge: rename/delete sessions, diagnostics |
| `assets/dsh/page-session-actions.js`, `page-send-hook.js` | In-page controls and the send handover signal |

## Diagnosing

Log tags: `DshChatBackend`, `DshWebServer`, `DshWebScreen`, `DshPageBridge`.

Lines that tell the story:

- `pin verified: the page is showing the chat's conversation`
- `the GUI opened <id> instead of the chat's session; pinning again`
- `dropWarm: closing the kept session … asked by page-open|page-hook`
- `page harness restarted (the reason)`
- `pruned N stale harness auth cookie(s)`
- `page http 431 …` (a cookie pile your prune did not catch)
- `merged N disk message(s) into the open chat` (the page's turn reached the chat)
