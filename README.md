# Bedside Remote

**躺着听歌，用手机控制电脑上的 Roon。** 在安卓锁屏上切歌，在床头翻专辑，或让播放在这首结束时暂停。电脑仍通过原来的 DAC、耳放或扬声器播放，手机只负责遥控。

> [!IMPORTANT]
> **下载前先核对 Roon 版本**
>
> Bedside 专为 Windows 本机的 **Roon 1.8（Build 795，Stable）** 开发。打开电脑上的 Roon，进入 **设置 → 关于（Settings → About）**，核对 **Roon Core** 一栏的版本和构建号。
>
> 看到 `1.8 (build 795) stable` 即与实测版本一致。其他 1.8 构建、Roon 2.x 和运行在另一台设备上的 Core 均未验证。
>
> **Windows EXE 会在解压前检查版本。** 默认位置找不到 Roon 时，0.11.4 起可[手动选择安装目录](docs/manual.md#选择-roon-安装目录)。版本不符或无法确认时会提示并退出。GitHub 下载本身不受限制。[查看版本对照表](docs/manual.md#检查-roon-版本)

[下载 Windows x64 单文件 EXE](https://github.com/AKArrok/bedside-remote/releases/download/v0.11.6/Bedside-Windows-x64-0.11.6.exe) · [下载 Android APK](https://github.com/AKArrok/bedside-remote/releases/download/v0.11.6/Bedside-Android-0.11.6.apk) · [版本说明与校验值](https://github.com/AKArrok/bedside-remote/releases/tag/v0.11.6) · [使用手册](docs/manual.md)

**本地构建 Windows 0.11.7**　上面的公开下载仍是 0.11.6。新版 EXE 和三个 CMD 入口会先找正在运行的 Roon，再查已选位置、默认安装、注册表和快捷方式。只有都找不到时才需要选择安装目录。公开安卓包仍为 0.11.6。[Android 0.11.7 本地预览版](android/README.md#检查安卓更新)新增了独立的安卓更新检查，可与原版并排安装。[查看定位与验证结果](docs/verification.md#windows-0117-本地构建)

<p align="center">
  <img src="docs/images/android-demo.png" height="420" alt="Bedside 安卓播放页，使用虚构曲目演示封面、进度和控制键">
  &nbsp;&nbsp;&nbsp;
  <img src="docs/images/windows.png" height="420" alt="Windows 配对窗口，展示无效的示例二维码和六位码">
</p>

**本地构建 Windows 0.11.7**　上面的公开下载仍是 0.11.6。新版 EXE 和三个 CMD 入口会先找正在运行的 Roon，再查已选位置、默认安装、注册表和快捷方式。只有都找不到时才需要选择安装目录。公开安卓包仍为 0.11.6。[Android 0.11.7 本地预览版](android/README.md#检查安卓更新)新增了独立的安卓更新检查，可与原版并排安装。[查看定位与验证结果](docs/verification.md#windows-0117-本地构建)

<p align="center"><sub>安卓播放页为 0.9 演示截图，当前版底栏增加了歌词。电脑端配对信息仅作示例。</sub></p>

## 先装哪个包

| 使用方式 | 需要下载 | 适用场景 |
| --- | --- | --- |
| Android 8.0 及以上 | Windows EXE 和 Android APK | 锁屏遥控、记住电脑、封面手势 |
| 手机浏览器 | 只下载 Windows EXE | 扫码打开，无需安装手机 App |

请先确认上述版本的 Roon 能在这台电脑上正常播放。 Windows 10/11 x64 单文件版内置 Node.js、Python、Tk、二维码和本地歌词组件。首次打开会自动解压到当前用户的应用目录，以后复用。无需安装开发工具或修改 PATH。使用系统自带的 Windows PowerShell 和 .NET Framework。

## 第一次连接

1. **接入同一可信网络。** 电脑可以接网线，手机连同一路由器的 Wi-Fi。先在电脑 Roon 中选好播放区并核对音量。
2. **启动电脑端。** 双击下载的 `Bedside-Windows-x64-0.11.6.exe`。若弹出目录选择框，选中 Roon 文件夹或其中的 `Application` 文件夹，点击「检查版本」。在电脑窗口选择专用网络，填入**手机的 IPv4 地址**，可在手机 Wi-Fi 详情中找到。确认 Windows 临时放行提示。
3. **授权 Roon。** 在 Roon 的「设置 → 扩展」启用 **Bedside Remote**。第一次打开曲库时再启用 **Bedside Library**。
4. **连接手机。** 安卓 App 填**电脑的 IPv4 地址**和六位码，地址只填数字和点，勾选「记住这台电脑」。用浏览器时直接扫电脑上的二维码，或打开窗口中的完整网址并填码。
5. **确认播放区。** 点封面左上角的设备名选择要控制的播放区。连接本身不会开始播放。使用期间保留电脑端窗口，结束时点「停止遥控」。

以后双击同一个 EXE 即可复用网络设置并尝试启动 Roon，Windows 可能再次要求确认。手机 IP 变动时点「连接设置 → 更换手机地址」。电脑 IP 变动时，在安卓端用新地址重新配对。

> **从调试版升级**　v0.11.1 首次使用独立发布签名。旧调试 APK 无法直接覆盖安装。卸载旧版会清除手机上的配对与偏好，安装公开版后需要重新配对。EXE 将用户数据单独存放在 `%LOCALAPPDATA%\Bedside\data`，升级时直接换用新 EXE。旧 ZIP 用户需要重新配对，或按[迁移说明](docs/manual.md)复制已有配置。

## 更新电脑端

从 0.11.5 起，Bedside 启动后会在后台检查 GitHub 上的 Windows 正式版。配对窗口下方点「检查更新」，有新版时默认浏览器会直接打开对应的发布页。下载新 EXE 后，先关闭旧版再双击新版，原有设置会保留。0.11.4 及以前的用户需要先[手动下载一次](https://github.com/AKArrok/bedside-remote/releases/download/v0.11.6/Bedside-Windows-x64-0.11.6.exe)。

## 常用操作

| 想做什么 | 怎么操作 |
| --- | --- |
| 不看屏幕切歌 | 安卓端左右滑动封面，或用锁屏和通知栏按键。点月亮调暗界面，点「…」开启床头大按键。 |
| 听完这首就睡 | 点击计时器，选择「本首播完」、1–99 首，或自定义 1 分钟到 12 小时。电脑负责计时，需保持唤醒。 |
| 快速查找专辑 | 点放大镜浏览曲库，沿右侧字母条滑动定位。点进专辑再返回会保留原位置。 |
| 安排接下来听什么 | 上滑封面查看队列。在曲库选中曲目后，可按 Roon 提供的操作插播或追加。 |
| 查看歌词 | 安卓点底栏对话框，网页进入播放详情。支持本地 LRC、内嵌歌词、在线匹配及逐行跟随。 |
| 我的音乐 | Roon 1.8 Build 795 未提供爱心读写，显示收藏不可用。最近播放默认关闭。 |

## 连接与隐私

- 局域网使用明文 HTTP。仅在可信专用网络中使用，不要将端口映射到公网或分享配对码、二维码和会话链接。一键启动时临时放行仅限选中的专用网卡、电脑地址和指定手机地址的 TCP 17895，关闭窗口会撤销本次规则。
- Roon 授权、设备公钥、收藏和网络设置留在电脑。安卓私钥保存在 Android Keystore 中。请勿上传 `.local`、私人曲库或带有真实连接信息的截图。
- **歌词跟随 Roon 的曲库设置。** Windows 0.11.7 可根据播放日志定位本地音乐。若由 Bedside 启动 Roon，还会在启动前读取已启用的本地目录，无需重新选择。[设置和刷新方法](docs/manual.md#歌词)。打开歌词或在歌词页切歌时，若本地未匹配，会将当前歌名、艺人、专辑和时长发给 [LRCLIB](https://lrclib.net/docs)。不会上传音频或目录路径。
- 本项目为独立开发的第三方遥控器，需自行安装和授权 Roon。[版本核对方法](docs/manual.md#检查-roon-版本)和[实际测试范围](docs/verification.md)可帮助判断兼容性。蓝牙直连仍处于实验阶段。

## 开发与验证

Android 原生 Java 客户端和移动网页共用 Windows 上的 Node.js 服务。服务通过本机 WebSocket 连接 Roon，负责播放区状态、曲库浏览和定时暂停。Python/Tk 负责桌面配对窗口，PowerShell 负责专用网络检查和临时入站规则。

[Windows 打包说明](windows/README.md) · [旧版脚本 ZIP](https://github.com/AKArrok/bedside-remote/releases/download/v0.11.1/Bedside-Windows-0.11.1.zip)

从源码开发时请安装 Node.js 22.16+ 和 Python 3.9+（含 Tk）。在仓库根目录运行以下命令。安卓构建与 JVM 通信测试见 [Android 开发说明](android/README.md)。

```powershell
node --test
python -m unittest discover
```

[常见问题](docs/guide.md) · [架构和接口](docs/architecture.md) · [验证记录](docs/verification.md) · [产品调研与功能清单](docs/features.md) · [项目知识库](docs/README.md)
