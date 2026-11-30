# dsh-antigem — the AntiGem bridge for DeepSeek Harness

Exposes the seven MCP servers that the AntiGem Android app runs on its loopback bridge to DeepSeek Harness, so a session can control the app and the phone directly instead of being limited to files and shell.

| Tool prefix | Bridge path | What it gives the session |
| --- | --- | --- |
| `mcp__browser__*` | `/browser` | Read and drive the app's webview tabs. |
| `mcp__terminal__*` | `/terminal` | The app's terminal sessions, alongside the guest shell. |
| `mcp__google_flow__*` | `/google_flow` | Google Flow automation. |
| `mcp__custom_plugin_developer__*` | `/extension_developer` | The webview-extension developer MCP: draft, write, install and test app extensions. |
| `mcp__android_automation__*` | `/android` | Device control through the app's automation service. |
| `mcp__notes__*` | `/notes` | The app's notes store. |
| `mcp__theme__*` | `/theme` | The app's theming. |

![Bundles on the left and the tools they expose on the right, joined by a link pin](preview.svg)

### The app's own tools

Above those seven servers sits one more, `/antigem`: it is about the app itself rather than a capability, and it is the
first place a session looks when something else fails.

| Tool | What it does |
| --- | --- |
| `mcp__antigem__antigem_health` | Bridge port, sandbox mode, workspace, and which of the seven servers answers. |
| `mcp__antigem__antigem_notify` | Posts a notification, so a long job can report from the background. |
| `mcp__antigem__antigem_open` | Brings AntiGem to the front. |
| `mcp__antigem__antigem_open_url` | Hands an http(s) link to the phone's browser, `NEW_TASK` included. |
| `mcp__antigem__antigem_clipboard` | Copies text to the clipboard for the user to paste elsewhere. |
| `mcp__antigem__antigem_device` | Battery, charging, free storage, active network, screen state, uptime. |
| `mcp__antigem__antigem_session_journal` | Reads a session's event journal from the harness store on disk (read-only). |

A background activity start is refused by Android 10+; `antigem_open_url` reports that as an error instead of pretending
the link opened. The page being in front is the normal case, where it works.

## Sandbox and approvals

The bundle sets one sandbox mode and leaves approvals alone:

| `ANTIGEM_FULL_ACCESS` | Mode |
| --- | --- |
| `1` | `danger-full-access` |
| anything else | `DSH_PERMISSION_MODE`, or `workspace-write` when unset |

The app sends the variable on every boot, `0` included. `workspaceRoot` is `process.cwd()`. The `danger-full-access-ask` preset is defined because `permission-presets` refuses to boot when a sandbox and approval pair matches no preset; it is never selected by this bundle.

## Sessions

Every chat the app starts runs in one shared guest directory. The harness files sessions by working directory, so putting both sides in the same one is what makes a session started in the app appear in the harness's own web page and the other way round. Sessions saved under a different directory keep it and resume there.
