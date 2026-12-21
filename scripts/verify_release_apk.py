#!/usr/bin/env python3
"""Read-only static checks for a locally built release APK. Never signs, installs or publishes."""
import argparse
import hashlib
import json
import os
import re
import struct
import subprocess
from pathlib import Path
from zipfile import ZipFile

FORBIDDEN_MARKERS = (b"tv:lf-local-signal", b"signal/main.m3u8", b"fixture-island", b"airlab/",
                     b"movie:lf-official-sintel", b"SintelRange", b"SintelDiagnosticActivity",
                     b"TvQaLauncherActivity", b"AirSession")


def check(condition, message):
    if not condition:
        raise SystemExit("FAILED: " + message)


def run(command):
    return subprocess.run(command, check=True, capture_output=True, text=True,
                          encoding="utf-8", errors="replace").stdout


def inspect(apk, build_tools):
    windows = os.name == "nt"
    aapt = build_tools / ("aapt2.exe" if windows else "aapt2")
    signer = build_tools / ("apksigner.bat" if windows else "apksigner")
    badging = run([str(aapt), "dump", "badging", str(apk)])
    check("package: name='app.liteflix.tv' versionCode='10000' versionName='1.0.0'" in badging,
          "release package/version")
    check("minSdkVersion:'23'" in badging and "targetSdkVersion:'34'" in badging, "sdk bounds")
    check(re.findall(r"(?m)^uses-permission[^:]*: name='([^']+)'", badging) == ["android.permission.INTERNET"],
          "only INTERNET permission")
    check("application-label:'LiteFlix TV'" in badging, "app label")
    check("application-debuggable" not in badging, "release must not be debuggable")
    launch = next((x for x in badging.splitlines() if x.startswith("leanback-launchable-activity:")), "")
    check(bool(launch) and "MainActivity" in launch, "Leanback launcher")
    verified = run([str(signer), "verify", "--verbose", "--print-certs", str(apk)])
    check("Number of signers: 1" in verified, "single signer")
    for scheme in ("v1", "v2"):
        check(re.search("Verified using " + scheme + r" scheme [^\n]+: true", verified), "signature " + scheme)
    cert = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})", verified)
    check(cert is not None, "certificate digest")
    with ZipFile(apk) as z:
        check(z.testzip() is None, "apk integrity")
        names = z.namelist()
        check(len(names) == len(set(names)), "duplicate zip entries")
        assets = sorted(n for n in names if n.startswith("assets/") and not n.endswith("/"))
        ui_assets = sorted(n for n in assets if not n.startswith("assets/dexopt/"))
        expected = sorted(["assets/index.html", "assets/tv-home.css", "assets/tv-home.js",
                           "assets/tv-model.js", "assets/tv-nav.js"])
        check(ui_assets == expected, "release assets are only local TV UI")
        check(not any(re.search(r"(?i)(signal/|fixture-island|airlab|art/|tv-local-player|qa-catalog)", n) for n in names),
              "no debug media or QA assets")
        for name in names:
            if name.endswith((".dex", ".arsc")) or name.startswith("assets/"):
                data = z.read(name)
                for marker in FORBIDDEN_MARKERS:
                    check(marker not in data, "forbidden debug marker " + marker.decode())
    return {"package": "app.liteflix.tv", "version": "1.0.0", "versionCode": 10000,
            "minSdk": 23, "targetSdk": 34, "permissions": ["android.permission.INTERNET"],
            "assets": assets, "bytes": apk.stat().st_size,
            "sha256": hashlib.sha256(apk.read_bytes()).hexdigest(),
            "signerSha256": cert.group(1), "signedSchemes": ["v1", "v2"],
            "releaseCertApproved": False, "runtimeTested": False}


if __name__ == "__main__":
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or ""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--build-tools", type=Path, default=Path(sdk) / "build-tools/36.0.0")
    args = parser.parse_args()
    print(json.dumps(inspect(args.apk.resolve(), args.build_tools.resolve()), ensure_ascii=False, indent=2))
