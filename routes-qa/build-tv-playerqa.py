from pathlib import Path
import base64, hashlib, os, secrets, shutil, subprocess, tempfile, zipfile
from xml.etree import ElementTree as ET

root=Path(__file__).resolve().parent
source=root/'app/assets'
tc=Path(os.environ.get('TV_QA_TOOLCHAIN',root.parent/'a2-toolchain'))
jdk=tc/'jdk/usr/lib/jvm/java-21-openjdk-amd64'
bt=tc/'sdk-tools/android-16'
jar=tc/'sdk-platform/android-36/android.jar'
out=root/'deliverables/LiteFlix-TV-Routes-v0.7.0-QA.apk'
out.parent.mkdir(exist_ok=True)
if out.exists(): raise SystemExit('output exists, preserve prior version')
env={**os.environ,'JAVA_HOME':str(jdk),'PATH':str(jdk/'bin')+':'+os.environ['PATH']}
def run(*args,**kwargs): return subprocess.run([str(x) for x in args],check=True,env=env,**kwargs)
def sha(b): return hashlib.sha256(b).hexdigest()
def web_page():
    text=(source/'index.html').read_text(encoding='utf8')
    styles=(source/'tv-home.css').read_text(encoding='utf8')
    text=text.replace('<link rel="stylesheet" href="tv-home.css">','<style>\n'+styles+'\n</style>')
    hashes=[]
    for n in ('tv-nav.js','qa-catalog.js','playback-progress.js','tv-library-state.js','tv-routes.js','tv-local-player.js','tv-home.js'):
        run('node','--check',source/n)
        js='\n'+(source/n).read_text(encoding='utf8')+'\n'
        assert '</script' not in js.lower()
        hashes.append("'sha256-"+base64.b64encode(hashlib.sha256(js.encode()).digest()).decode()+"'")
        old=f'<script src="{n}"></script>'
        assert text.count(old)==1
        text=text.replace(old,'<script>'+js+'</script>')
    current=next(line for line in text.splitlines() if 'Content-Security-Policy' in line)
    policy="default-src 'none'; script-src "+" ".join(hashes)+"; style-src 'unsafe-inline'; img-src 'none'; connect-src 'none'; media-src file:; object-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'"
    text=text.replace(current,'<meta http-equiv="Content-Security-Policy" content="'+policy+'">')
    return text.encode()
