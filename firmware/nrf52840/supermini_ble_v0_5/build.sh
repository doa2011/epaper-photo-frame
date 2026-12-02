#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
SDK_ROOT="${SDK_ROOT:-}"
if [[ -z "$SDK_ROOT" || ! -f "$SDK_ROOT/components/toolchain/gcc/Makefile.common" ]]; then
  echo "SDK_ROOT must point to extracted nRF5_SDK_17.1.0_ddde560" >&2
  exit 2
fi
command -v arm-none-eabi-gcc >/dev/null
command -v adafruit-nrfutil >/dev/null
GCC_ROOT="$(dirname "$(command -v arm-none-eabi-gcc)")/"
bash "$HERE/test.sh"
make -C "$HERE" clean SDK_ROOT="$SDK_ROOT" GNU_INSTALL_ROOT="$GCC_ROOT" OUTPUT_DIRECTORY=out/build
make -C "$HERE" SDK_ROOT="$SDK_ROOT" GNU_INSTALL_ROOT="$GCC_ROOT" OUTPUT_DIRECTORY=out/build
ELF="$HERE/out/build/nrf52840_xxaa.out"
test -s "$ELF"
arm-none-eabi-objcopy -O ihex "$ELF" "$HERE/out/supermini_v0_5_s140_7_3_0.hex"
arm-none-eabi-objcopy -O binary "$ELF" "$HERE/out/supermini_v0_5_s140_7_3_0.bin"
arm-none-eabi-objcopy -O elf32-littlearm "$ELF" "$HERE/out/supermini_v0_5_s140_7_3_0.elf"
arm-none-eabi-size -A "$ELF" > "$HERE/out/size.txt"
arm-none-eabi-readelf -h -l "$ELF" > "$HERE/out/elf-sections.txt"
python3 "$HERE/uf2.py" "$HERE/out/supermini_v0_5_s140_7_3_0.bin" "$HERE/out/supermini_v0_5_s140_7_3_0.uf2" 0x27000
adafruit-nrfutil dfu genpkg --dev-type 0x0052 --sd-req 0x0123 --application "$HERE/out/supermini_v0_5_s140_7_3_0.hex" "$HERE/out/supermini_v0_5_s140_7_3_0_ble_dfu.zip"
python3 - "$HERE/out/supermini_v0_5_s140_7_3_0_ble_dfu.zip" <<'PY'
import sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
 n=z.namelist()
 assert "manifest.json" in n and sum(x.endswith(".dat") for x in n)==1 and sum(x.endswith(".bin") for x in n)==1,n
 print("PASS BLE DFU ZIP structure:",n)
PY
printf 'board=XIAO nRF52840 Sense\nbootloader=UF2 0.6.1\nruntime_softdevice=S140 7.3.0\nbuild_sdk=nRF5 SDK 17.1.0 (S140 7.2.0 API headers)\napp_base=0x27000\nram_base=0x20007C00\nble_name=EPaper-PhotoFrame\nnus_service=6E400001-B5A3-F393-E0A9-E50E24DCCA9E\npanel=GDEM0397F81 800x480 2bpp\nhardware_status=NOT_TESTED\n' > "$HERE/out/manifest.txt"
printf 'commit=%s\nrun=%s\n' "${GITHUB_SHA:-local}" "${GITHUB_RUN_ID:-local}" >> "$HERE/out/manifest.txt"
(cd "$HERE/out" && sha256sum *.uf2 *.zip *.bin *.hex *.elf *.txt > SHA256SUMS)
cat "$HERE/out/size.txt"
