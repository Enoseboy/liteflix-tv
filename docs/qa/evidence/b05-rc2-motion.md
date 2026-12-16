# LiteFlix TV · B05-RC2 · 原生媒体验证

**已验证：第 2 集 720p 主线冷启动超时，自动切换到 360p 本地 MP4 后，Android Media3 报出真实首帧；两次有效播放位置从 185 ms 到 2625 ms，推进 2440 ms。**

设备是 Android TV API 30 x86 模拟器（1080p 输出，纯 CPU 软件仿真，不等于视频分辨率）。独立测试程序直接启动非导出的原生播放器，媒体为 APK 内自制测试样片。判据是首帧、播放中视频时间戳推进与播放位置一致，并观察到至少两次持久化进度，其中相差超过 1500 ms。测试前无该集进度。下面仅摘录本应用事件与仪表返回值，未收录系统或其他应用日志。

### 原生播放记录（模拟器时钟，12 月 16 日，UTC）

```text
12-16 15:41:04.261  3271  3424 I LiteFlixSmoke: player2 +95ms starting prior=-1
12-16 15:41:16.519  3271  3424 I LiteFlixSmoke: player2 +12352ms entered-player
12-16 15:41:17.799  3271  3271 I LiteFlixTV: player-window-ready graceMs=120000
12-16 15:41:29.959  3271  3271 I LiteFlixTV: prepared line=0 episode=2
12-16 15:43:30.065  3271  3271 I LiteFlixTV: fallback cause=长时间没有画面 from=0 to=1
12-16 15:43:34.812  3271  3271 I LiteFlixTV: prepared line=1 episode=2
12-16 15:44:05.586  3271  3271 I LiteFlixTV: first-frame line=1 episode=2 start=0
12-16 15:44:08.591  3271  3271 I LiteFlixTV: motion-confirmed ms=185 640x360
12-16 15:44:08.959  3271  3271 I LiteFlixSmoke: player2 +184793ms first-earned=185
12-16 15:44:25.401  3271  3424 I LiteFlixSmoke: player2 +201229ms earned-motion=185->2625
```

### Android 仪表程序返回

```text
INSTRUMENTATION_RESULT: firstMs=185
INSTRUMENTATION_RESULT: laterMs=2625
INSTRUMENTATION_RESULT: mode=player2
INSTRUMENTATION_RESULT: previousMs=-1
INSTRUMENTATION_RESULT: wallMs=201236
INSTRUMENTATION_CODE: -1
```

整项测试耗时 201.236 秒。这只证明从启动播放器到自动切线、首帧及短时进度已贯通。120 秒为此候选的 CPU 模拟器诊断等待值；不是默认版 18 秒策略。此次没有证明主线 720p、1080p HLS、流畅长播、家庭网络、正版直播、实体电视或正常首页导航通过。独立的 720p 模拟器恢复菜单截图不属于本次播放器测试。

### 校验值（SHA-256）

- 候选 APK：`1c2f13032768cbb045c21a628ad0298fb93f795061cf153c42f165beb2f4759b`
- 同版独立仪表测试 APK：`36c0950c4f693a668d7887bfd16c94cb8384322621389c808ff210f2071b6efd`
- 仅含应用事件的日志：`b1b207fba7b4654e38db74b5976a05094899f04b6d64d921a98a2ac653749a0d`
- 仪表原始结果：`47931b84d2c2eb29bb63c0a9e059565f0b862f05e5fca31e142066292f5f126f`
