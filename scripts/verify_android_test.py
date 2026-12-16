#!/usr/bin/env python3
"""Inspect the companion instrumentation package, never install or contact a device."""
import argparse
import hashlib
import json
import os
import re
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZipFile

from verify_debug_apk import check, inspect, run


def apk_contains(apk, marker):
    with ZipFile(apk) as z:
        check(z.testzip() is None, "corrupt package")
        return any(marker in z.read(p) for p in z.namelist() if re.fullmatch(r"classes[0-9]*\.dex", p))


def verify(root, build_tools):
    debug = inspect(root, build_tools)
    outputs = root / "app/build/outputs/apk"
    apk = outputs / "debug/app-debug.apk"
    test = outputs / "androidTest/debug/app-debug-androidTest.apk"
    marker = b"Lapp/liteflix/tv/SmokeRunner;"
    runner = "app.liteflix.tv.SmokeRunner"
    check(not apk_contains(apk, marker), "runner must not be embedded in target APK")
    check(apk_contains(test, marker), "test APK lacks SmokeRunner")
    for private in (b"Lapp/liteflix/tv/HistoryExitProbe;",b"lf-signal-b-paused",
                    b"no-external-stop",b"Lapp/liteflix/tv/PresentationProbe;",b"samePresentationPlayer"):
        check(not apk_contains(apk,private) and apk_contains(test,private),
              "exit observer must occur in the separate test package only")
    tree = ET.parse(root / "app/build/intermediates/packaged_manifests/debugAndroidTest"
                    / "processDebugAndroidTestManifest/AndroidManifest.xml").getroot()
    check(tree.get("package") == "app.liteflix.tv.debug.test", "companion package")
    check(not any(x.tag.startswith("uses-permission") or x.tag in
                  ("activity", "activity-alias", "service", "receiver", "provider")
                  for x in tree.iter()), "companion must not request permissions or expose components")
    ns = "{http://schemas.android.com/apk/res/android}"
    parts = tree.findall("instrumentation")
    check(len(parts) == 1 and parts[0].get(ns + "name") == runner and
          parts[0].get(ns + "targetPackage") == debug["package"], "debug target only")
    aapt = build_tools / ("aapt2.exe" if os.name == "nt" else "aapt2")
    audit = run([str(aapt), "dump", "xmltree", "--file", "AndroidManifest.xml", str(test)])
    check('package="app.liteflix.tv.debug.test"' in audit and
          '"app.liteflix.tv.debug"' in audit and '"' + runner + '"' in audit and
          len(re.findall(r"E: instrumentation\b", audit)) == 1 and
          not re.search(r"E: (?:uses-permission|activity|service|provider|receiver)", audit),
          "companion manifest in APK")
    app_audit = run([str(aapt), "dump", "xmltree", "--file", "AndroidManifest.xml", str(apk)])
    check("E: instrumentation" not in app_audit, "target has instrumentation")
    signer = build_tools / ("apksigner.bat" if os.name == "nt" else "apksigner")
    cert = run([str(signer), "verify", "--verbose", "--print-certs", str(test)])
    check("Number of signers: 1" in cert and
          "Signer #1 certificate SHA-256 digest: " + debug["debugCertSha256"] in cert,
          "test and target must be signed by the same debug certificate")
    return {"schema": 1, "target": debug["package"], "targetSha256": debug["sha256"],
            "runner": runner, "runnerSha256": hashlib.sha256(test.read_bytes()).hexdigest(),
            "companionPermissions": [], "holdMarkerTestOnly": True, "presentationTestOnly": True,
             "embeddedInTarget": False, "runtimeVerified": False}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or ""
    parser.add_argument("--build-tools", type=Path, default=Path(sdk) / "build-tools/36.0.0")
    print(json.dumps(verify(Path(__file__).resolve().parents[1], parser.parse_args().build_tools),
                     indent=2))
