# 5W Qi 底座 + 10F 超级电容终端：三 PCB 电源架构（Rev.A 0.5 修订）

> 当前用户已确认参数优先级高于本仓库早期草稿：主控 mini52840-V1.0 插接式；终端单颗 10F / 2.7V 超级电容；底座单节 18650 / 3500mAh；Qi 5W；自动底座/脱离模式。早期版本中的 2×10F 串联、21700 电池均不再是当前 Rev.A 选型。

## PCB-A：显示与主控板
- mini52840-V1.0（nRF52840-QIAA-R7）两排 1×7 / 2.54mm 插接。
- 保留 SWDIO/SWDCLK/RESET/GND/VTref；VTref 接实际 SoC VDD。
- 屏幕目标 GDEM0397F81 / SSD2677 / 800×480 四色；24P/0.5mm FPC。
- AP63203WU-7 从 5V_SYS 产生 3.3V/2A；官方 pinout 1=FB、2=EN、3=VIN、4=GND、5=SW、6=BST。
- 屏幕 FPC pinout、电源偏压和 contact side 尚未由 GDEM0397F81 完整规格书确认，不能生产。

## PCB-B：Qi RX + LTC4041 + 单颗超级电容
- 5W Qi RX 输出 5V，进入 LTC4041 VIN。
- LTC4041 给单颗 10F / 2.7V 超级电容充电；CAPSEL 拉低，BAL 不接。
- Rev.A 目标电压约 2.4V（CAPFB 分压）；充电电流目标约 500mA（R_PROG=4k 初值）。
- LTC4041 VSYS 输出 5V_SYS 给 PCB-A；C_SYS 必须选定具体器件并确保 5V 偏压下有效容量不少于 100µF。
- 超级电容 MPN/ESR/漏电/额定脉冲电流/外形/引脚间距未锁定。Qi RX 模块或 BQ51013B 芯片级接收方案需二选一并锁定匹配线圈。

## PCB-C：USB-C + 18650 + Qi TX
- 电池：单节 18650，3500mAh，带独立保护；NTC 贴近电芯并接 BQ25895 TS。
- BQ25895：VBUS 接 USB-C 输入，BAT 接 18650，SYS 提供 3.5–4.5V power-path rail，PMID 在无 VBUS 且 OTG 已使能时提供 5V boost。
- 底座 MCU（STM32C011F6P6TR 候选）必须从 BQ25895 SYS 经独立低静态电流 3.3V regulator 常供电。不能从 Qi TX 的 MUX_5V 输出给 MCU 供电，否则 MCU 需要自己先开启的 OTG 电源无法冷启动。
- USB-C 5V 与 BQ25895 PMID OTG 5V 通过 TPS2121 选择，USB 优先，输出给 5W Qi TX。
- TUSB320 读取 Type-C Rp 电流能力；MCU 按实际档位设置 BQ25895 输入/充电限流。不能假定每个 USB-C 端口都支持 5V/3A。

## 自动模式
1. 稳定检测到 Qi RX Power-Good 且（可选）霍尔确认入座：进入 DOCKED，允许 NAS/HA 轮播并给超级电容充电。
2. Qi RX 消失后去抖 100–500ms：停止轮播，进入 PORTABLE_SESSION。
3. 超级电容电量允许时启动 BLE 接收；照片分块、长度和 CRC 完整后才提交刷新。
4. 等待 BUSY_N 结束，保留墨水屏画面；低能量/超时后关闭 BLE 并休眠。
5. 再次入座后恢复轮播并补充超级电容。

## 当前未锁定项
- mini52840-V1.0 板外形、排针行距、厚度和测试焊盘坐标。
- GDEM0397F81 正式 24-pin FPC 针脚、Pin-1、接触面及 VPP/VDDD/VCOM 等供电细节。
- 单颗 10F 超级电容具体型号/ESR/机械尺寸。
- Qi RX/TX 模块、线圈、FOD/热保护的具体料号和外形。
- BQ25895/TUSB320/TPS2121/STM32C011 原理图级设计和所有外围元件。
- 18650 保护、NTC、Holder 尺寸、最大放电电流。
- 三板 PCB layout、KiCad ERC/DRC、Gerber。

**Gerber gate：**必须先有真实 .kicad_pcb，完成 KiCad 原生 ERC/DRC、独立 Gerber viewer 检查、BOM/CPL/钻孔和 SHA-256；当前没有生产 Gerber。
