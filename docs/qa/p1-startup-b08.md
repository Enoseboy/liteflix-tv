# LiteFlix TV · v1.0.0 开发版 B08｜首帧、推进与故障边界

日期：2026-12-17（北京时间）。应用基于 B07 `e318fd31ba5873f6425d32ba86c5333edc3874a8`。仓库另有文档提交 `846e4e4`，本次不改两份总文档。只用于开发验证，不是正式版，不覆盖手机。

## 这次修什么

- **启动时间预算**：每次选线单独计时，正常模式 18 秒。不再用 READY/缓冲状态来回跳动、反复拖动进度条充当进展。主动暂停、应用离开前台或系统抑制播放时停表；恢复继续使用原剩余时间。相同进度、跳转瞬间、过期播放器回调均不能产生新的有效进度。
- **播放器**：只调整本地调试媒体。逐行 MP4 用明确的提取器，启用兼容解码器回退，设置本地首播缓冲目标 350 ms、再缓冲 700 ms、最短/最长缓冲 1,000/5,500 ms。这些是配置值，不是首帧实测时间。未扩大网络、解析、直播或 WebView 权限。
- **验收分开**：原生播放器分别记录解码器就绪、首帧和确认向前推进；首帧不是持续播放。新的 `switch` 通过暂停、遥控器线路菜单和恢复播放检查同集换线。`pages` 只验证无效或缺失的官网票据被挡住，不会加载网站；此项不能替代真实官方网页或直播。
- 本包编译开关 `TV_SOFTWARE_DIAGNOSTICS=false`，未把旧版 120 秒纯软件诊断时限混入日常包。

## 构建及回归

- 包名 `app.liteflix.tv.debug`，1.0.0-debug（10000），minSdk 23，targetSdk 34；开发签名，v1/v2，目标包 6,949,181 字节，仅 INTERNET。没有正式签名、没有发版。测试包独立、无额外权限。
- 目标包 SHA-256：`1e59535d82a9235a7210336cb232e96560f7f48764d3009c7bf323ea96400a7e`
- 对应 instrumentation SHA-256：`0c634c29939c3571ed371b8e2bb4fb260581356a60da840b733fb8afcf5c34f9`
- 复建：在隔离空目录重建，目标 APK 内 129 项、测试 APK 内 7 项解压字节分别完全一致；签名后的容器 SHA 不同，不宣称 APK 文件逐字节一致。
- 78 项 JVM（含 5 项计时器边界）、20 项 Node 通过；Android Lint 0 错误、8 警告。三种浏览器视口（960×2、1920×1、3840×1）用 APK 原始页面和隔离桥执行纯按键回归；去 URL 的片库快照与单独夹具分测。70 个时间轴配置通过，16 个官网频道只核对 ID 移交，没有真实页面访问。
- 目录快照并非媒体授权；线上节目、家庭网络、实体 Android TV 及小米电视遥控器仍未验收，不能用这些数字宣称已通过。

## 原生 TV 模拟器单列

截止该源码冻结时，专用 Android TV API 30 x86 模拟器（1920×1080、无 KVM、纯软件 CPU 模拟）已完成冷启动，配对包原生验收尚未取得完整记录。B08 首帧、持续推进、遥控器换线与无效官网票据拦截均标为**待验**；后续若有结果，单独绑定本页 APK 哈希报告。B05 显式放宽时限的本地样片推进结果不沿用至本包。

## 复跑

1. JDK 17、Android SDK 36，按项目既有 Gradle 依赖执行：
   `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug`；
   `node --test tests/*.test.cjs`；
   `python3 scripts/verify_debug_apk.py` 和 `python3 scripts/verify_android_test.py`。
2. `python3 scripts/verify_apk_ui.py --chrome <本机浏览器>`，可另指定 `--catalog <已脱敏的本地快照>`；快照不入包也不入库。配合 `node tools/verify-packed-calendar.cjs <同一快照>`。
3. 仅在专用空白 TV 模拟器安装配对的 debug 和 androidTest 包；切换旧包和新包必须先核对两者的哈希并重新安装两份。执行
   `adb -s <验收模拟器> shell am instrument -w -e mode pages app.liteflix.tv.debug.test/app.liteflix.tv.SmokeRunner`；
   模式换成 `player2`（720p MP4）、`player1`（1080p HLS）或 `switch`。这些是单独播放器/票据测试，不从首页起步；`fallback` 才测试原生兜底菜单进入。播放器仅在合成片正常推进时写入该模拟器的本机片目历史。
4. 观察预期 `INSTRUMENTATION_CODE: -1`、无人工重试、存在先后两次证实推进；区分首选线路与 360p 兜底。切线另外要求目标线路及续播证据。不要把进程启动、播放器窗口、READY 或一帧静图当成功。
