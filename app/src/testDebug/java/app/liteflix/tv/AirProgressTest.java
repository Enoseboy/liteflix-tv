package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;

public final class AirProgressTest {
    private final PlaybackWatch watch=new PlaybackWatch(18000);
    private final AirProgress proof=new AirProgress(watch);
    private AirProgress.Evidence frame(long now,long pts){
        return proof.frame(now,pts,true,true,true);
    }
    @Test public void requireOneContinuousSecond() {
        watch.begin(0,false);
        assertEquals(AirProgress.Evidence.NONE,frame(100,4000000L));
        for(int i=1;i<=11;i++){
            AirProgress.Evidence evidence=frame(100+i*100,4000000L+i*100000L);
            assertEquals(i==10?AirProgress.Evidence.CONFIRMED:AirProgress.Evidence.ADVANCING,evidence);
            assertEquals(i>=10,proof.confirmed());
        }
        assertEquals(1000000L,proof.durationUs());
        proof.interrupt();assertFalse(proof.confirmed());
    }
    @Test public void repeatedReorderedAndResetFramesNeverAccumulate() {
        watch.begin(0,false);
        long i=1;
        for(int cycle=0;cycle<10;cycle++)
            for(long pts:new long[]{0,100000,400000,500000,500000,400000,900000,9900000,0}) {
                frame(i++,pts);assertFalse(proof.confirmed());
            }
    }
    @Test public void firstFrameNonLiveOrPausedIsNotMotion() {
        watch.begin(0,false);
        frame(0,1000);
        assertEquals(AirProgress.Evidence.NONE,proof.frame(200,100000,false,true,true));
        assertEquals(AirProgress.Evidence.NONE,proof.frame(500,200000,true,false,true));
        assertEquals(AirProgress.Evidence.NONE,proof.frame(600,300000,true,true,false));
        frame(800,400000);
        assertFalse(watch.started());assertFalse(proof.confirmed());
        assertEquals(AirProgress.Evidence.NONE,frame(18000,500000));
        assertFalse(watch.started());assertTrue(watch.due(18000));
    }
}
