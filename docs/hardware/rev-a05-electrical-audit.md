# Rev.A 0.5 电气审查（Gerber 前置 gate）

日期：2026-12-01。基线：Rev.A 0.4 ZIP。**本文件不是生产 PCB，也不代表 Gerber 已验证。**

## 1. Rev.A 0.4 实际文件审计

- ZIP 内有 PCB_A/B/C 三份 .kicad_sch。
- 三份 .kicad_pro 都只有空 JSON {}。
- ZIP 内没有 .kicad_pcb，没有板框、封装放置、铜箔、过孔或走线。
- 生成器自检的 pin/net 数量不能称为 KiCad ERC、DRC 或 Gerber 检查。
- 生成器使用的通用块状符号电气类型不足以做可靠 ERC；需改为真实器件符号/电气 pin type。

## 2. mini52840-V1.0 接口复核

厂家 U19/U9 两组 1×7、2.54 mm。U19 pin 1 位于底部，正确映射为：
1=P1.11/TX；2=P0.05/SCL；3=P0.04/SDA；4=P0.29；5=P0.28；6=P0.03；7=P0.02。
U9：1=VBUS；2=GND；3=3V3 LDO；4=P1.15/MOSI；5=P1.14/MISO；6=P1.13/SCK；7=P1.12/RX。
P0.09/P0.10 是 NFC1/NFC2 焊盘；P0.20–P0.25 用于板载 W25Q16JVUXIQ 2 MiB QSPI Flash。

nRF52840 High Voltage mode 下 GPIO 高电平由 SoC VDD/REGOUT0 决定；REGOUT0 复位默认 1.8 V，3.3 V 对应字段值 5。模块外部 RS3236 3.3 V LDO 与 SoC VDD 不是同一节点。SWD VTref 必须接实际 SoC VDD；上电后需读回/配置 REGOUT0 并实测，之后才能连接 3.3 V 屏幕逻辑。

## 3. GDEM0397F81 / SSD2677

Good Display 官方产品页确认：3.97 inch、800×480、四色黑/白/红/黄、SSD2677、SPI、24-pin 0.5 mm FPC、外形 96.62×56.24×1.0 mm、典型功耗 66 mW、全刷 21 s / 快刷 12 s。GxEPD2 存在 GxEPD2_397c_GDEM0397F81 驱动选择项，标注 SSD2677 / FPC7750。

**但目前手头的 24-pin 信号表来自另一块 SSD2677 驱动板，不等于已确认的 GDEM0397F81 裸屏 FPC pinout。** pin 1、接触面、锁扣方向、VDDIO/VDD/VDDD/VPP/VSH/VGH/VSL/VGL/VCOM/GDR/RESE 等电源/偏压网络必须对照 GDEM0397F81 正式规格书和实物确认。未确认前 J3 与高压网络不能作为生产连接。

## 4. PCB-A 电源

- AP63203WU-7 官方 pin map：1=FB、2=EN、3=VIN、4=GND、5=SW、6=BST；Rev.A 0.4 编号正确。
- AP63203 为固定 3.3 V / 2 A，VIN 3.8–32 V；5 V SYS 输入满足最低输入电压。
- SSD2677 外部升压/偏压电路仍需按 GDEM0397F81 规格书逐脚核对，不能把其他板卡 pinout 套用。

## 5. PCB-B：单颗 10 F 超级电容

当前用户确认参数：**单颗 10 F / 2.7 V**，终端不装锂电池。LTC4041 单电容配置：BAL 不接、CAPSEL 拉低；Rev.A 目标充电电压约 2.4 V。R_PROG=4 kΩ 对应约 500 mA 充电设定；R_S=33 mΩ 对应约 0.76 A 输入限流估算。

LTC4041 pin 1–25 顺序经 ADI 数据手册核对正确。其 VSYS 输出需要至少 100 µF 有效容量；Rev.A 0.4 的 C2 没有 footprint，必须选择具体聚合物电容或经 5 V DC-bias 降额后仍满足有效容量的并联 MLCC。XAL5030-222 2.2 µH 为 ADI 推荐系列之一，需按 Coilcraft land pattern 确认 footprint。

初算：按 10 F、2.4 V 充电、假设 1.5 V 截止、85% 转换效率，理想可用能量约 14.92 J；面板标称 66 mW 时理论约 226 s，5 V/0.5 A（2.5 W）时约 6 s。66 mW 是屏幕典型值，不是整机峰值；必须实测刷新电流波形、超级电容 ESR、温升和低温性能。

## 6. PCB-C：18650 底座与冷启动环路

用户已确认底座电池为单节 **18650 / 3500 mAh**，不再使用旧文档中的 21700。

Rev.A 0.4 发现启动环路：dock MCU 由 MUX_5V 经 3.3 V regulator 供电，但 MUX_5V 在电池模式又依赖 MCU 打开 BQ25895 OTG，可能无法冷启动。

修正拓扑：
- BQ25895 SYS power-path rail → 独立低静态电流 3.3 V regulator → dock MCU 常供电。
- BQ25895 PMID 在无 VBUS 且 OTG 已使能时输出 5 V。
- USB-C VBUS 5 V 与 PMID OTG 5 V 经 TPS2121 选择，输出供 Qi TX。
- MCU 从 SYS 先上电，再通过 I²C 配置 BQ25895 OTG/输入限流及 TX_EN；控制器不得从自己控制的 Qi TX 5 V 输出取电。
- TUSB320 读取 Type-C Rp 电流档，MCU 按实际能力配置输入限流；不能默认任意 USB-C 口可供 5 V/3 A。
- 18650 电池保护、NTC、Holder/弹片尺寸和最大放电电流仍需锁定。

## 7. Gerber 验收门槛

1. 三块真实 .kicad_pcb、非空 .kicad_pro、原理图、footprint library 齐全。
2. IC pinout/package/land pattern 按官方 datasheet 核对；连接器 pin 1、接触面、pitch、厚度、机械尺寸确认。
3. 电源电流、压降、温升、去耦、开关热环路、地回流、超级电容 ESR 完成校核。
4. KiCad 原生 ERC 无未豁免错误；DRC 无未豁免错误；豁免逐项记录。
5. 导出 Gerber X2 + drill；用独立 viewer 检查板框、铜层、阻焊、钢网、钻孔、丝印、孔位和尺寸。
6. 输出 BOM、CPL、板厂 stackup/工艺说明和 SHA-256。

当前不满足第 1、2、4、5 项；本轮不生成或冒称生产 Gerber。
