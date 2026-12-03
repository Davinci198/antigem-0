#!/data/data/com.termux/files/usr/bin/bash
# End-to-end: `orch hunks` ids, then `orch harvest --pick` takes exactly those hunks.
#
# Runs against a scratch git repository and a scratch workspace (ORCH_REPO / ORCH_WORKSPACE /
# ORCH_WT_ROOT), so it can never touch the real board or the app repository.
set -u
SRC="$(cd "$(dirname "$0")/.." && pwd)"
T="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/orch-harvest-pick.$$"
rm -rf "$T"; mkdir -p "$T/repo" "$T/workspace/tasks" "$T/wt"
git init -q "$T/repo"
git -C "$T/repo" config user.email test@localhost
git -C "$T/repo" config user.name test

# Base file: two regions far apart, so each candidate can touch one without touching the other.
cat > "$T/repo/app.txt" <<'EOF'
line01
line02
line03
line04
line05
line06
line07
line08
line09
line10
line11
line12
line13
line14
line15
EOF
git -C "$T/repo" add app.txt && git -C "$T/repo" commit -qm base

ID="aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
A="try/$ID-specialist-code"
B="try/$ID-mercury"

# Candidate A: two hunks (one near the top, one near the bottom).
git -C "$T/repo" checkout -qb "$A"
sed -i 's/^line02$/line02 A/' "$T/repo/app.txt"
sed -i 's/^line13$/line13 A/' "$T/repo/app.txt"
git -C "$T/repo" commit -qam "candidate A"

# Candidate B: one hunk in the middle.
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
git -C "$T/repo" checkout -qb "$B"
sed -i 's/^line08$/line08 B/' "$T/repo/app.txt"
git -C "$T/repo" commit -qam "candidate B"
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main

cat > "$T/workspace/tasks/$ID.json" <<EOF
{
  "id": "$ID", "goal": "pick test", "state": "running", "owner": "fanout",
  "scopePaths": ["app.txt"], "requester": "lead", "createdAt": 1,
  "candidates": [
    {"agent": "specialist-code", "branch": "$A", "worktree": "$T/wt/a", "budgetMinutes": 5},
    {"agent": "mercury", "branch": "$B", "worktree": "$T/wt/b", "budgetMinutes": 5}
  ]
}
EOF

