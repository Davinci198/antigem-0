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
  "deliverable": {"reportPath": "$T/report.md"},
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
BASESHA=$(python3 -c "import json;print(json.load(open('$T/workspace/tasks/$ID.json'))['ciFailure']['baseSha'])")
check "the tested commit is recorded from the worktree" "$([ "$BASESHA" = "$BASE" ] && echo 1)" "$BASESHA"

# ── reuse: the retried task re-enters its own branch
OUTR=$($O claim "$ID" --reuse 2>&1); rcr=$?
check "claim --reuse re-enters the branch" "$([ "$rcr" = 0 ] && printf '%s' "$OUTR" | grep -q 'reused' && echo 1)" "$OUTR"
check "claim --reuse prints the lane prompt, not just bookkeeping" 1 "$(printf '%s' "$OUTR" | grep -c 'TASK: return loop test')"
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
PASSSTATE=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));print(d['state'],d.get('verdict'),bool(d.get('approvedSha')))")
check "PASS records approval and leaves the task in review" "$([ "$rcv" = 0 ] && [ "$PASSSTATE" = "review PASS True" ] && echo 1)" "$OUTV $PASSSTATE"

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


# Recreate the branch the deleted-branch case removed, so the reuse cases below have one.
git -C "$T/repo" worktree add -q -b "$BR" "$WT" master 2>/dev/null || git -C "$T/repo" worktree add -q "$WT" "$BR" 2>/dev/null || true

# A hand retry is recorded as one and can reuse its branch.
task failed R7 "$BASE" 0 0
$O retry "$ID" >/dev/null 2>&1
RET=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));print(d['state'],d.get('returnedBy'),d.get('ciRedCount'))")
check "hand retry sets returnedBy=hand and clears the red cycle" "$([ "$RET" = "queued hand None" ] && echo 1)" "$RET"
OUTHR=$($O claim "$ID" --reuse 2>&1); rchr=$?
check "claim --reuse accepts a hand retry" "$([ "$rchr" = 0 ] && printf '%s' "$OUTHR" | grep -q 'manual attempt' && echo 1)" "$OUTHR"

# Uncommitted work from the previous lane blocks the reuse instead of leaking into the retry.
printf 'junk\n' > "$WT/leftover.txt"
task failed R8 "$BASE" 0 0
$O retry "$ID" >/dev/null 2>&1
OUTDirty=$($O claim "$ID" --reuse 2>&1); rcdirty=$?
check "claim --reuse stashes a dirty worktree instead of dead-ending" "$([ "$rcdirty" = 0 ] && printf '%s' "$OUTDirty" | grep -q 'stashed the previous lane' && echo 1)" "$OUTDirty"
check "the stash is named in the lane prompt" "$(printf '%s' "$OUTDirty" | grep -c "uncommitted work is in a stash")"
STASHBOARD=$(ORCH_WORKSPACE="$T/workspace" $O board --json | python3 -c "import json,sys;d=json.load(sys.stdin);print(bool([t for t in d['tasks'] if t.get('reusedStash')]))")
check "the stash is visible on the board" "$([ "$STASHBOARD" = "True" ] && echo 1)" "$STASHBOARD"
rm -f "$WT/leftover.txt"

# A new run id cannot inherit the previous green conclusion.
task review R9 "$BASE" 0 0
python3 -c "import json;p='$T/workspace/tasks/$ID.json';d=json.load(open(p));d['ciConclusion']='success';json.dump(d,open(p,'w'))"
$O ci "$ID" --run R10 >/dev/null 2>&1
OUTStale=$($O verdict "$ID" --verdict PASS --reason "x" 2>&1); rcstale=$?
check "a new run id drops the old green conclusion" "$([ "$rcstale" = 4 ] && echo 1)" "$OUTStale"

# A fan-out red goes to the lead: its branch is shared, so a per-lane retry is wrong.
cat > "$T/workspace/tasks/$ID.json" <<EOF
{"id": "$ID", "goal": "fanout red", "state": "review", "owner": "fanout", "createdAt": 1,
 "ciRunId": "R11", "retryCount": 0, "ciRedCount": 0,
 "candidates": [{"agent": "lane-a", "branch": "try/$ID-lane-a", "worktree": "$T/wt/a", "budgetMinutes": 5}]}
