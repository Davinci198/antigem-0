# Suricode findings

One entry per finding that Suricode triaged as `fix` or `rotate`, in the order they were fixed. A fix
counts only when a later scan stops reporting it.

## 2026-12-03 — run `6e1aaa57` on `5010113c` (release 1.4.10)

| verdict | severity | file | finding | action |
| --- | --- | --- | --- | --- |
| fix | high | `.github/workflows/release.yml` | cache poisoning: the publishing job restored Gradle cache state written by other refs while holding `GITHUB_TOKEN` and the release keystore | `setup-gradle` now runs `cache-write-only: true` — no restore in the release job, branches still get a warm Gradle User Home from its writes |

Finding id: `92fbfea3-67d8-4aec-a1e5-d0e7089bafec`.
