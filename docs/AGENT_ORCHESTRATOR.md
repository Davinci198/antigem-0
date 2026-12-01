# Agent orchestrator — the feature behind the crew

What we already have, and what is missing.

Today the app can run OpenCode agents (the configured subagents), the DSH harness, and the
MCP bridge, but a person still plays the orchestrator by hand: spawn an agent, read its
report, run CI, merge, repeat. The proposal is to make that loop a screen.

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

## What the app must add

- **Worktree manager**: create/branch/clean per task, and refuse two tasks on one path.
- **Task protocol**: a small JSON file per task (the same shape today's `TASK.txt` has)
  written by the lead, read by the runner.
- **Runner**: starts the agent (subagent API where available, tmux pane for CLIs without
  one), captures the log, detects "idle", enforces the budget, kills stragglers.
- **Board UI**: tasks as cards (queued, running, review, merged, failed), live log tail,
  diff viewer, approve/reject with a rubric, and the CI status of each branch.
- **Model per role**: lead on a strong model, mechanical work on the cheapest one that
  passes review. The pool already exists; the crew just names who plays what.

## Failure modes to design for, not discover

- **Shared-file collisions**: forbid overlapping scope, or serialise by path prefix.
- **Claims that are not results**: every task ends with a diff and a CI status, never prose.
- **A stuck agent**: budget + idle timer, then kill and requeue with a narrower scope.
- **Cost runaway**: hard cap on parallel agents and per-task minutes; free models first.
- **Silent breakage at composition boundaries**: the reviewer's rubric must include
  "compiles", "tests", and "the string actually renders" — three different failures we hit
  in one evening.

## MVP, in order

1. Lead + 2 specialists + Reviewer, worktrees, task files, CI gate, and a plain board list.
2. Diff viewer with approve/reject, and the retry-on-red-CI path.
3. A fourth specialist and per-role model selection from the app.
4. Drafting the tasks by the lead from a single sentence, with the person approving the plan.
