#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
out=out/270c
name="$out/xiao-sense-wft0190cz22-test"
mkdir -p "$out"
cc -std=c11 -Wall -Wextra -Werror panel_270c.c test_270c.c -o "$out/test"
"$out/test"
"${CROSS_COMPILE:-arm-none-eabi-}gcc" -DPANEL_270C -mcpu=cortex-m4 -mthumb -Os \
    -ffreestanding -fno-builtin -fno-unwind-tables -fno-asynchronous-unwind-tables \
    -Wall -Wextra -Werror -nostdlib -Wl,--nmagic,--defsym=APP_BASE=0x27000,-T,link.ld,--gc-sections \
    main.c panel_270c.c -o "$name.elf"
"${CROSS_COMPILE:-arm-none-eabi-}objcopy" -O binary "$name.elf" "$name.bin"
python3 uf2.py "$name.bin" "$name.uf2" 0x27000
