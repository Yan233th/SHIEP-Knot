#!/usr/bin/env bash
# Build and align an unsigned arm64 release APK. This script never reads a key.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "$SCRIPT_DIR/lib/common.sh"

readonly GRADLE_BIN="${GRADLE_BIN:-$REPO_ROOT/gradlew}"
readonly BUILD_TOOLS="$ANDROID_SDK_ROOT/build-tools/$ANDROID_BUILD_TOOLS_VERSION"

: "${SHIEP_VERSION_NAME:?set SHIEP_VERSION_NAME}"
: "${SHIEP_VERSION_CODE:?set SHIEP_VERSION_CODE}"

[[ "$SHIEP_VERSION_NAME" =~ ^[0-9A-Za-z][0-9A-Za-z._-]*$ ]] || \
    die "SHIEP_VERSION_NAME contains unsafe characters"
[[ "$SHIEP_VERSION_CODE" =~ ^[1-9][0-9]*$ ]] || \
    die "SHIEP_VERSION_CODE must be a positive integer"
[[ -x "$GRADLE_BIN" ]] || die "Gradle executable not found: $GRADLE_BIN"
[[ -x "$BUILD_TOOLS/zipalign" ]] || \
    die "build-tools $ANDROID_BUILD_TOOLS_VERSION missing; run tools/bootstrap-android-sdk.sh"

if [[ ! -f "$REPO_ROOT/local.properties" ]]; then
    printf 'sdk.dir=%s\n' "$ANDROID_SDK_ROOT" > "$REPO_ROOT/local.properties"
fi

log "building native arm64 artifacts"
"$SCRIPT_DIR/build-native.sh"

log "testing and assembling unsigned release $SHIEP_VERSION_NAME ($SHIEP_VERSION_CODE)"
"$GRADLE_BIN" --no-daemon \
    -PSHIEP_VERSION_NAME="$SHIEP_VERSION_NAME" \
    -PSHIEP_VERSION_CODE="$SHIEP_VERSION_CODE" \
    testDebugUnitTest :app:assembleRelease

readonly UNSIGNED_APK="$REPO_ROOT/app/build/outputs/apk/release/app-release-unsigned.apk"
readonly RELEASE_DIR="$REPO_ROOT/dist"
readonly ALIGNED_APK="$RELEASE_DIR/SHIEP-Knot-$SHIEP_VERSION_NAME-arm64-v8a-unsigned.apk"

[[ -f "$UNSIGNED_APK" ]] || die "unsigned release APK was not produced: $UNSIGNED_APK"
mkdir -p "$RELEASE_DIR"
"$BUILD_TOOLS/zipalign" -f -P 16 4 "$UNSIGNED_APK" "$ALIGNED_APK"
"$BUILD_TOOLS/zipalign" -c -P 16 4 "$ALIGNED_APK" >/dev/null

# Packaged native libraries must be byte-identical to this build's outputs.
for native_name in libhev-socks5-tunnel.so libshiep_pipeline.so; do
    packaged="$(unzip -p "$ALIGNED_APK" "lib/arm64-v8a/$native_name" | sha256sum | awk '{print $1}')"
    source_sha="$(sha256_file "$REPO_ROOT/native/out/arm64-v8a/$native_name")"
    [[ "$packaged" == "$source_sha" ]] || \
        die "APK native bytes differ from native/out: $native_name"
done

log "aligned unsigned release ready: $ALIGNED_APK"
