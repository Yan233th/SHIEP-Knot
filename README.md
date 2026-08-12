# SHIEP Knot

Unofficial campus access utility for [SHIEP](https://www.shiep.edu.cn/).
Native Android client: VPN tunnel control, session logs, campus shortcuts, and
settings — lightweight, system-native, quiet UI.

| | |
|--|--|
| Package | `io.github.yan233th.shiepknot` |
| Version | `0.1.0-dev` |
| Platform | Android 14+ (`minSdk` 34), **arm64-v8a** only |
| License | **AGPL-3.0-only** |

## What it does

Starts an unmodified **SHIEP-Pipeline** process, fronts it with a local SOCKS5
split (TCP → Pipeline, UDP → direct), and routes device traffic through
**hev-socks5-tunnel** (including **mapdns** so domain whitelist rules still match).

Three destinations:

1. **Home** — start/stop, status, shortcuts  
   - **E上电** (`cn.edu.shiep.iportal`)  
   - **一站式办事大厅** → `https://ehall.shiep.edu.cn/`  
   - **教学管理信息系统** → `https://jw.shiep.edu.cn/`  
   - **能源管理平台** → `http://10.50.2.206/`  
2. **Logs** — full-bleed terminal view of session + Pipeline output (in-memory,
   ANSI colors, bounded buffer)  
3. **Settings** — VPN server / username; password in Android Keystore (AES-GCM)

Web shortcuts open with the system `ACTION_VIEW` intent (default browser).
Campus app shortcuts launch by package name.

## Status

Data plane and UI are integrated and have been exercised on physical ARM64
Android 14+ hardware (including mapdns resolve to `100.64.0.0/10` and campus
HTTPS for jw / pan / ehall-class hosts).

Still pre-release:

- version is `0.1.0-dev`
- installable **release** APK is minified but currently signed with the **debug**
  keystore until an upload key exists
- no public GitHub Release automation yet

## Design language

UI rules live in **[docs/DESIGN.md](docs/DESIGN.md)** (stroke-first chrome,
Material You + teal seed fallback, English chrome copy, log density). Prefer that
file over screenshots when changing UI.

## Build

```bash
# Native bits (Pipeline, hev, OpenSSL) — see tools/ and native/versions.env
./tools/build-native.sh

# Host tests + installable release APK (preferred for device pushes)
./gradlew testDebugUnitTest assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

Debug builds work too (`assembleDebug`) but are much larger.

## Constraints

- 100% native Kotlin + Jetpack Compose + Material 3
- Pipeline remains an unmodified black-box child process
- No WebView for campus links
- No remote config, analytics, or account backend in v1
- Not affiliated with SHIEP; unofficial utility only

## Prototype

Architecture was first proven in a separate prototype
([SHIEP-Knot-prototype](https://github.com/Yan233th/SHIEP-Knot-prototype),
`v0.1.0-prototype`). That tree is a frozen record. This repository uses a new
history and package identity and does not merge or copy prototype application
source.

## License

`AGPL-3.0-only`. Bundled third-party notices and Pipeline revision pins are
tracked under `third_party/` / `native/versions.env` as those components ship.
