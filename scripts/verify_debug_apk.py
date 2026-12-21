#!/usr/bin/env python3
"""Read-only Debug checks. Does not connect to an Android device or use a production key."""
import argparse, hashlib, json, os, re, struct, subprocess
from pathlib import Path
import xml.etree.ElementTree as ET
from zipfile import ZipFile, ZIP_STORED

def check(value, label):
    if not value:
        raise SystemExit("FAILED: "+label)

def run(command):
    return subprocess.run(command,check=True,capture_output=True,text=True,encoding="utf-8",errors="replace").stdout

def inspect(root,bt):
    apk=root/"app/build/outputs/apk/debug/app-debug.apk"
    app_id="app.liteflix.tv.debug"
    app_namespace="app.liteflix.tv"
    permission="android.permission.INTERNET"
    windows=os.name=="nt"
    aapt2=bt/("aapt2.exe" if windows else "aapt2")
    signer=bt/("apksigner.bat" if windows else "apksigner")
    badging=run([str(aapt2),"dump","badging",str(apk)])
    check("package: name='%s' versionCode='10000' versionName='1.0.0-debug'"%app_id in badging,"package / version")
    check("minSdkVersion:'23'" in badging and "targetSdkVersion:'34'" in badging,"sdk")
    check(re.findall(r"(?m)^uses-permission[^:]*: name='([^']+)'",badging)==[permission],"APK permissions")
    launcher=next((x for x in badging.splitlines() if x.startswith("leanback-launchable-activity:")),"")
    check(bool(launcher),"Leanback launcher present")
    banner=re.search(r"banner='([^']+)'",launcher)
    check(banner is not None,"Leanback activity lacks a banner")
    verified=run([str(signer),"verify","--verbose","--print-certs",str(apk)])
    check("Number of signers: 1" in verified,"signer count")
    for scheme in ["v1","v2"]:
        check(re.search("Verified using "+scheme+r" scheme [^\n]+: true",verified),"signature "+scheme)
    cert=re.search("Signer #1 certificate SHA-256 digest: ([a-f0-9]{64})",verified)
    check(cert is not None,"certificate digest")
    manifest=root/"app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml"
    m=ET.parse(manifest).getroot()
    ns="{http://schemas.android.com/apk/res/android}"
    check(m.get("package")==app_id,"merged manifest package")
    check([p.get(ns+"name") for p in m if p.tag.startswith("uses-permission")]==[permission],"merged permissions")
    features={f.get(ns+"name"):f.get(ns+"required") for f in m.findall("uses-feature")}
    check(features.get('android.hardware.touchscreen')=="false","touchscreen must be optional")
    a=m.find("application")
    check(a is not None and a.get(ns+"debuggable")=="true","only debug builds may pass this audit")
    check(a.get(ns+"allowBackup")=="false" and a.get(ns+"usesCleartextTraffic")=="false","backup and cleartext")
    check({x.get(ns+"name"):x.get(ns+"exported") for x in a.findall("activity")}==
          {app_namespace+".MainActivity":"true",app_namespace+".PlayerActivity":"false",
           app_namespace+".OfficialPageActivity":"false",app_namespace+".NetworkPlayerActivity":"false",
           app_namespace+".SintelDiagnosticActivity":"false",
           app_namespace+".TvQaLauncherActivity":"true"},"activity boundaries")
    sintel=[x for x in a.findall("activity")
            if x.get(ns+"name")==app_namespace+".SintelDiagnosticActivity"]
    check(len(sintel)==1 and sintel[0].find("intent-filter") is None,"Sintel must be private")
    home=next(x for x in a.findall("activity") if x.get(ns+"name")==app_namespace+".MainActivity")
    check({e.get(ns+"name") for e in home.findall("intent-filter/category")}==
          {"android.intent.category.LAUNCHER", "android.intent.category.LEANBACK_LAUNCHER"},
          "default launchers unchanged")
    qa=[x for x in a.findall("activity") if x.get(ns+"name")==app_namespace+".TvQaLauncherActivity"]
    check(len(qa)==1 and [[(e.tag,e.get(ns+"name")) for e in f]
          for f in qa[0].findall("intent-filter")]==[[("action","android.intent.action.MAIN"),
          ("category","android.intent.category.LEANBACK_LAUNCHER")]],"QA tile must be Leanback only")
    check(not any(x.tag in ("activity-alias","service","provider","receiver") for x in a),"unexpected exported surfaces")
    with ZipFile(apk) as z:
        check(z.testzip() is None,"APK integrity")
        png=z.read(banner.group(1))
        check(png[:8]==b"\x89PNG\r\n\x1a\n" and struct.unpack(">II",png[16:24])==(320,180),"320x180 TV banner")
        assets={p for p in z.namelist() if p.startswith("assets/") and not p.endswith("/")}
        files={str(p.relative_to(root/"app/src"/s)).replace("\\","/"):p for s in ("main","debug")
               for p in (root/"app/src"/s/"assets").rglob("*") if p.is_file()}
        check(set(files)==assets,"no hidden or missing asset files")
        for path,p in files.items():
            check(z.read(path)==p.read_bytes(),"source mismatch "+path)
            if path.endswith((".ts",".m3u8",".vtt",".mp4")):
                check(z.getinfo(path).compress_type==ZIP_STORED,"compressed media "+path)
        media=z.read("assets/signal/main.m3u8").decode("ascii").splitlines()
        check([x for x in media if x and not x.startswith("#")]==["part%02d.ts"%n for n in range(12)],"HLS segments")
        check("#EXT-X-ENDLIST" in media and not any("URI=" in x for x in media),"no external HLS reference")
        check(not any(p.endswith((".json",".keystore",".pem",".jks",".p12")) for p in files),"data or secret bundled")
    tests={}
    for xml in sorted((root/"app/build/test-results/testDebugUnitTest").glob("TEST-*.xml")):
        info=ET.parse(xml).getroot()
        check(all(int(info.get(k,"0"))==0 for k in ("errors","failures","skipped")),xml.name)
        tests[info.get("name")]=int(info.get("tests"))
    check(len(tests)>=4 and sum(tests.values())>=41,"run :app:testDebugUnitTest first")
    lint=ET.parse(root/"app/build/reports/lint-results-debug.xml").getroot().findall("issue")
    check(not any(i.get("severity") in ("Error","Fatal") for i in lint),"lint")
    return dict(schema=1,variant="debug",package=app_id,versionCode=10000,versionName="1.0.0-debug",
        minSdk=23,targetSdk=34,bytes=apk.stat().st_size,sha256=hashlib.sha256(apk.read_bytes()).hexdigest(),
        signatureSchemes=["v1","v2"],debugCertSha256=cert.group(1),permissions=[permission],tvBanner=[320,180],
        assetsCompared=len(files),unitTests=tests,lintErrors=0,lintWarnings=[i.get("id")for i in lint if i.get("severity")=="Warning"],
        runtimeTest=False,productionSignature=False,onlinePlaybackTest=False)
if __name__=="__main__":
    p=argparse.ArgumentParser()
    sdk=os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or ""
    p.add_argument("--build-tools",type=Path,default=Path(sdk)/"build-tools/36.0.0")
    args=p.parse_args()
    print(json.dumps(inspect(Path(__file__).resolve().parents[1],args.build_tools),ensure_ascii=False,indent=2))
