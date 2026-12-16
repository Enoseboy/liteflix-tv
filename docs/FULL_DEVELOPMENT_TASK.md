# LiteFlix TV 完整开发任务书（v1.0.0 正式可用版）

日期：2026-12-16  
执行人：Dot  
TV 仓库：`https://github.com/Enoseboy/liteflix-tv`（本地：`E:/AI/OpenBot/liteflix-tv`）  
手机仓库：`https://github.com/Enoseboy/liteflix-catalog`（只读数据源，不改代码）  
目标版本：`v1.0.0`（正式包 `app.liteflix.tv`，首个可日常使用的正式版）  
现有原型：`feat/tv-library-v0.6` 离线片库 QA 包（累积 v0.4 首页、v0.5 本地点播、v0.6 收藏/历史/搜索；只作 UI/交互/状态参考，不要当正式版）

> 仓库里的 `docs/UI_SPEC.md`、`docs/SOURCE_PIPELINE_INTEGRATION.md`、`docs/REFERENCE_NOTES.md`、`docs/DEV_ROADMAP.md`、`docs/OWNER_ACTIONS.md` 仍是有效规范；本任务书给出从当前原型继续做到正式可用版的完整路线。若旧任务书里“从零做原生 Compose”的描述与本文档冲突，以本文档为准：延续已经验证过的独立 TV 界面原型，不要重做一套 UI。

---

## 0. 当前基线与结论

### 0.1 现在有什么

当前最新整合原型是 `feat/tv-library-v0.6`（累积了 v0.4 首页、v0.5 本地点播、v0.6 收藏/历史/搜索的离线 QA 成果）：

- 离线测试包 `app.liteflix.tv.libraryqa`，版本 `0.6.0-libraryqa / 600`，临时 QA 签名，Android 6.0+，零权限；不请求外网、不含真实视频流、不安装更新、不覆盖手机或旧包。
- WebView 加载本地独立 TV 页面，已有：
  - 左侧分区导航（首页/电影/剧集/直播/收藏/观看历史/搜索）、首页横排海报卡片、上下换排、返回恢复焦点和横向滚动位置；
  - 8 张手动精选轮播，支持遥控左右键/触屏翻页；
  - 遥控屏幕键盘搜索 + 中文标题/别名/数字搜索（只有 48 条自制演示片目）；
  - 详情页、收藏/取消收藏、观看历史/继续观看/移除单集历史；
  - 只对一部 35 秒本地合成 mp4 起播（不是 HLS/线上片源）：隐藏控制层时确定键播放/暂停、左右 ±10 秒、下键呼出控制栏、返回逐层关闭；播放进度只在确认解码推进后记录，Android QA 壳实现了受限 SharedPreferences 私有存储桥；
  - Node 单测 20 个、JVM 键位断言 16/16、Chromium 1080p 打包页面冒烟、APK 打包/签名检查。
- 关键文件可复用参考（在 `feat/tv-library-v0.6` 分支）：
  - UI/状态：`library-qa/app/assets/tv-home.js`、`tv-home.css`、`tv-nav.js`、`tv-local-player.js`、`playback-progress.js`、`tv-library-state.js`、`index.html`
  - Android QA 壳：`library-qa/app/android/src/app/liteflix/tv/libraryqa/TvHomeQaActivity.java`、`TvHomeQaKeys.java`
  - 测试与证据：`library-qa/tests/*`、`library-qa/deliverables/*`、`library-qa/docs/PROGRESS.md`
  - 旧参考：`feat/tv-home-apk-v0.4` 与 `feat/tv-player-v0.5` 的对应资产和文档

### 0.2 现在还不能做什么

`feat/tv-library-v0.6` 及之前版本都是**离线 QA 原型，不是日常可用 TV 客户端**：

- 零权限、无外网连接、无直播源，没有读取真实 `catalog.json` / `sources.json` / `live.json`；
- 本地播放器只播放单个 35 秒合成 mp4（HTML `<video>`），没有 Media3/ExoPlayer、HLS、选集/线路、字幕、比例/倍速、换源重试；
- 片库/收藏/历史/搜索只覆盖 48 条自制演示片目；没有真实片库分类筛选、真实在线片源搜索和匹配；
- 没有接入手机版找源、测源、保活工作流；
- 没有正式包名 `app.liteflix.tv`、正式签名和 `main` 发布记录；`main` 里还没有 `latest.json`、`versions.json` 和 APK；`TV Release` workflow 已配置但还没跑过；
- 仓库中只有 Chromium 模拟 + JVM 测试 + APK 打包证据，没有 Android TV 模拟器/真实电视运行记录。

### 0.3 v1.0.0 完成目标

一句话：**正式签名的 `app.liteflix.tv` 安装到 Android TV 上，能看真实片库、搜索并播放真实点播、看直播、自动用手机版找源测源保活结果、断网不退出播放器、遥控器全流程可操作，并通过 `TV Release` 在 `main` 归档 APK + `latest.json` + `versions.json`。**

---

## 1. 基线、分支与交付规则

