#!/data/data/com.termux/files/usr/bin/bash
# ci-watch — wait for the latest CI run of one or more branches, then summarise.
#
# Why it exists: polling `gh run list` by hand burns battery and attention, and a
# separate watcher per branch leaves several shells alive. This is ONE process for any
# number of branches; it exits as soon as every latest run is completed.
#
# Usage:
#   ci-watch                       # current git branch
#   ci-watch feat/a feat/b         # explicit branches
#   ci-watch --timeout 90 a b      # minutes, default 60
#   ci-watch --errors-only a b     # summary only for failures
#
# Exit: 0 all completed (even if some failed), 1 if any run failed, 2 on usage/timeout.

set -u
TIMEOUT_MIN=60
ERRORS_ONLY=0
BRANCHES=()
while [ $# -gt 0 ]; do
  case "$1" in
    --timeout) TIMEOUT_MIN="${2:-60}"; shift 2 ;;
    --errors-only) ERRORS_ONLY=1; shift ;;
    -h|--help) sed -n '2,20p' "$0"; exit 0 ;;
    *) BRANCHES+=("$1"); shift ;;
  esac
done
if [ ${#BRANCHES[@]} -eq 0 ]; then
  b=$(git rev-parse --abbrev-ref HEAD 2>/dev/null || true)
  [ -n "$b" ] && [ "$b" != "HEAD" ] && BRANCHES=("$b")
fi
if [ ${#BRANCHES[@]} -eq 0 ]; then echo "no branch given and none detected" >&2; exit 2; fi

latest_run() { gh run list --branch "$1" --limit 1 --json databaseId --jq '.[0].databaseId' 2>/dev/null; }

deadline=$(( $(date +%s) + TIMEOUT_MIN*60 ))
while :; do
  all_done=1
  for b in "${BRANCHES[@]}"; do
    id=$(latest_run "$b")
    # A run that GitHub has not created yet is not a finished run; keep waiting.
    if [ -z "$id" ]; then all_done=0; continue; fi
    st=$(gh run view "$id" --json status --jq '.status' 2>/dev/null || echo unknown)
    # An empty or failed lookup must never look like "finished".
    case "$st" in completed) ;; *) all_done=0 ;; esac
  done
  [ $all_done -eq 1 ] && break
  [ $(date +%s) -ge $deadline ] && { echo "timeout after ${TIMEOUT_MIN}m" >&2; exit 2; }
  sleep 30
done

failed=0
for b in "${BRANCHES[@]}"; do
  id=$(latest_run "$b")
  [ -z "$id" ] && { echo "$b: no run"; continue; }
  concl=$(gh run view "$id" --json conclusion --jq '.conclusion' 2>/dev/null)
  [ "$concl" = "failure" ] && failed=1
  if [ $ERRORS_ONLY -eq 1 ] && [ "$concl" != "failure" ]; then continue; fi
  echo "=== $b  $concl  run=$id"
  if [ "$concl" = "failure" ]; then
    gh run view "$id" --log-failed 2>/dev/null \
      | grep -E "e: file:///|error:" \
      | sed 's/.*e: file/e: file/' | cut -c1-180 | sort -u | head -8
  fi
done
exit $failed
