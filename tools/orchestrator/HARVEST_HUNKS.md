# Harvest with hunk selection — design

Status: **implemented** for `orch hunks`, `orch harvest --pick` / `--drop`, and `orch harvest --plan FILE`,
with 36 end-to-end tests against a scratch git repository (`tests/harvest-pick-test.sh`).
Originally revised after a code review (hy4) that measured the claims against `orch`, git 2.56 and the
protocol. Ten corrections are folded in below; the original wording that failed is gone, not softened.

Today `orch harvest` applies each candidate's diff **whole**. When two candidates touch the same file
and one hunk is good while the other is not, the reviewer throws away the good work with the bad. The
fix is not "let a CLI guess": it is to let a person choose hunks by id, and to prove mechanically that
exactly those hunks landed.

## Decisions (lead, this document's authority)

| question | decision |
| --- | --- |
| Who may author a selection | the **lead**. The plan names its author, because someone is accountable when a hunk of a candidate's work disappears and the harvest still passes CI. |
| Fan-out only, or single lane too? | **fan-out only**. A single-lane task has nothing to choose between; `--pick` there is a protocol refusal (exit 5), same as harvest today. |
| Stale listing | **refuse** (exit 3) and ask for a re-list. "Apply whatever still matches" is not a behaviour this command has. |

## Hunk ids

An id is a **content hash** over the file path and the hunk block (header + body lines), rendered
`path/to/file.kt#a1b2c3d4` (first 8 hex of SHA-256). The **full id is the id**: it is what `--pick`
accepts, what `plan.json` stores, and what the record keeps. There is no short tail and no
number-to-id mapping.

Because the `@@` header is part of the hash, the same body at two positions is two ids — position is
part of identity, which is what makes a skipped hunk leave the others untouched. The `-1`/`-2` suffix
in the parser is defensive only: it would fire for byte-identical blocks at the same position, which a
real diff cannot produce.

Ids are computed from `git diff --binary <base>...<candidate>`, the same command harvest applies, aimed
at the recorded base commit (below), so a listing always describes the diff that will be used.

## Text only, and that is a refusal, not a silent skip

`git diff --binary` emits sections that have no `@@` block: `GIT binary patch` payloads, `old mode` /
`new mode` / `new file mode` lines, and pure renames. They cannot be given hunk ids, and the multiset
proof below cannot see them.

So `orch hunks` **refuses** (exit 3) a candidate whose diff contains a binary, mode-only or rename-only
section, naming the paths. Selection applies to text diffs; taking a candidate whole (no `--pick`)
still works for any diff, exactly as today. Pretending those changes are selectable would be worse
than saying they are not.

## Interface

```
orch hunks <id> [--agent NAME]
```
Read-only. For each candidate, in the order the fan-out declared them: branch, recorded base commit,
then one line per hunk — full id, `@@` header, `+N/-M`, first changed line as preview. Ends with the
exact `orch harvest` line that takes the whole candidate. A candidate whose diff is empty prints
`no diff`; a candidate whose diff is not text prints `not selectable: <why>` and exits 3.

```
orch harvest <id> --agents mercury,beam [--pick mercury:<id>,<id>] [--pick beam:all]
                                          [--drop mercury='breaks auth'] [--plan FILE]
```
- no `--pick` for an agent → the whole candidate (status `taken`)
- `--pick agent:all` → the whole candidate
- `--pick agent:<id>,<id>` → exactly those hunks (status `partial`); the rest are recorded as dropped
  with `reason: null` and `source: "not selected"`
- `--drop agent='reason'` → nothing from that candidate (status `dropped`); the reason is mandatory
- `--plan FILE` → apply a plan written earlier; here **every** dropped hunk needs a non-empty reason
  (flags may leave it null, a written plan may not)

Flags and `--plan` are mutually exclusive. On success it prints, per agent, `taken:` / `dropped:`, then
today's line. The commit message names order and counts:
`harvest: <id> from mercury,beam (mercury: 3/5 hunks; beam: whole)`.

## Staleness: two commits, not a merge-base

Listing records `baseCommit = git rev-parse master` **and** `candidateTip = git rev-parse <branch>`.
Harvest refuses unless both still match. `merge-base` was the first draft's check and it does not work:
a candidate that gains a commit and a master that moves both leave the merge-base unchanged, which is
precisely the case that must be caught.

## Applying, and proving what landed

1. Check `master` still equals `baseCommit` and each candidate tip still equals its `candidateTip`.
   Otherwise exit 3, nothing written, message says "re-list".
2. For each chosen hunk, in plan order: cut the hunk out of the candidate's current diff **without
   recomputing anything**, keeping the file section's original
   `diff --git` / `index <preimage>..<postimage> <mode>` / `---` / `+++` lines verbatim, then
   `git apply --3way --recount` it into the harvest worktree (created from `master`, as today).
   The preimage blob must exist in the repository; if git reports that it lacks it, that is exit 3,
   not a fallback to direct application. A recomputed `index` line silently disables the 3-way merge,
   so recomputation is forbidden here.
