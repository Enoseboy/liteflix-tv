# B22｜Sintel 从起播到片尾的桌面验收

2026-12-17（北京时间），B21 `16491e5`。**桌面端已从头连播至片尾。不是 TV APK 验收，不能据此发版。** 本次只提交验证程序和数值，不改应用、线上片库、手机端或打包流程。B21 的三次跳播与本次从头连播是两次独立的会话。

## 一条正片，一次从头播放

[Blender Foundation《Sintel》](https://durian.blender.org/download/) · [发布方频道元数据](https://video.blender.org/api/v1/videos/0eb052d0-fd51-43e6-aa33-ecdbf77a5d40) · [CC BY 3.0 及片尾要求](https://durian.blender.org/sharing/)。使用同一 UUID 对应的 239,096,915 字节 MP4，不裁切片尾。不保存影片或剧照。官方“1080p”这档的实际画幅是 **1920 × 818**，24 fps，不能写成 1920 × 1080。

在 Windows Chrome 159.0.8154.60 无头静音模式下，正常 1×，不触发快进、暂停、换线或跳过片尾。以媒体元素设源前的探针起点计时，不把元数据检查与浏览器启动时间算入起播耗时。

| 实测 | 结果 |
|---|---|
| 首次 playing | 2.288 秒，起播前 waiting 1 次 |
| 连续播放区间 | 0.000 秒 → 888.093 秒；自然 ended 一次，只有一个播放区间 |
| 从 playing 到最终采样 | 888.317 秒；共 90 个样本 |
| 浏览器帧计数 | 总帧 21,313，掉帧 0；视频帧回调最大间隔 115 ms，超过 1 秒 0 次 |
| 启播后 | waiting 0 次，stalled 0 次，seeking 0 次，error 0 次 |
| 媒体请求响应 | HTTP 206 × 10；拦截 0 次 |
| 音频解码字节计数器 | 14,452,738（不等于 PCM 大小、实际听感或全程音画同步） |

[连续播放时序](evidence/b22-sintel.json)约每 10 秒采一次；事件另记。首帧等待不算中途卡顿，末尾自然触发的 pause 不算用户暂停。全片 **14 分 48.093 秒**，即使完整播完，仍不满足 15 分钟的独立压力测试条件。一次桌面成功不能说明多日稳定、家庭网络、TV 或另一线路成功。

## 两项分开的补充实测

- [开头 3 秒音频](evidence/b22-audio.json)：同版 MP4 头部 2,000,000 字节，206 并核对 Content-Range；FFmpeg 内存解码 AAC-LC（44.1 kHz、双声道），各声道 132,300 个采样，整体均非静音，左、右 RMS 分别为 −21.28 和 −21.77 dBFS。**轨道标签 und**，无法据此认定英语原声。未外放、未试听。
- [英文字幕显示](evidence/b22-cues.json)：[发布方 SRT](https://durian.blender.org/wp-content/content/subtitles/sintel_en.srt) 仅在内存中转 WebVTT，Chrome 读回 26/26 条起止时间一致。用 **合成灰底静帧** 960 × 409，抽第 1、3、13、26 条比对“隐藏 → 显示 → 隐藏”：前后隐藏图逐像素一致，显示时下半部变化像素分别为 5,375、11,522、5,344、1,714。**不是叠在正片上同步播放的验收**；正片画面与字幕同帧比对未完成。英文字幕不等于英语原声。

## 复核与复跑

在仓库根目录运行，前两项离线，仅 Python 标准库；在线复跑需已有 Chrome、Python requests / playwright / imageio-ffmpeg / Pillow，约 239 MB 片源流量外加重取和元数据，使用新的输出文件名：

```powershell
python -B scripts/check_b22_sintel.py docs/qa/evidence/b22-sintel.json docs/qa/evidence/b22-cues.json docs/qa/evidence/b22-audio.json
python -B -m unittest discover -s tests -p 'test_*.py'
node --test tests/*.test.cjs

python -B scripts/probe_b22_sintel.py play-new.json
python -B scripts/probe_b22_cues.py cues-new.json
python -B scripts/probe_b22_audio.py audio-new.json
python -B scripts/check_b22_sintel.py play-new.json cues-new.json audio-new.json
```

离线核验不信任 passed 标记；重算时间、单区间覆盖、帧与音频推进、事件、字幕区域及双声道数据的一致性，不能验证原始日志的真实性。使用约 10 秒的采样间隔，要求计数与时间单调、相邻样本间隔 ≤12 秒、相邻时差误差 <1.5 秒、掉帧率 <1%、帧回调无超过 1 秒的空档、全片自然 ended。回归：Python 20/20，Node 36/36；本轮不涉及应用编译。

## 为什么电视端还不能播放这条片源

当前 [PlayerActivity](../../app/src/main/java/app/liteflix/tv/PlayerActivity.java) 只构建 AssetDataSource，媒体和字幕均由 asset:/// 加载，字幕语言固定 zh；[LocalRoute](../../app/src/main/java/app/liteflix/tv/LocalRoute.java) 仅允许相对资产路径，[正式包 BundledSamples](../../app/src/release/java/app/liteflix/tv/BundledSamples.java) 不返回试播线路。直接把网址放入目录不会打通 Media3。

下一步只对已审定的发布方 UUID、HTTPS 主机及路径建立独立的原生测试入口，验证 Range、重定向边界、版本时长与署名；不向 WebView 开放任意 URL，不改变本地样片路径规则。另验实际 TV 设备的首帧、声音、三处定位、字幕开关与同步、完整片尾、断网续播和返回焦点；备线须是同剪辑的独立来源。**本轮新增 TV 可播 0、独立备线 0、英语动画正式上架 0。**
