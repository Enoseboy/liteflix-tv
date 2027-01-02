import pathlib
import sys
import unittest
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"scripts"))
from source_pipeline_report import summarize

S={"sites":[{"id":"a","api":"https://licensed.example","on":True},{"id":"b","api":"https://licensed.example","on":False}]}
L={"channels":[{"name":"same","group":"test","url":"https://licensed.example/live"},{"name":"same","group":"test","url":"http://licensed.example/live"},{"name":"page","group":"test","page":"https://licensed.example"}]}

class Tests(unittest.TestCase):
    def test_shared_is_not_playback(self):
        r=summarize(S,L)
        self.assertEqual(r["shared_channels_by_name"],2)
        self.assertEqual(r["tv_https_direct_unique"],1)
        self.assertEqual(r["http_compatibility_pending"],1)
        self.assertEqual(r["tv_eligible_sites"],1)
        self.assertIsNone(r["tv_verified_unique_routes"])
    def test_phone_excluded(self):
        e={"sessions":[{"platform":"phone","success":True,"route":"https://licensed.example/live","device":"test","recorded_at":"now","evidence_ref":"record","playback_seconds":120}]}
        self.assertEqual(summarize(S,L,e)["tv_verified_unique_routes"],0)
    def test_tv_proof_requires_session(self):
        e={"sessions":[{"platform":"tv","success":True,"route":"https://licensed.example/live","device":"test","recorded_at":"now","evidence_ref":"record","playback_seconds":60,"width":3840,"height":2160}]}
        self.assertEqual(summarize(S,L,e)["tv_verified_4k_routes"],1)
    def test_reject_invalid(self):
        with self.assertRaises(ValueError): summarize(S,{"channels":[{"name":"bad","group":"test","url":"rtsp://example.com"}]})

if __name__=="__main__":unittest.main()
