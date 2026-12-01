# mini52840-V1.0 接口与 Rev.A GPIO 审计

状态：**厂家原理图针脚编号已逐项核对；GPIO 项目用途仍是候选，未做实物导通、上电或 KiCad ERC/DRC。**

证据来源：用户提供《Xiao52840_原理图_1.0.pdf》第 1 页及其中 U19/U9 局部原图。请以原图中的 U19 物理 pin number 为准，不能按网名排列顺序猜测。

## 1. 主控模块已确认信息

- SoC：nRF52840-QIAA-R7
- 外部 QSPI Flash：W25Q16JVUXIQ，2 MiB（原理图标注）
- 外部接口：U19、U9，各 1×7、2.54 mm；两排组成 2×7 插接接口
- USB-C；板载 LGS4056HDA 电池充电管理；RS3236-3.3YUTDN4 线性稳压器（原理图标注 3.3 V / 300 mA）
- SWDIO、SWDCLK、RESET、GND 独立测试焊盘
- NFC 天线引脚：P0.09/NFC1、P0.10/NFC2；不是 U19/U9 排针引脚
- P0.20–P0.25 用于板载 QSPI Flash，不分配给屏幕或传感器

机械尺寸、两排针中心距、板厚、插接方向、测试焊盘坐标仍需厂家 PCB/机械图确认。

## 2. 厂家排针逐针映射

### U19（1×7）

**厂家原图 pin 1 在最下方，pin 7 在最上方。**左侧网络标签从上到下为 002、003、028、029、004-SDA、005-SCL、111-TX。由此得到：

| 排针针号 | 厂家网络标识 | nRF GPIO | Rev.A 候选用途 |
|---:|---|---|---|
| 1 | 111-TX | P1.11 | EPD_PWR_EN |
| 2 | 005-SCL | P0.05 | QI_GOOD |
| 3 | 004-SDA | P0.04 | HALL_N |
| 4 | 029 | P0.29 | CAP_ADC |
| 5 | 028 | P0.28 | CAP_GOOD |
| 6 | 003 | P0.03 | EPD_RST |
| 7 | 002 | P0.02 | EPD_BUSY |

**更正说明：**PR #3 早期草稿曾把 U19-2 与 U19-3 对调；本表已按厂家原图修正。U19-2=P0.05/SCL，U19-3=P0.04/SDA。GPIO 用途是项目分配，并非厂家规定。

### U9（1×7）

| 排针针号 | 厂家网络标识 | nRF GPIO | Rev.A 候选用途 |
|---:|---|---|---|
| 1 | VBUS | — | 模块 USB VBUS |
| 2 | GND | — | GND |
| 3 | 3V3 | — | 模块 3.3 V LDO 输出 |
| 4 | 115-MOSI | P1.15 | EPD_MOSI |
| 5 | 114-MISO | P1.14 | EPD_DC（仅在屏幕写 SPI、不需要 MISO 时复用） |
| 6 | 113 | P1.13 | EPD_SCK |
| 7 | 112-RX | P1.12 | EPD_CS |

## 3. 额外测试焊盘/功能

| 厂家标识 | nRF 引脚/功能 | 用途说明 |
|---|---|---|
| 031 | P0.31 | ADC/通用测试点候选 |
| 015 | P0.15 | 通用测试点 |
| 019 | P0.19 | 通用测试点 |
| 101 | P1.01 | SYS_GOOD 候选 |
| 103 | P1.03 | CAP_FAULT 候选 |
| 107 | P1.07 | 通用测试点 |
| 105 | P1.05 | 通用测试点 |
| 010 | P0.10/NFC2 | NFC 天线端 |
| 009 | P0.09/NFC1 | NFC 天线端 |
| SWDIO | SWDIO | 烧录/调试 |
| SWDCLK | SWDCLK | 烧录/调试 |
| 018-RST | P0.18/nRESET | 复位 |

P0.09/P0.10 连接 NFC 天线网络时，不得再当作普通 GPIO 使用。NFC 匹配元件与天线布局需按 Nordic 参考设计和实测调谐。

## 4. 供电域注意事项

nRF52840 Product Specification v1.1 第 46、61–64 页区分 normal voltage mode 与 high voltage mode：

- Normal mode：VDD 与 VDDH 接同一供电电压。
- High-voltage mode：外部电源接 VDDH，VDD 由片内 REG0 输出；GPIO 高电平参考 VDD。
- High-voltage mode 下 REGOUT0 决定 VDD 输出电压；复位默认值为 1.8 V，3.3 V 对应 REGOUT0 字段值 5。

因此 Rev.A 不把“U9-3=3V3”直接作为 SWD VTref 或 GPIO 电平的无条件依据。需从厂家完整原理图追踪 SoC VDD/VDDH 网络，并在样板上分别测量 U9-3、SoC VDD 测试点、VDDH；确认供电模式及 REGOUT0 配置后，才连接 3.3 V 屏幕逻辑和外部上拉。SWD VTref 必须接实际 SoC VDD。

模块原理图标注的 3.3 V / 300 mA 是外部 LDO 输出指标，不等于可供 SSD2677 面板高压电源使用；SSD2677 的 VGH/VGL/VDH/VCOM 等必须由其专用驱动电源电路产生。

## 5. 未验证事项

- [ ] 排针编号方向、板正反面、板间距、板厚、机械尺寸
- [ ] U19/U9 与实物焊盘逐针导通
- [ ] U9-3 的最大持续/峰值电流及热性能
- [ ] SoC VDD/VDDH 的实际供电连接、启动配置和实测电压
- [ ] P1.14 作为 EPD_DC 的固件/硬件验证
- [ ] GPIO 上拉电压与屏幕 BUSY_N 电平兼容性
- [ ] NFC 天线调谐与 Qi 线圈共存
- [ ] KiCad 原生 ERC/DRC、PCB 布局及 Gerber

在这些检查完成前，本文件是接口审计和候选分配，不是可直接投板的制造资料。
