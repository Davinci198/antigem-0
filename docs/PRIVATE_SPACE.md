# Private Space — what it is upstream, and what porting it costs

Researched read-only against `SantoshKurmi/antigem@be5b1f4` (branch `standalone`), the
upstream this fork comes from. The short version: **"Private Space" there is a credential
vault for the human, not a hidden-chat mode**, and it is deliberately unreachable by any
agent. Porting it is a self-contained feature; adding privacy to chats is a different job.

## What it is (verified upstream)

An encrypted store for logins, API keys, notes, SSH keys, servers, cards, Wi-Fi and
TOTP seeds, unlocked by the user:

- **Storage outside every agent-visible path**: `noBackupFilesDir/private_space/space.json`
  (ciphertext), `.prev` (atomic-write fallback), `device.json` (per-device key wrappers).
  Not under `files/usr`, not under the shared workspace, not reachable from the container.
- **Crypto**: Argon2id (64 MiB, 3 passes, parameters stored and capped) over a space key;
  AES-256-GCM with per-part AAD `antigem.privatespace/v1/<part>/<spaceId>`, so ciphertext
  cannot be swapped between files; a 160-bit recovery key wraps the space key via HKDF.
- **Hardware lock**: Android Keystore fingerprint key usable only right after a real
  `BiometricPrompt` touch and invalidated when a new fingerprint is enrolled; a PIN key
  with 5 attempts enforced by the Keystore on Android 12+.
- **Lifecycle**: auto-lock after leaving the page/app (0-3600 s), lock on screen-off,
  clipboard wipe after 15-120 s, master password re-demand every 1-30 days, decrypted
  items wiped from memory on lock.
- **No agent surface**: no MCP route, no bridge endpoint, no chat context, no search hook.
  Upstream also guards the automation tools: while the page is open, phone-control tools
  refuse to run (`AndroidAutomation.kt:225`).

## The ambiguity that has to be settled first

"Vreau private space" can mean two different things, and they cost very differently:

| Reading | What it needs | Cost |
| --- | --- | --- |
| **The upstream vault** (passwords, keys, notes) | port ~5.0k lines (data + UI), BouncyCastle, biometric/NULL guards | large, but self-contained and known-good |
| **Private chats** (hide conversations from the list/agents) | a second session store, a lock on it, and a rule for every place that lists sessions (chat drawer, DSH page, journal, imports) | different feature, not in upstream |

This document plans the **vault**, because that is what upstream has and what the request
points at. Private chats are listed at the end as a separate decision.

## Porting map for this fork (`com.example.gemini`)

1. **Data layer, copy as-is with a package rename** (`ai.antigem.data.privatespace` →
   `com.example.gemini.data.privatespace`): `PrivateSpace.kt`, `SpaceModel.kt`,
   `SpaceCrypto.kt`, `SpaceHardwareKeys.kt`, `SpaceTools.kt` (TOTP RFC 6238, password
   rules). Imports are Android/JDK/BouncyCastle only — no upstream-only helper.
2. **Dependency**: `org.bouncycastle:bcprov-jdk18on:1.78.1` (+~4 MB APK).
3. **Manifest**: `USE_BIOMETRIC` (one line); no activity, no provider, no service —
   it is a Compose screen.
4. **Wiring in this fork**: `AppViewMode` gains `PRIVATE_SPACE`; `MainActivity` renders
   `PrivateSpaceScreen` for it, exactly as `DSH_WEB` is rendered today; the switcher
   (`ui/components/...`) gains the shield entry; the page overview shows its lock state.
5. **Strings**: the fork has `values`/`values-ro` only, so the vault's ~269 UI strings are
   added as a `PrivSpaceStrings.kt` object (English + Romanian) rather than porting
   upstream's 9,185-key `en.json` pipeline. That keeps the vault reviewable and does not
   block on the i18n migration in `docs/I18N_PLAN.md`.
6. **Tests**: port `PrivateSpaceCryptoTest` (RFC 9106 Argon2id vector, merge, PIN/password
   rules); it runs on the JVM and is the only thing that proves the crypto still agrees
   with upstream after the rename.

## Risks, in order

- **`targetSdk 28`**: the Keystore PIN-tries guarantee and some biometric behaviour are
  Android 12+ features. On 28 the app must fall back to "master password only" and say so;
  the PIN is not a hardware limiter there.
  **Decision (2026-12-01, tested on device):** unlimited PIN attempts are accepted, because
  being able to keep trying is how the owner recovers a PIN they mistyped. The honest trade
  is written down rather than hidden: a PIN of 4-6 digits can be ground down by someone
  holding the unlocked phone, while the data itself still needs the master password or the
  recovery key. If that trade ever stops being acceptable, the fix is a software counter in
  `device.json` with backoff, not a change to the crypto.
- **Argon2id 64 MiB on a phone**: the first unlock on this device may take seconds and
  needs free RAM; cap the cost the file asks for and test on the emulator.
- **+4 MB** for BouncyCastle on every build variant.
- **Backup format**: `.agspace` must stay compatible with upstream, or a backup taken on
  one app cannot be restored on the other.
- **Honest limit**: the proot terminal runs with the app's UID, so it can copy
  `space.json` — but only ciphertext. That is acceptable and must be written in the UI,
  not implied.

## Step plan

1. Copy the data package + rename + port the crypto test; make the test green in CI.
2. Add `AppViewMode.PRIVATE_SPACE` with an empty screen that only calls `PrivateSpace.init`.
3. Copy the UI package (5 files) with the string object from step 5 above.
4. Wire the switcher and the page overview; guard `AndroidAutomation` the same way.
5. Add the backup import/export (`.agspace`) and one round-trip test.
6. Document it in `docs/` and in the app's settings entry.

## If "private chats" is what was meant

That is a separate design: a locked second session store plus a rule that hides it from the
chat drawer, the DSH page's sidebar, `antigem_session_journal`, and every import path.
Upstream has nothing to copy there, and the DSH page's session list lives inside the
harness, so hiding it means filtering the guest's session directory per launch — a
different document.
