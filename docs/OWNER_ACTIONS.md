# Owner 待办（Dot 无法自行完成的事项）

> Dot 遇到以下事项时写入本清单并继续做不依赖它们的工作，不要停整轮。

## 已完成（2026-12-16，owner 授权后由助手执行）

1. **TV 仓库签名 Secrets 已配置**
   - `KEYSTORE_BASE64`、`KEYSTORE_PASSWORD` 已写入 `Enoseboy/liteflix-tv` 的 Actions Secrets；使用的是与手机版一致的 LiteFlix 正式签名（keystore alias `liteflix`，证书 SHA-256 `1ca02f6a155fcfc4a07c6b980ad928edf8bd44cdb4dc39d67d46297610906a73`）。
   - 以后 TV 版升级沿用同一密钥，不要更换；密钥和密码只放 GitHub Secrets，不进仓库、不写日志。
2. **TV 发布 workflow 已提交**
   - `.github/workflows/release-tv.yml` 与 `scripts/update_tv_release.py` 已提交到 `main` 和 `v0.1.0`。
   - 在版本分支（如 `v0.1.0`）手动触发 `TV Release`（或从 `main` 触发并填 `source_branch=v0.1.0`）即可构建签名 APK、校验签名、归档 `main/apk/LiteFlix-TV-v<版本>.apk` 并更新 `main/latest.json` 与 `main/versions.json`。
   - 流水线要求版本分支已提交 `docs/qa/v<版本>.md`；Gradle release 签名配置必须读取环境变量 `TV_KEYSTORE_FILE`、`TV_KEYSTORE_PASSWORD`、`TV_KEY_ALIAS`、`TV_KEY_PASSWORD`。

## 仍需 owner / 后续确认

3. **真实 Android TV / 盒子验证（如有设备）**
   - 用于最终确认 Leanback 桌面入口、真实遥控器键位、硬解 1080p、长播、断网恢复和官网 WebView 页面表现。
   - 如果当前没有真实设备：Dot 先用 1080p Android TV 模拟器完成验证并在 QA 文档明确标注“仅模拟器，真实电视硬件未测”。
4. **（可选，后续版本）是否允许 `http://` 明文源**
   - 默认 `usesCleartextTraffic=false`，v0.1.0 只播放 HTTPS 源；若以后要接 `http://` 直播源，需要 owner 明确同意并单独设计安全配置，不能默认放开。
5. **（可选）官网兜底频道兼容性确认**
   - CCTV/卫视官网页面可能不适配纯遥控器；如果需要登录/地区限制，不绕过，若体验不完整会在 QA 文档记录。
