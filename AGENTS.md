# Agent notes for SHIEP Knot

Lightweight native Android client.
Prefer correct, narrow scope over framework fashion.

Apply the [user intent principle](docs/DESIGN.md#user-intent) throughout the app.
For each side effect, identify which request it serves, why it is needed now, and when it should stop.

## Identity

| Item | Value |
|------|--------|
| Display name | SHIEP Knot |
| applicationId / namespace | `io.github.yan233th.shiepknot` |
| License | AGPL-3.0-only |
| Floor | Android 14+ / arm64-v8a |

Do not reintroduce `ec-android` or `io.github.yan233.ecandroid` names.

## Product

Navigation: Home / Schedule / Logs / Settings.

- Home: VPN control + real campus shortcuts (E上电 app; ePay / ehall / jw / energy web).
- Schedule: week view.
- Logs: full-bleed session/Pipeline output.
- Settings: credentials (password in Keystore).

UI rules: [docs/DESIGN.md](docs/DESIGN.md).
English chrome copy.
The academic, electricity and campus card shortcuts use the system WebView with an account-specific profile.
Open the ePay portal via shared IDS sign-in and leave payment codes to the official page.
Other web links open in the system browser.

## Data plane

- Pipeline is an unmodified black-box process (SOCKS5 CONNECT).
  Password only via `SHIEP_PIPELINE_PASSWORD`.
  Do not parse logs as connection truth.
  Do not modify a separate SHIEP-Pipeline checkout if present.
- hev mapdns required: TUN DNS `198.18.0.2`, fake-IP `100.64.0.0/10`.
  Do not use the Wi‑Fi resolver as TUN DNS for the full tunnel.
- SOCKS split: TCP → Pipeline; UDP local direct.
  Keep sessions/workers bounded.
- Pipeline lifetime: `process.waitFor()`, not polling `isAlive`.
  Unexpected exit (not user Stop): FAILED + Toast + teardown.

## Engineering

- Single `:app` module; no Hilt/Room/Retrofit/WorkManager for v1.
- `allowBackup=false`; secrets never in Git, logs, or APK.
- Small purposeful commits.
  Prefer triggers/callbacks/waitFor over polling.
- Host native builds: `tools/` scripts; curl/git use standard proxy env (`all_proxy` / `https_proxy`, etc.) when the caller sets them.

## Device install

After non-trivial app changes, build release and install without waiting to be asked:

- APK: `./gradlew :app:assembleRelease -PSHIEP_SIGN_WITH_DEBUG=true` → `app/build/outputs/apk/release/app-release.apk` (local debug identity).
- Device: any `adb devices` entry in `device` state (prefer an already-connected wireless/TCP transport if listed).
- Flow: `install -r` → force-stop → start MainActivity → confirm process alive.

Skip for pure docs/git/meta, or when no device is connected.

## Release

- `release: published` builds unsigned first, then signs in a separate job.
- Official identity: encrypted offline PKCS #8 master key, one unencrypted PKCS #8 repository secret for the isolated signing job, and the committed X.509 certificate in `signing/`; do not introduce JKS or expose the key to builds.

## Prototype

Architecture reference only (sibling `ec-android` if present, or public `SHIEP-Knot-prototype` / `v0.1.0-prototype`).
Do not copy application source.

On conflict with external notes, this file and the user's latest decisions win.
