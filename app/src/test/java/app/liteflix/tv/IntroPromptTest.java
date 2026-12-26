package app.liteflix.tv;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class IntroPromptTest {
    private static PlaybackRoute route(String episode,String url){
        return new PlaybackRoute("tv:1",episode,"publisher","Publisher","original","ep","MP4",url,1800000);
    }
    private static PlaybackRoute original(){return route("s1:e1","https://media.example.invalid/episode-one.mp4");}
    private static JSONObject valid() throws Exception {
        return new JSONObject().put("itemId","tv:1").put("episodeId","s1:e1").put("siteId","publisher")
            .put("line","original").put("urlSha256",IntroPrompt.hash(original().url))
            .put("provenance","https://publisher.example.invalid/title/episode1/chapters")
            .put("durationMs",1800000).put("startMs",5000).put("endMs",25000)
            .put("evidence","publisher-chapter").put("reviewed",true);
    }
    private static byte[] bytes(JSONObject... cues) throws Exception {
        JSONArray rows=new JSONArray(); for(JSONObject c:cues)rows.put(c);
        return new JSONObject().put("schema",1).put("cues",rows).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    @Test public void emptyMalformedUnreviewedWrongRouteOrDuplicateFailsClosed() throws Exception {
        assertNull(IntroPrompt.resolve(bytes(),original()));
        assertNull(IntroPrompt.resolve(bytes(valid().put("reviewed",false)),original()));
        assertNull(IntroPrompt.resolve(bytes(valid().put("endMs",25000.5)),original()));
        assertNull(IntroPrompt.resolve(bytes(valid().put("durationMs","1800000")),original()));
        assertNull(IntroPrompt.resolve(bytes(valid().put("provenance","https://publisher.example.invalid/?token=x")),original()));
        assertNull(IntroPrompt.resolve(bytes(valid(),valid()),original()));
        assertNull(IntroPrompt.resolve(bytes(valid()),route("s1:e2",original().url)));
        assertNull(IntroPrompt.resolve(bytes(valid()),route("s1:e1","https://media.example.invalid/different-cut.mp4")));
        assertNotNull(IntroPrompt.resolve(bytes(valid()),original()));
    }
    @Test public void onlyExplicitFirstPressSeeksWithinCurrentOffer() throws Exception {
        IntroPrompt p=new IntroPrompt();p.bind(10,IntroPrompt.resolve(bytes(valid()),original()));
        assertFalse(p.update(10,1800000,4000,100,true));
        assertFalse(p.update(10,1810000,8000,100,true));
        assertFalse(p.update(10,1800000,8000,100,false));
        assertEquals(IntroPrompt.NONE,p.select(10,1800000,8000,100,true,0));
        assertTrue(p.update(10,1800000,8000,100,true));
        assertEquals(IntroPrompt.NONE,p.select(10,1800000,8000,101,true,1));
        assertEquals(25000,p.select(10,1800000,8000,102,true,0));
        assertFalse(p.update(10,1800000,8000,103,true));
        assertEquals(IntroPrompt.NONE,p.select(10,1800000,8000,104,true,0));
    }
    @Test public void backTimeoutAndRouteGenerationPreventStaleSeek() throws Exception {
        IntroPrompt p=new IntroPrompt();IntroPrompt.Cue cue=IntroPrompt.resolve(bytes(valid()),original());
        p.bind(1,cue);assertTrue(p.update(1,1800000,8000,100,true));assertTrue(p.dismiss(0));
        assertFalse(p.update(1,1800000,8000,200,true));
        p.bind(2,cue);assertTrue(p.update(2,1800000,8000,10,true));
        assertEquals(IntroPrompt.NONE,p.select(2,1800000,8000,8010,true,0));
        p.bind(3,cue);assertTrue(p.update(3,1800000,8000,100,true));p.bind(4,null);
        assertEquals(IntroPrompt.NONE,p.select(3,1800000,8000,101,true,0));
        assertFalse(p.update(4,1800000,8000,102,true));
    }
}
