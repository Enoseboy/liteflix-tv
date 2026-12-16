package app.liteflix.tv;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class RouteInventoryTest {
    private static final String ID="tv:lf-local-signal", EP="s1:e2";
    private static LocalRoute route(String path,String cut,long duration){
        return new LocalRoute("Local",ID,EP,cut,duration,"Local",path,null);
    }

    @Test public void sameCutNeedsDistinctMediaNoSubtitlesOrOtherEpisode(){
        LocalRoute media=route("local/a.mp4","demo",20000);
        LocalRoute[] options={media,null,media,route("local/a.mp4","demo",20000),
                route("local/a.vtt","demo",20000),route("local/b.mp4","demo",21001),
                route("local/c.mp4","alt",20000),BundledSamples.resolve(ID,"s1:e1")[0]};
        assertEquals(1,RouteInventory.count(ID,EP,options));
        assertEquals(2,RouteInventory.count(ID,EP,new LocalRoute[]{media,route("other/b.m3u8","demo",20250)}));
        assertEquals(0,RouteInventory.count(ID,"s1:e1",options));
        assertEquals(0,RouteInventory.count("movie:10",EP,options));
        assertEquals(0,RouteInventory.count(ID,EP,new LocalRoute[]{null,media}));
        assertEquals(0,RouteInventory.count(ID,EP,null));
    }
    @Test public void onlyActualNativeDebugBindingsHaveAConfiguredFallback() throws Exception {
        JSONObject report=RouteInventory.summary(ID);
        assertEquals(2,report.length());
        assertEquals(2,report.getInt("s1:e1"));
        assertEquals(2,report.getInt(EP));
        assertFalse(report.toString().contains(".mp4"));
        assertFalse(report.toString().contains(".m3u8"));
        assertFalse(report.toString().contains("http"));
        for(String id:new String[]{null,"","tv:1","movie:lf-local-boundary","live:channel"})
            assertEquals(0,RouteInventory.summary(id).length());
    }
    @Test public void maliciousCountNeverSurvivesFromAnUnboundChannel() throws Exception {
        JSONArray list=new JSONArray().put(new JSONObject().put("id",ID).put("boundRoutes",5))
            .put(new JSONObject().put("id","live:foo").put("boundRoutes",12))
            .put(new JSONObject().put("id","movie:10").put("boundRoutes",new JSONObject().put("s1:e1",7)));
        RouteInventory.addCounts(new JSONObject().put("items",list));
        assertEquals(2,list.getJSONObject(0).getJSONObject("boundRoutes").getInt(EP));
        assertFalse(list.getJSONObject(1).has("boundRoutes"));
        assertFalse(list.getJSONObject(2).has("boundRoutes"));
    }
}
