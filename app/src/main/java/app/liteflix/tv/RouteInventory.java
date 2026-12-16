package app.liteflix.tv;

import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Count only native, already-bound routes within one measured cut. This is
 * NOT evidence that the decoder rendered a frame, that the origin is live,
 * or that the user has rights to anything outside these bindings.
 */
final class RouteInventory {
    private RouteInventory() {}

    static int count(String id,String episode,LocalRoute[] bound) {
        if(!Policy.id(id)||!Policy.episode(episode)||bound==null||bound.length==0)return 0;
        LocalRoute first=bound[0];
        if(first==null||!first.id.equals(id)||!first.episode.equals(episode)||!media(first))return 0;
        Set<String> paths=new HashSet<>();
        for(LocalRoute route:bound) {
            if(first.compatible(route)&&media(route))paths.add(route.path);
        }
        return paths.size();
    }
    private static boolean media(LocalRoute route) {
        return route.hls || route.path.endsWith(".mp4");
    }
    static JSONObject summary(String id) throws JSONException {
        JSONObject counts=new JSONObject();
        if(!Policy.id(id))return counts;
        for(String episode:BundledSamples.episodes(id)) {
            int bound=count(id,episode,BundledSamples.resolve(id,episode));
            if(bound>0)counts.put(episode,bound);
        }
        return counts;
    }
    static void addCounts(JSONObject doc) throws JSONException {
        JSONArray rows=doc.getJSONArray("items");
        for(int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);
            row.remove("boundRoutes"); // never trust an upstream claim
            String id=row.getString("id");
            if(!BundledSamples.episodes(id).isEmpty()) {
                JSONObject counts=summary(id);
                if(counts.length()>0)row.put("boundRoutes",counts);
            }
        }
    }
}
