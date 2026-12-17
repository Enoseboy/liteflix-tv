"""Build-source boundary assertions; no networking or device required."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

SRC = Path(__file__).resolve().parents[1] / 'app/src'
NS = '{http://schemas.android.com/apk/res/android}'
ID = '0eb052d0-fd51-43e6-aa33-ecdbf77a5d40'
ACTIVITY = '.SintelDiagnosticActivity'


class SintelIsolation(unittest.TestCase):
    def test_private_debug_activity_only(self):
        debug = SRC / 'debug/AndroidManifest.xml'
        self.assertTrue(debug.is_file(), 'Missing debug-only Sintel entry')
        activity = ET.parse(debug).find('application/activity')
        self.assertEqual(activity.get(NS + 'name'), ACTIVITY)
        self.assertEqual(activity.get(NS + 'exported'), 'false')
        self.assertIsNone(activity.find('intent-filter'))
        for variant in ('main', 'release'):
            files = [p for p in (SRC / variant).rglob('*')
                     if p.suffix in ('.java', '.xml', '.js', '.html')]
            for path in files:
                data = path.read_bytes()
                self.assertNotIn(b'SintelDiagnosticActivity', data, path)
                self.assertNotIn(ID.encode(), data, path)

    def test_fixed_endpoint_not_an_intent_parameter(self):
        base = SRC / 'debug/java/app/liteflix/tv'
        entry = (base / 'SintelDiagnosticActivity.java').read_text(encoding='utf8')
        self.assertNotRegex(entry, r'getIntent\(|getExtras\(|android\.webkit\.|getSharedPreferences\(')
        self.assertIn('SintelRange.URL', entry)
        self.assertIn('SintelHttpsSource::new', entry)
        source = (base / 'SintelHttpsSource.java').read_text(encoding='utf8')
        self.assertIn('SintelTransport.open(range)', source)
        transport = (base / 'SintelTransport.java').read_text(encoding='utf8')
        self.assertIn('setInstanceFollowRedirects(false)', transport)
        self.assertNotIn('httpRequestHeaders', source)
        self.assertNotIn('setHostnameVerifier', transport)
        self.assertNotIn('setSSLSocketFactory', transport)
        self.assertIn('new URL(SintelRange.URL)', transport)


if __name__ == '__main__':
    unittest.main()
