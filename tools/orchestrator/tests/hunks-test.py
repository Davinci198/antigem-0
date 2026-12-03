#!/data/data/com.termux/files/usr/bin/python3
"""Hunk ids and the "not selectable" refusals, tested against the parser orch ships.

The parser is the part of `orch hunks` that decides what a person can pick, so it is tested directly
with fixture diffs instead of a git repository: the same bytes git produces, and the same function the
command calls.
"""
import importlib.machinery
import importlib.util
import os
import sys

HERE = os.path.dirname(os.path.realpath(__file__))
ORCH = os.path.join(HERE, "..", "orch")
# orch has no .py suffix, so it needs an explicit source loader rather than the path heuristic.
loader = importlib.machinery.SourceFileLoader("orch_under_test", ORCH)
spec = importlib.util.spec_from_loader("orch_under_test", loader)
orch = importlib.util.module_from_spec(spec)
loader.exec_module(orch)

passed = failed = 0


def check(label, condition, detail=""):
    global passed, failed
    if condition:
        print(f"PASS  {label}")
        passed += 1
    else:
        print(f"FAIL  {label}" + (f"\n      {detail}" if detail else ""))
        failed += 1


TEXT_DIFF = """\
diff --git a/app/A.kt b/app/A.kt
index 1111111..2222222 100644
--- a/app/A.kt
+++ b/app/A.kt
@@ -10,3 +10,4 @@ fun main() {
 val a = 1
+val added = 2
 val b = 3
 
@@ -40,3 +41,3 @@ fun other() {
-old line
+new line
 unchanged
diff --git a/app/B.kt b/app/B.kt
index 3333333..4444444 100644
--- a/app/B.kt
+++ b/app/B.kt
@@ -1,2 +1,3 @@
 first
+second
 third
"""

NEW_FILE_DIFF = """\
diff --git a/app/New.kt b/app/New.kt
new file mode 100644
index 0000000..5555555
--- /dev/null
+++ b/app/New.kt
@@ -0,0 +1,2 @@
+package app
+object New
"""

BINARY_DIFF = """\
diff --git a/res/icon.png b/res/icon.png
index 6666666..7777777 100644
GIT binary patch
literal 12
TcmZ?wbhEHbWMp7uXkc4@Yz`zK
literal 0
HcmV?d00001
"""

MODE_ONLY_DIFF = """\
diff --git a/scripts/run.sh b/scripts/run.sh
old mode 100644
new mode 100755
"""

DUPLICATE_DIFF = """\
diff --git a/x.txt b/x.txt
index 1..2 100644
--- a/x.txt
+++ b/x.txt
@@ -1 +1 @@
-a
+b
@@ -9 +9 @@
-a
+b
"""

hunks, unselectable = orch.selectable_hunks(TEXT_DIFF)
check("text diff: three hunks", len(hunks) == 3, f"got {len(hunks)}")
check("text diff: nothing unselectable", unselectable == [], str(unselectable))
check("ids are path#8hex", all(len(h["id"].split("#")[1]) == 8 for h in hunks), str([h["id"] for h in hunks]))
check("ids carry the file path", {h["path"] for h in hunks} == {"app/A.kt", "app/B.kt"})
check("ids are distinct", len({h["id"] for h in hunks}) == 3)
check("added/removed counted", (hunks[1]["added"], hunks[1]["removed"]) == (1, 1),
      f"{hunks[1]['added']}/{hunks[1]['removed']}")
check("preview is the first added line", hunks[0]["preview"] == "val added = 2", hunks[0]["preview"])
check("header kept verbatim", hunks[0]["header"].startswith("@@ -10,3 +10,4 @@"))

again, _ = orch.selectable_hunks(TEXT_DIFF)
check("ids are stable across parses", [h["id"] for h in hunks] == [h["id"] for h in again])

reordered, _ = orch.selectable_hunks(TEXT_DIFF.replace(
    """@@ -40,3 +41,3 @@ fun other() {
-old line
+new line
 unchanged
""", ""))
check("removing a hunk does not renumber the rest", [h["id"] for h in reordered] == [hunks[0]["id"], hunks[2]["id"]],
      str([h["id"] for h in reordered]))
check("a changed hunk body is a different id", orch.selectable_hunks(TEXT_DIFF.replace("+new line", "+other line"))[0][1]["id"] != hunks[1]["id"])

new_hunks, new_unselectable = orch.selectable_hunks(NEW_FILE_DIFF)
check("new file: one selectable hunk", len(new_hunks) == 1 and not new_unselectable,
      f"{len(new_hunks)} {new_unselectable}")
check("new file: header lines kept for applying", any(l.startswith("new file mode") for l in new_hunks[0]["head"]))
check("new file: id names the new path", new_hunks[0]["id"].startswith("app/New.kt#"))

bin_hunks, bin_unselectable = orch.selectable_hunks(BINARY_DIFF)
check("binary: no selectable hunk", bin_hunks == [])
check("binary: refused with a reason", bin_unselectable == [("res/icon.png", "binary payload")], str(bin_unselectable))

mode_hunks, mode_unselectable = orch.selectable_hunks(MODE_ONLY_DIFF)
check("mode-only: no selectable hunk", mode_hunks == [])
check("mode-only: refused with a reason", mode_unselectable == [("scripts/run.sh", "mode or rename change")], str(mode_unselectable))

dup_hunks, _ = orch.selectable_hunks(DUPLICATE_DIFF)
check("same body at a different position is a different id (position is part of identity)",
      len(dup_hunks) == 2 and dup_hunks[0]["id"] != dup_hunks[1]["id"],
      str([h["id"] for h in dup_hunks]))
check("identical ids only when position and body are identical (suffix is defensive)",
      len({(h["path"], h["header"], "".join(h["body"])) for h in dup_hunks}) == 2)

# ── the one-hunk patch harvest applies ───────────────────────────────────────────────────────────
patch = orch.hunk_patch(hunks[0])
check("patch: starts with the file section", patch.startswith("diff --git a/app/A.kt b/app/A.kt"), patch[:60])
check("patch: keeps the original index line", "index 1111111..2222222 100644" in patch)
check("patch: keeps the hunk header", "@@ -10,3 +10,4 @@ fun main() {" in patch)
check("patch: ends with a newline", patch.endswith("\n"))
check("patch: carries exactly one hunk", sum(1 for line in patch.splitlines() if line.startswith("@@ ")) == 1)
check("patch: does not carry the second hunk", "+new line" not in patch)

check("picks: agent:id,id parsed", orch.parse_picks(["mercury:a1,b2"]) == {"mercury": ["a1", "b2"]})
check("drops: agent=reason parsed", orch.parse_drops(["mercury=breaks auth"]) == {"mercury": "breaks auth"})

print(f"hunks tests: {passed} passed, {failed} failed")
sys.exit(0 if failed == 0 else 1)
