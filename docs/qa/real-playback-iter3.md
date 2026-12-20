# 真实播放链路迭代 3：WebView 接通真实播放 + Apple TV 风格

日期：2026-12-20
基线：迭代 2 `1e70ebe`

## 完成内容
- `tv-home.js`：
  - 详情页对真实片库片目/剧集新增 `resolvePlayback(itemId, episode, requestId)` 调用与 `正在查找播放线路…` 状态；实现 `LiteFlixTVHome.onPlayback(raw)` 回调处理 ready/empty/error/cancelled/超时，并自动 `bridge.playRoute(token, index)`。
  - 找到多条线路时在详情页生成线路按钮（只展示站点/线路/集标签，不展示 URL），可遥控选择；空结果/失败保持详情页可重试。
  - 直播 DIRECT 频道详情显示“播放直播”，只调用 `bridge.playLive(channelId)`；PAGE 官网入口保持原逻辑；本地样片/官方绑定保持旧 `bridge.play` 路径。
  - 关闭详情清理待处理请求与定时器。
- `tv-model.js`：`describe` 区分直连直播（`kind=live`）与未获准直播目录；新增 `livePlayable()`。
- `tv-home.css`：Apple TV/tvOS 风格覆盖——近黑背景、玻璃侧栏/弹层、白色强焦点与蓝色强调、圆角浮起卡片、电视端大标题；保留原有布局尺寸和无横向溢出。
- `PlayerActivity` / `NetworkPlayerActivity`：原生播放器 OSD 改为暗色圆角面板、白色文字、选中项蓝色胶囊。
- 新增离线回归脚本 `scripts/check_real_playback_ui.py`：1280×720/1920×1080 覆盖真实 VOD 查找→回调→自动 playRoute、空结果状态、直播直连 playLive、Apple TV 样式 token，0 外联/0 页面错误。
- `tests/tv-ui.test.cjs`：补充 `livePlayable()` 边界断言。

## 验证
- Node：38/38 通过；Python：42/42 通过。
- Chromium 离线：`check_real_playback_ui.py`、`check_ui_source_polish.py`、`check_b26_living_room.py`、`check_b27_retry.py`、`check_b27_official_home.py` 全部通过。
- Gradle（ASCII 工作树）：`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 成功；Lint 0 error；debug APK 可构建（仅验证，未签名发布）。

## 边界
- 尚未在 Android TV 模拟器/实体电视验证真实网络起播、首帧、音频、遥控切台或长播；WebView 测试使用假原生桥。
- 未修改手机仓库，未发布正式 APK。
