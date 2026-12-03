# 墨水屏相框 Android App

适用于 Android 13 及以上。首版面向一台运行 V0.5 固件的 XIAO nRF52840 Sense 相框，使用 GDEM0397F81 800×480 四色屏。

- **照片**。从系统相册选图，旋转 90°，裁剪铺满或完整显示。拖动四色预览可以移动裁剪位置。点「发送到相框」后允许「附近的设备」权限，App 自动寻找 `EPaper-PhotoFrame`。收到 CRC 确认后由相框刷新，实际结果以屏幕为准。
- **相框**。查询状态或刷新四色条。操作前请断开 nRF Connect；屏幕刷新期间相框会短暂停止广播。

App 使用系统照片选择器，照片在手机上处理。BLE 协议与 V0.5 相同，发送 96,000 字节原始四色帧，分组等待累计确认。蓝牙断开或传输异常后可以重新发送。

## 编译

需要 JDK 17、Android SDK Platform 35、Build Tools 35.0.1 和 `zip`。设置 `ANDROID_HOME` 后，在仓库根目录执行 `bash android-app/build.sh`。脚本先运行 JVM 协议测试，再构建并验证签名 APK，输出位于 `android-app/out/`。

GitHub Actions 的 **Android Photo Frame APK** 工作流上传 APK 和 SHA256。APK 使用调试签名。不同构建环境生成的调试密钥可能不同，首次试装可直接安装，跨密钥升级时需先卸载旧测试版。
