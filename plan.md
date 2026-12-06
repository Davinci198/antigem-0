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
| 4 | DSH settings + presets | native screen for providers/models/plugins/MCP/reinstall; 15 presets upstream vs 13 here (missing cerebras, together, zhipu; minimax baseUrl empty); 6 of 12 features partial, two config sources | nemotron-dsh-verify.md + hy4-dsh.md | 4S 4M 2L; config unify ~400, web parity ~500 | todo |
| 5 | chat wallpapers | picture behind chat/sidebar/terminal with fade/soften | beam-chat-wallpapers.md | ~1900 lines | todo |
| 6 | agents screens | DSH missing from status dot and accounts, Claude per-model weekly limits, sign-out confirmation, SKILLS pages, a11y | flash-agents.md | ~1000 for items 1-8, ~1700 total; quota groups ~560 | todo |
| 7 | settings sections | 55 sections upstream vs 33 here (18 present, 12 partial, 5 missing: About ~2000, Themes ~200, Language ~50, Hermes, Project checkpoints ~100) | poolside-settings.md | 13-18h | todo |
| 8 | home-screen widgets | Chats (4x3) + Actions (4x1) Glance widgets; Scripts (3x2) high risk | iceman-widgets.md | ~900-1300; Scripts +500 | todo |
| 9 | small surfaces | drawer/onboarding/bubble merge-ins | solar-small-surfaces.md | ~4-5 days | todo |
| 10 | i18n | EN+RO for every ported surface; do it per workstream, not at the end; inkling's estimate failed twice and is being retried | inkling (rerun) | per area | todo |

## Decisions already made
- Codex: not ported, the fork has no such backend; raw `CODEX` values stay undispatchable.
- Miniapps (4436 UI + 4250 data): skip for now.
- Wallpaper art + settings search: decide after #2 lands (they need a palette/prefs decision).

## Open decisions
- single palette vs dual (light/dark) gallery: will change `ThemePrefs` keys, decide before #2 merges.
- beta must not break self-update: keystore identity between `app/release.jks` and the CI secret has to be verified before shipping a beta switch.
