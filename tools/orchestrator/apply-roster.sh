#!/data/data/com.termux/files/usr/bin/sh
# Run inside the AntiGem container: apply the published roster, then prove agent parity.
#
# The bridge config is the real one on this phone. The other candidates are kept for installs
# that use a different layout; the explicit path is tried first so `find` cannot pick a stale file.
set -u
ROSTER="/sdcard/AntiGem/orch/orch-roster"
CONFIG=""
for candidate in \
  /root/.antigem_bridge/opencode/opencode.json \
  /root/.antigem_bridge/opencode/opencode.jsonc \
  /root/.config/opencode/opencode.json \
  /root/.config/opencode/opencode.jsonc \
  "$HOME/.config/opencode/opencode.json" \
  "$HOME/.config/opencode/opencode.jsonc"
do
  if [ -f "$candidate" ]; then CONFIG="$candidate"; break; fi
done
if [ -z "$CONFIG" ]; then
  CONFIG=$(find /root "$HOME" -maxdepth 5 -name 'opencode.json*' 2>/dev/null | head -1)
fi
if [ -z "$CONFIG" ]; then
  echo "no opencode config found. What exists:"
  ls -la /root/.antigem_bridge/opencode 2>/dev/null
  ls -la /root/.config/opencode 2>/dev/null
  find /root -maxdepth 4 -name 'opencode*' 2>/dev/null | head -10
  exit 1
fi
echo "config: $CONFIG"
python3 "$ROSTER" --apply "$CONFIG" || exit 1
python3 "$ROSTER" --verify-agents "$CONFIG" || exit 1
