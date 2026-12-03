# XIAO nRF52840 Sense + GDEM0397F81 USB/DFU 诊断 V0.4

## 已确认的原厂启动环境

依据用户上传的原厂 U 盘导出文件 `CURRENT.zip`：

- Model: Seeed XIAO nRF52840
- Board-ID: Seeed_XIAO_nRF52840_Sense（Sense 版本）
- UF2 Bootloader 0.6.1
- SoftDevice: S140 7.3.0
- TinyUSB 0.10.1-293
- 日期：2026-09-18
- `CURRENT.UF2` SHA256：`4243734b83b00bfb822a568eb0a35d5416f85bb83b91103022e4818cea5f814a`（1,908,736 B）

对 CURRENT.UF2 的结构解析：3728 个 UF2 块，地址覆盖 `0x1000..0xE9FFF`；SoftDevice 区域有数据，应用起始地址 `0x27000` 之后至导出区末端均为 `0xFF`。它不是 Bootloader 本体备份，也不包含 MBR/UICR/Bootloader/settings 的完整恢复信息。请保存原始文件，不要把 CURRENT.UF2 当作待安装应用固件复制回去。

## 唯一匹配的固件

**本版本只为 S140 7.3.0 构建，应用起始地址 0x27000。不要使用旧 V0.2 artifact 中的 `supermini_s140v6.uf2`（0x26000），它不适用于这块板。**

S140 7.3.0 的 Nordic 参考内存布局为 FLASH 起始 156 KiB（0x27000），RAM 起始 31 KiB（0x20007C00）。USB UF2 使用 Seeed XIAO Sense 专属 board-app ID `0x28860045`（USB VID:PID 0x2886:0x0045）；Adafruit Bootloader 同时支持通用 nRF52840 UF2 family `0xADA52840`。BLE DFU ZIP 使用 XIAO 的 device type `0x0052` 和 S140 7.3.0 的 SoftDevice requirement `0x0123`。两个升级包都只包含应用，不携带 SoftDevice、MBR 或 Bootloader。

## USB 首次烧录

1. 先不连接墨水屏，USB 接电脑。
2. 快速双击 RESET，确认出现 `XIAO-SENSE`（或相应 UF2 盘）。
3. 再确认 `INFO_UF2.TXT` 仍显示 Bootloader 0.6.1、S140 7.3.0。
4. 只复制 `supermini_s140_7_3_0.uf2`。
5. 等待盘符消失/设备重启，不要拔线中断。

不要刷入旧的 S140 v6 文件；不要覆盖 SoftDevice、Bootloader、MBR 或 UICR。原厂 `CURRENT.UF2` 只作为现状记录保留。

## GDEM0397F81 接线

先确认驱动板供电输入范围和 FPC 方向。屏幕驱动板必须独立稳定供电，逻辑电平为 3.3 V，并与 XIAO 共地。不可把屏幕高压电源接到 XIAO GPIO。

| GDEM0397F81 驱动板信号 | XIAO nRF52840 Sense |
|---|---|
| MOSI / DIN | P1.15（D10） |
| SCK / CLK | P1.13（D8） |
| CS | P1.12（D7） |
| DC | P1.14（D9） |
| RST | P0.03（D1） |
| BUSY | P0.02（D0） |
| 诊断触发 | P0.29（D3，平时上拉，短接 GND） |
| 诊断 UART TX | P1.11（D6）→ USB-UART RX（3.3 V，9600 8N1） |
| GND | GND |

首次只接 XIAO + USB 确认能正常启动。确认电源板/屏幕接口后再接屏。正常启动后 P0.29 悬空，UART 输出 READY；将 P0.29 短接 GND 约 50 ms 以上触发一次全刷。面板刷新约 21 s，需给 BUSY 留足时间。E1/E2/E3/E4 分别表示复位/BUSY、上电/BUSY、刷新/BUSY、关电/BUSY异常。无 UART 时无法读取文本状态。

## BLE DFU（调用原厂 Bootloader）

本版本除 USB UF2 外，CI 还生成 BLE DFU ZIP：`supermini_s140_7_3_0_ble_dfu.zip`。包内 manifest.json、以固件名命名的 .bin 应用镜像和 .dat init packet，使用 `dev-type=0x0052`、`sd-req=0x0123`，仅升级应用区。

进入 BLE DFU：
1. 暂不接屏，P0.29 接 GND。
2. 按 RESET，持续保持约 5 秒后松开。
3. 应用检测到启动窗口内 P0.29 持续为低，设置 `GPREGRET=0xA8` 并复位。
4. 原厂 Adafruit 兼容 Bootloader 应进入 BLE OTA DFU；用 Android `nRF Device Firmware Update` App 扫描并选择 BLE DFU ZIP。

