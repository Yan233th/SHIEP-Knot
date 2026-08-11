# SHIEP Knot

Unofficial campus access utility for SHIEP. Native Android client: one-tap VPN
control, campus shortcuts, and settings — lightweight, system-native, quiet UI.

This is the **formal product repository**. Architecture and device feasibility
were proven by a separate prototype:

- [SHIEP-Knot-prototype](https://github.com/Yan233th/SHIEP-Knot-prototype)
  (`v0.1.0-prototype`)

That prototype is a frozen record. This project uses a new Git history, package
identity, and implementation. It does not merge prototype history or copy its
application source.

## Status

Native data plane is integrated:

- `TunnelService` starts Pipeline → SOCKS split proxy → TUN → hev
- Credentials use Keystore AES-GCM
- Host unit tests cover validation, logs, hev config, SOCKS split, and ANSI log parsing

Runtime VPN has been exercised on physical ARM64 Android 14+ hardware.

```bash
./tools/build-native.sh
./gradlew testDebugUnitTest assembleDebug
```

## Product shape (current)

Three peer destinations:

1. **Home** — VPN start/stop, status, shortcut grid (campus / official apps still placeholders)
2. **Logs** — session output (in-memory buffer; ANSI colors when Pipeline emits them)
3. **Settings** — server, credentials, essentials

## Design language

UI structure and visual rules are documented in **[docs/DESIGN.md](docs/DESIGN.md)**
(stroke-first chrome, Material You dynamic color with teal seed fallback, English
copy, log density). Prefer that file over inferring style from screenshots alone.

## Constraints (high level)

- 100% native Kotlin + Jetpack Compose + Material 3
- Android 14+ (`minSdk` 34), `arm64-v8a` only
- SHIEP-Pipeline remains an unmodified black-box child process
- No WebView for campus links; system browser and package intents only
- No remote config, analytics, or account backend in v1

## License

`AGPL-3.0-only`. Distributed builds will include notices for bundled third-party
and Pipeline revisions when those components are integrated.
