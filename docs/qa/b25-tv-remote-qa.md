# B25｜电视遥控器可操作的官方样片试播

2026-12-17，北京时间。基线 [B24](b24-sintel-https.md) `f3af5d4`。本轮只增加电视**调试版**的验收入口；未改变正式 App、主入口、线上目录、普通播放器、离线样片、原生输入或观看历史。

## 用电视遥控器试播（不需要 ADB）

仅在允许安装自有调试应用的 Android TV 测试设备使用。安装 `LiteFlix-TV-B25-debug.apk`（自有调试签名、单独的 `app.liteflix.tv.debug` 包名，不是 `app.liteflix.tv` 正式包）。跳过安装授权不可取。

1. 在电视应用列表找到 **LiteFlix TV · 试播诊断**，图块标有 **QA ONLY**。不是同一调试包保留的普通 LiteFlix TV 入口。
2. 遥控器按确定选「打开官方样片」，再按一次「确定：从官方片源开始试播」。第一次进播放器不联网，第二次确认才请求正片。可能需要几十秒。
3. 当出现「短播通过」或失败提示，按返回回到诊断页，焦点回到「打开官方样片」。结果上会列出 PASS / FAIL / INCOMPLETE、真实首帧或未取得首帧、媒体时间推进、渲染帧增量及技术状态。「复制验收结果」只写到本机剪贴板，不自动发送。

诊断入口不接受 URL、没有 WebView，也不会把调用者输入传给播放器。普通应用入口不启动诊断。若定制电视桌面不显示第三方的标准 Leanback 磁贴，请记录「未发现诊断入口」，不要把普通入口屏幕当成验收；本轮未验证小米桌面是否会隐藏第二磁贴。

## 什么算通过

必须是匹配 1920×818 / 888.093 秒的正片、已实际渲染首帧，并且播放可观测：媒体时间至少前进 1,500 ms、渲染输出计数至少增加 12、经过至少 1,200 ms 的真实时间。主动跳转或中断会重置尚未通过的窗口，不能算成实际推进；后续网络错误仍记 FAIL。只取得首帧且未推进不会通过，未启动或提前返回不计 PASS；启动超过 35 秒或 48 秒仍无法获足够推进会提示失败。**PASS 仍只是 TV 短播判定，不代表播放流畅、音频、字幕、全片结束或已经正式发版。**

唯一可请求媒体：[Blender Foundation 官方《Sintel》](https://durian.blender.org/download/)，[CC BY 3.0](https://durian.blender.org/sharing/)，保持署名及完整片尾；延续 B24 固定 HTTPS、禁止全部重定向、范围总长校验，未增加源站或权限。

## 实际验证

云端构建了 `debug` / `androidTest` 两个同签名 APK：175/175 JVM、36/36 Node、26/26 Python，Lint 0 错，仅 INTERNET。APK 反查确认两个 Leanback 磁贴、原手机/TV 主入口保持；新磁贴仅 Leanback，播放页仍非导出。签名与资源核验通过。独立试播 APK SHA-256 `23b309083505a7da067e341e5bba08d9885ab6426dd5477f903d826d2e860908`，伴包 `0f3ee543d45b5e99fea7af5071a315bf70ea7ebcce0c385480416e9759727724`。

新增 `sintel-menu` 伴包模式，定义了仅遥控确认打开私有播放页、不联网、直接返回、显示未完成并恢复按钮焦点的回归核对；旧 `sintel` 真实媒体探针也仍保留。**两种设备测试均只完成编译，未实际运行。** W256 无现成 Android TV AVD，未安装模拟器、不触 USB 手机、不重启旧云端软模拟器；没有已连接的实体电视验收。

```sh
./gradlew --offline --max-workers=2 :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
python3 -B scripts/verify_debug_apk.py
python3 -B scripts/verify_android_test.py
python3 -B scripts/verify_debug_isolation.py
node --test tests/*.test.cjs
python3 -B -m unittest discover -s tests -p 'test_*.py'
```
