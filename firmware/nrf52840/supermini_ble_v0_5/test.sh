#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$HERE/out"
cc -std=c11 -O2 -Wall -Wextra -Werror -I"$HERE" "$HERE/epd_transfer.c" "$HERE/test_protocol.c" -o "$HERE/out/test_protocol"
"$HERE/out/test_protocol" | tee "$HERE/out/host-test.log"
