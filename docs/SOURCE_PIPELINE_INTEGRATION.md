# 接入手机版找源 / 测源 / 保活工作流

日期：2026-12-16  
适用版本：`v0.1.0` 及后续版本  
上游仓库：`https://github.com/Enoseboy/liteflix-catalog`（只读数据源，TV 端不修改其脚本、workflow 或 JSON）

## 1. 目标与边界

TV 端**不另起一套找源、测源、养源系统**，也不复制手机仓库的 CI 脚本。手机仓库已有的流水线继续负责发现候选、测活、失败缓冲和养源池唤醒；TV 端作为同一个 LiteFlix 数据消费端，读取流水线写回的 `sources.json`、`live.json`（以及同仓库的 `catalog.json`），自动获得新增源、失效剔除和复活源，无需发 TV 新版。

TV 端不读取 `candidates.json`、`nurture.json`（这两个是 CI 内部工作文件，按手机版 `AGENTS.md` 约定 App 不读）；不在客户端保存 GitHub token、不回写手机仓库。

## 2. 手机版现有工作流（已核对）

手机仓库的工作流：`.github/workflows/probe-lists.yml`

- 触发：每天北京时间 03:00（UTC cron `0 19 * * *`）+ 手动 `workflow_dispatch`
- 顺序：
  1. `scripts/discover_sources.py --out candidates.json`：从公开 TVBox/聚合配置找候选采集站和直播频道，初筛写 `candidates.json`
  2. `scripts/probe_sources.py --file sources.json --pool candidates.json`：测收藏站 API、首个剧集/播放地址，处理候选与养源池；更新 `sources.json`
  3. `scripts/probe_live.py --file live.json --pool candidates.json`：测直播清单、子清单和首个分片；更新 `live.json`
  4. `scripts/nurture.py`：维护 `nurture.json` 养源池（点播连续失败 3 天、直播连续失败 7 天进池，每轮唤醒一部分重测，通了下轮回到列表）
  5. 有变化时提交 `chore: discover + probe [skip ci]`，不触发手机发版
- 输出契约（TV 必须按这些字段解析，保持兼容）：
  - `sources.json`：`{version, help, sites:[{id, name, api, on}], fail, checked}`
    - `api` 是 HTTPS 根地址，不带 `/api.php/provide/vod`；`on: false` 表示暂停使用
    - `fail` 是站点 id 到连续失败天数的映射（站点在进养源池前可能仍留在 `sites`）
  - `live.json`：`{version, channels:[{name, group, url?, page?}], fail, checked}`
    - 有 `url` 走直连 HLS；只有 `page` 走官网直播页兜底
  - `catalog.json`：`{version, updated, source, items, rails, rankings, calendar}`
- TV 端不修改、不复制上述脚本与 workflow；手机侧以后优化内部实现时，也必须保持这两个 JSON 的字段契约。

## 3. TV 端接入规则（v0.1.0 必须实现）

### 3.1 数据地址与镜像

与手机版保持一致，优先读 `main` 分支：

- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/sources.json`
- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/live.json`
- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/catalog.json`

每个地址准备与手机版相同的镜像回退（`https://gh-proxy.com/<原地址>`、`https://ghproxy.net/<原地址>`；可加 `fastly.jsdelivr.net/gh/Enoseboy/liteflix-catalog@main/<文件名>` 作为低优先级回退）。一个地址失败按顺序换下一个，成功后把整份 JSON 写入本地缓存。

### 3.2 启动、缓存与热更新

