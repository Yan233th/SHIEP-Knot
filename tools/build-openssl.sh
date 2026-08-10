#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "$SCRIPT_DIR/lib/common.sh"

require_android_ndk
require_command curl
require_command make
require_command perl
require_command sha256sum
require_command tar

readonly ARCHIVE="$SHIEP_KNOT_CACHE_DIR/downloads/openssl-$OPENSSL_VERSION.tar.gz"
readonly SOURCE_DIR="$SHIEP_KNOT_CACHE_DIR/sources/openssl-$OPENSSL_VERSION"
readonly LOGICAL_PREFIX="/opt/shiepknot/openssl"
readonly STAGE_ROOT="$REPO_ROOT/native/build/openssl/staged-root"
readonly PREFIX="$STAGE_ROOT$LOGICAL_PREFIX"
readonly URL="https://github.com/openssl/openssl/releases/download/openssl-$OPENSSL_VERSION/openssl-$OPENSSL_VERSION.tar.gz"

if [[ -f "$PREFIX/lib/libssl.a" && -f "$PREFIX/lib/libcrypto.a" ]]; then
    log "OpenSSL $OPENSSL_VERSION already present"
    exit 0
fi

download_verified "$URL" "$ARCHIVE" "$OPENSSL_SHA256"
if [[ ! -f "$SOURCE_DIR/Configure" ]]; then
    temporary_dir="$(mktemp -d)"
    trap 'rm -rf -- "$temporary_dir"' EXIT
    tar -xzf "$ARCHIVE" -C "$temporary_dir"
    mkdir -p "$(dirname "$SOURCE_DIR")"
    rm -rf -- "$SOURCE_DIR"
    mv "$temporary_dir/openssl-$OPENSSL_VERSION" "$SOURCE_DIR"
    trap - EXIT
fi

log "building static OpenSSL $OPENSSL_VERSION (android-arm64, API $ANDROID_MIN_API)"
rm -rf -- "$STAGE_ROOT"
mkdir -p "$STAGE_ROOT"
(
    cd "$SOURCE_DIR"
    export PATH="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH"
    make clean >/dev/null 2>&1 || true
    ./Configure android-arm64 \
        -D__ANDROID_API__="$ANDROID_MIN_API" \
        no-shared no-tests no-apps \
        --prefix="$LOGICAL_PREFIX" \
        --libdir=lib \
        --openssldir="$LOGICAL_PREFIX/ssl"
    make -j"$BUILD_JOBS"
    make DESTDIR="$STAGE_ROOT" install_sw
)

[[ -f "$PREFIX/lib/libssl.a" && -f "$PREFIX/lib/libcrypto.a" ]] || \
    die "OpenSSL build did not produce static libraries"
log "OpenSSL ready at $PREFIX"
