#!/data/data/com.termux/files/usr/bin/bash
# A published board is never manufactured: an unmounted /sdcard must fail, not look empty.
set -u
SRC="$(cd "$(dirname "$0")/.." && pwd)"
T="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/orch-board-guard.$$"
rm -rf "$T"; mkdir -p "$T"
pass=0; fail=0
check() { if [ "$2" = "1" ]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1"; [ -n "${3:-}" ] && printf '%s\n' "$3" | sed 's/^/      /'; fail=$((fail+1)); fi; }

OUT=$(ORCH_WORKSPACE=/sdcard/definitely-not-mounted python3 "$SRC/orch" new \
  --goal x --owner lead --scope a/b --budget 5 --model beam 2>&1); rc=$?
check "a missing /sdcard board refuses (exit 3)" "$([ "$rc" = 3 ] && echo 1)" "$OUT"
check "the refusal names the mount" "$(printf '%s' "$OUT" | grep -c 'may not be mounted')"
check "no phantom directory is created" "$([ ! -d /sdcard/definitely-not-mounted ] && echo 1)"

OUT2=$(ORCH_WORKSPACE="$T/board" python3 "$SRC/orch" new \
  --goal x --owner lead --scope a/b --budget 5 --model beam 2>&1); rc2=$?
check "a local board is still created on demand" "$([ "$rc2" = 0 ] && [ -d "$T/board/tasks" ] && echo 1)" "$OUT2"

rm -rf "$T"
echo "board-guard tests: $pass passed, $fail failed"
[ "$fail" = 0 ]
