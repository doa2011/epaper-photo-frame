# XIAO nRF52840 Sense BLE PhotoFrame V0.5

**目标硬件：** 用户实测 XIAO nRF52840 Sense、UF2 Bootloader 0.6.1、原机 S140 7.3.0；屏幕仅支持 GDEM0397F81 800×480 四色面板。本版本是 BLE 传图固件，不是通用 SSD2677 驱动。

## 蓝牙发现

- 广播名称：**EPaper-PhotoFrame**
- 手机使用 nRF Connect 扫描，连接后找到 Nordic UART Service（NUS）。
- Service UUID：6E400001-B5A3-F393-E0A9-E50E24DCCA9E
- RX（手机写入）：6E400002-B5A3-F393-E0A9-E50E24DCCA9E
- TX（Notify）：6E400003-B5A3-F393-E0A9-E50E24DCCA9E
- MTU 目标 247。PC 上传脚本按 NUS RX 特征允许的无响应写入大小分块。

## V0.5 图像协议

屏幕输入固定为 800×480、2bpp、MSB first，行连续，严格 96,000 bytes。当前上传器接受已转换的 raw .bin 帧；不直接发送 JPG/PNG。

| 命令 | 格式 | 说明 |
|---|---|---|
| 0x01 START | 15 bytes：cmd, version=1, width u16 LE, height u16 LE, format=1, length u32 LE, CRC32 u32 LE | 开始传输 |
| 0x02 DATA | cmd, sequence u16 LE, payload | 分块数据 |
| 0x03 COMMIT | 1 byte | 完成并请求刷新 |
| 0x04 ABORT | 1 byte | 取消当前帧 |
| 0x05 DFU | 1 byte | 重启进入原厂 BLE DFU |
| 0x10 STATUS | 1 byte | 查询状态 |
| 0x11 COLOR_BARS | 1 byte | 触发四色条自检 |

NUS 每次写入最大 244 bytes（ATT MTU 247），其中 3 bytes 为 DATA 头，最大 payload 241 bytes。每 8 个分片发一个 13-byte TX 状态通知：0x80, result, state, next_sequence(u16), received(u32), total(u32)。状态：0 idle、1 receiving、2 frame-ready、3 error、4 refreshing。错误码：0 OK、1 bad packet、2 busy、3 sequence、4 length、5 CRC、6 format、7 panel failure。

**安全刷新规则：** 提交完整帧之前断开或中断传输时不刷新；接收字节数不等于 96,000 不刷新；CRC32 错误不刷新；只有完整接收、主循环 CRC 验证通过后，设备才断开 BLE 并执行屏幕刷新。刷新期间暂停广播，完成后重新广播。这样不会把半张图或坏数据写入屏幕。

## 指示灯与按键

- 蓝灯闪烁：正在广播；绿灯：BLE 已连接；黄灯：正在接收；红灯：校验/屏幕刷新。
- D3/P0.29 上电保持低电平 3 秒：写 GPREGRET 0xA8 并复位，请原厂 Bootloader 进入 BLE DFU。
- 正常运行时短按 D3：四色条自检。
- UART TX：D6/P1.11，9600 8N1；可用 3.3V USB-UART 观察启动、连接和屏幕阶段日志。

## 接线

| GDEM0397F81 驱动板 | XIAO nRF52840 Sense |
|---|---|
| MOSI/DIN | D10 / P1.15 |
| SCK/CLK | D8 / P1.13 |
| CS | D7 / P1.12 |
| DC | D9 / P1.14 |
| RST | D1 / P0.03 |
| BUSY | D0 / P0.02 |
| GND | GND |
| 诊断按键 | D3 / P0.29，按键另一端 GND |
| UART TX | D6 / P1.11 → USB-UART RX |

驱动板使用独立、满足屏幕规格的稳定电源，逻辑电平 3.3V，与 XIAO 共地。不能把屏幕高压电源接到 GPIO。先断电核对排线和电源后再接屏。

## 构建

CI 使用 Nordic nRF5 SDK 17.1.0 官方压缩包、ARM GCC 和 Adafruit nrfutil。nRF5 SDK 17.1.0 自带 S140 7.2.0 headers；本固件编译时使用 API v7 headers，运行目标为原机 S140 7.3.0，不会把 SDK 内的 SoftDevice HEX 写入设备。需要实机确认 7.2.0 API headers 与原厂 7.3.0 runtime 的兼容性。内存布局采用 APP_BASE 0x27000、RAM 0x20007C00；USB UF2、BLE DFU 均只包含应用区。

本地：
- 安装 gcc-arm-none-eabi、binutils-arm-none-eabi、libnewlib-arm-none-eabi、make
- python -m pip install adafruit-nrfutil==0.5.3.post16
- bash firmware/nrf52840/supermini_ble_v0_5/test.sh
- SDK_ROOT=/path/to/nRF5_SDK_17.1.0_ddde560 bash firmware/nrf52840/supermini_ble_v0_5/build.sh

产物包括 USB UF2、BLE DFU ZIP、HEX/BIN/ELF、尺寸与段信息、manifest 和 SHA256SUMS。打包会校验 UF2 应用地址和载荷，并对照裸 BIN 核对 DFU 包内容。

## 首次上板

1. 可先只接 XIAO。双击 RESET 进入原厂 UF2 U 盘，将 `supermini_v0_5_s140_7_3_0.uf2` 复制进去，板子会自动重启。无需删除 U 盘中的 `CURRENT.UF2`。
2. 在 nRF Connect 中扫描 `EPaper-PhotoFrame`，连接并订阅 NUS TX，再向 RX 写入十六进制 `10` 查询状态。断开后应能重新扫到设备。UART 若显示 `FAULT`，记录其错误码和行号。
3. 断电接好屏幕驱动板并恢复供电。短接 D3 到 GND 后松开，测试四色条。UART 的 `EPD stage 0x07` 表示驱动流程完成，`0xE1–0xE4` 表示对应阶段 BUSY 超时。
4. 四色条正常后，用上传脚本发送完整图片。脚本确认的是帧接收与 CRC，屏幕刷新结果以 UART 或重新连接后的状态查询为准。

## PC BLE 上传测试

- python -m pip install bleak
- python tools/ble_photo_upload.py photo-frame-800x480-2bpp.bin

可加 --address BLE_ADDRESS 指定设备。工具扫描 EPaper-PhotoFrame、订阅 TX Notify、按协商 MTU 传输、每组等确认并检查 CRC 结果。输入文件必须已经按本项目图像流水线转换成 96,000 bytes 的 2bpp 帧。

## 验收边界与风险

V0.5 的 CI 成功只证明编译、协议单测和打包结构；不能证明实机 BLE 广播、连接、MTU 协商、96KB 传输速度、屏幕色彩、BUSY 时序或长时间稳定性。首轮只做实验性验证，不作为量产固件。当前 BLE 未配对、未加密、未授权，避免在公共场所或不可信环境长期开放。BLE DFU 依赖原厂 Bootloader 对 GPREGRET 0xA8 的处理，仍须实测。若设备不能启动，可通过双击 RESET 进入 UF2 Bootloader 并刷回此前验证过的 USB UF2 诊断版；不要擦除 Bootloader/SoftDevice。

许可证：本项目代码 GPL-3.0-or-later。Nordic SDK 的头文件/源代码按其随包许可使用，CI 仅下载 SDK，不将 SDK 本体纳入仓库或发布包。
