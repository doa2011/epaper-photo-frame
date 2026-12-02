#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out
cc -std=c11 -Wall -Wextra -Werror panel.c test_panel.c -o out/test_panel
./out/test_panel | tee out/test.log
rm out/test_panel
clang --version > out/toolchain.txt
base=0x27000 # S140 7.3.0: 156 KiB reserved from address zero
name="out/supermini_s140_7_3_0"
clang --target=arm-none-eabi -mcpu=cortex-m4 -mthumb -Oz -ffreestanding -fno-builtin -fno-unwind-tables -fno-asynchronous-unwind-tables -Wall -Wextra -Werror -nostdlib -fuse-ld=lld -Wl,--nmagic,--defsym=APP_BASE=$base,-T,link.ld,-Map,$name.map,--gc-sections main.c panel.c -o "$name.elf"
llvm-objcopy -O ihex "$name.elf" "$name.hex"
llvm-objcopy -O binary "$name.elf" "$name.bin"
python3 uf2.py "$name.bin" "$name.uf2" "$base" | tee -a out/test.log
command -v adafruit-nrfutil >/dev/null
adafruit-nrfutil dfu genpkg --dev-type 0x0052 --sd-req 0x0123 --application "$name.hex" "$name"_ble_dfu.zip
python3 - "$name"_ble_dfu.zip <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    names=set(z.namelist())
    assert "manifest.json" in names, names
    assert sum(n.endswith(".dat") for n in names) == 1, names
    assert sum(n.endswith(".bin") for n in names) == 1, names
    print("PASS BLE DFU package contains manifest, one init-packet .dat and one application .bin")
PY
llvm-size -A "$name.elf" > "$name.size.txt"
llvm-readelf -h -l "$name.elf" > "$name.elf.txt"
(cd out && sha256sum *.uf2 *.zip *.bin *.hex *.elf *.map *.txt > SHA256SUMS)
