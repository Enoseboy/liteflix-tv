# B20｜电视片库接入审查

2026-12-17。底版 B19 `18ffb70`。本次是开发分支上的候选接入审查，不是已发布的电视 APK。

## 输入、核验和决定

DeepSeek 包含 15 个来源、37 个节目样本（交付方标为 31 条合格、6 条待审）、3 个语言未定候选。只读取 CSV，不运行压缩包里的生成脚本，也不据“页面可访问”批准媒体接入。

- TVOkids：14 条按交付的官方年龄档可继续核对官网入口，6 条明确跨 5–6 与 7+，留待审核。只列为官网候选，不把视频放进 App，不凭年龄推断动画或原声。条款：[TVOkids](https://www.tvokids.com/preschool/terms-and-conditions)。
- Blender：10 条保留为动画候选。9 条由交付报告引用 TMDB 原语种，1 条引用 Blender 自有频道英语标签；都需区别原声、对白缺失与上传语言。优先复核有明确对白和许可的 [Sintel](https://studio.blender.org/projects/sintel/)；[Blender Studio 的许可与音轨说明](https://studio.blender.org/remixing/)不能替代逐片署名核对。Big Buck Bunny 等无对白作品不自动进入英语学习栏目。已核对 [Sintel 作品自己的授权页](https://durian.blender.org/sharing/)：是 CC BY 3.0，而不是交付表套用的 CC BY 4.0；播放保留完整片尾。官方发布页同时区分正片与预告：[Sintel 官方下载](https://durian.blender.org/download/)。
- NASA：7 条英语媒体轨样本需再确认是完整纪录片、原声及片中第三方素材使用条件；3 条未标明语言不晋级。优先选 [Planetary Defenders 官方正片页](https://plus.nasa.gov/video/planetary-defenders/) 对照 [NASA 官方片目介绍](https://science.nasa.gov/science-research/planetary-science/planetary-defense/planetary-defenders/)；不把 NASA 或 Blender 的同一上游算成独立备用应用线路。

现有本地片库版本 `2026.12.12.1653` 以精确类型化 ID 匹配，9 个候选的 TMDB ID 均未在 `items` 命中。不可用名字相近或把电影 ID 当成剧集 ID 来合并。TVOkids slug、Blender UUID 和 NASA ID 不是现有目录 ID。实际接入这批需要独立发布方 ID 目录或有证据的映射，不能写进目前同版 `classification` 凑数。

## 复核工具

`docs/intake/b20-candidates.json` 只含题名、公开详情/元数据参考、来源ID和提交的证据，不含播放地址或权限。输入程序离线、只读，拒绝非对应来源的详情、错配节目 ID、媒体路径、重复提交及额外的播放字段；输出是审查分层和数量，不写目录、不新增授权。

```powershell
node --test tests/b20-candidates.test.cjs
node tools/review-b20-candidates.cjs docs/intake/b20-candidates.json <catalog.json>
```

验收统计：14 官网候选、6 跨年龄、10 动画待核原声/许可、7 纪录片待核原声/许可/题材，3 未标明语言。新的可播片目 0，TV 真机实播 0，已证独立备用 0。继续验收时三者单独记，不把研究条目当片库容量。手机源、线上目录、应用和 main 均不改。