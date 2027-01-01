# 竞品与 Bedside 功能清单

调研记录 · 2026 年 12 月 30 日 · [知识库首页](README.md) · [来源和版本限制](sources.md)

> 这份清单保留调研时的建议。当前开发顺序和验收条件见[功能取舍与验证计划](roadmap.md)。

按睡前实际操作拆成 51 个条目，编号用于跟踪功能。来源列是可点击的正面证据。A 代表 Apple Music，S 代表 Spotify，N 代表网易云音乐，Q 代表 QQ 音乐，R 代表 Roon，T 代表 Roon Labs 接口。未列出某家表示此处没有引用它，不代表它缺少该功能。

**实测**指至少一条真实路径已有证据，具体范围见最后一列。**已实现**指代码与模拟验证完成，仍待真机验收。**优先、候选、暂缓**均为建议。**待验证**表示先确认 Roon 1.8 能力或数据来源，再决定是否做。

## 五家产品的设计取舍

| 产品 | 值得借鉴 | 对 Bedside 的启示 | 证据 |
|---|---|---|---|
| Apple Music | 区分下一首、队尾、自动续播和收藏 | 搜索结果先给播放动作选择，不直接覆盖队列 | [A1](https://support.apple.com/zh-cn/109336) [A4](https://support.apple.com/zh-cn/111118) [A5](https://support.apple.com/zh-cn/guide/iphone/iph4b506b24d/ios) |
| Spotify | 从另一台设备控制播放、共同队列、睡眠计时 | 保持播放设备可见，定时不依赖手机亮屏 | [S1](https://support.spotify.com/us/article/spotify-connect/) [S5](https://support.spotify.com/us/article/jam/) [S9](https://newsroom.spotify.com/2022-08-02/how-to-make-spotifys-sleep-timer-part-of-any-bedtime-routine/) |
| 网易云音乐 | 日推、心动模式、场景歌单、一起听、评论 | 优先固定睡前歌单，让用户减少选择次数 | [N1](https://apps.apple.com/cn/app/id590338362) [N2](https://netease.gcs-web.com/static-files/802bf9f4-e1c7-4572-9cbc-1faac42848e7#page=21) |
| QQ 音乐 | 拼音、歌词、哼唱等找歌入口和双语歌词 | 先改进中文检索，再决定是否引入录音权限 | [Q1](https://apps.apple.com/cn/app/id414603431) |
| Roon | 多播放区、信号路径、队列和曲库筛选 | 以 Roon 的实际播放状态为准，每个新增写操作都验证版本 | [R2](https://help.roonlabs.com/portal/en/kb/articles/zone) [R3](https://help.roonlabs.com/portal/en/kb/articles/the-queue) [R5](https://help.roonlabs.com/portal/en/kb/articles/signal-path) [R7](https://help.roonlabs.com/portal/en/kb/articles/faq-how-do-i-create-a-smart-playlist-how-do-i-save-a-focus) [R8](https://help.roonlabs.com/portal/en/kb/articles/roon-1-8-legacy) |

## 设备与床头控制

| 编号与功能 | 参考 | 产品事实或使用需求 | Bedside 状态 | 处理建议与验证边界 |
|---|---|---|---|---|
| F01 手机控制电脑 | [S1](https://support.spotify.com/us/article/spotify-connect/) [R1](https://help.roonlabs.com/portal/en/kb/articles/faq-can-i-control-roon-remotely) [Q3](https://jingyan.baidu.com/article/59703552803341cec00740cd.html) | Spotify Connect、Roon 遥控均可将操作端与播放端分开。QQ 音乐早期有同类教程。 | 已实测 | 保留 PC 有线输出。用户已确认手机能控制播放器，未逐键记录。 |
| F02 播放、暂停、切歌 | [T1](https://github.com/RoonLabs/node-roon-api-transport/blob/master/lib.js) [R1](https://help.roonlabs.com/portal/en/kb/articles/faq-can-i-control-roon-remotely) | Roon 的控制权限按播放区返回。 | 已实测 | 保留常规播放键，当前动作不可用就置灰。真实基础链路已通。 |
| F03 播放区选择 | [R2](https://help.roonlabs.com/portal/en/kb/articles/zone) [T1](https://github.com/RoonLabs/node-roon-api-transport/blob/master/lib.js) | Roon 一个播放区可对应多个输出。 | 已实现 | 0.6 网页和 Android 可查看各播放区与实际输出，切换只改变遥控目标，不转移队列。 |
| F04 设备切换与队列迁移 | [R2](https://help.roonlabs.com/portal/en/kb/articles/zone) | Roon 可把当前歌曲和队列转到另一播放区。 | 待验证 | 与切换控制目标分开。操作前显示源和目的设备，防止寝室外放。 |
| F05 独立配对与连接反馈 | [S1](https://support.spotify.com/us/article/spotify-connect/) [R1](https://help.roonlabs.com/portal/en/kb/articles/faq-can-i-control-roon-remotely) | Spotify Connect 首次连接强调网络条件。 | 已实测 | 扫码实测已通，手输配对码已模拟验证。下一步区分网络超时与授权失效。 |
| F06 快速重连 | [S1](https://support.spotify.com/us/article/spotify-connect/) [R8](https://help.roonlabs.com/portal/en/kb/articles/roon-1-8-legacy) | 官方 Roon 1.8 Legacy 对遥控端版本有要求。 | 优先 | 现有扩展能重连。手机服务换会话仍需重配，新增失效提示和网卡选择记忆。 |
| F07 大字与低亮度 | 本地需求 | 夜间低亮度下需要快速辨认控件。 | 已实现 | 低亮度主题及本机记忆已实现。亮度变化仅作用于页面。 |
| F08 锁屏与通知栏控制 | 本地需求 | 希望无需解锁切歌。 | 待验证 | 安卓锁屏遥控调试包已构建，支持配对、播放区选择和基础控制。已通过 JVM 请求测试及签名校验，系统控件与后台运行待真机验证。 |
| F09 床头大按键模式 | 本地需求 | 躺卧时单手操作，容易误触。 | 已移除 | 安卓和网页统一使用常规布局，夜间调暗仍可单独使用。 |

## 播放和队列

| 编号与功能 | 参考 | 产品事实或使用需求 | Bedside 状态 | 处理建议与验证边界 |
|---|---|---|---|---|
| F10 封面、曲名与艺人 | [T1](https://github.com/RoonLabs/node-roon-api-transport/blob/master/lib.js) [T3](https://github.com/RoonLabs/node-roon-api-image/blob/master/lib.js) | Roon 将曲目信息和图片分开返回。 | 已实测 | 真实读取通过。使用封面取色，取图失败显示本地插画。 |
| F11 进度预览与定位 | [T1](https://github.com/RoonLabs/node-roon-api-transport/blob/master/lib.js) | Roon 按曲目提供跳转权限。 | 已实现 | 松手时只提交一次。拖动中换曲就取消，直播或无时长时禁用。 |
| F12 随机播放 | [A2](https://support.apple.com/zh-cn/109332) [S3](https://support.spotify.com/us/article/shuffle-play/) [T1](https://github.com/RoonLabs/node-roon-api-transport/blob/master/lib.js) | Apple Music 有普通随机，Spotify 另有智能随机。 | 已实现 | 只改变当前播放区的普通随机设置，不额外插入推荐曲目。 |
| F13 单曲与列表循环 | [A2](https://support.apple.com/zh-cn/109332) [T1](https://github.com/RoonLabs/node-roon-api-transport/blob/master/lib.js) | Apple Music 可重复曲目或列表。 | 已实现 | 关闭、列表、单曲依次切换，并读取 Roon 的实际状态。 |
| F14 队列浏览与定位 | [A1](https://support.apple.com/zh-cn/109336) [S2](https://support.spotify.com/us/article/play-queue/) [R3](https://help.roonlabs.com/portal/en/kb/articles/the-queue) | 三家均提供待播放列表。Roon 还能回到当前播放项。 | 已实测 | 真实环境读到一项，最多展示 100 首。长列表待补回到当前项。 |
| F15 队列内查找 | 本地需求 | 队列较长时仅凭封面很难找歌。 | 已实现 | 按曲名、艺人过滤返回的队列，未覆盖整座音乐库。 |
| F16 从指定歌曲开始播放 | [R3](https://help.roonlabs.com/portal/en/kb/articles/the-queue) [T1](https://github.com/RoonLabs/node-roon-api-transport/blob/master/lib.js) | Roon 可从队列中选择起点继续。 | 已实现 | 发送前重新检查曲目编号，队列变化时不按旧行号播放。 |
| F17 下一首插播 | [A1](https://support.apple.com/zh-cn/109336) [R4](https://help.roonlabs.com/portal/en/kb/articles/faq-what-play-options-are-available-for-artists-albums-composers-genres-and-tracks) [T2](https://github.com/RoonLabs/node-roon-api-browse/blob/master/lib.js) | Apple Music 与 Roon 均能把歌曲安排到当前曲目后。 | 已实现 | 只在 Roon 返回能识别的插播动作时显示。旧版菜单文字、插播位置和是否影响当前曲待实测。 |
| F18 加到队尾 | [A1](https://support.apple.com/zh-cn/109336) [R4](https://help.roonlabs.com/portal/en/kb/articles/faq-what-play-options-are-available-for-artists-albums-composers-genres-and-tracks) [T2](https://github.com/RoonLabs/node-roon-api-browse/blob/master/lib.js) | 在现有列表末尾追加。 | 已实现 | 只使用 Roon 的队列追加动作。一次点击只提交一次，超时后先核对队列。待旧版实测。 |
| F19 队列拖动排序 | [A1](https://support.apple.com/zh-cn/109336) [S2](https://support.spotify.com/us/article/play-queue/) | Apple 支持拖动排序，Spotify 支持管理待播次序。 | 待验证 | Transport 中未确认任意重排能力。先验证接口，不做仅改变本地顺序的假排序。 |
| F20 移除或清空队列 | [A1](https://support.apple.com/zh-cn/109336) [R3](https://help.roonlabs.com/portal/en/kb/articles/the-queue) | Apple 可移除歌曲，Roon 可管理现有队列。 | 待验证 | 涉及破坏已有队列，需明确范围、二次确认和失败回滚策略。 |
| F21 最近播放与历史 | [R3](https://help.roonlabs.com/portal/en/kb/articles/the-queue) | Roon 有播放历史和本次队列记录。 | 已实现 | 0.6 电脑本地记录所有播放区，默认关闭。启用后保留最近 100 首，支持清空、停止记录和重新搜索。 |
| F22 队尾自动续播 | [A1](https://support.apple.com/zh-cn/109336) [R3](https://help.roonlabs.com/portal/en/kb/articles/the-queue) [R4](https://help.roonlabs.com/portal/en/kb/articles/faq-what-play-options-are-available-for-artists-albums-composers-genres-and-tracks) | Apple 订阅可自动续播相似歌曲，Roon Radio 可接续队列。 | 已实现 | 队列页按播放区显示 Roon Radio 开关，支持时附剩余时长和曲数。模拟切换通过，待旧版验证。 |

## 睡眠与定时

| 编号与功能 | 参考 | 产品事实或使用需求 | Bedside 状态 | 处理建议与验证边界 |
|---|---|---|---|---|
| F23 快捷定时 | [S9](https://newsroom.spotify.com/2022-08-02/how-to-make-spotifys-sleep-timer-part-of-any-bedtime-routine/) [A11](https://mag.digle.tokyo/apple-music/timer) [N4](https://finance.sina.com.cn/tech/roll/2025-12-07/doc-infzxzyp2894636.shtml) [Q2](https://soft.zol.com.cn/1163/11637864.html) | Spotify 提供多个预设，其他三家的计时入口也有教程记录。 | 已实现 | 15、30、45、60、90 分钟，电脑端执行。支持取消与重新定时。 |
| F24 自定义时长 | [A10](https://support.apple.com/zh-cn/guide/iphone/iph8241d6b2a/27/ios/27) [N3](https://m.zhengruan.com/news/782902) | iPhone 系统计时可停止媒体，网易云旧版教程展示自定义选项。 | 已实现 | 安卓页面输入小时和分钟，合计 1 分钟至 12 小时，记住上次输入。 |
| F25 剩余时间和重设 | [S9](https://newsroom.spotify.com/2022-08-02/how-to-make-spotifys-sleep-timer-part-of-any-bedtime-routine/) [A10](https://support.apple.com/zh-cn/guide/iphone/iph8241d6b2a/27/ios/27) | Spotify 可查看剩余时间，Apple 时钟有最近使用。 | 已实现 | 在主界面直接看倒计时。重设覆盖同一播放区的旧定时。 |
| F26 本首播完即停 | [S9](https://newsroom.spotify.com/2022-08-02/how-to-make-spotifys-sleep-timer-part-of-any-bedtime-routine/) | Spotify 有以当前曲目结尾为停止点的选项。 | 已实现 | 0.5 支持本首和 1–99 首，包含本首。检测到自然换曲后请求暂停，可能听到下一首开头，不能保证无缝曲尾静音。 |
| F27 倒计时结束后听完当首 | [N3](https://m.zhengruan.com/news/782902) | 网易云旧版教程展示到时后再等当前曲目播完。 | 待验证 | 区别于立刻监听这一首结束。曲目过长或无结束点时需要最长等待限制。 |
| F28 锁屏后继续计时 | [S9](https://newsroom.spotify.com/2022-08-02/how-to-make-spotifys-sleep-timer-part-of-any-bedtime-routine/) [A10](https://support.apple.com/zh-cn/guide/iphone/iph8241d6b2a/27/ios/27) | Spotify 曾说明可跨设备定时。iPhone 系统计时独立于前台页面。 | 已实现 | PC 保管截止时间。关网页不取消，电脑端退出或断连会取消，真实锁屏仍待验。 |

## 曲库与发现

| 编号与功能 | 参考 | 产品事实或使用需求 | Bedside 状态 | 处理建议与验证边界 |
|---|---|---|---|---|
| F29 库内全局搜索 | [A5](https://support.apple.com/zh-cn/guide/iphone/iph4b506b24d/ios) [Q1](https://apps.apple.com/cn/app/id414603431) [T2](https://github.com/RoonLabs/node-roon-api-browse/blob/master/lib.js) | Apple 可限定资料库，QQ 音乐有多种检索入口。 | 已实现 | 放大镜中使用 Roon 搜索入口，与队列筛选分开。已验证模拟中文搜索，待确认 1.8 的搜索入口及范围。 |
| F30 专辑与艺人浏览 | [A4](https://support.apple.com/zh-cn/111118) [R7](https://help.roonlabs.com/portal/en/kb/articles/faq-how-do-i-create-a-smart-playlist-how-do-i-save-a-focus) [T2](https://github.com/RoonLabs/node-roon-api-browse/blob/master/lib.js) | Apple 支持多类收藏，Roon 能按实体筛选资料库。 | 已实现 | 0.6 网页和 App 均支持专辑曲目、封面、分组及副标题。按同名搜索可选版本，具体年份与版本依赖 Roon 返回内容。 |
| F31 收藏与偏好 | [A4](https://support.apple.com/zh-cn/111118) | Apple 订阅用户可收藏和过滤歌曲、专辑、艺人、歌单。 | 优先验证 | 仅接受 Roon 原生爱心。旧版独立收藏保留在电脑，不参与同步。 |
| F32 睡前歌单快捷入口 | [N1](https://apps.apple.com/cn/app/id590338362) [R7](https://help.roonlabs.com/portal/en/kb/articles/faq-how-do-i-create-a-smart-playlist-how-do-i-save-a-focus) | 网易云按活动场景组织歌单，Roon 支持保存筛选。 | 优先 | 优先固定常听的三张专辑或歌单，点开后再选播放动作。 |
| F33 按条件筛选曲库 | [R7](https://help.roonlabs.com/portal/en/kb/articles/faq-how-do-i-create-a-smart-playlist-how-do-i-save-a-focus) | Roon Focus 支持在多种资料库视图内过滤。 | 待验证 | 验证能否复用已有收藏筛选，避免复制整个索引。 |
| F34 最近搜索 | [A5](https://support.apple.com/zh-cn/guide/iphone/iph4b506b24d/ios) | Apple 搜索页可回到近期查询。 | 候选 | 手机本地最多保留五条，可单条移除或全部清空。 |
| F35 拼音、歌词和语音找歌 | [Q1](https://apps.apple.com/cn/app/id414603431) [A5](https://support.apple.com/zh-cn/guide/iphone/iph4b506b24d/ios) | QQ 音乐支持拼音、歌词和语音入口，Apple 可按歌词查找。 | 候选 | 先尝试在已取得的中文条目上做拼音匹配。语音和歌词需要额外数据与权限。 |
| F36 听歌识曲与哼唱 | [Q1](https://apps.apple.com/cn/app/id414603431) | QQ 音乐可根据正在播放的声音或哼唱识别。 | 暂缓 | 当前曲目已有元数据。引入麦克风会增加隐私成本。 |
| F37 每日推荐与心动模式 | [N2](https://netease.gcs-web.com/static-files/802bf9f4-e1c7-4572-9cbc-1faac42848e7#page=21) | 网易披露了推荐在日推与心动模式中的应用。 | 暂缓 | 保留 Roon Radio，不另建推荐系统。 |
| F38 智能随机与 DJ | [S3](https://support.spotify.com/us/article/shuffle-play/) [S8](https://support.spotify.com/us/article/dj/) | Spotify 智能随机混入推荐曲目，DJ 依赖账号及可用市场。 | 暂缓 | 保留普通随机的可预期行为，推荐要让用户主动开启。 |

## 歌词、音频与 HiFi

| 编号与功能 | 参考 | 产品事实或使用需求 | Bedside 状态 | 处理建议与验证边界 |
|---|---|---|---|---|
| F39 逐行同步歌词 | [A3](https://support.apple.com/zh-cn/109355) [S4](https://support.spotify.com/us/article/lyrics/) [R6](https://help.roonlabs.com/portal/en/kb/articles/lyrics) | Apple、Spotify 和 Roon 都有歌词体验。曲目和授权影响可用性。 | 已实现 | 先取 Roon Display 同步歌词，再查本机同目录 LRC 与内嵌歌词，找不到时使用 [LRCLIB](https://lrclib.net/docs)。依据 Roon 播放进度突出当前行，支持手动浏览和恢复跟随。点歌词跳转待开发。 |
| F40 歌词翻译与音译 | [Q1](https://apps.apple.com/cn/app/id414603431) | QQ 音乐为部分歌曲提供中文翻译或音译。 | 计划 | 优先使用已有译文，提供原文与双语切换。音译暂缓。 |
| F41 无损与高解析标识 | [A7](https://support.apple.com/zh-cn/118295) [S6](https://support.spotify.com/us/article/lossless-audio-quality/) [Q1](https://apps.apple.com/cn/app/id414603431) | 各家都有高音质选项。Spotify 无损需要 Premium 和兼容设备。 | 部分实现 | 音质等级待验证。目前可查看播放设备最近的格式、采样率、信号位深和声道数。记录可能来自上一首，不据此判断当前 DAC 规格或是否位完美。 |
| F42 信号路径与 DSP | [R5](https://help.roonlabs.com/portal/en/kb/articles/signal-path) | Roon 信号路径展示处理环节及输出。 | 只读 | 读取本机 Roon 1.8 最近的信号路径，显示已识别的 DSP、采样率转换和输出方式。按设备名匹配并显示时间，重名或分组时不猜测。 |
| F43 空间音频 | [A8](https://support.apple.com/zh-cn/109354) | Apple Music 有部分杜比全景声内容，需要相容设备。 | 暂缓 | 手机遥控不改电脑解码方式，不伪造空间音频状态。 |
| F44 交叉淡化与自动过渡 | [A9](https://support.apple.com/zh-cn/105067) [S10](https://support.spotify.com/cw-en/article/tracks-transitions/) [N2](https://netease.gcs-web.com/static-files/802bf9f4-e1c7-4572-9cbc-1faac42848e7#page=21) | 三家都有曲间过渡方案，Spotify Connect 下不能设置相关选项。 | 暂缓 | 保持原 PC 信号链，不在手机端处理音频。 |
| F45 个性调音 | [N2](https://netease.gcs-web.com/static-files/802bf9f4-e1c7-4572-9cbc-1faac42848e7#page=21) [Q1](https://apps.apple.com/cn/app/id414603431) | 网易有智能调音，QQ 音乐开发者说明列有音效能力。 | 暂缓 | 不自动修改 DSP 或台机输出。先验证能否复用 Roon 原生预设。 |
| F46 离线播放与下载 | [S7](https://support.spotify.com/us/article/your-premium-benefits/) [A7](https://support.apple.com/zh-cn/118295) | 订阅与版权条件影响离线曲目可用性。 | 暂缓 | 项目只传控制信息与封面，不把歌曲复制到手机。 |

## 社交与内容

| 编号与功能 | 参考 | 产品事实或使用需求 | Bedside 状态 | 处理建议与验证边界 |
|---|---|---|---|---|
| F47 协作歌单 | [A6](https://support.apple.com/zh-cn/118494) | Apple 可邀请共同编辑歌单并做表情回应。 | 暂缓 | 个人睡前场景不需要多人编辑权限。 |
| F48 多人同听与共同点歌 | [N1](https://apps.apple.com/cn/app/id590338362) [S5](https://support.spotify.com/us/article/jam/) | 网易云有一起听，Spotify Jam 可多人参与。主持和远程加入 Jam 需要 Premium。 | 暂缓 | 多人点播不符合当前单手机控制范围。 |
| F49 乐评与动态 | [N1](https://apps.apple.com/cn/app/id590338362) | 网易云将曲目评论、动态和歌房组织在音乐社区中。 | 暂缓 | 保留纯净播放页。可考虑私人的听感笔记。 |
| F50 听歌报告 | [N1](https://apps.apple.com/cn/app/id590338362) | 网易云有年度回顾。 | 候选 | 先做可关闭的本地统计，只记播放行为，不能把遥控连接时长当听歌时长。 |
| F51 播客、有声书与助眠节目 | [N1](https://apps.apple.com/cn/app/id590338362) [N5](https://netease.gcs-web.com/static-files/37a85538-1458-48e6-b547-55b385bad9a8#page=81) [Q1](https://apps.apple.com/cn/app/id414603431) | 网易云和 QQ 音乐还提供长音频与场景内容。 | 暂缓 | 复用个人已有的睡前歌单，暂不经营内容库。 |
