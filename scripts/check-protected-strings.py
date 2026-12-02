#!/data/data/com.termux/files/usr/bin/python3
"""Strings that decide access may not be translated.

`app/src/main/res/protected-strings.txt` lists the keys a person reads when they allow or refuse
something, or confirm a deletion that cannot be undone. A wrong translation there is not a wording
problem: "Deny" reading "Allow" grants access.

Rule enforced here: a protected key must exist in values/ and must NOT exist in any other locale, so
Android falls back to the English text whatever language the user chose.

Usage: check-protected-strings.py [repo root]
Exit 1 on any violation, so it can gate a push and a CI build.
"""
import glob
import os
import re
import sys

root = sys.argv[1] if len(sys.argv) > 1 else "."
res = os.path.join(root, "app/src/main/res")
listing = os.path.join(res, "protected-strings.txt")

if not os.path.isfile(listing):
    print("protected-strings: no app/src/main/res/protected-strings.txt (nothing to check)")
    sys.exit(0)

protected = [
    line.strip()
    for line in open(listing, encoding="utf-8")
    if line.strip() and not line.strip().startswith("#")
]


def keys_in(locale):
    found = set()
    for path in glob.glob(os.path.join(res, locale, "*.xml")):
        with open(path, encoding="utf-8") as fh:
            found |= set(re.findall(r'<(?:string|plurals)\s+name="([^"]+)"', fh.read()))
    return found


english = keys_in("values")
problems = []

missing = [key for key in protected if key not in english]
if missing:
    problems.append(f"protected keys with no English string: {missing[:8]}")

# Every locale other than values/ (values-ro, values-de, ...) must not carry a protected key.
for locale in sorted(os.listdir(res)):
    if not locale.startswith("values-") or not os.path.isdir(os.path.join(res, locale)):
        continue
    translated = keys_in(locale)
    leaked = [key for key in protected if key in translated]
    if leaked:
        problems.append(f"{locale}: {len(leaked)} protected keys translated: {leaked[:8]}")

if problems:
    for problem in problems:
        print(f"::error::protected-strings: {problem}")
    sys.exit(1)

print(f"protected-strings: OK ({len(protected)} keys, English only)")
