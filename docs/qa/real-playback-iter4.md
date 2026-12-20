# 真实播放链路迭代 4：真实片名匹配与空结果兼容

日期：2026-12-20
基线：迭代 3 `8c634f0`

## 完成内容
- `PlaybackResolver`：真实 CMS 返回的片名常带前缀/后缀或副标题（例如 “片名：副标题”/“片名2”），不再只接受完全相等：
  - 完全相等优先，其次前缀/后缀/包含匹配；拒绝紧随数字的续集式误配；仍要求年份不冲突（目标年份存在时）。
  - 同一关键词命中的多条结果按匹配度排序后再收集线路，保持站内顺序。
- `CmsMatcher`：
  - 真实 CMS 常见 `{code:1,list:null}` 不再记失败，按空结果处理；
  - 并行源数从 3 提到 4，缩短 8 源场景的整源等待。
- 新增/更新测试：`PlaybackResolverTest.matchesAnnotatedTitlesAndRanksExactBeforeVariants`、`CmsMatcherTest.nullListIsEmptyNotFailure`。

## 验证
- 纯 Java 定向测试 18 项通过；Gradle `:app:testDebugUnitTest` 190 项全部通过，`:app:lintDebug` 0 error，`:app:assembleDebug` 成功。
- 本机用手机仓库只读快照（catalog 1259 条、sources 8 站、live 80 频道）做真实网络解析冒烟：
  - 1 部中文电影解析出 **4 条 HLS 线路**（约 8.5 秒，受源站超时预算影响返回部分结果）；
  - 1 个直连直播频道解析出 1 条 HLS 路线。
  - 仅为桌面 JVM 网络验证，不是 Android TV 首帧/音频或实体电视验收；未打印/保存真实媒体 URL。

## 边界
- 仍未在 Android TV 模拟器/实体电视运行；短标题匹配、年份缺失与不同站点分类差异仍需真实抽测；未发布 APK。
