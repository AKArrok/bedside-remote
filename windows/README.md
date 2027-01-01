# Windows 单文件版

> **适用版本**　Windows 本机的 **Roon 1.8（Build 795，Stable）**。下载或配对前，在 Roon「设置 → 关于」中核对 Core 的构建号。其他版本兼容性未确认。[查看判断方法](../docs/manual.md#检查-roon-版本)

[下载 EXE](https://github.com/AKArrok/bedside-remote/releases/download/v0.11.6/Bedside-Windows-x64-0.11.6.exe) · [使用和迁移](../docs/manual.md) · [内置组件与许可](THIRD-PARTY.md)

Windows 10/11 x64 上双击 EXE 即可。Roon 由用户自行安装并授权。单文件版使用系统自带的 .NET Framework 和 Windows PowerShell，不修改系统 PATH，不注册开机自启。

## 启动前检查

以下说明适用于 Windows 0.11.7 本地构建，公开下载仍为 0.11.6。[RoonPaths.cs](RoonPaths.cs) 供 EXE 和三个源码入口共用。按顺序查找，命中后立即校验。

1. 当前 Windows 会话的 Roon 进程。同一路径的多个进程视为同一安装，路径冲突或无法核实正在运行的程序时停止。
2. 上次手动选中并验证的路径，然后是当前用户的默认安装 `%LOCALAPPDATA%\Roon\Application`。
3. 用户和计算机的 App Paths、卸载记录 InstallLocation，含机器级 32 位视图。数字构建子目录会回到启动器所在层级。
4. 个人和公共开始菜单、桌面下的 Roon.lnk 或 `Roon\Roon.lnk`。只读目标路径，不执行快捷方式。
5. 未命中时显示[目录选择窗口](../docs/manual.md#选择-roon-安装目录)。仅接受本机固定盘或可移动盘。静默检查不会打开窗口。

找到程序后，读取同目录的 `VERSION`，核对构建编号 `100800795`、显示版本 `1.8 (build 795) stable` 和发布通道 `stable`，再检查对应的 `RoonApp.dll`。选定的程序版本不符或无法验证时立即停止，不会继续寻找另一个版本。取消或检查失败时，不解压、不启动服务、不申请防火墙权限。

手选目录通过检查后尝试保存在 `%LOCALAPPDATA%\Bedside\data\roon-directory.txt`，启动器会使用此目录启动 Roon。启动器目录名为 Application 时取其上一级作为根目录，其他布局直接取启动器目录。端口、信号和本地歌词共用根目录下的 `Logs/Roon_log.txt`。缺少日志时使用原有默认端口 9100，不跨安装查找日志或数据库。每次启动都会重新验证。仅检查本机桌面版安装，不验证独立 Roon Server 或远端 Core。

## 检查 Bedside 更新

- 首次设置、连接设置和配对窗口都能检查更新。启动时会向 GitHub 公开接口查询一次最近 10 条发布记录，只提示包含匹配 Windows x64 EXE 的正式版本。后台检查不会弹浏览器。
- 点「检查更新」发现新版本时，或者点已显示的「更新」按钮时，系统默认浏览器会打开本仓库对应的发布页。需手动下载并运行新 EXE。应用不会静默安装或改变 Roon 版本。
- 查询不发送配对码、安装路径、当前曲目或曲库内容。查询超时或失败不影响局域网遥控。`--check` 仍只执行离线自检。

## 运行方式

| 参数 | 行为 |
| --- | --- |
| 无 | 初次设置或恢复上次的专用网络，显示配对窗口 |
| `--bluetooth` | 通过已配对的经典蓝牙设备直连，实验功能 |
| `--check` | 离线检查内置 Python、Tk、Node、二维码和歌词依赖，不连接 Roon。静默模式不弹出目录选择框，验证通过返回 0，Roon 版本检查失败返回 2 |

运行文件按内容摘要分目录缓存。解压先写入独立目录，完整解压后才启用新版本。用户配置存放于单独的 data 目录，程序退出不会清除。Windows EXE 未使用 Authenticode 签名。

## 从源码构建

以下依赖仅供开发者打包使用。准备 Windows x64、.NET Framework 4.8 的 C# 编译器和 Python 3.12。使用干净的 [python-build-standalone](https://github.com/astral-sh/python-build-standalone/releases/tag/20260510) CPython 3.12.13 x64 安装树，包含 Tk 和 DLLs。避免使用个人开发环境作为打包输入。

在仓库根目录执行。下列示例假定有 uv 和 Python，将 `$runtime` 设为该 CPython 目录。

```powershell
uv python install 3.12.13
$runtime = Split-Path (uv python find --managed-python 3.12.13)
$packages = 'windows/build/downloads'
New-Item -ItemType Directory -Force -Path $packages | Out-Null
curl.exe -fL https://nodejs.org/dist/v22.24.0/node-v22.24.0-win-x64.zip -o "$packages/node-v22.24.0-win-x64.zip"
python -m pip download --only-binary=:all: --no-deps --dest $packages mutagen==1.48.1
python windows/build.py --python $runtime --packages $packages
$exe = (Get-Item windows/build/Bedside-Windows-x64-0.11.7.exe).FullName
(Start-Process -FilePath $exe -ArgumentList '--check' -Wait -PassThru).ExitCode
Get-FileHash $exe -Algorithm SHA256
```

构建脚本校验 Node.js ZIP 和 Mutagen wheel 的 SHA-256，按清单收集应用文件，排除开发机上的 site-packages、测试、字节码、个人配置及签名文件。输出位于 `windows/build/`。

发布新版时同步修改 `windows/VERSION` 和 `Bedside.cs` 的 AssemblyVersion，构建会检查两者是否一致。

构建时自动运行 [VersionTest.cs](VersionTest.cs)，用临时目录模拟版本变更、缺失文件和已有用户数据。可另行运行 `windows/build/VersionTest.exe --dialog` 自动测试真实手选窗口。参见[设计依据](../docs/sources.md#windows-0117-的路径定位)和[离线验证](../docs/verification.md#windows-0117-本地构建)。
