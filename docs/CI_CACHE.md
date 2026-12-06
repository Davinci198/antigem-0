# CI cache: what is stored, who restores it, what was measured

Nothing in this repository deletes a cache entry. There is no prune step and no
`actions: write` permission anywhere; only GitHub's own size-based eviction removes an entry.
`cache-prune.yml` exists to *report* usage, with `actions: read` only.

## Families

| Cache | Key | Written by | Restored by |
| --- | --- | --- | --- |
| Gradle User Home (`~/.gradle/caches`, holds `build-cache-1`) | `setup-gradle` default | `build-standard.yml`, on the branch's ref | the same branch |
| Gradle configuration cache (`.gradle/configuration-cache`) | `gradle-cc-branch-<os>-<hash>-<commit>` | `build-standard.yml` | the same branch, via `restore-keys` |
| Go modules + build output | keyed on `agy_ide_bridge/go.sum` | `build-standard.yml` | the same branch |

The publishing job (`release.yml`) keeps no Actions cache: no `setup-gradle` step, Go with
`cache: false`. It holds `GITHUB_TOKEN` and the release keystore, so it builds cold rather than
restoring state it did not produce (Suricode/zizmor cache-poisoning). GitHub scopes every cache to
the ref that wrote it, and nothing on the default branch reads one, so a branch's entries can never
reach a release build. A release passes no `versionCode` floor; a branch takes the newest release's
`versionCode` as a floor. The configuration cache is branch-scoped on purpose: it is invalidated by
any change to build logic, so a stale entry only ever costs a re-configure. A release keeps no
configuration cache at all - it would be stale by construction, because `app/build.gradle.kts` reads
`version.json` while configuring.

`docs` note: the measurements below were taken while `release.yml` was still writing the shared
Gradle User Home; they describe the 208 MB restore a branch used to get from the default branch.
With branch-scoped caching the restore path is the same machinery, but only a branch's own earlier
runs feed it.

## Measured (run 46990343909, branch `fix/protected-strings`, 2026-12-02)

Green run, 11 minutes end to end:

```
22:59:35 Received 217739767 of 217739767 (100.0%)   -> Gradle User Home, ~208 MB
22:59:36 Cache restored successfully               -> Go module cache (104 KB)
22:59:37 Cache restored successfully               -> Go build cache (41 MB)
22:59:40 key: gradle-cc-branch-Linux-1372d01d...-a73a296f...
22:59:40 Cache not found for input keys: gradle-cc-branch-Linux-...   (first run for this key)
23:10:10 Cache saved with key: gradle-cc-branch-Linux-...-a73a296f...
```

Build-cache reuse inside those 11 minutes:

```
17 tasks FROM-CACHE
22:59:48 Calculating task graph as no cached configuration is available for: :app:assembleStandardRelease
23:06:48 BUILD SUCCESSFUL in 7m 3s     (assemble)
23:10:07 BUILD SUCCESSFUL in 3m 18s    (unit tests)
```

So the restore path is real at runtime, not just configured: ~208 MB of Gradle User Home came back
from storage, 17 tasks were satisfied from `build-cache-1`, and the configuration cache was written
at the end of the run rather than restored, because that key had never been seen before.

## When a build hangs

Two runs on 2026-12-02 sat in the Gradle step for over two hours with no output, and every job
behind them waited. The default job timeout is six hours. Both workflows now carry
`timeout-minutes: 45` on the job and `30` on the Gradle step, so a hang fails in under an hour and
names the step. A timeout skips `Upload Gradle reports on failure` (GitHub cancels the job), so the
step timeout is what makes the stall visible.
