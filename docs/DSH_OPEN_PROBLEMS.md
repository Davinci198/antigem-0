# DSH integration — open problems (handoff for another agent)

This branch (`arena/dsh-integration`) is a lab copy of the DeepSeek Harness
integration as it stands after a long debugging session. It contains every fix
that was verified on a real device, plus `docs/DSH_INTEGRATION.md` (the
invariants). Read that document first; this one is the "what is still wrong"
half.

Tag `dsh-v39-known-good` marks the exact build that was verified. Anything you
change should be compared against it.

## What works (verified on device, not by reading code)

1. Chat and DSH page are on the **same conversation**: a message typed in the
   chat appears in the page, and a message typed in the page appears in the chat
   (`merged N disk message(s) into the open chat` in the log).
2. The page opens on the chat's conversation even when the GUI remembered
   another one (`pin verified: the page is showing the chat's conversation`).
3. No ANR, no crash during a full round trip, including the harness restarts.
4. Minimize → return restores the page instantly (no reload, no boot).
5. `HTTP 431` (the stale `dsh-auth-*` cookie pile) and `EADDRINUSE` (port race)
   are both handled.

## How to reproduce the test on the device

```bash
# 1. build (CI; a push to this branch starts it)
gh run list -R Davinci198/antigem-0 --branch arena/dsh-integration --limit 1
gh run download <run-id> -R Davinci198/antigem-0 -D apk
cd apk/antigem-standard-signed
sha256sum -c SHA256SUMS   # paths are prefixed with output/, compare by hand
adb -s emulator-5554 install -r antiGem-standard-release-signed.apk
cp antiGem-standard-release-signed.apk /storage/emulated/0/Download/

# 2. watch the app only (bare "port" matches thousands of system lines)
adb -s emulator-5554 logcat -c
adb -s emulator-5554 logcat -v time \
  -s DshChatBackend DshWebScreen DshPageBridge DshWebServer AndroidRuntime

# 3. in the app: open a DSH chat, send a message, open the page (robot icon),
#    type there, go back to the chat, refresh.
```

Kill the logcat watcher when done. Never `adb reboot`.

## Already ruled out — do not spend time on these

| Hypothesis | Why it is wrong (evidence) |
|---|---|
| The GUI keeps the open session in the URL fragment | It has no session route at all; state is in `localStorage` (`dsh.sessions.current`, `dsh.conversation.*`, `dsh.workspace.view.v5`). The fragment code was removed. |
| A browser reload makes the harness re-read the session | It does not: the reloaded page still showed the previous transcript. Only a fresh profile reads from disk. |
| Per-chat workspaces are fine for DSH | They split chat and page across workspaces (`--root-chats-<slug>--` vs `--root-workspace--`) and produced "page shows another conversation" and "session already in use". DSH is back on one workspace; Claude/OpenCode keep per-chat folders. |
| "Session already in use" is a harness bug | It is the one-client-per-session rule: the chat's warm process was kept because the app's local bookkeeping said it claimed nothing, while the harness still counted the session as taken. Page-open now always hands the process over. |
| The page error was a 401 | It was `HTTP 431` (headers too large): `dsh-auth-<host:port>` cookies accumulate for 30 days on `127.0.0.1` across fallback ports. |
| Waiting longer in `DshWebServer.start` under the lock is harmless | It caused a real ANR: the lock was held ~64 s while `isRunning()`/`stopNow()` waited on it from the main thread. |

## Open problems

1. **Cost of freshness.** A profile change cannot reach a running harness, so it
   restarts (~40–60 s under proot). Since 1.2.4 that restart happens while the page is
   hidden, not on the way back in, so the common cycle costs one background boot and
   the return to the page is ~1.2 s. Measured on device 2026-12-01:
   `page open 1 boot / leave 1 stop + 1 boot / return 0 boots`. What remains is that a
   boot still costs a full minute of CPU somewhere; an unload/resume in the harness' own
   RPC would remove it, and nobody found one yet.
2. **Model/provider quirks.** `dsh-tool-bash` fails with
   `SANDBOX_ESCALATION_UNAVAILABLE` under this guest; the working path is the
   bridge MCP tools. Some OpenCode Go models answer `400 ... trains on request
   data` until privacy opt-in is enabled in the provider console.

## Closed
- **A planned restart looked like a crash (2026-12-01, tightened 2026-12-02).** The "harness is gone"
  watchdog answered the stop of a planned restart with its own `stopNow`, which bumped the epoch
  and made the fresh boot kill itself. The screen now sets `pageHarnessRestarting` around both places
  it stops a harness on purpose (after a boot that missed a profile change, and on the way back into
  the page), and the watchdog clears the flag when it consumes it - a flag left set would swallow the
  next real death.
- **Two boots per visit (2026-12-01).** The MCP-rows restart used to be consumed on the way back into
  the page, so the boot landed in front of the user. It is still consumed there, now guarded by the
  flag above, and the refresh chip makes the remaining boot explicit rather than silent.
- **Prewarm behind the page (2026-12-01).** `prewarmForCurrentChat()` had no
  page-visibility guard; a page send left an SDK process booting ~27 s for no claim.
  Guarded on `pageVisible`, and leaving the page clears the flag before it prewarms.

