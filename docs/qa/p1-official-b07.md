# LiteFlix TV 1.0.0 · B07｜直播分组和官网入口

基线：电视开发分支 `v1.0.0` 的 B06 `fc562b977cac43c1ef31f4fcbe1031c499851ebc`。验收日期 2026-12-17（UTC+8）。仅供独立调试，不改手机仓、不发版。

**验收结论：78 个频道能分组浏览；其中 16 个可移交给隔离的官网查看器。16 不是可播频道数。没有用直链冒充官网，没有把网页打开当成开始播放。**

## 用户路径

1. 从「影视聚合 → 直播」选择频道分组，方向键翻页；从频道详情按返回，回原分组、页码和焦点。搜索结果也经同一入口。
2. 当本机持有合格频道快照时，匹配的页面频道可选「官网」。只提交稳定频道 ID；原生层复核当前名称、ID、线路类型、受限标记和完全一致的 HTTPS 页面。切换时信息已失效则拒绝，不回退成直链。
3. 官网使用独立全屏 Activity，不把首页桥交给外站。返回键离开，阻止跳转、无响应、页面组件中断均提示原因。官网操作不会凭空增加观看历史。其余 62 条没有因此获得直连资格。

## 验收证据

| 分项 | 实际结果 |
| --- | --- |
| 目录契约 | 采用手机仓 `fbfc405` 的去地址投影，原生投影器逐项核对 16 个页面频道与 78 个直播项；未探测外站或抽取媒体。 |
| 遥控 | 从本次 APK 精确提取 UI 资源，在离线 Chromium 模拟桥上跑 960×540 @2、1920×1080、3840×2160 三档。每档逐个检查 16 个 ID 移交和 8 个分组；1920 档另遍历完整片库与直播页。拒绝过期或受限入口，返回位置和历史隔离均通过。实际发起官网请求数 0。 |
| 上版回归 | 482 部电影、713 部剧集；70 组上映表日期/年份组合、4×20 榜位、12 专题保持一致。六个细分入口仍缺上游题材、受众或原声语言，不以片名/地区补猜。 |
| 测试和构建 | Gradle 单测 73 项、Node 20 项通过。数据层子集各跑两种 JSON 实现（每种 50 项；不与 73 叠加计数），D8 最低 API 23 检查通过。Lint 0 错误、8 警告。 |
| 构建复核 | 从版本基线与源增量另建空目录、离线 Gradle 构建。应用 APK 中 129 个解压条目与测试 APK 中 7 个解压条目逐项一致；打包后两组文件的 SHA-256 并不相同，因此只对本次原件给出文件哈希。 |
| 包内边界 | `app.liteflix.tv.debug`，版本名 `1.0.0-debug`，版本码 10000；最低 API 23，目标 API 34；仅 INTERNET；v1/v2 调试签名。无生产签名、无嵌入式测试 Runner、未启用慢速模拟器诊断。 |

## 不应误读的部分

- 官网仅用于查看。一次性令牌 30 秒失效；页面超时 15 秒。关闭 JS、DOM 存储、文件/内容访问、跨站 Cookie、下载、弹窗、自动播放和站点权限请求。主文档只接受原样 GET；仅许可同源静态文件类型，不能把此策略认作全系统网络沙箱。依赖脚本、非同源资源、登录或重定向的网站可能显示不完整。未验收页面的实际渲染、DRM、地域可用性或第三方视频播放。
- 没有将常规播放器 18 秒起播时限改成 120 秒。B05 诊断版曾在极慢模拟器上读到合成片时间推进，但不属于本包。本批证据不含 B07 真机、原生首帧或两路真实授权直播切台通过。测试计数不代表家用上线结论。

## 复现

```sh
./gradlew --offline --max-workers=2 :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
node --test tests/*.test.cjs
python3 -B scripts/verify_debug_apk.py
python3 -B scripts/verify_android_test.py
python3 -B scripts/verify_apk_ui.py --chrome "$CHROME" --shots "$OUT/mock"
python3 -B scripts/verify_apk_ui.py --chrome "$CHROME" --catalog "$SANITIZED" --shots "$OUT/projection"
node tools/verify-packed-calendar.cjs "$SANITIZED"
```

`SANITIZED` 指用测试目录 `OfficialPageProbe` 将页面字段与原去地址片库投影按 ID 校验后导出的本地 JSON（SHA-256 `2ff095c61ad91bee9cc5fdff281ff84b68fb466a4d8df25a8933cc991629375b`）。快照、截图、签名材料和运行缓存均不进仓。机器可读证据在 `docs/qa/evidence/b07-{debug,companion,ui}.json`。

本次交付 APK：`bd733f5a1815adaf6e2b185a1ffb057d8796569f7a6698af6781761621b76a9b`。