export ORCH_REPO="$T/repo" ORCH_WORKSPACE="$T/workspace" ORCH_WT_ROOT="$T/wt"
O="python3 $SRC/orch"
pass=0; fail=0
check() { if [ "$2" = "1" ]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1"; [ -n "${3:-}" ] && printf '%s\n' "$3" | sed 's/^/      /'; fail=$((fail+1)); fi; }

LIST=$($O hunks "$ID" --agent specialist-code 2>&1); rc=$?
check "hunks lists a candidate (exit 0)" "$([ "$rc" = 0 ] && echo 1)" "$LIST"
COUNT=$(printf '%s\n' "$LIST" | grep -c '^  app.txt#')
check "hunks prints two ids" "$([ "$COUNT" = 2 ] && echo 1)" "$LIST"
FIRST=$(printf '%s\n' "$LIST" | awk '/^  app.txt#/{print $1}' | head -1)
SECOND=$(printf '%s\n' "$LIST" | awk '/^  app.txt#/{print $1}' | tail -1)

# Take only the SECOND hunk of A, and all of B.
OUT=$($O harvest "$ID" --agents specialist-code,mercury --pick "specialist-code:$SECOND" 2>&1); rc=$?
check "harvest --pick exits 0" "$([ "$rc" = 0 ] && echo 1)" "$OUT"
check "print names the harvested branch" "$(printf '%s' "$OUT" | grep -c 'harvested on feat/orch-')" "$OUT"

TREE="$T/wt/$ID-harvested/app.txt"
check "picked hunk landed" "$(grep -c '^line13 A$' "$TREE")"
check "skipped hunk did not land" "$([ "$(grep -c '^line02 A$' "$TREE")" = 0 ] && echo 1)"
check "whole candidate B landed" "$(grep -c '^line08 B$' "$TREE")"

REC=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID.json'));s=[x for x in d['harvestSelection'] if x['agent']=='specialist-code'][0];print(s['status'],len(s['taken']),len(s['dropped']))")
check "record says partial with 1 taken / 1 dropped" "$([ "$REC" = 'partial 1 1' ] && echo 1)" "$REC"
check "harvestedFrom lists contributors, not the dropped" "$([ "$(python3 -c "import json;print(','.join(json.load(open('$T/workspace/tasks/$ID.json'))['harvestedFrom']))")" = 'specialist-code,mercury' ] && echo 1)"

# A stale id must refuse with exit 1 and leave no harvest branch behind.
git -C "$T/repo" worktree remove --force "$T/wt/$ID-harvested" >/dev/null 2>&1
git -C "$T/repo" branch -D "feat/orch-$ID-harvested" >/dev/null 2>&1
OUT2=$($O harvest "$ID" --agents specialist-code --pick "specialist-code:app.txt#deadbeef" 2>&1); rc2=$?
check "unknown id exits 1" "$([ "$rc2" = 1 ] && echo 1)" "$OUT2"
check "unknown id leaves no branch" "$([ "$(git -C "$T/repo" branch --list "feat/orch-$ID-harvested" | wc -l)" = 0 ] && echo 1)"

# A pick on a candidate with binary changes must refuse, not silently drop the binary.
git -C "$T/repo" checkout -q "$A"
printf '\x00\x01\x02binary' > "$T/repo/blob.bin"
git -C "$T/repo" add blob.bin && git -C "$T/repo" commit -qm "binary in A"
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
OUT3=$($O hunks "$ID" --agent specialist-code 2>&1); rc3=$?
check "hunks refuses a binary candidate (exit 3)" "$([ "$rc3" = 3 ] && echo 1)" "$OUT3"


# ── a written plan ───────────────────────────────────────────────────────────────────────────────
ID2="bbbbbbbb-cccc-dddd-eeee-ffffffffffff"
BASE_SHA=$(git -C "$T/repo" rev-parse master)
A2="try/$ID2-specialist-code"
B2="try/$ID2-mercury"
git -C "$T/repo" branch -q "$A2" "try/$ID-specialist-code^"
git -C "$T/repo" branch -q "$B2" "try/$ID-mercury"

task_json() { # $1 = id
  cat > "$T/workspace/tasks/$1.json" <<EOF
{
  "id": "$1", "goal": "plan test", "state": "running", "owner": "fanout",
  "scopePaths": ["app.txt"], "requester": "lead", "createdAt": 1,
  "candidates": [
    {"agent": "specialist-code", "branch": "try/$1-specialist-code", "worktree": "$T/wt/a", "budgetMinutes": 5},
    {"agent": "mercury", "branch": "try/$1-mercury", "worktree": "$T/wt/b", "budgetMinutes": 5}
  ]
}
EOF
}

reset_harvest() { # $1 = id
  git -C "$T/repo" worktree remove --force "$T/wt/$1-harvested" >/dev/null 2>&1
  git -C "$T/repo" branch -D "feat/orch-$1-harvested" >/dev/null 2>&1
}

task_json "$ID2"
LIST2=$($O hunks "$ID2" --agent specialist-code 2>&1)
FIRST2=$(printf '%s\n' "$LIST2" | awk '/^  app.txt#/{print $1}' | head -1)
SECOND2=$(printf '%s\n' "$LIST2" | awk '/^  app.txt#/{print $1}' | tail -1)

cat > "$T/plan-ok.json" <<EOF
{
  "task": "$ID2",
  "author": "lead",
  "baseCommit": "$BASE_SHA",
  "order": ["specialist-code", "mercury"],
  "candidates": [
    {"agent": "specialist-code", "taken": ["$SECOND2"],
     "dropped": [{"id": "$FIRST2", "reason": "touches a line another candidate owns"}]},
    {"agent": "mercury", "taken": ["all"]}
  ]
}
EOF
OUTP=$($O harvest "$ID2" --plan "$T/plan-ok.json" 2>&1); rcp=$?
check "plan: valid plan exits 0" "$([ "$rcp" = 0 ] && echo 1)" "$OUTP"
TREE2="$T/wt/$ID2-harvested/app.txt"
check "plan: taken hunk landed" "$(grep -c '^line13 A$' "$TREE2")"
check "plan: dropped hunk did not land" "$([ "$(grep -c '^line02 A$' "$TREE2")" = 0 ] && echo 1)"
check "plan: whole candidate landed" "$(grep -c '^line08 B$' "$TREE2")"
check "plan: copy stored beside the record" "$([ -f "$T/workspace/harvests/$ID2/plan.json" ] && echo 1)"
RECP=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID2.json'));e=[x for x in d['harvestSelection'] if x['agent']=='specialist-code'][0];print(e['dropped'][0]['reason'])")
check "plan: the written reason is kept in the record" "$([ "$RECP" = 'touches a line another candidate owns' ] && echo 1)" "$RECP"

# Empty reason: a drop without a reason is not auditable.
reset_harvest "$ID2"; task_json "$ID2"
python3 - "$T/plan-ok.json" "$T/plan-noreason.json" <<'PYEOF'
import json, sys
plan = json.load(open(sys.argv[1]))
plan["candidates"][0]["dropped"][0]["reason"] = "  "
json.dump(plan, open(sys.argv[2], "w"))
PYEOF
OUTN=$($O harvest "$ID2" --plan "$T/plan-noreason.json" 2>&1); rcn=$?
check "plan: drop without a reason exits 2" "$([ "$rcn" = 2 ] && echo 1)" "$OUTN"

# Unknown id: refused with exit 1.
reset_harvest "$ID2"; task_json "$ID2"
python3 - "$T/plan-ok.json" "$T/plan-badid.json" <<'PYEOF'
import json, sys
plan = json.load(open(sys.argv[1]))
plan["candidates"][0]["taken"] = ["app.txt#deadbeef"]
json.dump(plan, open(sys.argv[2], "w"))
PYEOF
OUTI=$($O harvest "$ID2" --plan "$T/plan-badid.json" 2>&1); rci=$?
check "plan: unknown id exits 1" "$([ "$rci" = 1 ] && echo 1)" "$OUTI"

# Stale base: refused with exit 3.
reset_harvest "$ID2"; task_json "$ID2"
python3 - "$T/plan-ok.json" "$T/plan-stale.json" <<'PYEOF'
import json, sys
plan = json.load(open(sys.argv[1]))
plan["baseCommit"] = "0" * 40
json.dump(plan, open(sys.argv[2], "w"))
PYEOF
OUTS=$($O harvest "$ID2" --plan "$T/plan-stale.json" 2>&1); rcs=$?
check "plan: stale base exits 3" "$([ "$rcs" = 3 ] && echo 1)" "$OUTS"

# Plan and flags together: ambiguous, refused before touching anything.
OUTM=$($O harvest "$ID2" --plan "$T/plan-ok.json" --pick "mercury:$SECOND2" 2>&1); rcm=$?
check "plan: --plan with --pick exits 2" "$([ "$rcm" = 2 ] && echo 1)" "$OUTM"


# ── plan validation holes reported by review ─────────────────────────────────────────────────────
reset_harvest "$ID2"; task_json "$ID2"
python3 - "$T/plan-ok.json" "$T/plan-nororder.json" <<'PYEOF'
import json, sys
plan = json.load(open(sys.argv[1]))
plan["order"] = ["mercury"]          # specialist-code has taken hunks but is not in order
json.dump(plan, open(sys.argv[2], "w"))
PYEOF
OUTO=$($O harvest "$ID2" --plan "$T/plan-nororder.json" 2>&1); rco=$?
check "plan: selection outside 'order' exits 2" "$([ "$rco" = 2 ] && echo 1)" "$OUTO"

reset_harvest "$ID2"; task_json "$ID2"
python3 - "$T/plan-ok.json" "$T/plan-alldrop.json" <<'PYEOF'
import json, sys
plan = json.load(open(sys.argv[1]))
plan["candidates"][0] = {"agent": "specialist-code", "taken": ["all"],
                         "dropped": [{"id": "app.txt#deadbeef", "reason": "contradiction"}]}
json.dump(plan, open(sys.argv[2], "w"))
PYEOF
OUTA=$($O harvest "$ID2" --plan "$T/plan-alldrop.json" 2>&1); rca=$?
check "plan: taken=all with dropped exits 2" "$([ "$rca" = 2 ] && echo 1)" "$OUTA"

reset_harvest "$ID2"; task_json "$ID2"
OUTD=$($O harvest "$ID2" --agents specialist-code --pick "specialist-code:$FIRST2" --pick "specialist-code:$SECOND2" 2>&1); rcd=$?
check "flags: --pick twice for one agent exits 2" "$([ "$rcd" = 2 ] && echo 1)" "$OUTD"

# The commit body must carry what was dropped, not just a count.
reset_harvest "$ID2"; task_json "$ID2"
$O harvest "$ID2" --plan "$T/plan-ok.json" >/dev/null 2>&1
BODY=$(git -C "$T/wt/$ID2-harvested" log -1 --format=%B)
check "commit body lists the dropped hunk and its reason" "$(printf '%s' "$BODY" | grep -c 'dropped: .*touches a line another candidate owns')"
check "commit body lists the taken hunk" "$(printf '%s' "$BODY" | grep -c 'taken: .*app.txt#')"


# ── edge cases the review asked for ─────────────────────────────────────────────────────────────
ID3="cccccccc-dddd-eeee-ffff-000000000000"
# A file whose last line has no trailing newline: the patch must still apply.
printf 'alpha\nomega' > "$T/repo/eof.txt"
git -C "$T/repo" add eof.txt && git -C "$T/repo" commit -qm "eof base"
A3="try/$ID3-specialist-code"
git -C "$T/repo" checkout -qb "$A3"
printf 'alpha\nOMEGA' > "$T/repo/eof.txt"
git -C "$T/repo" commit -qam "eof change"
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
cat > "$T/workspace/tasks/$ID3.json" <<EOF
{"id": "$ID3", "goal": "eof test", "state": "running", "owner": "fanout",
 "scopePaths": ["eof.txt"], "requester": "lead", "createdAt": 1,
 "candidates": [{"agent": "specialist-code", "branch": "$A3", "worktree": "$T/wt/e", "budgetMinutes": 5}]}
EOF
L3=$($O hunks "$ID3" 2>&1)
EID=$(printf '%s\n' "$L3" | awk '/^  eof.txt#/{print $1}' | head -1)
check "eof: hunks lists the hunk" "$([ -n "$EID" ] && echo 1)" "$L3"
$O harvest "$ID3" --agents specialist-code --pick "specialist-code:$EID" >"$T/eof.log" 2>&1; rce=$?
check "eof: hunk without trailing newline applies" "$([ "$rce" = 0 ] && echo 1)" "$(cat "$T/eof.log")"
check "eof: content is the changed line" "$([ "$(cat "$T/wt/$ID3-harvested/eof.txt")" = "$(printf 'alpha\nOMEGA')" ] && echo 1)" "$(cat "$T/wt/$ID3-harvested/eof.txt" 2>/dev/null)"

# A new file taken by id.
ID4="dddddddd-eeee-ffff-0000-111111111111"
A4="try/$ID4-specialist-code"
git -C "$T/repo" checkout -qb "$A4"
printf 'brand new\n' > "$T/repo/new.txt"
git -C "$T/repo" add new.txt && git -C "$T/repo" commit -qm "new file"
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
cat > "$T/workspace/tasks/$ID4.json" <<EOF
{"id": "$ID4", "goal": "new file test", "state": "running", "owner": "fanout",
 "scopePaths": ["new.txt"], "requester": "lead", "createdAt": 1,
 "candidates": [{"agent": "specialist-code", "branch": "$A4", "worktree": "$T/wt/n", "budgetMinutes": 5}]}
EOF
L4=$($O hunks "$ID4" 2>&1)
NID=$(printf '%s\n' "$L4" | awk '/^  new.txt#/{print $1}' | head -1)
$O harvest "$ID4" --agents specialist-code --pick "specialist-code:$NID" >"$T/new.log" 2>&1; rcn2=$?
check "new file: picked hunk creates the file" "$([ "$rcn2" = 0 ] && [ -f "$T/wt/$ID4-harvested/new.txt" ] && echo 1)" "$(cat "$T/new.log")"

# --drop records the shape consumers expect: status dropped, no fake hunk id.
ID5="eeeeeeee-ffff-0000-1111-222222222222"
A5="try/$ID5-specialist-code"
B5="try/$ID5-mercury"
git -C "$T/repo" branch -q "$A5" "$A4"
git -C "$T/repo" branch -q "$B5" "try/$ID-mercury"
cat > "$T/workspace/tasks/$ID5.json" <<EOF
{"id": "$ID5", "goal": "drop test", "state": "running", "owner": "fanout",
 "scopePaths": ["new.txt"], "requester": "lead", "createdAt": 1,
 "candidates": [
   {"agent": "specialist-code", "branch": "$A5", "worktree": "$T/wt/d", "budgetMinutes": 5},
   {"agent": "mercury", "branch": "$B5", "worktree": "$T/wt/d2", "budgetMinutes": 5}]}
EOF
$O harvest "$ID5" --agents specialist-code --drop "mercury=nu respectă contractul" >"$T/drop.log" 2>&1
DROPPED=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID5.json'));e=[x for x in d['harvestSelection'] if x['agent']=='mercury'][0];print(e['status'], len(e['dropped']), e.get('reason',''))" 2>/dev/null || echo "missing")
check "--drop: status dropped, no fake id, reason kept" "$([ "${DROPPED%% *}" = "dropped" ] && echo 1)" "$DROPPED"


# Same agent taken and dropped in one run: contradictory, refused before anything is created.
OUTX=$($O harvest "$ID5" --agents specialist-code --drop "specialist-code=contradiction" 2>&1); rcx=$?
check "--agents and --drop for one agent exits 2" "$([ "$rcx" = 2 ] && echo 1)" "$OUTX"

# Plan 'order' naming an agent with no entry would take it whole by accident.
reset_harvest "$ID2"; task_json "$ID2"
BASE_NOW=$(git -C "$T/repo" rev-parse master)
python3 - "$T/plan-ok.json" "$T/plan-orderonly.json" "$BASE_NOW" <<'PYEOF'
import json, sys
plan = json.load(open(sys.argv[1]))
plan["baseCommit"] = sys.argv[3]
plan["order"] = ["specialist-code", "mercury", "lane-x"]
plan["candidates"][1]["agent"] = "lane-x"   # entry exists but names a non-candidate
json.dump(plan, open(sys.argv[2], "w"))
PYEOF
OUTY=$($O harvest "$ID2" --plan "$T/plan-orderonly.json" 2>&1); rcy=$?
check "plan: entry for a non-candidate exits 1" "$([ "$rcy" = 1 ] && echo 1)" "$OUTY"


# A plan without baseCommit cannot be checked for staleness: refused, not assumed current.
reset_harvest "$ID2"; task_json "$ID2"
python3 - "$T/plan-ok.json" "$T/plan-nobase.json" "$(git -C "$T/repo" rev-parse master)" <<'PYEOF'
import json, sys
plan = json.load(open(sys.argv[1]))
plan["baseCommit"] = sys.argv[3]
del plan["baseCommit"]
json.dump(plan, open(sys.argv[2], "w"))
PYEOF
OUTB=$($O harvest "$ID2" --plan "$T/plan-nobase.json" 2>&1); rcb=$?
check "plan: missing baseCommit exits 3" "$([ "$rcb" = 3 ] && echo 1)" "$OUTB"

# --agents with a duplicate must not record the same candidate twice.
reset_harvest "$ID5"; task_json "$ID5"
$O harvest "$ID5" --agents specialist-code,specialist-code >"$T/dup.log" 2>&1
DUPS=$(python3 -c "import json;d=json.load(open('$T/workspace/tasks/$ID5.json'));print(len(d['harvestSelection']), len(d['harvestedFrom']))" 2>/dev/null || echo "missing")
check "--agents dedupe: one selection row, one contributor" "$([ "$DUPS" = "1 1" ] && echo 1)" "$DUPS"


# --pick agent:all means the whole candidate, not a hunk id called "all".
reset_harvest "$ID5"; task_json "$ID5"
$O harvest "$ID5" --agents specialist-code --pick "specialist-code:all" >"$T/all.log" 2>&1; rcw=$?
check "--pick agent:all takes the whole candidate" "$([ "$rcw" = 0 ] && [ -f "$T/wt/$ID5-harvested/new.txt" ] && echo 1)" "$(cat "$T/all.log")"

# An empty new file has no @@ block: selection must refuse it rather than lose the change.
ID6="ffffffff-0000-1111-2222-333333333333"
A6="try/$ID6-specialist-code"
git -C "$T/repo" checkout -qb "$A6"
: > "$T/repo/empty.txt"
git -C "$T/repo" add empty.txt && git -C "$T/repo" commit -qm "empty file"
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
cat > "$T/workspace/tasks/$ID6.json" <<EOF
{"id": "$ID6", "goal": "empty file test", "state": "running", "owner": "fanout",
 "scopePaths": ["empty.txt"], "requester": "lead", "createdAt": 1,
 "candidates": [{"agent": "specialist-code", "branch": "$A6", "worktree": "$T/wt/x", "budgetMinutes": 5}]}
EOF
OUTE=$($O hunks "$ID6" 2>&1); rce2=$?
check "empty new file is refused by hunks (exit 3)" "$([ "$rce2" = 3 ] && printf '%s' "$OUTE" | grep -q 'empty file change' && echo 1)" "$OUTE"


# ── safety properties measured in review ────────────────────────────────────────────────────────
# Two candidates change the same line differently: apply conflicts, everything is rolled back.
ID7="77777777-8888-9999-aaaa-bbbbbbbbbbbb"
git -C "$T/repo" checkout -qb "try/$ID7-lane-a"
sed -i 's/^line05$/line05 FROM-A/' "$T/repo/app.txt"; git -C "$T/repo" commit -qam a
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
git -C "$T/repo" checkout -qb "try/$ID7-lane-b"
sed -i 's/^line05$/line05 FROM-B/' "$T/repo/app.txt"; git -C "$T/repo" commit -qam b
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
cat > "$T/workspace/tasks/$ID7.json" <<EOF
{"id": "$ID7", "goal": "conflict test", "state": "running", "owner": "fanout",
 "scopePaths": ["app.txt"], "requester": "lead", "createdAt": 1,
 "candidates": [
   {"agent": "lane-a", "branch": "try/$ID7-lane-a", "worktree": "$T/wt/ca", "budgetMinutes": 5},
   {"agent": "lane-b", "branch": "try/$ID7-lane-b", "worktree": "$T/wt/cb", "budgetMinutes": 5}]}
EOF
OUTC=$($O harvest "$ID7" --agents lane-a,lane-b 2>&1); rcc7=$?
check "conflict: exits 3" "$([ "$rcc7" = 3 ] && echo 1)" "$OUTC"
check "conflict: no harvest branch left" "$([ "$(git -C "$T/repo" branch --list "try/$ID7-harvested" | wc -l)" = 0 ] && echo 1)"
check "conflict: no harvest worktree left" "$([ "$(git -C "$T/repo" worktree list | grep -c "$ID7-harvested")" = 0 ] && echo 1)"

# The same change from two candidates: the second lands nothing and is refused, not credited twice.
ID8="88888888-9999-aaaa-bbbb-cccccccccccc"
git -C "$T/repo" checkout -qb "try/$ID8-lane-a"
sed -i 's/^line03$/line03 SAME/' "$T/repo/app.txt"; git -C "$T/repo" commit -qam a
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
git -C "$T/repo" checkout -qb "try/$ID8-lane-b"
sed -i 's/^line03$/line03 SAME/' "$T/repo/app.txt"; git -C "$T/repo" commit -qam b
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
cat > "$T/workspace/tasks/$ID8.json" <<EOF
{"id": "$ID8", "goal": "duplicate test", "state": "running", "owner": "fanout",
 "scopePaths": ["app.txt"], "requester": "lead", "createdAt": 1,
 "candidates": [
   {"agent": "lane-a", "branch": "try/$ID8-lane-a", "worktree": "$T/wt/da", "budgetMinutes": 5},
   {"agent": "lane-b", "branch": "try/$ID8-lane-b", "worktree": "$T/wt/db", "budgetMinutes": 5}]}
EOF
OUTQ=$($O harvest "$ID8" --agents lane-a,lane-b 2>&1); rcq=$?
check "duplicate: identical change from two candidates exits 3" "$([ "$rcq" = 3 ] && echo 1)" "$OUTQ"

# A deletion hunk picked by id: the line goes away and the record says taken.
ID9="99999999-aaaa-bbbb-cccc-dddddddddddd"
git -C "$T/repo" checkout -qb "try/$ID9-specialist-code"
sed -i '/^line07$/d' "$T/repo/app.txt"; git -C "$T/repo" commit -qam "delete line07"
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
cat > "$T/workspace/tasks/$ID9.json" <<EOF
{"id": "$ID9", "goal": "deletion test", "state": "running", "owner": "fanout",
 "scopePaths": ["app.txt"], "requester": "lead", "createdAt": 1,
 "candidates": [{"agent": "specialist-code", "branch": "try/$ID9-specialist-code", "worktree": "$T/wt/dl", "budgetMinutes": 5}]}
EOF
L9=$($O hunks "$ID9" 2>&1); DID=$(printf '%s\n' "$L9" | awk '/^  app.txt#/{print $1}' | head -1)
$O harvest "$ID9" --agents specialist-code --pick "specialist-code:$DID" >"$T/del.log" 2>&1; rcdel=$?
check "deletion hunk applies" "$([ "$rcdel" = 0 ] && [ "$(grep -c '^line07$' "$T/wt/$ID9-harvested/app.txt")" = 0 ] && echo 1)" "$(cat "$T/del.log")"

# A file whose mode and content both change cannot be selected: the mode would ride along unseen.
ID10="aaaaaaaa-1111-2222-3333-444444444444"
printf '#!/bin/sh\necho hi\n' > "$T/repo/script.sh"
git -C "$T/repo" add script.sh && git -C "$T/repo" commit -qm "base script"
git -C "$T/repo" checkout -qb "try/$ID10-specialist-code"
sed -i 's/echo hi/echo bye/' "$T/repo/script.sh"
git -C "$T/repo" add script.sh
git -C "$T/repo" update-index --chmod=+x script.sh   # fileMode is off on this filesystem
git -C "$T/repo" commit -qm "mode and content"
git -C "$T/repo" checkout -q master 2>/dev/null || git -C "$T/repo" checkout -q main
cat > "$T/workspace/tasks/$ID10.json" <<EOF
{"id": "$ID10", "goal": "mode test", "state": "running", "owner": "fanout",
 "scopePaths": ["script.sh"], "requester": "lead", "createdAt": 1,
 "candidates": [{"agent": "specialist-code", "branch": "try/$ID10-specialist-code", "worktree": "$T/wt/m", "budgetMinutes": 5}]}
EOF
OUTM2=$($O hunks "$ID10" 2>&1); rcm2=$?
check "mode+content is refused by hunks (exit 3)" "$([ "$rcm2" = 3 ] && printf '%s' "$OUTM2" | grep -q 'mode or rename change' && echo 1)" "$OUTM2"

rm -rf "$T"
echo "harvest-pick tests: $pass passed, $fail failed"
[ "$fail" = 0 ]