1. 所有数据放 `E:\AI\OpenBot`；TV 数据在 `E:/AI/OpenBot/liteflix-tv`，不要动手机仓库 `liteflix-catalog` 的源码、分支、签名。
2. **新建正式版本分支 `v1.0.0`，从 `origin/main` 切出**（确保带上 `docs/`、`scripts/update_tv_release.py`、`.github/workflows/release-tv.yml`），再从 `feat/tv-library-v0.6` 移植最新 TV 专用界面、状态/播放进度/收藏历史资产和测试（整合 v0.4-v0.6 累积成果）。不要直接把 `feat/tv-library-v0.6` 当正式版本分支。
3. 版本分支 `v1.0.0` 保存：完整工程源码、Gradle Wrapper、构建脚本、单元测试、模拟器/真机 QA 记录、截图/证据说明。
4. `main` 只由 `TV Release` 流水线写入：`apk/LiteFlix-TV-v1.0.0.apk`、`latest.json`、`versions.json`；不要手工往 `main` 提交源码或未验证 APK。
5. 发版前必须有 `docs/qa/v1.0.0.md`（流水线会检查该文件存在，否则拒绝发版）。
6. 下一版从上一版本分支延续；历史版本分支不要覆盖。
7. **Secrets 和 workflow 已配置完成，不要重复配置/不要更换签名密钥**：
   - Secrets：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD` 已存在，与手机版同为 LiteFlix 正式签名（alias `liteflix`，证书 SHA-256 `1ca02f6a155fcfc4a07c6b980ad928edf8bd44cdb4dc39d67d46297610906a73`）。
   - Workflow：`.github/workflows/release-tv.yml`（GitHub Actions 中名为 `TV Release`，已 active）。
   - 触发方式：在 `v1.0.0` 分支手动触发 `TV Release`，或从 `main` 触发并填 `source_branch=v1.0.0`。
   - 要求 `./gradlew --no-daemon :app:assembleRelease` 产出已签名 APK 到 `app/build/outputs/apk/release/`（文件名不含 `unsigned`）；流水线用 `apksigner` 校验。
   - Gradle release signingConfig 必须读取环境变量：`TV_KEYSTORE_FILE`、`TV_KEYSTORE_PASSWORD`、`TV_KEY_ALIAS`（流水线设为 `liteflix`）、`TV_KEY_PASSWORD`。
8. 不把 keystore、密码、设备标识、原始日志、带 token 的 URL 写入仓库或输出到日志。

---

## 1.1 新建电视仓库的连接与入口（交接说明）

电视仓库已经建好、连接已可用，Dot **不要重新建仓、不要换远端地址、不要重复配置 Secrets/workflow**。

### 仓库地址与本地位置

| 项目 | 值 |
|---|---|
| TV 仓库网页 | https://github.com/Enoseboy/liteflix-tv |
| TV 仓库克隆地址（origin） | `https://github.com/Enoseboy/liteflix-tv.git` |
| 本机工作副本 | `E:/AI/OpenBot/liteflix-tv`（Git Bash 路径 `/e/AI/OpenBot/liteflix-tv`，Windows 命令用 `E:/AI/OpenBot/liteflix-tv`） |
| 默认分支 | `main`（只放文档/发布物，不放开发源码） |
| 本次目标版本分支 | `v1.0.0`（从 `origin/main` 切出，向 `origin/v1.0.0` 推送） |
| Actions 页面 | https://github.com/Enoseboy/liteflix-tv/actions |
| 工作流名称 | `TV Release`（文件 `.github/workflows/release-tv.yml`，已 active） |
| Actions Secrets（仅 owner 可看） | https://github.com/Enoseboy/liteflix-tv/settings/secrets/actions （已配置 `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`，Dot 不需要查看/修改） |
| 更新清单地址 | `https://raw.githubusercontent.com/Enoseboy/liteflix-tv/main/latest.json`（正式发版后出现） |
| 手机仓库（只读数据源） | https://github.com/Enoseboy/liteflix-catalog （`main` 根目录 JSON 只读，不修改） |

### 连接关系图

```text
Dot 的本地工作副本  E:/AI/OpenBot/liteflix-tv
        │  git push / pull（origin 已连接）
        ▼
GitHub 仓库 Enoseboy/liteflix-tv（public）
  ├─ main              文档、规范、latest.json、versions.json、APK（发布物）
  └─ v1.0.0            Dot 的正式版源码 + 测试 + QA 记录（目标分支）

只读数据源（TV 不写入手机仓库）：
Enoseboy/liteflix-catalog（main）
  .github/workflows/probe-lists.yml 每日找源/测源/保活
        └─ sources.json / live.json / catalog.json
              └─ TV 客户端通过 raw.githubusercontent.com + 镜像读取
```

### Dot 怎么连接并开始工作

- 本机已经存在仓库克隆，先在本地确认远端与分支：

```bash
cd /e/AI/OpenBot/liteflix-tv
git remote -v                 # origin 应为 https://github.com/Enoseboy/liteflix-tv.git
git fetch origin --prune
git status -sb
git branch -r                 # 应能看到 origin/main、origin/v0.1.0 和原型分支
```

- 如果本机没有克隆（仅作备用，已存在就不需要重做）：

```bash
git clone https://github.com/Enoseboy/liteflix-tv.git E:/AI/OpenBot/liteflix-tv
```

- 创建并推送正式版本分支（从 `main` 起，保留发布 workflow、脚本和文档）：

```bash
git checkout -b v1.0.0 origin/main
git push -u origin v1.0.0
```

- 平时在 `v1.0.0` 上提交并 `git push origin v1.0.0`；需要同步 main 文档时用 `git fetch origin && git rebase origin/main`（不要把源码推给 main）。
- GitHub 连接已经授权（账号 `Enoseboy`，仓库 admin/push 权限，含 workflow 文件权限）；本地 Git 凭据已配置，也可以使用已连接的 GitHub 工具读写文件/分支/PR。**不要向用户索要新的 GitHub token，不要把 token/密码拼进 remote URL、脚本或仓库文件；不要新建另一个同名仓库。**
- 其他分支（`v0.1.0`、`feat/tv-home-v0.2`、`feat/tv-carousel-v0.3`、`feat/tv-home-apk-v0.4`、`feat/tv-player-v0.5`、`feat/tv-library-v0.6`）是历史/原型归档，不要删、不要覆盖。
- 发版时在 `v1.0.0` 分支手动触发 `TV Release`（Actions 页面选 `v1.0.0` 分支，或从 `main` 触发填 `source_branch=v1.0.0`），流水线自动读取已配置的 Secrets、构建并写 `main`；Dot 不需要也不能修改 Secrets（owner 页面专属）。
- 如果推送/触发时遇到权限错误，记录具体错误到 `docs/OWNER_ACTIONS.md` 并继续本地能做的开发和测试；不要把凭据写进代码或日志。

