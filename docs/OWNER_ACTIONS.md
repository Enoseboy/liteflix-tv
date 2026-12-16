# Owner 待办（Dot 无法自行完成的事项）

> Dot 遇到以下事项时写入本清单并继续做不依赖它们的工作，不要停整轮。

## v0.1.0 需要 owner 处理

1. **给 `Enoseboy/liteflix-tv` 配置签名 Secrets**
   - 名称沿用手机仓库：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`。
   - 可以使用手机仓库同一份 LiteFlix 签名密钥（两个包名不同，可共存；以后 TV 版升级都沿用同一密钥），也可以单独生成 TV 签名密钥；一经确定不能更换，否则老用户无法覆盖升级。
   - 密钥文件与密码只放 GitHub Secrets，不进仓库。
2. **如令牌无 Workflows 权限，由 owner 在网页提交 TV 发布 workflow**
   - Dot 在 `v0.1.0` 分支准备 `.github/workflows/release-tv.yml` 草稿及操作说明；如果推送被 GitHub 拒绝，把完整 YAML 放进 PR 描述或 `docs/OWNER_ACTIONS.md` 请 owner 网页提交。
   - Workflow 职责：构建 `app.liteflix.tv` 签名 APK，归档到 `main` 的 `apk/LiteFlix-TV-v<版本>.apk`，更新 `main/latest.json` 与 `versions.json`，保留构建 artifact。
3. **真实 Android TV / 盒子验证（如有设备）**
   - 用于最终确认 Leanback 桌面入口、真实遥控器键位、硬解 1080p、长播、断网恢复和官网 WebView 页面表现。
   - 如果当前没有真实设备：Dot 先用 1080p Android TV 模拟器完成验证并在 QA 文档明确标注“仅模拟器，真实电视硬件未测”。
4. **（可选，后续版本）是否允许 `http://` 明文源**
   - 默认 `usesCleartextTraffic=false`，v0.1.0 只播放 HTTPS 源；若以后要接 `http://` 直播源，需要 owner 明确同意并单独设计安全配置，不能默认放开。
5. **（可选）官网兜底频道兼容性确认**
   - CCTV/卫视官网页面可能不适配纯遥控器；如果需要登录/地区限制，不绕过，若体验不完整会在 QA 文档记录。
