# B24｜Sintel 固定 HTTPS 合约复测

2026-12-17，北京时间。基线 [B23](b23-sintel-native.md) `fb7ffb8`。本轮把调试播放器的 HTTPS 读取提取为纯 Java 的 `SintelTransport`，让桌面探针实际复用，**不是仿写一次 HTTP 请求来代替 Android 验收**。

- Media3 仍仅在私有调试入口使用该传输：固定发布方 HTTPS、禁止重定向、只接受与请求和总长匹配的 206；维持系统证书和 TLS 校验。非 GET、请求体、自定义 URL、任意请求头均不能进入该链路。读到响应范围边界才报告 EOF；提前断开明确报错。
- 原生调试 UI、正式端、首页、库记录、默认离线样片和发布流程不改；作品仍是 [Blender Foundation 官方《Sintel》](https://durian.blender.org/download/)，[CC BY 3.0 / 保留完整署名片尾](https://durian.blender.org/sharing/)。
- 桌面探针无参数、每次最多消耗三段 1 KiB；程序只输出 SHA-256 和传输数据，不保存媒体。不启用代理绕行，也不使用账户。

## 实测证据

W256 已有 Android Studio 的 OpenJDK 21.0.10，按 Java 17 API 编译。北京时间 17:22，同版 MP4 的三个范围完成。

| 范围（字节，包含端点） | 响应 | 读取字节 | 总长 | 耗时 |
|---|---:|---:|---:|---:|
| 0–1,023 | 206 | 1,024 | 239,096,915 | 2,416 ms |
| 119,548,457–119,549,480 | 206 | 1,024 | 239,096,915 | 243 ms |
| 239,095,891–239,096,914 | 206 | 1,024 | 239,096,915 | 279 ms |

三个请求的 Content-Range 均精确匹配，TLS cipher 均为 `TLS_AES_256_GCM_SHA384`。运行器退出码 0，证据见 [数值 JSON](evidence/b24-sintel-https.json)。首个请求较慢，不能据这三段样本推断长播、长期稳定性或真机跳播。

云端仅编译（未启动模拟器）：Debug 与 AndroidTest APK 构建成功，JVM 172/172、Node 36/36、Python 24/24、Lint 0 错。确认调试入口不导出、APK 仅 INTERNET、正式源码不含新传输。隔离试播归档含两个同签名 APK 和说明，可随具备条件的环境复测。调试 APK SHA-256 `305dfdcb2d02ee954703784d5a4f465a66551369e4029a7f785dfac667c4acc9`；伴包 `b2362008fe600aa2aa157464a56c65d4e13da0e51135fb56647f996d4c30ff5b`。APK 不进仓库、不走发布。

## 复跑（PowerShell）

已安装 JDK 17 或以上时，在仓库根目录：

```powershell
New-Item -ItemType Directory .b24-probe
javac --release 17 -encoding UTF-8 -d .b24-probe app/src/debug/java/app/liteflix/tv/SintelRange.java app/src/debug/java/app/liteflix/tv/SintelTransport.java tools/B24SintelHttpProbe.java
java -cp .b24-probe app.liteflix.tv.B24SintelHttpProbe
```

W256 的默认 AVD 目录为空，未找到现成 Android Emulator SDK 或 TV 镜像；WHPX 系统功能启用不表示可加速运行，未做加速探测、未安装、未代接受许可证、未改防火墙或宿主机设置，也未操作 USB 设备。B24 不重跑曾启动超时的云端软模拟器。**仍需有首帧、位置推进和解码输出实测的隔离 Android TV 环境；本轮不能判定 Android 播放、字幕听感、完播或正式发版。**
