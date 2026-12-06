# plan.md — UI parity with upstream AntiGem

Scope: close the visible gaps between this fork and `antigem/antigem` (2.0.7-beta.4), audited by the lane fleet on 2026-12-06. Sources: `analiza agentii/2026-12-06-ui-parity/*.md`.

Rules: one branch per workstream, PR to master, CI is the compiler, device test before a release. Nothing lands on master by direct push.

## Status legend
`todo` · `wip` · `done` · `skip`

## Workstreams (value order)

| # | area | what a user gets | audit | estimate | status |
| - | ---- | ---------------- | ----- | -------- | ------ |
| 1 | chat notifications | reply/approve from the shade, banner in app, settings toggles; today the ported notifier is never started | mercury-notifications.md | ~500 lines | wip |
| 2 | appearance | per-side light/dark gallery, terminal ANSI colors from the theme, text size 75-130%, wallpaper after them | muse-appearance.md | ~750 for 5 items | wip |
| 3 | beta channel + updater | switch to beta, channel-aware version.json/release selection, adjustable check interval | subq-updater-beta.md | ~150 lines | wip |
| 4 | DSH settings + presets | native screen for providers/models/plugins/MCP/reinstall instead of the WebView; show the same presets | hy4-dsh.md | pending | todo |
| 5 | chat wallpapers | picture behind chat/sidebar/terminal with fade/soften | beam-chat-wallpapers.md | ~1900 lines | todo |
| 6 | agents screens | whatever daily-use gap flash names | flash-agents.md | pending | todo |
| 7 | settings sections | the five missing sections poolside lists | poolside-settings.md | pending | todo |
| 8 | home-screen widgets | Chats + Actions Glance widgets | iceman-widgets.md | ~900-1300 | todo |
| 9 | small surfaces | drawer/onboarding/bubble merge-ins | solar-small-surfaces.md | ~4-5 days | todo |
| 10 | i18n | EN+RO for every ported surface; do it per workstream, not at the end | inkling (rerun) | per area | todo |

## Decisions already made
- Codex: not ported, the fork has no such backend; raw `CODEX` values stay undispatchable.
- Miniapps (4436 UI + 4250 data): skip for now.
- Wallpaper art + settings search: decide after #2 lands (they need a palette/prefs decision).

## Open decisions
- single palette vs dual (light/dark) gallery: will change `ThemePrefs` keys, decide before #2 merges.
- beta must not break self-update: keystore identity between `app/release.jks` and the CI secret has to be verified before shipping a beta switch.
