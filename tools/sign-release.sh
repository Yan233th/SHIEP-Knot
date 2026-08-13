#!/usr/bin/env bash
# Sign one aligned release APK with the official PKCS #8 key.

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
private_key="$ANDROID_SIGNING_PRIVATE_KEY"
unset ANDROID_SIGNING_PRIVATE_KEY

[[ -f "$INPUT_APK" ]] || die "unsigned APK not found: $INPUT_APK"
[[ -f "$CERTIFICATE" ]] || die "signing certificate not found: $CERTIFICATE"
[[ -x "$BUILD_TOOLS/apksigner" && -x "$BUILD_TOOLS/zipalign" ]] || \
    die "build-tools $ANDROID_BUILD_TOOLS_VERSION missing; run tools/bootstrap-android-sdk.sh signing"
require_command openssl
require_command sha256sum
require_command unzip

input_name="${INPUT_APK##*/}"
[[ "$input_name" == *-unsigned.apk ]] || \
    die "input name must end with -unsigned.apk"
readonly OUTPUT_APK="$OUTPUT_DIR/${input_name%-unsigned.apk}.apk"

umask 077
temporary_dir="$(mktemp -d)"
trap 'rm -rf -- "$temporary_dir"' EXIT

[[ "$private_key" == "-----BEGIN PRIVATE KEY-----"$'\n'* ]] || \
    die "signing key is not an unencrypted PKCS #8 PEM"
key_without_trailing_newlines="${private_key%$'\n'}"
[[ "$key_without_trailing_newlines" == *$'\n'"-----END PRIVATE KEY-----" ]] || \
    die "signing key has an invalid PEM footer"
unset key_without_trailing_newlines

# apksigner accepts an unencrypted PKCS #8 key in DER form. Keep only that
# short-lived DER file on disk; the PEM flows directly from the environment.
printf '%s\n' "$private_key" | openssl pkcs8 \
    -topk8 \
    -nocrypt \
    -outform DER \
    -out "$temporary_dir/private-key.pk8"
unset private_key

private_public_sha="$(
    openssl pkey \
        -inform DER \
        -in "$temporary_dir/private-key.pk8" \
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
