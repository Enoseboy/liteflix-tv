# LiteFlix TV 0.7.0｜离线线路与播放验收

2026-12-16 · 只供本机 QA。基于已验收 0.6.0（68bbc2fd…），与手机、旧 TV、正式应用互不覆盖。包名 app.liteflix.tv.routeqa；700 / 0.7.0-routeqa；minSdk 23，target 34。一次性测试签名，未使用正式密钥；0 权限，不访问网络，不改生产数据。

## 从遥控器开始

首页向右一次会看到《岛屿书店》。确定进入详情，向右选第 2 集再按确定。起播后向下打开控制栏，向右两次可切 720p / 360p。返回先关控制栏，再返回原来的集数和轮播位。按确定暂停、继续；控制栏隐藏时左右键 ±10 秒。关闭后从首页「继续观看」可续播同一集。

48 条原创测试资料中，只有 2 部含样片。《星际来信》与《岛屿书店》第 1 集共用上一版 35 秒 540p 信号图。第 2 集为新生成的 24 秒移动色块，用同一时间线编码出 720p 和 360p，二者不是两个独立网络源。另设仅有资料 40 条、待确认授权 1 条、仅网页 1 条、预检失败 1 条、直播预览 3 条；不打开任何网页、频道或未确认条目的视频。

## 核心改动

1. tv-routes.js 分开目录、授权、按片目和集号匹配、候选、起播、解码确认。只允许固定本机素材，禁止目录注入地址。预期时长、宽高不符即拒绝；统计候选数不等于起播数。
2. tv-local-player.js 只在视频真帧推进后记录。取消或换线会注销旧视频和尝试编号，迟到的错误、旧暂停或结束事件不影响新流。8 秒无推进可尝试同剪辑备用，候选用尽结束自动重试；手动重试另开一轮。暂停切画质不擅自播放，未播放过的拖动点不带过去。
3. tv-home.js 与 tv-home.css 区分样片、故障、授权待确认、仅网页、直播预览；播放提示自动隐藏。tv-nav.js 修复 1080p 宽按钮左右移动跳到斜下方的问题；四种缩放回归。
4. 保留 0.6 收藏、分集记录、搜索、原位返回、固定键本机存储桥。新增 CSP 禁止 frame / base / form；没有扩大 WebView 权限，未把第三方内容放入带存储桥的页面。

## 实测结果与边界

- Node 31 项，JVM 原生遥控键 16 项，apksigner / zipalign / 权限、媒体未压缩、成品资产一致性检查通过。
- Chromium 解出签名 APK 的 HTML 与三份 MP4，在 1280×720、1920×1080、3840×2160 中用方向键、确定和返回回归首页、8 个精选位、原焦点、搜索、收藏与恢复、播放、同集手动切换。1080p 第 2 集已确认 1.292 秒，暂停拖至 11.310 秒，改 360p 后仍暂停在 1.292 秒；恢复后切回 720p，从 1.833 到 1.958 秒，只有 1 条历史。别名搜索返回保持 1180px 横向位置。
- 故障注入单独在临时解包副本做：缺 720p / 内容换成错误时长和尺寸的影片，各自回落到 360p；两条均缺失时每轮只试 2 条、不写历史；退出检索不发媒体请求。注入等待状态后约 8.202 秒完成回落，从 1.042 秒接到 1.208 秒；旧视频追加迟到事件后仍推进到 1.458 秒。无外网请求、无页面异常。
- 以上是测试浏览器里的真实 MP4 解码与浏览器本地存储、JVM 及打包证据，不是 Android TV 模拟器、电视遥控器、原生 SharedPreferences 重启、线网 HLS、商业正片、同集异源或家庭网络验收。0.7 不是正式安装包。

## Media3 隔离探针

experiments/media3/ 中使用 [Google 官方 Media3](https://developer.android.com/media/media3/exoplayer/hello-world) 1.11.1 的 3 个实际 AAR 类和 Android SDK 36 编译 LocalRouteProbe，成功；另有 16 项纯 JVM 状态断言。代码只接受两个 [APK asset 路径](https://developer.android.com/reference/androidx/media3/datasource/DefaultDataSource)，没有接入 APK、没有拉起 Android 播放。参见 docs/media3-compile.log。探针仅把首帧加时钟推进当作观察信号，不等于连续视频帧确认。

最低 API 均 23；依赖自身清单包含 ACCESS_NETWORK_STATE / WAKE_LOCK。正式版须核查合并清单，按需精简权限，单独处理 Player 生命周期、焦点、Activity 返回栈、MediaSession、原生错误回传和同集身份；不可只用 READY、isPlaying 或发生 seek 认定成功。[官方播放器事件](https://developer.android.com/media/media3/exoplayer/listening-to-player-events)

## 复现

- Node 20+、Python 3、Playwright、Pillow、Chromium 或 Chrome Headless Shell。将 LITEFLIX_CHROME_PATH 指向本机浏览器。TV_QA_TOOLCHAIN 指向含 jdk/usr/lib/jvm/java-21-openjdk-amd64、sdk-platform/android-36、sdk-tools/android-16 的工具目录。
- 原始 ZIP 带了本次自有生成的精确媒体。若代码分支不保留 MP4，执行 sh tools/make-local-sample.sh 及 sh tools/make-local-episode.sh 从零生成；FFmpeg 版本会影响字节 SHA。build-tv-playerqa.py 只允许全新输出目录，不覆盖已存在 APK。
- 执行 node --test tests/*.test.cjs、python3 -B build-tv-playerqa.py，然后依次执行 tests/smoke-*.py。探针用 python3 -B experiments/media3/compile.py --fetch（仅这条可选命令从 Google 下载并校验固定依赖，未用于 APK）。
- 证据：docs/node-tests.log、docs/media3-compile.log、deliverables/build-verification.txt、packed-{web,playback}-smoke.json、packed-dpad-library-smoke.jsonl、packed-routes-smoke.jsonl。成品 SHA-256：e3a78d46932a17db0fd108e35f223652187506ee16f3b5a0a89d8d7559780ef5。