- **Double boot on the first page visit after app start.** Fixed in two commits:
  `3c70d739` only flags a restart when a page harness already runs (a profile that
  has not started reads the fresh file), and `7f7e7a59` covers the window where the
  refresh lands *while* a harness boots. `DshWebServer.isStarting()` spans spawn to
  published URL, the writer flags `isRunning() || isStarting()`, and the screen
  consumes a flag that arrives after its entry check (one bounded restart instead
  of a page running on the previous profile's rows).

  Device evidence (run `46370135710`, APK `f6a64ed` installed, test under the
  `deepseek-flash` lease):

  ```text
  09:12:32 web MCP rows changed (running=false, starting=true): pending=true
  09:13:03 dsh web: http://127.0.0.1:43117/…   ← the boot that read the old rows
  09:13:03 dsh web stream closed               ← consumed immediately
  09:13:56 dsh web: http://127.0.0.1:34333/…   ← fresh boot with the new rows
  09:13:56 loading the harness page
  ```

  Counters for that visit: web boots 2, page loads 1, restarts 1. The extra boot
  happens only when the race is hit; a clean start still boots once.

- **Bridge tools from the page agent.** "Beam Free" built `arena/dsh-integration`
  at `80928373` through CI (run `46320545896`), verified the artifact's SHA256,
  installed it on `emulator-5554`, and gave the page agent a real task instead of
  an echo. `terminal_send_command` ran `ls -la /root/workspace-dsh` and `pwd`,
  `antigem_session_journal` listed the recent sessions, and both answers reached
  the chat through the disk merge. The bridge path works; no code changed for it.


## Environment traps

- Two harness processes share the sessions on disk: the chat's SDK process and
  the page's `dsh web`. One session, one client — always hand over.
- Sessions live in `~/.dsh/sessions/<workspace-id>/<session-id>/`, workspace ids
  are the cwd path with `/` replaced by `-` and wrapped in `--`
  (`/root/chats/bold-darwin` → `--root-chats-bold-darwin--`).
- The guest is a PRoot Ubuntu image; a cold `dsh web` boot takes 10–25 s to
  announce its URL and up to ~55 s to fail on a taken port.
- Guest commands go through the app's debug hook:
  `am start -n com.antigem/com.example.gemini.MainActivity --es cmd '<cmd>'`, and
  the output appears in
  `/storage/emulated/0/Android/data/com.antigem/files/exec.log` ~15 s later.
  The hook is serialized — one command at a time, kill stragglers.
- The WebView keeps no browser state of its own that matters; cookies are pruned
  on every load because they pile up per `host:port`.
- `terminal_send_command` starts in `/root`, not in the conversation's workspace:
  use absolute paths or `cd /root/workspace-dsh` first, or an agent writing with
  a relative path leaves files outside the workspace.
- The bridge's `/browser` endpoint needs Node.js on the Android side ("Node.js is
  required in the local terminal to run browser extensions") and fails in this
  setup. Not blocking: the guest's node only serves DSH itself.
- When the GUI cannot restore a conversation it creates an empty session of its
  own (`session-<uuid>` in `--root-workspace--`). Those show up in the journal and
  the page's list; they hold no messages. Removing them means also clearing them
  from the GUI's storage, or it creates new ones.

## Approvals on a web-owned turn (implemented, device-confirmed)

A turn started through the harness page (`dsh web`, the cookie-minted path in `DshWebBridge`) is owned
by the page, not by the app. The app writes the prompt and reads one boolean - `accepted` - so the page
answers its own approvals; the app's panel used to never see them.

It does now. The harness forwards Remote Events over a WebSocket at `ws://<host:port>/api/remote.mux`,
and the cookie `DshWebBridge` already mints is an owner peer, so no second credential is involved:

- `DshWebEvents.kt` opens the stream (`{"type":"open",...,"endpoint":"$events"}`), parses
  `ready` / `waterfall: approval/request` / `cancel`, and answers with a POST to
  `/api/$events/result` (`outcome: allowed-once` for allow, `rejected` for deny).
- `DshChatBackend` registers a web approval like an SDK one, so both paths share the panel; if the
  socket is not ready the prompt runs exactly as before and the page keeps answering its own.
- Two bugs were found the hard way and are fixed: nothing sent the open frame (so the ready timeout
  always fired and the fallback hid a dead feature), and `runWebTurn` treated the narration the harness
  writes *before* an approval as the answer - closing the turn, and the panel, about two seconds after
  it appeared. While a web approval is pending the turn is not over and the deadline moves with the wait.
- Device log, 2026-12-02: `web mux socket opened, open frame sent=true`, `web approval requested for
  'bash'`, `approval for 'bash' allowed`, `web approval answer POST HTTP 200`.

Not covered: two clients may answer the same approval (first answer wins, the other gets `cancel`), and
the deny reason is not transmitted because the protocol has no field for it.

## Slash commands on a web-owned turn (decided)

The web API exposes `session/prompt` and no `session/query`. The harness runs its own commands
(`/compact`, `/permission`, `/plan`, `/goal`) only through `session/query`, so a command line sent to
`/api/session/prompt` would reach the model as prose: nothing executes and the model reads a slash.

The app therefore keeps a `/`-line off the page path entirely (`isCommandLine` in `DshProtocol.kt`,
tested by `DshCommandLineTest`): such a turn runs through the SDK, whose `session/query` is where the
command table lives. A web page that is open for the same conversation will not show that command's
effect until it re-reads the session - which it does on the next event or reload.
