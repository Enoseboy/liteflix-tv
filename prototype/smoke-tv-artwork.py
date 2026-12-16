from pathlib import Path
import os, shutil as shell_shutil
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from tempfile import TemporaryDirectory
from urllib.parse import urlsplit
import json, shutil
from PIL import Image, ImageDraw
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parent
bundled=root.parent/'browser-toolchain/chrome-headless-shell-linux64/chrome-headless-shell'
chrome=os.environ.get('LITEFLIX_CHROME_PATH') or (str(bundled) if bundled.is_file() else shell_shutil.which('chromium') or shell_shutil.which('google-chrome'))
files=('index.html','tv-nav.js','tv-home.css','tv-home.js')

class Quiet(SimpleHTTPRequestHandler):
    def log_message(self, *args): pass

with TemporaryDirectory(prefix='liteflix-tv-artwork-fixture-') as tmp:
    fixture=Path(tmp)
    for name in files:shutil.copyfile(root/name,fixture/name)
    (fixture/'art').mkdir()
    for name,w,h in [('weak',1280,720),('full',3840,2160)]:
        im=Image.new('RGB',(w,h),'#25444e')
        draw=ImageDraw.Draw(im)
        draw.rectangle((w//4,h//4,w//2,h//2),fill='#ffe4a0')
        im.save(fixture/'art'/f'{name}.png',optimize=True)
    original=(root/'tv-home.js').read_text()
    assert original.count('hero:null')==1
    server=ThreadingHTTPServer(('127.0.0.1',0),partial(Quiet,directory=tmp))
    port=server.server_address[1]
    thread=Thread(target=server.serve_forever,daemon=True);thread.start()
    result={}
    try:
        with sync_playwright() as pw:
            browser=pw.chromium.launch(executable_path=str(chrome),headless=True)
            for name, mode in [('weak','typographic'),('full','licensed-native-size')]:
                filesrc='art/'+name+'.png'
                injected="{permission:'documented',src:'"+filesrc+"'}"
                (fixture/'tv-home.js').write_text(original.replace('hero:null','hero:'+injected))
                ctx=browser.new_context(viewport={'width':3840,'height':2160},device_scale_factor=1)
                page=ctx.new_page()
                requests=[]
                page.on('request',lambda r:requests.append(r.url))
                with page.expect_response(lambda r: r.url.endswith('/'+filesrc)) as expected:
                    page.goto(f'http://127.0.0.1:{port}/index.html')
                assert expected.value.ok
                page.wait_for_load_state('networkidle')
                page.wait_for_function("m=>document.querySelector('.hero').dataset.artMode===m",arg=mode)
                images=page.locator('.hero .hero-art')
                assert images.count()==(1 if name=='full' else 0)
                if name=='full':
                    assert images.evaluate('i=>[i.naturalWidth,i.naturalHeight]')==[3840,2160]
                    assert not page.locator('.stage-poster').is_visible()
                    # Actual resize to wider than the native image must remove it again.
                    page.set_viewport_size({'width':4830,'height':2160})
                    page.wait_for_function("document.querySelector('.hero').dataset.artMode==='typographic'")
                    assert not images.count()
                    assert page.locator('.stage-poster').is_visible()
                assert all(urlsplit(url).hostname=='127.0.0.1' for url in requests)
                result[name]={'decoded':True,'modeAt3840':mode,'retreatedAboveNativeSize':name=='full'}
                ctx.close()
            browser.close()
    finally:
        server.shutdown();server.server_close()
    (root/'artwork-smoke-results.json').write_text(json.dumps(result,indent=2)+'\n')
    print(result)
