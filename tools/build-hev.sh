#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "$SCRIPT_DIR/lib/common.sh"

require_android_ndk

readonly SOURCE_DIR="$SHIEP_KNOT_CACHE_DIR/sources/hev-socks5-tunnel"
readonly OBJECT_DIR="$REPO_ROOT/native/obj/hev"
readonly OUTPUT_DIR="$REPO_ROOT/native/out"
readonly HEV_LIBS_DIR="$OBJECT_DIR/libs"
# JNI glue class path for hev's Android.mk macros.
readonly -a HEV_CFLAG_PARTS=(
    "-O3"
    "-DPKGNAME=io/github/yan233th/shiepknot/vpn"
    "-DCLSNAME=TunnelService"
    "-ffile-prefix-map=$SOURCE_DIR=/src/hev-socks5-tunnel"
    "-fmacro-prefix-map=$SOURCE_DIR=/src/hev-socks5-tunnel"
    "-ffile-prefix-map=$ANDROID_NDK_ROOT=/opt/android-ndk"
    "-fmacro-prefix-map=$ANDROID_NDK_ROOT=/opt/android-ndk"
)
HEV_CFLAGS="$(join_by ' ' "${HEV_CFLAG_PARTS[@]}")"
readonly HEV_CFLAGS

clone_pinned "$HEV_REPOSITORY" "$HEV_COMMIT" "$SOURCE_DIR"

log "building hev-socks5-tunnel $HEV_VERSION (arm64-v8a)"
rm -rf -- "$OBJECT_DIR"
mkdir -p "$OBJECT_DIR" "$HEV_LIBS_DIR" "$OUTPUT_DIR/arm64-v8a"
"$ANDROID_NDK_ROOT/ndk-build" \
    NDK_PROJECT_PATH="$OBJECT_DIR/project" \
    APP_BUILD_SCRIPT="$SOURCE_DIR/Android.mk" \
    NDK_APPLICATION_MK="$SOURCE_DIR/Application.mk" \
    NDK_OUT="$OBJECT_DIR/out" \
    NDK_LIBS_OUT="$HEV_LIBS_DIR" \
    APP_ABI=arm64-v8a \
    APP_MODULES=hev-socks5-tunnel \
    APP_PLATFORM="android-$ANDROID_MIN_API" \
    APP_SUPPORT_FLEXIBLE_PAGE_SIZES=true \
    APP_CFLAGS="$HEV_CFLAGS"

[[ -f "$HEV_LIBS_DIR/arm64-v8a/libhev-socks5-tunnel.so" ]] || \
    die "hev build did not produce libhev-socks5-tunnel.so"
install -m 0644 "$HEV_LIBS_DIR/arm64-v8a/libhev-socks5-tunnel.so" \
    "$OUTPUT_DIR/arm64-v8a/libhev-socks5-tunnel.so"
log "hev library packaged"
