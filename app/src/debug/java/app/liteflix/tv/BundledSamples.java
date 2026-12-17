package app.liteflix.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Debug-only original signals, always labeled separately from real catalogue items. */
final class BundledSamples {
    @androidx.media3.common.util.UnstableApi
    static androidx.media3.datasource.DataSource.Factory guard(LocalRoute route,
            androidx.media3.datasource.DataSource.Factory assetOnly) {
        return publisher(route) ? SintelHttpsSource::new : ControlledAssetRead.guard(route,assetOnly);
    }
    private static final String PUBLISHER_ID = "movie:lf-official-sintel";
    private static final String PUBLISHER_EP = "s1:e1";
    private static final String PUBLISHER_PATH = "official/sintel.mp4";
    private static final String PUBLISHER_CUT = "blender-sintel-818";
    private static boolean publisher(LocalRoute route) {
        return route != null && PUBLISHER_ID.equals(route.id) && PUBLISHER_EP.equals(route.episode)
                && PUBLISHER_CUT.equals(route.cut) && PUBLISHER_PATH.equals(route.path)
                && route.durationMs == SintelRange.DURATION_MS && !route.hls && route.captions == null;
    }
    static String mediaUri(LocalRoute route) {
        return publisher(route) ? SintelRange.URL : "asset:///"+route.path;
    }
    private static final String STEM = "tide-v1";
    // No URL comes from catalogue fields. Only these three APK resources, never
    // a top-level request, redirect target, arbitrary relative path or another origin.
    static String artworkAsset(String method,String url,boolean top) {
        if(top || !"GET".equals(method) || url==null || !url.startsWith(Policy.PREFIX))return null;
        String leaf=url.substring(Policy.PREFIX.length());
        switch(leaf) {
            case "art/"+STEM+"-cover.webp":
            case "art/"+STEM+"-wide.webp":
            case "art/"+STEM+"-uhd.webp":return leaf;
            default:return null;
        }
    }
    static final String ID = "tv:lf-local-signal";
    static final String STUB = "movie:lf-local-boundary";
    static final String TITLE = "潮汐信号";
    private static final List<String> EPS = Collections.unmodifiableList(Arrays.asList("s1:e1","s1:e2"));

    static boolean lab(String id,String episode) {
        return AirWindow.LAB.equals(id) && "s1:e1".equals(episode);
    }
    @androidx.media3.common.util.UnstableApi
    static LocalSignalSession openLab(android.app.Activity owner){return new AirSession(owner);}

    static RecoveryMenu.Sample[] recovery() {
        return new RecoveryMenu.Sample[] {
                new RecoveryMenu.Sample(ID,EPS.get(1),"本地样片 02  ·  720p MP4"),
                new RecoveryMenu.Sample(ID,EPS.get(0),"本地样片 01  ·  1080p HLS")
        };
    }

    static List<String> episodes(String id) {
        if (PUBLISHER_ID.equals(id)) return Collections.singletonList(PUBLISHER_EP);
        if (ID.equals(id)) return EPS;
        if (STUB.equals(id)) return Collections.singletonList("s1:e1");
        return Collections.emptyList();
    }

    static LocalRoute[] resolve(String id, String episode) {
        if (PUBLISHER_ID.equals(id) && PUBLISHER_EP.equals(episode)) {
            return new LocalRoute[] { new LocalRoute("Sintel",id,episode,PUBLISHER_CUT,
                    SintelRange.DURATION_MS,"Blender 官方 · 1920×818",PUBLISHER_PATH,null) };
        }
        if (!ID.equals(id)) return new LocalRoute[0];
        if ("s1:e1".equals(episode)) return new LocalRoute[] {
                new LocalRoute(TITLE,id,episode,"signalA",48000,"1080p HLS","signal/main.m3u8","signal/subtitles.vtt"),
                new LocalRoute(TITLE,id,episode,"signalA",48000,"360p MP4","signal/second.mp4","signal/subtitles.vtt")
        };
        if ("s1:e2".equals(episode)) return new LocalRoute[] {
                new LocalRoute(TITLE,id,episode,"signalB",24000,"720p MP4","fixture-island-e2-720.mp4",null),
                new LocalRoute(TITLE,id,episode,"signalB",24000,"360p MP4","fixture-island-e2-360.mp4",null)
        };
        return new LocalRoute[0];
    }

    static void augment(JSONObject doc) throws JSONException {
        JSONArray items = doc.getJSONArray("items");
        boolean isolated = items.length() == 0;
        String group = isolated ? "开发验证" : "独立测试";
        items.put(new JSONObject().put("id", ID).put("title", TITLE).put("type","series")
                .put("genre","本地合成样片").put("date","2026").put("keywords","chaoxixinhao cxxh signal")
                .put("originalArtwork",new JSONObject().put("schema",1).put("item",ID).put("stem",STEM))
                .put("sample",true).put("seasonCounts",new JSONObject().put("1",2))
                .put("summary","两集原创合成信号。第一集是带字幕的 1080p HLS，第二集是 720p MP4。均有同集备用线路。"));
        items.put(new JSONObject().put("id",STUB).put("title","海上来信").put("type","movies")
                .put("genre","未接入线路").put("date","2026").put("keywords","haishanglaixin hslx")
                .put("summary","该测试条目只有资料，未提供播放线路。查看详情不会生成观看历史。"));
        doc.put("localAction",new JSONObject().put("id",AirWindow.LAB).put("episode","s1:e1")
                .put("label","双频道切台实验").put("note","两套原创合成信号，不是在线频道"));
        doc.put("debugIds",new JSONArray().put(ID).put(STUB));
        if (isolated) {
            doc.put("featured",new JSONArray().put(ID).put(STUB));
            doc.getJSONArray("rails").put(new JSONObject().put("id","local").put("title",group)
                    .put("ids",new JSONArray().put(ID).put(STUB)));
        }
        // Edition, title and approval are local slot metadata. The online catalogue never grants routes.
        for (int i=items.length()-1;i>=0;i--) {
            JSONObject incoming=items.optJSONObject(i);
            if(incoming!=null && PUBLISHER_ID.equals(incoming.optString("id")))items.remove(i);
        }
        items.put(new JSONObject().put("id",PUBLISHER_ID).put("title","Sintel").put("type","movies")
                .put("date","2010").put("genre","动画短片").put("keywords","sintel blender xintel")
                .put("summary","Blender Foundation 官方发布的奇幻动画完整短片。1920×818，约 14 分 48 秒，CC BY 3.0。"));
        doc.put("publisherIds",new JSONArray().put(PUBLISHER_ID));
        JSONArray featured=new JSONArray().put(PUBLISHER_ID);
        JSONArray saved=doc.optJSONArray("featured");
        if(saved!=null)for(int i=0;i<saved.length()&&featured.length()<16;i++) {
            String row=saved.optString(i);
            if(!PUBLISHER_ID.equals(row))featured.put(row);
        }
        doc.put("featured",featured);
        JSONArray rails=new JSONArray().put(new JSONObject().put("id","publisher").put("title","官方授权片库")
                .put("ids",new JSONArray().put(PUBLISHER_ID)));
        JSONArray oldRails=doc.getJSONArray("rails");
        for(int i=0;i<oldRails.length();i++)rails.put(oldRails.get(i));
        doc.put("rails",rails);
    }
}
