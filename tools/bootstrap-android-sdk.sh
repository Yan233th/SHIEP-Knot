#!/usr/bin/env bash
# Install the pinned Android SDK packages under ANDROID_SDK_ROOT.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "$SCRIPT_DIR/lib/common.sh"

require_command curl
require_command java
require_command sha256sum
require_command unzip

readonly MODE="${1:-all}"
[[ "$MODE" == "all" || "$MODE" == "signing" ]] || \
    die "usage: $0 [all|signing]"

readonly SDKMANAGER="$ANDROID_SDK_ROOT/cmdline-tools/$ANDROID_COMMAND_LINE_TOOLS_VERSION/bin/sdkmanager"
readonly ARCHIVE="$SHIEP_KNOT_CACHE_DIR/downloads/commandlinetools-linux-$ANDROID_COMMAND_LINE_TOOLS_BUILD.zip"
readonly URL="https://dl.google.com/android/repository/commandlinetools-linux-${ANDROID_COMMAND_LINE_TOOLS_BUILD}_latest.zip"

accept_licenses() {
    set +o pipefail
    yes | "$SDKMANAGER" --sdk_root="$ANDROID_SDK_ROOT" --licenses >/dev/null
    local sdkmanager_status="${PIPESTATUS[1]}"
    set -o pipefail
    [[ "$sdkmanager_status" -eq 0 ]] || die "failed to accept Android SDK licenses"
}

if [[ ! -x "$SDKMANAGER" ]]; then
    download_verified "$URL" "$ARCHIVE" "$ANDROID_COMMAND_LINE_TOOLS_SHA256"
    temporary_dir="$(mktemp -d)"
    trap 'rm -rf -- "$temporary_dir"' EXIT
    unzip -q "$ARCHIVE" -d "$temporary_dir"
    mkdir -p "$ANDROID_SDK_ROOT/cmdline-tools"
    mv "$temporary_dir/cmdline-tools" \
        "$ANDROID_SDK_ROOT/cmdline-tools/$ANDROID_COMMAND_LINE_TOOLS_VERSION"
    trap - EXIT
    rm -rf -- "$temporary_dir"
fi

log "accepting Android SDK licenses"
accept_licenses

packages=("build-tools;$ANDROID_BUILD_TOOLS_VERSION")
if [[ "$MODE" == "all" ]]; then
    packages+=(
        "platforms;android-$ANDROID_PLATFORM"
        "ndk;$ANDROID_NDK_VERSION"
    )
fi

log "installing pinned Android SDK packages ($MODE)"
"$SDKMANAGER" --sdk_root="$ANDROID_SDK_ROOT" "${packages[@]}"

if [[ "$MODE" == "all" ]]; then
    printf 'sdk.dir=%s\n' "$ANDROID_SDK_ROOT" > "$REPO_ROOT/local.properties"
fi
