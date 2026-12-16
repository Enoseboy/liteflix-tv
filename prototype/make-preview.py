from pathlib import Path
import base64, hashlib, re
base=Path(__file__).parent
page=(base/'index.html').read_text(encoding='utf8')
parts={(n): (base/n).read_text(encoding='utf8') for n in ('tv-nav.js','tv-home.js','tv-home.css')}
page=page.replace('<link rel="stylesheet" href="tv-home.css">','<style>\n'+parts['tv-home.css']+'\n</style>')
hashes=[]
for n in ('tv-nav.js','tv-home.js'):
    text='\n'+parts[n]+'\n'
    hashes.append("'sha256-"+base64.b64encode(hashlib.sha256(text.encode()).digest()).decode()+"'")
    page=page.replace('<script src="'+n+'"></script>','<script>'+text+'</script>')
policy="default-src 'none'; style-src 'unsafe-inline'; script-src "+" ".join(hashes)+"; img-src 'none'; connect-src 'none'; media-src 'none'; object-src 'none'"
page=re.sub(r'(?<=<meta http-equiv="Content-Security-Policy" content=").*?(?=">)',lambda _:policy,page,count=1)
(base/'LiteFlix-TV-Preview-v0.3.html').write_text(page,encoding='utf8')
