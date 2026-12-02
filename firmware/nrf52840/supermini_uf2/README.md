# SuperMini + GDEM0397F81 UF2 诊断 V0.2

实验固件，未实机验证。先不接屏，USB 连电脑双击 RESET，确认 INFO_UF2.TXT 显示 nRF52840、Adafruit 兼容 Bootloader 和 SoftDevice 版本，再只复制对应 UF2：S140 v6 = 0x26000；S140 v7 = 0x27000。未知版本停止。保留 CURRENT.UF2（如有，仅应用），完整备份需 SWD。不要更新 Bootloader、SoftDevice 或 UICR。本应用没有 USB CDC，启动后无 COM 属预期。

接线：P1.15 MOSI，P1.13 SCK，P1.12 CS，P1.14 DC，P0.03 RST，P0.02 BUSY，驱动板独立 3.3V 并共地。确认实际 GPIO 电平、驱动板额定输入和排线方向。P1.11 TX 对接 3.3V USB-UART RX，9600 8N1。正常启动 P0.29 悬空，READY 后短接 GND 约 0.2 秒触发一次四色全刷。E1/E2/E3/E4 为复位、开电源、刷新、关电源异常。

BLE DFU 入口：不接屏，P0.29 接 GND 后按一次 RESET，保持约 5 秒后松开。应用 GPREGRET=0xA8 后请求系统复位，由兼容 Bootloader 执行 BLE OTA。上游 0.6.0 / 0.9.2 已查源码，但原厂 Bootloader 支持情况未知；仅扫描 DFU 服务，不上传未知升级包。双击 RESET 返回 USB。无普通应用 BLE 栈、自动 OTA 或签名校验，不提供 DFU ZIP。UF2 不是 BLE DFU ZIP。仅实验用。

构建：安装 clang、lld、llvm、cc、Python 3 后在本目录运行 bash build.sh。生成 out 中 UF2、ELF、HEX、BIN、MAP、SHA256SUMS、test.log。UF2 仅应用区，Bootloader 可能按其实现擦除应用区或更新设置页。模拟测试及 UF2 布局本地通过，实机、BLE 升级尚未验收。源代码 GPL-3.0-or-later；参照 GxEPD2 1.6.7 https://github.com/ZinggJM/GxEPD2/tree/1.6.7 ；OTA 入口参考 https://github.com/adafruit/Adafruit_nRF52_Bootloader/blob/0.6.0/src/main.c 和 https://github.com/adafruit/Adafruit_nRF52_Bootloader/blob/0.9.2/src/main.c 。
