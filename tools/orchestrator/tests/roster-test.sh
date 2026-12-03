#!/data/data/com.termux/files/usr/bin/bash
# The roster that crosses to the container: agents and skill hashes, never a credential.
set -u
SRC="$(cd "$(dirname "$0")/.." && pwd)"
T="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/orch-roster.$$"
rm -rf "$T"; mkdir -p "$T/skills/alpha" "$T/skills/beta" "$T/out"
printf '# alpha\n' > "$T/skills/alpha/SKILL.md"
printf '# beta\n' > "$T/skills/beta/SKILL.md"
ln -s "$T/skills/alpha" "$T/skills/linked"
cat > "$T/opencode.json" <<'EOF'
{"agent": {"one": {"model": "p/m1", "mode": "subagent", "description": "d1", "prompt": "be good"},
           "two": {"model": "p/m2", "mode": "subagent", "description": "d2", "prompt": "be brief"}},
 "providers": {"p": {"name": "P", "settings": {"baseURL": "https://api.example.com/v1", "apiKey": "sk-live-SECRETVALUE123456"}, "models": {"m1": {}, "m2": {}}}},
 "mcp": {"remote": {"type": "remote", "url": "https://mcp.example.com", "headers": {"Authorization": "Bearer shuri_mcp_SECRET"}}}}
EOF
export ORCH_ROSTER_CONFIG="$T/opencode.json" ORCH_ROSTER_SKILLS="$T/skills" ORCH_ROSTER_OUT="$T/out"
R="python3 $SRC/orch-roster"
pass=0; fail=0
check() { if [ "$2" = "1" ]; then echo "PASS  $1"; pass=$((pass+1)); else echo "FAIL  $1"; [ -n "${3:-}" ] && printf '%s\n' "$3" | sed 's/^/      /'; fail=$((fail+1)); fi; }

OUT=$($R 2>&1); rc=$?
check "roster exits 0" "$([ "$rc" = 0 ] && echo 1)" "$OUT"
check "roster counts agents and skills" "$(printf '%s' "$OUT" | grep -c 'agents: 2')"
check "linked skill resolves through the symlink" "$(python3 -c "import json;d=json.load(open('$T/out/roster.json'));print(len([s for s in d['skills'] if s['name']=='linked'] and [1]))" 2>/dev/null)"
LEAK=$(grep -c 'SECRETVALUE\|shuri_mcp\|apiKey\|Bearer' "$T/out/roster.json" 2>/dev/null || true)
check "no credential reaches the published roster" "$([ "${LEAK:-0}" = 0 ] && echo 1)" "$LEAK"
PROV=$(python3 -c "import json;d=json.load(open('$T/out/roster.json'));p=d['providers'][0];print(p['host']=='api.example.com' and p['models']==['m1','m2'])")
check "provider identity is a reference (host + models)" "$([ "$PROV" = "True" ] && echo 1)" "$PROV"
check "the digest is printed and stable" "$([ "$(printf '%s' "$OUT" | grep -c '^digest: ')" = 1 ] && echo 1)"

$R --verify >/dev/null 2>&1; rcv=$?
check "verify passes when nothing changed" "$([ "$rcv" = 0 ] && echo 1)"

python3 -c "import json;p='$T/opencode.json';d=json.load(open(p));d['agent']['one']['description']='changed';json.dump(d,open(p,'w'))"
$R --verify >/dev/null 2>&1; rcd=$?
check "verify fails after a config change without a publish" "$([ "$rcd" = 1 ] && echo 1)"

python3 -c "import json;p='$T/opencode.json';d=json.load(open(p));d['agent']['one']['description']='here is sk-live-ABCDEFGHIJKLMNOP';json.dump(d,open(p,'w'))"
$R >/dev/null 2>&1; rcs=$?
check "a secret-shaped prompt refuses to publish (exit 4)" "$([ "$rcs" = 4 ] && echo 1)"

