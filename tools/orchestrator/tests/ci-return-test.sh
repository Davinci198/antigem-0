#!/data/data/com.termux/files/usr/bin/bash
# The red-CI return loop: one write on the first red, escalation on the second, and a retry that
# cannot come back without a new commit.
set -u
SRC="$(cd "$(dirname "$0")/.." && pwd)"
T="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/orch-ci-return.$$"
rm -rf "$T"; mkdir -p "$T/repo" "$T/workspace/tasks" "$T/wt"
git init -q -b master "$T/repo"
git -C "$T/repo" config user.email test@localhost
git -C "$T/repo" config user.name test
printf 'alpha\nbeta\n' > "$T/repo/app.txt"
git -C "$T/repo" add app.txt && git -C "$T/repo" commit -qm base
BASE=$(git -C "$T/repo" rev-parse HEAD)

ID="11111111-2222-3333-4444-555555555555"
BR="try/$ID-specialist-code"
WT="$T/wt/$ID-specialist-code"
git -C "$T/repo" branch -q "$BR" master
git -C "$T/repo" worktree add -q "$WT" "$BR"

task() { # $1 state, $2 ciRunId, $3 commit
  cat > "$T/workspace/tasks/$ID.json" <<EOF
{
  "id": "$ID", "goal": "return loop test", "state": "$1", "owner": "specialist:code",
  "scopePaths": ["app.txt"], "requester": "lead", "createdAt": 1, "retryCount": $4,
  "ciRedCount": $5, "branch": "$BR", "worktree": "$WT",
  "deliverable": {"reportPath": "$T/report.md", "commit": "$3"},
  "ciRunId": "$2"
}
EOF
}

export ORCH_REPO="$T/repo" ORCH_WORKSPACE="$T/workspace" ORCH_WT_ROOT="$T/wt"
O="python3 $SRC/orch"
RED='echo "{\"status\":\"completed\",\"conclusion\":\"failure\"}"'
GREEN='echo "{\"status\":\"completed\",\"conclusion\":\"success\"}"'
pass=0; fail=0
check() { if [ "$2" = "1" ]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1"; [ -n "${3:-}" ] && printf '%s\n' "$3" | sed 's/^/      /'; fail=$((fail+1)); fi; }

# ── first red: review -> queued, evidence kept, branch kept
task review R1 "$BASE" 0 0
OUT=$(ORCH_CI_POLL_CMD="$RED" $O ci-sync "$ID" --apply 2>&1); rc=$?
check "first red exits 0" "$([ "$rc" = 0 ] && echo 1)" "$OUT"
STATE=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));print(d['state'],d['retryCount'],d['ciRedCount'],d.get('lastCiRunId'),d['branch']=='$BR')")
check "first red queues the task and keeps the evidence" "$([ "$STATE" = "queued 1 1 R1 True" ] && echo 1)" "$STATE"

# ── reuse: the retried task re-enters its own branch
OUTR=$($O claim "$ID" --reuse 2>&1); rcr=$?
check "claim --reuse re-enters the branch" "$([ "$rcr" = 0 ] && printf '%s' "$OUTR" | grep -q 'reused' && echo 1)" "$OUTR"
STATE2=$(python3 -c "import json;print(json.load(open('$T/workspace/tasks/$ID.json'))['state'])")
check "claim --reuse sets running" "$([ "$STATE2" = "running" ] && echo 1)" "$STATE2"

# ── finish without a new commit is refused
printf '# report\n\ndone\n' > "$T/report.md"
OUTF=$($O finish "$ID" --report "$T/report.md" 2>&1); rcf=$?
check "finish with no new commit exits 3" "$([ "$rcf" = 3 ] && echo 1)" "$OUTF"

# ── a real commit passes the gate
printf 'alpha\nbeta fixed\n' > "$WT/app.txt"
git -C "$WT" commit -qam fix
$O finish "$ID" --report "$T/report.md" >/dev/null 2>&1; rcf2=$?
check "finish with a new commit reaches review" "$([ "$rcf2" = 0 ] && echo 1)"

# ── second red: escalated, not queued
task review R2 "$BASE" 1 1
OUT2=$(ORCH_CI_POLL_CMD="$RED" $O ci-sync "$ID" --apply 2>&1); rc2=$?
STATE3=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));print(d['state'],d.get('reason'),d['ciRedCount'])")
check "second red escalates (exit 6)" "$([ "$rc2" = 6 ] && echo 1)" "$OUT2"
check "second red leaves failed with reason ci" "$([ "$STATE3" = "failed ci 2" ] && echo 1)" "$STATE3"

# ── green records the conclusion; a PASS without it is refused
task review R3 "$BASE" 0 0
ORCH_CI_POLL_CMD="$GREEN" $O ci-sync "$ID" --apply >/dev/null 2>&1
CONC=$(python3 -c "import json;print(json.load(open('$T/workspace/tasks/$ID.json')).get('ciConclusion'))")
check "green records ciConclusion=success" "$([ "$CONC" = "success" ] && echo 1)" "$CONC"
OUTV=$($O verdict "$ID" --verdict PASS --reason "reviewed" 2>&1); rcv=$?
check "PASS on a green run reaches merged" "$([ "$rcv" = 0 ] && echo 1)" "$OUTV"

task review R4 "$BASE" 0 0
python3 -c "import json;p='$T/workspace/tasks/$ID.json';d=json.load(open(p));d['ciConclusion']='cancelled';json.dump(d,open(p,'w'))"
OUTV2=$($O verdict "$ID" --verdict PASS --reason "x" 2>&1); rcv2=$?
check "PASS on a cancelled run is refused (exit 4)" "$([ "$rcv2" = 4 ] && echo 1)" "$OUTV2"

# ── reuse refuses a fresh task and a deleted branch
task queued R5 "$BASE" 0 0
OUTF2=$($O claim "$ID" --reuse 2>&1); rcfr=$?
check "claim --reuse on a fresh task exits 2" "$([ "$rcfr" = 2 ] && echo 1)" "$OUTF2"

git -C "$T/repo" worktree remove --force "$WT" >/dev/null 2>&1
git -C "$T/repo" branch -D "$BR" >/dev/null 2>&1
task queued R6 "$BASE" 1 1
OUTD=$($O claim "$ID" --reuse 2>&1); rcd=$?
check "claim --reuse with a deleted branch exits 2" "$([ "$rcd" = 2 ] && echo 1)" "$OUTD"

rm -rf "$T"
echo "ci-return tests: $pass passed, $fail failed"
[ "$fail" = 0 ]
