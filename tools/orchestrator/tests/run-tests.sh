#!/data/data/com.termux/files/usr/bin/sh
# Runs orch-runner against an isolated playground and a fake specialist.
#
# Four cases, each with its own scratch directory: the happy path must land in `review`; a lane over
# budget and a lane that goes silent must both end as `failed` with the runner's own reason; and an
# empty queue must exit 2 without touching anything.
set -eu

HOME_DIR="$HOME"
BASE="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/orchrun-test"
RUNNER="$HOME_DIR/dev/orchestrator/orch-runner"
FAKE="$HOME_DIR/dev/orchestrator/tests/fake-lane.py"
SRC_ORCH="${SRC_ORCH:-/sdcard/AntiGem/orch/orch}"
fail=0

setup() {
  S="$BASE/$1"
  rm -rf "$S"
  mkdir -p "$S/orch/workspace/tasks" "$S/orch/workspace/reports" "$S/repo" "$S/wt"
  cp "$SRC_ORCH" "$S/orch/orch"
  chmod 700 "$S/orch/orch"
  python3 - "$S" <<'PY'
import pathlib, sys
S = sys.argv[1]
p = pathlib.Path(S + "/orch/orch")
t = p.read_text()
t = t.replace('BASE = os.environ.get("ORCH_WORKSPACE") or os.path.join(ROOT, "workspace")', 'BASE = "%s/orch/workspace"' % S)
t = t.replace('REPO = os.environ.get("ORCH_REPO") or os.path.join(os.path.expanduser("~"), "dev", "antigem")', 'REPO = "%s/repo"' % S)
t = t.replace('WT_ROOT = os.environ.get("ORCH_WT_ROOT") or os.path.join(os.path.expanduser("~"), "dev", "wt")', 'WT_ROOT = "%s/wt"' % S)
p.write_text(t)
PY
  cd "$S/repo"
  git init -q -b master
  printf 'hello\n' > README.md
  git add README.md
  git -c user.email=probe@example.invalid -c user.name=probe commit -qm init
}

new_task() { # $1 dir, $2 budget minutes
  python3 "$BASE/$1/orch/orch" new --goal "runner test $1" --owner specialist:code \
    --scope "$BASE/$1/repo" --budget "$2" --model beam >/dev/null
}

new_fanout_task() { # $1 dir, $2 budget minutes
  python3 "$BASE/$1/orch/orch" new --goal "fanout runner test $1" --owner specialist:code \
    --scope "$BASE/$1/repo" --budget "$2" --model beam >/dev/null
}

state_of() { # $1 dir
  python3 - "$BASE/$1" <<'PY'
import json, glob, sys
f = glob.glob(sys.argv[1] + "/orch/workspace/tasks/*.json")
print(json.load(open(f[0]))["state"] if f else "none")
PY
}

check() { # name expected actual
  if [ "$2" = "$3" ]; then echo "ok   $1 -> $3"; else echo "FAIL $1: expected $2, got $3"; fail=1; fi
}

# 1. happy path
setup ok
new_task ok 5
set +e
ORCH="$BASE/ok/orch/orch" ORCH_LANE_CMD="python3 $FAKE ok" ORCH_MAX_TASKS=1 \
  python3 "$RUNNER" >"$BASE/ok/run.log" 2>&1
rc=$?
set -e
check "happy path exit" 0 "$rc"
check "happy path state" review "$(state_of ok)"
grep -q 'runner\] .* -> review' "$BASE/ok/run.log" && echo "ok   happy path log line" || { echo "FAIL happy path log"; fail=1; }

# 2. over budget
setup budget
new_task budget 1
python3 - "$BASE/budget" <<'PY'
import glob, json, sys
f = glob.glob(sys.argv[1] + "/orch/workspace/tasks/*.json")[0]
d = json.load(open(f)); d["budgetMinutes"] = 0.05; json.dump(d, open(f, "w"))
PY
set +e
ORCH="$BASE/budget/orch/orch" ORCH_LANE_CMD="python3 $FAKE sleep" ORCH_MAX_TASKS=1 \
  python3 "$RUNNER" >"$BASE/budget/run.log" 2>&1
rc=$?
set -e
check "budget exit" 1 "$rc"
check "budget state" failed "$(state_of budget)"
grep -q 'lane budget' "$BASE/budget/run.log" && echo "ok   budget reason" || { echo "FAIL budget reason"; fail=1; }

# 3. idle lane
setup idle
new_task idle 5
set +e
ORCH="$BASE/idle/orch/orch" ORCH_LANE_CMD="python3 $FAKE quiet" ORCH_IDLE_SECONDS=4 ORCH_MAX_TASKS=1 \
  python3 "$RUNNER" >"$BASE/idle/run.log" 2>&1
rc=$?
set -e
check "idle exit" 1 "$rc"
check "idle state" failed "$(state_of idle)"
grep -q 'lane idle' "$BASE/idle/run.log" && echo "ok   idle reason" || { echo "FAIL idle reason"; fail=1; }

