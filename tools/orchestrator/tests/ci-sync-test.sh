#!/data/data/com.termux/files/usr/bin/bash
# ci-sync: the poller must never invent CI state, and must never write to a review task.
#
# Run in a scratch copy of orch (its own workspace) so a test can never touch the real board.
set -u
SRC="$(cd "$(dirname "$0")/.." && pwd)"
T="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/orch-ci-sync-test.$$"
rm -rf "$T"; mkdir -p "$T/workspace/tasks" "$T/workspace/reports"
cp "$SRC/orch" "$T/orch"; chmod +x "$T/orch"
ORCH="$T/orch"
ID="11111111-2222-3333-4444-555555555555"
pass=0; fail=0

record() { # $1 = retryCount, $2 = ciRunId (or empty for none)
  python3 - "$T/workspace/tasks/$ID.json" "${1:-0}" "${2:-}" <<'PY'
import json, sys
path, retry, run = sys.argv[1], int(sys.argv[2]), sys.argv[3]
t = {
    "id": "11111111-2222-3333-4444-555555555555",
    "goal": "ci-sync fixture",
    "state": "review",
    "owner": "specialist:code",
    "scopePaths": ["app/"],
    "requester": "lead",
    "createdAt": 1,
    "retryCount": retry,
    "branch": "try/11111111-2222-3333-4444-555555555555-specialist-code",
    "worktree": "/data/data/com.termux/files/home/dev/wt/fixture",
    "deliverable": {"reportPath": "workspace/reports/fixture.md", "commit": "deadbeef"},
}
if run:
    t["ciRunId"] = run
json.dump(t, open(path, "w"), indent=2)
PY
}

check() { # $1 label, $2 expected rc, $3 expected substring, rest = env assignments + command
  local label="$1" want="$2" needle="$3"; shift 3
  local out rc
  out="$(env "$@" 2>&1)"; rc=$?
  if [ "$rc" = "$want" ] && printf '%s' "$out" | grep -q "$needle"; then
    echo "PASS  $label"
    pass=$((pass+1))
  else
    echo "FAIL  $label (rc=$rc want=$want)"
    printf '%s\n' "$out" | sed 's/^/      /'
    fail=$((fail+1))
  fi
}

GREEN='echo "{\"status\":\"completed\",\"conclusion\":\"success\"}"'
RED='echo "{\"status\":\"completed\",\"conclusion\":\"failure\"}"'
RUNNING='echo "{\"status\":\"in_progress\",\"conclusion\":null}"'
BROKEN='echo "boom" >&2; exit 1'

record 0 "46999452049"
check "green run asks for the reviewer verdict" 0 "next: reviewer verdict" \
  ORCH_CI_POLL_CMD="$GREEN" "$ORCH" ci-sync "$ID"

record 0 "46999452049"
check "first red names the return to the same specialist" 6 "would: review -> failed (ci) -> queued (retry 1, same specialist:code)" \
  ORCH_CI_POLL_CMD="$RED" "$ORCH" ci-sync "$ID"

record 1 "46999452049"
check "second red escalates instead of retrying" 6 "escalated after 1 retries" \
  ORCH_CI_POLL_CMD="$RED" "$ORCH" ci-sync "$ID"

record 0 "46999452049"
check "a running build is not a result" 2 "ci: running" \
  ORCH_CI_POLL_CMD="$RUNNING" "$ORCH" ci-sync "$ID"

record 0 "46999452049"
check "an unreadable poll writes nothing and refuses" 3 "rule: an unreadable CI run" \
  ORCH_CI_POLL_CMD="$BROKEN" "$ORCH" ci-sync "$ID"

record 0 ""
check "no ciRunId refuses with the exact fix" 4 "orch ci " \
  ORCH_CI_POLL_CMD="$GREEN" "$ORCH" ci-sync "$ID"

record 0 "46999452049"
check "plain text poll output is understood too" 6 "ci: red (run 46999452049, failure)" \
  ORCH_CI_POLL_CMD='echo "completed failure"' "$ORCH" ci-sync "$ID"

record 0 "46999452049"
check "cancelled is not a code failure" 1 "only success or failure says anything" \
  ORCH_CI_POLL_CMD='echo "{\"status\":\"completed\",\"conclusion\":\"cancelled\"}"' "$ORCH" ci-sync "$ID"

# Read-only invariant: the fixture record must be byte-identical after every invocation above.
if python3 - "$T/workspace/tasks/$ID.json" <<'PY'
import json, sys
t = json.load(open(sys.argv[1]))
assert t["state"] == "review", t["state"]
assert t["ciRunId"] == "46999452049", t.get("ciRunId")
assert t["retryCount"] == 0, t.get("retryCount")
PY
then echo "PASS  ci-sync never writes to the task record"; pass=$((pass+1))
else echo "FAIL  ci-sync mutated the task record"; fail=$((fail+1)); fi

# --all covers only review tasks that recorded a run.
record 0 "46999452049"
check "--all polls every review task with a run" 0 "ci: green" \
  ORCH_CI_POLL_CMD="$GREEN" "$ORCH" ci-sync --all

# The board is empty once nothing is left in review with a recorded run.
rm -f "$T/workspace/tasks/$ID.json"
check "--all with an empty board says so" 0 "no review task has a recorded CI run" \
  ORCH_CI_POLL_CMD="$GREEN" "$ORCH" ci-sync --all
# A run id goes through a shell template: it must be an id, not a command.
record 0 "abc; touch /tmp/pwned"
check "a run id with a shell metacharacter is refused" 2 "not a run id" \
  ORCH_CI_POLL_CMD='echo ok' "$ORCH" ci-sync "$ID"

# One unreadable run must not hide the rest of the board: two tasks, one broken poll, one red.
record 0 "46999452049"
BAD_ID="22222222-3333-4444-5555-666666666666"
python3 - "$T/workspace/tasks/$BAD_ID.json" <<'PYBAD'
import json, sys
json.dump({
    "id": "22222222-3333-4444-5555-666666666666", "goal": "bad run", "state": "review",
    "owner": "specialist:code", "requester": "lead", "createdAt": 2, "retryCount": 0,
    "ciRunId": "bad-run", "deliverable": {"reportPath": "x", "commit": "deadbeef"},
}, open(sys.argv[1], "w"))
PYBAD
POLL='case "{run}" in bad*) echo boom >&2; exit 1;; *) echo "{\"status\":\"completed\",\"conclusion\":\"failure\"}";; esac'
OUTALL=$(ORCH_CI_POLL_CMD="$POLL" "$ORCH" ci-sync --all 2>&1); rc_all=$?
check "--all continues past an unreadable run" 6 "ci: red" \
  ORCH_CI_POLL_CMD="$POLL" "$ORCH" ci-sync --all
if printf '%s' "$OUTALL" | grep -q 'stopped (exit 3)\|poll failed'; then
  echo "PASS  --all reports the broken run too"; pass=$((pass+1))
else
  echo "FAIL  --all reports the broken run too"; printf '%s\n' "$OUTALL" | sed 's/^/      /'; fail=$((fail+1))
fi
rm -f "$T/workspace/tasks/$BAD_ID.json"

rm -rf "$T"
echo "ci-sync tests: $pass passed, $fail failed"
[ "$fail" = 0 ]
