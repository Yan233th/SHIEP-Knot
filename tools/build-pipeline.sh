#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "$SCRIPT_DIR/lib/common.sh"

require_android_ndk
require_command cargo
require_command git

# Default: keep the cache clone on PIPELINE_COMMIT (fetch on pin bumps).
# PIPELINE_SOURCE_DIR may point at a local tree that is already clean and pinned.
if [[ -n "${PIPELINE_SOURCE_DIR:-}" ]]; then
    readonly PIPELINE_SOURCE_DIR_INPUT="$PIPELINE_SOURCE_DIR"
else
    readonly PIPELINE_SOURCE_DIR_INPUT="$SHIEP_KNOT_CACHE_DIR/sources/SHIEP-Pipeline"
    clone_pinned "$PIPELINE_REPOSITORY" "$PIPELINE_COMMIT" "$PIPELINE_SOURCE_DIR_INPUT"
fi
PIPELINE_SOURCE_DIR="$(cd "$PIPELINE_SOURCE_DIR_INPUT" && pwd -P)"
readonly PIPELINE_SOURCE_DIR

[[ "$(git -C "$PIPELINE_SOURCE_DIR" rev-parse HEAD)" == "$PIPELINE_COMMIT" ]] || \
    die "Pipeline must be at pinned commit $PIPELINE_COMMIT (got $(git -C "$PIPELINE_SOURCE_DIR" rev-parse HEAD))"
[[ -z "$(git -C "$PIPELINE_SOURCE_DIR" status --short)" ]] || \
    die "Pipeline checkout must be clean; this build never modifies upstream"

readonly TARGET_DIR="$REPO_ROOT/native/build/pipeline-target"
readonly TARGET_TRIPLE="aarch64-linux-android"
readonly TOOLCHAIN_BIN="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin"
readonly CLANG="$TOOLCHAIN_BIN/aarch64-linux-android${ANDROID_MIN_API}-clang"
readonly OUTPUT_DIR="$REPO_ROOT/native/out/arm64-v8a"
readonly CARGO_HOME_DIR_INPUT="${CARGO_HOME:-$HOME/.cargo}"
mkdir -p "$CARGO_HOME_DIR_INPUT"
CARGO_HOME_DIR="$(cd "$CARGO_HOME_DIR_INPUT" && pwd -P)"
readonly CARGO_HOME_DIR
readonly RUSTFLAGS_SEPARATOR=$'\x1f'
readonly -a PIPELINE_RUSTFLAG_PARTS=(
    "-Clink-arg=-Wl,-z,max-page-size=16384"
    "-Clink-arg=-Wl,-z,common-page-size=16384"
    "--remap-path-prefix=$CARGO_HOME_DIR=/src/cargo-home"
    "--remap-path-prefix=$CARGO_HOME_DIR/git=/src/cargo-git"
    "--remap-path-prefix=$CARGO_HOME_DIR/registry=/src/cargo-registry"
    "--remap-path-prefix=$SHIEP_KNOT_CACHE_DIR=/src/shiepknot-cache"
    "--remap-path-prefix=$ANDROID_NDK_ROOT=/opt/android-ndk"
    "--remap-path-prefix=$REPO_ROOT=/src/SHIEP-Knot"
    "--remap-path-prefix=$PIPELINE_SOURCE_DIR=/src/SHIEP-Pipeline"
)
PIPELINE_RUSTFLAGS="$(join_by "$RUSTFLAGS_SEPARATOR" "${PIPELINE_RUSTFLAG_PARTS[@]}")"
readonly PIPELINE_RUSTFLAGS

[[ -x "$CLANG" ]] || die "Android compiler not found: $CLANG"

log "cross-building SHIEP-Pipeline $PIPELINE_VERSION for $TARGET_TRIPLE"
CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CLANG" \
CARGO_TARGET_DIR="$TARGET_DIR" \
SHIEP_PIPELINE_VERSION="$PIPELINE_VERSION" \
CARGO_ENCODED_RUSTFLAGS="$PIPELINE_RUSTFLAGS" \
    cargo build --manifest-path "$PIPELINE_SOURCE_DIR/Cargo.toml" \
    --locked --release --target "$TARGET_TRIPLE" --package ec-cli

mkdir -p "$OUTPUT_DIR"
install -m 0755 \
    "$TARGET_DIR/$TARGET_TRIPLE/release/SHIEP-Pipeline" \
    "$OUTPUT_DIR/libshiep_pipeline.so"

[[ -x "$OUTPUT_DIR/libshiep_pipeline.so" ]] || \
    die "Pipeline build did not produce the packaged executable"
log "Pipeline executable packaged as libshiep_pipeline.so"
