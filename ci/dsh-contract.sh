#!/usr/bin/env bash
# Checks that the DeepSeek Harness version the app ships still carries the contract the app relies on.
#
# The app does not use a public SDK for write-through: it mints the browser cookie the harness would
# set for itself and writes into the page with the harness's own client-request envelope. Both are
# internals, so a version bump can break the app silently - the page loads, the prompt is "sent", and
# nothing appears. This probe installs exactly the version pinned in AgentProvisioner.kt and fails
# when a literal the app depends on is no longer anywhere in the package tree.
#
# It is a contract check, not a behaviour test: it proves the names still exist, not that a turn works.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PROVISIONER="$ROOT/app/src/main/java/com/example/gemini/data/local/AgentProvisioner.kt"
BRIDGE="$ROOT/app/src/main/java/com/example/gemini/data/agent/dsh/DshWebBridge.kt"

field() { grep -oP "$2" "$1" | head -1; }

VERSION="$(field "$PROVISIONER" 'DSH_VERSION = "\K[^"]+')"
PACKAGE="$(field "$PROVISIONER" 'DSH_PACKAGE_NAME = "\K[^"]+')"
if [ -z "$VERSION" ] || [ -z "$PACKAGE" ]; then
  echo "::error::could not read DSH_VERSION / DSH_PACKAGE_NAME from $PROVISIONER"
  exit 1
fi

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
cd "$WORK"
printf '{"name":"dsh-contract-probe","private":true}' > package.json

echo "installing $PACKAGE@$VERSION (ignore-scripts: the probe never runs a postinstall)"
npm install "$PACKAGE@$VERSION" --ignore-scripts --no-audit --no-fund --loglevel=error >/dev/null

SHIPPED="$(node -e "console.log(require('$WORK/node_modules/$PACKAGE/package.json').version)")"
if [ "$SHIPPED" != "$VERSION" ]; then
  echo "::error::the tree resolves $SHIPPED but the app pins $VERSION"
  exit 1
fi

missing=0
check() { # literal, meaning, the code that depends on it
  local hit
  hit="$(grep -rlF --include='*.js' --include='*.mjs' --include='*.cjs' -- "$1" node_modules 2>/dev/null | head -1)"
  if [ -n "$hit" ]; then
    echo "ok   $2  ($hit)"
  else
    echo "::error::'$1' is gone from $PACKAGE@$VERSION ($2) - $3"
    missing=1
  fi
}

check 'dsh-auth-'      'auth cookie prefix'       'DshWebBridge.COOKIE_PREFIX mints it'
check 'client-request' 'write-through envelope'   'DshWebBridge.prompt sends type=client-request'
check 'session/prompt' 'write-through method'     'DshWebBridge.prompt calls session/prompt'
check 'browser-session' 'cookie signing secret'   'DshWebBridge reads client-connection/browser-session'

if ! grep -q 'credentials.yaml' "$BRIDGE"; then
  echo "::error::DshWebBridge no longer documents the credentials file the cookie is signed from"
  missing=1
fi

if [ "$missing" -ne 0 ]; then
  echo "contract probe: FAIL ($PACKAGE@$VERSION)"
  exit 1
fi
echo "contract probe: PASS ($PACKAGE@$VERSION)"
