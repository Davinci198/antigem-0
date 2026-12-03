#!/data/data/com.termux/files/usr/bin/python3
"""A stand-in specialist for orch-runner's tests.

It reads the lane prompt on stdin, takes the worktree and report paths out of it, makes one real
change in the worktree, commits it, and writes the report. `--mode sleep` never finishes (budget),
`--mode quiet` writes nothing at all (idle), `--mode crash` exits 1.
"""
import re
import subprocess
import sys
import time

mode = sys.argv[1] if len(sys.argv) > 1 else "ok"
prompt = sys.stdin.read()

worktree = re.search(r"Work ONLY inside (\S+)", prompt)
report = re.search(r"^Report: (\S+)", prompt, re.M)

if mode == "quiet":
    time.sleep(3600)  # read nothing, write nothing: the runner must call this idle
    sys.exit(0)
if mode == "sleep":
    while True:  # alive and noisy enough to never look idle, but over budget
        print("still working", flush=True)
        time.sleep(1)
if mode == "crash":
    print("specialist crashed")
    sys.exit(1)

if not worktree or not report:
    print("fake lane: the prompt did not name a worktree and a report")
    sys.exit(2)

tree = worktree.group(1).rstrip(".")
path = tree + "/PROOF.md"
open(path, "w", encoding="utf-8").write("# proof\n\nwritten by the fake lane\n")
subprocess.run(["git", "add", "PROOF.md"], cwd=tree, check=True)
subprocess.run(
    ["git", "-c", "user.email=probe@example.invalid", "-c", "user.name=probe", "commit", "-qm", "proof"],
    cwd=tree, check=True,
)
open(report.group(1), "w", encoding="utf-8").write("# report\n\nPROOF.md added by the fake lane.\n")
print("fake lane: done")
