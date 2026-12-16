# LiteFlix TV B16｜核对字幕、比例和倍速的实际状态

2026-12-17（北京）。基于 B15 应用 `6906926ae9e93740f52d8b687f209f7e41cc4fde`；中间 `ee401a8` 只归档了 B12 的观测记录。**这次只改独立的验收包与日志检查脚本。应用 APK 与 B15 逐字节相同，不是新版界面或已修复进度的证明。**

## 此前不够的证据

B11 只核对了遥控操作和可见按钮的文字。文字从“开”改成“关”，不能证明播放器关闭了字幕，更不能证明字幕与画面相符。B16 增加独立的 `presentation` 验收入口，不向主程序新增接口，不改变播放时限。

| 项目 | 通过条件 | 不代表 |
|---|---|---|
| 首播 | 第 1 集本地自制片，正常 18 秒单线路时限；须先有足够真实画面进度 | 线上或外部电视播放成功 |
| 中文字幕 | Media3 实际选中 zh 文字轨，已布局的字幕层可见；当前 cue 与本地 12 段 WebVTT 的文本、时间窗一致 | 屏幕字形及安全区像素已校验 |
| 关字幕 | 暂停后按遥控，必须同时观察到文字轨禁用、取消选中、cue 清空 | 仅按钮文字改变不计 |
| 恢复字幕 | 原播放器重新选中 zh，正播放、比暂停位置前进至少 300 ms，并再次匹配正确 cue | 不能拿旧画面或切到其他播放器的回调顶替 |
| 显示比例 | 读 PlayerView 的实际 FIT → ZOOM → FILL → FIT | 16:9 样片无法证明非等比画面的裁切效果 |
| 倍速 | 读播放参数 1 → 1.25 → 1.5 → 2 → 0.75 → 1；在 1.25 档还须观察到正在播放且时间推进 | 不能代替按墙钟计时的精确倍速或音质验证 |

所有状态变化只来自目标 Activity 的遥控按键。测试只读可见视图绑定的播放器，不调用播放器 setter，不写伪进度。按键动作走主线程，等待数据不占主线程。首播失败即便重试后观测齐全，仍保留首播失败；独立重启按第 1 集对照，要求位置、完成状态、修订三项一致。

## 目前验证

- 142 项 JVM、29 项 Node、16 项 Python 通过。日志判定新增 5 项：错误分集、缺少选轨或 cue、字幕空档、暂停后未推进、倍速/画面证据不足均不得算通过。
- 调试包仅 INTERNET，独立测试包无权限；新增探针类和状态标记只在测试 APK，未进入应用。Lint 0 错误、8 警告。另目录重编译后应用包 144 个、测试包 7 个 ZIP 成员的内容相同；整包哈希与重编译结果不等。
- 按完全相同的应用 SHA 保留 B15 的 28 条离线页面记录及 70 个上映表配置；13 组离线横图回退用例重跑通过。以上不是字幕像素或播放器实播证据。
- **本报告不判 Android 模拟器上的新探针、实体电视、外部遥控器或授权线上内容通过**，这些需另附实测日志；未触发正式签名、发布或线上清单改动。

## 重跑

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
python3 -B -m unittest discover -s tests -p 'test_history_pair.py'
python3 -B scripts/verify_android_test.py
python3 -B scripts/verify_debug_isolation.py
node --test tests/*.test.cjs
# 隔离的 Android TV 模拟器需提前安装本次配对的调试包和独立测试包，使用默认字幕开、原比例、1×。
adb -s "$TV_EMULATOR" shell am instrument -w -e mode presentation app.liteflix.tv.debug.test/app.liteflix.tv.SmokeRunner > presentation.log
adb -s "$TV_EMULATOR" shell am instrument -w -e mode home app.liteflix.tv.debug.test/app.liteflix.tv.SmokeRunner > home.log
python3 -B scripts/check_history_pair.py presentation.log home.log
```

测试时另核对 APK、测试包哈希、ART 优化状态与前后进程变化；日志比对程序不负责认定进程已退出。手动重试后的独立数据用 `--after-retry`，即便匹配也只返回 3，不能作首次成功计数。证据目录 `docs/qa/evidence/b16-*.json`。

- 应用 SHA-256：`c3bca6a98b03e712bd2942ad502553e3b3bb6231ff822c55f0df51fb0d336b8a`
- 新独立测试包 SHA-256：`82ff5abd6b81e46f4195cb007ee7565b98781ba8ef185a2293d5231a0d5ac44f`
