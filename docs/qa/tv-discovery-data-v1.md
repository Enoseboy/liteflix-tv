# LiteFlix TV · 内容栏目与发现数据（B06）

日期：2026-12-16。执行 [TV 任务书第 11 节](https://github.com/Enoseboy/liteflix-tv/blob/393a02f/docs/FULL_DEVELOPMENT_TASK.md#11-栏目与内容分区补充要求2026-12-16-补充)。本报告是数据契约和验证，不是 APK 遥控器、实体电视或播放放行。

## 1. 真实上游盘点

只读手机版主分支快照 [fbfc405](https://github.com/Enoseboy/liteflix-catalog/commit/fbfc405461f59a78eb022500757abfb89a0b8776)。电视读取根 [catalog.json](https://github.com/Enoseboy/liteflix-catalog/blob/fbfc405461f59a78eb022500757abfb89a0b8776/catalog.json)，不是旧 APK 自带的 app/catalog.json 或 app/catalog-data.js。

| 一手证据 | 确证内容 | 不能推出 |
| --- | --- | --- |
| 根 catalog.json，版 2026.12.16.0631，SHA-256 49f5cd9790152cf80b67f92f3a324487eda0ecedf4e5cba09dfd1b59a083b35b | 1,195 部＝482 电影、713 剧集，稳定键 movie:ID / tv:ID；1,195 个元组各 10 项：类型、TMDB ID、标题、日期、海报、评分、简介、横图、地区、季集 | 无随条题材、原始语言、实际音轨、目标受众、年龄标签 |
| [生成器 L136–151、L276–303](https://github.com/Enoseboy/liteflix-catalog/blob/fbfc405461f59a78eb022500757abfb89a0b8776/tools/harvest_tmdb.py#L136-L151) | 日期为影片 release_date 或剧集 first_air_date；地区取首个 origin_country 或 production_countries；712 条有地区、31 个代码；季集末尾追加十元组 | 地区不等于原始语言，简介和海报、上映未来日期不等于可播、儿童安全或日期承诺 |
| [生成器 L45–82、L189–222](https://github.com/Enoseboy/liteflix-catalog/blob/fbfc405461f59a78eb022500757abfb89a0b8776/tools/harvest_tmdb.py#L45-L82) | 13 轨各 40 条；4 榜各 20 条。week-anime 确由 TV discover 的 with_genres=16 生成，是真实「本周漫剧」专题；week-gb / week-us 的条件是地区，不是英语 | 可变专题名不能当完整题材分类协议；不能据这轨判断原声英语、纪录片或目标年龄 |
| 根 calendar、[生成器 L290–303](https://github.com/Enoseboy/liteflix-catalog/blob/fbfc405461f59a78eb022500757abfb89a0b8776/tools/harvest_tmdb.py#L290-L303) | 1,195 个唯一引用，均对应原条目；元组日期 1944-01-20 至 2099-11-18 | 极远日期可能是暂定值；只作上游上映表，不表示售票、地区档期或片源可用 |
| [手机自带旧片库](https://github.com/Enoseboy/liteflix-catalog/blob/fbfc405461f59a78eb022500757abfb89a0b8776/app/catalog-data.js) | 版 2026.12.12.1653，1,181 部；手机热更新可换根 catalog | 不是电视当前统计分母；本次未把演示片目混入正式口径 |

当前六个信息依赖分区（少儿、儿童、动画、英语动画、纪录片、英文纪录片）均为“目前不能按要求判定”，不是“没有这些类作品”。现阶段可在影视聚合 → 发现 → 专题显示 40 部真实「本周漫剧」，不把专题当完整动画库，不从美剧、英剧或地区代码推断英语。

## 2. 与手机发现页对齐的口径

依据 [手机 app/app.js L215–274](https://github.com/Enoseboy/liteflix-catalog/blob/fbfc405461f59a78eb022500757abfb89a0b8776/app/app.js#L215-L274) 和 [app/library.js L65–153](https://github.com/Enoseboy/liteflix-catalog/blob/fbfc405461f59a78eb022500757abfb89a0b8776/app/library.js#L65-L153)，以实际执行代码为准：

- **上映表**：默认即将上映，按电视本地“今天”严格排除当天，之后按日期升序；指定年份按日期降序，组织成年→月→日，同日维持上游 ID 相对次序。空日期留在基础片库，不进入日历。日历索引缺省值沿用已有解析规定；收到空数组才回退基础片目。
- **年份选择**：当年+1 到当年−11（含），再加 1900 之后且当年计数至少 10 部的更早年份，总上限 24；“即将上映”是独立选择，不占年份位。手机注释里“5 部”与代码不一致，采用 10。
- **排行榜**：保存 4 个榜及每位置；先选榜再按原 ID 排名，不能用评分或日期重排。没有榜单时明确空，不把首页轨伪装成榜。
- **专题**：保留非 trending 的 rails 顺序，最多前 12；卡片展开原轨全部 ID。上游当前是 12 张专题卡。手机版每播放日“最多先摆 30 张卡”仅是渲染限制，本数据层保留全集，电视可分页，不删除。
- **直播**：仍读取现有 live 数据/状态，不加入任何点播栏目、时间轴或榜。官网/直连标志不等于已授权或验证过播放。

## 3. TV 投影与 Java 调用

保持 schema=1、现有 items / featured / rails / rankings / calendar / catalogStatus 及单项字段。仅增加：

- sections：键 movies, series, youth（少儿）, children（儿童）, animation, englishAnimation, documentary, englishDocumentary。每键有 state、ids、knownCount、totalCount。ids 按基础片库稳定顺序；备索引的按键行为由电视 UI 自己关联原 ID。
  - ready：有命中；即使只覆盖一部分也可展示，额外用 knownCount / totalCount 提示覆盖率。
  - empty：全集都可确定归属，但暂无命中。unclassified：没有命中且还有未知。后二者文案不可互换。
  - loading / error：没有可用缓存且未尝试 / 已失败。已有可用缓存即展示，不制造数据闪空；另看原 catalogStatus.catalog.stale 与 error 显示重试。
- discovery：state、today（本地 YYYY-MM-DD）、yearChoices（不含 soon）、datedCount、topics（同 rail ID DTO）、metadata（state、records、invalidCount）。metadata 的 available 仅代表通过格式校验，非完整覆盖；partial 是记录级验证拒收；missing 是旧清单缺该字段；invalid 是扩展版本/结构不兼容。榜取原 rankings，完整 ID 取原 calendar，权威日期取 items。
- Snapshot.discoveryCalendar(String selector) 按需返回 {selector,total,months:[{key,label,days:[{date,ids}]}]}。selector 仅 soon 或四位年份；按当前快照本地日期判定。没有把一年的全量嵌套重复灌到启动数据，JS 可使用同一 date/IDs 过滤，或由受限新桥调用此方法。

影像、数据来源证据、流地址均不加进该桥。分类不影响现有影片 ID、季集、收藏、历史、正在播放或 release。不能把栏目计数当成已播放/可播放数量，也不代表内容适合未成年人观看。

## 4. 给上游的成熟扩展协议（待供数，TV 本次只消费）

在**同一固定公共根文件**增加一个可选 classification 对象，原元组长度/根字段不变。不引入手机 App 调整，不在 TV 内写回或加任何密钥、图片/播放站、镜像。QQ/片名/海报、Family/Kids 题材、额定分级、制作地区、国语配音、第一个音轨均不作为目标观众或原始英语的证据。

下例是合成协议片段，不是可播片单（tv:100 必须存在于同版 items）：

~~~json
{
  "classification": {
    "schema": 1,
    "catalogVersion": "2026.12.16.0631",
    "items": {
      "tv:100": {
        "genres": {
          "provider": "tmdb", "itemId": "tv:100",
          "evidenceId": "tmdb:tv:100.genre-v01", "asOf": "2026-12-16",
          "values": ["animation"], "complete": true
        },
        "originalLanguage": {
          "provider": "tmdb", "itemId": "tv:100",
          "evidenceId": "tmdb:tv:100.original-v01", "asOf": "2026-12-16", "value": "en"
        },
        "audience": {
          "provider": "publisher", "issuer": "demo-publisher", "itemId": "tv:100",
          "evidenceId": "publisher:demo-publisher:tv:100.target-v01", "asOf": "2026-12-16",
          "policy": "publisher-target-audience-v1", "basis": "explicit-target-audience", "value": "children"
        }
      }
    }
  }
}
~~~

- 制作端应优先保留已获准 TMDB 原响应中的题材和原始语言。字段来源参照 [TMDB 官方查询示例](https://developer.themoviedb.org/docs/search-and-query-for-details) 和官方 [电影](https://developer.themoviedb.org/reference/movie-details)、[剧集](https://developer.themoviedb.org/reference/tv-series-details) 详情、[电影题材表](https://developer.themoviedb.org/reference/genre-movie-list)、[剧集题材表](https://developer.themoviedb.org/reference/genre-tv-list)。归一化官方明确题材为 animation/documentary 等白名单词；用关键字、打分或片名猜测不合格。完整题材集才能产生否定；不完整题材可作为有明确匹配证据的正例，例如未来上游显式发布可审计、锁版的查询类型证明。
- 英语动画、英文纪录片分别要求明确动画/纪录片且 originalLanguage=en（明确原始语言代码，非 data locale zh-CN、配音、字幕）。真正播放时该线路是否有英语音轨另验证。
- 少儿 youth / 儿童 children 只认互斥的制作方明确目标受众。源制作者须给可追溯的 issuer 和对应证据记录，且说明其区分标准；可明确标记 other。没有批准年龄边界时不发明年龄段，跨度不明确、未决/冲突不得映射。电影 [认证](https://developer.themoviedb.org/reference/movie-release-dates) 和剧集 [内容分级](https://developer.themoviedb.org/reference/tv-series-content-ratings) 是各地区的适看分级，不是目标观众年龄段；“不限年龄看”不是儿童栏目依据。不要把 policy 标志理解为对观众内容安全的证明。
- 新的 producer 证据登记保留 itemId、issuer、实际原始字段、证据来源与审阅日期；evidenceId 只是稳定且可追溯的非 URL 指针，不是假签名，也不带 token。格式 tmdb:<itemId>.<记录短码> 或 publisher:<issuer>:<itemId>.<记录短码>，短码 1–24 位字母/数字/_/-。“tv:100”与“movie:100”绝不混淆。若没有审查过的真实证据，省略字段，不用合成夹具补库存。
- 只接受同一目录完整版本的扩展。未知 schema/版本保留原目录并标 invalid；坏的一项证明不影响该片另一项可信证明。没有兼容证据就不把旧标签硬贴给换版目录。坏 JSON/断网保留旧的、完整验证过的快照；源延时和现有 TTL 行为不变。
- 有授权的上游生产流程和 TMDB 的 [归因/使用条件](https://developer.themoviedb.org/docs/faq) 另核；只读静态数据不是内容播放权。未知版权源、付费规避及媒体连接都不在此验证。该实现没有修改手机版生成器或仓库。

## 5. 验证结果和复跑

- CatalogDiscoveryTest 11 个新增合成用例：旧数据不猜测、英语交集、明确受众互斥、拒不明来源/错条目/非原声、区分全知为空与不足、未知年份与稳定同日次序、时区、缓存重开、损坏/旧扩展不影响基础目录、直播不混入、专题/榜顺序等。合计 **37/37**；同一 37 项另用旧 Android 源码 JSON 再跑 **37/37**。
- 真实数据差分：固定手机 main fbfc405，用其 app/library.js 直接计算（日历、榜、专题），对照 TV 原生规则的输出，不把手写预期冒充手机实际行为。冻结 2026-12-16、2026-12-31、2027-01-01，逐月逐日比了 70 个所选年份/即将时间轴，4 榜 × 20、12 专题，全部一致；3 个日期的“即将上映”分别 105、70、70 条。每次已知类型准确到 482/713，6 个题材/语言/受众分区仍真实为 unclassified。
- Android 36 编译、D8 min-api 23 通过，SDK 静态表核查 DEX 外部直接引用最高 API 19。不是 Android TV 遥控器、播放器或实体电视的通过记录。
- 不提交原始快照或实样 DTO。测试实时对本地固定 Git 对象取片库，输出只含计数，没有真实标题、图片或流链。未进行外部媒体或 CMS 测试。

~~~bash
# JDK 17+、Node、Bash。P2_DEPS 为 P2 已校验的四个测试 JAR 所在目录。
# LITEFLIX_FIXTURES 为只读手机 checkout，且含此 Git SHA。
export P2_DEPS=/path/to/test-jars P2_OUT=/path/to/scratch
export LITEFLIX_FIXTURES=/path/to/mobile-checkout ANDROID_HOME=/path/to/SDK
DISCOVERY_PHONE_REF=fbfc405461f59a78eb022500757abfb89a0b8776 \
  P2_ANDROID_JSON=1 P2_AUDIT_API=1 bash tools/check-p2-data.sh
~~~

工具链未接时可省略 ANDROID_HOME。未指定 DISCOVERY_PHONE_REF 则只跑本地 JVM / 可选快照探针。完成正式栏目还缺真实、合规、可追溯的上游元数据及覆盖率审阅；正式验收仍包括 APK D-pad、返回焦点、加载/错误和实体电视。

