package app.liteflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PublisherHomeTest {
    @Test public void coldHomeGetsOneRealFilmWithOneFixedRoute() throws Exception {
        String id="movie:lf-official-sintel", ep="s1:e1";
        JSONObject doc=new JSONObject().put("items",new JSONArray()).put("featured",new JSONArray())
                .put("rails",new JSONArray());
        BundledSamples.augment(doc);
        RouteInventory.addCounts(doc);
        assertEquals(id,doc.getJSONArray("featured").getString(0));
        assertEquals(id,doc.getJSONArray("publisherIds").getString(0));
        assertFalse(doc.toString().contains("video.blender.org"));
        LocalRoute[] matches=BundledSamples.resolve(id,ep);
        assertEquals(1,matches.length);
        assertEquals(SintelRange.URL,BundledSamples.mediaUri(matches[0]));
        assertEquals(1,RouteInventory.count(id,ep,matches));
        assertEquals(0,BundledSamples.resolve(id,"s1:e2").length);
        assertEquals(0,BundledSamples.resolve("movie:unrelated",ep).length);
        LocalRoute local=BundledSamples.resolve(BundledSamples.ID,ep)[0];
        assertTrue(BundledSamples.mediaUri(local).startsWith("asset:///"));
    }

    @Test public void untrustedCatalogueCannotReplaceThePublisherEdition() throws Exception {
        String id="movie:lf-official-sintel";
        JSONObject imitation=new JSONObject().put("id",id).put("title","untrusted").put("boundRoutes",67);
        JSONObject doc=new JSONObject().put("items",new JSONArray().put(imitation))
                .put("featured",new JSONArray().put(id)).put("rails",new JSONArray());
        BundledSamples.augment(doc);
        RouteInventory.addCounts(doc);
        assertFalse(doc.toString().contains("untrusted"));
        assertEquals(id,doc.getJSONArray("featured").getString(0));
        assertEquals(1,RouteInventory.summary(id).getInt("s1:e1"));
    }
}
