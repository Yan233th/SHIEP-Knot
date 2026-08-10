#!/usr/bin/env bash
# Shared helpers for SHIEP Knot host-side native builds.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
readonly REPO_ROOT

# shellcheck source=../../native/versions.env
source "$REPO_ROOT/native/versions.env"

readonly SHIEP_KNOT_CACHE_DIR="${SHIEP_KNOT_CACHE_DIR:-$HOME/.cache/shiepknot}"
readonly ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
readonly ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$ANDROID_SDK_ROOT/ndk/$ANDROID_NDK_VERSION}"
readonly BUILD_JOBS="${BUILD_JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || printf '4')}"
# curl/git honor standard proxy env (all_proxy/ALL_PROXY, https_proxy, …)
# when set in the environment for this command.

export ANDROID_SDK_ROOT ANDROID_NDK_ROOT

log() {
    printf '[shiep-knot] %s\n' "$*"
}

die() {
    printf '[shiep-knot] error: %s\n' "$*" >&2
    exit 1
}

require_command() {
    command -v "$1" >/dev/null 2>&1 || die "required command not found: $1"
}

require_android_ndk() {
    [[ -d "$ANDROID_NDK_ROOT" ]] || die "Android NDK not found at $ANDROID_NDK_ROOT"
}

join_by() {
    local delimiter="$1"
    shift
    local IFS="$delimiter"
    printf '%s' "$*"
}

sha256_file() {
    sha256sum "$1" | awk '{print $1}'
}

fetch_url() {
    local url="$1"
    local dest="$2"
    mkdir -p "$(dirname "$dest")"
    curl -fL --connect-timeout 30 --retry 3 --retry-delay 2 -o "$dest" "$url"
}

download_verified() {
    local url="$1"
    local dest="$2"
    local expected_sha="$3"
    if [[ -f "$dest" ]] && [[ "$(sha256_file "$dest")" == "$expected_sha" ]]; then
        return 0
    fi
    local temp="${dest}.partial"
    rm -f "$temp"
    log "downloading $(basename "$dest")"
    fetch_url "$url" "$temp"
    [[ "$(sha256_file "$temp")" == "$expected_sha" ]] || \
        die "checksum mismatch for $url"
    mv -f "$temp" "$dest"
}

clone_pinned() {
    local repository="$1"
    local commit="$2"
    local dest="$3"
    require_command git
    mkdir -p "$(dirname "$dest")"
    if [[ ! -d "$dest/.git" ]]; then
        log "cloning $repository"
        git clone --filter=blob:none "$repository" "$dest"
    fi
    git -C "$dest" fetch --all --tags --prune
    git -C "$dest" checkout --detach "$commit"
    [[ "$(git -C "$dest" rev-parse HEAD)" == "$commit" ]] || \
        die "failed to checkout pinned commit $commit in $dest"
    # hev and similar trees require nested third-party modules.
    if [[ -f "$dest/.gitmodules" ]]; then
        log "updating git submodules for $(basename "$dest")"
        git -C "$dest" submodule update --init --recursive --depth 1
    fi
    [[ -z "$(git -C "$dest" status --short)" ]] || \
        die "pinned checkout is dirty: $dest"
}
