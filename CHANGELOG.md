# 研发记录

## 2026-12-02 SuperMini UF2 V0.2

- 独立 S140 v6/v7 裸机应用，避免覆盖 MBR/SoftDevice/Bootloader 镜像。
- 物理授权入口请求 Bootloader BLE DFU，未实机验收。
- 本地 clang ARM 编译，色条/异常模拟 3 项及 UF2 校验 2 项通过；CI 待验证。
- 保留原 DK、NAS、HA 与其他硬件路线；不自动合并。
