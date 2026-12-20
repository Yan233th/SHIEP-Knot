# SHIEP Knot

An unofficial Android app for Shanghai University of Electric Power (SHIEP).
Connect to the campus VPN, open campus services, and view your weekly timetable.

## Requirements

| | |
|--|--|
| OS | Android 14+ (`minSdk` 34) |
| ABI | `arm64-v8a` only |
| License | AGPL-3.0-only |

## School account

Save your school username and password in Settings for campus sign-in and timetable sync.
The VPN uses [SHIEP’s default server](https://metc.shiep.edu.cn/2e/c6/c4582a208582/page.htm) (`vpn.shiep.edu.cn`).
Clear a custom address and save to restore the default.
Clearing a draft keeps the saved password. To forget it, tap **×** beside **Password (saved)**, then **Save**.
Clearing the username also clears its password.
Neither action deletes schedules or signs you out of websites.
Settings → Local data lets you remove the current account with its data, or delete saved semesters, campus downloads or browser data separately.

## Schedule

Choose a week and open **Sync** to see what’s saved on this device.
Tap **Courses** or **Exams** to import just that part of the semester from the academic system.
**Sync all** refreshes the calendar, classroom schedules, courses and exams for the selected week’s term.
If a source fails, Knot keeps its previous data and updates the others where possible.
Off campus, connect the VPN before importing.

The academic calendar and classroom schedules can be refreshed separately without signing in.
Tap an empty cell to find free classrooms for that period. Knot downloads missing data on demand.

The app source lives on `main`.
GitHub Pages serves the university's public academic calendars and classroom schedules from `gh-pages`, so new semesters can be added independently of APK releases.
See the [campus data README](https://github.com/Yan233th/SHIEP-Knot/blob/gh-pages/README.md).

## Architecture

```text
Apps / system traffic
        │
        ▼
   VpnService TUN
        │
        ▼
 hev-socks5-tunnel  ── mapdns (fake-IP) so SOCKS CONNECT keeps hostnames
        │
        ▼
 local SOCKS5 split
   ├─ TCP CONNECT  → SHIEP-Pipeline (campus path / whitelist)
   └─ UDP ASSOCIATE → direct on the device
```

| Piece | Role |
|-------|------|
| [**SHIEP-Pipeline**](https://github.com/Yan233th/SHIEP-Pipeline) | Black-box binary: login, routing, campus tunnel. Password only via `SHIEP_PIPELINE_PASSWORD`. |
| **SOCKS split** | Accepts hev’s SOCKS5; TCP is forwarded to Pipeline; UDP is terminated and sent locally. |
| **hev-socks5-tunnel** | Userspace stack from TUN to SOCKS5. **mapdns** answers DNS with addresses in `100.64.0.0/10` and restores names on CONNECT (required for domain-based Pipeline rules). |
| **UI** | Home (start/stop + shortcuts), Schedule (personal courses, exams and classroom lookup), Logs (session / Pipeline output), Settings (server, user, Keystore-backed password). |

See [Pipeline readiness and local transport](docs/PIPELINE.md) for VPN startup and proposed Unix socket support, [Campus sign-in](docs/CAMPUS-SIGN-IN.md) for how Schedule and WebView handle sessions, and [Design](docs/DESIGN.md) for UI conventions.

## Build

The build uses the Android SDK/NDK and the Rust toolchain in `rust-toolchain.toml`.
`native/versions.env` pins the Android tools, Pipeline, and hev.

```bash
./tools/build-native.sh
./gradlew :app:assembleRelease -PSHIEP_SIGN_WITH_DEBUG=true
# APK: app/build/outputs/apk/release/app-release.apk
```

Optional: `all_proxy` / `https_proxy` for the host tools if downloads need a proxy.
Unit tests: `./gradlew testDebugUnitTest`.

## Release

Publishing a GitHub Release runs `.github/workflows/release.yml`: one job builds and tests without signing access, then a short second job signs the APK, verifies its certificate and native payload, creates a provenance attestation, and attaches the APK plus its SHA-256 file to that Release.

The public signing identity and verification instructions are in [`signing/`](signing/).
GitHub Actions holds one unencrypted PKCS #8 representation as a repository secret; all persistent local copies remain password-protected.
No Java keystore or extra Base64 wrapper is used.

## Notes

- Pipeline is not modified by this app; treat it as an external process.
- Full-device routing goes through the tunnel while it is up; UDP does not enter Pipeline.
- This repository does not ship campus credentials or a remote config service.

## License

AGPL-3.0-only.
See [LICENSE](LICENSE).
Third-party source revisions are pinned in `native/versions.env`.
