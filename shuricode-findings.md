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
