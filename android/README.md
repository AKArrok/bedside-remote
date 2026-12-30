# Bedside 安卓锁屏遥控 · 0.5 调试版

Android 8.0 及以上。电脑仍负责解码和播放。这个客户端专门提供手机锁屏和通知栏的基础控制，原有的移动网页可以同时使用。

## 配对

1. 在电脑启动 Bedside，确认电脑与手机位于可信的私人局域网。连接使用明文 HTTP，端口固定为 17895。
2. 在手机打开 Bedside。填电脑窗口里的 IPv4 地址和六位配对码，地址不要带 http、端口或路径。
3. 点「连接并开启锁屏遥控」，按需允许系统通知。只有一个播放区时自动选择，多播放区时在应用内选定目标，不自动开始播放。
4. 上一首、播放或暂停、下一首由 Roon 返回的可用动作决定。锁屏与通知可见性由 Android 版本、厂商和手机设置决定。系统可能在后台限制局域网轮询。
5. 使用完毕，在应用内点「断开遥控」。它只停止手机连接，不会暂停电脑或取消电脑端定时。没有自动开机启动。电脑服务重启后需要重新输入配对码。

手机偏好只保存上次输入的电脑地址。会话令牌只保留在进程内。客户端直连私人 IPv4，拒绝重定向。连接中断后禁用操作，短暂重试状态读取，不重发控制请求。不要在公共网络中使用。

## 架构和权限

- [RemoteService](src/RemoteService.java) 用 Android 原生 MediaSession 发布远程播放状态，使用固定音量模式，不调用本机音频播放器。状态约每 2.5 秒更新，超过 6.5 秒未刷新时不接受控制。
- [前台服务类型](https://developer.android.com/develop/background-work/services/fgs/service-types) 为 connectedDevice，用来保持与外部电脑的网络通信。声明 CHANGE_NETWORK_STATE 以满足该类型的许可要求，程序不切换或修改用户网络。应用不需要麦克风、存储、相机或定位权限。
- [Bridge](src/Bridge.java) 只访问配对、状态和播放命令接口。系统锁屏媒体控件是否出现、后台是否持续运行、媒体按键实际路由仍需真机验证。

## 构建和测试

使用 JDK 17、Android SDK Platform 36、Build Tools 36.0.0 和 PowerShell。在本目录运行以下命令，环境变量 JAVA_HOME 和 ANDROID_HOME 需指向对应根目录。也可通过脚本的 -Jdk、-Sdk、-BuildTools 参数指定。

```powershell
.\build.ps1
javac --release 8 -encoding UTF-8 -d build/test src/Bridge.java test/BridgeTest.java
java -cp build/test local.bedside.remote.BridgeTest
```

构建脚本生成并验证 build/Bedside-debug.apk。首次构建会生成本地调试签名文件，后续构建复用。调试包只供本机开发和个人测试，请勿将调试签名用于发布。JVM 测试使用模拟的 HTTP 连接，覆盖配对、请求、重定向、过期状态和失败不重试，不模拟安卓系统。
