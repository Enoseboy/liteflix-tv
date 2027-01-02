package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;

public class VodRecoveryTest {
    private final VodRecovery policy = new VodRecovery();
    private static PlaybackRoute line(String id, long duration) {
        return new PlaybackRoute("film","s1:e1",id,id,"main",id,"HLS",
                "https://media.example/"+id+".m3u8",duration);
    }
    private final PlaybackRoute a=line("a",2744100), b=line("b",0), c=line("c",2744100);

    @Test public void transferAfter403() {
        PlaybackEvidence source=new PlaybackEvidence(a,313000);
        source.rendered(); source.playing(true);
        source.frame(313000000L,313000,2744100);
        source.frame(313200000L,313200,2744100);
        int next=policy.next(new PlaybackRoute[]{a,b},0,source.transferMs(),source.durationMs());
        assertEquals(1,next);
        PlaybackEvidence backup=new PlaybackEvidence(b,source.transferMs());
        assertEquals(313200,backup.startMs());
        assertEquals(-1,backup.checkpoint());
    }
    @Test public void skipOtherCutsAndDuplicate() {
        PlaybackRoute[] routes={a,a,line("ff",2712400),line("ry",2623900),c};
        assertEquals(4,policy.next(routes,0,313200,2744100));
        assertEquals(-1,policy.next(routes,4,313200,2744100));
    }
    @Test public void checkDurationWhenReady() {
        policy.next(new PlaybackRoute[]{a,b},0,313200,2744100);
        assertFalse(policy.matches(2623900));
        assertFalse(policy.matches(-1));
        assertTrue(policy.matches(2744100));
    }
    @Test public void rejectPreviewAndOtherEpisode() {
        PlaybackRoute wrong=new PlaybackRoute("film","s1:e2","z","z","main","HD","HLS","https://media.example/z",0);
        assertEquals(-1,policy.next(new PlaybackRoute[]{a,wrong,line("trailer",0)},0,0,0));
    }
    @Test public void noLoopOrThirdBackup() {
        PlaybackRoute[] routes={a,b,c,line("d",0)};
        assertEquals(1,policy.next(routes,0,0,0));
        assertEquals(2,policy.next(routes,1,0,0));
        assertEquals(-1,policy.next(routes,2,0,0));
    }
    @Test public void pinnedThenNewEpisode() {
        policy.reset(true);
        assertEquals(-1,policy.next(new PlaybackRoute[]{a,b},0,0,0));
        policy.reset(false);
        assertEquals(1,policy.next(new PlaybackRoute[]{a,b},0,0,0));
    }
    @Test public void bufferPolicy() {
        assertEquals(2500,policy.startupMs()); assertEquals(5000,policy.rebufferMs());
        policy.next(new PlaybackRoute[]{a,b},0,0,0);
        assertEquals(6000,policy.startupMs()); assertEquals(10000,policy.rebufferMs());
        policy.reset(false); assertEquals(2500,policy.startupMs());
    }
    @Test public void pauseFreezesDeadline() {
        PlaybackWatch w=new PlaybackWatch(18000);
        w.begin(0,false); w.pause(1000,true);
        assertFalse(w.due(65000)); w.pause(65000,false);
        assertFalse(w.due(81999)); assertTrue(w.due(82000));
    }
    @Test public void unknownCutWithProgressIsNotSafe() {
        assertEquals(-1,policy.next(new PlaybackRoute[]{b,a},0,313200,0));
    }

    @Test public void nearTailRejectsShorterCutBeforeSwitch() {
        PlaybackRoute shortCut=line("short",2740000);
        assertEquals(2,policy.next(new PlaybackRoute[]{a,shortCut,c},0,2740200,2744100));
    }
    @Test public void lateMetadataCannotClampSavedPositionToEnd() {
        assertEquals(1,policy.next(new PlaybackRoute[]{a,b},0,2739500,2744100));
        assertFalse(policy.matches(2740000));
        assertTrue(policy.matches(2744100));
        policy.reset(false);
        assertTrue(policy.matches(2740000));
    }
}
