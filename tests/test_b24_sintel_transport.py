"""Guard the exact same closed transport in both Media3 and the Java probe."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app/src/debug/java/app/liteflix/tv"


class SharedSintelTransport(unittest.TestCase):
    def test_transport_is_shared_not_replicated(self):
        target = SOURCE / 'SintelTransport.java'
        self.assertTrue(target.is_file(), "Missing replayable shared Sintel transport")
        transport = target.read_text(encoding='utf8')
        media3 = (SOURCE / 'SintelHttpsSource.java').read_text(encoding='utf8')
        probe = (ROOT / 'tools/B24SintelHttpProbe.java').read_text(encoding='utf8')
        self.assertIn('SintelTransport.open(range)', media3)
        self.assertIn('SintelTransport.open(range)', probe)
        for forbidden in ('openConnection(', 'new URL(', 'TrustManager', 'SSLContext'):
            self.assertNotIn(forbidden, probe)
            self.assertNotIn(forbidden, media3)
        self.assertIn('new URL(SintelRange.URL)', transport)
        self.assertIn('setInstanceFollowRedirects(false)', transport)
        for forbidden in ('setHostnameVerifier', 'setSSLSocketFactory', 'getErrorStream'):
            self.assertNotIn(forbidden, transport)

    def test_no_launcher_or_production_leak(self):
        for p in [*map(lambda d: ROOT / 'app/src' / d, ('main', 'release'))]:
            for f in p.rglob('*'):
                if f.is_file():
                    self.assertNotIn(b'SintelTransport', f.read_bytes(), f)


if __name__ == '__main__':
    unittest.main()