# A dangling skill symlink would ship a dead skill; the generator must stop.
python3 -c "import json;p='$T/opencode.json';d=json.load(open(p));d['agent']['one']['description']='ok';json.dump(d,open(p,'w'))"
rm -rf "$T/skills/beta" && ln -s "$T/missing" "$T/skills/beta"
$R >/dev/null 2>&1; rcdang=$?
BROKEN=$(python3 -c "import json;print(json.load(open('$T/out/roster.json'))['brokenSkills'])" 2>/dev/null)
check "a dangling skill is reported, not silently dropped" "$([ "$rcdang" = 0 ] && [ "$BROKEN" = "['beta']" ] && echo 1)" "$BROKEN"
$R --strict >/dev/null 2>&1; rcstrict=$?
check "--strict refuses a broken skill (exit 3)" "$([ "$rcstrict" = 3 ] && echo 1)"


# The container's config carries its own keys; parity must ignore them and still catch a prompt change.
# Restore a clean, published state before the parity checks.
rm -rf "$T/skills/beta" "$T/skills/linked"
mkdir -p "$T/skills/beta"
printf '# beta\n' > "$T/skills/beta/SKILL.md"
python3 -c "import json;p='$T/opencode.json';d=json.load(open(p));d['agent']['one']['description']='d1';json.dump(d,open(p,'w'))"
$R >/dev/null 2>&1

python3 - "$T/opencode.json" "$T/container.json" <<'PYC'
import json, sys
a = json.load(open(sys.argv[1]))
a["providers"]["p"]["settings"]["apiKey"] = "sk-live-DIFFERENT-CONTAINER-KEY-0001"
a["mcp"]["remote"]["headers"]["Authorization"] = "Bearer other_token_value"
json.dump(a, open(sys.argv[2], "w"))
PYC
VD=$(ORCH_ROSTER_CONFIG="$T/container.json" $R --verify 2>&1); rck=$?
check "a container config with different keys still matches" "$([ "$rck" = 0 ] && echo 1)" "$VD"

python3 - "$T/container.json" <<'PYC'
import json, sys
a = json.load(open(sys.argv[1]))
a["agent"]["two"]["prompt"] = "a different behaviour"
json.dump(a, open(sys.argv[1], "w"))
PYC
VD2=$(ORCH_ROSTER_CONFIG="$T/container.json" $R --verify 2>&1); rcdk=$?
check "a different prompt in the container fails verification" "$([ "$rcdk" = 1 ] && echo 1)" "$VD2"

# A grouping directory has no SKILL.md of its own; the skill inside it still counts.
rm -rf "$T/skills/beta"; mkdir -p "$T/skills/cat/child"; printf '# child\n' > "$T/skills/cat/child/SKILL.md"
$R >/dev/null 2>&1
NESTED=$(python3 -c "import json;print(sorted(s['name'] for s in json.load(open('$T/out/roster.json'))['skills']))" 2>/dev/null)
check "nested skills are found, the grouping directory is not a skill" "$(printf '%s' "$NESTED" | grep -c "cat/child")" "$NESTED"


# A prompt is published as text (the container must reconstruct the agent), so it is guarded.
python3 -c "import json;p='$T/opencode.json';d=json.load(open(p));d['agent']['one']['prompt']='read /data/data/com.termux/files/home/secret';json.dump(d,open(p,'w'))"
$R >/dev/null 2>&1; rcpath=$?
check "a prompt naming a private path refuses to publish (exit 4)" "$([ "$rcpath" = 4 ] && echo 1)"

python3 -c "import json;p='$T/opencode.json';d=json.load(open(p));d['agent']['one']['prompt']='use nvapi-ABCDEFGHIJKLMNOPQRSTUV';json.dump(d,open(p,'w'))"
$R >/dev/null 2>&1; rcshape=$?
check "a provider-shaped key in a prompt refuses to publish (exit 4)" "$([ "$rcshape" = 4 ] && echo 1)"

