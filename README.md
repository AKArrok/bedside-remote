# Bedside Remote

躺在床上用手机遥控 Windows 上的 Roon。手机显示当前专辑封面和播放进度，音乐仍通过电脑原来的音频设备播放。移动网页支持安卓浏览器，无需安装 APK。

## 使用

准备 Windows、Node.js 22.16 或同系列更新版本和正在运行的 Roon Core。电脑与手机需要能在同一可信局域网内互访。

1. 在 Roon 中选好播放区并核对音量。双击 `Start.cmd`，选择与手机同一网络的网卡编号。选 0 仅供电脑本机测试。电脑同时接网线和 Wi-Fi 时，可选有线网卡。
2. 首次使用时，在 Roon 的「设置 → 扩展」启用 Bedside Remote。后续自动复用本机授权。要撤销授权，在「设置 → 扩展 → 授权 → 查看」中管理。
3. 安卓手机扫码，或在浏览器打开电脑显示的 HTTP 地址并输入六位配对码。配对码每分钟最多尝试五次。重启服务后需重新配对。
4. 在左下角选择播放区，点击上一首、播放或暂停、下一首。右上角月亮切换低亮度模式，曲名旁的圆点菜单展示播放详情。进度条只读，暂不支持拖动和音量调节。
5. 结束时关闭桌面配对窗口，或在命令行按 Ctrl+C。

可选的桌面配对窗口需要 Python 3 和 Tk。标准安装的 npm 如包含 qrcode-terminal 即可生成本地二维码。组件缺失时使用 Start.cmd 中的手动配对方式。

```powershell
node server.mjs --list
python Bedside.pyw 1
```

第二个命令中的 1 表示网卡编号。还可在编号后加手机的局域网 IPv4 地址，仅允许该来源和绑定的电脑地址访问。脚本不会自行修改系统防火墙。如果手机访问超时，请检查网卡、网络隔离和端口 17895 的入站限制。

## 连接与隐私

- 网页通过明文 HTTP 联系本地服务，仅适用于可信私人网络。请勿公开端口、配对码、二维码或带有会话密钥的完整链接。
- 手机只接收临时会话密钥。Roon 授权保存在本机的 .local/bedside.json，已有外部开发数据目录时复用原授权。不要提交或分享授权文件。
- 后端只从本机 Roon 读取当前播放区的封面，不调用外部封面服务。换歌会释放上一张封面。页面可见时约每 1.2 秒刷新播放状态。控制请求超时不会自动重发。
- 已在 Windows 上的 Roon 1.8 build 795 stable 验证连接、重连、播放区、曲目信息和封面读取。播放控制逻辑使用模拟服务测试，具体可用操作以实际播放区返回为准。

## 开发

| 文件 | 职责 |
| --- | --- |
| roon.mjs | 本机 WebSocket 连接、注册、播放区和控制指令，兼容 CONTINUE Registered |
| server.mjs | 网卡选择、配对、会话校验、指令限制和封面代理 |
| remote.html | 原生移动网页、封面取色、夜间模式与多播放区选择 |
| Bedside.pyw | Windows 二维码与配对码窗口 |
| roon.test.mjs | 内存模拟协议测试，不访问真实播放器 |

运行 `node --test roon.test.mjs` 执行协议测试。接口参考 [Roon API](https://github.com/RoonLabs/node-roon-api)、[Transport](https://github.com/RoonLabs/node-roon-api-transport) 和 [Image](https://github.com/RoonLabs/node-roon-api-image)。
