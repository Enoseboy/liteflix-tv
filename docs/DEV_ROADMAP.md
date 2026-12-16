# LiteFlix TV v0.1.0 开发路线与验收

> 工作分支：`v0.1.0`。本分支保存源码、构建脚本、测试和每轮 QA 记录；`main` 只保留总览、设计规范、发布清单与归档 APK。

## 0. 本轮要解决的旧问题

上一版电视端看起来像手机版早期页面，原因方向不对：把手机界面放大、所有按钮逐个高亮、轮播把小海报拉满电视屏幕。`v0.1.0` 直接按独立 TV 客户端重做，不再复用手机 WebView 界面。

必须同时满足三条产品原则：

- 独立遥控器界面：左侧分区导航 + 右侧横排海报行；左右换片、上下换排、返回落回原海报；焦点不扫无关按钮。
- 大屏清晰：合格高清横图才做首屏大图；没有就用清晰的文字主视觉 + 2:3 海报卡片，不拉伸小海报。
- 首屏克制、片库完整：首屏最多 3 个精选行 + 主视觉；完整片库分类和搜索作为独立入口、独立验收。

## 1. 技术方案（推荐默认）

- 语言与构建：Kotlin + Gradle Kotlin DSL + 提交 Gradle Wrapper；Android SDK 36 / JDK 21，`minSdk` 建议 23（以常见电视盒子覆盖为准并记录），`targetSdk` 跟手机仓库一致。
- UI：原生 Android TV 界面。推荐 Jetpack Compose for TV，或 AndroidX Leanback/RecyclerView 自绘焦点模型；**主界面和列表不允许用 WebView 加载手机页面**。
- 播放器：AndroidX Media3 ExoPlayer（HLS、SRT/WebVTT 字幕、音轨/清晰度、线路切换）。
- 网络/数据：OkHttp + kotlinx.serialization（或等价原生库），读取手机仓库的 `catalog.json` / `sources.json` / `live.json` 并做本地磁盘缓存；采集站 API 原生请求，不存在 CORS 问题。
- 源站管理直接接入手机版现有“找源 → 测源 → 养源保活”工作流（`.github/workflows/probe-lists.yml`），只消费其产出的 `sources.json` / `live.json`，不复制 CI 脚本、不读 `candidates.json` / `nurture.json`；详细合约见 [SOURCE_PIPELINE_INTEGRATION.md](SOURCE_PIPELINE_INTEGRATION.md)。
- 图片：Coil（或自建内存+磁盘缓存），按实际显示尺寸请求合适分辨率；缓存和降级占位必须可测。
- 包名：`app.liteflix.tv`；应用名：`LiteFlix TV`；独立签名配置通过环境变量/CI Secrets 注入，绝不提交 keystore。
- 不新增权限；默认 `usesCleartextTraffic=false`；不加入任何网络类型判断或仅 Wi-Fi 限制。

如选择/调整依赖或版本，记录在版本分支 `docs/` 并说明原因。参考项目（Jellyfin / Kodi / Nova）的代码和资源不得直接复制。

### 1.1 发布流水线与签名约定（已配置）

