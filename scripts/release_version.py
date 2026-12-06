#!/usr/bin/env python3
"""The release version.json describes: the stable one, or the beta when it is newer.

`version.json` keeps the stable release at the top level and may carry a "beta" block:

    {
      "version_code": 169,
      "version_name": "1.4.24",
      "changelog": ["..."],
      "beta": {"version_code": 170, "version_name": "1.4.25-beta.1", "changelog": ["..."]}
    }

The app follows the beta only when the beta channel is on and the beta's version_code is higher
(AppUpdateManager.releaseFor), and app/build.gradle.kts builds a beta APK by the same test. The APK
names (scripts/build_all_apks.sh) and the GitHub release tag (.github/workflows/release.yml) must
name that same release, so they ask this script instead of reading the top level themselves.

Rules:
  * no "beta" block: the stable release;
  * the beta wins only when its version_code is strictly greater than the stable one;
  * a beta version_name must match x.y.z-beta.N (N >= 1), the shape the build accepts;
  * a beta at or below the stable code is stale: ignored with a warning;
  * a beta that is newer but has a bad name is an error: the app would offer it and no APK would
    exist under that name.

Usage:
  python3 scripts/release_version.py                    # all fields as JSON
  python3 scripts/release_version.py --field version_name
  python3 scripts/release_version.py --github-output "$GITHUB_OUTPUT"
  python3 scripts/release_version.py --field tag path/to/version.json
"""
import argparse
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BETA_NAME = re.compile(r"\d+\.\d+\.\d+-beta\.[1-9]\d*")


def die(message):
    sys.exit("release_version: " + message)


def as_code(value, where):
    if isinstance(value, bool) or not isinstance(value, int) or value < 1:
        die("%s must be a positive integer, got %r" % (where, value))
    return value


def changelog_of(data):
    raw = data.get("changelog")
    if isinstance(raw, list):
        return [str(item).strip() for item in raw if str(item).strip()]
    text = str(raw or "").strip()
    return [text] if text else []


def main(argv):
    parser = argparse.ArgumentParser(description="The release version.json describes (stable, or beta when newer).")
    parser.add_argument("path", nargs="?", default=os.path.join(ROOT, "version.json"))
    parser.add_argument("--field", help="print one field instead of the whole JSON object")
    parser.add_argument("--github-output", metavar="FILE", help="append GitHub Actions outputs to FILE")
    args = parser.parse_args(argv)

    try:
        with open(args.path, encoding="utf-8") as f:
            data = json.load(f)
    except OSError as e:
        die("cannot read %s: %s" % (args.path, e))
    except ValueError as e:
        die("%s is not valid JSON: %s" % (args.path, e))
    if not isinstance(data, dict):
        die("%s must hold a JSON object" % args.path)

    stable_code = as_code(data.get("version_code"), "version_code")
    stable_name = data.get("version_name")
    if not isinstance(stable_name, str) or not stable_name.strip():
        die("version_name must be a non-empty string")
    stable_name = stable_name.strip()

    beta = data.get("beta")
    beta_code, beta_name = 0, ""
    if beta is not None:
        if not isinstance(beta, dict):
            die('"beta" must be an object with version_code, version_name and changelog')
        beta_code = as_code(beta.get("version_code"), "beta.version_code")
        beta_name = beta.get("version_name")
        beta_name = beta_name.strip() if isinstance(beta_name, str) else ""
        if beta_code > stable_code and not BETA_NAME.fullmatch(beta_name):
            die("beta.version_name %r must look like 1.5.0-beta.1: its version_code (%d) is newer "
                "than the stable one (%d), so the updater would offer it" % (beta_name, beta_code, stable_code))
        if beta_code <= stable_code:
            print("release_version: beta %s (%d) is not newer than stable %s (%d); ignored"
                  % (beta_name or "?", beta_code, stable_name, stable_code), file=sys.stderr)

    is_beta = beta_code > stable_code
    chosen = beta if is_beta else data
    out = {
        "channel": "beta" if is_beta else "stable",
        "is_beta": is_beta,
        "version_code": beta_code if is_beta else stable_code,
        "version_name": beta_name if is_beta else stable_name,
        "tag": "v" + (beta_name if is_beta else stable_name),
        "name": "v" + (beta_name if is_beta else stable_name),
        "changelog": changelog_of(chosen),
        "is_critical": bool(data.get("is_critical", False)),
        "min_supported_version_code": data.get("min_supported_version_code", 0),
        "stable_version_code": stable_code,
        "stable_version_name": stable_name,
        "beta_version_code": beta_code,
        "beta_version_name": beta_name,
    }

    if args.github_output:
        with open(args.github_output, "a", encoding="utf-8") as f:
            for key, value in out.items():
                if key == "changelog":
                    f.write("changelog<<EOF\n" + "\n".join(value) + "\nEOF\n")
                elif isinstance(value, bool):
                    f.write("%s=%s\n" % (key, "true" if value else "false"))
                else:
                    f.write("%s=%s\n" % (key, value))

    if args.field:
        if args.field not in out:
            die("unknown field %r (known: %s)" % (args.field, ", ".join(out)))
        value = out[args.field]
        if isinstance(value, list):
            print("\n".join(value))
        elif isinstance(value, bool):
            print("true" if value else "false")
        else:
            print(value)
    elif not args.github_output:
        print(json.dumps(out, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main(sys.argv[1:])