python3 -c "import json;p='$T/opencode.json';d=json.load(open(p));d['agent']['one']['prompt']='use https://internal.example.com/x';json.dump(d,open(p,'w'))"
$R >/dev/null 2>&1; rchost=$?
check "a prompt naming a host refuses to publish (exit 4)" "$([ "$rchost" = 4 ] && echo 1)"

python3 -c "import json;p='$T/opencode.json';d=json.load(open(p));d['agent']['one']['prompt']='be good';json.dump(d,open(p,'w'))"
$R >/dev/null 2>&1
TEXT=$(python3 -c "import json;d=json.load(open('$T/out/roster.json'));print(d['agents'][0]['prompt'], bool(d['agents'][0]['promptSha']))")
check "a clean prompt is published with its hash" "$(printf '%s' "$TEXT" | grep -c 'be good True')"


# Credentials hide under oauth blocks and short values too; the collection follows the key name.
python3 - "$T/opencode.json" <<'PYC'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
d["mcp"]["remote"]["oauth"] = {"clientId": "public", "clientSecret": "oauth-secret-value"}
d["providers"]["p"]["settings"]["token"] = "short6"
json.dump(d, open(p, "w"))
PYC
$R >/dev/null 2>&1
python3 - "$T/opencode.json" <<'PYC'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
d["agent"]["one"]["description"] = "has oauth-secret-value inside"
json.dump(d, open(p, "w"))
PYC
$R >/dev/null 2>&1; rcO=$?
check "an oauth secret echoed into a published field refuses (exit 4)" "$([ "$rcO" = 4 ] && echo 1)"

python3 - "$T/opencode.json" <<'PYC'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
d["agent"]["one"]["description"] = "has short6 inside"
json.dump(d, open(p, "w"))
PYC
$R >/dev/null 2>&1; rcS=$?
check "a six-character credential is still caught (exit 4)" "$([ "$rcS" = 4 ] && echo 1)"

python3 - "$T/opencode.json" <<'PYC'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
d["agent"]["one"]["description"] = "d1"
d["mcp"]["remote"]["url"] = "https://mcp.example.com?token=url-token-value"
json.dump(d, open(p, "w"))
PYC
$R >/dev/null 2>&1; rcU=$?
check "a token in the published URL refuses (exit 4)" "$([ "$rcU" = 4 ] && echo 1)"
python3 - "$T/opencode.json" <<'PYC'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
d["mcp"]["remote"]["url"] = "https://mcp.example.com"
json.dump(d, open(p, "w"))
PYC


# An importable fragment: agents only, no providers, no keys.
$R --emit-config >/dev/null 2>&1
BLOCK=$(python3 -c "import json;d=json.load(open('$T/out/agents.block.json'));print(sorted(d['agent']), 'providers' in d, 'apiKey' in json.dumps(d))" 2>/dev/null)
check "the agent block is importable and carries no provider" "$(printf '%s' "$BLOCK" | grep -c "\['one', 'two'\] False False")"


# Apply merges the roster into a container config and leaves its own providers alone.
cat > "$T/container-target.json" <<'EOT'
{"providers": {"mine": {"settings": {"apiKey": "container-own-key"}}}, "agent": {"mine": {"model": "x", "prompt": "keep"}}}
EOT
$R >/dev/null 2>&1
$R --apply "$T/container-target.json" >/dev/null 2>&1; rcapply=$?
APPLIED=$(python3 -c "import json;d=json.load(open('$T/container-target.json'));print(sorted(d['agent']), 'mine' in d['providers'], d['agent']['mine']['prompt'])" 2>/dev/null)
check "apply merges agents and keeps the container's own config" "$([ "$rcapply" = 0 ] && [ "$APPLIED" = "['mine', 'one', 'two'] True keep" ] && echo 1)" "$APPLIED"
check "apply leaves a backup of the target" "$([ "$(ls "$T"/container-target.json.bak-* 2>/dev/null | wc -l)" -ge 1 ] && echo 1)"


