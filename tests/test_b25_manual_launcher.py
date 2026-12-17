"""A standard TV launcher tile alone is exposed; actual playback stays private."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
NS = '{http://schemas.android.com/apk/res/android}'


class TvManualBoundary(unittest.TestCase):
    def test_debug_only_leanback_tile_and_private_playback(self):
        dbg = ET.parse(ROOT / 'app/src/debug/AndroidManifest.xml')
        declared = {activity.get(NS + 'name'): activity
                    for activity in dbg.findall('application/activity')}
        self.assertIn('.TvQaLauncherActivity', declared, 'No remote-operable QA tile')
        launcher = declared['.TvQaLauncherActivity']
        self.assertEqual(launcher.get(NS + 'exported'), 'true')
        filters = launcher.findall('intent-filter')
        self.assertEqual(len(filters), 1)
        self.assertEqual([x.get(NS + 'name') for x in filters[0]], [
            'android.intent.action.MAIN', 'android.intent.category.LEANBACK_LAUNCHER'])
        self.assertEqual(launcher.get(NS + 'banner'), '@drawable/tv_qa_banner')
        player = declared['.SintelDiagnosticActivity']
        self.assertEqual(player.get(NS + 'exported'), 'false')
        self.assertIsNone(player.find('intent-filter'))
        for variant in ('main', 'release'):
            for p in (ROOT / 'app/src' / variant).rglob('*'):
                if p.is_file():
                    self.assertNotIn(b'TvQaLauncherActivity', p.read_bytes(), p)

    def test_launcher_only_opens_private_activity_after_confirmation(self):
        java = ROOT / 'app/src/debug/java/app/liteflix/tv/TvQaLauncherActivity.java'
        self.assertTrue(java.is_file(), 'Missing manual launcher')
        source = java.read_text(encoding='utf8')
        self.assertIn('new Intent(this, SintelDiagnosticActivity.class)', source)
        self.assertIn('startActivityForResult', source)
        self.assertIn('setOnClickListener', source)
        self.assertIn('setPrimaryClip', source)
        self.assertNotRegex(source, r'http[s]?://|android\.webkit|Activity.ACTION_VIEW')


if __name__ == '__main__':
    unittest.main()
