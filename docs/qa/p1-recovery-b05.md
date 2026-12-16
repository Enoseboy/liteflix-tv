# LiteFlix TV 1.0.0 · B05 | 主页故障恢复与真实起播取证

基于电视开发分支 `v1.0.0` 的 B04 `e170554`。这是隔离 debug 版本，不是正式包。未合并 main、未触发发布，未改手机工程、线上清单或签名配置。

## 对用户可见的修复

- 部分 Android TV 的旧版 WebView 可能在主页绘制前终止。B05 对初始化异常、API 26+ 的渲染进程退出，以及页面 30 秒未就绪，提供独立原生恢复界面。旧网页销毁并使桥失效，不再让黑屏成为唯一结果。
- 方向键可选“重新载入主页”“退出”。开发版另有本地样片入口，正式源码的 release 分支不暴露测试样片。确定键按下和抬起必须成对；取消、焦点改变和长按重复不得误触。
- 启动播放先让出按键和窗口焦点，偏好读取、播放器布局和解码初始化延到窗口获焦之后。已知的内置 MP4 只创建匹配的解析器；HLS 仍使用 Media3 标准分段处理。片源、分段、字幕均仅从 APK assets 读取。
- 正常构建（包括 x86 debug）使用 18 秒无进度超时。120 秒**只**在显式 `-PtvSoftwareDiagnostics=true` 的独立调试构建、指定测试机型、debug 三个条件同时满足时启用，版本后缀为 `-cpu-diag`，启动器名称标为“模拟器诊断”。对 release 固定关闭，宽限不替代首帧与实际进度判据。

## 核验该默认构建

- 包名 `app.liteflix.tv.debug`，版本 `1.0.0-debug`。SHA-256：`7eed31db23ebd7fd94dd867f2ceb18df7f524212da24402e83f21916bea6de32`。仅保留 INTERNET；无安装、存储、唤醒锁权限。独立的仪表测试 APK 不嵌入目标应用，不增加权限。
- OpenJDK 21、Gradle 8.13、Android SDK 36，离线构建和签名自检通过。58 项 JVM 测试、12 项 Node 测试通过；Lint 无 error，7 条 warning 见 `evidence/b05-debug.json`。同一调试配置下在空目录重建，目标 APK 哈希相同，非 META-INF 条目 115/115、独立仪表条目 4/4 一致。
- 从此 APK 原样解出 5 项 UI 资源，Chromium 离线执行两组各 7 个场景，含 4K 和去链接的 1,273 条目录投影，无外部请求和 JS 错误。这是模拟桥测试，不冒充原生电视运行。

## Android TV 上的实测，分包记录

1. Android TV API 30 / x86 纯 CPU，原 WebView 90 曾在加载时崩溃。**B05-RC2** 在 1280×720 模拟器真实显示恢复菜单，图像 SHA-256 `1cb1388f7acfa6a45c7345b67d9542123770d75dfe8f67be4a4bddd3cd499ef1`。此轮从菜单进入播放器后发生窗口失焦超时，未证明通过。已在默认版修改按键派发及窗口启动顺序，不能据此断言实体设备已恢复。
2. **B05-RC2 诊断候选**在另一台 API 30 x86 1080p 输出模拟器上，由独立仪表直接进入原生播放器。第 2 集 720p 冷启超时，切到 360p 备用 MP4 后，首帧、有效运动和保存位置 185 → 2625 ms 均取得证据，仪表耗时 201.236 秒。此项不是 720p 主线或默认版证据。见 `evidence/b05-rc2-motion.md`。
3. **本次默认 18s debug** 在同一 1080p 输出模拟器覆盖安装。外部仪表读回第 2 集上轮进度 2625 ms，核对了 18000 ms 的实际看门狗。主线触发换线，备用线亦未能在时限内输出有效运动。仪表返回 `no-earned-motion`，firstMs / laterMs 均为 −1，CODE 0，**未通过**。冷启动时系统连续记录 Media3 字节码校验延迟，不能据此判断真实设备，也不延长正常超时掩盖失败。原始应用事件见 `evidence/b05-default-motion.json`。

## 可复跑步骤

先在隔离开发目录准备 JDK 21、Android SDK 36 与构建工具 36.0.0。首次拉取依赖后可用离线构建。测试程序与目标使用同一临时调试签名；不需要生产密钥。

```sh
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
node --test tests/*.test.cjs
python3 scripts/verify_debug_apk.py
python3 scripts/verify_android_test.py
python3 scripts/verify_apk_ui.py
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e mode player2 app.liteflix.tv.debug.test/app.liteflix.tv.SmokeRunner
```

`player1` 测第 1 集本地 HLS，`player2` 测第 2 集 MP4，均绕开主页；`fallback` 等待真实原生恢复菜单，从那里用确定键触发第 2 集，若主页正常则不强造故障。仪表只看本次新写入且剪辑相符的历史记录，要求两次有效进度相差至少 1.5 秒。不因进入页面、prepare、旧进度或一次 seek 判定起播。上面的默认测试使用初版独立测试程序。新伴包只在可见“播放失败”提示和本应用获焦时，补测不超过两次确认键重试；即使重试成功，初次失败仍记为 CODE 0，另列 `motionAfterRetry`，不更改目标 APK。调试签名不一致时，保留已有隔离包数据，恢复原本的开发构建环境，不卸载、不降级、不绕过签名检查。

## 未验收

实体电视、完整 WebView 在故障机型上的首页、1080p 正常长播、家庭网络、正式签名、线上授权直播和点播均未由此轮证明。上线禁用诊断构建；不得用“片库已收录”代替播放成功。
