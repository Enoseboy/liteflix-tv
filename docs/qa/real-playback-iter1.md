# 真实播放链路迭代 1：原生数据解析层（离线）

日期：2026-12-20（非电视验收、未构建 APK）
基线：`feat/tv-ui-source-polish`（`1d66765`）分支 `feat/tv-real-playback`

## 完成内容
- `PlaybackRoute`：原生路线模型，只允许 HTTPS 媒体地址（运行时 query 签名保留在原生内存）；`toString()` 不输出 URL。
- `PlaybackSessionStore`：进程内不透明会话 token，绑定 item/episode 与路线列表，15 分钟 TTL、数量上限，不落盘。
- `CmsHttpClient`：绑定单个 HTTPS CMS 源的生产 HTTP 适配器；`ac=detail` 失败回退 `ac=videolist`，禁重定向、禁压缩、限长限时、异常脱敏。
- `PlaybackResolver`：基于固定 `CatalogRepository.Snapshot` 搜索、按标题（忽略空格/标点）和年份匹配、按 catalog 季集位置选择线路，同 URL 去重并保留多站/多线路顺序。
- `LiveResolver`：把 `live.json` 中非受限的 HTTPS DIRECT 频道转为原生 `PlaybackRoute`（HLS/FLV/MP4），并识别官方页能力。
- `CmsMatcher` 放行运行时 HTTPS query 媒体候选（不再丢弃签名 URL），保持页面/非 HTTPS 拒绝；`CatalogData.Item` 增加季集序号计算。
- 新增/更新单测：`CmsHttpClientTest`、`PlaybackResolverTest`、`LiveResolverTest`、`PlaybackSessionStoreTest`、`CmsMatcherTest`。

## 验证
- 本机 JDK 17 + org.json/JUnit 临时编译运行：78/78 通过（含原有数据层与恢复货架测试）。
- Node 38/38、Python 42/42 回归保持通过。
- 未运行 Android Gradle/Lint/APK；未接入 `MainActivity`/`PlayerActivity`（下一迭代）。
