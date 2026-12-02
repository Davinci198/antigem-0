# Agent orchestrator — the feature behind the crew

What exists, what is missing, and where each part lives.

Status on 2026-12-02: the loop below is built and used. Five states, gates at every transition, a
runner that drives a task to `review`, a board on the phone, and a fan-out path with a harvest step.
What is still missing is listed at the end, not woven into the description as if nothing worked.

## Where each part lives

| part | where | what it does | status |
| --- | --- | --- | --- |
| task protocol | `docs/TASK_PROTOCOL.md`, `~/dev/orchestrator/orch` | record fields, the five states, the legal transitions and their exit codes | done |
| worktree manager | `orch claim` / `orch fanout` | one worktree and branch per task or candidate; refuses overlapping scope or an existing branch | done |
| runner | `~/dev/orchestrator/orch-runner` | claims, feeds the lane prompt, kills on budget or silence, lets `orch finish` decide | done |
| board | the app: Settings → Utilitare → Sarcini | rows by state, report per task, PASS/FAIL with the ciRunId gate, Retry on failed | done |
| review notification | `OrchReviewNotifier` + `OrchReviewWorker` | one notification when a task reaches `review`; tapping it opens the board | done |
| fan-out and harvest | `orch fanout` / `orch harvest` | N candidates in parallel, one harvested branch, candidates kept for reference | done, hunk picking is manual |
| crew roster | `~/dev/fanout/README.md` | which model plays which role, measured | done |

The protocol is enforced by the CLI, not by convention: an illegal transition exits 5, PASS without a
recorded CI run exits 4, a finish without a report or a diff exits 3. That is why the runner cannot
merge - it never calls `verdict`.

## The crew

| role | count | what it does | never does |
| --- | --- | --- | --- |
| **Lead** | 1 | splits the goal into tasks, owns the branch, merges | edit files a specialist is editing |
| **Reviewer** | 1 | second opinion on every diff, with a rubric | write code |
| **Specialists** | 4 | one scope each: coding, bug hunting, mechanical/i18n, research | touch files outside its scope |

The shape is the one asked for in the request that started this document: **one main agent,
one second opinion, four specialists** — a lead that decides, a reviewer that disagrees on
purpose, and four narrow hands that never share a file. Four is a ceiling, not a target: the
MVP starts with two and adds the others once the task protocol has proven it can keep them
apart.

The reviewer exists because a single model grading its own work reproduces its own blind
spots. It is the same reason we review each other's diffs here.

## The unit of work

A **task** is the only thing an agent receives:

```
id, objective, scope (paths), constraints (no gradle, no adb, no push),
acceptance (CI green on branch X + which tests), budget (minutes, model), deliverable
= diff on its own worktree + a report
```

Two tasks may never share a path. That is the rule that kept today's six parallel agents
from colliding: separate worktrees, and a separate `strings_<domain>.xml` per agent, because
`strings.xml` is a single file and two agents writing it means one of them loses.

## The loop

1. Lead writes tasks for the worktrees it created.
2. Specialists run in parallel; the app tails each one's log and pane.
3. A finished task goes to **Reviewer**, not to the branch: diff + the specialist's claims.
4. Reviewer answers pass / fail with reasons; the lead merges only a pass **and** a green CI.
5. A red CI returns to the same specialist with the failing log, once; a second failure
   escalates to the lead instead of looping.

## What remains

- **Picking hunks in a harvest**: the CLI applies candidates whole. Choosing half of one and half of
  another is a human review step; the protocol describes it and the tool does not pretend to guess it.
- **Drafting tasks from one sentence**: the lead still writes the task record (`orch new`) by hand. The
  fields are the contract; a generator would have to fill them honestly or not at all.
- **Per-role model selection from the app**: the crew is chosen in the fan-out tooling, not from a screen.
- **A CI red that returns to the same specialist automatically**: `orch fail --reason reviewer` and
  `orch retry` exist, but the loop that decides to use them is still a person reading the board.

## Failure modes to design for, not discover

- **Shared-file collisions**: forbid overlapping scope, or serialise by path prefix.
- **Claims that are not results**: every task ends with a diff and a CI status, never prose.
- **A stuck agent**: budget + idle timer, then kill and requeue with a narrower scope.
- **Cost runaway**: hard cap on parallel agents and per-task minutes; free models first.
- **Silent breakage at composition boundaries**: the reviewer's rubric must include
  "compiles", "tests", and "the string actually renders" — three different failures we hit
  in one evening.

## MVP, in order

1. ~~Lead + 2 specialists + Reviewer, worktrees, task files, CI gate, and a plain board list.~~ done:
   `orch new`/`claim`/`finish`/`ci`/`verdict`, and the board on the phone.
2. ~~Diff viewer with approve/reject, and the retry-on-red-CI path.~~ done: the board reads the report
   and answers PASS/FAIL; `orch retry` puts a failed task back to `queued` from the phone.
3. A fourth specialist and per-role model selection from the app - partially: fan-out runs any number of
   candidates, the roles live in `~/dev/fanout/README.md`, not in a screen.
4. Drafting the tasks by the lead from a single sentence, with the person approving the plan - not done.

