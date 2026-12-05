# OpenCode: where this build differs from upstream

Compared against upstream `SantoshKurmi/antigem` `v2.0.7-beta.4` (`ai.antigem`). Keep this table current when
porting another upstream OpenCode change: a difference that is not written down is a difference nobody protects.

| Area | Upstream | Here | Risk if lost |
| --- | --- | --- | --- |
| Launcher and background service | `ensureOpenCodeWrapper` starts `opencode serve --service` and waits for its pid in `service.json`; a live pid is trusted. | Same, plus a health check: the service counts as up only if the pid is alive **and** the port answers. Otherwise the registered process is killed, orphaned `serve --service` processes are stopped, the stale registry is removed and one clean service is started. If a foreign program owns the port, it says so and points at `opencode service set port`. | The user-visible failure it fixes: `Managed service port 49374 ... already in use` after a service survives an app update or a container restart. Upstream still has it. |
| Event stream | The app talks to the app's own Go bridge, which proxies the stream. | The app talks to `opencode serve` directly; the SSE request sends `Accept-Encoding: identity`. | Without it a proxy/HTTP stack may buffer the stream, so tokens arrive in bursts or not at all. |
| Local ports | Release `ai.antigem`: 1236/1237/8767. Debug: 1238/1239/8768. | `com.antigem`: 1236/1237/8767, the same block as upstream's release (the 1246 block was reverted together with the package rename). | With both apps installed, only one may be open: the other app's requests reach its bridge, get `401`, and end as `too_many_attempts`. |
| User-visible text | English literals in `OpenCodeChatBackend`, `OpenCodeBridgeClient`, `OpenCodeAuth`. | Status, toasts, model errors and chat titles come from `strings_opencode_ui.xml` (`oc_*`), with Romanian in `values-ro`. | The OpenCode screens fall back to English while the rest of the app is Romanian. |
| Install location | `~/.opencode/bin/opencode`, started through the bundled glibc loader. | Same. | — |

## Not ported yet

- `browser_*` tools beyond `browser_open_url` (upstream's `BrowserMcp.kt`, 1 375 lines: `browser_find`,
  `browser_read_page`, `browser_get_page_text`, `browser_form_input`, `browser_handle_dialog`, `browser_batch`,
  `browser_lock`).
- The CDP multiplexer (`CdpBrowserMux.kt`, 915 lines) that lets Playwright/Puppeteer attach to a tab.
- `browser_computer` (screenshot + coordinate clicks) and `browser_read_network`.

These are the remaining browser layers; the resource blocker (`ResourceBlocker.kt`) is already in.