- 仓库 Secrets `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD` 已配置（2026-12-16），使用与手机版一致的 LiteFlix 正式签名，keystore alias 为 `liteflix`，证书 SHA-256 为 `1ca02f6a155fcfc4a07c6b980ad928edf8bd44cdb4dc39d67d46297610906a73`。密钥和密码不写入仓库或日志；后续升级保持同一签名。
- `.github/workflows/release-tv.yml` 已提交到 `main` 和 `v0.1.0` 分支；`scripts/update_tv_release.py` 负责写 `latest.json` 与 `versions.json`。
- 发版方式：在版本分支（如 `v0.1.0`）手动触发 `TV Release`，或从 `main` 触发并在 `source_branch` 填 `v0.1.0`。分支缺少 `docs/qa/v<版本>.md` 时流水线会拒绝发版，先把 QA 记录提交到版本分支。
- 流水线执行 `./gradlew --no-daemon :app:assembleRelease`，只接受 `app/build/outputs/apk/release/` 下已签名（文件名不含 `unsigned`）的 APK，并用 `apksigner` 校验签名后上传 artifact，然后把 `apk/LiteFlix-TV-v<version>.apk`、`latest.json`、`versions.json` 提交到 `main`。版本分支源码不移动、不被覆盖。
- **Gradle 签名契约**：`app/build.gradle.kts` 的 release signingConfig 必须读取以下环境变量：`TV_KEYSTORE_FILE`（临时 keystore 路径）、`TV_KEYSTORE_PASSWORD`、`TV_KEY_ALIAS`（流水线设为 `liteflix`）、`TV_KEY_PASSWORD`（与 store 密码相同）。未正确配置签名时 `assembleRelease` 可能只出 unsigned APK，流水线会直接失败并给出提示。
- 工作流文件、发布脚本和 Secrets 已由 owner/助手配置完成；Dot 不需要再改 workflow，只需让工程遵守上述签名环境变量契约。

## 2. 版本分支目录建议

```text
v0.1.0/
  settings.gradle.kts
  build.gradle.kts
  gradle/wrapper/...
  app/
    build.gradle.kts
    src/main/AndroidManifest.xml
    src/main/java/app/liteflix/tv/
      data/          # JSON 模型、catalog/sources/live 解析、CMS API
      ui/            # 首页、片库、搜索、详情、直播、设置
      focus/         # 焦点状态机、行/卡片记忆、按键路由
      player/        # Media3 播放器、键位、线路/字幕/比例
      update/        # 更新检查与下载
    src/main/res/    # Leanback banner、图标、主题、字符串
    src/test/        # JVM 单元测试
    src/androidTest/ # 仪器测试/焦点测试（如启用）
  scripts/update_tv_release.py
  .github/workflows/release-tv.yml
  docs/
    qa/v0.1.0.md     # 每轮模拟器/真机证据
    OWNER_ACTIONS.md
```

## 3. 工作包顺序（可连续推进）

### M1：工程脚手架与构建

- 在 `v0.1.0` 分支建立可重复构建的 Gradle 工程、Gradle Wrapper、`app.liteflix.tv` 清单、TV Leanback 入口与 320×180 banner、深色主题、签名注入。
- 确认 Android TV 模拟器/真机可安装启动；`assembleDebug` 可出包；按 1.1 节的签名环境变量契约配置 `assembleRelease`，本地无签名材料时用测试签名调试，不要伪造正式签名，正式包由 `TV Release` 流水线产出。
- 发布 workflow 已就绪（见 1.1 节）；Dot 在工程中落实签名环境变量读取，确保 `:app:assembleRelease` 输出已签名 APK。

**验收**：空壳 App 在 Android TV 模拟器从 Leanback 桌面启动，显示深色首页骨架和左侧导航；手机仓库未被改动。

### M2：数据层与接入找源/测源/保活流水线

- 解析 `catalog.json` 紧凑元组（类型、TMDB id、标题、日期、海报、评分、简介、横图/剧照、地区、季集）和 `rails`/`rankings`/`calendar`；兼容字段缺失和版本刷新。
- **接入手机版共享源清单**：读取手机仓库 `.github/workflows/probe-lists.yml` 每日找源/测源/保活产出的 `sources.json`（站点 id/name/api/on、fail、checked）与 `live.json`（channels: name/group/url/page、fail、checked）；不复制手机仓库的 `discover_sources.py` / `probe_sources.py` / `probe_live.py` / `nurture.py`，不读 `candidates.json` / `nurture.json`，不修改手机仓库数据。
- 启动/后台恢复/设置页手动刷新时按 30 分钟 TTL 拉取（原始 raw 地址 + `gh-proxy` / `ghproxy` 镜像回退），先读本地缓存，完整校验后原子替换；坏数据/断网保留上次成功缓存与内存清单，刷新不打断当前播放。
- `sources.json` 只采用 `on !== false`、HTTPS、合法 id 的站点，保留顺序最多 12 个；`fail` 作为连续失败计数/降权提示，不直接禁用。`live.json` 支持直连 `url` 和内嵌 WebView 的 `page` 频道；频道列表按 group 展示且不重复。
- 采集站搜索/详情/播放地址解析：`?ac=detail&wd=`、`$$$`、`#`、`$`、`vod_play_url`，并发多站合并去重；请求只带必要 UA/头，不打印带 token URL。
- 单元测试使用本地夹具：紧凑元组解析、空/坏数据、多站去重、播放地址拆线路、直播官网/直链区分、缓存回退；并覆盖流水线契约：新增站/`on:false`/`fail>0`、直播 `url`/`page`、坏 JSON 不清空缓存、刷新不影响播放。

