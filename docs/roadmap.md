# Bedside 功能取舍与验证计划

[知识库首页](README.md) · [功能调研](features.md) · [验证记录](verification.md)

目标环境为 Windows 本机 Roon 1.8 Build 795 Stable。优先复用 Roon 的播放状态、曲库和控制指令。以下区分主分支现状与计划，已发布安装包以 [Release](https://github.com/AKArrok/bedside-remote/releases) 为准。

## 下一轮

| 优先级 | 功能 | 现状与验收条件 |
| --- | --- | --- |
| 首要验证 | Roon 原生收藏 | 本机扩展读取收藏被拒绝，曲目菜单未发现爱心写操作。先确认当前用户和曲目版本，区分普通、收藏、屏蔽和无法读取。验证电脑修改后手机跟随，再验证手机收藏和取消后电脑一致。写后回读，无法确认时禁用，旧收藏保留在电脑，不用本地爱心、歌单或标签代替。 |
| 优先开发 | 点歌词跳转 | 复用已有同步歌词和定位命令。轻点带时间戳的歌词行跳到该句并恢复跟随。拖动浏览不触发跳转。无时间戳、禁止定位、切歌或切换播放区时不发送旧请求。沿用手动定位取消按曲计时的规则。 |
| 接着做 | 歌词翻译 | 优先显示已有双语歌词，按时间戳对齐。能切换原文和双语，缺译文保留原文。译文与原文跳到同一位置。新增外部翻译服务前先确认来源、费用和发送范围。 |
| 接着做 | 音质等级指示 | 从当前播放区的 Roon 信号路径读取可确认的等级，点标识查看详情。旧记录、重名输出、未确认的等级均不显示推断值，不按文件格式或采样率打分。 |
| 先验证 | DSP | 已能在信号路径查看部分处理环节。先验证目标版本能否读取和切换 Roon 原生预设，确认播放区、权限和回读结果后再开放控制。无法确认则维持只读。 |

收藏兼容性验证和歌词开发可独立推进。用同一首歌核对 Roon、安卓和网页的状态，再切歌、切换播放区并断线重连，检查没有串曲或重复执行。

## 保留、移除和暂缓

- **保留** 当前播放区的原生随机、循环和 Roon Radio。随机切换播放顺序，Radio 在队列结束后续播，用户已确认 Radio 可用。
- **保留** 一对一配对、已记住设备的自动重连、局域网和蓝牙直连。不增加局域网扫描或自动发现电脑。
- **移除** 安卓和网页的床头大按键模式。保留夜间调暗、常规播放键、随机、循环与设备选择。
- **不做** 独立 AI 音乐推荐。**后续再评估** 多播放设备分组，现有播放区选择继续可用。

## 实现线索

| 方向 | 可复用的位置与参考 |
| --- | --- |
| 收藏 | [本地数据兼容](../server/collection.mjs) · [Roon 爱心语义](https://help.roonlabs.com/portal/en/kb/articles/favorites) · [roon-library-controls](https://github.com/Vulkandr/roon-library-controls)。其他版本的示例未在 Build 795 证实可用。 |
| 歌词 | [歌词来源](../server/lyrics.mjs) · [安卓歌词页](../android/src/ui/LyricsView.java) · [定位入口](../server.mjs) · [同步歌词交互参考](https://github.com/r45635/roon.app.textfromtrack.com/blob/main/client/src/components/SyncedLyrics.jsx) · [双语歌词参考](https://github.com/nightStarLights/RoonNeteaseLyrics-Plugin) |
| 随机和音质 | [播放控制](../server/roon.mjs) · [Roon Transport](https://github.com/RoonLabs/node-roon-api-transport/blob/master/lib.js) · [信号路径解析](../server/signal.mjs) · [Roon 信号路径说明](https://help.roonlabs.com/portal/en/kb/articles/signal-path) |