# Parity for the container: compare its config to the roster, without needing the skills tree.
$R --verify-agents "$T/container-target.json" >/dev/null 2>&1; rcvA=$?
check "verify-agents accepts a config just applied" "$([ "$rcvA" = 0 ] && echo 1)"
python3 -c "import json;p='$T/container-target.json';d=json.load(open(p));d['agent']['one']['prompt']='edited';json.dump(d,open(p,'w'))"
$R --verify-agents "$T/container-target.json" >/dev/null 2>&1; rcvB=$?
check "verify-agents fails on an edited prompt (exit 1)" "$([ "$rcvB" = 1 ] && echo 1)"


# A directory target is resolved to its opencode/opencode.json instead of crashing.
mkdir -p "$T/conf/opencode"; cp "$T/container-target.json" "$T/conf/opencode/opencode.json" 2>/dev/null || true
$R --apply "$T/conf" >/dev/null 2>&1; rcDir=$?
check "apply accepts a directory that holds the config" "$([ "$rcDir" = 0 ] && echo 1)"
$R --verify-agents "$T/conf" >/dev/null 2>&1; rcDirV=$?
check "verify-agents accepts the same directory" "$([ "$rcDirV" = 0 ] && echo 1)"

# A model chosen from the app is applied to the container and survives a later publish.
DIG0=$(python3 -c "import json;print(json.load(open('$T/out/roster.json'))['digest'])")
$R --set-model one=p/m2 >/dev/null 2>&1; rcM=$?
MOD=$(python3 -c "import json;print(json.load(open('$T/opencode.json'))['agent']['one']['model'], json.load(open('$T/out/roster.json'))['agents'][0]['model'])")
check "set-model writes the source config and republishes" "$([ "$rcM" = 0 ] && [ "$MOD" = "p/m2 p/m2" ] && echo 1)" "$MOD"
$R --verify >/dev/null 2>&1; rcMV=$?
check "verify passes after set-model" "$([ "$rcMV" = 0 ] && echo 1)"
$R --set-model nope=p/m1 >/dev/null 2>&1; rcMN=$?
check "set-model refuses an unknown agent (exit 2)" "$([ "$rcMN" = 2 ] && echo 1)"
$R --set-model one=notamodel >/dev/null 2>&1; rcMB=$?
check "set-model refuses a model without provider/model (exit 2)" "$([ "$rcMB" = 2 ] && echo 1)"
# A published edit is the container-side path; the override keeps Termux in sync.
$R --set-model one=p/m1 --published >/dev/null 2>&1; rcMP=$?
OVR=$(python3 -c "import json;print(json.load(open('$T/out/models.local.json')).get('one'))" 2>/dev/null)
check "published set-model writes the override" "$([ "$rcMP" = 0 ] && [ "$OVR" = "p/m1" ] && echo 1)" "$OVR"
$R --verify >/dev/null 2>&1; rcMO=$?
check "verify passes with the published override" "$([ "$rcMO" = 0 ] && echo 1)"
$R --apply "$T/container-target.json" >/dev/null 2>&1
$R --verify-agents "$T/container-target.json" >/dev/null 2>&1; rcMA=$?
check "published set-model applies to the container" "$([ "$rcMA" = 0 ] && echo 1)"
$R --set-model one=p/m2 --no-publish >/dev/null 2>&1
MODNP=$(python3 -c "import json;print(json.load(open('$T/opencode.json'))['agent']['one']['model'], json.load(open('$T/out/roster.json'))['agents'][0]['model'])")
check "no-publish leaves the roster unchanged" "$([ "$MODNP" = "p/m2 p/m1" ] && echo 1)" "$MODNP"
# Clean state for any later test.
$R --set-model one=p/m1 >/dev/null 2>&1
rm -rf "$T"
echo "roster tests: $pass passed, $fail failed"
[ "$fail" = 0 ]
