package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;

public final class HistoryWritePolicyTest {
    @Test public void noEvidenceDoesNotBecomeARecord() {
        HistoryWritePolicy c=new HistoryWritePolicy();
        assertFalse(c.due(-1,false,false));
        assertFalse(c.due(0,true,true));
        assertTrue(c.due(1,false,false));
    }

    @Test public void onePauseDoesNotBecomeFourDifferentRevisions() {
        HistoryWritePolicy c=new HistoryWritePolicy();
        c.staged(1_750,false);
        assertTrue(c.due(4_458,false,true));
        c.staged(4_458,false);
        assertFalse(c.due(4_458,false,true)); // media listener
        assertFalse(c.due(4_458,false,true)); // onPause
        assertFalse(c.due(4_458,false,true)); // disposal
        assertFalse(c.due(4_458,false,false));
    }

    @Test public void periodicSamplesAndLastFractionHaveDifferentBudgets() {
        HistoryWritePolicy c=new HistoryWritePolicy();
        c.staged(700,false);
        assertFalse(c.due(2_699,false,false));
        assertTrue(c.due(2_700,false,false));
        assertTrue(c.due(701,false,true));
    }

    @Test public void completionStillWinsAtTheSameClock() {
        HistoryWritePolicy c=new HistoryWritePolicy();
        c.staged(29_850,false);
        assertTrue(c.due(29_850,true,true));
        c.staged(29_850,true);
        assertFalse(c.due(29_850,true,true));
    }

    @Test public void confirmedBackwardMotionIsNotClampedToTheLargerPosition() {
        HistoryWritePolicy c=new HistoryWritePolicy();
        c.staged(14_000,false);
        assertTrue(c.due(4_000,false,false));
        assertTrue(c.due(13_999,false,true));
        assertFalse(c.due(13_999,false,false));
    }

    @Test public void refusedWriteDoesNotChangeCheckpoint() {
        HistoryWritePolicy c=new HistoryWritePolicy();
        assertTrue(c.due(1_200,false,false));
        // A failing storage adapter does not call staged().
        assertTrue(c.due(1_200,false,true));
        c.staged(1_200,false);
        assertFalse(c.due(1_200,false,true));
        assertTrue(new HistoryWritePolicy().due(1_200,false,true));
    }

    @Test public void dirtySeekAndOldCallbacksCannotReplaceAnEarnedPause() {
        long duration=48_000;
        LocalRoute r=new LocalRoute("fixture","tv:example","s1:e1","cutA",duration,"line","mock.mp4",null);
        PlaybackEvidence p=new PlaybackEvidence(r,0);
        HistoryWritePolicy c=new HistoryWritePolicy();
        p.playing(true);
        p.rendered();
        p.frame(110_000,110,duration);
        p.frame(190_000,190,duration);
        assertEquals(190,p.earned());
        c.staged(p.earned(),p.complete());
        long old=p.stamp();
        p.seek(32_000);
        p.posted(old,700_000,700,duration);
        p.frame(31_980_000,31_980,duration);
        assertFalse(c.due(p.earned(),p.complete(),true));
        p.frame(32_060_000,32_060,duration);
        assertEquals(32_060,p.earned());
        assertTrue(c.due(p.earned(),p.complete(),true));
    }

    @Test public void boundaryStormMatchesFirstLastAndNormalSampling() {
        HistoryWritePolicy c=new HistoryWritePolicy();
        long expected=-1,actual=-1;
        int requests=0,staged=0;
        // 120 s of earned samples, each simulated pause causes four listeners.
        for(long ms=100;ms<=120_000;ms+=100) {
            boolean boundary=ms%2_700==0;
            boolean complete=ms==120_000;
            if(expected<0||ms-expected>=2_000||boundary||complete){
                expected=ms;
                requests+=boundary?4:1;
            }
            for(int i=0;i<(boundary?4:1);i++) {
                if(c.due(ms,complete,boundary||complete)){
                    c.staged(ms,complete);
                    actual=ms;
                    staged++;
                }
            }
            assertEquals(expected,actual);
        }
        assertEquals(120_000,actual);
        assertEquals(3*(120_000/2_700),requests-staged);
    }
}
