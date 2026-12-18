"""Read-only check for the exact previously delivered B27 TV Android QA archive.

Run: python scripts/verify_received_b27.py old.apk --build-tools PATH [--candidate new.apk]
No ADB, key access, downloads, writes, build, signing, or install. QA/debug build only.
"""
import argparse
import json
import subprocess
from pathlib import Path
from zipfile import BadZipFile
from check_b27_upgrade import BEFORE, PACKAGE, compare, inspect, need

OLD_SHA = "167c785bb25b9a7df0c96b336d2505f145794b0bd1c3e200692039bea866bcaf"
CERT = "3cdb0c213ce736ec416c152a820e59d284eb4f898b0bc962222a694bf38fbf74"
SIZE = 7718113


def pin_original(info, size):
    need(size == SIZE, "not the byte length of the delivered B27 archive")
    need(info["sha256"] == OLD_SHA, "not the SHA-256 of the delivered B27 archive")
    need(info["signer"] == CERT, "not the verified B27 signing certificate")
    need(tuple(info["identity"]) == PACKAGE, "B27 debug package or version mismatch")
    need(info["ui_sha256"] == BEFORE, "original does not contain the B27 baseline UI")
    return {"original_package": "verified", "candidate_package": "not_checked",
            "hardware_acceptance": "not_tested", "original": info, "size": size}


def run(old, build_tools, candidate=None):
    old = old.resolve()
    build_tools = build_tools.resolve()
    verified = pin_original(inspect(old, build_tools), old.stat().st_size)
    if candidate is not None:
        result = compare(verified["original"], inspect(candidate.resolve(), build_tools), OLD_SHA)
        verified.update(candidate_package="identity_and_ui_verified", candidate=result["candidate"])
    return verified


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("original", type=Path)
    p.add_argument("--build-tools", type=Path, required=True)
    p.add_argument("--candidate", type=Path)
    args = p.parse_args()
    try:
        print(json.dumps(run(args.original, args.build_tools, args.candidate), indent=2))
    except (ValueError, OSError, subprocess.SubprocessError, BadZipFile) as exc:
        raise SystemExit(f"B27 receipt check failed: {exc}")
