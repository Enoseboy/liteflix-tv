# LiteFlix TV B17｜WebView 异常时仍能查本机片库

2026-12-17（北京）。基于 B16 `6e5aafb362a6eb00dc830d99d92653e0770cf9a4`。只调整原生异常界面，完整主页、点播、频道、数据源和签名策略不改。

## 提供给看电视的人

以前如果电视 WebView 无法启动，正式壳只剩“重新载入主页”和“退出”。现在可用遥控器选 **查看本机片库（只读）**。这个入口不是新的视频源。

- 片库和频道各自标注最近成功同步时间；缓存过期、空白或读取失败会明确说明。只读取应用现有快照。无网络时不能把空缓存说成“没有影片”。
- 左右选电影、剧集、频道、收藏、历史。下键进入列表，上下逐条，左右每次翻 6 条；确定看资料。返回依次回到原条目、原分类、原菜单。各分类分别记住当前位置。
- 收藏按本机顺序匹配，历史保留集号与实记进度；缺失资料只报未展示数量，原记录不删不改。资料页不能唤起播放、官网或账号修改；只显示标题及可用的年份/分集/进度，不接收链接。调试样片不补进目录数字。
- 缓存读取离开 UI 线程，不能切走后又被旧回调抢回焦点。异常菜单原有调试样片、重试和退出仍保留。

## 已验证

- **152 项 JVM，32 项 Node，16 项 Python**。新增纯状态和真实临时磁盘测试包括：无缓存、过期缓存、回退与记忆、页边界、重复/损坏/未匹配记录、控制字符和补充平面文字；3 项源码边界回归检查只读路径、网络与外部入口隔离、过时回调。Lint 0 错误、8 条既有告警，无新增。
- 过期与空缓存测试将应用下载器替换为“尝试下载即失败”的计数器，两项均为 **0 次调用**。过期片库和频道文件的路径数量、内容逐字节不变；空路径不会被创建。这个结论针对新入口，不等于电视全系统没有网络活动，也不取消此前已经发起的正常主页同步。
- 对 `fbfc405` 的去 URL 本地目录投影，用同一 Java 模型走 **482 部电影、713 部剧集、78 个频道**，共 213 页。全部 1,273 项均通过进入详情和返回原位检查。无真实账号、无片名或播放地址入报告。收藏和历史另以合成数据验收。
- 既有完整主页从 APK 解包后，在桌面 Chromium 用假桥重跑合成与脱敏投影 28 条记录、70 个时间轴配置、13 项原生尺寸图片回退检查。它们不是 RecoveryPanel 在电视上的屏幕证据。
- 调试应用仅 INTERNET，测试包无权限。干净目录重建与工作树应用 144 个、独立测试包 7 个 ZIP 条目逐一内容相同。两份 APK 整体文件哈希与净重建有别，不主张签名容器逐字节可复现。
- 应用 SHA-256：`13b66d4d1e23e509cbf4202dc22d3133402f34be936fd11e68676eb6efc8c16b`。调试伴随测试包：`82ff5abd6b81e46f4195cb007ee7565b98781ba8ef185a2293d5231a0d5ac44f`。

## 复现与边界

```sh
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
node --test tests/*.test.cjs
python3 -B -m unittest discover -s tests -p 'test_history_pair.py'
python3 -B scripts/verify_debug_isolation.py
# 可选：本地去网络地址的 compact JSON，无 library。JDK 21，JSON_JAR 指向 org.json:json:20240303。
OUT=$(mktemp -d)
CLASSES=app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes
javac -encoding UTF-8 -d "$OUT" -cp "$JSON_JAR:$CLASSES" tools/RecoveryShelfProbe.java
java -cp "$JSON_JAR:$CLASSES:$OUT" app.liteflix.tv.RecoveryShelfProbe "$COMPACT"
```

本次未判 Android TV 模拟器、实体电视上的新布局或物理遥控器已通过，未测试外部节目，不是正式签名或发布。真实播出、长播、设备冷启、字幕像素层和跨进程进度证据应按各自 APK 哈希另行归档。
