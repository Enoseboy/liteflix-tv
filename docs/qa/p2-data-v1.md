# LiteFlix TV v1.0.0 · P2 数据层契约与验证

2026-12-16。基线：TV `59070709`、任务书 `766dad6`。仅针对 `app.liteflix.tv.data`，不是整机验收，也不是正式发布记录。

## 这次验证到了哪一步

| 项目 | 结果 | 不能据此声称 |
| --- | --- | --- |
| 独立 JVM + org.json 20240303 | 26/26 通过 | 不等于 Android 已运行 |
| 同一套用例 + 旧 Android 源码衍生 JSON（Vaadin 20131108） | 26/26 通过 | 不是额外 26 个独立场景，也不等于实体电视 |
| 手机仓本地静态快照 + 进程重开 | 两个实现均保留完整目录、稳定 ID、集号、分组、状态 | 不代表片源获准或能播 |
| 手机仓公开 GitHub 原址 | 真实超时后定向补拉成功，三份缓存重开一致，见下 | 不是 Android 网络联调，未请求图片站、播放站或真实 CMS |
| Android 36 编译 + D8 min-api 23 | 通过；DEX 的 210 个直接引用的外部方法/字段在 SDK API 表中均可定位，最高 API 19 | 仅静态检查，不涵盖反射、ROM、系统网络和实际播放器 |
| 并行 CMS 适配层 | 6 个纯测试适配器场景（计入 26 项），没有内置线上适配器 | 不代表已接通线上搜索、影片匹配、切线或播放 |

### 公开静态数据的真实结果

只读 `Enoseboy/liteflix-catalog`。本地快照工作树 `51d5cfa78aca2f43128c41ced5839ec5cc7bb531` 的三个根文件与 `fbfc405461f59a78eb022500757abfb89a0b8776` 一致。未写入手机仓，未归档原始片目、网址、令牌、缓存或测试导出的 DTO。

| 文件 | SHA-256 | 解析结果 |
| --- | --- | --- |
| catalog.json | `49f5cd9790152cf80b67f92f3a324487eda0ecedf4e5cba09dfd1b59a083b35b` | 1,195 部 = 482 电影 + 713 剧集；62,728 个剧集位置；13 栏、4 榜、1,195 条日历、12 张精选 |
| sources.json | `af58c2550c0542ede51d3ef2c2dcb46a360e8f9f921b1b11caacbc2561aebac6` | 8 个启用站点；上游 checked 为 2026-12-16 08:53 UTC |
| live.json | `cf343a2e974ca59771dca813b2d750bf7ad8fa7fe5796dc3541730d21fc37305` | 80 条按频道名去重为 78 个，62 标为直连、16 网页；前者中 3 个含临时查询参数，仅留频道和受限标志。checked 为 08:54 UTC |

智能电视主界面取精简 DTO，桌面 org.json 为 610,029 字节，旧 Android JSON 为 606,148 字节；经历重载后各自结果一致。数据量差异来自序列化差异，不能用两个库的 JSON 字节顺序判定作品身份。两种实样均在 JVM `-Xmx96m` 下运行。

云端 JDK 默认网络直接访问时遇到主机解析失败；在**测试进程**采用该环境已有的托管网络出口与系统信任库后，运行公开的三个原址探针。没有改客户端地址、TLS 校验、代理配置或安装信任证书。一次完整运行的脱敏输出：

```text
project raw attempt=1 feed=catalog count=0 checked= stale=true error=timeout
project raw attempt=1 feed=sources count=0 checked= stale=true error=timeout
project raw attempt=1 feed=live count=78 checked=2026-12-16 08:54 UTC stale=false error=
project raw attempt=2 feed=catalog count=1195 checked=2026-12-16 stale=false error=
project raw attempt=2 feed=sources count=8 checked=2026-12-16 08:53 UTC stale=false error=
project raw attempt=2 feed=live count=78 checked=2026-12-16 08:54 UTC stale=false error=
Project raw + cache reopen: PASS
```