Adafruit Bootloader 源码定义 `0xA8` 为 `DFU_MAGIC_OTA_RESET`，`0x57` 为 USB UF2 模式，`0x4e` 为 Serial-only；0xA8 适用于应用未初始化 SoftDevice 时请求 OTA。

**限制：** 这只是通过原厂 Bootloader 实现 BLE 应用升级，应用本身没有常驻 BLE 栈、照片传输服务或自动无线升级。BLE OTA 包已生成并通过结构校验，但这块实物的扫描、传输和升级成功仍待验收。进入 BLE DFU 后可通过 USB 双击 RESET 返回 UF2 模式。UF2 文件只用于 USB 拖放，DFU ZIP 只用于 BLE DFU App。

## 构建与验证

需要 clang、lld、llvm、C 编译器、Python 3，以及 `adafruit-nrfutil==0.5.3.post16`：

```sh
python3 -m pip install adafruit-nrfutil==0.5.3.post16
bash build.sh
```

输出 `out/supermini_s140_7_3_0.uf2`、`out/supermini_s140_7_3_0_ble_dfu.zip`、HEX/BIN/ELF/MAP、尺寸信息、测试日志和 SHA256SUMS。构建脚本强制链接地址 0x27000，UF2 生成器拒绝其他地址，并校验向量表、Seeed board-app ID、块顺序和 BIN 往返一致性；DFU ZIP 检查 manifest / application.dat / application.bin。

本地/CI 模拟测试不等于实机显示。当前仍未验收：USB 实际烧录、屏幕四色、BUSY 电平、BLE DFU 连接/包升级、96 KB BLE 图像传输、NFC、低功耗。GDEM0397F81 的初始化参考 GxEPD2 对应型号；请勿将该参数套用到其他 SSD2677 面板。

## 依据

- 原厂信息来自用户上传的 CURRENT.zip（不在仓库分发原厂镜像）。
- S140 7.3.0 memory map: https://github.com/Wumpf/Seeed-nRF52840-Sense-projects/blob/main/memory.x
- XIAO Sense UF2 family config: https://github.com/adafruit/Adafruit_nRF52_Bootloader/blob/master/src/boards/xiao_nrf52840_ble_sense/pinconfig.c
- Adafruit Bootloader DFU magic values: https://github.com/adafruit/Adafruit_nRF52_Bootloader/blob/master/src/main.c
- XIAO Sense board pinout: https://wiki.seeedstudio.com/XIAO_BLE/
- GDEM0397F81 controller sequence: https://github.com/ZinggJM/GxEPD2/blob/master/src/epd4c/GxEPD2_397c_GDEM0397F81.cpp
- Panel data: https://www.good-display.com/product/577.html

源代码 GPL-3.0-or-later。此为诊断固件，实机验收前不作为量产固件。

## WFT0190CZ22 / Waveshare 2.7B V1 三色诊断

执行 `bash build_270c.sh`（需要 ARM GNU Toolchain、宿主 C 编译器和 Python），产物为 `out/270c/xiao-sense-wft0190cz22-test.uf2`。这是 XIAO nRF52840 Sense / S140 7.3.0 的 USB 应用区测试镜像。GxEPD2_270c（IL91874、176×264、BUSY 低有效）路径发送完整黑、红两个 5,808 字节平面，显示白、黑、红测试条。驱动命令与波形适用于 2.7B V1。

沿用 D8/SCK、D10/MOSI、D1/RST、D9/DC、D7/CS、D0/BUSY，驱动板使用 3.3 V 并共地。24 针排线的电气兼容性、Pin 1、接触面及实际 CSB 连线应先核对。九针板若确认 CS1 连到屏幕 CSB，则 D7 接 CS1，未用的 CS2 留空。

刷完重启，上电后短接 D3 到 GND 约 0.1–0.3 秒后松开，执行一次刷新。再次测试先复位。D6 为 9600 8N1 的 UART TX。0x07 为驱动流程完成；0xE1 为复位后 BUSY 未释放；0xE2/0xE3/0xE4 为上电、刷新、关电阶段未观察到预期 BUSY 往返。此测试镜像无需手机或传图，刷回原 V0.5 UF2 可恢复相册 BLE。

参考 [GxEPD2_270c](https://github.com/ZinggJM/GxEPD2/blob/1.6.7/src/epd3c/GxEPD2_270c.cpp) 和 [Waveshare 2.7B V1 示例](https://github.com/waveshareteam/e-Paper/tree/master/Arduino/epd2in7b)。
