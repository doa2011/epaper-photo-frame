#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out
cc -std=c11 -Wall -Wextra -Werror panel.c test_panel.c -o out/test_panel
./out/test_panel | tee out/test.log
rm out/test_panel
clang --version > out/toolchain.txt
for variant in s140v6 s140v7; do
  case "$variant" in s140v6) base=0x26000;; s140v7) base=0x27000;; esac
  name="out/supermini_$variant"
  clang --target=arm-none-eabi -mcpu=cortex-m4 -mthumb -Oz -ffreestanding -fno-builtin -fno-unwind-tables -fno-asynchronous-unwind-tables -Wall -Wextra -Werror -nostdlib -fuse-ld=lld -Wl,--nmagic,--defsym=APP_BASE=$base,-T,link.ld,-Map,$name.map,--gc-sections main.c panel.c -o "$name.elf"
  llvm-objcopy -O ihex "$name.elf" "$name.hex"
  llvm-objcopy -O binary "$name.elf" "$name.bin"
  python3 uf2.py "$name.bin" "$name.uf2" "$base" | tee -a out/test.log
done
(cd out && sha256sum *.uf2 *.bin *.hex *.elf > SHA256SUMS)