第二次打印的是刷新后的全量状态，不是重新请求了 3 个文件。已经成功且未过期的直播清单不再请求；失败重试是探针主动调用，仓储类没有后台死循环或定时器。

## 接入约定

```java
// 由一个应用级实例独占一个 app-private 目录。open、刷新及 JSON 构造放在 worker。
CatalogRepository repo = CatalogRepository.open(new File(getFilesDir(), "catalog-v1"));
CatalogRepository.Snapshot cached = repo.snapshot();       // 先展示；无缓存时明确离线/重试
JSONObject home = cached.toCompactJson();                   // 调用方补本机 library
CatalogRepository.Snapshot after = repo.refresh(false);    // 启动、恢复、重新联网
JSONObject health = after.status();                         // 设置页；手动更新用 refresh(true)
boolean known = after.contains(itemId);                     // O(1)，不要求已知集数
List<String> ids = after.episodeIds(itemId);                 // 详情才展开单个作品
boolean exists = after.hasEpisode(itemId, episodeId);        // 只判存在，不代表许可或可播
```

- `snapshot()` 仅读内存。保留正在播放的旧 Snapshot，下一次用户选择才换新版；不因刷新重建播放器、切集、覆盖历史、抢焦点。刷新并发时第二个调用立即返回已发布快照，不会发起重复请求。状态的 `stale` 按取快照时刻计算；设置页重开时重新取快照。
- `revision()` 用净化后的三份内容摘要拼成，不因仅更新时间或错误而变化。版本相同仍可能有内容变化；界面不能仅按版本号跳过。设置状态需单独更新，成功时间不是上游 checked。
- `toCompactJson()` / `toBootstrapJson()` / `status()` 返回独立拷贝，在 Android 签名中声明 `JSONException`。正式壳用 compact，避免启动时把 6 万多集全部交给 WebView。完整投影仅作调试/兼容；壳补充 `library`。只下发经过净化的文字、计数和 ID，无原始地址、图片路径或可由 JS 自行提交的 URI。标题、简介等仍须由页面以纯文本渲染。
- 顶层字段：`schema=1, revision, items, featured, rails, rankings, calendar, catalogStatus`。轨道保留 `{id,title,ids}`。条目含 `id,title,type,genre,country,date,keywords,rating,summary,seasonCounts,hasPoster,hasBackdrop`。直播另有 `routeKind: DIRECT|PAGE, restricted, fail`，按 `genre` 分组；没有独立的演示直播数据。图像标记只说明数据里有合法形状的相对路径，不授予抓图权或保证像素足够。
- `movie:数字` 与 `tv:数字` 保持原键；校验键和元组类型、TMDB 号一致。同名直播按 NFKC、去空白、大小写归一后取 SHA-256 前 24 个十六进制字符组成 `live:…`，上游次序优先。地址变更不改变频道身份，**改频道名则可能改变身份**。
- 电影和直播占单项 `s1:e1`（直播不持久化播放进度）；剧集 `"2,0,1"` 对应 `{"1":2,"3":1}`，不会把第三季错误压成第二季。无集数的作品仍允许收藏，集号列表为空。评分零映射为 JSON null，不伪造口碑。上游无真实题材时只显示电影/剧集大类。
- `catalogStatus.catalog|sources|live` 各有 `version, checked, lastSuccessMs, stale, error, count`；片库的 checked 为 updated 日期。直播附 `pageCount, directCount, restrictedCount`。站点与直播 `authorizedCount,verifiedCount` 在该层均为 0，缺少独立播放授权与真实起播证据。状态错误码为 `empty, network, timeout, invalid, older, clock, cache_read, cache_write` 或空串，不包含上游异常原文。

## 边界与失败处理

