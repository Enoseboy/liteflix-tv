# LiteFlix TV · v1.0.0 开发版 B15｜进度写入去重与跨进程读回

日期：北京时间 2026-12-17。应用基线 B14 `8a2724200f0f087fc771d470587566aaecf87568`。本次只准备开发分支增量，既不合并发布，也不改手机端、线上清单或系统设置。

## 解决什么

暂停、播放器状态回调、Activity 暂停及销毁有时会为同一个播放位置重复写历史。重复写入会改动时间戳，导致无法分辨新进度与同一位置的重复保存。B15 在同一次播放尝试中只保存一次相同的已确认位置和完成状态：

- 只记真实获得的正数进度，普通采样沿用 2 秒窗口；暂停、离开等边界即使不足 2 秒也保存新位置。
- 同一位置从未完变已完仍须保存，真正倒回后实际播放也能保存更小的时间值。不把跳转目标或过期回调记为进度，不在集/线路间共用去重状态。
- 只有 `Library.confirm` 接受后才推进内存检查点。保留原来的异步 `apply()`，不在 UI 线程强刷磁盘。**内存确认不是落盘成功**，不能据此宣称此前读回偏差已修复。

## 独立核验

新增 `scripts/check_history_pair.py`，只读两份原始 instrumentation 日志，输出去路径与设备标识的结构化判定。先看本轮的第一帧之后是否有至少 1.5 秒的媒体推进，再比对**相同分集**的毫秒数、修订时间和完成状态。由独立观察者核对两个不同的新进程与同一组 APK 的哈希；脚本本身不操作设备，也不会证明进程已退出。

| 探针 | 能核对的场景 | 不能替代的场景 |
|---|---|---|
| player1 / recovery / seek | 暂停后测试框架结束、再冷读；断读与定位另核其前置条件 | 不等于强杀或整机断电 |
| player2 | 仍在播放时记录进度，再由测试框架收尾 | 不等于用户按返回 |
| switch | 真实换线后按返回、退出 Activity，再冷读 | 不能用切线成功代替落盘 |
| hold | 仅独立测试包发出暂停标志 41 后等待，限定第 2 集自制样片，最长 180 秒 | 41 不是通过；需外部核对对应实例、进程终止、冷读和三项一致性 |

普通对照：退出码 0 表示两行完全相同；1 表示内容不一致；2 表示前提不足。若普通起播失败但手动重试后真的取得新进度，测试仍按失败返回，使用 `--after-retry` 单独核验时，即使三项完全相同也只返回 3，不能算首次起播成功。测试 APK 不含停止进程、强行保存或修改系统配置的逻辑。调试应用未嵌入测试包与等待标志。

## 已完成的验证

- 142 项 JVM 测试通过（新增 8 项）。合成 120 秒时钟、每 2.7 秒连续四次相同边界，44 组共少写 132 次，最终位置仍为 120000 ms。这是策略级测试，不是设备端耗时或磁盘寿命结论。
- 日志判定 11 项 Python 测试通过，包括相同时间不同修订、错误分集、旧检查点、重复字段、缺少读回前提、重试与首播混淆。测试中的时间仅为模拟输入。
- Node 29 项、同一调试 APK 解包后的 28 条离线页面记录、70 个上映表配置、13 组横图/回退检查通过。页面沿用 SHA 完全相同的 B15 预检包记录；独立横图脚本已重跑。三张原创 WebP 哈希与 B14 相同。4K 宿主机截图编码等待由 2.5 秒改为 20 秒；无尺寸观察器时先等真实 UHD 请求回调，防止读取上一次 networkidle 的结果。并未更改 App 的 18 秒起播预算。
- Lint 0 错误、8 警告。隔离重编译后应用 144 个、测试包 7 个 ZIP 成员内容相同，整包字节不同。应用仅 INTERNET、测试包无权限；已检查调试资源与正式源码隔离，未生成正式签名 APK。
- **不在本报告的通过项内：**B15 的 Android TV 实际运行、系统停止后读回、实体电视、真实网络故障与授权线上播放。B12、B13 的模拟器结果按各自包哈希单列，不可替代本版。独立读回未通过前，不宣称退回旧进度的问题已完全排除。

## 复测

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
node --test tests/*.test.cjs
python3 -B -m unittest discover -s tests -p 'test_history_pair.py'
python3 scripts/verify_android_test.py
python3 scripts/verify_debug_isolation.py
python3 scripts/verify_apk_art.py
# 用自己隔离环境中保存的原始输出，按实际场景选取参数
python3 scripts/check_history_pair.py probe.log home.log
python3 scripts/check_history_pair.py hold.log home.log --hold
```

证据：`docs/qa/evidence/b15-{debug,companion,ui,isolation,artwork}.json`。

- 应用 SHA-256：`c3bca6a98b03e712bd2942ad502553e3b3bb6231ff822c55f0df51fb0d336b8a`
- 独立测试 APK SHA-256：`3a7eb83844fef797d17d91c3dbe0391875bf4de9d4b631ce656f6ba85c1ea491`
