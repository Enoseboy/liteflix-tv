# TV 共享授权源契约检查 · 2027-01-02
基于 main 41d3cfce66939f5e5e95366d18ec3687ebae80d1。主分支仅有集成文档和工作流，未发现 TV 客户端源码，故本 PR 不修改 app、APK、发布流程。
手机侧唯一共享目录，TV 不自行发现第三方源、不写手机仓库。使用手机正式快照或审核提案中的 sources/live 做只读检查：
```bash
python scripts/source_pipeline_report.py --sources /path/to/sources.json --live /path/to/live.json
python -B -m unittest discover -s tests
```
手机 93e548d483e66b50024ccd94c97774c64d3b340e 快照实测：9 站、116 去重频道、71 HTTPS 直连、1 HTTP 兼容待验、47 仅官网；4/4 测试通过。
这些是数据兼容指标，不代表 TV 可播放。真机证据可用 --tv-evidence 引入用户/QA 的独立记录（sessions，包括 platform=tv、device、recorded_at、evidence_ref、route、success、playback_seconds、width、height）。
仅计已观察至少 60 秒的 TV HTTPS 直连样本，不把手机号/CI FFmpeg 样本计为 TV 实播；暂无真实 QA 输入时返回 null。
