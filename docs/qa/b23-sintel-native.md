# B23｜官方 Sintel 的 Media3 隔离试播入口

2026-12-17。基线：B22 `56f0c46`。[B22](b22-sintel.md) 是桌面 1× 全片解码证据；**这一轮的产出是仅调试使用的原生试播路径，不是正式上线。**

## 范围

- 调试 APK 私有 `SintelDiagnosticActivity` 不导出、没有 intent-filter、不读取传入 URL。从配套测试包显式启动，聚焦「确定」后才联网。首页、WebView、正式目录、普通播放器、离线样片、D-pad 默认路径及存档均不改。按返回或离开窗口释放播放器。不触碰手机版。
- 固定编译发布方 HTTPS URL 及 UUID `0eb052d0-fd51-43e6-aa33-ecdbf77a5d40`，使用系统证书校验。非 GET、非原地址、重定向（同站也拒绝）、非 206、错误的字节范围、编码、媒体类型或总长均不放行。Media3 附带的 ICY 等请求头不向源站透传。
- Media3 使用渐进 MP4，播放前核对 1920×818 与 888.093 秒（时长容差 ±100 ms）；不绕过原生检查，不将整数时长、轨道或片尾推断成观看成功。持续显示 [Blender Foundation / CC BY 3.0](https://durian.blender.org/sharing/) 署名，不裁掉片尾。本轮不接线上字幕，也不将 `und` 轨道标为英语原声。

## 证据

| 验证 | 结果 |
|---|---|
| Node / Python / JVM | 36/36、22/22、172/172。其中 4 个 JVM 用例覆盖固定清单/字节范围和版本、2 个 Python 用例核对调试与正式入口隔离 |
| 构建 | Debug、AndroidTest、LintDebug 成功，Lint 0 错；APK 仅 INTERNET，main/release 源码无诊断入口 |
| 本版 Debug APK | SHA-256 `278f9e450a5d18cc1111db22d63351dbb24ca702c1376eb4126898d3c75e4f09`；7,611,446 字节，调试签名 |
| 本版 AndroidTest APK | SHA-256 `d44325cc3ec5387efe6181fed1f6643836e7421d9a4cd3194469ccfcb7a4b567`；38,257 字节，同调试签名、无自带权限 |
| 云端访问官方媒体 | 主机单次 0–1023 字节请求返回 503，不是源站持久故障证据；B22 在 W256 同版浏览器实测 10 次 206 |
| 隔离 Android TV API 30 | **两次无 KVM 软启动分别使用 5592（超出推荐端口）与 5586；每次 360 秒预算内均未达到 `sys.boot_completed=1`。第二次有系统服务与电量日志，但未安装 APK，未运行探针，无首帧结论。** |

**未验收**：物理电视、完整 Android 播放、听感、字幕同步、家庭网络、独立备线和正式版；未发版，不更新线上分类。

## 复跑

```sh
./gradlew --offline --max-workers=2 :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
node --test tests/*.test.cjs
python3 -B -m unittest discover -s tests -p 'test_*.py'
python3 -B scripts/verify_debug_apk.py
python3 -B scripts/verify_android_test.py
python3 -B scripts/verify_debug_isolation.py
```

仅在隔离 Android TV 模拟器安装这两个同签名 APK。以该模拟器序列号运行 `adb -s <隔离模拟器序列号> shell am instrument -w -e mode sintel app.liteflix.tv.debug.test/app.liteflix.tv.SmokeRunner`。探针用方向键中心键确认，只有渲染首帧、实际位置推进 ≥1.5 秒及解码器渲染输出计数增长 ≥12 才算短播；再测试返回。这个探针不跑整片，也不写观看历史。

下一个验收顺序：先在能正常访问官方媒体的隔离 TV 环境跑到短播门槛，再验证三个时间点定位、真实字幕和听感、全片到完整片尾、观察断网恢复，最后才考虑正式持久入口。不要通过改 TLS 校验、部署第三方代理或换成其他节目来刷通过。