---

## 2. 产品硬约束

- **独立 TV 界面**：继续使用 TV 专用页面（不是手机页放大）；左侧分区导航 + 右侧横排海报卡片，焦点和键位按遥控器设计。
- **遥控器优先**：核心流程仅用方向键、确定键、返回键完成，不依赖触摸/鼠标/USB 键盘。
- **网络规则**：
  - 不做任何网络类型限制：蜂窝、Wi-Fi、VPN、有线都必须能播放；
  - 断网不退出播放器：不调用关闭播放器或关闭直播页的方式逃避错误，只换源/重试/等待；
  - 网络恢复事件只用于触发重试；
  - 不默认打开全局 `usesCleartextTraffic`；默认只允许 HTTPS。
- **权限最小化**：正式包只声明必要权限（至少 `INTERNET`；不要存储/位置/通讯录/安装应用等权限）。WebView 禁止任意文件访问、禁止混合内容、禁止任意导航。
- **合法合规**：不绕过付费/DRM/登录/验证码/地区限制；不猜域名后缀；真实 URL 只来自共享数据或采集站 API 返回；不抓取未授权第三方图片/外链。
- **找源/测源/保活复用手机版**：TV 不复制 `discover_sources.py` / `probe_sources.py` / `probe_live.py` / `nurture.py`，不读 `candidates.json` / `nurture.json`，只消费手机仓库流水线发布的 `sources.json` / `live.json`。
- **参考项目代码不复制**：Jellyfin / Kodi / Nova 只参考交互模式，不复制 GPL 源码、XML、图片资源。
- **不伪造验证结论**：Chromium 模拟、Android TV 模拟器、真实电视/盒子、合成流、真实线上片源必须分别标注；未测就写未测。

---

## 3. 目标架构与技术方案

### 3.1 推荐架构（延续 v0.6 的 TV 专用 Web UI + 原生壳）

v0.6 / v0.4 的 TV 页面已经验证了焦点、轮播、搜索、本地点播键位、进度门槛和收藏历史交互，正式版不必推翻重做。推荐结构：

```text
┌──────────────────────────────────────────────────────────┐
│ 正式 Android App（app.liteflix.tv，Gradle 工程）              │
│                                                          │
│  ┌────────────────────────────────────────────────────┐  │
│  │ TV 专用 WebView 页面（本地 assets，独立 TV UI）       │  │
│  │ 首页 / 片库 / 搜索 / 详情 / 直播列表 / 设置          │  │
│  └───────────────▲───────────────────────┬────────────┘  │
│                  │ 受限 JS 桥             │ 打开原生播放器  │
│  ┌───────────────┴───────────────────────▼────────────┐  │
│  │ 原生数据层：OkHttp + 本地缓存 + 解析校验             │  │
│  │ catalog.json / sources.json / live.json / CMS 搜索  │  │
│  └───────────────┬───────────────────────┬────────────┘  │
│                  │                       │               │
│        raw GitHub JSON +            Media3 ExoPlayer      │
│        CMS 搜索/播放地址              PlayerActivity       │
│        https 数据源                  （点播 / 直播）       │
└──────────────────────────────────────────────────────────┘
```

- **UI 层**：本地打包的 TV 专用 HTML/CSS/JS，从 `feat/tv-library-v0.6` 的 `library-qa/app/assets/` 移植 `tv-home.js` / `tv-home.css` / `tv-nav.js` / `tv-library-state.js` / `playback-progress.js` 等思路和资产；删掉 `homeqa`/QA 命名、48 条离线演示模拟、仅本地合成 mp4 的限制和“不请求外网”限制，接入真实数据；播放改为调用原生 Media3 播放器，不复用 HTML `<video>` 作为正式播放器。
- **WebView 安全**：
  - 通过本地安全入口加载 assets（如 `WebViewAssetLoader` / 本地 `shouldInterceptRequest`，只允许本地入口 URL）；
  - 禁止任意文件访问、跨域文件访问、窗口弹窗、混合内容；`usesCleartextTraffic=false`；
  - `shouldOverrideUrlLoading` 只允许应用内入口，外链（官网直播页除外，走受控 WebView/系统）不由主页面任意跳转；
  - JS 桥只暴露固定白名单方法，不接受任意 URL 代理/任意文件读取/任意 JS 执行；输入做校验；release 关闭 WebView 调试。
- **数据层**：原生（Java/Kotlin）+ OkHttp（或等价原生库）负责 JSON 下载、缓存、结构校验、CMS 搜索解析；页面通过 JS 桥获取干净的数据模型，不让页面直接碰 GitHub token 等敏感信息（客户端本来也不应有 token）。
- **播放器**：使用 AndroidX Media3 ExoPlayer 原生播放 HLS，不要用手机 WebView `<video>` 方案糊弄。点播和直播直连均进入原生全屏播放器；官方 `page` 直播频道用受控全屏 WebView 打开。
- **构建**：正式 Gradle Android 工程，根目录 `settings.gradle.kts` / `build.gradle.kts` / `gradlew`，模块 `app/`；`compileSdk = 36`、`minSdk = 23`、`targetSdk = 34`（如需调整，在版本分支记录原因）；JDK 21。依赖版本锁定并写进版本分支文档。
- **包信息**：`applicationId = "app.liteflix.tv"`，label `LiteFlix TV`，版本 `1.0.0` / `versionCode = 10000`（major*10000+minor*100+patch）；Leanback launcher 入口与 320×180 banner；可覆盖安装未来 TV 版，不与手机包冲突。

