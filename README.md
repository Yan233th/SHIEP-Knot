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

UI shell, credential storage, and `TunnelService` lifecycle are in place.
Start currently fails honestly until native Pipeline/hev binaries are packaged
and the data-plane path is finished. Host unit tests cover validation, logs,
hev config, and SOCKS split behavior.

```bash
./gradlew testDebugUnitTest assembleDebug
# after native tools are ready:
./tools/build-native.sh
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
