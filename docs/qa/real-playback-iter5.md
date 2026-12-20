# 真实播放链路迭代 5：字幕 + 直播切台 + 播放器选集

日期：2026-12-20
基线：迭代 4 `be94c11`

## 完成内容
- **字幕**
  - `NetworkPlayerActivity` 监听 `Tracks` 变化，识别 HLS/流内文本字幕轨；
  - 遥控“字幕”键在存在文本轨时真正开关 `TRACK_TYPE_TEXT`（`TrackSelectionParameters.setTrackTypeDisabled`），无字幕轨才提示“当前线路暂无字幕”；
  - OSD 动态显示“字幕 开/字幕 关/无字幕”；沿用 `PlaybackDefaults` 默认字幕偏好。
- **播放器选集**
  - 新增 `PlaybackPlan`：一次 CMS 搜索同时为同一剧集的所有目录集数生成路线；
  - `PlaybackResolver.plan()` 返回按集组织的路线（最多 200 集、每集最多 24 路），原 `resolve()` 保持兼容；
  - `PlaybackSessionStore.register(PlaybackPlan)` 保存多集路线；
  - `NetworkPlayerActivity` 支持播放器内上一集/下一集/选集面板，切集按该集历史进度续播、空线路给出明确提示。
- **直播切台**
  - `LiveResolver.all()` 基于 live 快照按原顺序生成最多 500 个直连频道；
  - `PlaybackSessionStore.registerLive/getLive` 保存不透明直播会话和当前选中频道；
  - `MainActivity.playLive()` 启动直播会话时携带全部可播频道，Intent 仍只传 token；
  - `NetworkPlayerActivity` 直播模式支持：
    - `CHANNEL_UP/DOWN` 或媒体上一/下一键切台；
    - 方向键上/菜单键呼出频道列表，上下选择、确定切换、返回关闭；
    - 切台后 OSD 显示频道名与分组，不写观看历史。
- 新增/更新测试：`PlaybackResolverTest.planKeepsAllEpisodeRoutesFromSingleSearch`、`LiveResolverTest.all()`、`PlaybackSessionStoreTest.liveSessionCarriesOrderedChannelsAndSelection`。

## 验证
- Gradle `:app:testDebugUnitTest` 192 项全部通过（29 个 XML，0 失败/0 错误/0 跳过）；`:app:lintDebug` 0 error；`:app:assembleDebug` 成功。
- Node 38/38、Python 42/42 保持通过。
- 未在 Android TV 模拟器/实体电视验证实际字幕渲染、直播切台画面、选集连续播放和遥控手感；本轮不发布 APK。

## 边界
- 字幕覆盖等：流内文本字幕轨开关；外部 SRT/WebVTT 字幕 URL 目前数据契约无标准字段，未伪造接入。
- 直播频道列表当前来自已校验的 `live.json` 直连频道（不含官网 `page`，官网仍按白名单入口处理）。
