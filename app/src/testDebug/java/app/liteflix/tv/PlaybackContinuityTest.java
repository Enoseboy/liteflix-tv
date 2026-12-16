package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;

/** A prior segment remains a valid recovery point, never proof of the new segment's end. */
public final class PlaybackContinuityTest {
    private static final long DURATION = 48000;
    private static PlaybackEvidence start(long at) {
        LocalRoute r=new LocalRoute("fixture","tv:example","s1:e1","cutA",DURATION,"line","mock.mp4",null);
        PlaybackEvidence p=new PlaybackEvidence(r,at);
        p.playing(true);
        p.rendered();
        return p;
    }
    private static void frames(PlaybackEvidence p,long from) {
        p.frame(from*1000,from,DURATION);
        p.frame((from+80)*1000,from+80,DURATION);
    }

    @Test public void longRunOfOldFramesAfterSeekCannotRetargetPlayback() {
        PlaybackEvidence p=start(0);
        frames(p,200);
        p.seek(22000);
        for(long i=300;i<6000;i+=160) frames(p,i);
        assertEquals(280,p.earned());
        frames(p,22000);
        assertEquals(22080,p.earned());
    }
    @Test public void resumedEpisodeMustNotRestartHistoryAtZeroWithoutASeek() {
        PlaybackEvidence p=start(38000);
        frames(p,50);frames(p,220);frames(p,400);
        assertEquals(-1,p.earned());
        frames(p,38000);
        assertEquals(38080,p.earned());
    }
    @Test public void oldTailAndPrematureEndAfterRewindDoNotComplete() {
        PlaybackEvidence p=start(47000);
        frames(p,47000);
        p.seek(5000);
        p.frame(5000000,5000,DURATION);
        p.endNormally();
        assertFalse(p.complete());
        assertEquals(47080,p.earned());
    }
    @Test public void newTailAfterRewindCanComplete() {
        PlaybackEvidence p=start(47000);
        frames(p,47000);
        p.seek(5000);
        frames(p,5000);
        assertEquals(5080,p.earned());
        p.seek(46800);
        frames(p,46800);
        p.playing(false);
        p.endNormally();
        assertTrue(p.complete());
    }
    @Test public void oneFrameBeforePauseAndOneAfterNeverFormAPair() {
        PlaybackEvidence p=start(0);
        p.frame(120000,120,DURATION);
        p.playing(false);
        p.playing(true);
        p.frame(200000,200,DURATION);
        assertEquals(-1,p.earned());
        p.frame(280000,280,DURATION);
        assertEquals(280,p.earned());
    }
    @Test public void frozenClockAndBackwardTicksDoNotEarn() {
        PlaybackEvidence p=start(0);
        p.frame(120000,300,DURATION);
        p.frame(200000,300,DURATION);
        p.frame(280000,250,DURATION);
        assertEquals(-1,p.earned());
        frames(p,360);
        assertEquals(440,p.earned());
    }
    @Test public void backwardPtsCannotLowerTimeExceptAfterRealDiscontinuity() {
        PlaybackEvidence p=start(16000);
        frames(p,16000);
        frames(p,15600); frames(p,15760);
        assertEquals(16080,p.earned());
        p.seek(15600);frames(p,15600);
        assertEquals(15680,p.earned());
    }
    @Test public void delayedSingleOutlierDoesNotEraseNormalTail() {
        PlaybackEvidence p=start(47000);
        frames(p,47000);
        p.frame(1000000,47085,DURATION);
        p.playing(false);p.endNormally();
        assertTrue(p.complete());
    }
    @Test public void holdingForwardCannotEvadeNoMotionForever() {
        PlaybackWatch w=new PlaybackWatch(18000);
        w.begin(1000,false);assertTrue(w.accept(1300));
        w.seek(2000);
        for(long i=2200;i<20000;i+=200)w.seek(i);
        assertFalse(w.due(19999));assertTrue(w.due(20000));
        assertFalse(w.accept(20001));
    }
    @Test public void newMotionRestoresOnlyOneSeekGrace() {
        PlaybackWatch w=new PlaybackWatch(18000);
        w.begin(0,false);w.accept(400);
        w.seek(1000);w.seek(1100);w.seek(1300);
        assertTrue(w.accept(15000));
        w.seek(25000);w.seek(39000);
        assertFalse(w.due(42999));assertTrue(w.due(43000));
    }
    @Test public void pausingAnExpiredAttemptCannotReviveItBySeek() {
        PlaybackWatch w=new PlaybackWatch(18000);
        w.begin(0,false);w.accept(400);
        w.pause(18401,true);w.seek(20000);
        w.pause(24000,false);
        assertTrue(w.due(24000));assertFalse(w.accept(24001));
    }
    @Test public void capturedOldFramesNeverJoinAnAdjacentSeek() {
        PlaybackEvidence p=start(0);
        long prior=p.stamp();
        frames(p,1000);
        p.seek(1350);
        long active=p.stamp();
        assertNotEquals(prior,active);
        p.posted(active,1350000,1350,DURATION);
        p.posted(prior,1430000,1430,DURATION);
        assertEquals(1080,p.earned());
        p.posted(active,1460000,1460,DURATION);
        assertEquals(1460,p.earned());
    }
    @Test public void queuedFramesFromBeforePauseCannotComplete() {
        PlaybackEvidence p=start(47000);
        long prior=p.stamp();
        p.playing(false);p.playing(true);
        p.posted(prior,47000000,47000,DURATION);
        p.posted(prior,47080000,47080,DURATION);
        p.endNormally();
        assertFalse(p.complete());
        assertEquals(-1,p.earned());
    }
    @Test public void stallFollowedByGenuineAdvancingFramesIsAllowed() {
        PlaybackEvidence p=start(0);frames(p,80);
        p.playing(false);p.playing(true);
        p.frame(3950000,3950,DURATION);
        assertEquals(160,p.earned());
        p.frame(4030000,4030,DURATION);
        assertEquals(4030,p.earned());
    }
}