### 3.2 页面与数据交互（建议 JS 桥能力）

原生层向页面提供有限异步桥（命名可定，能力需完整）：

- 获取启动数据：真实片库、启用片源概要、直播频道、设置、缓存状态；
- 刷新共享数据（手动/过期自动）：返回 `checked` 时间、启用片源/频道数、错误信息；
- 搜索真实片库与在线片源（聚合 CMS 结果，去重）；
- 获取某片详情/选集/线路（按需请求）；
- 打开原生播放器（传 title/TMDB id/type/season/episode、线路列表、当前集进度）；
- 返回播放进度/恢复位置；
- 打开官网直播 WebView（只允许 `live.json` 的 `page`）；
- 设置读写（字幕样式、播放偏好等）；
- 获取更新信息（读 TV 仓库 `main/latest.json`）。

页面不直接读写本地文件或密钥；所有网络数据先经原生数据层校验。

---

## 4. 接入手机版找源 / 测源 / 保活工作流（必做，不可省略）

详细合约见 `docs/SOURCE_PIPELINE_INTEGRATION.md`，这里列执行要点。

### 4.1 上游事实

手机仓库 `.github/workflows/probe-lists.yml` 每天北京时间 03:00 + 手动触发：

1. `discover_sources.py` 找源初筛写 `candidates.json`；
2. `probe_sources.py` 测点播源，更新 `sources.json`，连续失败源进 `nurture.json` 养源池；
3. `probe_live.py` 测直播源，更新 `live.json`，失败源进养源池唤醒轮换；
4. `nurture.py` 维护养源池；
5. 有变化提交 `chore: discover + probe [skip ci]`，不触发手机发版。

TV 端**只读**手机仓库 `main` 的：

- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/sources.json`
- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/live.json`
- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/catalog.json`

每个地址按顺序回退镜像：`https://gh-proxy.com/<原地址>`、`https://ghproxy.net/<原地址>`（可加 `https://fastly.jsdelivr.net/gh/Enoseboy/liteflix-catalog@main/<文件名>` 低优先级回退）。

### 4.2 字段契约

- `sources.json`：`{version, help, sites:[{id, name, api, on}], fail, checked}`
  - `id` 符合 `[a-z0-9._-]`；`api` 为 HTTPS 根地址，不带 `/api.php/provide/vod`；
  - 仅使用 `on !== false` 的站点，保持上游顺序，最多取前 12 个；
  - `fail` 是连续失败天数，不直接等于禁用；高 `fail` 可降权/提示，但不要因为 `fail > 0` 就剔除；
  - 不在 TV 里长期硬编码独立源列表；首次无网无缓存时提示联网重试，不伪造源。
- `live.json`：`{version, channels:[{name, group, url?, page?}], fail, checked}`
  - 保留顺序与 `group` 分组，同名频道只显示一条；
  - 有 `https://` 的 `url` 走 Media3 直连 HLS；只有 `page` 的走应用内全屏 WebView 官网直播页；
  - `fail` 只作提示/重试参考；官网频道始终显示。
- `catalog.json`：`{version, updated, source, items, rails, rankings, calendar}`，按手机版紧凑元组契约解析（类型、TMDB id、标题、日期、海报、评分、简介、横图/剧照、地区、季集等）。
- 不读取 `candidates.json` / `nurture.json`，不写回手机仓库。

### 4.3 缓存与热更新规则

- 启动先读本地最后一次成功缓存并立即展示；`sources.json` / `live.json` 采用 30 分钟 TTL；启动、从后台恢复、设置页手动刷新都要能拉更新。
- 下载后完整校验再**原子替换**内存与磁盘缓存；网络失败、超时、非 JSON、缺字段时保留上次成功数据，不能清空片源或频道。
- **刷新不打断当前播放**：正在播放的点播/直播即使被新清单移除也继续播；后续搜索、换源、切台用新清单。
- 断网继续用缓存；网络恢复只触发刷新/重试；不做网络类型限制。
- 设置页必须展示：`sources.json`/`live.json` 的 `checked` 时间、启用片源数、频道数、上次成功同步时间、手动刷新按钮、失败重试提示。

### 4.4 运行期故障处理 vs 上游保活

- 运行期点播搜索失败、单站超时、HLS 起播失败、直播失败：只在共享清单内自动换源/换线路/重试/等待，不写 GitHub。
- 上游测源保活由手机仓库 Actions 负责；客户端不保存 GitHub token，不假装上报播放结果。将来若要回传 TV 播放遥测，另行设计后端接口。

---

## 5. 界面、焦点与内容要求

详细视觉规则见 `docs/UI_SPEC.md`；v1.0.0 在现有 v0.6 UI 基础上落实到真实数据。

### 5.1 首页与焦点

- 左侧分区导航：首页 / 电影（或点播）/ 剧集 / 直播 / 搜索 / 我的（片库分类可合并或单独入口，需让完整片库可分类可搜索）。
- 首屏最多 1 个主视觉 + **最多 3 个精选内容行**，不把全部片库轨一次铺满；空行隐藏。
- 焦点模型：
  - 同一行**左右**换片，**上下**换排；跨排保持列位置（越界停最后一张）；
  - 左栏上下切分区，按右进入内容区；内容行最左按左回左栏；
  - **返回落回原来的海报**：详情/播放器/搜索/片库返回时恢复原分区、行、卡片索引、滚动位置和焦点；数据刷新后按稳定 id 恢复；
  - 只让可操作元素可聚焦，不能逐个扫过装饰按钮/隐藏禁用控件；弹窗焦点闭环；行边界不乱跳。