EOF
OUTFAN=$(ORCH_CI_POLL_CMD="$RED" $O ci-sync "$ID" --apply 2>&1); rcfan=$?
FANSTATE=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));print(d['state'],d.get('reason'))")
check "fan-out red escalates instead of queuing" "$([ "$rcfan" = 6 ] && [ "$FANSTATE" = "failed ci" ] && echo 1)" "$OUTFAN $FANSTATE"
FANEV=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));print(d.get('lastCiRunId'), bool(d.get('ciFailure')))")
check "fan-out red keeps the run and its failure evidence" "$([ "$FANEV" = "R11 True" ] && echo 1)" "$FANEV"
check "fan-out red names the exit that exists" "$(printf '%s' "$OUTFAN" | grep -c 'archive it and open a new fan-out')"


# ci --run is a review-only act; a running task must refuse (README exit 5).
task running R12 "" 0 0
OUTRUN=$($O ci "$ID" --run R12 2>&1); rcrun=$?
check "ci --run outside review exits 5" "$([ "$rcrun" = 5 ] && echo 1)" "$OUTRUN"

# Recording the same run id again keeps the conclusion it already has.
task review R13 "$BASE" 0 0
python3 -c "import json;p='$T/workspace/tasks/$ID.json';d=json.load(open(p));d['ciConclusion']='success';json.dump(d,open(p,'w'))"
$O ci "$ID" --run R13 >/dev/null 2>&1
KEPT=$(python3 -c "import json;print(json.load(open('$T/workspace/tasks/$ID.json')).get('ciConclusion'))")
check "same run id keeps its conclusion" "$([ "$KEPT" = "success" ] && echo 1)" "$KEPT"

# A red with no branch to return to escalates instead of queuing an unclaimable task.
git -C "$T/repo" worktree remove --force "$WT" >/dev/null 2>&1
git -C "$T/repo" branch -D "$BR" >/dev/null 2>&1
task review R14 "$BASE" 0 0
OUTNB=$(ORCH_CI_POLL_CMD="$RED" $O ci-sync "$ID" --apply 2>&1); rcnb=$?
NB=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));print(d['state'],d.get('reason'))")
check "red with a deleted branch escalates" "$([ "$rcnb" = 6 ] && [ "$NB" = "failed ci" ] && echo 1)" "$OUTNB $NB"

# A plain directory where the worktree should be is not a worktree.
git -C "$T/repo" worktree add -q -b "$BR" "$WT" master
mkdir -p "$T/notaworktree"
task queued R15 "$BASE" 1 0
python3 -c "import json;p='$T/workspace/tasks/$ID.json';d=json.load(open(p));d['worktree']='$T/notaworktree';json.dump(d,open(p,'w'))"
OUTNW=$($O claim "$ID" --reuse 2>&1); rcnw=$?
check "reuse refuses a directory that is not a worktree" "$([ "$rcnw" = 2 ] && printf '%s' "$OUTNW" | grep -q 'not a git worktree' && echo 1)" "$OUTNW"


# finish puts the lane's work on the branch: CI has nothing to build otherwise.
git -C "$T/repo" worktree add -q -b "$BR" "$WT" master 2>/dev/null || true
task running R16 "" 0 0
printf 'alpha\nbeta changed\n' > "$WT/app.txt"
printf '# report\n\ndone\n' > "$T/report.md"
$O finish "$ID" --report "$T/report.md" >/dev/null 2>&1; rcfc=$?
ONBRANCH=$(git -C "$T/repo" log -1 --format=%s "$BR" 2>/dev/null)
check "finish commits the lane's work on its branch" "$([ "$rcfc" = 0 ] && printf '%s' "$ONBRANCH" | grep -q "task: $ID" && echo 1)" "$ONBRANCH"

# A fan-out cannot be retried through one branch.
python3 - "$T/workspace/tasks/$ID.json" <<'PYFAN'
import json, sys
json.dump({"id": "11111111-2222-3333-4444-555555555555", "goal": "fanout", "state": "failed",
           "owner": "fanout", "createdAt": 1, "retryCount": 0,
           "candidates": [{"agent": "lane-a", "branch": "try/x-lane-a", "worktree": "/tmp/x"}]},
          open(sys.argv[1], "w"))
