#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${SDK_ROOT:?Set SDK_ROOT to nRF5 SDK 17.1.0}"
gcc_path="$(command -v arm-none-eabi-gcc)"
out=out/multi
mkdir -p "$out"
cc -DPANEL_MULTI -std=c11 -Wall -Wextra -Werror epd_transfer.c test_protocol.c -o "$out/test_protocol"
"$out/test_protocol"
make SDK_ROOT="$SDK_ROOT" GNU_INSTALL_ROOT="$(dirname "$gcc_path")/" OUTPUT_DIRECTORY="$out" PANEL_MULTI=1
python3 uf2.py "$out/nrf52840_xxaa.bin" "$out/xiao-sense-dual-panel.uf2" 0x27000
