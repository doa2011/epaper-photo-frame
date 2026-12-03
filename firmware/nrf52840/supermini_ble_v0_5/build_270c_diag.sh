#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${SDK_ROOT:?Set SDK_ROOT to the nRF5 SDK 17.1.0 directory}"
gcc_path="$(command -v arm-none-eabi-gcc)"
out=out/270c-ble
make SDK_ROOT="$SDK_ROOT" GNU_INSTALL_ROOT="$(dirname "$gcc_path")/" OUTPUT_DIRECTORY="$out" PANEL_270C_DIAG=1
name="$out/xiao-sense-270c-ble-diagnostic"
arm-none-eabi-objcopy -O binary "$out/nrf52840_xxaa.out" "$name.bin"
python3 uf2.py "$name.bin" "$name.uf2" 0x27000
