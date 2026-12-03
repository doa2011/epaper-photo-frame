#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${SDK_ROOT:?Set SDK_ROOT to the nRF5 SDK 17.1.0 directory}"
gcc_path="$(command -v arm-none-eabi-gcc)"
out=out/397-ble
make SDK_ROOT="$SDK_ROOT" GNU_INSTALL_ROOT="$(dirname "$gcc_path")/" OUTPUT_DIRECTORY="$out" PANEL_397_DIAG=1
python3 uf2.py "$out/nrf52840_xxaa.bin" "$out/xiao-sense-gdem0397f81-ble-diag.uf2" 0x27000
