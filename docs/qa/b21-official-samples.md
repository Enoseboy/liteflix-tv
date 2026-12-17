# B21｜官方样片实测

2026-12-17，北京时间。底版 B20，先验发布方原版，再决定能否进 TV；此迭代未变更 APK、线上数据、手机端或发布流程。

## Sintel：一条正式来源通过桌面技术预验

- 来源：[Blender 自有频道节目 API](https://video.blender.org/api/v1/videos/0eb052d0-fd51-43e6-aa33-ecdbf77a5d40)，唯一 UUID，标题、频道、时长和带声/画版本匹配。API 给这个宽屏编码标「1080p」，实际是 1920×818、24 fps，不能写作 1920×1080。
- 授权以 [Sintel 作品分享条款](https://durian.blender.org/sharing/) 为准（CC BY 3.0，© Blender Foundation，保留完整片尾），不要用 API 的空许可字段或片库表概括的 CC BY 4.0。正片与预告由[官方发布页](https://durian.blender.org/download/)区分。本人预览 788 秒处看到了实际片尾署名；不剪掉片尾。API 原声字段也是空，已确认存在音频轨，不把音频轨、通用英文字幕或桌面静音播放当成英语原声自动入栏证据。
- 本机 HTTP 对同一媒体头、中、尾各读 1024B；服务器 3 次真 206，Content-Range 与总字节数 239096915 一致。Windows Chrome 159 实际解码到 1920×818，时长 888.093 秒；跳到 3、435、870 秒均播放约 2.96 秒，分别推进 71 帧；后两段是实际跳播，不是首页打开。无跨站重定向、无登录、无签名或代理绕过。
- 三段不是连续长播，也不等于电视硬解/音频/字幕适配。各分辨率和发布方镜像不计独立备用。W256 ADB 当时只有手机，没有电视。

## Planetary Defenders：官方正片入口通过，未标直接播放

- [NASA+ 正片](https://plus.nasa.gov/video/planetary-defenders/)：2025-04-16，英语、纪录片，官网标 4K、TV-G，75:08；不拿预告片或其他同系列作品代替，TV-G 不是儿童栏目归类证据。
- [NASA Science 介绍](https://science.nasa.gov/science-research/planetary-science/planetary-defense/planetary-defenders/)链接到[官方完整片下载页](https://images.nasa.gov/details/Planetary%20Defenders%20Full%20Documentary)。该资产的[发布方元数据](https://images-assets.nasa.gov/video/Planetary%20Defenders%20Full%20Documentary/metadata.json)实读 3840×2160、eng、75:03。与 NASA+ 标时相差 5 秒，可能是不同封装或版本；未核画面剪辑，不配置互切。语言字段是媒体语言，不自动替代 API 的原声声明。
- [NASA 媒体使用规则](https://www.nasa.gov/nasa-brand-center/images-and-media/)对第三方素材和标识等有限制；官方入口、下载资产不自动成为获批的可持续 App 串流渠道。当前只保留官网候选，不标 DIRECT，不计播放。

## 复跑和通过门槛

在独立目录安装 requests / Playwright 并使用已有 Windows Chrome，运行 `python <电视仓库>/scripts/probe_b21_sintel.py b21-sintel-new.json`。脚本只读同源发布方公开端点，拒绝跳转至其他主机，失败返回非零；不会启用 App 播放、写片库或覆盖旧报告。

进入 TV 遥控实测还要：原版声明与字幕确认、Media3 首帧与声音、3 个位置跳转、从头连续至完整片尾和返回焦点。独立备用必须同正片同剪辑/时长并单独验收。截止 B21：桌面技术预验 1、官方页面候选 1、实体电视实测 0、独立备用 0。