- 固定 HTTPS 原站 `raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/`，只读三个文件。禁止跳转、非 200 和非预期编码；不附带 token、无客户端写端点。禁用镜像，未实现任务书早期建议的第三方回退。连接 5 秒、单次读取 6 秒，分块检查 15 秒流预算（不是操作系统级绝对截止）。上限依次为 4 MiB / 128 KiB / 512 KiB。三份独立 30 分钟 TTL；非强制刷新只重试缺失、过期、错误和时钟回拨项。
- 结构校验在 `org.json` 前额外拦截不完整、异常深度、重复键、无效 UTF-8 和宽松 JSON 语法。版本按数字段比较，版本相同拒绝更早的 checked。每份通过验证后剔除无关字段和带查询的直播地址，写同目录 pending、同步文件描述符、同卷 rename 替换，含格式、文档身份、时间、长度和 SHA-256。读取时先判长度再分配；遗留 pending 不作为缓存，错误文件不牵连其他清单。该校验用于检测破损，不是内容签名。
- 原子性为**独立文档磁盘替换 + 一次内存视图发布**；不是跨三个文件的数据库事务。要求单进程单实例和 Android 私有本地文件系统；没有宣称网络共享盘、突然掉电或多进程竞争已通过。失败不覆盖上次成功文件；冷启动无缓存不伪造可用内容。
- `sites()` 返回只读有序清单，站号受限、HTTPS 根地址、`on !== false`、去重、最多 12 个；保留上游 fail，不因 fail > 0 自动剔除。全站明确停用时允许生效，不用旧站复活；整份无效输入则拒收。
- `CmsMatcher` 没有真实网络适配器。原生调用方须显式绑定获准的站号与精确根域，陌生站、变化域和禁用项跳过。并发上限 3，单轮预算 50–12000 毫秒，超时部分返回、取消未完任务，按上游顺序合并。解析 `$$$`、`#` 和 `$` 标签；仅接受无查询的 HTTPS HLS/MP4 形状作为**候选**。仅按片名/年份/类别分组展示，缺年或类别不跨站合并。相同地址不当作独立线路。未做真实 CMS 搜索、访问授权、清单解码、逐跳检查、时长版本校验或自动换线；不把后缀、目录、同名或响应成功当成可续播证据。

## 可复跑命令

有正式工程时正常使用本机 Gradle 的 debug JVM 测试；以下独立跑法不构建 APK，不需要签名，也不自动下载依赖。使用 JDK 17+、Bash、sha256sum；执行机为 JDK 21、`javac --release 17`。将 Maven Central 的 `org.json:json:20240303`、`junit:junit:4.13.2`、`org.hamcrest:hamcrest-core:1.3` 放入仓外依赖目录（脚本校验哈希）。第二套 JSON 可选 `com.vaadin.external.google:android-json:0.0.20131108.vaadin1`。

```bash
# P2_DEPS、P2_OUT 指向本机仓外目录，LITEFLIX_FIXTURES 指向三份上游 JSON 所在目录。
# ANDROID_HOME 指向包含 platform 36 和 build-tools 36.0.0 的 SDK。
export P2_DEPS=/path/to/test-jars P2_OUT=/path/to/scratch
export LITEFLIX_FIXTURES=/path/to/liteflix-catalog ANDROID_HOME=/path/to/android-sdk
P2_ANDROID_JSON=1 P2_AUDIT_API=1 bash tools/check-p2-data.sh
# 可选，显式发起到同一原站的静态清单请求，最多 3 轮，仅重试缺失或失效项：
P2_PROBE_PUBLIC=1 bash tools/check-p2-data.sh
```

不设 `LITEFLIX_FIXTURES` 可仅跑合成样例；不设 `ANDROID_HOME` 跳过平台编译和 D8。API 静态检查用 Python 3、dexdump 和 SDK 的 api-versions.xml。不要将测试目录、原始数据、调试导出的投影或依赖 JAR 提交仓库。

