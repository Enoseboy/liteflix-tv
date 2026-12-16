# LiteFlix TV · B19 | 同线重看仍未追上时，再次明确重试

2026-12-17（北京时间）。应用基线 B18 `174f9c41278d561e06b3c916a2b401848b41d2b7`；仅改 `PlaybackEvidence.java` 和配套 `TailReplayTest.java`。不调整播放器、目录、音视频源、安装权限、计时和发布配置。

## 为什么做这次窄修

在 B18 同一隔离 TV 30 模拟器中，前一次暂停真实保存至 23,916 ms（全长 24,000 ms），重开独立进程再次确认。第一次短尾自然结束只有单帧，观众按确定后已能从 18,000 ms 回看；但如果回看后只拿到 23,898 ms、23,913 ms 这类仍早于旧存档的确认点，旧实现再次按确定会退到原来的极短尾段。后者在另一组同一播放器窗口内实测：第二次按确定确实回到 23,916 ms，随即只有首帧、自然结束，未取得有效进度，参见 `b18-avd-repeat-03`。没有篡改保存值。

## 行为与边界

- 首次手动重试逻辑保持。额外接住的只有**上一遍受保护的回看**：同一线路对象、同一未追上的保存值、原来就是最后 6 秒窗口、在末 1,200 ms 里已取得有效推进，却仍小于原保存值。上一段必须有首帧、自然结束且未标完成，期间无主动定位。
- 再次明确按确定回到**原先固定的尾段起点**，不会层层向前累加。没有定时器、自动反复播放或后台重试。上次没得到有效帧对、主动定位、换集换线、旧回调、仅停止/退后台、存档已改变或确实播完，均不适用这项新增条件。
- 没有把差几毫秒的片段算作播完。已验证位置真正追上原保存值前仍不给历史写入；只有已验证推进和正常自然结束才能完播。原有单线 18 秒、时间戳偏差限制、帧对规则与直播路径均未改。

## 定向回归

在未改的 B18 类上仅先添加 4 个 JVM 用例，运行 `./gradlew --offline :app:testDebugUnitTest --tests app.liteflix.tv.TailReplayTest`。16 个尾段用例中两项真失败，均为期望 18,000、实际 23,916。修复后覆盖实际两处停止值、重复手动选择 16 次仍不累积偏移、最后真实追上、旧回调、错集/错线路/存档改变、人工定位与未到达尾段等情况。

## 验收与复跑

- 调试 APK：`app.liteflix.tv.debug` / 1.0.0-debug / 10000，7,990,023 字节，仅 INTERNET，调试 v1/v2 签名；SHA-256 `8cfe182e0a69036af78d12f61f2ff797e77142cca0267b45fc8a9465ab112ae8`。测试伴包未改，SHA-256 `82ff5abd6b81e46f4195cb007ee7565b98781ba8ef185a2293d5231a0d5ac44f`。
- 修复后 16/16 尾段用例，全套 JVM 168/168、Node 32/32、Python 16/16；Gradle assembleDebug、assembleDebugAndroidTest 与 lintDebug 成功。干净源码树重构（复用工具缓存）两包 144 + 7 项文件内容相同，整包哈希不同，不是二进制级复现。
- 精确 APK 内页面离线 Chromium：合成与脱敏投影，960（DPR 2）、1920、3840 三档；脱敏 1,273 项、每档 16 个官网 ID 跳转回焦、70 项时间轴对照、封面横图和调试资产隔离通过。网页使用本地模拟桥，不访问官网，不计入 Android 实播。
- 在隔离 TV 30 模拟器上用本包覆盖同签名 B18，默认 ART 新进程只读。两集进度、修订与未完成标记全部保持；第 2 集仍为 23,916 ms。按键后的原生证据按同一哈希另记。未发布正式包，未测物理电视、外站播放或家庭网络。

```sh
./gradlew --offline --max-workers=2 :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
node --test tests/*.test.cjs
python3 -B -m unittest discover -s tests -p 'test*.py'
python3 -B scripts/verify_debug_apk.py
python3 -B scripts/verify_android_test.py
python3 -B scripts/verify_debug_isolation.py
python3 -B scripts/verify_apk_ui.py
python3 -B scripts/verify_apk_art.py
```

另以 B07 本地脱敏投影（SHA-256 `2ff095c61ad91bee9cc5fdff281ff84b68fb466a4d8df25a8933cc991629375b`）运行 `verify_apk_ui.py --catalog` 与 `node tools/verify-packed-calendar.cjs`。不将该投影放入本版本增量。
