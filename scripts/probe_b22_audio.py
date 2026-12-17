"""Short independent audio decode of the exact B22 edition. No listening or language verdict."""
import array
import json
import math
from pathlib import Path
import re
import subprocess
import sys

import imageio_ffmpeg
import requests

from probe_b22_sintel import MEDIA, SIZE, UUID, verify_metadata

PREFIX = 2000000
SECONDS = 3
RATE = 44100


def probe():
    verify_metadata()
    headers = {'Range': f'bytes=0-{PREFIX - 1}', 'Accept-Encoding': 'identity'}
    with requests.get(MEDIA, headers=headers, stream=True, timeout=(10, 25),
                      allow_redirects=False) as response:
        if (response.status_code != 206 or
                response.headers.get('Content-Range') != f'bytes 0-{PREFIX - 1}/{SIZE}'):
            raise ValueError('invalid publisher response')
        raw = response.raw.read(PREFIX + 1)
    if len(raw) != PREFIX:
        raise ValueError('unexpected range size')
    # Only the in-memory prefix can be read by ffmpeg. Neither audio nor video is saved.
    result = subprocess.run([
        imageio_ffmpeg.get_ffmpeg_exe(), '-nostdin', '-hide_banner', '-xerror',
        '-protocol_whitelist', 'pipe', '-f', 'mov', '-i', 'pipe:0',
        '-map', '0:a:0', '-t', str(SECONDS), '-ar', str(RATE), '-ac', '2',
        '-c:a', 'pcm_s16le', '-f', 's16le', 'pipe:1'],
        input=raw, capture_output=True, timeout=15, check=True)
    match = re.search(r'Stream #0:\d+(?:\[[^]]+\])?\(([a-z]{3})\): Audio: '
                      r'aac \(LC\)[^\r\n]*44100 Hz, stereo,',
                      result.stderr.decode('utf8', errors='replace'))
    if not match or len(result.stdout) != 4 * RATE * SECONDS:
        raise ValueError('unexpected input format or PCM length')
    pcm = array.array('h', result.stdout)
    if sys.byteorder != 'little':
        pcm.byteswap()
    channels = []
    for n in (0, 1):
        data = pcm[n::2]
        peak = max(map(abs, data))
        rms = math.sqrt(sum(x*x for x in data) / len(data))
        if rms < 1:
            raise ValueError('audio smoke check silent')
        channels.append(dict(peak=peak, rmsDbFS=round(20*math.log10(rms/32768), 2),
                             samples=len(data)))
    return dict(uuid=UUID, scope='first 3 seconds only; no listening or language verdict',
                prefixBytes=PREFIX, inputCodec='AAC LC', inputLanguageTag=match[1],
                hz=RATE, output='stereo s16le', channels=channels,
                ffmpeg=imageio_ffmpeg.get_ffmpeg_version())


if __name__ == '__main__':
    dest = Path(sys.argv[1])
    if dest.exists() or dest.suffix != '.json':
        raise ValueError('supply new .json path')
    report = probe()
    with dest.open('x', encoding='utf8') as out:
        out.write(json.dumps(report, indent=2)+'\n')
    print(json.dumps(report))
