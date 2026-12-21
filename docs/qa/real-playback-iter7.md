# 真实播放链路迭代 7：手机数据快照、UI 健康展示与桌面全量校验

日期：2026-12-20
基线：迭代 6 `2076fb0`

## 完成内容
- **复制手机端数据用于离线验证**（按 owner 授权）：
  - 将手机仓库 `liteflix-catalog` 的 `catalog.json`、`sources.json`、`live.json` 复制到 `app/src/test/resources/phone/`（仅测试资源，不进 APK，不改手机仓库）；
  - 新增 `PhoneSnapshotTest`：离线解析 8 个站点、>1200 目录条目、≥70 直播频道（含 query 直连频道运行时可解析且 DTO 不泄露 URL），并用真实目录条目验证 `PlaybackResolver` 匹配。
- **UI 源健康展示**：
  - `SourceHealth.statuses()` 暴露健康快照；
  - `MainActivity.Bridge.sourceHealth()` 返回脱敏状态数组；
  - 设置页新增“片源健康”区域，展示失败/暂停/降级/长期停用站点；`check_ui_source_polish.py` 覆盖设置页展示与滚动回归。
- **URL 策略纯 Java 化**：
  - 新增 `MediaUrlPolicy`（HTTPS-only、拒绝 userinfo/回环/私网/超长），`HttpsMediaDataSource` 复用；
  - 新增 `MediaUrlPolicyTest`，并修正了 `172.16-31` 私网判断。
- **发布脚本测试与 Release 静态验证脚本**：
  - 新增 `tests/test_update_tv_release.py`（元数据生成、排序、拒绝非法分支/路径/版本、失败不覆盖已有文件）；
  - 新增 `scripts/verify_release_apk.py`（包名/版本/权限/Label/Leanback/签名 v1+v2/资产清单/调试字符串扫描）；
  - 更新 `scripts/verify_debug_apk.py` 的 Activity 边界，覆盖新增非导出 `NetworkPlayerActivity`。

## 验证结果
- Gradle：`:app:testDebugUnitTest` 197 项通过；`:app:lintDebug` 0 error；`:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:app:assembleRelease`、`:app:lintRelease`（临时测试签名）全部成功。
- 静态审计脚本：`verify_debug_apk.py`、`verify_android_test.py`、`verify_debug_isolation.py --release`、`verify_release_apk.py` 全部通过。
- Node 38/38；Python 44/44（新增 2 个发布脚本测试）；Chromium：`check_real_playback_ui.py`、`check_ui_source_polish.py` 通过。
- Release 静态结果：`app.liteflix.tv / 1.0.0 / 10000 / minSdk 23 / targetSdk 34`，仅 `INTERNET`，资产仅 5 个 TV UI 文件 + dexopt，无调试媒体/样片标记；v1/v2 单签名（临时测试证书，非正式发布签名）。

## 边界
- 仍无实体电视/模拟器运行；未使用正式签名，未归档/发布，未触发 `TV Release`。
- 手机端工作流当前只在 TV 侧复制数据快照并消费；不复制手机端 CI 脚本，不修改手机仓库。
