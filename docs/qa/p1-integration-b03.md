# LiteFlix TV · 1.0.0 工程快照 B03

2026-12-16。沿 TV 专用工程开发基线 `59070709c98ea93240b5cf13485ba596797aa201` 增量实现。**供功能验收，不是正式版，不能当家庭日常播放包。** 本记录冻结的是构建、JVM、静态与离线浏览器测试；Android 模拟器、实体电视、真实授权片源和长播须分别给证据。未改手机仓，未发版。

## 建议先试什么

- 安装后显示 **LiteFlix TV 开发版**，包名 `app.liteflix.tv.debug`，不覆盖正式 TV 或历史 QA。系统要求 Android 6.0+，设备需可用的系统 WebView 和视频解码器。
- 若仅看到两项开发测试条目，那是片库尚未取得，并非完整片库只有两部。进设置查看各清单状态，必要时手动刷新。首页只显示不超过三条横排，完整资料在电影、剧集、直播和搜索。接到真实片库后，独立的“本地样片”入口可继续做硬件测试。
- 先选原创合成片《潮汐信号》。第 1 集有 48 秒 1080p HLS、WebVTT 和同剪辑的 360p MP4；第 2 集有 24 秒的 720p / 360p MP4。两集进度独立。再选《海上来信》，只有资料，不应进入播放器或生成观看进度。
- 播放时，无控件按确定暂停/继续，左右跳 10 秒，上看信息、下开控制条。可选集、切换两条同剪辑线路、开关字幕、切画面比例和倍速；返回逐层关闭选择器、控制条、播放器。示例只有单音轨，未验多音轨。
- 清单里列名、上游检测通过、获得播放许可、解码起播、稳定长播各自独立。此包不对第三方在线内容做播放承诺，不加载不明来源的海报和横幅。不能把 1,195 个资料条目当成 1,195 个可播节目。

## 工程约束与变更

| 项 | 实现 |
| --- | --- |
| 构建 | Gradle Wrapper 8.13（含发行包 SHA-256）、AGP 8.13.2、compileSdk 36、Build Tools 36.0.0、target 34、min 23；Java 17 源码，本轮使用 JDK 21。AndroidX Media3 1.11.1，编译/运行与 Debug 单测依赖锁见 app/gradle.lockfile。 |
| 签名隔离 | 正式配置 app.liteflix.tv / 1.0.0 / 10000。仅从 TV_KEYSTORE_FILE、TV_KEYSTORE_PASSWORD、TV_KEY_ALIAS、TV_KEY_PASSWORD 读取正式签名上下文，缺项不得回退到 Debug。本轮缺项校验按预期失败；未执行正式构建或读取签名密钥。 |
| 桌面与权限 | 320×180 Leanback 横幅和独立矢量图标、可选触屏、仅显式主入口可外部启动。合并清单与 APK 中均只有 INTERNET。关闭备份、全局明文、外部文件访问、任意 URL 导航、混合内容、调试及 WebView 联网。 |
| 数据 | 仅原生工作线程只读指定仓库的三项静态清单，先显示上次校验过的缓存，刷新失败不清掉其它项。页面只得到去 URL 的精简投影与必要的单集 ID。详见同目录 p2-data-v1.md；其 JVM 联网结果不代表 Android 已联网。 |
| 页面 | 本地 HTTPS 虚拟源只供应 index.html、1 个 CSS 与 3 个 JS；拒绝其余请求。电视分区与键盘搜索、12 张精选上限、海报横排、电影/剧集按年和地区筛选、每页 24 项、直播分组、返回回位、收藏、历史与设置。系统 API 29+ 试用本机 ICU 拼音转换，用户词条/多音字及厂商裁剪未实测，中文和别名仍可用。 |
| 播放 | 只有在原生校验 ID、集号且找到 Debug 明确绑定的本地媒体时才进入不可导出 PlayerActivity。Media3 仅使用 AssetDataSource，连 HLS 分片也不接受网络 URL。首帧后结合视频 PTS、播放时钟及片长判断真实推进，跳转目标不写成已观看；切集与同剪辑换线分别处理。 |

## 冻结证据

- Debug APK 6,885,305 字节，SHA-256 `dc69f9bffabb6d81a6071aa1f84a5b33fc3d8be0110757fa31c45e0bfc390292`。本地 Debug 证书 v1/v2 验签通过，验证 22 个打包资源与源文件逐字节一致。详见 `evidence/b03-debug.json`。
- JVM 41/41（15 个原生边界和遥控状态、26 个 P2 数据层）；Node 12/12。Lint 0 错误、7 警告：目标 SDK、API 24+ 网络配置属性、重复 TV 标签、注解依赖、横屏说明两处、横幅密度。保留任务书 target 34、横向电视入口及活动独立标签。
- Chromium **模拟桥**：对 APK 内五项页面资源做 2 组 × 7 条检查。空状态、本地验证、合成片目或真实脱敏投影（1,195 影视资料 + 78 频道）。视口 960×540@2、1920×1080、3840×2160。横向回绕、选集、未授权不启动、返回与刷新焦点、24 项翻页、搜索键盘，无外发或脚本报错。详见 `evidence/b03-ui.json`。未提交真实目录、外站网址、图片、用户数据或密钥。
- **仍未验收**：APK 在电视上的安装、WebView、Media3 解码及切换由后续运行时证据单列；授权网络线路、直播/网页隔离接入、字幕/音轨完整验证、断网/回网、长播、更新通知、正式签名及覆盖升级均未通过本次检查。未放行 TV Release。

## 复跑（从项目根目录）

1. 准备 JDK 17 或 21、Android SDK 平台 36、Build Tools 36.0.0；设好 ANDROID_HOME。首次获取依赖需要访问 Gradle、Google Maven 与 Maven Central。Windows 用 gradlew.bat，Linux/macOS 用 ./gradlew。
2. 运行 `./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`。Node 运行 `node --test tests/tv-ui.test.cjs`。Python 3 运行 `python3 scripts/verify_debug_apk.py`，报告的是当前构建哈希和本机 Debug 证书，不要求他人的 Debug 密钥与此处一致。
3. Python 环境安装 Playwright 与 Chromium，运行 `python3 scripts/verify_apk_ui.py`，或追加 `--chrome PATH` 指定已安装 Chromium。可选 `--catalog PATH` 只接受离线精简投影，不能指向原始上游数据；任何网络请求都会让用例失败。需要保存图时附 `--shots DIR`，真实目录的截图不入仓。
4. 生成脚本 `scripts/create_debug_signal.sh` 和 `scripts/create_debug_episode_two.sh` 只用于空的 Debug 资源目录，已有样片时主动拒绝覆盖。仓库包含完整合成夹具，普通构建不需重新编码。