- **首页轮播遥控左右翻页**：
  - 主视觉轮播是独立焦点区；聚焦时**左右键翻页**（首尾循环、每次一页、页指示 `当前 / 总数` 同步更新）；
  - **确定键**进入当前精选详情；
  - **下键**进入第一行记住的海报；第一行按上回到轮播记住的那一页；
  - 从轮播进详情返回仍在原轮播页；从海报进详情返回回原海报；
  - 手动翻页重置自动轮播计时，用户操作时不自动切走；
  - 主视觉作为单个焦点整体，不把“播放/详情”拆成多个焦点按钮扫来扫去。

### 5.2 首屏大图与海报清晰度

- 只有合格的高清横图才做首屏大图：
  1. 数据有明确横图字段（`catalog` 的横图/`backdrop` 等），不是 2:3 竖版海报；
  2. 图源在允许范围内（沿用 catalog 现有图源，如 `images.tmdb.org` 镜像，不抓未授权外链）；
  3. 宽高比约 16:9（1.6–2.0），请求/实际宽度至少 1280px（4K 优先更大）；
  4. 加载解码成功。
- **禁止把小海报拉满电视全屏/做模糊背景**：禁止 `w185/w342` 放大铺满、禁止 2:3 海报裁成 16:9 全屏、禁止 `w500` 硬拉 1080p/4K 主视觉。
- 没有合格横图时默认用**清晰文字主视觉 + 正常 2:3 海报卡片**：深色渐变背景、大号标题、年份/类型/评分、2–3 行简介、清晰操作提示 + 正常比例海报卡片；加载失败自动降级，不留空白/拉伸图。
- 卡片海报按显示尺寸加载（如 1080p 卡片 `w342`/`w500`），有内存+磁盘缓存与失败占位；预加载焦点相邻卡片。

### 5.3 完整片库与搜索（独立验收）

- **完整片库**：独立入口，支持分类/筛选（电影/剧集、年份、类型、地区等按 catalog 可用字段）、完整海报网格/懒加载或分段加载；加载更多后焦点不跳；返回记住位置。
- **搜索**：
  - 独立入口，带 TV 屏幕键盘（方向键+确定键输入、删除、清空、提交）；
  - 真实片库中文标题和拼音/英文/数字搜索（拼音方案要实测写清支持范围）；
  - 选中片名后可查共享片源并进入播放或选集；
  - 返回落回原结果位置/原输入状态；
  - 不用 v0.6 的 48 条演示目录充数。
- “首屏只有几排”和“片库可分类可搜索”分别写验收记录，不能互相替代。

### 5.4 详情页

- 显示真实片名、年份、类型、评分、简介、季集（剧集）、海报/合规横图。
- 操作：播放/继续观看（默认焦点）、选集、线路选择；不要一堆可聚焦小按钮导致遥控扫动。
- 从详情发起播放：先按共享片源清单在线搜索匹配（片名、年份、类型、季/集），聚合多站结果去重，展示可用线路/选集；没有结果显示清晰错误和重试，不猜 URL。
- 返回恢复来源页面原焦点。

### 5.5 直播页

- 分组展示 `live.json` 频道（央视/卫视/其他等），支持遥控选择；选中直连频道进入原生播放器；只有 `page` 的进入应用内全屏 WebView 官网页。
- 直播播放中可用遥控呼出频道列表切台；返回保留原频道位置。
- 官网页面若不适配遥控器/需要登录/地区限制：不绕过，QA 文档写清限制。

### 5.6 设置 / 我的

- 版本号、检查更新（读取 TV 仓库 `main/latest.json`，展示版本/更新说明/下载地址；不静默安装、不绕过系统安装确认）、片源与直播刷新（`checked` 时间/启用数/手动刷新）、清片库/图片缓存、字幕样式、播放偏好、关于。
- 全部功能遥控器可达；不要出现手机触摸手势提示/竖屏选项。

---

## 6. 播放器与播放链路

### 6.1 Media3 原生播放器

- 用 AndroidX Media3 ExoPlayer 原生播放 HLS；点播和直播直连均进入全屏 `PlayerActivity`，不要在手机 WebView 的 `<video>` 里糊弄。
- 必须支持：
  - 播放/暂停、快退/快进、进度显示；
  - 选集（剧集季/集）与换线路/换源；
  - 字幕（HLS 内嵌或 SRT/WebVTT 外挂，来源必须有真实字幕 URL，不编造字幕地址）；
  - 画面比例切换、倍速、下一集（有多集时）；
  - 播放进度记忆与继续观看（按片/季/集身份保存；换线路或换源必须确认是同一集才带进度，换集重置）；
  - 缓冲/失败提示、自动换源/重试；断网不退出播放器，网络恢复只触发重试；
  - 退出播放器时回到详情/来源页并恢复焦点。

### 6.2 播放器遥控键位（Nova 风格双状态）

