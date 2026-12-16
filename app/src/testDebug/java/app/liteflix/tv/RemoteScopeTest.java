package app.liteflix.tv;

import org.junit.Test;
import static app.liteflix.tv.RemoteControls.Action;
import static app.liteflix.tv.RemoteControls.Layer;
import static org.junit.Assert.*;

public final class RemoteScopeTest {
    private RemoteControls routes(long token,int current,int size) {
        RemoteControls r=new RemoteControls();
        r.sourceChanged(token,0);
        r.input(20,0,1);
        for(int i=0;i<3;i++)r.input(22,0,2+i);
        assertEquals(Action.CHOOSE_ROUTE,r.input(23,0,10));
        r.choose(Action.CHOOSE_ROUTE,current,size);
        return r;
    }
    @Test public void mediaNextInvalidatesOldLineChooserAndRetainsParent() {
        RemoteControls r=routes(7,0,3);
        r.input(20,0,21);r.input(20,0,22);assertEquals(2,r.choice);
        assertEquals(Action.NEXT,r.input(87,0,24));
        r.sourceChanged(8,30);
        assertEquals(Layer.BAR,r.layer);assertEquals(4,r.focus);
        assertNull(r.chooserKind);assertEquals(0,r.count);assertEquals(-1,r.choice);
        assertNull(r.take(8,2,1));
        assertEquals(Action.CHOOSE_ROUTE,r.input(23,0,35));
        r.choose(Action.CHOOSE_ROUTE,0,1);
        assertEquals(0,r.choice);assertEquals(1,r.count);
        r.input(20,0,40);assertEquals(0,r.choice);
        assertEquals(Action.NONE,r.input(4,0,45));assertEquals(Layer.BAR,r.layer);
        assertEquals(4,r.focus);assertEquals(Action.NONE,r.input(4,0,46));assertEquals(Layer.HIDDEN,r.layer);
        assertEquals(Action.EXIT,r.input(4,0,47));
    }
    @Test public void oldPromptCannotApplyToDifferentEpisodeOfEqualSize() {
        RemoteControls r=routes(8,1,2);
        assertEquals(Action.CONFIRM,r.input(23,0,15));
        r.sourceChanged(9,17);
        assertNull(r.take(9,2,2));assertNull(r.take(8,2,2));
        r.choose(Action.CHOOSE_ROUTE,0,2);r.input(23,0,19);
        r.sourceChanged(8,20);
        assertNull(r.take(8,2,2)); // stale callback cannot steal newer confirmation
        assertEquals(0,r.take(9,2,2).index);
    }
    @Test public void activationIsSingleUseAndBoundToSlotCount() {
        RemoteControls r=routes(10,1,3);
        assertEquals(Action.CONFIRM,r.input(23,0,15));
        RemoteControls.Selection hit=r.take(10,2,3);
        assertNotNull(hit);assertEquals(1,hit.index);assertEquals(Action.CHOOSE_ROUTE,hit.kind);
        assertNull(r.take(10,2,3));
        r.choose(Action.CHOOSE_ROUTE,2,3);r.input(23,0,20);
        assertNull(r.take(10,2,2));
        r.choose(Action.CHOOSE_ROUTE,2,3);r.input(23,0,23);
        r.choose(Action.CHOOSE_EPISODE,1,2);
        assertNull(r.take(10,2,3));
        assertEquals(3,r.focus);
    }
    @Test public void menuCheckBeforePaintAndClickHandlesShrinkingOrEmptyLines() {
        for (int count:new int[]{0,1,10}){
            RemoteControls r=routes(1,4,5);
            r.validate(1,2,count,35);assertEquals(Layer.BAR,r.layer);
            assertEquals(4,r.focus);assertNull(r.chooserKind);assertEquals(-1,r.choice);
            assertFalse(r.expire(4734));assertTrue(r.expire(4735));
        }
    }
    @Test public void bufferingReplacementAndBackDoNotCommitOldRow() {
        RemoteControls r=routes(11,1,5);
        r.validate(12,3,5,55);assertEquals(Layer.BAR,r.layer);
        assertNull(r.take(12,3,5));
        r.choose(Action.CHOOSE_EPISODE,1,3);r.input(22,0,70);
        assertEquals(Action.NONE,r.input(111,0,71));assertNull(r.take(12,3,5));
        assertEquals(Action.CHOOSE_EPISODE,r.input(23,0,72));
        r.choose(Action.CHOOSE_EPISODE,1,3);
        assertEquals(1,r.choice);assertEquals(Action.PREVIOUS,r.input(88,0,73));
        r.sourceChanged(13,74);assertEquals(Layer.BAR,r.layer);
        assertEquals(3,r.focus);assertNull(r.chooserKind);
    }
    @Test public void unrelatedKeysArePassedThroughInBothViewsEvenOnRepeat() {
        AirRemote a=new AirRemote();
        a.input(82,0);a.input(20,0);
        RemoteControls r=routes(2,1,3);
        for(int key:new int[]{0,3,24,25,26,27,79,84,86,164,187,219,224,231,289}) {
            assertFalse(AirRemote.handles(key));assertFalse(RemoteControls.handles(key));
            for(int rep=0;rep<2;rep++){
                assertEquals(AirRemote.Action.OTHER,a.input(key,rep));
                assertEquals(Action.NONE,r.input(key,rep,900));
            }
        }
        assertTrue(a.menu);assertEquals(1,a.focus);assertEquals(0,a.channel);
        assertEquals(Layer.CHOOSER,r.layer);assertEquals(1,r.choice);
        assertEquals(4710,r.hideAt);
        assertTrue(AirRemote.handles(166));assertFalse(RemoteControls.handles(166));
        assertFalse(AirRemote.handles(90));assertTrue(RemoteControls.handles(90));
    }
    @Test public void slowSetupPreservesTheReturnButtonButOldEventCannotExtendIt() {
        RemoteControls r=routes(1,0,5);r.sourceChanged(2,100);
        r.afterSetup(2,6100);
        assertEquals(4,r.focus);assertFalse(r.expire(10799));
        r.afterSetup(1,10800);assertTrue(r.expire(10800));
        assertEquals(Layer.HIDDEN,r.layer);
        r.input(20,0,12010);assertEquals(4,r.focus);assertEquals(Layer.BAR,r.layer);
    }
    @Test public void revalidateAllOldAndNewLineCounts() {
        int combinations=0;
        for (int old=1;old<=8;old++)for (int next=1;next<=8;next++)
            for (int i=0;i<old;i++)for(int j=0;j<next;j++){
                RemoteControls r=routes(1,i,old);
                r.input(23,0,50);
                r.sourceChanged(2,60);
                assertNull(r.take(2,3,next));
                r.choose(Action.CHOOSE_ROUTE,j,next);r.validate(2,3,next,70);
                assertEquals(j,r.choice);assertEquals(next,r.count);
                assertEquals(Action.CONFIRM,r.input(66,0,80));
                assertEquals(j,r.take(2,3,next).index);combinations++;
            }
        assertEquals(1296,combinations);
    }
}
