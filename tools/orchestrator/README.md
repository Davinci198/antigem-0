# orchestrator

The task bookkeeping for the Antigem work lanes: a protocol, a CLI that enforces it, a runner that
drives a task as far as `review`, and a publisher that puts the CLI where the phone can see it.

```
orch             the CLI: task records, the five states, every gate
orch-runner      claims a queued task, runs the lane, stops at review
orch-sync        publishes orch to /sdcard/AntiGem/orch (the copy the app runs)
TASK_PROTOCOL.md the contract: record fields, states, gates, fan-out, failure handling
tests/           the runner harness + a fake specialist
```

## Where the state lives

`orch` keeps its workspace beside itself: `<orch dir>/workspace/tasks/<id>.json`, reports in
`workspace/reports/`. Because the phone runs the published copy at `/sdcard/AntiGem/orch/orch`, that
copy's workspace is the single board both sides read — Termux writes it with the same path the app
reads.

```sh
~/dev/orchestrator/orch-sync            # after every change to orch
python3 /sdcard/AntiGem/orch/orch board # the same board the phone shows
```

## The CLI

| command | what it does | refusals |
|---|---|---|
| `new --goal --owner --scope --budget --model [--acceptance]` | create a queued task | 2: overlapping scope or existing branch |
| `board [--json]` / `list` | the active board | – |
| `claim <id>` | queued → running; creates worktree and branch (the only git write) | 2: branch exists; 5: wrong state |
| `finish <id> --report <path>` | running → review | 3: report missing/empty, worktree missing, no diff |
| `ci <id> --run <id>` | record the CI run id | 5: wrong state |
| `verdict <id> --verdict PASS\|FAIL --reason` | records approval (PASS) or fails the task | 4: PASS without a green run pinned to the tip; 5: wrong state |
| `merge <id> [--check] [--no-push]` | review → merged: fast-forwards master onto the approved, green tip | 2: not a fast-forward/HEAD not master; 4: approval or CI pin mismatch; 7: local merge, push failed |
| `fail <id> --reason budget\|idle\|crash\|reviewer` | running → failed | 5 |
| `retry <id> [--scope]` | failed → queued, clears evidence, retryCount + 1 | 5 |
| `fanout <id> --agents a,b [--budget]` | turn a queued task into a fan-out: one worktree/branch per candidate | 2: fewer than two agents, duplicates |
| `harvest <id> --agents a,b` | apply the chosen candidates onto `try/<id>-harvested`; candidates stay | 3: conflict or nothing to commit; 5: not a fan-out |
| `show <id>` | the record as JSON | 1 |
| `archive <id>` | merged/failed → `workspace/tasks/archive/` | 5 |
| `stats` | per-state counts, median queue-to-merge, failures by reason | – |

An id may be an unambiguous prefix of one (the board shows eight characters); an ambiguous prefix is
refused with exit 1 rather than guessed. Unknown id is exit 1.

## The runner

```sh
ORCH=/sdcard/AntiGem/orch/orch \
ORCH_LANE_CMD='free-pi run' \
~/dev/orchestrator/orch-runner
```

For a fan-out task `claim` cuts one worktree per candidate and the runner starts one lane per
candidate in parallel, each with its own log, budget and idle limit. The runner stops there on purpose:
a fan-out has no branch until `orch harvest`, and harvest is a review decision, not a scheduling one.
It exits 0 when at least one candidate committed, 1 otherwise, and prints
`fanout <id>: N/M candidates reached a commit; harvest next`.

It claims one queued task, writes the lane prompt to the specialist's stdin, and stops the lane on
budget (`budgetMinutes`) or when it has written nothing for `ORCH_IDLE_SECONDS`. Then it calls
`finish` and lets the protocol decide. It never calls `verdict`, so it cannot merge, and it never
touches the shared repository beyond `claim`'s worktree.

## Tests

```sh
tests/run-tests.sh                                        # against /sdcard/AntiGem/orch/orch
SRC_ORCH=~/dev/orchestrator-stepfun/orch tests/run-tests.sh  # against another implementation
```

Six scenarios in an isolated playground: happy path to review, over-budget, silent lane, crashing
lane, retry/show, prefix resolution, empty queue. The last line is `runner tests: PASS` or `FAIL`.

## The agent roster (for the app container)

`orch-roster` publishes `/sdcard/AntiGem/orch/roster/roster.json`: agent name/model/mode/description
plus the prompt **text** and its hash, providers as id/host/model ids, MCP as name/type/url, skills with
a `SKILL.md` hash.

The prompt text has to cross — a hash cannot rebuild an agent — so the generator guards it: it refuses
a prompt containing a credential shape (`sk-`, `nvapi-`, `Bearer`, `AKIA`, `cai_`, `hms-`,
`shuri_mcp_`), a private path, `/sdcard`, a URL or an IPv4 literal, and it refuses output containing a
credential value read from the config. No API key is ever published; the container enters its own in
Settings → OpenCode, then verifies parity:

```sh
ORCH_ROSTER_CONFIG=<its opencode.json> python3 /sdcard/AntiGem/orch/orch-roster --verify
```

It passes when only the keys differ (they are not in the roster) and fails on a different prompt, a
missing agent or a moved skill hash. `--strict` also refuses broken skill symlinks instead of listing
them. `--emit-config` writes `agents.block.json`, an `{"agent": {...}}` fragment the container can merge
into its own config: agents only, no providers, no keys. Inside the container, `--apply <config>`
merges the published agents into that config (backup first, providers untouched, and it proves the
written block matches the roster).

## One board

`/sdcard/AntiGem/orch/workspace` is authoritative: the app's container can only read there, and the
terminal runs the published `orch`, so both see one board. The checkout's `workspace/` is a working
copy, not the truth. The board is never created implicitly: if `/sdcard` is not mounted, `orch` refuses
with exit 3 instead of manufacturing an empty board (the marker is `workspace/.board-id`).

`orch-roster --apply <config>` merges the agents into a container config, and
`orch-roster --verify-agents <config>` proves the agent names, models and prompt hashes match the
published roster without needing the skills tree.