| 状态 | 按键 | 行为 |
|---|---|---|
| 播放中，控制层隐藏 | 确定 / 回车 | 播放/暂停切换 |
| 播放中，控制层隐藏 | 左 / 快退键 | 快退约 10 秒（步长/加速写清） |
| 播放中，控制层隐藏 | 右 / 快进键 | 快进约 10 秒 |
| 播放中，控制层隐藏 | 下 | 显示底部控制条，焦点落在播放/暂停或上次控制项 |
| 播放中，控制层隐藏 | 上 | 显示顶部信息/播放选项入口（不打断播放） |
| 播放中，控制层隐藏 | 播放/暂停媒体键 | 播放/暂停切换 |
| 播放中，控制层隐藏 | 媒体上一集/下一集 | 上/下一集（没有则忽略） |
| 控制条显示 | 左/右 | 在控制条按钮间移动焦点（快退、播放暂停、快进、进度、选集、线路、字幕、设置等） |
| 控制条显示 | 确定/回车 | 激活当前焦点按钮 |
| 控制条显示 | 下 / 返回 | 收起控制条回到隐藏状态（不退出播放） |
| 控制条/子弹窗 | 返回 | 按“子菜单 → 控制层 → 退出播放器”逐层关闭 |

- 控制条约 4–5 秒自动隐藏，用户操作中不隐藏；隐藏不丢播放状态、不误触发暂停。
- 控制条显示时方向键在按钮间移动，不能穿到无关区域；弹层焦点闭环并恢复。
- 播放器要适配 1080p/4K 电视安全区，OSD 不贴边，字幕不超出画面。

### 6.3 播放地址解析

- 多站并行搜索：`{api}/api.php/provide/vod/?ac=detail&wd=关键词`；
- 解析 `list`、`vod_play_from`（`$$$` 分隔线路名）、`vod_play_url`（`$$$` 线路，`#` 分集，`$` 名称/地址）；
- 只收可播放的真实 HLS/媒体地址；页面型/iframe 地址不能当直链播放，无法解析时明确提示/换源，不猜域名后缀；
- 请求带必要 UA/头，不在日志打印带 token 的 URL；
- 单站超时不能拖死全部（并行聚合，按结果分批展示或超时收束）；
- 播放失败依次尝试同片其它线路/站点，换源时保留同一集进度；全部失败给可重试提示，不退出播放器。

### 6.4 官网兜底直播页

- `live.json` 中只有 `page` 的频道用应用内全屏 WebView 打开官网；
- 只允许 `live.json` 给出的 HTTPS `page`，禁止任意 URL 导航；支持 Back 退出回直播列表原位置；
- 页面若需要触摸/登录/地区限制，不能绕过，在 QA 记录限制；
- 播放期间不阻塞主 UI 线程。

---

## 7. 安全、权限与更新

- 正式 `AndroidManifest.xml`：
  - `package`/`applicationId` = `app.liteflix.tv`，label `LiteFlix TV`，版本 `1.0.0`/`10000`；
  - 只声明必要权限（至少 `INTERNET`；不申请存储、位置、通讯录、安装未知应用等额外权限）；
  - `usesCleartextTraffic="false"`；`allowBackup=false`；避免导出不必要组件（主 Activity 按 TV/Leanback 需要导出）；
  - WebView 设置：禁止任意文件访问、禁止混合内容、关闭调试（release）、禁止多窗口/自动弹窗；只加载本地资源入口并限制导航。
- 签名：
  - release signingConfig 读取 `TV_KEYSTORE_FILE`、`TV_KEYSTORE_PASSWORD`、`TV_KEY_ALIAS`、`TV_KEY_PASSWORD`；
  - 本地开发可 debug 签名；正式 APK 只能由 CI 用仓库 Secrets 生成，或 owner 明确授权的本地正式签名构建；
  - 绝不把 keystore/密码写入仓库、assets、日志或提交信息。
- 更新检查：
  - 从 TV 仓库 `main/latest.json` 读取版本信息（可走 raw + 镜像）；展示版本号、大小、更新说明、下载地址；
  - v1.0.0 不要求自动静默更新；不要绕过系统安装确认；若以后做应用内下载安装，需另行评审权限和用户确认流程。
- 缓存清理：清片库/图片缓存不能删当前登录/设置（无账号）；不删正在播放的缓存文件导致崩溃。

---

## 8. v1.0.0 分阶段执行路线

按顺序推进，每阶段运行测试并提交到 `v1.0.0` 分支；不要等 owner 逐步指令。如果已有功能分支（如 `feat/tv-player-v0.5`、`feat/tv-library-v0.6`）里的代码经过核对，可以合并/移植进 `v1.0.0`；**正式发版分支只用 `v1.0.0`**。

### P0：建分支与移植原型

- 从 `origin/main` 创建 `v1.0.0` 分支（带齐 `docs/`、`scripts/update_tv_release.py`、`.github/workflows/release-tv.yml`）。
- 从 `feat/tv-library-v0.6` 参考/移植最新 TV 专用 UI、状态与测试到新工程（它已包含 v0.4 首页、v0.5 本地点播进度、v0.6 收藏历史搜索）：
  - 移植 `library-qa/app/assets/` 的 UI 资产和交互思路到正式工程 assets；
  - 移除 `libraryqa`/`homeqa` 命名、48 条演示目录、单个本地合成 mp4 播放限制、临时签名、零网络限制；
  - 迁移并扩展现有焦点/键位/进度门槛/收藏历史/搜索测试用例到正式测试目录；
  - 保留 `library-qa/deliverables/` 等 QA 证据作为基线参考，不把 QA 临时签名证书或 APK 密钥带入正式工程。
- 旧分支（`feat/tv-home-v0.2`、`feat/tv-carousel-v0.3`、`feat/tv-home-apk-v0.4`、`feat/tv-player-v0.5`）保留不动。
- 在 `README.md` / `docs/` 记录基线版本、移植来源和与旧分支的差异。

**通过条件**：`v1.0.0` 分支包含正式工程骨架和可追溯的 UI 基线；不破坏 `main` 文档与 workflow。

### P1：正式 Gradle 工程与壳