**验收**：用真实 `catalog.json`/`sources.json`/`live.json` 快照能解析出完整片库和频道；可用最新 `sources.json`/`live.json` 热更新而无需发 TV 新版；无网络时可用上次缓存展示；设置页显示 `checked` 与手动刷新。`docs/qa/v0.1.0.md` 必须记录接入手机版找源测源保活流水线的测试结果与未测项。

### M3：首页与焦点系统（核心）

- 左侧导航（首页/点播/直播/片库/搜索/我的）+ 右侧内容区两栏；首屏最多 3 个精选内容行，每行横向海报卡片。
- 独立可测的焦点状态机/控制器：
  - 行内左右移动，上下换排，保持列索引（越界取行尾）；
  - 左栏 ↔ 内容区左右分区；左栏上下切换分区；
  - 记录 `section -> row -> itemId`、滚动偏移；进入详情/播放器/搜索/片库返回时恢复同一张海报；
  - 行边界不穿透到无关按钮；隐藏/禁用元素不可聚焦；弹窗焦点闭环并恢复；
  - 页面数据刷新后按稳定 id 恢复焦点。
- 海报卡片：2:3 比例、按显示尺寸选图、无图文字占位、加载失败重试/占位、焦点态（描边 + 轻微放大 + 标题可读）。
- 首页主视觉轮播按《UI 规范》第 5 节实现“合格高清横图才使用”和“文字 + 海报卡片”降级；准备两类夹具：真实高清横图 vs 只有小海报/低清图，后者绝不全屏拉伸。
- 首页主视觉轮播支持遥控左右翻页：聚焦主视觉时左右键翻页（首尾循环、每次一页、页指示同步、手动翻页重置自动轮播计时），确定进当前精选详情，下键进第一行记住的海报；从详情返回落回原轮播页；主视觉不拆多个焦点按钮，不与内容行左右换片串键。

**验收**：模拟器用纯遥控器验证主视觉轮播左右翻页/页指示/确定进详情/返回原轮播页，以及左右换片、上下换排、左栏分组、详情返回原海报、焦点不扫无关按钮；截图对比高清横图与降级版式。

### M4：完整片库与搜索

- 片库独立页面：分类筛选（电影/剧集、年份、地区、类型按数据可用字段）、完整海报网格、分段加载；焦点网格稳定、分页加载后不丢焦点。
- 搜索页：TV 屏幕键盘（方向键+确定键输入、删除、清空、提交；中文/拼音方案要实测写清支持范围）与搜索结果网格/行；返回回原位置。
- 首页“少放几排”和“完整片库可分类可搜索”分别写验收记录，互不替代。

**验收**：纯遥控器从左侧进入片库完成分类筛选；从搜索输入关键词得到结果并打开详情；返回逐层落回原元素。

### M5：详情、播放器、直播与设置

