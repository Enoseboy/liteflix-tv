package app.liteflix.tv;

import org.junit.Test;

import static org.junit.Assert.*;

/** Regression: B15 cold readback: 23,208 ms of 24,000; first frame but no advancing pair. */
public final class TailReplayTest {
    private static final long SAVED=23_208L;
    private final LocalRoute clip=route("s1:e2","fixture-island-e2-360.mp4",24_000);
    private static LocalRoute route(String episode,String path,long duration) {
        return new LocalRoute("fixture","tv:signal",episode,"signalB",duration,"sample",path,null);
    }
    private static PlaybackEvidence firstFrame(LocalRoute source,long at) {
        PlaybackEvidence e=new PlaybackEvidence(source,at);
        e.playing(true); e.rendered();
        e.frame(at*1000,at,source.durationMs);
        return e;
    }
    private static PlaybackEvidence unconfirmed(LocalRoute source,long at) {
        PlaybackEvidence e=firstFrame(source,at);
        e.endNormally();
        assertFalse(e.complete());assertEquals(-1,e.earned());
        return e;
    }
    private PlaybackEvidence retry() {
        return PlaybackEvidence.manualRetry(clip,SAVED,unconfirmed(clip,SAVED));
    }
    private void advance(PlaybackEvidence e,long a,long b) {
        e.playing(true);e.rendered();
        e.frame(a*1000,a,clip.durationMs);
        e.frame(b*1000,b,clip.durationMs);
    }

