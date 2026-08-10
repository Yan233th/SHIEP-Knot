#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "$SCRIPT_DIR/lib/common.sh"

require_android_ndk

readonly READELF="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
readonly OUTPUT_DIR="$REPO_ROOT/native/out/arm64-v8a"
readonly PIPELINE="$OUTPUT_DIR/libshiep_pipeline.so"
readonly HEV="$OUTPUT_DIR/libhev-socks5-tunnel.so"

for binary in "$PIPELINE" "$HEV"; do
    [[ -f "$binary" ]] || die "missing native artifact: $binary"
    "$READELF" -h "$binary" | grep 'Machine:.*AArch64' >/dev/null || \
        die "not an AArch64 ELF: $binary"
    if "$READELF" -lW "$binary" | awk '$1 == "LOAD" { print $NF }' | \
        grep -Ev '^0x0*4000$' >/dev/null; then
        die "ELF has a load segment below 16 KiB alignment: $binary"
    fi
    if "$READELF" -SW "$binary" | \
        grep -E '\.(debug_|zdebug_|gnu_debug)|[[:space:]]\.symtab[[:space:]]' \
        >/dev/null; then
        die "ELF contains debug sections or an unstripped symbol table: $binary"
    fi
    if LC_ALL=C strings -a "$binary" | \
        grep -E '(/home/|/Users/|[A-Za-z]:[/\\](Users|Documents and Settings)[/\\])' \
        >/dev/null; then
        die "ELF contains a host-specific user path: $binary"
    fi
done

"$READELF" -h "$PIPELINE" | grep 'Type:.*DYN' >/dev/null || \
    die "Pipeline must be a PIE/DYN executable for Android packaging"
"$READELF" -d "$HEV" | grep 'SONAME.*libhev-socks5-tunnel.so' >/dev/null || \
    die "hev shared library has an unexpected SONAME"

LC_ALL=C strings -a "$PIPELINE" | grep -F '/src/SHIEP-Pipeline/' >/dev/null || \
    die "Pipeline source paths were not remapped"
LC_ALL=C strings -a "$PIPELINE" | grep -F '/opt/shiepknot/openssl/' >/dev/null || \
    die "OpenSSL logical prefix /opt/shiepknot/openssl missing from Pipeline"
LC_ALL=C strings -a "$HEV" | grep -F '/src/hev-socks5-tunnel/' >/dev/null || \
    die "hev source paths were not remapped"

log "native artifacts look good (ARM64, 16KiB pages, remapped paths)"
