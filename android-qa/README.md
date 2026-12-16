# LiteFlix TV v0.4.0 · 离线首页测试 APK

独立包 app.liteflix.tv.homeqa，版本 0.4.0-homeqa / 400，Android 6.0 及以上；零权限，48 条自制演示片目，不请求外网、不含视频、不安装更新、不覆盖旧 TV 或手机包。功能范围只含电视首页、8 张手动精选、分栏焦点、屏幕键盘搜索、详情与返回。整个测试包签名是隔离临时签名，非播放正式版。

- `python build-tv-homeqa.py` 编译临时签名的 QA 包。用 `TV_QA_TOOLCHAIN` 指定脚本所列 JDK 21、Android SDK Platform 36 / build-tools 36 布局；构建在临时目录生成 QA 签名，不需生产密钥。
- `node --test tests/catalog.test.cjs` 验证离线目录契约；构建内验证 JVM 遥控键映射与 APK 签名。
- `tests/smoke-packed-tv-home.py` 复测 APK 原样解包页面，通过 720p、1080p、4K Chromium，不等于 Android TV 运行实测。复验用例/命令见脚本及 evidence。
- 已交付的 QA APK SHA-256：4f80c316e5cefc06d741281321f945d1b144e00ab16d80bd70471affbb5669dd。
