"""Offline B27 QA gate: compare a trusted old APK with an updated candidate. No device, build or key access."""
import argparse
import hashlib
import json
import os
import re
import subprocess
from pathlib import Path
from zipfile import ZipFile

PACKAGE = ("app.liteflix.tv.debug", "10000", "1.0.0-debug")
SOURCE = "05217bf8054792b765e2d1bb33d8269e9c3d1ddd"
ASSET = "assets/tv-home.js"
BEFORE = "a54de555a83311b0ac64ce0adbcec63d287ac6d6f430ac9fbf7facd40f346f4a"
AFTER = "ce3943c7dd807e2ae1429c68d27878c4bdc817c2f149a517c7cc5acb40df1d53"


def need(condition, why):
    if not condition:
        raise ValueError(why)


def parse_badging(text):
    m = re.search(r"(?m)^package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", text)
    need(m, "cannot read APK identity")
    return tuple(m.groups())


def parse_signing(text):
    need(re.search(r"(?m)^Number of signers: 1\s*$", text), "expected exactly one verified signer")
    for scheme in ("v1", "v2"):
        need(re.search(r"(?m)^Verified using " + scheme + r" scheme [^\n]+: true\s*$", text),
             "expected verified " + scheme + " signature")
    certs = re.findall(r"(?mi)^Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})\s*$", text)
    need(len(certs) == 1, "ambiguous or missing signing certificate")
    return certs[0].lower()


def inspect(path, build_tools):
    suffix = ".exe" if os.name == "nt" else ""
    aapt = build_tools / ("aapt2" + suffix)
    sign = build_tools / ("apksigner.bat" if os.name == "nt" else "apksigner")
    def run(*args):
        return subprocess.run([str(a) for a in args], check=True, capture_output=True,
                              text=True, encoding="utf-8", errors="replace").stdout
    identity = parse_badging(run(aapt, "dump", "badging", path))
    cert = parse_signing(run(sign, "verify", "--verbose", "--print-certs", path))
    with ZipFile(path) as z:
        need(z.namelist().count(ASSET) == 1, "missing/duplicate " + ASSET)
        asset_sha = hashlib.sha256(z.read(ASSET)).hexdigest()
    with path.open("rb") as f:
        digest = hashlib.sha256()
        for block in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(block)
    return dict(identity=identity, signer=cert, sha256=digest.hexdigest(), ui_sha256=asset_sha)


def compare(old, new, trusted_old_sha256):
    need(re.fullmatch(r"[0-9a-f]{64}", trusted_old_sha256.lower()) and
         old["sha256"] == trusted_old_sha256.lower(), "not the previously trusted original APK bytes")
    need(old["identity"] == new["identity"] == PACKAGE, "debug package/version differs from ordinary B27")
    need(old["signer"] == new["signer"], "not the same signer; do not uninstall or install alongside")
    need(old["ui_sha256"] == BEFORE, "original UI is not the B27 baseline")
    need(new["ui_sha256"] == AFTER, "candidate UI lacks the exact accepted-retry correction")
    return dict(b27_upgrade_identity_and_ui="pass", ui_source_commit=SOURCE, original=old, candidate=new,
                device_tested=False, full_source_reproducibility_proven=False)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--trusted-original-sha256", required=True, help="from the original delivery receipt")
    parser.add_argument("--build-tools", type=Path, required=True)
    args = parser.parse_args()
    try:
        print(json.dumps(compare(inspect(args.original.resolve(), args.build_tools.resolve()),
                                 inspect(args.candidate.resolve(), args.build_tools.resolve()),
                                 args.trusted_original_sha256), indent=2))
    except (ValueError, OSError, subprocess.SubprocessError) as exc:
        raise SystemExit("B27 upgrade check failed: " + str(exc))
