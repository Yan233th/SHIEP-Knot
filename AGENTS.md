# Agent notes for SHIEP Knot

## Philosophy

Lightweight, fully native, quiet and modern UI. Prefer correct, narrow scope
over framework fashion. Prototype trade-offs that match this philosophy stay
unless the user explicitly reopens them.

## Design language

**Canonical doc:** [docs/DESIGN.md](docs/DESIGN.md)

When changing shell or theme code, follow that file: stroke-first element
expression, Material You dynamic color with teal seed fallback, English UI
copy, dense mono logs. Do not reduce design work to a palette swap.

## Identity

| Item | Value |
|------|--------|
| Display name | SHIEP Knot |
| applicationId | `io.github.yan233th.shiepknot` |
| namespace | `io.github.yan233th.shiepknot` |
| License | AGPL-3.0-only |
| Floor | Android 14+ / arm64-v8a |

Do not reintroduce `ec-android` or `io.github.yan233.ecandroid` names.

## Navigation (user decision)

```text
Home    Logs    Settings
```

- **Home**: VPN control + shortcut grid (official apps / campus links). Placeholders OK until content is ready.
- **Logs**: dedicated log page (not buried only on Home).
- **Settings**: credentials and essentials.

This intentionally differs from an earlier handoff draft that used
Connection / Campus / Settings with logs on the connection page.

## Prototype

Reference only:

- Local checkout if present (often a sibling directory, e.g. `ec-android`)
- Public: `SHIEP-Knot-prototype` tag `v0.1.0-prototype`

Read architecture and validation outcomes. **Do not copy application source.**
Rewrite UI, state ownership, and packaging under this identity.

## Pipeline

- Unmodified independent process; SOCKS5 CONNECT boundary.
- Password via `SHIEP_PIPELINE_PASSWORD` only (never argv in normal path).
- Do not parse logs as connection truth.
- Do not modify the separate SHIEP-Pipeline repository (sibling checkout if present).

## Data plane (do not drop)

- hev-socks5-tunnel must enable **mapdns** (`HevConfig`): TUN DNS = `198.18.0.2`,
  fake-IP pool `100.64.0.0/10`. This restores hostnames on SOCKS CONNECT so
  Pipeline domain whitelist works (same as the working prototype).
- Do not point TUN DNS at the Wi‑Fi/cellular resolver for the full tunnel;
  that resolves real IPs before hev and breaks domain-based routing.
- UDP still terminates in the app SOCKS split (not Pipeline); only TCP CONNECT
  reaches Pipeline.
- `SocksSplitProxy` keeps **bounded** sessions/workers (prototype-style). Do not
  switch back to an unbounded cached pool under full-tunnel load.

## Engineering

- Single `:app` module until a real compile boundary appears.
- No Hilt, Room, Retrofit, WorkManager, WebView, multi-module Clean Architecture for v1.
- `allowBackup=false`; secrets never in Git, logs, or APK assets.
- Git author: use the machine default; do not invent a noreply identity unless asked.
- Prefer small, purposeful commits.
- Prefer triggers/callbacks/`waitFor` over polling (e.g. Pipeline lifetime is
  `process.waitFor()`, not `isAlive` + sleep).

## Device install (user decision)

After **any non-trivial change** that affects the running app (UI, VPN, theme,
logs, packaging), **automatically** build **release** and install to the
connected adb device — do not wait for the user to ask.

- APK: `:app:assembleRelease` → `app/build/outputs/apk/release/app-release.apk`
  (smaller than debug; preferred for upload).
- Device: any entry from `adb devices` in `device` state. Prefer an already
  connected wireless/TCP endpoint if one is listed; otherwise the first device.
  (Some setups port-forward adb as `127.0.0.1:<port>` — use whatever `adb`
  actually shows, do not hardcode a machine-specific host path.)
- Flow: `install -r` → force-stop → start `MainActivity` → confirm process alive
  (and check logcat for FATAL if install is for a crash-related fix).
- Skip only for pure docs/git/meta edits with no APK impact, or when no device
  is connected (then say so briefly).

## Handoff document

Broader formal constraints may live in an external `SHIEP-Knot-HANDOFF.md`
beside this workspace if the user keeps one. Where they conflict, **this
repository's AGENTS.md and the user's latest decisions win**.