PYFAN
OUTFR=$($O retry "$ID" 2>&1); rcfr=$?
check "retry refuses a fan-out (exit 2)" "$([ "$rcfr" = 2 ] && printf '%s' "$OUTFR" | grep -q 'fanout/harvest' && echo 1)" "$OUTFR"


# A green recorded for one commit must not merge a branch that moved afterwards.
git -C "$T/repo" worktree add -q -b "$BR" "$WT" master 2>/dev/null || true
task review R17 "$BASE" 0 0
ORCH_CI_POLL_CMD="$GREEN" $O ci-sync "$ID" --apply >/dev/null 2>&1
printf 'moved\n' >> "$WT/app.txt" && git -C "$WT" commit -qam move
OUTMOVED=$($O verdict "$ID" --verdict PASS --reason "x" 2>&1); rcmoved=$?
check "PASS refuses a branch that moved after the green run" "$([ "$rcmoved" = 4 ] && printf '%s' "$OUTMOVED" | grep -q 'green run was for' && echo 1)" "$OUTMOVED"

# Without a poller, the lead records the conclusion by hand and the commit is pinned.
task review R18 "$BASE" 0 0
ORCH_CI_POLL_CMD='exit 3' $O ci "$ID" --run R18 --conclusion success >/dev/null 2>&1
BYLEAD=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));print(d.get('ciConclusion'),d.get('ciConclusionBy'),bool(d.get('ciGreenSha')))")
check "ci --run --conclusion success records a pinned green" "$([ "$BYLEAD" = "success lead True" ] && echo 1)" "$BYLEAD"
OUTLEAD=$($O verdict "$ID" --verdict PASS --reason "watched the build" 2>&1); rclead=$?
check "PASS accepts the lead-recorded green" "$([ "$rclead" = 0 ] && echo 1)" "$OUTLEAD"

# A hand retry clears the old red evidence with the old cycle.
task failed R19 "$BASE" 0 0
python3 -c "import json;p='$T/workspace/tasks/$ID.json';d=json.load(open(p));d['ciFailure']={'baseTree':'x'};json.dump(d,open(p,'w'))"
$O retry "$ID" >/dev/null 2>&1
CLEARED=$(python3 -c "import json;print(json.load(open('$T/workspace/tasks/$ID.json')).get('ciFailure'))")
check "hand retry drops the old ciFailure" "$([ "$CLEARED" = "None" ] && echo 1)" "$CLEARED"

# The no-new-work refusal names the tree, not just "no diff".
task running R20 "" 0 0
git -C "$WT" add -A >/dev/null 2>&1
NOWTREE=$(git -C "$WT" write-tree)
python3 -c "import json,sys;p='$T/workspace/tasks/$ID.json';d=json.load(open(p));d['ciFailure']={'baseTree':'$NOWTREE'};json.dump(d,open(p,'w'))"
printf '# report\n\nx\n' > "$T/report.md"
OUTTREE=$($O finish "$ID" --report "$T/report.md" 2>&1); rctree=$?
check "the no-new-work refusal is the tree gate" "$([ "$rctree" = 3 ] && printf '%s' "$OUTTREE" | grep -q 'the tree is the one that went red' && echo 1)" "$OUTTREE"


# ── merge: the only command that touches master ─────────────────────────────────────────────────
git -C "$T/repo" checkout -q master 2>/dev/null || true
MID="12121212-3434-5656-7878-909090909090"
MBR="try/$MID-specialist-code"
git -C "$T/repo" worktree add -q -b "$MBR" "$T/wt/$MID" master
printf 'merged work\n' > "$T/wt/$MID/m.txt"
git -C "$T/wt/$MID" add m.txt && git -C "$T/wt/$MID" commit -qm "work"
MTIP=$(git -C "$T/repo" rev-parse "$MBR")
cat > "$T/workspace/tasks/$MID.json" <<EOF
{"id": "$MID", "goal": "merge test", "state": "review", "owner": "specialist:code",
 "scopePaths": ["m.txt"], "requester": "lead", "createdAt": 5, "retryCount": 0,
 "branch": "$MBR", "worktree": "$T/wt/$MID", "verdict": "PASS", "reason": "ok",
 "approvedSha": "$MTIP", "ciConclusion": "success", "ciGreenSha": "$MTIP", "ciConclusionBy": "lead"}
