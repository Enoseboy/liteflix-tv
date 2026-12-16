"""Compiles only the small opt-in API probe, never invoked by the QA application build."""
from pathlib import Path
from tempfile import TemporaryDirectory
from xml.etree import ElementTree as ET
from zipfile import ZipFile
from io import BytesIO
import argparse,os,hashlib,subprocess,urllib.request

here=Path(__file__).resolve().parent
root=here.parents[1]
toolchain=Path(os.getenv('TV_QA_TOOLCHAIN',root.parent/'a2-toolchain'))
jdk=toolchain/'jdk/usr/lib/jvm/java-21-openjdk-amd64/bin'
sdk=toolchain/'sdk-platform/android-36/android.jar'
version='1.11.1'
pins={'media3-common':'50813cf219c7c93ed8a32a750891ca6d1280729ecf7a90c49567adacd67ef31b',
      'media3-datasource':'490fd23c7562a6a1183d63bf854b291ae3a77dce5a151450aa1937148c80c60b',
      'media3-exoplayer':'588592baec110837c33ce0c82bb76464203e6b0621177bbe5d88779001a6f1ed'}
cli=argparse.ArgumentParser()
cli.add_argument('--fetch',action='store_true',help='Fetch these three pinned official Android AAR archives when not cached.')
cli.add_argument('--cache',type=Path,default=root/'.probe-cache')
args=cli.parse_args()
with TemporaryDirectory(prefix='lf-tv-media3-compile-') as tmp:
    out=Path(tmp)
    for name,sha in pins.items():
        aar=args.cache/(name+'.aar')
        if aar.is_file():
            data=aar.read_bytes()
        elif args.fetch:
            url=f'https://dl.google.com/dl/android/maven2/androidx/media3/{name}/{version}/{name}-{version}.aar'
            with urllib.request.urlopen(url,timeout=30) as response:
                data=response.read(5*1024*1024)
        else:
            raise SystemExit('Probe dependencies absent. Supply --cache or opt in with --fetch. The TV build does not require them.')
        assert hashlib.sha256(data).hexdigest()==sha,name
        with ZipFile(BytesIO(data)) as z:
            m=ET.fromstring(z.read('AndroidManifest.xml'))
            n='{http://schemas.android.com/apk/res/android}'
            minimum=m.find('uses-sdk').get(n+'minSdkVersion')
            permissions=[p.get(n+'name') for p in m.findall('uses-permission')]
            print(f'{name} {version} sha256={sha} minSdk={minimum} declaredPermissions={permissions}',flush=True)
            (out/(name+'.jar')).write_bytes(z.read('classes.jar'))
    subprocess.run([jdk/'javac','-source','8','-target','8','-nowarn','-cp',str(sdk)+os.pathsep+str(out/'*'),
                    '-d',out,*here.glob('*.java')],check=True)
    print('Compiled LocalRouteProbe against Android SDK 36 and actual Media3 AAR classes; no APK or Android runtime here.',flush=True)
    subprocess.run([jdk/'java','-cp',out,'app.liteflix.tv.probe.Media3FrameGateTest'],check=True)
