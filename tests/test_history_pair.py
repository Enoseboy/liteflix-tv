"""Offline row-comparison tests; no adb, device, stream, or filesystem writes."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"scripts"))
from check_history_pair import BadProbe,compare  # noqa: E402


def log(fields,kind="RESULT",code="-1"):
    lines=["INSTRUMENTATION_"+kind+": "+k+"="+v for k,v in fields.items()]
    lines.append("INSTRUMENTATION_"+("STATUS_CODE" if kind=="STATUS" else "CODE")+": "+code)
    return ("\n".join(lines)+"\n").encode("utf-8")


def before(**delta):
    fields=dict(mode="player2",firstMs="1240",laterMs="4458",
                exitPolicy="instrumentation-finish",finalPositionMs="4458",
                finalRevisionMs="25000",exitComplete="false",diskReadBack="false")
    return log(dict(fields,**delta))


def home(**delta):
    fields=dict(mode="home",readOnly="true",episode2Ms="4458",episode2RevisionMs="25000",
                episode2Complete="false",episode1Ms="121",episode1RevisionMs="140",
                episode1Complete="false")
    return log(dict(fields,**delta))


class Readbacks(unittest.TestCase):
    def test_exact_is_not_external_evidence(self):
        report=compare(before(),home())
        self.assertTrue(report["exactRowMatch"])
        self.assertTrue(report["requiresExternalProcessEvidence"])

    def test_old_checkpoint_not_success(self):
        report=compare(before(),home(episode2Ms="1750",episode2RevisionMs="23000"))
        self.assertFalse(report["samePosition"])
        self.assertEqual(-2708,report["deltaMs"])

    def test_revision_is_not_position(self):
        report=compare(before(),home(episode2RevisionMs="25001"))
        self.assertTrue(report["samePosition"])
        self.assertFalse(report["sameRevision"])
        self.assertFalse(report["exactRowMatch"])

    def test_completion_changes(self):
        self.assertFalse(compare(before(),home(episode2Complete="true"))["exactRowMatch"])

    def test_pause_first_episode_cannot_read_second(self):
        raw=before(mode="player1",pausedAtExit="true",exitPolicy="remote-pause-then-instrumentation-finish")
        pair=compare(raw,home())
        self.assertEqual(121,pair["storedMs"])
        self.assertFalse(pair["exactRowMatch"])

    def test_back_requires_disposal_and_switch(self):
        raw=before(mode="switch",exitPolicy="remote-back-destroyed",switchConfirmed="true",activityDestroyed="true")
        self.assertTrue(compare(raw,home())["exactRowMatch"])
        with self.assertRaises(BadProbe):
            compare(raw.replace(b"activityDestroyed=true",b"activityDestroyed=false"),home())

    def test_recovery_needs_local_pause_evidence(self):
        raw=before(mode="recovery",exitPolicy="remote-pause-then-instrumentation-finish",pausedAtExit="true",
                   sameRoute="true",sourceResumed="true",restoredWhilePaused="true",noProgressWhileLost="true",
                   simulatedTransport="true",networkChannel="false")
        self.assertTrue(compare(raw,home())["exactRowMatch"])
        with self.assertRaises(BadProbe):
            compare(raw.replace(b"networkChannel=false",b"networkChannel=true"),home())

    def test_failures_and_mixed_logs_are_not_accepted(self):
        for bad in (b"", before()+before(), before(failure="no"), before(firstMs="-1"),
                    before(laterMs="1241"), before(mode="live"), before(diskReadBack="true"),
                    before().replace(b"CODE: -1",b"CODE: 0")):
            with self.assertRaises(BadProbe):
                compare(bad,home())

    def test_read_only_home_required(self):
        for bad in (before(),home(readOnly="false"),home()+home(),home(episode2Ms="-1")):
            with self.assertRaises(BadProbe):
                compare(before(),bad)

    def test_post_retry_row_cannot_become_first_pass(self):
        raw=before(failure="initial-playback-failed",manualRetries="2",motionAfterRetry="true",
                   rowObservedAfterRetry="true").replace(b"CODE: -1",b"CODE: 0")
        with self.assertRaises(BadProbe):
            compare(raw,home())
        late=compare(raw,home(),after_retry=True)
        self.assertTrue(late["exactRowMatch"])
        self.assertTrue(late["afterRetry"])
        self.assertFalse(late["provesFirstPlayback"])
        with self.assertRaises(BadProbe):
            compare(raw.replace(b"rowObservedAfterRetry=true",b"rowObservedAfterRetry=false"),home(),after_retry=True)
        with self.assertRaises(BadProbe):
            compare(before(manualRetries="1"),home())

    def test_hold_marker_is_not_a_proof_of_death(self):
        fields=dict(marker="lf-signal-b-paused",afterRetry="false",positionMs="4458",revisionMs="25000",completed="false",
                    firstMs="1240",laterMs="4458",process="123")
        raw=log(fields,"STATUS","41")
        report=compare(raw,home(),True)
        self.assertTrue(report["externalStopMustBeVerified"])
        self.assertNotIn("process",report)
        with self.assertRaises(BadProbe):
            compare(raw+b"INSTRUMENTATION_RESULT: failure=no-external-stop\n",home(),True)



class Presentation(unittest.TestCase):
    def valid(self,**override):
        value=dict(mode="presentation",pausedAtExit="true",
                   exitPolicy="remote-pause-then-instrumentation-finish",selectedZh="true",
                   subtitleViewLaidOut="true",trackUnselected="true",cuesCleared="true",
                   reselectedZh="true",samePresentationPlayer="true",presentationObserved="true",
                   pixelsCompared="false",speedRatioTimed="false",cueBeforeMs="3567",cueBefore="1",
                   presentationPauseMs="3600",cueAfterMs="4200",cueAfter="2",
                   rateTrace="100-125-150-200-75-100",resizeTrace="fit-zoom-fill-fit",
                   playingRatePercent="125")
        return before(**dict(value,**override))

    def test_same_caption_over_two_frames_allowed_and_right_episode_checked(self):
        fresh=home(episode1Ms="4458",episode1RevisionMs="25000",episode2Ms="9213")
        out=compare(self.valid(cueBeforeMs="3150",presentationPauseMs="3300",
                               cueAfterMs="3799",cueAfter="1"),fresh)
        self.assertTrue(out["exactRowMatch"])
        self.assertEqual("episode1",out["episode"])
        self.assertFalse(compare(self.valid(),home())["samePosition"])

    def test_track_without_correct_cue_is_not_enough(self):
        for k in ("subtitleViewLaidOut","selectedZh","trackUnselected","cuesCleared",
                  "reselectedZh","presentationObserved","samePresentationPlayer","pausedAtExit"):
            with self.subTest(key=k), self.assertRaises(BadProbe):
                compare(self.valid(**{k:"false"}),home())

    def test_cue_number_and_end_gaps_are_strict(self):
        for ms,n in (("3900","1"),("3999","1"),("4200","1"),("7900","2"),
                     ("47900","12"),("48000","13")):
            with self.subTest(ms=ms), self.assertRaises(BadProbe):
                compare(self.valid(cueAfterMs=ms,cueAfter=n),home())

    def test_stalled_paused_stale_or_backwards_is_not_reselect(self):
        for ms in ("3100","3400","3600","3899"):
            with self.subTest(ms=ms), self.assertRaises(BadProbe):
                compare(self.valid(cueAfterMs=ms,cueAfter="1"),home())

    def test_speed_or_pixels_need_independent_measurement(self):
        for field in (dict(rateTrace="100-125-100"),dict(resizeTrace="zoom-fill-fit"),
                      dict(playingRatePercent="100"),dict(pixelsCompared="true"),dict(speedRatioTimed="true")):
            with self.subTest(changed=field), self.assertRaises(BadProbe):
                compare(self.valid(**field),home())

if __name__=="__main__":
    unittest.main()
