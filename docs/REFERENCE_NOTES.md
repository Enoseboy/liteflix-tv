# 电视项目参考笔记

核对时间：2026-12-16。仅研究交互模式与信息架构，**不复制这些项目的源码、XML 或图片资源**；LiteFlix TV 的代码和视觉素材独立实现。

## Jellyfin Android TV

- 仓库：https://github.com/jellyfin/jellyfin-androidtv （约 4.8k stars）
- 查看文件：
  - `app/src/main/java/org/jellyfin/androidtv/ui/home/HomeRowsFragment.kt`：使用 Leanback `RowsSupportFragment`，每个内容区是一个横向 `ListRow`，选中卡片会更新当前项并通过 `backgroundService` 更新背景。
  - `app/src/main/java/org/jellyfin/androidtv/ui/presentation/CardPresenter.kt`：卡片使用 `ItemCard` / `ItemPreview`；海报按 2:3 比例，卡片尺寸按像素密度换算；聚焦时标题可跑马灯，未聚焦用省略号；背景图不会把 2:3 海报拉成整屏横图。
- 借用原则：**海报横排 + 2:3 卡片 + 焦点卡片信息预览**。不引入 Jellyfin 的服务器、登录、库同步等概念。

## Kodi（Estuary 默认皮肤）

- 仓库：https://github.com/xbmc/xbmc （约 21.6k stars）
- 查看文件：
  - `addons/skin.estuary/xml/Home.xml`：左侧是 `fixedlist id="9000"` 的主菜单（宽度 462，位于左侧），右侧是当前分类的内容区（`control type="group" id="2000"` 从左侧菜单右边开始）；`onright` 让焦点从分类跳到右侧内容。
  - `addons/skin.estuary/xml/Includes_Home.xml`：内容区是竖向 `WidgetGroupListCommon`，每一行是横向 `panel` 海报列表；聚焦卡片 `focusedlayout` 做约 110% 放大，背景 fanart 淡入淡出。
- 借用原则：**左侧分类分区 + 右侧多行内容区；右键进入内容区，左键回分类；聚焦卡片轻放大**。LiteFlix TV 只保留少量一级分类（首页、点播、直播、片库、搜索、我的）并在首屏只放最多 3 个精选内容行。

## Nova Video Player

- 仓库：https://github.com/nova-video-player/aos-AVP （约 4.9k stars；播放器源码在 `aos-Video` 子模块）
- 查看文件：
  - `src/main/java/com/archos/mediacenter/video/player/PlayerController.java`：
    - `KEYCODE_DPAD_CENTER` / `KEYCODE_ENTER` / `KEYCODE_SPACE` / `P`：播放 / 暂停切换；
    - `KEYCODE_DPAD_LEFT` / `KEYCODE_MEDIA_REWIND`：快退；`KEYCODE_DPAD_RIGHT` / `KEYCODE_MEDIA_FAST_FORWARD`：快进；
    - `KEYCODE_DPAD_DOWN`：显示控制条；
    - `KEYCODE_MEDIA_PLAY_PAUSE`：播放 / 暂停；`KEYCODE_MEDIA_NEXT` / `KEYCODE_MEDIA_PREVIOUS`：下一集 / 上一集；
    - 控制条显示时，方向键在控制按钮之间移动，焦点到边界有专门处理，不穿透到播放器。
  - `res/layout-sw500dp-notouch/player_controller_inside.xml`：控制条包含暂停、快退、进度、快进等核心按钮，另有格式/显示菜单。
- 借用原则：**隐藏控制层时方向键直接控制播放，呼出控制层后方向键操作按钮，返回逐层退出**。具体键位表见 [UI_SPEC.md](UI_SPEC.md) 第 7 节。

## 许可提醒

Jellyfin Android TV、Kodi、Nova 等参考项目使用 GPL 等开源许可。只参考公开可见的交互行为与布局模式，不复用其源代码、布局 XML、图标或截图素材；若未来需要引用第三方库，必须确认许可证与仓库分发方式兼容并记录在版本分支的 `docs/` 中。
