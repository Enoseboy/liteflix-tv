#!/usr/bin/env python3
"""Check debug-only broadcast assets in this build and (optionally) a real,
already-built production APK. This never creates/signs a release or fetches a stream."""
import argparse, hashlib, json, os, pathlib, re, subprocess, zipfile
ROOT=pathlib.Path(__file__).resolve().parents[1]
MAIN=ROOT/'app/src/main'
DEBUG=ROOT/'app/src/debug'
RELEASE=ROOT/'app/src/release'
EXPECTED={
    "assets/airlab/a00.ts": "10530391d7e4c696edc911bed3a7057e444d5029d396bdc35920595c72f0fb73",
    "assets/airlab/a01.ts": "3fbb4bd2cc1edf1a8a9abf887862645f0aea889ceafaa7009e4137f69d880504",
    "assets/airlab/a02.ts": "a40f37ed85c73243688122a75df6be7820d1b769cb9bb13f9eafcd4f5077901d",
    "assets/airlab/a03.ts": "ad1e1757ea571dd35fbbfa8a7e2f156e6dc5ea0f9fec424972251100db18742c",
    "assets/airlab/a04.ts": "c94baab4916e24370c5b9fb79c1daa8990d19ed150adde25ec2bb44bed24cbeb",
    "assets/airlab/a05.ts": "bd06e3962c0ad9274ae14079e4e328d8eee20953e4dcc39254393b36212eea8a",
    "assets/airlab/b00.ts": "b9064fdf7fbe8972513fa975754a4d7eb76d4026f4f4cb5fe595e61607c6658c",
    "assets/airlab/b01.ts": "a4c58adf6f6b2667b38b20331e897adaf56f16fa83a251519edd7bc8f9c0599a",
    "assets/airlab/b02.ts": "516775e7a4cc339d97abf8d377478fe7e06e61673060f377f8824138b21d5d69",
    "assets/airlab/b03.ts": "1f85bbe02b797d0dee436e89b91fe60983c23d30ea304cf941eca8c3bfe5b821",
    "assets/airlab/b04.ts": "72ac7f0a2758040266747aac640023e0f4e250903480bbdc593161605dc7a827",
    "assets/airlab/b05.ts": "aec893d81b542e0242fbf5770dc4d516326b990e52bfeb5a6381b176ea49252e"
}
ART={
    "assets/art/tide-v1-wide.webp": "689bbdbfc2843f1595c166b805644149c2c34a8f967b14c47b5c08b438a1c657",
    "assets/art/tide-v1-uhd.webp": "5adbd035502b4c2859eef1e6ce1bb60692dbdf3bcb3ef3940cdab6ca60ca68b8",
    "assets/art/tide-v1-cover.webp": "b2db89f9ba258ad3bd6ca9bb8282da09c2eb2f7108d004a1943688374880a5da"
}
FORBIDDEN=('tide-v1','tv:lf-broadcast-lab','双频道切台实验','asset:///airlab/',
           '0eb052d0-fd51-43e6-aa33-ecdbf77a5d40', 'SintelDiagnosticActivity', 'SintelHttpsSource', 'SintelTransport', 'TvQaLauncherActivity', 'TvQaEvidence',
           'Lapp/liteflix/tv/ControlledAssetRead;', 'Lapp/liteflix/tv/AirSession;', 'Lapp/liteflix/tv/AirWindow;',
           'Lapp/liteflix/tv/AirSource;', 'Lapp/liteflix/tv/AirRemote;')
def reject(condition,why):
    if condition:raise ValueError(why)
def sha(data):return hashlib.sha256(data).hexdigest()
def matching(data):
    return {s for s in FORBIDDEN if s.encode() in data or s.encode('utf-16le') in data}
def sources():
    for base in (MAIN,RELEASE):
        for p in base.rglob('*'):
            if not p.is_file():continue
            reject(p.suffix in ('.mp4','.ts','.m3u8','.vtt'),str(p))
            reject(p.relative_to(base).as_posix().startswith("assets/art/"),"development art must not ship")
            reject(bool(matching(p.read_bytes())),str(p))
    stub=(RELEASE/'java/app/liteflix/tv/BundledSamples.java').read_text()
    reject(not re.search(r'boolean lab\([^)]*\)\s*\{\s*return false;\s*\}',stub),'release gate')
    reject(not re.search(r'void augment\([^)]*\)\s*\{\s*\}',stub),'release DTO')
    reject('new RecoveryMenu.Sample[0]' not in stub,'release recovery')
    files={p.relative_to(DEBUG).as_posix():sha(p.read_bytes()) for p in (DEBUG/'assets/airlab').glob('*') if p.is_file()}
    reject(files!=EXPECTED,'unexpected/missing test media or wrong digest')
    art={p.relative_to(DEBUG).as_posix():sha(p.read_bytes()) for p in (DEBUG/'assets/art').rglob('*') if p.is_file()}
    reject(art!=ART,'unexpected/missing test art or wrong digest')
    reject(not re.search(r'String artworkAsset\([^)]*\)\s*\{\s*return null;\s*\}',stub),'release art gate')
def verify(apk,debug):
    aapt=pathlib.Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])/'build-tools/36.0.0/aapt'
    text=subprocess.check_output([aapt,'dump','badging',apk],text=True)
    pkg='app.liteflix.tv'+('.debug' if debug else '')
    reject(("package: name='%s'"%pkg) not in text or ('application-debuggable' in text)!=debug,'wrong variant')
    with zipfile.ZipFile(apk) as z:
        names=z.namelist()
        reject(z.testzip() is not None or len(set(names))!=len(names),'invalid APK')
        media=[k for k in names if k.startswith('assets/') and k.endswith(('.mp4','.ts','.m3u8','.vtt'))]
        assets={k:sha(z.read(k)) for k in names if k.startswith('assets/airlab/')}
        art={k:sha(z.read(k)) for k in names if k.startswith('assets/art/')}
        reject(art!=(ART if debug else {}),'wrong artwork inventory')
        markers=set()
        for name in names:
            if name.endswith(('.dex','.js','.htm','.html','.arsc','.json')):
                markers.update(matching(z.read(name)))
        if debug:
            reject(assets!=EXPECTED or set(FORBIDDEN)-markers,'incorrect debug pool or missing lab gate')
        else:
            reject(bool(media or assets or markers),'test assets or lab entry in production')
    return dict(package=pkg,sha256=sha(apk.read_bytes()),bundledMedia=len(media),airSegments=len(assets),
                markers=len(markers),artFiles=len(art),artBytes=sum((DEBUG/n).stat().st_size for n in art),labBytes=sum((DEBUG/n).stat().st_size for n in assets))
if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('--release',type=pathlib.Path,help='optional existing approved release APK; no release task is run')
    a=p.parse_args()
    sources()
    debug=verify(ROOT/'app/build/outputs/apk/debug/app-debug.apk',True)
    release=verify(a.release,False) if a.release else None
    print(json.dumps(dict(debug=debug,releaseSources='isolated',releaseApk=release,assetHashes=EXPECTED,artHashes=ART)))