EOF
MASTER_BEFORE=$(git -C "$T/repo" rev-parse master)
$O merge "$MID" --check >/dev/null 2>&1
check "merge --check changes nothing" "$([ "$(git -C "$T/repo" rev-parse master)" = "$MASTER_BEFORE" ] && echo 1)"
$O merge "$MID" --no-push >/dev/null 2>&1; rcm=$?
MSTATE=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$MID.json'));print(d['state'], d.get('mergeCommit')=='$MTIP')")
check "merge fast-forwards master and records merged" "$([ "$rcm" = 0 ] && [ "$MSTATE" = "merged True" ] && [ "$(git -C "$T/repo" rev-parse master)" = "$MTIP" ] && echo 1)" "$MSTATE"

# not a fast-forward: master moved past the branch
MID2="13131313-3535-5757-7979-919191919191"
MBR2="try/$MID2-specialist-code"
git -C "$T/repo" worktree add -q -b "$MBR2" "$T/wt/$MID2" master
printf 'x\n' > "$T/wt/$MID2/x.txt" && git -C "$T/wt/$MID2" add x.txt && git -C "$T/wt/$MID2" commit -qm x
TIP2=$(git -C "$T/repo" rev-parse "$MBR2")
printf 'master moved\n' > "$T/repo/mm.txt" && git -C "$T/repo" add mm.txt && git -C "$T/repo" commit -qm "master moved"
cat > "$T/workspace/tasks/$MID2.json" <<EOF
{"id": "$MID2", "state": "review", "goal": "ff test", "owner": "specialist:code", "createdAt": 6,
 "branch": "$MBR2", "worktree": "$T/wt/$MID2", "verdict": "PASS", "approvedSha": "$TIP2",
 "ciConclusion": "success", "ciGreenSha": "$TIP2", "ciConclusionBy": "lead", "scopePaths": ["x.txt"], "requester": "lead"}
EOF
OUTFF=$($O merge "$MID2" --no-push 2>&1); rcff=$?
check "a non-fast-forward merge is refused (exit 2)" "$([ "$rcff" = 2 ] && echo 1)" "$OUTFF"

# stale green: approval is pinned to a different commit
MID3="14141414-3636-5858-7a7a-929292929292"
MBR3="try/$MID3-specialist-code"
git -C "$T/repo" worktree add -q -b "$MBR3" "$T/wt/$MID3" master
printf 'y\n' > "$T/wt/$MID3/y.txt" && git -C "$T/wt/$MID3" add y.txt && git -C "$T/wt/$MID3" commit -qm y
TIP3=$(git -C "$T/repo" rev-parse "$MBR3")
cat > "$T/workspace/tasks/$MID3.json" <<EOF
{"id": "$MID3", "state": "review", "goal": "stale test", "owner": "specialist:code", "createdAt": 7,
 "branch": "$MBR3", "worktree": "$T/wt/$MID3", "verdict": "PASS", "approvedSha": "$TIP3",
 "ciConclusion": "success", "ciGreenSha": "$(git -C "$T/repo" rev-parse master)", "ciConclusionBy": "lead", "scopePaths": ["y.txt"], "requester": "lead"}
EOF
OUTSTALE=$($O merge "$MID3" --check 2>&1); rcstale2=$?
check "merge refuses a green run older than the tip (exit 4)" "$([ "$rcstale2" = 4 ] && printf '%s' "$OUTSTALE" | grep -q 'green run was for' && echo 1)" "$OUTSTALE"