m=root/'app/android/AndroidManifest.xml'
docs=ET.parse(m)
assert docs.getroot().get('package')=='app.liteflix.tv.routeqa'
assert not docs.findall('uses-permission')
android='{http://schemas.android.com/apk/res/android}'
assert docs.find('application').get(android+'usesCleartextTraffic')=='false'
assets=web_page()
with tempfile.TemporaryDirectory(prefix='liteflix-tv-homeqa-offline-') as folder:
    d=Path(folder)
    for name in ('assets','classes','dex','jvm'): (d/name).mkdir()
    (d/'assets/index.html').write_bytes(assets)
    sample=(source/'fixture-sample.mp4').read_bytes()
    assert 65536<len(sample)<4*1024*1024 and sample[4:8]==b'ftyp'
    media={name:(source/name).read_bytes() for name in (
        'fixture-sample.mp4','fixture-island-e2-720.mp4','fixture-island-e2-360.mp4')}
    for name,payload in media.items():
        assert 65536<len(payload)<4*1024*1024 and payload[4:8]==b'ftyp'
        (d/'assets'/name).write_bytes(payload)
    a=root/'app/android'
    j=sorted((a/'src').rglob('*.java'))
    run(jdk/'bin/javac','-source','8','-target','8','-nowarn','-encoding','UTF-8','-cp',jar,'-d',d/'classes',*j)
    run(jdk/'bin/javac','-d',d/'jvm',next(x for x in j if x.name=='TvHomeQaKeys.java'),root/'tests/TvHomeQaKeysTest.java')
    run(jdk/'bin/java','-cp',d/'jvm','app.liteflix.tv.routeqa.TvHomeQaKeysTest')
    run(bt/'aapt','package','-f','-0','mp4','-M',m,'-S',a/'res','-A',d/'assets','-I',jar,'-F',d/'unsigned.apk')
    run(bt/'d8','--min-api','23','--lib',jar,'--output',d/'dex',*sorted((d/'classes').rglob('*.class')))
    run(bt/'aapt','add',d/'unsigned.apk','classes.dex',cwd=d/'dex')
    run(bt/'zipalign','-f','4',d/'unsigned.apk',d/'aligned.apk')
    pw=d/'pass';pw.write_text(secrets.token_hex(24)+'\n');pw.chmod(0o600)
    run(jdk/'bin/keytool','-genkeypair','-noprompt','-keystore',d/'only-homeqa.p12','-alias','homeqa','-keyalg','RSA','-keysize','2048','-validity','1825',
       '-dname','CN=LiteFlix TV Home QA Offline, O=Local Test','-storepass:file',pw,'-keypass:file',pw)
    run(bt/'apksigner','sign','--ks',d/'only-homeqa.p12','--ks-key-alias','homeqa','--ks-pass','file:'+str(pw),'--out',d/'signed.apk',d/'aligned.apk')
    cert=run(bt/'apksigner','verify','--verbose','--print-certs',d/'signed.apk',capture_output=True,text=True).stdout
    run(bt/'zipalign','-c','4',d/'signed.apk')
    fp=next(l.rsplit(' ',1)[1].strip() for l in cert.splitlines() if 'certificate SHA-256 digest:' in l)
    assert fp not in {'db3ed5cb0ec51fa85d77dd388e305592aaa82d66faeeb50d217af8e38bd3109c',
                      '1ca02f6a155fcfc4a07c6b980ad928edf8bd44cdb4dc39d67d46297610906a73',
                      '6af3b4f592b8c4a4baade7bf79cb7c9c07dbe6ce74fe12adf06487ef80b5d67f'}
    print('test_signer_sha256='+fp)
    bad=run(bt/'aapt','dump','badging',d/'signed.apk',capture_output=True,text=True).stdout
    print('\n'.join(l for l in bad.splitlines() if l.startswith(('package:','sdkVersion:','targetSdkVersion:',
        'application-label:','launchable-activity:','leanback-launchable-activity:','uses-feature-not-required:'))))
    assert "package: name='app.liteflix.tv.routeqa' versionCode='700' versionName='0.7.0-routeqa'" in bad
    assert 'leanback-launchable-activity:' in bad and 'android.hardware.touchscreen' in bad
    permissions=run(bt/'aapt','dump','permissions',d/'signed.apk',capture_output=True,text=True).stdout
    assert 'uses-permission' not in permissions, permissions
    xml=run(bt/'aapt','dump','xmltree',d/'signed.apk','AndroidManifest.xml',capture_output=True,text=True).stdout
    assert 'android:banner(' in xml and 'android:usesCleartextTraffic(0x010104ec)=(type 0x12)0x0' in xml and 'screenOrientation' in xml
    with zipfile.ZipFile(d/'signed.apk') as z:
        names=z.namelist();assert z.testzip() is None
        assert sorted(n for n in names if n.startswith('assets/'))==sorted(['assets/'+n for n in media]+['assets/index.html'])
        assert any(n.endswith('/tv_banner.png') for n in names)
        assert z.read('assets/index.html')==assets and 'classes.dex' in names
        for name,payload in media.items():
            assert z.read('assets/'+name)==payload and z.getinfo('assets/'+name).compress_type==zipfile.ZIP_STORED
            print('asset_'+name+'_sha256='+sha(payload))
        assert b'androidx/media3' not in z.read('classes.dex')
        print('zero_permissions=true;media3_included=false;all_assets_equal=true')
    shutil.copyfile(d/'signed.apk',out)
    (root/'deliverables/LiteFlix-TV-Routes-v0.7.0-QA.html').write_bytes(assets)
    print('apk_bytes='+str(out.stat().st_size))
    print('apk_sha256='+sha(out.read_bytes()))
    print('packaged_html_sha256='+sha(assets))
    print('packaged_sample_sha256='+sha(sample))
