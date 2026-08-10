#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

"$SCRIPT_DIR/build-openssl.sh"
"$SCRIPT_DIR/build-pipeline.sh"
"$SCRIPT_DIR/build-hev.sh"
"$SCRIPT_DIR/verify-native.sh"