# the checkout must be on master
python3 -c "import json;p='$T/workspace/tasks/$MID3.json';d=json.load(open(p));d['ciGreenSha']='$TIP3';json.dump(d,open(p,'w'))"
git -C "$T/repo" checkout -q -b side
OUTSIDE=$($O merge "$MID3" --check 2>&1); rcside=$?
git -C "$T/repo" checkout -q master
check "merge refuses when HEAD is not master (exit 2)" "$([ "$rcside" = 2 ] && printf '%s' "$OUTSIDE" | grep -q 'not master' && echo 1)" "$OUTSIDE"


# The provider's head sha is evidence: a green run that built another commit cannot approve this tip.
git -C "$T/repo" checkout -q master 2>/dev/null || true
RID="15151515-3737-5959-7b7b-939393939393"
RBR="try/$RID-specialist-code"
git -C "$T/repo" worktree add -q -b "$RBR" "$T/wt/$RID" master
printf 'sha evidence\n' > "$T/wt/$RID/s.txt"
git -C "$T/wt/$RID" add s.txt && git -C "$T/wt/$RID" commit -qm "sha evidence"
cat > "$T/workspace/tasks/$RID.json" <<EOF
{"id": "$RID", "state": "review", "goal": "run sha test", "owner": "specialist:code", "createdAt": 8,
 "branch": "$RBR", "worktree": "$T/wt/$RID", "ciRunId": "R30", "scopePaths": ["s.txt"], "requester": "lead"}
EOF
OTHER='echo "{\"status\":\"completed\",\"conclusion\":\"success\",\"headSha\":\"1111111111111111111111111111111111111111\"}"'
ORCH_CI_POLL_CMD="$OTHER" $O ci-sync "$RID" --apply >/dev/null 2>&1
OUTSHA=$($O verdict "$RID" --verdict PASS --reason "x" 2>&1); rcsha=$?
check "a green run for another commit cannot approve this tip" "$([ "$rcsha" = 4 ] && printf '%s' "$OUTSHA" | grep -q 'the green run built' && echo 1)" "$OUTSHA"


# Approval is pinned: a commit after PASS cannot be merged on the old approval.
AID="16161616-3838-5a5a-7c7c-949494949494"
ABR="try/$AID-specialist-code"
git -C "$T/repo" worktree add -q -b "$ABR" "$T/wt/$AID" master
printf 'a\n' > "$T/wt/$AID/a.txt" && git -C "$T/wt/$AID" add a.txt && git -C "$T/wt/$AID" commit -qm a
ATIP=$(git -C "$T/repo" rev-parse "$ABR")
cat > "$T/workspace/tasks/$AID.json" <<EOF
{"id": "$AID", "state": "review", "goal": "approval pin", "owner": "specialist:code", "createdAt": 9,
 "branch": "$ABR", "worktree": "$T/wt/$AID", "verdict": "PASS", "approvedSha": "$ATIP",
 "ciConclusion": "success", "ciGreenSha": "$ATIP", "ciConclusionBy": "lead",
 "scopePaths": ["a.txt"], "requester": "lead"}
EOF
printf 'b\n' > "$T/wt/$AID/a.txt" && git -C "$T/wt/$AID" commit -qam b
OUTAP=$($O merge "$AID" --no-push 2>&1); rcap=$?
check "merge refuses a tip the reviewer never approved" "$([ "$rcap" = 4 ] && printf '%s' "$OUTAP" | grep -q 'reviewer approved' && echo 1)" "$OUTAP"

# A green recorded after approval must not move the pin.
PID="17171717-3939-5b5b-7d7d-959595959595"
PBR="try/$PID-specialist-code"
git -C "$T/repo" worktree add -q -b "$PBR" "$T/wt/$PID" master
printf 'p\n' > "$T/wt/$PID/p.txt" && git -C "$T/wt/$PID" add p.txt && git -C "$T/wt/$PID" commit -qm p
PTIP=$(git -C "$T/repo" rev-parse "$PBR")
cat > "$T/workspace/tasks/$PID.json" <<EOF
{"id": "$PID", "state": "review", "goal": "pin freeze", "owner": "specialist:code", "createdAt": 10,
 "branch": "$PBR", "worktree": "$T/wt/$PID", "verdict": "PASS", "approvedSha": "$PTIP",
 "ciRunId": "R40", "ciConclusion": "success", "ciGreenSha": "$PTIP",
 "scopePaths": ["p.txt"], "requester": "lead"}
