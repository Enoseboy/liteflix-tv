package app.liteflix.tv;

import static app.liteflix.tv.AirRemote.Action;
import static org.junit.Assert.*;
import org.junit.Test;

public final class AirRemoteTest {
    @Test public void listNeedsConfirmationAndPreservesSelectedChannelWhenDismissed() {
        AirRemote r=new AirRemote();
        r.input(23,0);assertTrue(r.menu);r.input(20,0);assertEquals(1,r.focus);
        assertEquals(0,r.channel);r.input(4,0);assertFalse(r.menu);assertEquals(0,r.focus);
        r.input(82,0);r.input(20,0);assertEquals(Action.SELECT,r.input(23,0));assertEquals(1,r.channel);
        r.input(23,0);assertEquals(1,r.focus);assertEquals(Action.NONE,r.input(23,0));
        assertEquals(Action.EXIT,r.input(4,0));
    }
    @Test public void retryOrChangeDoesNotExitScreen() {
        AirRemote r=new AirRemote();r.failed=true;
        assertEquals(Action.REFRESH,r.input(23,0));assertFalse(r.failed);
        r.failed=true;assertEquals(Action.SELECT,r.input(20,0));assertEquals(1,r.channel);
        assertFalse(r.failed);assertFalse(r.paused);
    }
    @Test public void transportPausesAndRecoversToLiveEdge() {
        AirRemote r=new AirRemote();assertEquals(Action.PAUSE,r.input(127,0));assertTrue(r.paused);
        assertEquals(Action.RESUME,r.input(23,0));assertFalse(r.paused);
        assertEquals(Action.NONE,r.input(19,1));assertEquals(0,r.channel);
        assertEquals(Action.SELECT,r.input(167,0));assertEquals(1,r.channel);
        assertEquals(Action.SELECT,r.input(166,0));assertEquals(0,r.channel);
    }
}
