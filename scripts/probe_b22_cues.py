"""B22 supplemental probe. Compare native caption pixels on the same PAUSED SYNTHETIC BACKGROUND.

Blender Foundation, durian.blender.org, CC BY 3.0.
No film is loaded. Screenshots and captions are never saved. This is not a listening or timing review.
"""
import base64
import subprocess
import imageio_ffmpeg
import hashlib
import io
import json
from pathlib import Path
import re
import sys

from PIL import Image, ImageChops
from playwright.sync_api import sync_playwright
import requests

DURATION = 888.093

SRT = 'https://durian.blender.org/wp-content/content/subtitles/sintel_en.srt'
SRT_HASH = '4ed7e1f1bc5ff69fe33606960e4c048ba6766237bf33b132fef76e1a92cb64b2'


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def timestamp(raw):
    require(re.fullmatch(r'[0-9]{2}:[0-5][0-9]:[0-5][0-9],[0-9]{3}', raw),
            'invalid timestamp')
    h, m, s, ms = map(int, re.split('[:,]', raw))
    return ((h * 60 + m) * 60 + s) * 1000 + ms


def read_subtitles():
    with requests.get(SRT, timeout=(10, 20), allow_redirects=False, stream=True,
                      headers={'Accept-Encoding':'identity'}) as response:
        require(response.status_code == 200, 'unavailable captions')
        data = response.raw.read(2049)
    require(hashlib.sha256(data).hexdigest() == SRT_HASH, 'review changed file first')
    text = data.decode('utf-8-sig').replace('\r\n', '\n').strip()
    cues = []
    vtt = ['WEBVTT']
    last = 0
    for i, part in enumerate(re.split(r'\n\n+', text), start=1):
        seq, timing, payload = part.split('\n', 2)
        start, end = map(timestamp, timing.split(' --> '))
        require(seq == str(i) and last <= start < end <= DURATION * 1000,
                'invalid cue position')
        require(payload.strip() and '<' not in payload and '-->' not in payload,
                'unexpected markup or empty payload')
        vtt.append(f"{seq}\n{timing.replace(',', '.')}\n{payload}")
        cues.append([start, end])
        last = end
    require(len(cues) == 26, 'unexpected cue count')
    return cues, '\n\n'.join(vtt) + '\n'


def snapshot(page, mode):
    page.evaluate("mode => document.querySelector('track').track.mode=mode", mode)
    page.wait_for_timeout(250)
    data = page.locator('video').screenshot(timeout=5000)
    return Image.open(io.BytesIO(data)).convert('RGB')


def measure(page, number, position):
    page.evaluate('ms => document.querySelector("video").currentTime=ms/1000', position)
    page.wait_for_function("""n => {
        const v = document.querySelector('video');
        const t = document.querySelector('track').track;
        return v.paused && !v.seeking && v.readyState >= 2 &&
               t.activeCues?.length === 1 && t.activeCues[0].id === String(n);
    }""", arg=number)
    actual = page.evaluate('() => Math.round(1000*document.querySelector("video").currentTime)')
    require(abs(actual-position) < 150, 'unexpected seek')
    off = snapshot(page, 'hidden')
    on = snapshot(page, 'showing')
    off2 = snapshot(page, 'hidden')
    require(ImageChops.difference(off,off2).getbbox() is None,
            'video frame not stable')
    diff = ImageChops.difference(on,off).convert('L')
    box = diff.getbbox()
    count = sum(diff.histogram()[32:])
    require(box and box[1] > off.height/2 and count > 100, 'no caption region')
    return dict(cue=number, positionMs=actual, changedPixels=count, region=box,
                identicalHiddenFrames=True)


def probe():
    # One frame per second is enough for a fixed, entirely synthetic background.
    dummy = subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), '-nostdin', '-loglevel', 'error',
                            '-f', 'lavfi', '-i', 'color=c=gray:s=240x102:r=1:d=889', '-an',
                            '-c:v', 'libx264', '-preset', 'ultrafast', '-threads', '1', '-g','5',
                            '-pix_fmt','yuv420p','-movflags', 'frag_keyframe+empty_moov',
                            '-f','mp4','pipe:1'], capture_output=True, check=True, timeout=15).stdout
    require(0 < len(dummy) < 500000, 'unexpected reference size')
    cues, vtt = read_subtitles()
    blocked = []
    def gate(route):
        blocked.append(True)
        return route.abort()

    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel='chrome',headless=True)
        page = browser.new_page(viewport={'width':1280,'height':720},service_workers='block')
        page.set_default_timeout(5000)
        page.route('**/*',gate)
        page.set_content("""<meta http-equiv="Content-Security-Policy"
            content="default-src 'none'; media-src blob:">
            <video muted width="960" height="409" preload="metadata">
            <track kind="subtitles" srclang="en" default></video>""")
        page.evaluate("""([film, vtt]) => {
          const video = document.querySelector("video"), track = document.querySelector("track");
          track.src=URL.createObjectURL(new Blob([vtt], {type:"text/vtt"}));
          track.track.mode='hidden';
          video.src=URL.createObjectURL(new Blob([Uint8Array.from(atob(film), c=>c.charCodeAt(0))], {type:"video/mp4"}));
        }""", [base64.b64encode(dummy).decode('ascii'), vtt])
        page.wait_for_function("""() => document.querySelector("track").readyState===2 &&
            document.querySelector("video").readyState>=1""")
        read = page.evaluate("""() => Array.from(document.querySelector("track").track.cues,
            c=>[Math.round(c.startTime*1000), Math.round(c.endTime*1000)])""")
        require(read == cues, 'cue timing changed')
        points = [measure(page, n, sum(cues[n-1])//2) for n in [1, 3, 13, 26]]
        require(not blocked, 'unapproved request')
        report = dict(background="synthetic gray, 1 fps, 889s, no film", browser=browser.version, source='Blender Foundation, durian.blender.org',
                      scope='desktop Chrome, paused synthetic 960x409, SRT to WebVTT in memory, no TV/audio sync claim',
                      srtSha256=SRT_HASH, cuesVerified=len(read), firstMs=cues[0][0],
                      lastMs=cues[-1][1], positions=points)
        browser.close()
        return report


if __name__ == '__main__':
    dest=Path(sys.argv[1])
    if dest.exists():
        raise FileExistsError('supply a new output path')
    result=probe()
    with dest.open('x',encoding='utf8') as out:
        out.write(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result))
