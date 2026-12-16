package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlaybackWatchTest {
    private PlaybackWatch watch() {
        return new PlaybackWatch(StartPolicy.timeoutMs(true,false,"generic_x86","AOSP TV on x86"));
    }
    @Test public void initialDeadlineStartsAtPrepareAndDoesNotMoveOnBufferOrSeek() {
        PlaybackWatch c=watch();
        assertFalse(c.due(600000));assertFalse(c.accept(600000));
        c.begin(605000,false);
        for(long i=605000;i<623000;i+=100) {
            c.pause(i,false);c.seek(i);
            assertFalse(c.due(i));
        }
        assertTrue(c.due(623000));assertFalse(c.accept(623000));assertFalse(c.started());
    }
    @Test public void progressAloneAdvancesDeadline() {
        PlaybackWatch c=watch();c.begin(100,false);
        assertTrue(c.accept(18100-1));assertTrue(c.started());
        assertFalse(c.due(36098));assertTrue(c.due(36099));assertFalse(c.accept(36100));
    }
    @Test public void userPauseAndAudioSuppressionConsumeNoBudget() {
        PlaybackWatch c=watch();c.begin(100,false);
        c.pause(8100,true);c.pause(12000,true);
        assertFalse(c.accept(12700));assertFalse(c.due(93000));assertEquals(8000,c.elapsed(93000));
        c.pause(100100,false);c.pause(109100,false);
        assertFalse(c.due(110099));assertEquals(17999,c.elapsed(110099));
        assertTrue(c.due(110100)); assertEquals(18000,c.elapsed(110100));
    }
    @Test public void newLineStartsCleanEvenIfPreviousLineHadProgress() {
        PlaybackWatch c=watch();c.begin(10,false);c.accept(1000);
        c.begin(2200,true);assertFalse(c.started());assertFalse(c.due(99999));
        c.pause(100000,false);c.seek(117000);assertTrue(c.due(118000));
    }
    @Test public void pausedSeekCanRestartPlaybackAfterEarnedMotionButNotReviveExpiredAttempt() {
        PlaybackWatch c=watch();c.begin(0,false);assertTrue(c.accept(300));
        c.pause(10000,true);c.seek(20000);c.pause(45000,false);
        assertFalse(c.due(62999));assertTrue(c.due(63000));
        c.seek(63001);assertTrue(c.due(63001));
    }
}
