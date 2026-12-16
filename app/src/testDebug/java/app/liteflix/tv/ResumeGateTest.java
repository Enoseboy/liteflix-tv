package app.liteflix.tv;

import static org.junit.Assert.*;
import java.io.FileNotFoundException;
import java.io.IOException;
import org.junit.Test;

public final class ResumeGateTest {
    private static final LocalRoute[] SECOND=BundledSamples.resolve(BundledSamples.ID,"s1:e2");
    private static final LocalRoute FIRST=BundledSamples.resolve(BundledSamples.ID,"s1:e1")[0];
    private final ResumeGate gate=new ResumeGate();
    private boolean online;
    private final DeliveryLoss loss=new DeliveryLoss(()->online);
    private void interrupted(){assertTrue(gate.hold(22,SECOND[0],loss,4120,300));}
    private long consume(long now){return gate.take(22,SECOND[0],now,true,false);}
    @Test public void onlyExplicitOriginOutageIsRecognized() {
        assertNull(DeliveryLoss.from(null));
        assertNull(DeliveryLoss.from(new IOException("delivery-interrupted")));
        assertNull(DeliveryLoss.from(new FileNotFoundException("offline")));
        assertNull(DeliveryLoss.from(new IllegalArgumentException("bad source")));
        assertSame(loss,DeliveryLoss.from(new IOException("media-error",new IOException(loss))));
        Throwable deep=loss;
        for(int i=0;i<10;i++)deep=new IOException(deep);
        assertNull(DeliveryLoss.from(deep));
        assertFalse(gate.hold(1,FIRST,null,0,0));
        assertFalse(gate.hold(1,null,loss,0,0));
        assertFalse(gate.pending());
    }
    @Test public void outageIgnoresElapsedOfflineTimeAndWaitsForAStableReturn() {
        interrupted();
        assertEquals(-1,consume(0));assertEquals(-1,consume(600_000));
        assertFalse(gate.connected());
        online=true;
        assertEquals(-1,consume(600_050));assertTrue(gate.connected());
        assertEquals(-1,consume(600_940));
        online=false;assertEquals(-1,consume(600_949));
        online=true;assertEquals(-1,consume(601_000));
        assertEquals(-1,consume(601_899));
        assertEquals(4120,consume(601_900));
        assertFalse(gate.pending());
        assertEquals(-1,consume(610_000));
    }
    @Test public void pausedForegroundDoesNotAutoPlayAndBackgroundCannotWarmTheGate() {
        interrupted();online=true;
        assertEquals(-1,gate.take(22,SECOND[0],100,false,false));
        assertFalse(gate.connected());
        assertEquals(-1,gate.take(22,SECOND[0],3000,true,true));
        assertTrue(gate.connected());
        assertEquals(-1,gate.take(22,SECOND[0],6000,true,true));
        assertEquals(-1,gate.take(22,SECOND[0],6300,false,false));
        assertFalse(gate.connected());
        assertEquals(-1,gate.take(22,SECOND[0],7000,true,true));
        assertEquals(-1,gate.take(22,SECOND[0],8000,true,true));
        assertEquals(4120,consume(8020));
    }
    @Test public void routeGenerationOrEpisodeChangeDropsOldDeliveryEvent() {
        interrupted();online=true;
        assertEquals(-1,consume(5));
        assertEquals(-1,gate.take(23,SECOND[0],950,true,false));
        assertFalse(gate.pending());assertEquals(-1,consume(1000));
        interrupted();assertEquals(-1,consume(50));
        assertEquals(-1,gate.take(22,SECOND[1],1000,true,false));
        assertFalse(gate.pending());assertEquals(-1,consume(1010));
        interrupted();assertEquals(-1,consume(100));
        assertEquals(-1,gate.take(22,FIRST,1050,true,false));
        assertFalse(gate.pending());
    }
    @Test public void delayedOldTimerCannotEraseNewWaitingGeneration() {
        interrupted();online=true;
        assertEquals(-1,consume(50));
        assertEquals(-1,gate.take(21,FIRST,1700,true,false));
        assertTrue(gate.pending());assertTrue(gate.connected());
        assertEquals(4120,consume(1701));
    }
    @Test public void duplicateSignalDoesNotCreateAutomaticReconnectLoop() {
        interrupted();assertFalse(gate.hold(22,SECOND[0],loss,23000,0));
        online=true;assertEquals(-1,consume(0));assertEquals(4120,consume(999));
        assertFalse(gate.hold(23,SECOND[0],loss,999,900));
        gate.discard();assertFalse(gate.hold(24,SECOND[1],loss,8000,0));
        gate.proved();interrupted();
        assertEquals(-1,consume(1000));assertEquals(4120,consume(2000));
        gate.fresh();interrupted();
    }
    @Test public void onlyConfirmedOrPreviouslyTrustedPositionsTransferToSameCut() {
        interrupted();
        assertEquals(4120,gate.offset(SECOND[0]));assertEquals(4120,gate.offset(SECOND[1]));
        assertEquals(0,gate.offset(FIRST));assertEquals(0,gate.offset(null));
        LocalRoute alternate=new LocalRoute("signal",SECOND[0].id,"s1:e2","other",24000,"sd","x.mp4",null);
        assertEquals(0,gate.offset(alternate));
        gate.discard();assertEquals(0,gate.offset(SECOND[0]));
        assertTrue(gate.hold(31,SECOND[0],loss,-1,10000));
        assertEquals(10000,gate.offset(SECOND[1]));
        gate.discard();assertTrue(gate.hold(32,SECOND[0],loss,24000,-1));
        assertEquals(0,gate.offset(SECOND[0]));
    }
    @Test public void pendingSeekNeverBecomesResumePoint() {
        PlaybackEvidence proof=new PlaybackEvidence(SECOND[0],0);
        proof.rendered();proof.playing(true);
        proof.frame(750_000,750,24000);proof.frame(850_000,850,24000);
        proof.seek(13000);proof.frame(13000000,13000,24000);
        assertEquals(850,proof.earned());
        assertTrue(gate.hold(22,SECOND[0],loss,proof.earned(),0));proof.release();
        online=true;assertEquals(-1,consume(0));assertEquals(850,consume(900));
        proof.frame(13080000,13080,24000);assertEquals(850,proof.earned());
    }
    @Test public void cancelDiscardsEvenIfSignalHasAlreadyReturned() {
        interrupted();online=true;
        assertEquals(-1,consume(100));
        gate.discard();assertEquals(-1,consume(5000));
        interrupted();assertEquals(-1,consume(8000));
        assertEquals(-1,consume(7500));
        assertEquals(-1,consume(8399));assertEquals(4120,consume(8400));
    }
}
