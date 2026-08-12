#!/usr/bin/env bash
# Sign one aligned release APK with the official encrypted PKCS #8 key.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "$SCRIPT_DIR/lib/common.sh"

[[ "$#" -eq 2 ]] || die "usage: $0 ALIGNED_UNSIGNED_APK OUTPUT_DIR"
readonly INPUT_APK="$1"
readonly OUTPUT_DIR="$2"
readonly BUILD_TOOLS="$ANDROID_SDK_ROOT/build-tools/$ANDROID_BUILD_TOOLS_VERSION"
readonly CERTIFICATE="$REPO_ROOT/signing/shiep-knot-release-cert.pem"

: "${ANDROID_SIGNING_PRIVATE_KEY:?set ANDROID_SIGNING_PRIVATE_KEY}"
: "${ANDROID_SIGNING_KEY_PASSWORD:?set ANDROID_SIGNING_KEY_PASSWORD}"

[[ -f "$INPUT_APK" ]] || die "unsigned APK not found: $INPUT_APK"
[[ -f "$CERTIFICATE" ]] || die "signing certificate not found: $CERTIFICATE"
[[ -x "$BUILD_TOOLS/apksigner" && -x "$BUILD_TOOLS/zipalign" ]] || \
    die "build-tools $ANDROID_BUILD_TOOLS_VERSION missing; run tools/bootstrap-android-sdk.sh signing"
require_command base64
require_command openssl
require_command sha256sum
require_command unzip

input_name="${INPUT_APK##*/}"
[[ "$input_name" == *-unsigned.apk ]] || \
    die "input name must end with -unsigned.apk"
readonly OUTPUT_APK="$OUTPUT_DIR/${input_name%-unsigned.apk}.apk"

temporary_dir="$(mktemp -d)"
trap 'rm -rf -- "$temporary_dir"' EXIT
umask 077
printf '%s\n' "$ANDROID_SIGNING_PRIVATE_KEY" > "$temporary_dir/private-key.pem"
printf '%s' "$ANDROID_SIGNING_KEY_PASSWORD" > "$temporary_dir/private-key-password.txt"
unset ANDROID_SIGNING_PRIVATE_KEY ANDROID_SIGNING_KEY_PASSWORD

[[ "$(head -n 1 "$temporary_dir/private-key.pem")" == "-----BEGIN ENCRYPTED PRIVATE KEY-----" ]] || \
    die "signing key is not an encrypted PKCS #8 PEM"
[[ "$(tail -n 1 "$temporary_dir/private-key.pem")" == "-----END ENCRYPTED PRIVATE KEY-----" ]] || \
    die "signing key has an invalid PEM footer"

# apksigner accepts encrypted PKCS #8 as DER. PEM is that same DER object with
# a standard Base64 armor, so this conversion does not decrypt the private key.
sed '/^-----/d' "$temporary_dir/private-key.pem" | \
    base64 --decode > "$temporary_dir/private-key.pk8"

private_public_sha="$(
    openssl pkey \
        -inform DER \
        -in "$temporary_dir/private-key.pk8" \
        -passin "file:$temporary_dir/private-key-password.txt" \
        -pubout -outform DER 2>/dev/null | sha256sum | awk '{print $1}'
)"
certificate_public_sha="$(
    openssl x509 -in "$CERTIFICATE" -pubkey -noout | \
        openssl pkey -pubin -outform DER 2>/dev/null | sha256sum | awk '{print $1}'
)"
[[ "$private_public_sha" == "$certificate_public_sha" ]] || \
    die "private key does not match the committed signing certificate"

mkdir -p "$OUTPUT_DIR"
"$BUILD_TOOLS/apksigner" sign \
    --key "$temporary_dir/private-key.pk8" \
    --key-pass "file:$temporary_dir/private-key-password.txt" \
    --cert "$CERTIFICATE" \
    --v1-signing-enabled false \
    --v4-signing-enabled false \
    --debuggable-apk-permitted false \
    --out "$OUTPUT_APK" \
    "$INPUT_APK"

verify_output="$("$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$OUTPUT_APK")"
printf '%s\n' "$verify_output"
"$BUILD_TOOLS/zipalign" -c -P 16 4 "$OUTPUT_APK" >/dev/null

expected_cert_sha="$(openssl x509 -in "$CERTIFICATE" -outform DER | sha256sum | awk '{print $1}')"
actual_cert_sha="$(
    printf '%s\n' "$verify_output" | \
        awk -F ': ' '/Signer #1 certificate SHA-256 digest:/ {print $2; exit}'
)"
[[ "$actual_cert_sha" == "$expected_cert_sha" ]] || \
    die "signed APK certificate does not match the committed certificate"

for native_name in libhev-socks5-tunnel.so libshiep_pipeline.so; do
    before="$(unzip -p "$INPUT_APK" "lib/arm64-v8a/$native_name" | sha256sum | awk '{print $1}')"
    after="$(unzip -p "$OUTPUT_APK" "lib/arm64-v8a/$native_name" | sha256sum | awk '{print $1}')"
    [[ "$before" == "$after" ]] || die "signing changed native bytes: $native_name"
done

(
    cd "$OUTPUT_DIR"
    sha256sum "${OUTPUT_APK##*/}" > "${OUTPUT_APK##*/}.sha256"
)
log "signed release ready: $OUTPUT_APK"
