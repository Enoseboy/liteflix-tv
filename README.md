# LiteFlix TV

LiteFlix 的独立 Android TV 客户端。**不是手机版网页的放大版**：界面、焦点、遥按键位和播放器都按电视遥控器重新做。

- 仓库：[Enoseboy/liteflix-tv](https://github.com/Enoseboy/liteflix-tv)
- 目标包名：`app.liteflix.tv`，可与手机版 `app.liteflix.mobile` 同时安装
- 首版开发分支：`v0.1.0`

## 分支与版本规则

- `main`：发布分支/默认页，只放总览、设计规范、版本索引、发布用 `latest.json` 与归档 APK；不放正在开发的源码。
- 每个版本一条独立分支，例如 `v0.1.0`、`v0.1.1`。**源码、构建脚本、测试和每轮 QA 记录都提交在对应版本分支**。
- 版本完成后从该分支构建签名 APK，归档到 `main` 的 `apk/`，并更新 `latest.json` 与 `versions.json`。
- 发布 workflow（`.github/workflows/release-tv.yml`）在版本分支手动触发（或从 `main` 填 `source_branch=v0.1.0`）；Secrets `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` 已配置好。工作流从版本分支构建签名 APK，只把 APK、`latest.json`、`versions.json` 写回 `main`，版本分支源码保持不动。
- 不整包合并源码到 `main` 也能正常发版；是否把 `v0.1.0` 源码合并到 `main` 是可选的 Git 操作，当前制度下 `main` 只放发布物，不建议混入开发源码。下一版从上一版本分支切出（如 `v0.1.1` 从 `v0.1.0`）。
- 不要在本仓库引用、修改或提交手机仓库 `Enoseboy/liteflix-catalog` 的源码；只读取它的线上 JSON 数据。

## 数据契约

TV 客户端读取手机仓库根目录的静态数据（只读）：

- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/catalog.json`
- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/sources.json`
- `https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/live.json`

字段结构见手机仓库 `docs/AGENTS.md` 第 5 节。TV 客户端会本地缓存，离线时先展示缓存。

**找源 / 测源 / 保活**：TV 端直接接入手机仓库 `.github/workflows/probe-lists.yml` 的每日流水线产出（`sources.json`、`live.json`），不再单独做一套找源测源脚本。流水线负责发现候选、严格测活、失败源进养源池轮换重测；TV 启动/恢复/手动刷新时热更新同一份 JSON，离线保留上次成功缓存，刷新不打断当前播放。详细合约见 [手机版找源测源保活工作流接入规范](docs/SOURCE_PIPELINE_INTEGRATION.md)。

## 文档

- [UI 与交互规范](docs/UI_SPEC.md)
- [手机版找源测源保活工作流接入规范](docs/SOURCE_PIPELINE_INTEGRATION.md)
- [高分电视项目参考笔记](docs/REFERENCE_NOTES.md)
- [v0.1.0 开发路线与验收](docs/DEV_ROADMAP.md)
- [完整开发任务书（v0.5.0 正式可用版）](docs/FULL_DEVELOPMENT_TASK.md)
- [Owner 待办](docs/OWNER_ACTIONS.md)
