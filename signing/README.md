# APK signing identity

`shiep-knot-release-cert.pem` is the public X.509 certificate for official
SHIEP Knot APKs. It is intentionally committed: the certificate identifies the
signer but cannot create a valid signature.

| Field | Value |
|---|---|
| Subject | `CN=SHIEP Knot, O=Yan233th` |
| Public key | RSA 3072-bit |
| Certificate signature | SHA-256 with RSA |
| Validity | 2026-08-12 20:46:30 UTC to 2056-08-12 20:46:30 UTC |
| Certificate SHA-256 | `C8:46:38:13:5A:40:CB:6F:B7:74:62:3D:9E:92:05:D0:B2:0E:EF:75:E1:AC:50:66:8E:10:66:68:E2:4D:87:BD` |

Inspect the certificate:

```bash
openssl x509 -in signing/shiep-knot-release-cert.pem \
  -noout -subject -issuer -serial -dates -fingerprint -sha256
```

Verify a released APK and compare its certificate digest with the value above:

```bash
apksigner verify --verbose --print-certs SHIEP-Knot-*.apk
```

The corresponding private key is an encrypted PKCS #8 PEM file protected with
PBKDF2-HMAC-SHA256 (600,000 iterations) and AES-256-CBC. It must never enter
Git. Keep at least two tested offline backups, with the encrypted key and its
passphrase stored separately. Losing either permanently ends the ability to
publish upgrades under the current Android application ID.

GitHub Actions uses exactly two `release` environment secrets:

- `ANDROID_SIGNING_PRIVATE_KEY`: the complete encrypted PKCS #8 PEM text.
- `ANDROID_SIGNING_KEY_PASSWORD`: the passphrase that decrypts that private key.

PEM already carries binary data as Base64 text, so no additional Base64 layer
or Java keystore is used. The build job has neither secret; only the isolated
signing job receives them.

Create a GitHub Actions environment named `release` and restrict its deployment
branches/tags to protected tags matching `v*`. Store the two secrets there, not
as unrestricted repository secrets. Protect `main` and the `v*` tag namespace;
the signing job executes trusted code from the workflow commit, never scripts
from the release tag being signed.

This workflow adds assets after the Release is published, so GitHub's
**Immutable Releases** option must remain disabled for this repository.
