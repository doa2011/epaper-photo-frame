# E-Paper Photo Frame

面向 Synology DSM7 NAS Docker 与 Home Assistant 的局域网电子相册平台。照片默认留在本地网络。软件链路：只读照片源 → EXIF/裁切/抖动 → 屏幕型号编码 → 传输队列 → 设备确认。**提交成功不等于屏幕已实际显示**。

## 目标模式

- **Dock / NAS-HA 轮播**：底座或固定电源供电，NAS/HA 管理照片、顺序/随机轮播和设备状态。
- **Portable / 拍立得**：手机本地拍照、裁切、加白边/日期/文字，经 BLE 离线传输；墨水屏刷新后休眠。
- **NFC 唤醒 + BLE 传图**：nRF52840 NFC-A Tag 场唤醒，BLE 承担照片数据传输。NFC 标签唤醒不等于 NFC 无源供电，也不等于 NFC 可直接传完整照片。
- **无源 NFC 直写**：独立研究，必须按具体 NFC/屏幕协议和能量预算验证，不与 NFC-A Tag 唤醒混为一谈。

## 硬件证据与候选

| 主控/板卡 | 屏幕/驱动 | 当前状态 | 备注 |
|---|---|---|---|
| nRF52840 mini52840-V1.0（优先） | GDEM0397F81 800×480 / SSD2677 / 四色 | 候选设计 | 已复核模块 U19/U9 14 针网络；三 PCB 尚未完成 PCB layout/DRC |
| TLSR8359 | JD79665 + GD25Q16E（板照推测） | 用户提供型号/待核实 | FPC、GPIO、Flash 布局、颜色映射待实证 |
| ESP32 系列 | 多型号 SPI EPD | 候选平台 | 后续按 panel profile 接入 |
| EFR32 / CH592 / DA14531 等 | 待匹配 | 研究候选 | 不视为已支持主控 |

### nRF52840 首选路线

当前 Rev.A 插接式主控按用户提供的 mini52840-V1.0 原理图收敛：nRF52840-QIAA-R7、U19/U9 两组 1×7 / 2.54 mm 排针、板载 W25Q16JVUXIQ 2 MiB QSPI Flash、USB-C、板载充电与 3.3 V LDO。

厂家 U19 的物理 pin 1 在最下方：U19-1=P1.11/TX，U19-2=P0.05/SCL，U19-3=P0.04/SDA，U19-4=P0.29，U19-5=P0.28，U19-6=P0.03，U19-7=P0.02。U9-1..7 为 VBUS、GND、3V3、P1.15/MOSI、P1.14/MISO、P1.13/SCK、P1.12/RX。详细证据见 [mini52840-V1.0 引脚审计](docs/hardware/mini52840-v1-pinmap.md)。

nRF52840 High Voltage mode 下 GPIO 高电平由 SoC VDD/REGOUT0 决定，不可把模块外部 3V3 LDO 直接当作 GPIO 电压依据。REGOUT0 复位默认 1.8 V；接入 3.3 V 屏幕逻辑前必须配置并实测 SoC VDD。SWD VTref 必须接实际 SoC VDD。

### GDEM0397F81 + SSD2677

- Good Display 已公布：3.97 英寸、800×480、四色黑/白/红/黄、SSD2677、24-pin 0.5 mm FPC、典型功耗 66 mW、全刷 21 s。
- GxEPD2 有 GDEM0397F81 / SSD2677 驱动选择项。
- 当前掌握的 24-pin 信号表来自另一块 SSD2677 驱动板，尚未证明等同于 GDEM0397F81 裸屏 FPC。FPC pin 1、接触面、VDDD/VPP/VGH/VGL/VCOM 等电源针脚必须以该屏正式规格书/实物复核。
- SSD2677 相关外部功率电路不得在电源针脚未确认前投板。

### Rev.A 三板电源参数（用户已确认）

- 主控：普通 nRF52840 SuperMini / mini52840-V1.0，插接式；保留 SWD。
- PCB-A：主控、屏幕 FPC、SSD2677 外部功率支持电路、传感/状态接口。
- PCB-B：5 W Qi 接收 + LTC4041 + **单颗 10 F / 2.7 V 超级电容**；当前目标充电电压约 2.4 V，终端不装锂电池。
- PCB-C：USB-C + **单节 18650 / 3500 mAh** + 5 W Qi 发射；自动底座/脱离模式。
- 底座控制器必须由 BQ25895 SYS power-path rail 常供电，经独立 3.3 V regulator 上电；不能由需要 MCU 开启的 Qi TX 5 V MUX 输出反向供电。
- BQ25895 的 PMID 是电池 OTG boost 输出；USB 5 V 与 PMID 通过 TPS2121 选择后给 Qi TX。USB-C 电流能力要检测，不能默认所有电源都支持 5 V/3 A。

**注意：**较早的三板架构草稿曾写成 2×10 F 超级电容和 21700 电池；该配置与用户后来确认的 Rev.A 参数不一致，以本节的单颗 10 F + 18650/3500 mAh 为准。详细更正与 Gerber gate 见 [Rev.A 0.5 电气审查](docs/hardware/rev-a05-electrical-audit.md)。

## 软件架构

- 照片源：只读本地目录；后续适配 Synology Photos。
- 图像处理：EXIF 方向、裁切、黑白红/黑白黄/四色调色板、抖动和设备尺寸编码。
- 设备后端：BLE 直连、HA BLE、OpenEPaperLink AP、ESP32 HTTP/MQTT 等按模块组合。
- 可靠性：分块传输、长度/CRC、完成确认、原子提交、超时/重试；断连保留旧画面。
- 状态区分：已生成、已发送、设备已确认、实机显示已验证。

## 开发状态

- 仓库初始化：已提交。
- 本地图像转换原型：PR #1 开放中，未自动合并；已有 Docker smoke test 通过记录。
- 硬件架构文档：PR #2（草稿）开放中；只作为历史候选方案，需以 Rev.A 0.5 参数更正为准。
- mini52840-V1.0：U19/U9 接口映射按厂家图核对；U19-2=SCL/P0.05、U19-3=SDA/P0.04。项目用途仍为候选，需实物导通/电平测试。
- GDEM0397F81 / SSD2677：已核对官方基本规格，但 FPC pinout/接触方向/电源针脚未锁定，未驱动实物。
- Qi + 超级电容：已完成电源级数据手册复核和容量初算；尚未完成可生产原理图、PCB、KiCad ERC/DRC。
- **PCB-A/B/C 的 .kicad_pcb 尚未完成；当前没有生产 Gerber。**
- NAS Docker、HA 集成及实机验证：按后续阶段推进。

## 开发原则

- 每种主控使用其适合的合法工具链；不强制统一 SDK。
- board/profile、panel、transport、power、app_mode、features 声明式组合；无效组合在编译前拒绝。
- 预设组合和自定义组合并行；只编译所选功能。
- 独立 feature 分支和 PR；不擅自合并。
- 只报告真实编译、CI、协议和实机证据；硬件候选不标成已支持。
