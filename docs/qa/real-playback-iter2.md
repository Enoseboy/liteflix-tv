# 真实播放链路迭代 2：原生桥接与网络播放器（可编译，未电视验收）

日期：2026-12-20
基线：迭代 1 `0e487c4`

## 完成内容
- `Directory`：`playbackSnapshot()` 线程安全获取当前快照（不阻塞目录刷新）。
- `MainActivity`：
  - 新 Bridge `resolvePlayback(itemId, episodeId, requestId)`：独立 worker 执行 `PlaybackResolver`，最多 9 秒预算，结果通过 `LiteFlixTVHome.onPlayback(JSON字符串)` 回调；首版最多 `MAX_ROUTES=24` 条，不返回 URL。
  - 新 Bridge `playRoute(token, index)`：只接受进程内 `PlaybackSessionStore.SHARED` token 与合法下标，Intent 仅传 token/index/live，不传地址。
  - 新 Bridge `playLive(channelId)`：从 `live.json` 快照经 `LiveResolver` 解析 HTTPS DIRECT 频道并启动播放器。
  - 保留旧 `play(id, episode)` 给本地样片/官方绑定，避免破坏 B27 回归。
- `NetworkPlayerActivity`（新，Manifest 非导出）：Media3 ExoPlayer 网络 HLS/MP4/FLV 播放；VOD 进度证据/历史、换线保进度、失败自动换线、重试提示；直播模式不写历史、失败 3 次内自动重连、独立 OSD；复用 `RemoteControls` 键位与 `PlaybackDefaults` 偏好。
- `HttpsMediaDataSource`（新）：HTTPS-only、禁 userinfo、拒绝回环/私网主机、禁跨协议重定向、8 秒连接/读取超时。
- `PlaybackEvidence` / `Library`：扩展 `PlaybackRoute` 支持（VOD 动态时长学习、同集换线续播、历史按 item/episode 保存），保留原 `LocalRoute` 行为与测试。
- `PlaybackRoute`：新增 `title` 字段供 OSD 显示。

## 验证
- 在 ASCII 路径临时工作树（当前分支代码）运行：
  - `gradlew :app:testDebugUnitTest`：成功（29 个测试 XML，188 项，0 失败/0 错误/0 跳过）
  - `gradlew :app:lintDebug`：成功（0 error，15 warnings）
  - `gradlew :app:assembleDebug`：成功（debug APK 7,653,757 字节，仅构建验证）
- 本轮未改 UI JS，真实入口尚未在 WebView 页面接通；未上模拟器/实体电视，未重签或发布 APK；`sources.json/live.json` 正式数据仍需后续审定与接入。
