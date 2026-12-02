# 研发记录

## 2026-12-02 SuperMini V0.2 初始诊断包（已被 V0.3 取代）

- 首版同时生成 S140 v6/v7 两个候选地址，未掌握用户原厂 SoftDevice 版本；该双版本产物不得继续使用。
- BLE 入口仅为 GPREGRET 0xA8 请求，尚无实机 OTA 验收。

## 2026-12-02 SuperMini 原厂环境核验与 V0.3

- 根据用户 CURRENT.zip 确认 Seeed XIAO nRF52840 Sense、UF2 Bootloader 0.6.1、S140 7.3.0。
- 解析 CURRENT.UF2：3728 blocks，覆盖 0x1000..0xE9FFF；0x27000..0xE9FFF 应用区导出内容为擦除态。
- 只保留 S140 7.3.0 / APP_BASE=0x27000；移除不匹配的 0x26000 版本。
- RAM 区按 S140 7.3.0 参考布局从 0x20007C00 开始。
- UF2 使用 XIAO Sense board-app ID 0x28860045；与通用 nRF52840 UF2 family 0xADA52840 均由 Adafruit bootloader 接受。
- GPREGRET 0xA8 请求原 Bootloader BLE OTA；尚待实机验证。

## 2026-12-02 SuperMini V0.4 BLE DFU 包

- 新增 Adafruit nrfutil DFU ZIP，dev-type 0x0052、S140 7.3.0 sd-req 0x0123，仅包含应用。
- CI 检查 UF2 往返、DFU ZIP manifest/application.dat/application.bin 结构和 SHA256。
- BLE OTA 实机连接与升级仍待用户验收；应用层 BLE 照片传输尚未开发。
- 不覆盖 Bootloader、SoftDevice、MBR、UICR；原始 CURRENT.zip 不入库。


## 2026-12-02 BLE DFU ZIP CI 检查修正

- 首轮包生成成功，但结构测试误将包内文件名写死为 application.bin/application.dat；实际 Adafruit nrfutil 以固件名命名文件。
- 修正为校验唯一 .bin / .dat 和 manifest.json；不改变 DFU 包内容。


## 2026-12-03 SuperMini BLE PhotoFrame V0.5（研发分支）

- 新增 Nordic nRF5 SDK BLE NUS 外设，广告名称 EPaper-PhotoFrame。
- 图像格式限定 GDEM0397F81 800×480 2bpp，96,000 bytes；DATA 分包序号、长度和 CRC32 校验；每 8 包发状态通知。
- CRC32 移至主循环；完整帧验证后断开 BLE 再刷新屏幕，传输中断或校验失败保留原图。
- 新增 NUS DFU 命令、D3 上电 3 秒 GPREGRET 0xA8、四色条测试、RGB 状态灯、UART 日志。
- 新增 PC Bleak 上传工具、主机协议测试、Nordic SDK ARM GCC 构建、USB UF2 与 BLE DFU 包。
- 编译 CI 和实机 BLE/屏幕测试待验证；不合并 main。
