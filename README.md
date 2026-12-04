# SHIEP Knot

Native Android client that knots SHIEP campus network access into one app.

It runs an unmodified [SHIEP-Pipeline](https://github.com/Yan233th/SHIEP-Pipeline)
process on device, attaches a local SOCKS5 data plane, and exposes tunnel
control, session logs, campus shortcuts, and credentials in a small Compose UI.

Not affiliated with SHIEP.

## Requirements

| | |
|--|--|
| OS | Android 14+ (`minSdk` 34) |
| ABI | `arm64-v8a` only |
| License | AGPL-3.0-only |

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
| **SHIEP-Pipeline** | Black-box binary: login, routing, campus tunnel. Password only via `SHIEP_PIPELINE_PASSWORD`. |
| **SOCKS split** | Accepts hev’s SOCKS5; TCP is forwarded to Pipeline; UDP is terminated and sent locally. |
| **hev-socks5-tunnel** | Userspace stack from TUN to SOCKS5. **mapdns** answers DNS with addresses in `100.64.0.0/10` and restores names on CONNECT (required for domain-based Pipeline rules). |
| **UI** | Home (start/stop + shortcuts), Schedule (personal courses, exams and classroom lookup), Logs (session / Pipeline output), Settings (server, user, Keystore-backed password). |

UI conventions for contributors: [docs/DESIGN.md](docs/DESIGN.md).

## Build

Host needs a normal Android SDK/NDK layout. Native pins are in
`native/versions.env` (OpenSSL, Pipeline, hev).

```bash
./tools/build-native.sh
./gradlew :app:assembleRelease -PSHIEP_SIGN_WITH_DEBUG=true
# APK: app/build/outputs/apk/release/app-release.apk
```

Optional: `all_proxy` / `https_proxy` for the host tools if downloads need a proxy.
Unit tests: `./gradlew testDebugUnitTest`.

## Release

Publishing a GitHub Release runs `.github/workflows/release.yml`: one job builds
and tests without signing access, then a short second job signs the APK, verifies
its certificate and native payload, creates a provenance attestation, and
attaches the APK plus its SHA-256 file to that Release.

The public signing identity and verification instructions are in
[`signing/`](signing/). GitHub Actions holds one unencrypted PKCS #8
representation as a repository secret; all persistent local copies remain
password-protected. No Java keystore or extra Base64 wrapper is used.

## Notes

- Pipeline is not modified by this app; treat it as an external process.
- Full-device routing goes through the tunnel while it is up; UDP does not enter Pipeline.
- This repository does not ship campus credentials or a remote config service.

## License

AGPL-3.0-only. See [LICENSE](LICENSE). Third-party source revisions are pinned in
`native/versions.env`.
