package app.liteflix.tv;

import org.junit.Test;
import static org.junit.Assert.*;
import static app.liteflix.tv.RemoteControls.Action;
import static app.liteflix.tv.RemoteControls.Layer;

public final class NativeBoundaryTest {
    private LocalRoute first() { return BundledSamples.resolve("tv:lf-local-signal","s1:e1")[0]; }
    private PlaybackEvidence proof() { return new PlaybackEvidence(first(),0); }
    private void move(PlaybackEvidence p) {
        p.rendered();p.playing(true);
        p.frame(200000,200,48000);p.frame(285000,285,48000);
    }
    @Test public void onlyBundledMainDocument() {
        assertEquals("index.html",Policy.asset("GET",Policy.START,true));
        assertNull(Policy.asset("GET",Policy.START,false));
        assertNull(Policy.asset("POST",Policy.START,true));
        assertNull(Policy.asset("GET",Policy.PREFIX+"tv-model.js",true));
        assertEquals("tv-home.js",Policy.asset("GET",Policy.PREFIX+"tv-home.js",false));
        for(String leaf:new String[]{"../../","%2e%2e/","tv-home.js?from=1","index.html#other",
                "/tv-home.js","signal/main.m3u8","", "tv-home.css%00"})
            assertNull(Policy.asset("GET",Policy.PREFIX+leaf,false));
    }
    @Test public void noExternalNavigationOrHiddenAssets() {
        for(String url:new String[]{"http://appassets.androidplatform.net/assets/index.html",
                "https://appassets.androidplatform.net.evil.invalid/assets/index.html",
                "content://test","file:///android_asset/index.html","https://user@appassets.androidplatform.net/assets/index.html",
                "javascript:void(0)","data:text/html,example","intent://anything",null})
            assertNull(Policy.asset("GET",url,true));
    }
    @Test public void idAndEpisodeStrictlyValidated() {
        assertTrue(Policy.id("movie:0001"));assertTrue(Policy.id("live:cctv-8"));
        assertTrue(Policy.episode("s21:e123"));
        for(String s:new String[]{"","a b","https://example.org","a%0A","a\\b","a/b","..","a\n",null})
            assertFalse(Policy.id(s));
        for(String ep:new String[]{"s0:e1","s3:e0","S1:e1","s1:E1","e1","1:1","s1:e1 ;",null})
            assertFalse(Policy.episode(ep));
    }
    @Test public void catalogueCannotGrantPlayback() {
        assertEquals(0,BundledSamples.resolve("movie:lf-local-boundary","s1:e1").length);
        assertEquals(0,BundledSamples.resolve("tv:123","s1:e1").length);
        assertEquals(0,BundledSamples.resolve("tv:lf-local-signal","s1:e3").length);
        assertEquals(0,BundledSamples.resolve("live:1","s1:e1").length);
        assertEquals(2,BundledSamples.resolve("tv:lf-local-signal","s1:e2").length);
    }
    @Test public void fixtureDisallowsRemoteInputs() {
        for(String bad:new String[]{"../private.mp4","a.mp4?x","https://domain.invalid/video.m3u8","a.b.mp4","a/index.html"}){
            try { new LocalRoute("name","a","s1:e1","v1",10000,"line",bad,null);fail(); }
            catch(IllegalArgumentException expected){assertNotNull(expected.getMessage());}
        }
    }
    @Test public void identityAndDurationBothRequired() {
        LocalRoute high=first();
        assertTrue(high.compatible(BundledSamples.resolve(high.id,high.episode)[1]));
        assertFalse(high.compatible(BundledSamples.resolve(high.id,"s1:e2")[0]));
        assertFalse(high.compatible(new LocalRoute("name",high.id,high.episode,"different",48000,"line","a.mp4",null)));
        assertFalse(high.compatible(new LocalRoute("name",high.id,high.episode,high.cut,42000,"line","a.mp4",null)));
        assertTrue(high.durationMatches(48022));assertFalse(high.durationMatches(-1));
    }
    @Test public void firstFrameAndClockAloneNeverCommit() {
        PlaybackEvidence p=proof();p.playing(true);
        p.frame(50000,50,48000);p.frame(100000,100,48000);
        assertEquals(-1,p.earned());p.rendered();
        p.frame(110000,110,48000);assertEquals(-1,p.earned());
        p.frame(110000,175,48000);assertEquals(-1,p.earned());
        p.frame(185000,180,48000);assertEquals(180,p.earned());
    }
    @Test public void pausedSeekAndFailureKeepLastConfirmedPoint() {
        PlaybackEvidence p=proof();move(p);assertEquals(285,p.earned());
        p.playing(false);p.seek(20000);p.frame(20000000,20000,48000);p.frame(20090000,20090,48000);
        assertEquals(285,p.earned());p.release();move(p);assertEquals(285,p.earned());
    }
    @Test public void realResumeNeedsTwoMovingFrames() {
        PlaybackEvidence p=proof();move(p);p.seek(22000);
        p.frame(22000000,22000,48000);assertEquals(285,p.earned());
        p.frame(22080000,22075,48000);assertEquals(22075,p.earned());
        p.seek(2000);p.frame(2000000,2000,48000);p.frame(2070000,2080,48000);assertEquals(2070,p.earned());
    }
    @Test public void clockTimestampAndDurationMismatchIgnored() {
        PlaybackEvidence p=proof();move(p);
        p.frame(10500000,12000,48000);p.frame(10600000,12000,48000);
        p.frame(20500000,20500,30000);p.frame(20600000,20600,30000);
        assertEquals(285,p.earned());
    }
    @Test public void endedMustBeCredible() {
        PlaybackEvidence p=proof();move(p);p.endNormally();assertFalse(p.complete());
        PlaybackEvidence q=proof();move(q);q.seek(47500);
        q.frame(47500000,47500,48000);q.frame(47580000,47580,48000);
        q.endNormally();assertTrue(q.complete());assertEquals(47580,q.earned());
    }
    @Test public void downUpAndRepeatBehavior() {
        for(int k:new int[]{19,20,21,22}) {
            assertNotNull(KeyMap.action(k));assertTrue(KeyMap.shouldSend(0,1,KeyMap.action(k)));
            assertFalse(KeyMap.shouldSend(1,0,KeyMap.action(k)));
        }
        for(int k:new int[]{23,66,160,85,4,111,84}) {
            assertTrue(KeyMap.shouldSend(0,0,KeyMap.action(k)));
            assertFalse(KeyMap.shouldSend(0,2,KeyMap.action(k)));
        }
        assertEquals("search",KeyMap.action(84));
        assertNull(KeyMap.action(999));
    }
    @Test public void hiddenPlaybackHasNoTabCrawl() {
        RemoteControls r=new RemoteControls();
        assertEquals(Action.REWIND,r.input(21,0,50));
        assertEquals(Action.FORWARD,r.input(22,0,90));
        assertEquals(Action.TOGGLE,r.input(23,0,110));
        assertEquals(Action.NONE,r.input(23,1,140));
        assertEquals(Action.PREVIOUS,r.input(88,0,160));
        assertEquals(Action.NEXT,r.input(87,0,180));
        assertEquals(Layer.HIDDEN,r.layer);
    }
    @Test public void controlSelectionPreservedAndTimed() {
        RemoteControls r=new RemoteControls();
        r.input(20,0,100);assertEquals(Layer.BAR,r.layer);assertEquals(1,r.focus);
        r.input(22,0,200);assertEquals(2,r.focus);assertFalse(r.expire(4899));assertTrue(r.expire(4900));
        r.input(20,0,5000);assertEquals(2,r.focus);
        r.input(19,0,5100);assertEquals(Layer.INFO,r.layer);
        r.input(20,0,5300);assertEquals(Layer.BAR,r.layer);
        assertEquals(Action.NONE,r.input(4,0,5400));assertEquals(Action.EXIT,r.input(4,0,5500));
    }
    @Test public void chooserClosesInLayers() {
        RemoteControls r=new RemoteControls();
        r.input(20,0,0);r.input(22,0,1);r.input(22,0,2);
        assertEquals(Action.CHOOSE_EPISODE,r.input(23,0,3));
        r.choose(Action.CHOOSE_EPISODE,0,2);
        assertFalse(r.expire(99999));r.input(22,0,100000);r.input(22,0,100002);assertEquals(1,r.choice);
        assertEquals(Action.CONFIRM,r.input(23,0,100003));assertEquals(Layer.BAR,r.layer);
        r.choose(Action.CHOOSE_ROUTE,1,2);
        assertEquals(Action.NONE,r.input(4,0,100004));assertEquals(Layer.BAR,r.layer);
        assertEquals(Action.NONE,r.input(4,0,100005));assertEquals(Layer.HIDDEN,r.layer);
        assertEquals(Action.EXIT,r.input(4,0,100006));
    }
}
