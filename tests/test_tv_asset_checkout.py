"""Fresh Git checkouts must preserve APK text asset bytes under both common EOL modes."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]


class TvAssetCheckout(unittest.TestCase):
    def roundtrip(self, autocrlf):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            def git(*args):
                return subprocess.run(["git", "-c", f"core.autocrlf={autocrlf}", *args],
                                      cwd=root, check=True, capture_output=True)
            git("init", "-q")
            attrs = ROOT / ".gitattributes"
            if attrs.exists():
                (root / ".gitattributes").write_bytes(attrs.read_bytes())
            expect = {}
            for file, contents in {
                "tv-home.js": b"(function() {\n  return 1;\n})();\n",
                "tv-home.css": b".selected {\n  display: block;\n}\n",
                "index.html": b"<html>\n<body></body>\n</html>\n",
                "still.png": b"\x89PNG\r\n\x1a\n\0\x00\r\n",
            }.items():
                path = Path("app/src/main/assets") / file
                (root / path).parent.mkdir(parents=True, exist_ok=True)
                (root / path).write_bytes(contents)
                expect[path] = contents
            git("add", ".")
            git("checkout-index", "--all", "--prefix=verify/")
            for path, contents in expect.items():
                with self.subTest(path=str(path), autocrlf=autocrlf):
                    self.assertEqual((root / "verify" / path).read_bytes(), contents)

    def test_windows_style_checkout(self):
        self.roundtrip("true")

    def test_unix_style_checkout(self):
        self.roundtrip("false")


if __name__ == "__main__":
    unittest.main()