- 建立 Gradle Android 工程（根目录 `gradlew`、`app/` 模块、Manifest、资源、TV banner、Leanback 入口、深色主题）。
- 正式包名 `app.liteflix.tv`、版本 `1.0.0/10000`；配置 release signingConfig 环境变量契约。
- 原生壳：本地安全资产加载、WebView 安全设置、受限 JS 桥基础、生命周期与返回键/遥控键分发（继续使用已验证的 D-pad 映射，扩展媒体键）。
- 本地 debug 包可编译、可从 Android TV 模拟器 Leanback 桌面启动；`assembleRelease` 在提供签名 env 时可产出已签名 APK（不要在仓库放密钥）。
- 单元测试：键位映射/JVM 基础测试可跑。

**通过条件**：模拟器可安装启动空壳/首页 UI；`./gradlew --no-daemon :app:assembleRelease` 输出签名 APK；APK 信息核对包名/版本/权限/no cleartext。

### P2：数据层与找源测源保活接入

- 实现 `catalog.json`、`sources.json`、`live.json` 原生下载、解析、字段校验、本地缓存、镜像回退、30 分钟 TTL、手动刷新、原子替换、缓存回退。
- 接入真实手机仓库数据 URL；不读 `candidates.json`/`nurture.json`；不复制手机 CI 脚本。
- 实现 CMS 搜索/详情/播放地址解析（`$$$`/`#`/`$`）和并行多站搜索/去重/超时控制。
- JS 桥接页面状态：首页数据、片库、直播频道、同步状态/错误信息。
- 单元测试夹具：
  - 真实 `catalog/sources/live` 快照解析；
  - 新增站/`on:false`/`fail>0`、直播 `url`/`page`；
  - 坏 JSON/断网保留缓存、30 分钟刷新、刷新不打乱状态；
  - CMS 多站去重、线路/分集解析、超时。

**通过条件**：模拟器/测试中可展示真实片库与频道列表；手动刷新能更新清单并在设置显示 `checked`；断网不丢缓存；不读取内部工作文件。

### P3：真实首页、片库、搜索、详情

- 首页使用真实 `catalog.json` 的 rails/ranking/items；首屏最多 3 个精选行 + 主视觉；真实轮播左右翻页/页指示/确定进详情/Back 回原轮播页；行内左右/上下换排/Back 回原海报。
- 图片规则落地：高清合规横图才做大图；无则文字主视觉 + 正常 2:3 海报卡片；海报按显示尺寸请求、缓存、失败占位；禁止小海报铺满。
- 完整片库页：真实分类/筛选（电影/剧集、年份、类型、地区等按数据字段）+ 懒加载/分段 + 焦点稳定。
- 搜索页：TV 屏幕键盘 + 真实片库中文/拼音/英文/数字搜索；结果海报卡片；返回保留原位置。
- 详情页：真实元数据、剧集季集、播放/继续观看、选集、线路（按需请求 CMS 结果）；加载/空/失败状态。
- 保留并扩展 v0.6 焦点/返回恢复/滚动恢复/搜索状态测试；更新 Chromium/模拟器截图到 `docs/qa/evidence/`。

**通过条件**：纯遥控器完成首页轮播翻页、左右换片/上下换排、详情返回原海报/原轮播页；片库分类可用；真实片库搜索出结果；双夹具验证高清横图 vs 文字+海报降级；首屏 <=3 行。

### P4：Media3 播放器、点播与直播

- 集成 Media3 ExoPlayer 原生播放器 Activity（点播/直播直连），实现第 6 节全部键位、控制条、返回层级、自动隐藏、选集/换线/字幕/比例/倍速/进度记忆/下一集。
- 实现从详情/搜索/直播选中到起播的完整链路：聚合真实片源搜索 → 匹配 → 选线路/集 → 播放 → 失败自动换源/重试；同一集换线路保留进度。
- 实现断网不退出、错误提示、网络恢复重试；不做网络类型限制；不绕过付费/DRM/登录/验证码。
- 直播列表分组、直连播放、切台、官网 `page` 全屏 WebView 与 Back 恢复列表位置。
- 至少用合成 HLS 流做 1080p 起播/暂停/快进快退/切集/换线/字幕/比例/倍速/长播/断网恢复测试；记录实际流来源和方式；真实线上片源测试要记录日期/来源/结果，未测如实标注。

**通过条件**：模拟器中纯遥控器完成点播播放/暂停/快进快退/选集/换线/字幕/比例/退出，直播播放/切台/返回；播放中刷新清单不中断；断网模拟不退出，恢复能续播；`docs/qa` 写明哪些是合成流/模拟器、哪些是真实片源/真机。

### P5：设置、更新、打磨与正式发布

- 设置/我的：版本、检查更新（TV 仓库 `main/latest.json`）、片源/直播刷新（`checked`/启用数/手动刷新）、缓存清理、字幕样式、播放偏好、关于；全部遥控可达。
- 补全空/加载/错误/重试态、焦点动画与视觉一致性；不残留手机触摸/竖屏文案。
- 测试与证据：
  - 单元测试全部通过（焦点/轮播/数据解析/缓存/CMS/键位/进度/换源等）；
  - Android TV 模拟器 1080p 跑 adb 遥控脚本 + 截图（720p/1080p/4K 至少 1080p 必测）；
  - 有真实 Android TV/盒子则做安装、Leanback 桌面启动、纯遥控全流程、10–15 分钟长播、断网恢复、后台恢复；没有真机明确标“仅模拟器，真实电视硬件未测”；
  - 写 `docs/qa/v1.0.0.md`：每项验收结果、环境标注、截图路径、测试命令、已知限制/未测项；不得伪造。
