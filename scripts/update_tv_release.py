#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Write LiteFlix TV release metadata on main.

Usage:
  python scripts/update_tv_release.py --root . --version 0.1.0 --version-code 100 \
      --apk apk/LiteFlix-TV-v0.1.0.apk --notes "..." --branch v0.1.0 \
      --qa docs/qa/v0.1.0.md

The APK file must already exist under root. This script only updates
latest.json and versions.json; it never handles keystores or secrets.
"""
import argparse
import json
import re
from datetime import datetime, timezone
from pathlib import Path

OWNER = "Enoseboy"
REPO = "liteflix-tv"


def parse_args():
    parser = argparse.ArgumentParser(description="Update LiteFlix TV release metadata")
    parser.add_argument("--root", default=".")
    parser.add_argument("--version", required=True)
    parser.add_argument("--version-code", required=True, type=int)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--notes", required=True)
    parser.add_argument("--branch", required=True)
    parser.add_argument("--qa", required=True)
    return parser.parse_args()


def semver_key(version):
    return tuple(int(part) for part in version.split("."))


def main():
    args = parse_args()
    root = Path(args.root).resolve()
    version = args.version.strip()
    if not re.fullmatch(r"\d+\.\d+\.\d+", version):
        raise SystemExit(f"invalid version: {version!r} (expected x.y.z)")
    if args.version_code <= 0:
        raise SystemExit("version-code must be positive")
    if not re.fullmatch(r"v\d+\.\d+\.\d+", args.branch.strip()):
        raise SystemExit(f"invalid version branch: {args.branch!r}")
    if not args.qa.strip() or ".." in Path(args.qa).parts:
        raise SystemExit(f"invalid qa path: {args.qa!r}")

    apk_rel = args.apk.replace("\\", "/").lstrip("/")
    if not apk_rel.startswith("apk/") or ".." in Path(apk_rel).parts:
        raise SystemExit(f"apk must be under apk/: {apk_rel!r}")
    apk_path = (root / apk_rel).resolve()
    try:
        apk_path.relative_to(root)
    except ValueError:
        raise SystemExit("apk path escapes repository root")
    if not apk_path.is_file():
        raise SystemExit(f"apk file not found: {apk_rel}")
    size = apk_path.stat().st_size
    if size <= 0:
        raise SystemExit("apk file is empty")

    updated = datetime.now(timezone.utc).strftime("%Y-%m-%d")
    notes = " ".join(args.notes.split()).strip()
    if not notes:
        notes = f"LiteFlix TV v{version}"

    latest = {
        "version": version,
        "versionCode": args.version_code,
        "size": size,
        "url": f"https://raw.githubusercontent.com/{OWNER}/{REPO}/main/{apk_rel}",
        "notes": notes,
        "updated": updated,
        "branch": args.branch.strip(),
    }
    (root / "latest.json").write_text(
        json.dumps(latest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    versions_path = root / "versions.json"
    entries = []
    if versions_path.is_file():
        try:
            data = json.loads(versions_path.read_text(encoding="utf-8"))
        except ValueError as exc:
            raise SystemExit(f"invalid versions.json: {exc}")
        raw = data.get("versions", []) if isinstance(data, dict) else data
        if isinstance(raw, list):
            entries = [
                item for item in raw
                if isinstance(item, dict)
                and isinstance(item.get("version"), str)
                and re.fullmatch(r"\d+\.\d+\.\d+", item["version"])
            ]
    entries = [item for item in entries if item["version"] != version]
    entries.append({
        "version": version,
        "versionCode": args.version_code,
        "branch": args.branch.strip(),
        "date": updated,
        "status": "released",
        "apk": apk_rel,
        "size": size,
        "qa": args.qa.strip(),
    })
    entries.sort(key=lambda item: semver_key(item["version"]), reverse=True)
    versions_path.write_text(
        json.dumps({"versions": entries}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"updated metadata: version={version} versionCode={args.version_code} size={size} branch={args.branch}")


if __name__ == "__main__":
    main()
