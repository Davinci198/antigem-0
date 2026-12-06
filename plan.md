# plan.md — UI parity with upstream AntiGem

Scope: close the visible gaps between this fork and `antigem/antigem` (2.0.7-beta.4), audited by the lane fleet on 2026-12-06. Sources: `analiza agentii/2026-12-06-ui-parity/*.md`.

Rules: one branch per workstream, PR to master, CI is the compiler, device test before a release. Nothing lands on master by direct push.

## Status legend
`todo` · `wip` · `done` · `skip`

## Workstreams (value order)

| # | area | what a user gets | audit | estimate | status |
| - | ---- | ---------------- | ----- | -------- | ------ |
| 1 | chat notifications | reply/approve from the shade, banner in app, settings toggles; today the ported notifier is never started | mercury-notifications.md | ~500 lines | wip (mercury, feat/ui-notif) |
| 2 | appearance | per-side light/dark gallery, terminal ANSI colors from the theme, text size 75-130%, wallpaper after them | muse-appearance.md | ~750 for 5 items; slice 1 = font scale, terminal ANSI, dual gallery | wip (muse, feat/ui-appearance) |
| 3 | beta channel + updater | switch to beta, channel-aware version.json/release selection, adjustable check interval | subq-updater-beta.md | ~150 lines | wip (subq, feat/ui-updater) |
| 4 | DSH settings + presets | native screen for providers/models/plugins/MCP/reinstall; 15 presets upstream vs 13 here (missing cerebras, together, zhipu; minimax baseUrl empty); 6 of 12 features partial, two config sources | nemotron-dsh-verify.md + hy4-dsh.md | 4S 4M 2L; native 9-page screen already exists - gaps are presets (42 named upstream), MCP CRUD, bridge /api/dsh (unsupported today); bridge parity ~10300 | wip (hy4, feat/ui-dsh) |
| 5 | chat wallpapers | picture behind chat/sidebar/terminal with fade/soften | beam-chat-wallpapers.md | ~1900 lines; slice 1 = picture mode + fade/soften + settings card | wip (beam, feat/ui-wallpaper) |
| 6 | agents screens | DSH missing from status dot and accounts, Claude per-model weekly limits, sign-out confirmation, SKILLS pages, a11y | flash-agents.md | ~1000 for items 1-8, ~1700 total; quota groups ~560 | wip (flash, feat/ui-agents) |
| 7 | settings sections | 55 sections upstream vs 33 here (18 present, 12 partial, 5 missing: About ~2000, Themes ~200, Language ~50, Hermes, Project checkpoints ~100) | poolside-settings.md | 13-18h; branch takes Language + checkpoints + Themes entry, About next round | wip (poolside, feat/ui-settings) |
| 8 | home-screen widgets | Chats (4x3) + Actions (4x1) Glance widgets; Scripts (3x2) high risk | iceman-widgets.md | ~900-1300; Scripts +500 | wip (iceman, feat/ui-widgets) |
| 9 | small surfaces | drawer/onboarding/bubble merge-ins | solar-small-surfaces.md | ~4-5 days | wip (solar, feat/ui-small; merge-ins only) |
| 10 | i18n | EN+RO per workstream, not at the end. Measured: 3614 distinct keys, ~90% net-new, ~7228-7450 entries EN+RO. Per area: settings 2640 (401 placeholders, 23 plurals), dsh 519, agents 213, appearance 176, homescreen 133, updater 26, attention 17 | inkling-i18n-cost.md | ~7.3k entries | todo (per workstream) |

## Decisions already made
- Codex: not ported, the fork has no such backend; raw `CODEX` values stay undispatchable.
- Miniapps (4436 UI + 4250 data): skip for now.
- Wallpaper art + settings search: decide after #2 lands (they need a palette/prefs decision).

## Open decisions
- single palette vs dual (light/dark) gallery: will change `ThemePrefs` keys, decide before #2 merges.
- beta must not break self-update: keystore identity between `app/release.jks` and the CI secret has to be verified before shipping a beta switch.

## Tooling
- `scripts/ci-watch` (also at `~/.local/bin/ci-watch`): one process that waits for the latest CI run of any number of branches and prints the first compile errors per failure. One watcher instead of one shell per branch; exits as soon as the runs finish.