- 在 `v1.0.0` 提交完整代码、测试、QA 记录；确认 release signing env 契约后，由 owner/有权限者触发 `TV Release` workflow（或从 `main` 触发并填 `source_branch=v1.0.0`）。
- 验证流水线结果：`main/apk/LiteFlix-TV-v1.0.0.apk` 存在、`latest.json` 版本 `1.0.0`/`versionCode` 10000/size/url 正确、`versions.json` 记录版本；核对 APK 签名与包名。

**通过条件**：签名 APK、`latest.json`、`versions.json` 已在 `main` 归档；正式包可从 Leanback 桌面启动，日常核心流程通；QA 文档如实完整。

---

## 9. v1.0.0 验收总清单

- [ ] `v1.0.0` 分支包含正式 Gradle 工程、源码、测试、`docs/qa/v1.0.0.md`；`main` 有归档 APK/latest.json/versions.json
- [ ] 包名 `app.liteflix.tv`、label `LiteFlix TV`、版本 `1.0.0/10000`，签名与手机版同一正式证书（可用既有 Secrets 构建）
- [ ] 只声明必要权限（`INTERNET` 等），`usesCleartextTraffic=false`，WebView 安全限制到位
- [ ] 首页左侧导航 + 主视觉 + 最多 3 个精选行；纯遥控左右换片/上下换排/左栏分区，不扫无关按钮
- [ ] 轮播聚焦时左右键翻页（首尾循环、页指示同步），确定进详情，返回回原轮播页；从海报进详情返回回原海报
- [ ] 全流程返回落回原分区/原行/原海报/原滚动位置
- [ ] 高清横图才做大图；低清/无横图淡入文字+2:3 海报卡片，无模糊拉伸；双夹具截图验收
- [ ] 完整片库可分类/筛选；搜索可用纯遥控器输入真实片库并出结果；两项独立记录
- [ ] 真实 `catalog.json` / `sources.json` / `live.json` 解析正常；找源测源保活结果热更新生效；不读 `candidates.json`/`nurture.json`
- [ ] 30 分钟 TTL/手动刷新/镜像回退/坏 JSON 保缓存/刷新不打断播放/设置显示 `checked` 全部通过
- [ ] 点播：真实/合成流起播、播放暂停、快退快进、选集、换线、字幕、比例、倍速、进度记忆、断网重试不退出
- [ ] 直播：分组列表、直连 HLS、官网 WebView 兜底、切台、Back 恢复位置
- [ ] 播放器键位表逐项实测；返回逐层关闭；控制条自动隐藏合理
- [ ] 设置页检查更新/刷新/清缓存/字幕/偏好可用；不出现手机触摸/竖屏内容
- [ ] 测试记录明确区分 Chromium、Android TV 模拟器、真实电视/盒子、合成流、真实线上片源；未测项如实列出
- [ ] 手机仓库 `liteflix-catalog` 未被修改；密钥/密码/设备信息/未授权资源未进仓库

---

## 10. 给 Dot 的开工指令

1. 从 `origin/main` 新建 `v1.0.0` 分支，先读仓库 `README.md`、`docs/UI_SPEC.md`、`docs/SOURCE_PIPELINE_INTEGRATION.md`、`docs/DEV_ROADMAP.md` 和本任务书。
2. 参考 `feat/tv-library-v0.6` 的 TV 专用 UI/状态/进度/收藏历史/测试资产（含 v0.4-v0.6 累积），不再从手机界面放大，也不要直接交离线 QA 包当正式版。
3. 按 P0 → P1 → P2 → P3 → P4 → P5 连续推进；每阶段跑测试、提交到 `v1.0.0`，不要把密钥/原始设备日志提交进去。
4. 所有需要真实数据/真实设备/真实线上片源验证的地方，按实际情况记录证据，不能伪造。
5. 完成 `docs/qa/v1.0.0.md` 后触发 `TV Release` 并验证 `main` 归档结果；Secrets/workflow 已配置好，不需要重新创建。

---

## 11. 栏目与内容分区补充要求（2026-12-16 补充）

电视版不能只有“电影 / 剧集 / 直播”三个通用分类，正式版必须考虑并落实以下内容栏目：

1. **少儿**
2. **儿童**
3. **电影**
4. **动画**（需明确支持/区分**英语动画**）
5. **纪录片**（需明确支持/区分**英文纪录片**）
6. **影视聚合**：一级入口下至少包含
   - **直播**：频道列表、分组、可播放链路、切台、官网 `page` 兜底、断网不退出；
   - **手机版发现页等价内容**：上映表（按年份/月份时间轴）、排行榜、专题（基于 `catalog.json` 的 `rails`）。

实现边界：

- 这些是真实的内容栏目和筛选入口，不是改文案或放几个空按钮；每个栏目必须有真实片目、空结果提示、加载/错误态和遥控器可达路径。
- 少儿/儿童的具体口径（年龄/受众），以及英语动画、英文纪录片的判定，必须使用明确的元数据（受众、题材类型、原始语言、制作地区等），**不能只按标题、国家或海报猜测**。
- 当前 `catalog.json` 的紧凑条目只带 `type`、年份、地区代码等，TV 端现有 `genre` 也只是“电影/剧集”大类；如缺少题材/语言/受众字段，需要与手机版数据层约定扩展只读字段或由上游生成明确分区。TV 端仍只读，不修改、不写回手机仓库。
- 手机版“发现”页现有三块：**上映表 / 排行榜 / 专题**。TV 数据层目前已经收到 `calendar`、`rankings`、`rails`，但页面端还没渲染成“发现”入口，必须补齐并做遥控器导航与返回回位验收。
- 栏目和发现页的验收记录必须与首页、完整片库、搜索分开；不能用 48 条演示片目、少量本地样片或硬编码分类充数。
