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

The offline master private key is an encrypted PKCS #8 PEM protected with
PBKDF2-HMAC-SHA256 (600,000 iterations) and AES-256-CBC. It must never enter
Git. Keep at least two tested offline backups, with the encrypted key and its
passphrase stored separately. Losing either permanently ends the ability to
publish upgrades under the current Android application ID.

GitHub Actions uses exactly one repository secret:

- `ANDROID_SIGNING_PRIVATE_KEY`: the complete unencrypted PKCS #8 PEM text,
  including the `BEGIN PRIVATE KEY` and `END PRIVATE KEY` lines.

This is the same RSA private key as the encrypted offline master, not another
signing identity. Giving one CI job an encrypted key and its password would not
create a second security boundary, so GitHub stores only the representation CI
can actually use. GitHub encrypts the secret at rest; the signing job converts
it directly into a private temporary DER file and removes that file on exit.
The unsigned build job never receives or references it.

PEM already carries binary data as Base64 text, so no additional Base64 layer
or Java keystore is used. Export a temporary CI representation from the
encrypted offline key:

```bash
plain_key="$(mktemp /tmp/shiep-knot-release-private-key.XXXXXX.pem)"
openssl pkcs8 \
  -in /path/to/encrypted-private-key.pem \
  -passin file:/path/to/separate-passphrase.txt \
  -topk8 -nocrypt \
  -out "$plain_key"
printf '%s\n' "$plain_key"
```

`mktemp` creates the file with mode `0600`. This file is intentionally
short-lived; it is not a second signing identity.

In the repository's GitHub web interface:

1. Open **Settings → Secrets and variables → Actions → Secrets**.
2. Create the repository secret `ANDROID_SIGNING_PRIVATE_KEY`, paste the
   temporary file's complete contents into the secret field, and save it.
   GitHub Secrets accept text; there is no file-upload field.
3. Delete the temporary plaintext file immediately after saving the secret:

   ```bash
   rm -- "$plain_key"
   unset plain_key
   ```

The signing job executes trusted code from the workflow commit, never scripts
from the release tag being signed. This repository deliberately uses a
repository secret: only owner-approved workflow changes are pushed, and an
otherwise unprotected Environment would not add a security boundary.

After deletion, only the password-protected offline key remains on the local
filesystem. Do not delete it or its separately stored passphrase.

This workflow adds assets after the Release is published, so GitHub's
**Immutable Releases** option must remain disabled for this repository.
