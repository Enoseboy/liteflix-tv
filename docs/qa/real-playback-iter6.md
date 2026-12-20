# 真实播放链路迭代 6：源健康降级 + query 直播支持 + Release 静态验证

日期：2026-12-20
基线：迭代 5 `0e494a0`

## 完成内容
- **源健康与降级**
  - 新增 `SourceHealth`：连续 2 次失败/超时暂停，阶梯 30 分钟 → 24 小时 → 进程内长期停用；成功一次降一级；7 天未参与自动过期重置；内存态，不落盘。
  - `CmsMatcher.Result` 增加逐站 `SiteOutcome`（`siteId/state/ms`）；
  - `PlaybackResolver` 构造时跳过当前不可用站点，搜索完成后按逐站结果更新健康记录；`MainActivity` 在进程生命周期持有同一 `SourceHealth`。
  - 新增 `SourceHealthTest` 与 `PlaybackResolverTest.healthSkipsDisabledSourceAndRecoversFromSuccess`。
- **带 query 的直播 URL 运行时支持**
  - `CatalogData.channels` 对 `DIRECT` 带 query 的 URL 保留 `runtimeUrl`（仅当前新鲜网络快照内存态），磁盘缓存/DTO 不写 URL，仍标记 restricted 防泄漏；
  - `Item.json` 只输出 `runtimePlayable:true` 能力位，`LiveResolver` 可使用 `runtimeUrl` 解析；
  - `tv-model.js` 的 `describe/livePlayable` 支持 `runtimePlayable`；冷缓存仍保持受限状态，刷新后生效；
  - 更新 `LiveResolverTest` 验证带 `?token=` 的直连频道可解析且 URL 不出现在不可信位置。
- **Release 静态验证**
  - 在 ASCII 临时构建树使用一次性本地测试 keystore（非正式签名，不提交、不发布）运行 `:app:assembleRelease :app:lintRelease` 成功；
  - `aapt2` 检查：`app.liteflix.tv / versionCode 10000 / versionName 1.0.0 / targetSdk 34`，仅 `android.permission.INTERNET`，label `LiteFlix TV`；
  - `apksigner` 检查：v1/v2 签名有效、单签名（测试证书）；
  - Release APK（4,042,344 字节）资产仅 `index.html/tv-home.css/tv-home.js/tv-model.js/tv-nav.js` 与 dexopt，无 `signal/`、`fixture-island`、`airlab`、`art/`、`tv-local-player`、`tv:lf-local-signal`、`sintel` 等调试素材/字符串。

## 验证
- Gradle：`:app:testDebugUnitTest` **195 项全部通过**；`:app:lintDebug` 0 error；`:app:assembleDebug` 成功；`:app:assembleRelease` + `:app:lintRelease`（测试签名）成功。
- Node：38/38 通过；Python：42/42 通过；`check_real_playback_ui.py` 通过。
- 真实手机仓库只读快照冒烟：1,259 条目录、8 站点、80 直播频道（含 3 条 query 直连频道现在可在新鲜快照解析）解析正常；1 部中文电影约 9 秒返回 4 条 HLS 路线，1 个直连直播频道返回 1 条 HLS 路线。

## 边界
- SourceHealth 为进程内状态，杀进程后清空；如需持久化需另设计受控存储。
- Release APK 仅为本地测试签名构建验证，未使用正式 keystore，未上传/归档，未触发 `TV Release`。
- 未在 Android TV 模拟器/实体电视验收真实首帧、音频、字幕渲染、切台、选集、长播和断网恢复。