    @Test public void observedBoundaryNeedsExplicitInputAndReplaysOnlyTheTail() {
        PlaybackEvidence old=unconfirmed(clip,SAVED);
        RemoteControls remote=new RemoteControls();
        assertEquals(RemoteControls.Action.NONE,remote.input(23,1,100));
        assertEquals(RemoteControls.Action.TOGGLE,remote.input(23,0,200));
        assertEquals(SAVED,new PlaybackEvidence(clip,SAVED).startMs());
        PlaybackEvidence after=PlaybackEvidence.manualRetry(clip,SAVED,old);
        assertEquals(18_000,after.startMs());
        assertEquals(-1,after.earned());
        assertEquals(-1,after.checkpoint());
        assertEquals(SAVED,after.transferMs());
        assertFalse(after.complete());
    }
    @Test public void differentRouteEpisodeObjectOrCutCannotReuseAttempt() {
        PlaybackEvidence old=unconfirmed(clip,SAVED);
        for(LocalRoute other:new LocalRoute[]{
                route("s1:e2",clip.path,24_000),route("s1:e1",clip.path,24_000),
                route("s1:e2","other.mp4",24_000),
                new LocalRoute("fixture",clip.id,clip.episode,"cut2",24_000,"360",clip.path,null)}) {
            assertEquals(SAVED,PlaybackEvidence.manualRetry(other,SAVED,old).startMs());
        }
    }
    @Test public void noRebaseOnOrdinaryReleaseMissingRenderOrExplicitSeek() {
        PlaybackEvidence disposed=firstFrame(clip,SAVED);
        disposed.release(); disposed.endNormally();
        PlaybackEvidence missing=new PlaybackEvidence(clip,SAVED);
        missing.endNormally();
        PlaybackEvidence sought=firstFrame(clip,SAVED);
        sought.userSeek(23_500);sought.endNormally();
        for(PlaybackEvidence p:new PlaybackEvidence[]{disposed,missing,sought,null}) {
            assertEquals(SAVED,PlaybackEvidence.manualRetry(clip,SAVED,p).startMs());
        }
    }
    @Test public void actualEndAndDifferentStoredRevisionPositionAreNotEligible() {
        PlaybackEvidence completed=firstFrame(clip,SAVED);
        completed.frame(23_288_000,23_288,clip.durationMs);completed.endNormally();
        assertTrue(completed.complete());
        assertEquals(SAVED,PlaybackEvidence.manualRetry(clip,SAVED,completed).startMs());
        assertEquals(0,PlaybackEvidence.manualRetry(clip,0,completed).startMs());
        assertEquals(23_600,PlaybackEvidence.manualRetry(clip,23_600,unconfirmed(clip,SAVED)).startMs());
    }
    @Test public void windowIsBoundedAndNeverNegative() {
        assertEquals(22_799,PlaybackEvidence.manualRetry(clip,22_799,unconfirmed(clip,22_799)).startMs());
        assertEquals(18_000,PlaybackEvidence.manualRetry(clip,22_800,unconfirmed(clip,22_800)).startMs());
        LocalRoute tiny=route("s1:e3","tiny.mp4",1_000);
        PlaybackEvidence t=PlaybackEvidence.manualRetry(tiny,700,unconfirmed(tiny,700));
        assertEquals(0,t.startMs());assertEquals(700,t.transferMs());
    }
    @Test public void allStoredMillisecondsOfTheObservedClipStayInTheirOwnWindow() {
        int rewinds=0;
        for(long saved=0;saved<clip.durationMs;saved++) {
            PlaybackEvidence candidate=PlaybackEvidence.manualRetry(clip,saved,unconfirmed(clip,saved));
            if(candidate.startMs()!=saved)rewinds++;
            assertEquals(saved<22_800?saved:18_000,candidate.startMs());
            assertEquals(saved,candidate.transferMs());
            assertEquals(-1,candidate.checkpoint());
        }
        assertEquals(1_200,rewinds);
    }
    @Test public void replayedFramesEarnMotionWithoutOverwritingLaterStoredRow() {
        PlaybackEvidence p=retry();
        advance(p,18_050,18_150);
        assertEquals(18_150,p.earned());assertEquals(-1,p.checkpoint());
        assertFalse(new HistoryWritePolicy().due(p.checkpoint(),false,true));
        assertEquals(SAVED,p.transferMs());
        p.playing(false);p.playing(true);
        advance(p,23_020,23_100);
        assertEquals(23_100,p.earned());assertEquals(-1,p.checkpoint());
        p.endNormally();assertFalse(p.complete());assertEquals(SAVED,p.transferMs());
    }
    @Test public void verifiedCatchUpCanCompleteAndPersist() {
        PlaybackEvidence p=retry();
        advance(p,18_010,18_120);
        advance(p,23_160,23_333);
        assertEquals(23_333,p.checkpoint());assertEquals(23_333,p.transferMs());
        p.endNormally();assertTrue(p.complete());
    }
    @Test public void userRewindRequiresNewFramesNotAnOldStampOrSingleFrame() {
        PlaybackEvidence p=retry();
        advance(p,18_020,18_100);long old=p.stamp();
        p.userSeek(8_100);
        p.posted(old,18_200_000,18_200,clip.durationMs);
        assertEquals(-1,p.checkpoint());assertEquals(SAVED,p.transferMs());
        p.frame(8_100_000,8_100,clip.durationMs);
        assertEquals(-1,p.checkpoint());
        p.frame(8_180_000,8_180,clip.durationMs);
        assertEquals(8_180,p.checkpoint());assertEquals(8_180,p.transferMs());
        p.endNormally();assertFalse(p.complete());
    }
    @Test public void outageBeforeCatchUpUsesStoredFloorNotTheReplayedFrames() {
        PlaybackEvidence p=retry();
        advance(p,18_020,18_160);
        ResumeGate gate=new ResumeGate();
        assertTrue(gate.hold(8,clip,new DeliveryLoss(() -> true),p.transferMs(),p.startMs()));
        assertEquals(SAVED,gate.offset(clip));
        assertEquals(-1,gate.take(8,clip,1_000,true,false));
        assertEquals(SAVED,gate.take(8,clip,1_000+ResumeGate.STABLE_MS,true,false));
        assertEquals(-1,gate.take(8,clip,3_000,true,false));
    }
    @Test public void advancingClockWithoutCorrelatedFramesDoesNotChangeAnExitRow() {
        PlaybackEvidence p=firstFrame(clip,1_800);
        p.frame(1_916_000,1_916,clip.durationMs);
        HistoryWritePolicy h=new HistoryWritePolicy();
        h.staged(p.checkpoint(),false);
        // Synthetic skew, not an inference about a particular decoder.
        p.frame(1_958_000,4_280,clip.durationMs);
        p.frame(2_041_000,4_923,clip.durationMs);
        p.playing(false);
        assertFalse(h.due(p.checkpoint(),p.complete(),true));
        assertEquals(1_916,p.checkpoint());assertEquals(1_916,h.stagedMs());
        p.playing(true);advance(p,4_970,5_090);
        assertTrue(h.due(p.checkpoint(),p.complete(),true));
    }
    @Test public void failedTailReplayDoesNotStackRewindsOrTakeOldFrames() {
        PlaybackEvidence first=firstFrame(clip,SAVED);
        long old=first.stamp();first.endNormally();
        PlaybackEvidence second=PlaybackEvidence.manualRetry(clip,SAVED,first);
        first.posted(old,23_300_000,23_300,clip.durationMs);
        assertEquals(-1,first.earned());assertEquals(-1,second.checkpoint());
        second.rendered();second.endNormally();
        assertEquals(SAVED,PlaybackEvidence.manualRetry(clip,SAVED,second).startMs());
    }

