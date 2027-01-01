# 架构与兼容性

[知识库首页](README.md) · [验收记录](verification.md)

当前适配 Windows 本机的 **Roon 1.8（Build 795，Stable）**。[先核对 Core 版本和所在设备](manual.md#检查-roon-版本)。

Android 和手机浏览器通过局域网 HTTP 联系电脑上的 Node 服务。Node 在本机通过 WebSocket 与 Roon Core 的 Registry 和 Transport 服务通讯。封面通过本机 Image 接口按需读取。手机不参与音频解码或输出。

## 源码目录

| 目录 | 内容 |
|---|---|
| [desktop](../desktop/) | 配对窗口组件、网络授权、蓝牙转发和 Windows 更新检查。根目录的 `Bedside.pyw` 负责启动。 |
| [server](../server/) | Roon 通信、设备信任、曲库、歌词、最近播放和定时。根目录的 `server.mjs` 保留命令行入口和 HTTP 路由。 |
| [web](../web/) | 浏览器遥控器。样式和脚本随页面一次加载。 |
| [android/src](../android/src/) | `ui` 管理播放页和面板，`connection` 管理配对和传输，`playback` 管理媒体会话和定时输入。各目录沿用同一个 Java 包。 |
| [windows](../windows/) | Windows 安装定位、版本检查和单文件打包。 |
| [tests](../tests/) | Node.js 和 Python 测试。Android 与 Windows 原生测试留在各平台目录。 |

在仓库根目录执行 `node --test bedside.test.mjs` 和 `python -m unittest discover`。新增 Node 测试时，把对应的 `.spec.mjs` 文件加入 `bedside.test.mjs`。

## 模块与约束

| 模块 | 责任和关键约束 |
|---|---|
| [Windows 安装定位](../windows/RoonPaths.cs) | EXE 与 CMD 共用版本检查。选中路径通过进程环境传递，端口、信号与歌词使用同一份日志。[调研依据](sources.md#windows-0117-的路径定位) |
| [电脑配对窗口](../Bedside.pyw) | 在本机显示二维码与配对码。关闭窗口时结束它启动的服务。 |
| [启动器](../desktop/launcher.py) 与 [网络助手](../desktop/network.ps1) | 记住专用网络和手机地址。管理员进程只负责临时放行及退出清理。 |
| [浏览器遥控器](../web/remote.html) | 在手机和电脑浏览器显示播放器、队列和资料库。 |
| [Roon Display](../server/display.mjs) | 用独立浏览器读取 Roon 的波形和歌词，按播放区和曲目标识匹配。 |
| [设备信任](../server/devices.mjs) | Android 通过配对码登记公钥，后续对短时挑战签名。 |
| [曲库](../server/library.mjs) | 分批读取，按会话校验列表版本及条目位置。 |
| [歌词](../server/lyrics.mjs) | 优先使用 Roon Display 同步歌词。回退时从日志识别当前文件，由 Bedside 启动 Roon 时，还能按启动前取得的目录清单查找。[本地匹配](../server/local_lyrics.py)不会在请求时打开 Roon 数据库。 |
| [服务监听](../server/listener.mjs) | 同时只允许一个控制服务。首次由系统分配空闲端口，重启优先复用，端口被占用时改用新端口。 |
| [HTTP 服务](../server.mjs) | 校验网卡地址、会话和操作来源。配对失败限频，控制命令不自动重试。只接受列出的操作。 |
| [Roon 协议](../server/roon.mjs) | 从日志识别本机 HTTP 端口。注册时接受 CONTINUE Registered。只有播放区报告可用，才发送对应控制。 |
| [定时器](../server/sleep.mjs) | 每个播放区有自己的截止时间和输出设备集合。到时先消费定时再发一次暂停，失败不重复。 |
| [设备信号路径](../server/signal.mjs) | 仅在播放详情展开时，按设备名读取本机日志中的最近记录。 |
| [安卓锁屏](../android/README.md) | MediaSession、前台服务、远程控制，音频始终留在电脑。 |
| [手机页面](../web/remote.html) | 保存本次会话、播放区、夜间偏好和上次自定义时长。按服务能力显示操作，离开页面暂停状态轮询。 |

## 前后端约定

| 请求 | 语义 |
|---|---|
| GET / | 当前网页。 |
| POST /pair | 从请求头读取六位码，成功才返回会话凭据。 |
| POST /challenge、POST /resume | 已登记的安卓设备申请挑战并用签名恢复连接。 |
| POST /lyrics | 为指定播放区的当前曲目获取歌词，切歌后丢弃过期响应。 |
| GET /state | 播放区集合、版本、能力、定时剩余秒数。 |
| GET /collection、POST /collection | 管理可选的最近播放，按 Core 隔离。原生收藏不可用时返回 `favorites: null`，旧收藏只保留在磁盘。 |
| POST /library | 网页和安卓各自的曲库会话，校验当前页面后浏览或追加队列。 |
| GET /signal/{zone} | 最近一次匹配的设备记录和处理步骤，无可用记录时返回空值。 |
| GET /art/{key} | 仅转发当前播放区引用的图片。 |
| GET /queue/{zone} | 读取最多 100 项，获得快照后释放订阅。 |
| POST /command | 使用播放区、操作名及必要参数。定位附曲目标记，队列点播附原始曲目编号。 |

## 关键设计

- 拖动定位先在本地预览，松开后提交一次。曲目标记由播放区、曲名等文本、时长和封面派生。相同元数据的重复歌曲仍可能无法区分。
- 队列打开时约每 5 秒取一次快照，关掉就停止。点播前重新检查队列编号，降低列表变动造成的误播风险。快照与真正执行之间仍有竞态。
- 按分钟定时使用电脑的系统时间，正常轮询约 1.2 秒。休眠造成迟到 15 秒或更多时不补发暂停。服务重启不会恢复旧定时。当前仍在播放但内容换曲时，同一输出设备的分钟定时持续有效。
- 按首定时在剩余 8 秒内改为每 300 毫秒检查一次。Build 795 曾在旧曲进度 170/177 秒后直接上报新曲第 1 秒，因此跨曲判断至少留出 7 秒，并要求新曲进度接近开头。同曲循环沿用原回绕判断。Bedside 手动定位或切歌会取消计数。其他客户端在曲尾跳曲仍可能被识别为自然切换。
- 扩展凭据只留在电脑。会话地址、手机地址筛选和配对码不能提供传输加密。安卓浏览器依靠局域网可达性，当前没有远程中继。
- Roon 产品具备某个按钮，不保证 Transport 或 Browse 能提供同样的写操作。尤其是信号路径，未得到源数据时不展示推断值。
