# 墨水屏相框 Android App

适用于 Android 13 及以上。首版面向一台运行 V0.5 固件的 XIAO nRF52840 Sense 相框，使用 GDEM0397F81 800×480 四色屏。

- **照片**。从系统相册选图，旋转 90°，裁剪铺满或完整显示。拖动四色预览可以移动裁剪位置。点「发送到相框」后允许「附近的设备」权限，App 自动寻找 `EPaper-PhotoFrame`。收到 CRC 确认后由相框刷新，实际结果以屏幕为准。
- **相框**。查询状态或刷新四色条。操作前请断开 nRF Connect；屏幕刷新期间相框会短暂停止广播。

App 使用系统照片选择器，照片在手机上处理。BLE 协议与 V0.5 相同，发送 96,000 字节原始四色帧，分组等待累计确认。蓝牙断开或传输异常后可以重新发送。

## 编译

需要 JDK 17、Android SDK Platform 35、Build Tools 35.0.1 和 `zip`。设置 `ANDROID_HOME` 后，在仓库根目录执行 `bash android-app/build.sh`。脚本先运行 JVM 协议测试，再构建并验证签名 APK，输出位于 `android-app/out/`。

GitHub Actions 的 **Android Photo Frame APK** 工作流上传 APK 和 SHA256。APK 使用调试签名。不同构建环境生成的调试密钥可能不同，首次试装可直接安装，跨密钥升级时需先卸载旧测试版。

## v0.2 日常换图

1. 在系统相册打开一张照片，点「分享」→「墨水屏相框」。也可以在 App 内选图。
2. 在「照片」页旋转、选择裁剪铺满或完整显示。裁剪模式下用缩放滑块放大，再拖动预览移动构图。
3. 看好四色预览再发送。设备确认 CRC 后，App 将实际发送的四色帧保存在手机的「记录」中，最多 20 条。打开一条可预览和重发。

## Toast 功能对照

参考 [Insta360 Toast 官方产品页](https://www.insta360.com/cn/product/insta360-toast) 和 [发布说明](https://news.insta360.com/toast/)。

| 体验 | 项目实现 |
|---|---|
| 从系统相册直接分享、缩放、移动构图 | Android v0.2，兼容现有 V0.5 BLE 协议 |
| 回看已发送照片 | Android 本地保存最近 20 张已通过 CRC 的帧 |
| 相框机内相册、离线换图、定时轮播 | 固件需增加存储、照片索引和命令，容量按选定 Flash 核算 |
| 按键快速预览 | 需在 GDEM0397F81 上验证可用的快速刷新波形与画面质量 |
| 异地投图、云相册 | XIAO BLE 原型需联网网关，可用 NAS／HA 作为照片源和任务入口 |
| 屏幕颜色 | 本项目使用 GDEM0397F81 的四色调色板 |

CRC 通过表示相框已接收图像。最终显示以相框屏幕或固件刷新状态为准。

## v0.3 九针驱动板联调

在「相框 → 接线与自检」查看按丝印排列的接线表。SPI 数据 SDA 接 D10，SCK 接 D8，RST 接 D1，DC 接 D9，BUSY 接 D0，共地并用 3.3 V 供电。V0.5 的片选是 D7。若断电通断测量确认 CS1 连到本屏 FPC 的 CSB，则 D7 接 CS1，未用的 CS2 留空。板号、FPC 插入方向和 CS1/CS2 的板内连线需以驱动板正面或测量为准。

App 提供接线和当前状态复制。四色条命令已受理时，等待屏幕刷新后再查状态；错误 7 时通过 D6 UART 查看 BUSY 超时阶段。

## v0.4 2.7B V1 蓝牙诊断

先给 XIAO 刷 `xiao-sense-270c-ble-diagnostic.uf2`（S140 7.3.0）。在「相框」点「2.7B V1 · 读取诊断」，确认看得到 `EPaper-270C-Diag`。核对屏幕排线后点「运行三色条」；固件拍下各阶段 BUSY 电平，刷新期间暂时断开 BLE，恢复广播后 App 自动重连同一台设备读取本次结果。可以复制状态发给开发者。正常相册通过独立的 `EPaper-PhotoFrame` 广播运行。

诊断仍用 D8/SCK、D10/MOSI、D1/RST、D9/DC、D7/CSB、D0/BUSY。驱动板用稳压 3.3 V 并和 XIAO 共地。在断电状态确认九针板使用哪路片选、FPC 触点朝向及板子是否适配这款 V1 屏。BUSY 在命令后应先低后高；单独读到高只是输入电平，无法确认屏幕在线。0x07 表示观察到完整流程，最后需看屏幕上实际色带。

构建诊断 UF2：设置 `SDK_ROOT` 指向 Nordic nRF5 SDK 17.1.0，将 ARM GNU Toolchain 加入 PATH，再执行 `bash firmware/nrf52840/supermini_ble_v0_5/build_270c_diag.sh`。App 和普通 V0.5 BLE 固件使用既有构建入口。
