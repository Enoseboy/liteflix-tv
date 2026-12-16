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
        return ControlledAssetRead.guard(route,assetOnly);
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
        if (ID.equals(id)) return EPS;
        if (STUB.equals(id)) return Collections.singletonList("s1:e1");
        return Collections.emptyList();
    }

    static LocalRoute[] resolve(String id, String episode) {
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
    }
}
