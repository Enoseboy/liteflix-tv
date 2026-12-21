import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "scripts" / "update_tv_release.py"


class UpdateTvReleaseTest(unittest.TestCase):
    def run_script(self, root, *extra, version="1.0.0", code="10000", branch="v1.0.0", apk="apk/LiteFlix-TV-v1.0.0.apk"):
        apk_path = root / apk
        apk_path.parent.mkdir(parents=True, exist_ok=True)
        if not apk_path.exists():
            apk_path.write_bytes(b"test-apk")
        args = [sys.executable, str(SCRIPT), "--root", str(root), "--version", version,
                "--version-code", code, "--apk", apk, "--notes", "test notes",
                "--branch", branch, "--qa", "docs/qa/v1.0.0.md", *extra]
        return subprocess.run(args, capture_output=True, text=True, encoding="utf-8")

    def test_writes_latest_and_sorted_versions(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            first = self.run_script(root, version="0.1.0", code="100", branch="v0.1.0",
                                    apk="apk/LiteFlix-TV-v0.1.0.apk")
            self.assertEqual(0, first.returncode, first.stderr)
            second = self.run_script(root)
            self.assertEqual(0, second.returncode, second.stderr)
            latest = json.loads((root / "latest.json").read_text(encoding="utf-8"))
            self.assertEqual("1.0.0", latest["version"])
            self.assertEqual(10000, latest["versionCode"])
            self.assertEqual("v1.0.0", latest["branch"])
            self.assertEqual("https://raw.githubusercontent.com/Enoseboy/liteflix-tv/main/apk/LiteFlix-TV-v1.0.0.apk", latest["url"])
            versions = json.loads((root / "versions.json").read_text(encoding="utf-8"))["versions"]
            self.assertEqual(["1.0.0", "0.1.0"], [v["version"] for v in versions])
            self.assertEqual(2, len(versions))

    def test_rejects_unsafe_inputs_and_preserves_existing(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            for kwargs in ({"version": "1.0"}, {"branch": "main"}, {"apk": "../evil.apk"}):
                r = self.run_script(root, **kwargs)
                self.assertNotEqual(0, r.returncode, kwargs)
            ok = self.run_script(root)
            self.assertEqual(0, ok.returncode, ok.stderr)
            before = (root / "latest.json").read_bytes()
            bad = subprocess.run([sys.executable, str(SCRIPT), "--root", str(root), "--version", "1.0.0",
                                  "--version-code", "10000", "--apk", "apk/LiteFlix-TV-v1.0.0.apk",
                                  "--notes", "x", "--branch", "main", "--qa", "docs/qa/v1.0.0.md"],
                                 capture_output=True, text=True)
            self.assertNotEqual(0, bad.returncode)
            self.assertEqual(before, (root / "latest.json").read_bytes())


if __name__ == "__main__":
    unittest.main()