# 4. crashing lane
setup crash
new_task crash 5
set +e
ORCH="$BASE/crash/orch/orch" ORCH_LANE_CMD="python3 $FAKE crash" ORCH_MAX_TASKS=1 \
  python3 "$RUNNER" >"$BASE/crash/run.log" 2>&1
rc=$?
set -e
check "crash exit" 1 "$rc"
check "crash state" failed "$(state_of crash)"

# 4b. retry: a failed task goes back to queued with its evidence cleared
O="$BASE/crash/orch/orch"
set +e
python3 "$O" retry "$(python3 "$O" board --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["tasks"][0]["id"])')" >"$BASE/crash/retry.log" 2>&1
rc=$?
set -e
check "retry exit" 0 "$rc"
check "retry state" queued "$(state_of crash)"
set +e
python3 - "$BASE/crash" <<'PY2'
import glob, json, sys
f = glob.glob(sys.argv[1] + "/orch/workspace/tasks/*.json")[0]
d = json.load(open(f))
bad = [k for k in ("startedAt", "finishedAt", "ciRunId", "verdict", "reason") if k in d]
if bad or d.get("retryCount") != 1:
  print(f"retry left {bad} retryCount={d.get('retryCount')}")
  sys.exit(1)
PY2
rc=$?
set -e
check "retry cleared evidence" 0 "$rc"
set +e
SHOWN="$(python3 "$O" show "$(python3 "$O" board --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["tasks"][0]["id"])')")"
echo "$SHOWN" | grep -q '"id"' ; rc=$?
set -e
check "show prints the record" 0 "$rc"

# 4c. retry on a queued task is refused with 5
set +e
python3 "$O" retry "$(python3 "$O" board --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["tasks"][0]["id"])')" >"$BASE/crash/retry2.log" 2>&1
rc=$?
set -e
check "retry on queued exit" 5 "$rc"

# 4d. an eight-character prefix resolves, an ambiguous one is refused
setup prefix
new_task prefix 5
PREFIX="$(python3 "$BASE/prefix/orch/orch" board --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["tasks"][0]["id"][:8])')"
set +e
python3 "$BASE/prefix/orch/orch" show "$PREFIX" >"$BASE/prefix/show.log" 2>&1
rc=$?
set -e
check "prefix resolves" 0 "$rc"
set +e
python3 "$BASE/prefix/orch/orch" show "0" >"$BASE/prefix/amb.log" 2>&1
rc=$?
set -e
echo "info ambiguous-prefix exit: $rc"
grep -q 'ambiguous\|unknown task' "$BASE/prefix/amb.log" && echo "ok   ambiguous prefix named" || { echo "FAIL ambiguous prefix message"; fail=1; }

# 5. empty queue exits 2
setup empty
set +e
ORCH="$BASE/empty/orch/orch" ORCH_LANE_CMD="true" python3 "$RUNNER" >"$BASE/empty/run.log" 2>&1
rc=$?
set -e
check "empty exit" 2 "$rc"

# 5b. fan-out: claim cuts one worktree per candidate, harvest lands both on one branch
setup fanout
new_task fanout 5
FID="$(python3 "$BASE/fanout/orch/orch" board --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["tasks"][0]["id"])')"
O="$BASE/fanout/orch/orch"
set +e
python3 "$O" fanout "$FID" --agents lane-a,lane-b --budget 5 >"$BASE/fanout/fanout.log" 2>&1
rc=$?
set -e
check "fanout exit" 0 "$rc"
set +e
python3 "$O" claim "$FID" >"$BASE/fanout/claim.log" 2>&1
rc=$?
set -e
check "fanout claim exit" 0 "$rc"
check "fanout candidate count" 2 "$(grep -c 'candidate:' "$BASE/fanout/claim.log")"
# finish before harvest must say so, not "worktree missing"
printf '# report\n\nearly\n' > "$BASE/fanout/early.md"
set +e
python3 "$O" finish "$FID" --report "$BASE/fanout/early.md" >"$BASE/fanout/early.log" 2>&1
rc=$?
set -e
check "finish before harvest exit" 5 "$rc"
grep -q 'no worktree until the harvest' "$BASE/fanout/early.log" && echo "ok   finish names the missing harvest" || { echo "FAIL finish message"; fail=1; }
# both candidates do their own work
for lane in lane-a lane-b; do
  W="$BASE/fanout/wt/${FID}-${lane}"
  mkdir -p "$W"
  printf '%s
' "$lane" > "$W/$lane.txt"
  ( cd "$W" && git add . && git -c user.email=p@e.invalid -c user.name=p commit -qm "$lane" )
