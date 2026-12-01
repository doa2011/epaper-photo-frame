# Changelog / 研发记录

## 2026-12-01 — Rev.A 0.5 电气审查与 pinmap 更正

- 放大复核用户上传的 mini52840-V1.0 厂家原理图 U19：pin 1 在底部；U19-2=P0.05/SCL，U19-3=P0.04/SDA。修正 PR #3 早期文档的 I²C 两针对调问题。
- U9 映射保持：1=VBUS、2=GND、3=3V3 LDO、4=P1.15/MOSI、5=P1.14/MISO、6=P1.13/SCK、7=P1.12/RX。
- 重新审计 Rev.A 0.4 ZIP：包含 3 份 .kicad_sch，但无 .kicad_pcb；3 份 .kicad_pro 是空 JSON。此前结构自检不等于 KiCad ERC/DRC，当前没有生产 Gerber。
- AP63203WU-7 引脚编号经 Diodes 官方 DS41326 Rev.3-2 复核：1=FB、2=EN、3=VIN、4=GND、5=SW、6=BST；Rev.A 0.4 这组编号本身正确，撤销此前误疑。
- LTC4041EUFD 引脚顺序与 ADI 数据手册一致；C_SYS 必须至少 100 µF 有效容量，原 C2 无 footprint，必须选具体器件和封装。
- 纠正 PCB-C 冷启动电源环路：dock MCU 应从 BQ25895 SYS 经 3.3 V regulator 常供电；PMID 只作为 OTG 5 V 源，和 USB 5 V 经 TPS2121 选择后供 Qi TX。
- 按用户已确认 Rev.A 参数统一：终端单颗 10 F / 2.7 V 超级电容；底座单节 18650 / 3500 mAh。此前 2×10 F / 21700 方案仅为旧候选，不再作为当前 Rev.A。
- 新增 10 F 超级电容能量/续航初算脚本和 4 项单元测试，全部通过。
- Good Display 官方页确认 GDEM0397F81：800×480、SSD2677、四色、24-pin/0.5 mm FPC、典型 66 mW、全刷 21 s；FPC 逐脚仍待正式规格书/实物确认。

### 验证状态

- 本地 Python power budget tests：4/4 passed。
- KiCad CLI：当前运行环境未安装；apt 仓库更新超时，未能执行 KiCad 原生 ERC/DRC。
- PCB layout：尚未生成真实 .kicad_pcb。
- Gerber/Drill：未生成。
- 实机、Qi 5 W 热/功率、超级电容 ESR/峰值电流、屏幕刷新：均未验证。
- 本轮仍为工程审查，不是可投板版本。