EOF
OUTFR2=$(ORCH_CI_POLL_CMD="$GREEN" $O ci-sync "$PID" --apply 2>&1); rcfr2=$?
KEPT2=$(python3 -c "import json;print(json.load(open('$T/workspace/tasks/$PID.json')).get('ciGreenSha'))")
check "a green after approval does not re-pin the commit" "$([ "$rcfr2" = 0 ] && [ "$KEPT2" = "$PTIP" ] && printf '%s' "$OUTFR2" | grep -q 'does not re-pin' && echo 1)" "$OUTFR2"


# autoMerge: the flag is recorded, and the runner merges a PASS+green task without a human.
AID="18181818-4a4a-6c6c-8e8e-969696969696"
ABR="try/$AID-specialist-code"
git -C "$T/repo" checkout -q master 2>/dev/null || true
git -C "$T/repo" worktree add -q -b "$ABR" "$T/wt/$AID" master
printf 'auto\n' > "$T/wt/$AID/auto.txt" && git -C "$T/wt/$AID" add auto.txt && git -C "$T/wt/$AID" commit -qm auto
ATIP=$(git -C "$T/repo" rev-parse "$ABR")
S="$T/runner"; mkdir -p "$S/orch/workspace/tasks"; cp "$SRC/orch" "$S/orch/orch"
cat > "$S/orch/workspace/tasks/$AID.json" <<EOF
{"id": "$AID", "goal": "auto merge", "state": "review", "owner": "specialist:code", "createdAt": 11,
 "branch": "$ABR", "worktree": "$T/wt/$AID", "verdict": "PASS", "approvedSha": "$ATIP",
 "ciConclusion": "success", "ciConclusionBy": "lead", "ciGreenSha": "$ATIP", "autoMerge": true,
 "scopePaths": ["auto.txt"], "requester": "lead", "retryCount": 0}
EOF
OUTAUTO=$(ORCH="$S/orch/orch" ORCH_WORKSPACE="$S/orch/workspace" ORCH_REPO="$T/repo" \
  ORCH_WT_ROOT="$T/wt" ORCH_NO_PUSH=1 ORCH_LANE_CMD=true ORCH_MAX_TASKS=1 \
  python3 "$SRC/orch-runner" 2>&1); rcauto=$?
ASTATE=$(python3 -c "import json;print(json.load(open('$S/orch/workspace/tasks/$AID.json'))['state'])" 2>/dev/null)
check "the runner merges an autoMerge task after PASS and green" "$([ "$ASTATE" = "merged" ] && [ "$(git -C "$T/repo" rev-parse master)" = "$ATIP" ] && echo 1)" "$ASTATE master=$(git -C "$T/repo" rev-parse master)"
check "the runner logs the merge" "$(printf '%s' "$OUTAUTO" | grep -c 'autoMerge')"

# The flag is off unless asked for.
NID="19191919-4b4b-6d6d-8f8f-979797979797"
ORCH_WORKSPACE="$T/workspace" python3 "$SRC/orch" new --goal flag --owner lead --scope a/b \
  --budget 1 --model beam >/dev/null 2>&1
FLAG=$(python3 -c "import json,glob,os;p=max(glob.glob('$T/workspace/tasks/[0-9a-f]*.json'),key=os.path.getmtime);print(json.load(open(p)).get('autoMerge'))")
check "autoMerge defaults to false" "$([ "$FLAG" = "False" ] && echo 1)" "$FLAG"
ORCH_WORKSPACE="$T/workspace" python3 "$SRC/orch" new --goal flag2 --owner lead --scope c/d \
  --budget 1 --model beam --auto-merge >/dev/null 2>&1
FLAG2=$(python3 -c "import json,glob,os;p=max(glob.glob('$T/workspace/tasks/[0-9a-f]*.json'),key=os.path.getmtime);print(json.load(open(p)).get('autoMerge'))")
check "--auto-merge records the permission" "$([ "$FLAG2" = "True" ] && echo 1)" "$FLAG2"

rm -rf "$T"
echo "ci-return tests: $pass passed, $fail failed"
[ "$fail" = 0 ]
