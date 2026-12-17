"""Offline negative controls for the 1x desktop evidence; no network or devices."""
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
from check_b22_sintel import verify, verify_audio, verify_cues  # noqa: E402


def trace():
    # Purely synthetic arithmetic for testing the validator; not evidence.
    duration_ms = 888093
    samples = [dict(mediaMs=ms, ms=ms+2000, audioBytes=ms*16, dropped=0,
                    ended=(ms == duration_ms), error=0, frames=round(ms*.024))
               for ms in [*range(0, duration_ms, 10000), duration_ms]]
    return dict(uuid='0eb052d0-fd51-43e6-aa33-ecdbf77a5d40', bytes=239096915,
                width=1920, height=818, duration=888.093, blocked=0,
                responses={'206': 1}, events={'playing': 1, 'pause': 1, 'ended': 1},
                gapsOver1s=0, maxFrameCallbackGapMs=50, played=[[0, 888.093]],
                firstPlayingMs=2000, samples=samples, sample=samples[-1],
                log=[dict(event='playing', **samples[0]), dict(event='pause', **samples[-1]),
                     dict(event='ended', **samples[-1])], passed=True)


class DesktopEvidence(unittest.TestCase):
    def test_trace_with_natural_pause(self):
        self.assertTrue(verify(trace())['desktopOnly'])

    def test_stereo_probe_controls(self):
        fixture = Path(__file__).resolve().parents[1] / 'docs/qa/evidence/b22-audio.json'
        self.assertEqual(verify_audio(json.loads(fixture.read_text(encoding='utf8')))['seconds'], 3)
        for key, value in [('peak', 0), ('samples', 1), ('rmsDbFS', -110), ('rmsDbFS', 12)]:
            with self.subTest(key=key, value=value):
                doc = json.loads(fixture.read_text(encoding='utf8'))
                doc['channels'][1][key] = value
                with self.assertRaises(ValueError):
                    verify_audio(doc)

    def test_caption_overlay_controls(self):
        fixture = Path(__file__).resolve().parents[1] / 'docs/qa/evidence/b22-cues.json'
        self.assertTrue(verify_cues(json.loads(fixture.read_text(encoding='utf8')))['syntheticOnly'])
        for key, value in [('cue', 0), ('positionMs', 123), ('region', [200, 3, 500, 33]),
                           ('identicalHiddenFrames', False), ('changedPixels', 0)]:
            with self.subTest(key=key):
                doc = json.loads(fixture.read_text(encoding='utf8'))
                doc['positions'][0][key] = value
                with self.assertRaises(ValueError):
                    verify_cues(doc)

    def test_contradiction_beats_pass_flag(self):
        cases = {
            'wrong edition': lambda d: d.update(bytes=111),
            'wrong dimensions': lambda d: d.update(height=1080),
            'error status': lambda d: d['responses'].update({'403': 1}),
            'rebuffer': lambda d: d['events'].update(waiting=1),
            'seek': lambda d: d['events'].update(seeking=1),
            'unreported seek': lambda d: d['log'].insert(1, dict(event='seeking', error=0)),
            'gap': lambda d: d.update(maxFrameCallbackGapMs=1200),
            'short clip': lambda d: d.update(played=[[0, 10]]),
            'fragmented': lambda d: d.update(played=[[0, 60], [75, 888.093]]),
            'manual pause': lambda d: d['log'][1].update(mediaMs=1400),
            'missing sample': lambda d: d['samples'].pop(30),
            'no ending': lambda d: d['sample'].update(ended=False),
            'decode error': lambda d: d['samples'][33].update(error=3),
            'jump': lambda d: d['samples'][34].update(mediaMs=385000),
            'audio freeze': lambda d: d['samples'][34].update(audioBytes=d['samples'][33]['audioBytes']),
            'frozen frame': lambda d: d['samples'][35].update(frames=d['samples'][34]['frames']),
            'too many drops': lambda d: d['sample'].update(dropped=1200),
        }
        for name, corrupt in cases.items():
            with self.subTest(name=name):
                data = trace()
                corrupt(data)
                with self.assertRaises(ValueError):
                    verify(data)


if __name__ == '__main__':
    unittest.main()
