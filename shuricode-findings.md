# Suricode findings

One entry per finding that Suricode triaged as `fix` or `rotate`, in the order they were fixed. A fix
counts only when a later scan stops reporting it.

## 2026-12-03 — run `6e1aaa57` on `5010113c` (release 1.4.10)

| verdict | severity | file | finding | action |
| --- | --- | --- | --- | --- |
| fix | high | `.github/workflows/release.yml` | cache poisoning: the publishing job restored Gradle cache state written by other refs while holding `GITHUB_TOKEN` and the release keystore | `setup-gradle` now runs `cache-write-only: true` — no restore in the release job, branches still get a warm Gradle User Home from its writes |

Finding id: `92fbfea3-67d8-4aec-a1e5-d0e7089bafec`.

## 2026-12-06 — run `f0fdb915` on `b6018277` (before 1.4.24)

| verdict | severity | file | finding | action |
| --- | --- | --- | --- | --- |
| fix | high | `.github/workflows/release.yml` | cache poisoning: the publishing job still carried a `setup-gradle` step, so the release build shared Actions cache state with jobs that hold `GITHUB_TOKEN` and the release keystore | the step is gone: the publish job touches no Actions cache (Go keeps `cache: false`). `build-standard.yml` now caches read-write on each branch's own ref; GitHub scoping plus no cache reads on the default branch means branch entries can never reach a release. `docs/CI_CACHE.md` and the two workflow header comments describe the new layout |

Finding id: `8ad57fc5-d9e1-4214-a7be-244ad58ace3b` (`14d0912c79657851e6b3bd5903dc6da746244fc2aeb598db1b8bba1679ca1f48`).
# Suricode findings — antigem-0

Scan runs recorded here as they come back. Each entry keeps the file, the verdict and Suricode's reason.

## Scan f4030135 (job 50c3e14b) — master @ 762f0c18 — 2026-12-08T12:08:22Z

14 findings: 2 fix, 1 policy, 18 ignored.

### fix — Replace SHA-1 memory block keying with a stronger hash
- File: `app/src/main/java/com/example/gemini/data/memory/MemoryBridgeClient.kt` (medium)
- Reason: `blockKey()` derives a persistent memory block key with `MessageDigest.getInstance("SHA-1")`; the key identifies saved blocks for apply/undo, so a collision-resistant digest (SHA-256) should be used.
- Precondition: if the bridge or stored data also depends on the key format, update both sides together.
- Fixed in `MemoryBridgeClient.blockKey()`: SHA-256, with the shared-digest precondition written into the KDoc. The function has no caller in the app, so no stored keys are migrated.

### fix — Restrict untrusted pet asset URLs before fetching them
- File: `app/src/main/java/com/example/gemini/ui/components/pet/pack/PackFrames.kt` (high)
- Reason: `PackSource.bytes` accepts arbitrary `http://`/`https://` sources and opens them with `URL(s).openConnection()`, following redirects. Reachable from `pet_create`, `pet_update`, `pet_import`; no check that the destination is public, no block on loopback/link-local/private addresses, no redirect re-validation.
- Constraint: keep legitimate imports from user web assets, local files and data URIs; do not remove the feature.
- Fixed in `PackSource.fetch()`: every hop is checked, redirects are followed by hand (`instanceFollowRedirects = false`, max 5) so each `Location` is validated, a redirect to a non-http(s) URL is refused, and a name that resolves to any loopback/link-local/private/CGNAT/multicast/unique-local address is rejected. Local paths, `file://` and `data:` sources are untouched.

### policy — Exported launcher aliases are intentional
- File: `app/src/main/AndroidManifest.xml` (medium)
- Reason: `.TermuxAntiTermAlias` and `.TermuxClassicAlias` declare `MAIN`/`LAUNCHER` filters; exporting launcher entries is required for Android to list and start them.
- No code change.

## Scan a6b4f0c4 (job a6b4f0c4) — master @ ceb858de — 2026-12-08T20:58:03Z

19 triaged: 0 fix, 0 rotate, 1 policy, 18 ignored. Nothing to change in code.

### policy — Exported launcher aliases are intentional
- File: `app/src/main/AndroidManifest.xml` (medium)
- Reason: `.TermuxAntiTermAlias` and `.TermuxClassicAlias` carry `MAIN`/`LAUNCHER` filters; a launcher entry has to be reachable from outside the app or it cannot appear on the home screen.
- Decision: keep the aliases exported. The separate `.TermuxActivity` exposure is handled on its own; the aliases stay as they are.
- No code change.