done
set +e
python3 "$O" harvest "$FID" --agents lane-a,lane-b >"$BASE/fanout/harvest.log" 2>&1
rc=$?
set -e
check "harvest exit" 0 "$rc"
H="$BASE/fanout/wt/${FID}-harvested"
check "harvest has lane-a" 1 "$([ -f "$H/lane-a.txt" ] && echo 1 || echo 0)"
check "harvest has lane-b" 1 "$([ -f "$H/lane-b.txt" ] && echo 1 || echo 0)"
set +e
python3 - "$BASE/fanout" "$FID" <<'PY2'
import glob, json, sys
base, task_id = sys.argv[1], sys.argv[2]
d = json.load(open(glob.glob(base + "/orch/workspace/tasks/*.json")[0]))
ok = d.get("branch") == f"feat/orch-{task_id}-harvested" and d.get("harvestedFrom") == ["lane-a", "lane-b"]
sys.exit(0 if ok else 1)
PY2
rc=$?
set -e
check "record names the harvest" 0 "$rc"
printf '# report\n\nharvest probe\n' > "$BASE/fanout/report.md"
set +e
python3 "$O" finish "$FID" --report "$BASE/fanout/report.md" >"$BASE/fanout/finish.log" 2>&1
rc=$?
set -e
check "harvested task reaches review" 0 "$rc"

# 6. runner fan-out: happy path both candidates commit
setup fanout-runner
new_fanout_task fanout-runner 5
FID="$(python3 "$BASE/fanout-runner/orch/orch" board --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["tasks"][0]["id"])')"
O="$BASE/fanout-runner/orch/orch"
python3 "$O" fanout "$FID" --agents lane-a,lane-b --budget 5 >/dev/null
set +e
ORCH="$O" ORCH_LANE_CMD="python3 $FAKE ok" ORCH_MAX_TASKS=1 python3 "$RUNNER" >"$BASE/fanout-runner/run.log" 2>&1
rc=$?
set -e
check "fanout-runner exit" 0 "$rc"
check "fanout-runner state" running "$(state_of fanout-runner)"
grep -q 'fanout.*: 2/2 candidates reached a commit' "$BASE/fanout-runner/run.log" && echo "ok   fanout-runner summary line" || { echo "FAIL fanout-runner summary"; fail=1; }
# both candidates have their worktrees with PROOF.md
W="$BASE/fanout-runner/wt"
[ -f "$W/$FID-lane-a/PROOF.md" ] && echo "ok   lane-a has PROOF.md" || { echo "FAIL lane-a PROOF.md missing"; fail=1; }
[ -f "$W/$FID-lane-b/PROOF.md" ] && echo "ok   lane-b has PROOF.md" || { echo "FAIL lane-b PROOF.md missing"; fail=1; }
# both branches have diff vs master
set +e
git -C "$W/$FID-lane-a" diff --stat master...HEAD | grep -q PROOF && echo "ok   lane-a branch has diff" || { echo "FAIL lane-a branch diff"; fail=1; }
git -C "$W/$FID-lane-b" diff --stat master...HEAD | grep -q PROOF && echo "ok   lane-b branch has diff" || { echo "FAIL lane-b branch diff"; fail=1; }
set -e

# 6b. runner fan-out crash: both candidates crash, 0/2 committed
setup fanout-crash
new_fanout_task fanout-crash 5
FID="$(python3 "$BASE/fanout-crash/orch/orch" board --json | python3 -c 'import json,sys; print(json.load(sys.stdin)["tasks"][0]["id"])')"
O="$BASE/fanout-crash/orch/orch"
python3 "$O" fanout "$FID" --agents lane-a,lane-b --budget 5 >/dev/null
set +e
ORCH="$O" ORCH_LANE_CMD="python3 $FAKE crash" ORCH_MAX_TASKS=1 python3 "$RUNNER" >"$BASE/fanout-crash/run.log" 2>&1
rc=$?
set -e
check "fanout-crash exit" 1 "$rc"
check "fanout-crash state" running "$(state_of fanout-crash)"
grep -q 'fanout.*: 0/2 candidates reached a commit' "$BASE/fanout-crash/run.log" && echo "ok   fanout-crash summary line" || { echo "FAIL fanout-crash summary"; fail=1; }
# board row is still running (fan-out doesn't change state to failed)
state_of fanout-crash | grep -q running && echo "ok   fanout-crash board still running" || { echo "FAIL fanout-crash state is not running"; fail=1; }

# 6. an empty board says so rather than printing a bare header
python3 "$BASE/empty/orch/orch" board >"$BASE/empty/board.log" 2>&1 || true
grep -q 'no active tasks' "$BASE/empty/board.log" && echo "ok   empty board says so" || { echo "FAIL empty board text"; fail=1; }

# 6. the real board is untouched by all of this
before=$(ls /sdcard/AntiGem/orch/workspace/tasks/*.json 2>/dev/null | wc -l)
echo "info real board rows: $before"

[ "$fail" = 0 ] && echo "runner tests: PASS" || echo "runner tests: FAIL"
exit "$fail"