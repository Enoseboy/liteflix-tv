# LiteFlix TV · v1.0.0 开发版 B10｜只用原创信号的双台切换实验

开发基线：`180b416afd2c5de38b7d255f6a54c05b25252517`（B09）。日期：2026-12-17 北京时间。只在电视工程迭代，不写手机仓、线上清单、正式签名和发布分支。

## 使用与界限

- 入口：调试包「我的 → 本地样片 → 双频道切台实验」。上或下、频道加减键切台；左或确定打开选台，菜单内方向键选择、确定换台，返回先收起菜单，再返回退出。暂停后按确定回到当前滚动窗口，不播放过期片段。切台时丢弃旧播放器的迟到事件。
- 两路都是**自制测试画面**，不是任何真实电视台，任何阶段不占用线上频道。正式直播的授权计数未变，官网仅作为网页入口。调试入口不接收 URL，原生端只认指定实验 ID 和单集 ID，点播收藏、历史、续播与本地频道时钟相互独立。
- 频道 A 为潮汐信号 640×360 / 12fps，B 为海岛信号 640×360 / 24fps，两者 H.264 视频与 AAC 音频。每台 6 个 4 秒片段，按设备单调时钟每 4 秒轮换一次，由 Java 原生生成 20 秒动态 HLS 窗口。播放清单无 ENDLIST，循环处以 DISCONTINUITY 标出，旧窗口退出后递增 DISCONTINUITY-SEQUENCE。
- 播放只用专属内存清单和精确匹配的资产，不存在 HTTP 默认回退。播放器首帧、运动和稳定推进分开计：必须是 Media3 标记 live、实际播放、有首帧的连续递增视频时间戳，累计不少于 1 秒才能显示「画面推进中」；暂停、回跳、重复时间戳或大跨度跳变中断证明。每次开台的未推进超时维持 18 秒，没有延长。
- 主工程只保留通用的类型化本地动作入口，动作标签和实验 ID 由 debug 变体提供；release 不提供动作、样片或恢复入口。调试路径不需要网络权限升级，也没有新 Activity 或新的 WebView 接口。

## 这轮查出并修复的问题

第一次检测循环切点时，虽然 HLS 已声明间断，FFmpeg 对部分重排窗口仍报传输流包不连续。已在转封装阶段给每段设置 MPEG-TS 初始间断标记，并对**每个可能起点**严格复测。只保留正式实验用的 12 个不同 TS；静态检查清单只在生成期间供 ffprobe 读取。

## 验收情况

1. FFmpeg 7.1.6 将两份原始调试 MP4 重新转封装，12/12 段与仓内资产逐字节相同，共 537,680 字节。运行真正的 AirWindow.java，生成 2×6 个不同相位的滚动清单；分别在临时副本加 ENDLIST 做有限时长解码。FFmpeg -xerror 解码视频和音频：A 六组×240 帧、B 六组×480 帧，共 **4,320 帧**，无外网请求。这里是重叠窗口检查，不是 240 秒连续实播。
2. Gradle 默认 debug 与独立 Android 测试 APK 构建成功；98 个 JVM 用例、26 个 Node 用例，Lint 0 错误 / 8 警告。权限仍仅 INTERNET，伴随测试包无权限。冷净副本提取检查：两个 APK 分别有 141 和 7 个归档成员解包后逐项一致；两个签名容器 SHA 均不逐字节相同。实际 APK 的 12 段摘要和标签、代码标记均核过。
3. 从精确 APK 提取首页，在 960×540 @2、1920×1080 和 3840×2160 三种视口执行纯键盘/假桥回归。去地址目录保留 482 部电影、713 部剧集、78 个频道；每个视口验证 16 个官网 ID 交接、8 组直播和本地双台 ID 交接，未打开官网。70 个日历视图和既有搜索、栏目返回、首页回归通过。六个细分栏目仍受源字段缺失限制，没有借用题名、地区或标签硬填片目。
4. **未在本报告验收**：Android TV 模拟器或实体电视上的 A→B→A、网络真实直播、官方页面能否加载或可观看、长期稳定性、家用 Wi-Fi、正式签名包。独立跑测会用具体 APK 哈希单列；不能用上述宿主机解码或模拟桥接替代。release 源目录检查通过；本轮没有构建、签名或提取任何 release APK，所以证据中 releaseApk 为 null。待有正式 APK 时必须再检查零实验媒体和零实验标记。

## 复测命令与证据

```sh
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
node --test tests/*.test.cjs
sh scripts/create_debug_broadcast.sh /path/to/nonexistent-directory
python3 scripts/verify_air_windows.py
python3 scripts/verify_debug_isolation.py
python3 scripts/verify_debug_apk.py
python3 scripts/verify_android_test.py
# 只有已批准构建的正式包才使用下行，不会发起构建或签名：
# python3 scripts/verify_debug_isolation.py --release /path/to/approved-tv.apk
# 专用已安装成对测试包的 Android TV 调试设备，不能用作正式台证明：
# adb shell am instrument -w -e mode live app.liteflix.tv.debug.test/app.liteflix.tv.SmokeRunner
```

- 设备测试要求 A 台有连续画面 → 下切 B 台有连续画面 → 暂停 → 左键列表选回 A → 有连续画面 → 退出；比对点播观看历史原封不动。任一步超时均失败。
- 证据：`docs/qa/evidence/b10-{debug,companion,ui,host-air}.json`。正式包验证用脚本还要核对包名与非调试属性，不会将 debug 冒充正式包。
- 默认 APK SHA-256：`7de20a847ef73f9de00c6187e807b964ac1341140085a7d8da66945ab91b61c4`
- 测试 APK SHA-256：`dbdb3dd9ccd0e053a4cfa0acde48c50cc98299c15261b88cc86b37def7da4776`（单独安装；不内嵌在 TV 包中）
