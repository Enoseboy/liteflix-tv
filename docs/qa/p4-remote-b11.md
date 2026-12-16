# LiteFlix TV · v1.0.0 开发版 B11｜切集后的线路与焦点

开发基线：`3572e5e2f3ee73697941094e327828e6094589a8`（B10）。日期：2026-12-17 北京时间。仅电视开发版，不改手机仓、线上清单、正式签名和发布分支。

## 用户能看到的变化

在第 2 集打开「线路」，光标移到另一条但不确认，此时按遥控器的“上一集”：旧菜单会关闭，焦点停在控制栏的「线路」。再按确定，只会列出第 1 集的可选项，并选中该集实际线路。反向切集同理。切换源、播放器重建和自动故障换线也不复用旧选择。按返回依次收起列表、收起控制栏、退出播放器；取消选择不换线、不换集。音量、语音、搜索等非业务键交还 Android 或上层界面处理。

## 修改与原因

- 先前选线浮层依赖上一次打开时的数组长度与索引。切集后不但可能越界，等长列表更可能误用另一个剧集的相同索引。
- RemoteControls 的待确认项绑定当前播放器代次、选择类型、选项数和位置，仅可消费一次。较早代次的回调不清掉新选择；绘制与按键前双重校验，目录缩短、变空或切源均作废旧浮层。保留父级焦点而非旧行，加载占用的时间不从新控制栏的 4.7 秒可见窗口扣除。
- PlayerActivity 在释放旧播放器时立即通知状态机。点播与调试双频道实验各自只接管使用的按键，不吞掉其余按键的短按、长按、抬起事件。
- 新增独立 Android 测试入口 `gestures`：通过目标 Activity 的成对按键和可见文字验证 720p MP4 → 未确认 360p → 上一集 1080p HLS → 取消重开 → 字幕、画面比例、速度按钮状态变化 → 下一集重建选线 → 选集取消 → 分层返回。它不调用播放器替身，也不注入进度，结果中的 `playbackTested=false` 明确**不验证画面解码或续播**。

## 已验收

1. Gradle 默认调试版、独立测试包与干净源码副本构建通过。106 个 JVM 测试、26 个 Node 测试通过，Lint 0 错误 / 8 警告。新增 8 个单元测试中，一项遍历 1–8 条新旧线路及每个可能起止位置，共 1,296 个组合；另覆盖等长替换、失效回调、取消、空列表和非业务键。
2. 干净副本对比：主 APK 与测试 APK 各有 141 / 7 个 ZIP 成员，解包后逐项相同，签名容器整体 SHA 不相同。调试 APK 权限仅 INTERNET；测试包无额外权限，未嵌入 App。双频道的 12 段自制媒体仍只在 debug，537,680 字节，摘要复核通过；release 源隔离通过，未构建或提取任何正式包。
3. 从本次 APK 提取界面，使用模拟桥在三个分辨率运行 28 条记录。去地址快照含 482 部电影、713 部剧集、78 个频道；70 个日历视图及各视口的 16 个官网 ID 交接通过，无外网访问。栏目数据与 B10 一致，六类真实片目仍依赖上游字段。

## 尚未在本报告验收

Android TV 模拟器及实体遥控器跨集实测、同集切线后的实际视频推进、字幕渲染、真实频道和在线点播均另记，不能用上述状态机测试或构建成功替代。模拟器如有 ART 预验证或重试，对照数据需与默认冷启动分开。

## 复测

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
node --test tests/*.test.cjs
python3 scripts/verify_debug_isolation.py
# 仅在专用调试机已安装配对的 App 与独立测试包后执行：
adb shell am instrument -w -e mode gestures app.liteflix.tv.debug.test/app.liteflix.tv.SmokeRunner
# 另测实际运动及切线，不与 gestures 合并计数：
adb shell am instrument -w -e mode switch app.liteflix.tv.debug.test/app.liteflix.tv.SmokeRunner
```

证据：`docs/qa/evidence/b11-{debug,companion,ui,isolation}.json`。

- 默认 APK SHA-256：`fce6aa6f8359383d62937706507acaffc133f51ab78d1aba831a9fb883587e3d`
- 测试 APK SHA-256：`a3ec4b8c76abf321943237382587e4278ef9c082100f8181ad329a4df7c316da`
