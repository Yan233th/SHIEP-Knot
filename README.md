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

Native data plane is integrated on the host side:

- `TunnelService` starts Pipeline → SOCKS split proxy → TUN → hev
- Credentials use Keystore AES-GCM
- Host unit tests cover validation, logs, hev config, and SOCKS split

Runtime VPN behavior still requires a physical ARM64 Android 14+ device.

```bash
./tools/build-native.sh
./gradlew testDebugUnitTest assembleDebug
```

## Product shape (current)

Three peer destinations:

1. **Home** — VPN start/stop, status, campus / official-app shortcuts (placeholders for now)
2. **Logs** — session log surface (placeholder until the service owns a buffer)
3. **Settings** — server, credentials, and essentials (placeholder fields)

## Constraints (high level)

- 100% native Kotlin + Jetpack Compose + Material 3
- Android 14+ (`minSdk` 34), `arm64-v8a` only
- SHIEP-Pipeline remains an unmodified black-box child process
- No WebView for campus links; system browser and package intents only
- No remote config, analytics, or account backend in v1

## License

`AGPL-3.0-only`. Distributed builds will include notices for bundled third-party
and Pipeline revisions when those components are integrated.
