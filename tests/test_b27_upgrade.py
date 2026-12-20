import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import check_b27_upgrade as g


class UpgradeGateTest(unittest.TestCase):
    def setUp(self):
        self.old = dict(identity=g.PACKAGE, signer="a"*64, sha256="1"*64, ui_sha256=g.BEFORE)
        self.new = dict(identity=g.PACKAGE, signer="a"*64, sha256="2"*64, ui_sha256=g.AFTER)
        self.sig = ("Verified using v1 scheme (JAR signing): true\n"
                    "Verified using v2 scheme (APK Signature Scheme v2): true\n"
                    "Number of signers: 1\nSigner #1 certificate SHA-256 digest: " + "A"*64 + "\n")

    def test_pair(self):
        ok = g.compare(self.old, self.new, "1"*64)
        self.assertFalse(ok["device_tested"])
        self.assertFalse(ok["full_source_reproducibility_proven"])

    def test_reject_wrong_receipt(self):
        with self.assertRaisesRegex(ValueError, "trusted original"):
            g.compare(self.old, self.new, "3"*64)

    def test_reject_wrong_package_or_version(self):
        for identity in [("app.liteflix.tv", "10000", "1.0.0-debug"),
                         (g.PACKAGE[0], "9999", g.PACKAGE[2]), (g.PACKAGE[0], "10000", "other")]:
            with self.subTest(identity=identity), self.assertRaisesRegex(ValueError, "package/version"):
                g.compare(self.old, dict(self.new, identity=identity), "1"*64)

    def test_reject_wrong_signer(self):
        with self.assertRaisesRegex(ValueError, "same signer"):
            g.compare(self.old, dict(self.new, signer="b"*64), "1"*64)

    def test_reject_stale_candidate_or_unknown_baseline(self):
        for old, new in [(self.old, dict(self.new, ui_sha256=g.BEFORE)),
                         (dict(self.old, ui_sha256=g.AFTER), self.new)]:
            with self.subTest(old=old["ui_sha256"]), self.assertRaisesRegex(ValueError, "UI"):
                g.compare(old, new, "1"*64)

    def test_b27_asset_pin_is_historical_only(self):
        # BEFORE/AFTER verify the already delivered B27 pair (05217bf). Later
        # iterations intentionally change tv-home.js, so repository bytes are
        # no longer pinned to the historical B27 corrected candidate.
        self.assertRegex(g.BEFORE, "^[0-9a-f]{64}$")
        self.assertRegex(g.AFTER, "^[0-9a-f]{64}$")
        self.assertNotEqual(g.BEFORE, g.AFTER)

    def test_parse_tool_output(self):
        self.assertEqual(g.parse_signing(self.sig), "a"*64)
        self.assertEqual(g.parse_badging("package: name='app.liteflix.tv.debug' versionCode='10000' versionName='1.0.0-debug' platformBuildVersionName='16'\n"), g.PACKAGE)

    def test_reject_bad_sig_report(self):
        for bad in [self.sig.replace("signers: 1", "signers: 2"), self.sig.replace(": true", ": false", 1),
                    self.sig.replace("A"*64, "bad"), ""]:
            with self.subTest(bad=bad[:20]), self.assertRaises(ValueError):
                g.parse_signing(bad)