    // Two actual B18 stops: saved 23,916 ms, then earned 23,898 or 23,913.
    // A second explicit OK must repeat the same bounded tail, never auto-play
    // or publish less than the start that was originally earned.
    private PlaybackEvidence replayWithProof(long saved,long finalMs) {
        PlaybackEvidence v=PlaybackEvidence.manualRetry(clip,saved,unconfirmed(clip,saved));
        advance(v,18_040,18_120);
        advance(v,finalMs-97,finalMs);
        return v;
    }
    @Test public void secondManualRetryUsesSameWindowAfterBothObservedShortfalls() {
        long stored=23_916;
        for(long actual:new long[]{23_898,23_913}) {
            PlaybackEvidence prior=replayWithProof(stored,actual);
            prior.endNormally();
            assertEquals(actual,prior.earned());
            assertFalse(prior.complete());assertEquals(-1,prior.checkpoint());
            PlaybackEvidence next=PlaybackEvidence.manualRetry(clip,stored,prior);
            assertEquals(18_000,next.startMs());assertEquals(stored,next.transferMs());
            assertFalse(next.complete());assertEquals(-1,next.checkpoint());
            assertFalse(new HistoryWritePolicy().due(prior.checkpoint(),prior.complete(),true));
        }
    }
    @Test public void protectedRetryCannotMoveEarlierOrMistakeAStalePositionForCompletion() {
        long stored=23_916;
        PlaybackEvidence current=PlaybackEvidence.manualRetry(clip,stored,unconfirmed(clip,stored));
        for(int n=0;n<16;n++) {
            assertEquals(18_000,current.startMs());
            assertEquals(-1,current.checkpoint());assertEquals(-1,current.earned());
            advance(current,18_030,18_120);advance(current,23_770,23_915);
            long previousSerial=current.stamp();current.endNormally();
            current.posted(previousSerial,23_949_000,23_949,clip.durationMs);
            assertEquals(23_915,current.earned());assertFalse(current.complete());
            assertEquals(-1,current.checkpoint());assertEquals(stored,current.transferMs());
            current=PlaybackEvidence.manualRetry(clip,stored,current);
        }
        advance(current,18_030,18_120);advance(current,23_870,23_925);
        current.endNormally();
        assertTrue(current.complete());assertEquals(23_925,current.checkpoint());
        assertEquals(0,PlaybackEvidence.manualRetry(clip,0,current).startMs());
    }
    @Test public void anotherRetryRequiresSameGuardRouteAndSavedPosition() {
        long stored=23_916;
        PlaybackEvidence v=replayWithProof(stored,23_913);v.endNormally();
        for(LocalRoute other:new LocalRoute[]{route("s1:e2",clip.path,24_000),
                route("s1:e1",clip.path,24_000),route("s1:e2","other.mp4",24_000)}) {
            assertEquals(stored,PlaybackEvidence.manualRetry(other,stored,v).startMs());
        }
        for(long other:new long[]{0,22_999,23_915,23_917})
            assertEquals(other,PlaybackEvidence.manualRetry(clip,other,v).startMs());
        PlaybackEvidence ordinary=firstFrame(clip,18_000);
        advance(ordinary,18_125,18_225);advance(ordinary,23_770,23_913);ordinary.endNormally();
        assertEquals(stored,PlaybackEvidence.manualRetry(clip,stored,ordinary).startMs());
    }
    @Test public void retryForbidsInterruptedEarlyStaleOrManuallySoughtReplays() {
        long stored=23_916;
        PlaybackEvidence early=replayWithProof(stored,22_799);early.endNormally();
        PlaybackEvidence stopped=replayWithProof(stored,23_913);stopped.release();stopped.endNormally();
        PlaybackEvidence manual=replayWithProof(stored,23_913);manual.userSeek(18_000);manual.endNormally();
        PlaybackEvidence stale=replayWithProof(stored,23_913);stale.seek(23_500);stale.endNormally();
        for(PlaybackEvidence prior:new PlaybackEvidence[]{early,stopped,manual,stale}) {
            assertFalse(prior.complete());assertEquals(-1,prior.checkpoint());
            assertEquals(stored,PlaybackEvidence.manualRetry(clip,stored,prior).startMs());
        }
    }
}
