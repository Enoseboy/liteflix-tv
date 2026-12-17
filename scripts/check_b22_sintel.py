"""Validate B22's numerical trace offline, independently of the producer's pass flag.

This is a consistency check. It neither authenticates logs nor proves TV playback.
"""
from collections import Counter
import json
from pathlib import Path
import sys


def verify(doc):
    def require(condition, message):
        if not condition:
            raise ValueError(message)

    require(doc['uuid'] == '0eb052d0-fd51-43e6-aa33-ecdbf77a5d40'
            and doc['bytes'] == 239096915, 'wrong asset')
    require(doc['width'] == 1920 and doc['height'] == 818
            and abs(doc['duration'] - 888.093) < 0.1, 'wrong stream')
    require(doc['blocked'] == 0 and doc['responses'] and
            all(key in ('200', '206') and count > 0
                for key, count in doc['responses'].items()), 'request failed')
    events = doc['events']
    require(events.get('playing') == 1 and events.get('ended') == 1
            and not set(events).difference({'playing', 'ended', 'pause', 'startup.waiting',
                                             'startup.stalled', 'stalled'}), 'unexpected event')
    require(doc['gapsOver1s'] == 0 and 0 < doc['maxFrameCallbackGapMs'] <= 1000,
            'frame gap or absent frame callbacks')
    require(len(doc['played']) == 1 and abs(doc['played'][0][0]) < .1
            and abs(doc['played'][0][1] - doc['duration']) < .25,
            'not one complete played range')

    # Distinguish natural pause at end from any user pause.
    duration_ms = round(1000 * doc['duration'])
    timeline = doc['log']
    require(Counter(e['event'] for e in timeline) == events
            and all(e['error'] == 0 for e in timeline)
            and timeline[-1]['event'] == 'ended',
            'event log disagrees with counters')
    for name in ('playing', 'ended', 'pause'):
        matches = [e for e in timeline if e['event'] == name]
        require(len(matches) == events.get(name, 0) <= 1, 'event count mismatch')
        for e in matches:
            if name == 'playing':
                require(e['ms'] == doc['firstPlayingMs'] and e['mediaMs'] <= 100,
                        'inconsistent start')
            else:
                require(abs(e['mediaMs'] - duration_ms) <= 100,
                        'paused or ended before credits completed')

    samples = doc['samples']
    require(2 <= len(samples) <= 110 and doc['sample'] == samples[-1],
            'missing or inconsistent samples')
    start, end = samples[0], samples[-1]
    require(start['mediaMs'] <= 100 and end['ended'] is True and
            abs(end['mediaMs'] - duration_ms) <= 100, 'incomplete playback')
    for i, sample in enumerate(samples):
        require(all(type(sample[k]) is int and sample[k] >= 0
                    for k in ('ms', 'mediaMs', 'frames', 'dropped', 'audioBytes')),
                'missing or invalid counters')
        require(sample['error'] == 0 and sample['dropped'] <= sample['frames']
                and sample['ended'] is (i == len(samples) - 1), 'invalid sample state')
        require(abs(sample['ms'] - doc['firstPlayingMs'] - sample['mediaMs']) < 5000,
                'not real-time')
        if not i:
            continue
        prev = samples[i-1]
        elapsed = sample['ms'] - prev['ms']
        progress = sample['mediaMs'] - prev['mediaMs']
        require(0 < elapsed <= 12000 and progress >= 0 and
                abs(elapsed - progress) < 1500, 'missing sample or discontinuity')
        require(all(sample[k] >= prev[k] for k in ('frames', 'dropped', 'audioBytes')),
                'counter reset')
        if progress > 2000:
            require(sample['audioBytes'] > prev['audioBytes'] and
                    sample['frames'] > prev['frames'], 'audio or video counter stopped')
    require(abs(end['frames'] - 24 * doc['duration']) < 24 and
            end['dropped'] < .01 * end['frames'], 'frame count or drop threshold')
    return {'desktopOnly': True, 'samples': len(samples), 'frames': end['frames'],
            'dropped': end['dropped'], 'audioBytes': end['audioBytes'],
            'wallMs': end['ms'] - doc['firstPlayingMs'],
            'mediaMs': end['mediaMs'], 'elapsedToPlayingMs': doc['firstPlayingMs']}


def verify_cues(doc):
    """Sanity check data from the separate synthetic-background renderer."""
    if (doc['background'] != 'synthetic gray, 1 fps, 889s, no film' or
            doc['srtSha256'] != '4ed7e1f1bc5ff69fe33606960e4c048ba6766237bf33b132fef76e1a92cb64b2'
            or doc['cuesVerified'] != 26 or doc['firstMs'] != 107250 or doc['lastMs'] != 629800):
        raise ValueError('unexpected caption track or scope')
    positions = doc['positions']
    expected = [(1, 108875), (3, 119725), (13, 208875), (26, 628000)]
    if len(positions) != len(expected):
        raise ValueError('incomplete caption test')
    for sample, (n, ms) in zip(positions, expected):
        left, top, right, bottom = sample['region']
        if not (sample['cue'] == n and abs(sample['positionMs'] - ms) < 150
                and sample['identicalHiddenFrames'] is True
                and 0 <= left < right <= 960 and 409 / 2 < top < bottom <= 409
                and 100 < sample['changedPixels'] <= (right-left) * (bottom-top)):
            raise ValueError('inconsistent caption region or timestamp')
    return {'syntheticOnly': True, 'cuePositions': len(positions)}


def verify_audio(doc):
    """Check independent 3-second PCM measurements and their declared scope."""
    if (doc['uuid'] != '0eb052d0-fd51-43e6-aa33-ecdbf77a5d40' or doc['prefixBytes'] != 2000000
            or doc['hz'] != 44100 or doc['inputCodec'] != 'AAC LC'
            or doc['output'] != 'stereo s16le' or len(doc['channels']) != 2):
        raise ValueError('wrong audio asset or format')
    for channel in doc['channels']:
        if not (channel['samples'] == 132300 and 0 < channel['peak'] <= 32768
                and -90.31 <= channel['rmsDbFS'] <= 0
                and 32768 * 10 ** (channel['rmsDbFS']/20) <= channel['peak'] * 1.001):
            raise ValueError('wrong audio length, silent channel or inconsistent peak')
    return {'seconds': 3, 'trackLanguageTag': doc['inputLanguageTag']}


if __name__ == '__main__':
    try:
        report = json.loads(Path(sys.argv[1]).read_text(encoding='utf8'))
        result = verify(report)
        if not 2 <= len(sys.argv) <= 4:
            raise ValueError('expected play.json [cues.json [audio.json]]')
        if len(sys.argv) >= 3:
            result['captions'] = verify_cues(json.loads(Path(sys.argv[2]).read_text(encoding='utf8')))
        if len(sys.argv) == 4:
            result['audio'] = verify_audio(json.loads(Path(sys.argv[3]).read_text(encoding='utf8')))
        print(json.dumps(result, sort_keys=True))
    except (OSError, ValueError, IndexError, KeyError, TypeError) as error:
        sys.exit('Unverified: ' + str(error))
