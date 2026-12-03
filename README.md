# E-Paper Photo Frame | 墨水屏电子相册

面向群晖 DSM7、Home Assistant 和手机离线电子拍立得的局域网照片平台。照片默认留在本地。

## 工作原理

只读照片目录 → EXIF/裁切/抖动 → 屏幕专用编码 → 完整帧校验 → 传输 → 刷新确认。提交、设备确认与物理显示必须区分。固件侧规划将板卡 HAL、屏幕、通信、供电、应用模式和可选功能解耦；断连保留旧图。

## 当前进度

- Python 图像转换、通用三/四色编码、照片目录、HTTP 预览、基础 WebUI、Docker 已有原型。
- 上一基准提交 729c351 的 Python 3.11/3.12 各 28 项测试及 Docker smoke 均通过：[Python CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46103850019)、[Docker CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46103850122)。
- 新增配置规划器、12 个测试方法和参数化配置 CI。新提交的 CI 结果以 [Actions](https://github.com/doa2011/epaper-photo-frame/actions) 为准。
- 本分支已有 SuperMini V0.5 实验性 UF2 / BLE DFU 固件，交叉编译与主机协议测试通过；实机、正式 HA 集成及本分支手机 App 尚未验收。配置规划器产物仍是 JSON，不是固件。

上一轮 6538193 的 [Python CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46127946524) 两个版本各 40 项通过，[配置 CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46127946451) 12 项通过，[Docker CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46127946478) 通过（已查 jobs 日志）。本轮新增首个无源候选配置及回归测试，结果待 Actions。

## nRF52840 首选便携固件路线

用户确认 nRF52840 为首选，先从 PCA10056 DK + GDEM0397F81 (SSD2677) 开始。新增真实屏幕诊断编译 CI，包含 GDEM0397F81、GDEY116F51 (SSD2677) 和 GDEM0213B74 (SSD1680)，基于 GxEPD2 1.6.7，结果待 Actions。诊断不含 BLE/NFC、无源取电或完整图像传输；不发布未核对许可证与刷写布局的二进制。详细构建命令、引脚、限制见 [nRF52840 编译验证](docs/NRF52840.md)。正式统一通信固件继续评估 Nordic NCS/Zephyr；保留 ST25DV、TN2115S2、TN2115H 等备用路线，及 NAS/HA 原有功能。

基准 780dd72 已重新核实：配置 13 项、Python 3.11/3.12 各 41 项通过、Docker smoke 通过（[配置 CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46135803419)、[Python CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46135803404)、[Docker CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46135803412)）。

## 配置组合（候选，非硬件支持承诺）

| 模式预设 | 主控候选 | 屏幕候选 | 通信 | 供电 |
|---|---|---|---|---|
| frame-usb | ESP32-S3 | GDEY116F51 | Wi-Fi + BLE | USB |
| polaroid-ble | nRF52840 | 通用 400×300 | BLE | 电池 |
| polaroid-hybrid | nRF52840 | 通用 400×300 | NFC 唤醒 + BLE | 电池 |
| polaroid-tn2115s2 | TN2115S2 | GDEM0397F81 800×480 | NFC | 无源 |
| polaroid-passive | 专用无源 NFC 设备 | 通用 200×200 | NFC | 无源 |

候选主控能力表见 firmware_config.py。TLSR8258/8359、EFR32BG22/MG21/MG22、CH592、DA14531、ESP32/C3/C6、nRF52832 等仅为规划选项；未验证具体板卡、引脚、存储、工具链及通信协议。内置 NFC Tag 不等于无源屏幕供电。OpenEPaperLink 和免刷原厂价签将作为独立协议适配层，未实现。所有屏幕候选见 device_profiles.py；小屏通用规格不代表实际驱动。四色容量只是按行对齐的理论值。

## 如何生成配置

Python 3.11/3.12，项目目录执行：

```sh
python -m pip install -r requirements.txt
python firmware_config.py --preset frame-usb
python firmware_config.py --preset polaroid-tn2115s2 --output nfc-plan.json
python firmware_config.py --preset polaroid-hybrid --output manifest.json
python -m unittest discover -s tests -v
```

自定义 config.json 示例：

```json
{"chip":"esp32-s3","panel":"gdey097f91","mode":"hybrid","power":"usb","transports":["wifi","ble"],"features":["http","timer"]}
```

```sh
python firmware_config.py --config config.json --output manifest.json
```

配置器拒绝当前能力模型中不兼容的选择，例如 BLE-only 主控选择 Wi-Fi、无源 NFC 选择定时轮播、未选 Wi-Fi 却选 MQTT。配置规划器的 buildable=false 仅描述通用配置组合尚未接入真实构建，不否定下方独立 V0.5 固件工作流。不要使用配置清单刷机；具体刷写地址及限制见对应固件说明。

Actions 的 Firmware configuration plan 工作流在工作流进入默认分支且支持手动触发后可选择预设或自定义 JSON。现有研发分支 push/PR 自动校验，生成 manifest.json 和 SHA256SUMS，均非固件。暂不需要合并主线。

## NAS 与 HA

[DSM7 Docker 部署及验收](docs/DSM7.md)。HA 服务、BLE/NFC 手机写入、设备队列和轮播仍待开发。

## 硬件证据

[首个无源 NFC 目标与验证清单](docs/NFC.md)：TN2115S2 + GDEM0397F81，仅配置候选，尚无可刷固件。

用户报告 TLSR8359、JD79665，照片提示 GD25Q16E（2 MiB）。实际 FPC、GPIO、Flash 布局、色数未验证。SSD2677 的 960×672、960×640、960×680 候选屏幕需分别核实初始化、BUSY、映射、扫描方向和供电。参考 [ATC_TLSR_Paper](https://github.com/atc1441/ATC_TLSR_Paper)、[GxEPD2](https://github.com/ZinggJM/GxEPD2)、[hass-ble-esl](https://github.com/eigger/hass-ble-esl)。复用前检查许可。没有实机测试。

研发仅在 feature 分支进行，不自动合并。[PR #1](https://github.com/doa2011/epaper-photo-frame/pull/1)。


2026-11-28：首轮 nRF52840 矩阵在 DFU 打包阶段缺少 `adafruit-nrfutil`，见 [CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46142082395)。修复固定 Python 3.11 与 adafruit-nrfutil 0.5.3.post16，待 CI 验证；尚无实机结果。

## 2026-11-29 编译证据复核

基准 `a0d3bfd`：DFU 工具依赖修复后，三个 nRF52840 DK 屏幕诊断目标均编译成功（[CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46145593692)）。实际 jobs 日志记录如下：

| 屏幕 | 程序空间 B | 静态 RAM B | 状态 |
|---|---:|---:|---|
| GDEM0397F81 | 67044 | 10684 | 诊断编译通过 |
| GDEY116F51 | 67044 | 11004 | 诊断编译通过 |
| GDEM0213B74 | 67692 | 9204 | 诊断编译通过 |

三个上传产物仅为约 803–804 B 的编译证据压缩包，不是可刷写固件。GDEM0397F81 的 96000 B 完整帧若另行常驻 RAM，按诊断日志的剩余 226884 B 估算尚余 130884 B，未计 BLE 栈、线程及运行时开销，不代表正式固件内存验证。下一步需确认许可证、链接地址、板卡引脚和实际固件产物，再进行外供电色条测试。

同一基准 [Python CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46145593681) 3.11/3.12 各 41 项通过，[配置 CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46145593682) 13 项通过，[Docker CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46145593703) smoke job 通过。未进行实机、BLE/NFC 或 DSM7 实际部署验收。


## 2026-12-02 SuperMini USB 实验诊断

首版 V0.2 曾同时输出 S140 v6/v7 两种候选地址。用户随后提供原厂 CURRENT.zip，确认实际硬件为 XIAO nRF52840 Sense + UF2 Bootloader 0.6.1 + S140 7.3.0。V0.2 的 0x26000 文件不适用，已由 V0.3 仅保留 0x27000 的 S140 7.3.0 应用替代。详见 [原厂环境核验及 V0.3 说明](firmware/nrf52840/supermini_uf2/README.md)。

### V0.3 原厂环境与编译边界

- 原厂 `CURRENT.zip` 已确认 Bootloader 0.6.1 / S140 7.3.0 / Sense Board-ID。
- 仅构建 `APP_BASE=0x27000`，RAM 从 `0x20007C00` 起；UF2 使用 board-app ID `0x28860045`。
- 原导出镜像显示 SoftDevice 已存在，应用区擦除态；不重刷 Bootloader/SoftDevice/MBR/UICR。
- GPREGRET 0xA8 BLE DFU 请求入口仍需实机验证。


### V0.4 BLE DFU 包

已在匹配的 S140 7.3.0 应用 HEX 上生成 BLE DFU ZIP（dev-type 0x0052 / sd-req 0x0123），与 USB UF2 分开提供。通过 P0.29 + RESET 请求原厂 Bootloader BLE OTA。此为 Bootloader 级应用升级，不等于应用内 BLE 传图；实机 OTA 仍待验证。详见 [SuperMini V0.4 使用说明](firmware/nrf52840/supermini_uf2/README.md)。


V0.4 首轮 CI 中 DFU ZIP 结构测试误判了 Adafruit nrfutil 的文件命名（固件名.bin/.dat，而非 application.bin/.dat）；已修正检查，不涉及固件或 DFU 参数变更。

## 2026-12-03 SuperMini BLE PhotoFrame V0.5

新增 firmware/nrf52840/supermini_ble_v0_5，基于 Nordic nRF5 SDK 17.1.0 BLE NUS 示例架构，面向 XIAO nRF52840 Sense + 原机 S140 7.3.0 + GDEM0397F81 800×480 四色屏。广播名 EPaper-PhotoFrame，nRF Connect 可扫描，NUS RX/TX UUID 和 96 KB 图像协议见 V0.5 使用说明。

本次提交包括 BLE peripheral/NUS、96,000-byte 2bpp 帧接收、分片序号与每 8 包状态通知、CRC32 主循环校验、断连/坏帧不刷新、屏幕刷新后恢复广播、DFU 请求、四色条测试、PC Bleak 上传脚本和 CI。构建结果与实机状态须以 Actions 和后续验收为准；S140 7.3.0 运行兼容性、MTU/吞吐、GPIO 和屏幕刷新仍需实机测试。当前无 BLE 配对/加密，不作为量产固件。

### V0.5 构建证据与当前能力矩阵

基准 `4b55ea9`：[固件与主机协议 CI](https://github.com/doa2011/epaper-photo-frame/actions/runs/46934067128) 两个 jobs 均成功；[固件包](https://github.com/doa2011/epaper-photo-frame/actions/runs/46934067128/artifacts/15635888526) 与 [主机测试证据](https://github.com/doa2011/epaper-photo-frame/actions/runs/46934067128/artifacts/15636203152) 已核实存在，未过期。

| 板卡 / 屏幕 | 通信 / 供电 | 证据 |
|---|---|---|
| XIAO nRF52840 Sense / GDEM0397F81 | BLE / 外供电测试目标 | 编译、主机协议测试通过；实机待验 |
| nRF52840 DK / GDEM0397F81、GDEY116F51、GDEM0213B74 | SPI 诊断 / 外供电 | 历史诊断编译通过；实机待验 |
| TN2115S2 / GDEM0397F81 | NFC / 无源 | 候选 |
| 其他组合 | 按配置规划器 | 候选，不承诺可编译 |

独立 Android 研发分支为 [feature/android-photo-app](https://github.com/doa2011/epaper-photo-frame/tree/feature/android-photo-app)，不代表本分支已集成或实机通过。
