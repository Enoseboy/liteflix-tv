import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
from check_b27_tv_target import probe, registered


def fixture(rows, **props):
    calls = []
    def run(args):
        calls.append(args)
        if args == ["devices"]:
            return "List of devices attached\n" + rows
        if args[0:3] != ["-s", "target", "shell"]:
            raise AssertionError("Access to a non-target device")
        return props.get(args[-1], "")
    return run, calls


class TvTargetTest(unittest.TestCase):
    def test_no_target_never_probes_even_one_device(self):
        for rows in ["", "phone\tdevice", "phone\tdevice\ntarget\tdevice"]:
            run, calls = fixture(rows)
            result = probe(run)
            self.assertEqual(calls, [["devices"]])
            self.assertEqual(result["state"], "no_target_selected")
            self.assertFalse(result["device_tested"])

    def test_missing_offline_or_unauthorized(self):
        for rows, state in [("phone\tdevice", "target_not_registered"), ("target\toffline", "target_not_ready"),
                            ("target\tunauthorized", "target_not_ready")]:
            run, calls = fixture(rows)
            self.assertEqual(probe(run, "target")["state"], state)
            self.assertEqual(calls, [["devices"]])

    def test_leanback_alone_rejected(self):
        run, calls = fixture("target\tdevice", features="feature:android.software.leanback")
        self.assertEqual(probe(run, "target")["state"], "not_identified_as_tv")

    def test_only_named_tv_gets_readonly_commands(self):
        run, calls = fixture("phone\tdevice\ntarget\tdevice", features="feature:android.hardware.type.television")
        result = probe(run, "target")
        self.assertTrue(result["eligible_for_manual_tv_check"])
        self.assertFalse(result["device_tested"])
        self.assertTrue(all(c[3] in ("getprop", "pm") for c in calls[1:]))
        self.assertNotIn("phone", str(result))

    def test_tv_characteristic_and_qemu(self):
        run, _ = fixture("target\tdevice", **{"ro.build.characteristics":"default,tv"})
        self.assertTrue(probe(run, "target")["eligible_for_manual_tv_check"])
        for k in ("ro.kernel.qemu", "ro.boot.qemu"):
            run, _ = fixture("target\tdevice", **{"ro.build.characteristics":"tv", k:"1"})
            self.assertEqual(probe(run, "target")["state"], "emulator_only")
        run, calls = fixture("emulator-5554\tdevice")
        self.assertEqual(probe(run, "emulator-5554")["state"], "emulator_only")
        self.assertEqual(calls, [["devices"]])

    def test_invalid_inventory(self):
        for text in ["error: cannot connect", "List of devices attached\ntarget\tdevice\ntarget\toffline"]:
            with self.assertRaises(ValueError):
                registered(text)