3. **Proof, in this order.**
   - *Each application changes the tree.* A hunk already present in `master` makes `git apply` return 0
     with no tree change; comparing the worktree tree hash before and after each application catches
     it. This, not the line comparison, is what refuses duplicates.
   - *True multiset at the end.* Added lines are keyed by `(path, hunk id, line text)` and counted, not
     set-compared; the resulting multiset must equal the concatenation of the chosen hunks' added lines.
     A chosen set that itself repeats a hunk is refused before applying.
   - *Counted after staging.* `git add -A` runs first and the added lines are read from the staged tree
     (`git diff --cached master`), because `git diff master` ignores untracked files — a chosen hunk
     that creates a file would otherwise look like a missing one.
4. Any failure rolls back exactly as today: worktree removed, branch deleted, record untouched, task
   stays `running`, re-runnable.

Order is fixed: candidates in plan order, hunks in their original diff order. Order and counts are
printed and committed, so the second candidate's result never depends on a hidden sort.

## Failure cases

| situation | result |
| --- | --- |
| unknown task, unknown candidate | exit 1 |
| **unknown hunk id** (typo, or listed from another candidate) | exit 1 — a bad value, not a failed harvest |
| candidate branch deleted | exit 3, names the branch; nothing applied |
| master moved since listing | exit 3, "re-list", nothing written |
| candidate gained a commit since listing | exit 3, "re-list", nothing written |
| hunk id absent from the candidate's current diff | exit 1 |
| diff contains binary / mode-only / rename-only sections | exit 3 from `hunks`, naming the paths |
| hunk fails to apply, or the preimage blob is missing | rollback, exit 3, names id + file |
| application leaves the tree unchanged (already present) | rollback, exit 3, names id + file |
| multiset mismatch after applying | rollback, exit 3, names the first differing hunk |
| harvest branch already exists | exit 2 (today's rule: one harvest per task) |
| task not `running`, or not a fan-out | exit 5 |
| `--drop` without a reason | exit 2, plan not written |
| candidate with an empty diff | `empty`; contributes nothing, not an error |

## Provenance, at three levels

1. **Bytes** — `workspace/harvests/<id>/<agent>.diff` is the exact diff the ids were computed from;
   `harvested.patch` is what was applied. Both survive the task.
2. **Plan** — `plan.json`: task, author, createdAt, baseCommit, order, and per candidate
   `{agent, branch, candidateTip, status, taken: [full ids], dropped: [{id, reason, source}]}`.
3. **Record** — additive fields in the task file:
   `harvestSelection: [{agent, branch, baseCommit, candidateTip, status, taken, dropped, patchSha256}]`.

`harvestedFrom` keeps its protocol meaning — **agents whose diffs contributed** — so it is derived from
agents with at least one taken hunk. A dropped agent appears only in `plan.json` and
`harvestSelection`; it never enters `harvestedFrom`, the commit message or the printed summary.

## Protocol changes this implies

- §4.2: replace "the CLI applies them whole" and "picking individual hunks … is not automated" —
  picking is supported, and one harvest per task still holds.
- §4.2 step 4 (commit message): `harvest: <task-id> from <agents>` becomes
  `harvest: <task-id> from <agents with taken hunks> (<per-agent counts>)`.
- §3.1: a report lists dropped hunks under **Deliberately left out** — the same category as a waived
  gate.
- §5.1 and retirement stay **untouched**: re-harvesting a red harvest branch is not defined by this
  change, and the document does not decide it. Until the lead writes that rule, exit 2 stands.

## Defaults kept from the three proposals

- hunk granularity, not line granularity
- exit 3 for "no clean result", exit 2 for "branch exists", exit 1 for a bad value
- a dependent hunk that cannot apply **stops** the harvest and names the dependency; no auto-dropping
- dropped hunks appear in the report's Deliberately left out section

## Test list (for the implementation)

1. whole candidate, no `--pick` → identical result to today's harvest
2. `--pick` a subset → only those hunks in the tree; plan records the rest with `reason: null`
3. two candidates, one file, disjoint hunks → both land, order as given
4. skipped hunk in the middle → remaining ids unchanged and still apply
5. candidate gains a commit after listing → exit 3, "re-list" (caught by `candidateTip`, not merge-base)
6. master moves after listing → exit 3, "re-list"
7. hunk context changed so it cannot apply → rollback: no worktree, no branch, record unchanged
8. `--drop` without a reason → exit 2, plan not written
9. `--plan` with an empty drop reason → exit 2; with an unknown id → exit 1
10. hunk already present in master → application leaves the tree unchanged → exit 3
11. chosen hunk that creates a new file → counted after `git add -A`, harvest succeeds
12. binary or mode-only candidate → `orch hunks` exits 3 naming the paths
13. `--pick` on a single-lane task → exit 5
14. dropped agent → absent from `harvestedFrom`, commit message and print; present in `harvestSelection`