- 详情页：主视觉（符合条件才用高清横图）、2:3 海报卡片、元信息、简介、播放/继续、选集、线路选择；默认焦点在播放；Back 回原卡片。
- 播放器：Media3 ExoPlayer 原生播放 HLS；实现 [UI_SPEC.md](UI_SPEC.md) 第 7 节键位（隐藏控制层时确定切换播放暂停、左右 seek、下键呼出控制条；控制层显示时左右走按钮，返回逐层关闭）；选集、换线路（保留进度规则）、字幕/样式、画面比例、倍速、下一集；播放进度记忆。
- 断网/源站失败不退出播放器：自动换源、等待/重试、网络恢复后续播；不做网络类型限制；不关闭播放器。
- 直播页：分组频道列表、播放、切台、官网 `page` 频道用应用内全屏 WebView 打开并支持 Back 退出；记录官网页面遥控适配限制。
- 设置/我的：版本号、检查更新（读取本仓库 `main` 的 `latest.json`）、片源与直播刷新（显示 `sources.json`/`live.json` 的 `checked` 时间、启用数量、手动刷新）、清缓存、字幕/播放偏好；全部遥控器可达。

**验收**：模拟器/真机纯遥控器完成：点播起播/暂停/快退快进/换线/选集/字幕/比例/退出；直播播放/切台/退出；检查更新与设置操作；断网模拟不退出、恢复能试播。

### M6：UI 打磨、测试与首版发布

- 统一深色视觉 token、聚焦动画、空/加载/错误态、图片占位、横图渐变遮罩与可读性；不出现手机端触摸提示。
- 测试：
  - JVM 单测覆盖焦点状态机、行/卡片记忆、键位映射、数据解析、缓存、错误重试；
  - 若条件允许补 Compose UI/仪器测试；至少用 1080p Android TV 模拟器跑 `adb shell input keyevent` 遥控脚本和截图；
  - 有真实 Android TV/盒子时做安装、桌面启动、纯遥控器全流程、合成 1080p 流长播（10–15 分钟）、断网恢复、后台恢复验证；没有真机就明确标注“仅模拟器”。
- 写 `docs/qa/v0.1.0.md`：每个验收项的结果、截图路径、测试命令、未测项。
- 在 `v0.1.0` 分支提交 QA 记录后，手动触发 `TV Release` workflow（详见 1.1 节）；由流水线构建签名 APK、校验签名、归档 `main/apk/LiteFlix-TV-v0.1.0.apk` 并更新 `main/latest.json` 与 `main/versions.json`，`v0.1.0` 分支保留完整源码与测试记录。若本次因 Secrets/Gradle 配置失败，记清楚原因，不要伪造已发布。

**验收**：APK 可在 Android TV 模拟器/真机安装并从 Leanback 桌面启动；UI 规范第 10 节逐项勾选；未通过/未测项如实列在 QA 记录。

## 4. 发布数据格式

`main/latest.json` 供 TV App 检查更新（结构保持手机版习惯，但只属于 TV 仓库）：

```json
{
  "version": "0.1.0",
  "versionCode": 100,
  "size": 12345678,
  "url": "https://raw.githubusercontent.com/Enoseboy/liteflix-tv/main/apk/LiteFlix-TV-v0.1.0.apk",
  "notes": "独立 TV 界面首版",
  "updated": "2026-12-16",
  "branch": "v0.1.0"
}
```

`main/versions.json` 记录版本索引：`version`、`versionCode`、`branch`、`date`、`status`、`apk`、`size`、`qa`（对应版本分支测试记录路径）。发版脚本 `scripts/update_tv_release.py` 负责写入这两个文件并保留历史版本。

## 5. 连续执行与红线

- 按 M1 → M6 自动推进、验证、提交；遇到必须 owner 网页操作（workflow/Secrets）时记入 `OWNER_ACTIONS` 并继续其他可做工作包。
- 不修改手机仓库 `liteflix-catalog`，尤其不要碰它的 `main`、手机分支或签名；手机版由另一条线继续跑。
- 不复制参考项目源码/资源；不伪造真机/性能结论；不把 keystore、密码、设备标识、原始日志或带 token 的 URL 写进仓库。
- 每版分支完整保存源码、测试与 QA 记录；不覆盖历史版本分支。
