#!/usr/bin/env python3
"""Read-only TV contract check. Mobile counts are shared catalog, not TV verification."""
import argparse
import json
import pathlib
import re


def load(path):
    return json.loads(pathlib.Path(path).read_text(encoding="utf-8"))


def summarize(sources, live, tv_evidence=None):
    sites, channels = sources["sites"], live["channels"]
    ids = set()
    for s in sites:
        if not re.fullmatch(r"[a-z0-9._-]+", s["id"]) or s["id"] in ids or not s["api"].startswith("https://") or not isinstance(s.get("on"),bool):
            raise ValueError("invalid or duplicate CMS site")
        ids.add(s["id"])
    for c in channels:
        if not isinstance(c["name"],str) or not isinstance(c["group"],str):
            raise ValueError("invalid channel")
        if not c.get("url") and not c.get("page"):
            raise ValueError("missing channel route")
        if c.get("url") and not c["url"].startswith(("http://","https://")):
            raise ValueError("invalid channel route")
        if c.get("page") and not c["page"].startswith("https://"):
            raise ValueError("invalid page")
    direct = {c["url"] for c in channels if c.get("url","").startswith("https://")}
    http_only = {c["url"] for c in channels if c.get("url","").startswith("http://")}
    result = {"shared_catalog_only": True, "shared_sites": len(sites),
              "tv_eligible_sites": min(12,sum(s["on"] for s in sites)),
              "shared_channels_by_name": len({c["name"] for c in channels}),
              "tv_https_direct_unique": len(direct), "http_compatibility_pending":len(http_only),
              "official_page_only":sum(bool(c.get("page")) and not c.get("url") for c in channels),
              "tv_verified_device_sessions":None,"tv_verified_unique_routes":None,
              "tv_verified_4k_routes":None}
    if tv_evidence is not None:
        # Evidence is explicit manual QA with device record; do not inherit phone/CI results.
        sessions = [e for e in tv_evidence["sessions"] if e.get("platform")=="tv" and e.get("device") and
                    e.get("recorded_at") and e.get("evidence_ref") and e.get("success") is True and
                    e.get("route") in direct and e.get("playback_seconds",0)>=60]
        result["tv_verified_device_sessions"]=len(sessions)
        result["tv_verified_unique_routes"]=len({e["route"] for e in sessions})
        result["tv_verified_4k_routes"]=len({e["route"] for e in sessions if e.get("width",0)>=3840 and e.get("height",0)>=2160})
    return result


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--sources",required=True)
    p.add_argument("--live",required=True)
    p.add_argument("--tv-evidence")
    a=p.parse_args()
    print(json.dumps(summarize(load(a.sources),load(a.live),load(a.tv_evidence) if a.tv_evidence else None),ensure_ascii=False,indent=2))


if __name__=="__main__":
    main()