- 启动先读本地最后一次成功缓存并立即展示，再按 TTL 请求更新：`sources.json` / `live.json` 采用 30 分钟 TTL（与手机版 `mac-source.js`、`live.js` 当前 TTL 一致）；`catalog.json` 可按同源/手机版策略缓存，至少支持启动、从后台恢复和设置页手动刷新。
- 只在完整下载且通过结构校验后替换当前清单；网络失败、超时、返回非 JSON、字段缺失时**保留上次成功缓存和当前内存清单**，不能因为一次刷新失败清空片源或频道。
- 刷新过程不打断当前播放：正在播放的点播线路或直播 URL 即使被新清单移除，也继续播到本次播放结束/用户退出；后续搜索、换源、切台使用新清单。刷新不能导致播放器 `closePlayer()` / 退出。
- 不做任何网络类型判断/限制；断网继续用缓存并允许重试，网络恢复事件只用于触发刷新与重试。
- 设置页显示：当前片源清单的 `checked` 时间、启用片源数/频道数、上次成功同步时间、手动“刷新片源与直播”按钮；错误时显示可重试提示。

### 3.3 `sources.json` 使用规则

- 只接受：`id` 符合 `[a-z0-9._-]`、`api` 以 `https://` 开头、`on !== false` 的站点；保留上游数组顺序（默认优先级），最多取前 12 个与手机版一致。
- 搜索/线路解析沿用手机版协议：`{api}/api.php/provide/vod/?ac=detail&wd=关键词`，解析 `list`、`vod_play_url` 的 `$$$` 线路、`#` 分集、`$` 名称/地址；不猜域名。
- `fail` 是上游测活连续失败计数，**不要把 `fail > 0` 直接当成禁用**：手机版在站点真正进养源池前仍允许使用；TV 可对高 fail 站降权/提示，但其它启用站失败时仍可作为备选。`on: false` 才是停用。
- 不在 TV 代码里长期硬编码独立片源清单；远程 `sources.json` 是唯一上游来源，首次无网且无缓存时明确提示联网重试，不伪造可用源。

### 3.4 `live.json` 使用规则

- 频道分组按 `group` 展示，保持 `channels` 顺序；`url` 以 `https://` 开头才可直连 Media3 HLS；只有 `page` 的频道用应用内全屏 WebView 打开官网直播页。
- 同频道名只展示一条，不把 `candidates.json`/`nurture.json` 内容直接拼进界面；上游流水线已经处理候选和养源池。
- `url` 频道在 `fail` 计数但尚未被移走时仍可尝试播放并自动重试；`page` 官网频道始终保留显示。
- 刷新直播清单不强制打断当前频道；切台/重新打开直播页时使用新清单。

### 3.5 客户端运行时故障处理 vs 上游保活

- 运行期点播搜索失败、单站超时、HLS 起播失败、直播失败时，TV 客户端只在**同一份共享清单内**做自动换源/重试/等待（和手机版的断网不退出规则一致），不直接修改 `sources.json`/`live.json`。
- 上游“测源保活”由手机仓库 GitHub Actions 每日执行；TV 客户端没有 GitHub 写权限，不假装上报了测源结果。若未来要做“TV 播放结果回传上游”，需要单独设计后端接口/鉴权，属于后续版本，不在 v0.1.0 偷跑。

## 4. 验收与测试

- [ ] 用手机仓库真实 `sources.json`、`live.json`、`catalog.json` 快照做夹具，TV 解析出全部启用站点、频道分组、官网兜底频道和片库。
- [ ] 构造新版本夹具：新增一个站、把某站设为 `on:false`、`fail` 有计数；刷新后无需发版即可采用新站、停用站点不再请求、`fail` 不直接导致误禁用。
- [ ] 构造直播夹具：直连 `url`、只有 `page`、`fail` 未满仍保留；切换/刷新后列表符合契约。
- [ ] 断网/返回坏 JSON/返回空对象时保留上次成功清单和缓存；网络恢复后能重新拉取。
- [ ] 刷新期间正在播放不中断；播放器不因刷新退出。
- [ ] 设置页展示 `checked` 时间和手动刷新入口；应用运行时不请求 `candidates.json`/`nurture.json`。
- [ ] 单元测试与模拟器 QA 记录中明确标注：上游流水线产出已验证；真实线上片源/真机效果如未测要如实写明。
