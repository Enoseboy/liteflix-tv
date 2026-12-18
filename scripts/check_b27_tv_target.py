"""Read-only USB/network-ADB registration check. Never connects, pairs, installs or starts an app."""
import argparse
import json
import subprocess
import sys


def registered(text):
    result = {}
    heading = False
    for raw in text.splitlines():
        if raw.strip() == "List of devices attached":
            heading = True
            continue
        if heading:
            bits = raw.split()
            if len(bits) >= 2 and bits[1] in ("device", "offline", "unauthorized", "recovery", "sideload", "bootloader", "no"):
                if bits[0] in result:
                    raise ValueError("Ambiguous ADB device list")
                result[bits[0]] = bits[1]
    if not heading:
        raise ValueError("Could not read ADB device list")
    return result


def probe(run, target=None):
    devices = registered(run(["devices"]))
    answer = {"registered": len(devices), "online": sum(x == "device" for x in devices.values()),
              "device_tested": False, "eligible_for_manual_tv_check": False}
    def finish(state):
        return dict(answer, state=state)
    if not target:
        return finish("no_target_selected")
    if target not in devices:
        return finish("target_not_registered")
    if devices[target] != "device":
        return finish("target_not_ready")
    if target.startswith("emulator-"):
        return finish("emulator_only")
    def read(*args):
        return run(["-s", target, "shell", *args]).strip()
    characteristics = read("getprop", "ro.build.characteristics")
    features = set(read("pm", "list", "features").splitlines())
    # Leanback alone is not proof of a TV; some other devices advertise compatible UI.
    if "tv" not in [x.strip() for x in characteristics.split(",")] and "feature:android.hardware.type.television" not in features:
        return finish("not_identified_as_tv")
    for key in ("ro.kernel.qemu", "ro.boot.qemu"):
        if read("getprop", key) == "1":
            return finish("emulator_only")
    answer["eligible_for_manual_tv_check"] = True
    return finish("designated_target_reports_tv")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", help="Previously identified TV only; omit for server-side counts, never auto-select")
    args = parser.parse_args(argv)
    def run(tokens):
        return subprocess.run([args.adb, *tokens], check=True, capture_output=True, timeout=12,
                              encoding="utf-8", errors="replace").stdout
    try:
        answer = probe(run, args.serial)
    except (OSError, ValueError, subprocess.SubprocessError):
        print(json.dumps({"state": "adb_read_failed", "device_tested": False}))
        return 2
    print(json.dumps(answer, sort_keys=True))
    return 0 if not args.serial or answer["eligible_for_manual_tv_check"] else 1


if __name__ == "__main__":
    sys.exit(main())
