# `@local/dsh-full-persistent-preset`

An agent preset for DeepSeek Harness: the **Full** composition plus a **persistent bash shell**.

## What it adds over Full

Full already has the agent loop, tools (bash, fs, web, todo, subagents, workflows, skills, goals, plan mode,
compaction) and the plugin manager. This preset adds, from the *minimal* preset, one isolated group:

```yaml
- id: persistent-shell
  name: cordis:group
  group: true
  isolate: { terminals: true }
  config:
    - id: pty                 name: '@deepseek-ai/dsh-terminal'
    - id: terminal-bash       name: '@deepseek-ai/dsh-terminal-bash'      # timeoutMs: 300000
    - id: persistent-bash     name: '@deepseek-ai/dsh-tool-bash-persistent'  # timeoutMs: 300000
```

The point is the *persistent* bash tool: state (cwd, exported variables, background jobs) survives between calls,
which the stateless `bash` tool in Full cannot do. Windows rows are present but disabled through
`!!js process.platform`, so the same YAML works on the phone.

Preset id `full-persistent`, name **Full Persistent**, order 5.

## Why it lives here

The app ships it in its assets and copies it into the web profile (`profiles/web/node_modules/@local/…`), then adds
the name to `dsh.profile.bundles` the first time. See `DshPluginInstaller` — the file in this directory is the only
copy, so a harness can also install it by hand:

```bash
dsh plugin add /path/to/dsh-plugins/dsh-full-persistent-preset
```

## Requirements

DSH 0.2.2-rc.5 or newer: `dsh-tool-bash-persistent`, `dsh-terminal`, `dsh-terminal-bash` and
`dsh-agent-preset-registry` all ship with that release. The preset mounts only in a profile that brings the preset
registry (the web profile); the sdk profile has no picker and would leave the row waiting.

Origin: copied from the original AntiGem app (`@local/dsh-full-persistent-preset` 1.0.0, 2026-12-08), files
byte-identical (`sha256` `2e0c1e3d…` for `cordis.patch.yml`, `1fb47f1b…` for `package.json`).
