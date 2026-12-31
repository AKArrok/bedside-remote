# Windows 单文件版

> **适用版本**　Windows 本机的 **Roon 1.8（Build 795，Stable）**。下载或配对前，在 Roon「设置 → 关于」中核对 Core 的构建号。其他版本兼容性未确认。[查看判断方法](../docs/manual.md#检查-roon-版本)

[下载 EXE](https://github.com/AKArrok/bedside-remote/releases/download/v0.11.5/Bedside-Windows-x64-0.11.5.exe) · [使用和迁移](../docs/manual.md) · [内置组件与许可](THIRD-PARTY.md)

Windows 10/11 x64 上双击 EXE 即可。Roon 由用户自行安装并授权。单文件版使用系统自带的 .NET Framework 和 Windows PowerShell，不修改系统 PATH，不注册开机自启。

## 启动前检查

EXE 每次先查找 `%LOCALAPPDATA%\Roon\Application\Roon.exe`。若找不到，读取上次验证成功的本机路径。两处均未找到时，普通启动会弹出[目录选择窗口](../docs/manual.md#选择-roon-安装目录)，可浏览或粘贴路径。支持 Roon 根目录和直接包含 `Roon.exe` 的目录。仅支持本机安装，不接受网络共享路径。

找到程序后，读取同目录的 `VERSION`，核对构建编号 `100800795`、显示版本 `1.8 (build 795) stable` 和发布通道 `stable`，再检查对应的 `RoonApp.dll`。默认安装版本不匹配时直接停止，不会改用其他位置。取消或检查失败时，不解压、不启动服务、不申请防火墙权限。

检查通过的自定义目录保存在 `%LOCALAPPDATA%\Bedside\data\roon-directory.txt`，启动器会使用此目录启动 Roon。读取端口和信号路径时先查所选 Roon 根目录的 `Logs`，缺少日志时回到当前用户的默认日志路径。每次启动都会重新验证。仅检查本机桌面版安装，不验证独立 Roon Server 或远端 Core。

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
$exe = (Get-Item windows/build/Bedside-Windows-x64-0.11.5.exe).FullName
(Start-Process -FilePath $exe -ArgumentList '--check' -Wait -PassThru).ExitCode
Get-FileHash $exe -Algorithm SHA256
```

构建脚本校验 Node.js ZIP 和 Mutagen wheel 的 SHA-256，按清单收集应用文件，排除开发机上的 site-packages、测试、字节码、个人配置及签名文件。输出位于 `windows/build/`。

发布新版时同步修改 `windows/VERSION` 和 `Bedside.cs` 的 AssemblyVersion，构建会检查两者是否一致。

构建时自动运行 [VersionTest.cs](VersionTest.cs)，用临时目录模拟版本变更、缺失文件和已有用户数据。
