package app.liteflix.tv;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Only stable IDs + native confirmations. Never persist a URL, search phrase or guessed seek. */
final class Library {
    private static final int MAX_FAVORITES = 500;
    private static final int MAX_HISTORY = 250;
    private static final Object LOCK = new Object();
    private final SharedPreferences db;

    Library(Context c) { db=c.getApplicationContext().getSharedPreferences("tv_library",Context.MODE_PRIVATE); }
    private JSONArray read(String key) {
        try { return new JSONArray(db.getString(key, "[]")); }
        catch (ClassCastException | JSONException bad) { return new JSONArray(); }
    }
    private void write(String key, JSONArray values) {
        db.edit().putString(key,values.toString()).apply();
    }
    JSONObject snapshot() throws JSONException {
        synchronized (LOCK) {
            return new JSONObject().put("favorites",read("favorites")).put("history",read("history"));
        }
    }
    boolean toggle(String id) {
        if (!Policy.id(id)) return false;
        synchronized (LOCK) {
            JSONArray copy=read("favorites");
            for (int i=0;i<copy.length();i++) {
                if (id.equals(copy.optString(i))) {
                    copy.remove(i);
                    write("favorites",copy);
                    return true;
                }
            }
            if (copy.length()>=MAX_FAVORITES) return false;
            write("favorites",copy.put(id));
            return true;
        }
    }
    private static boolean same(JSONObject o,String id,String episode) {
        return o!=null && id.equals(o.optString("itemId")) && episode.equals(o.optString("episodeId"));
    }
    boolean forget(String id,String episode) {
        if (!Policy.id(id) || !Policy.episode(episode)) return false;
        synchronized (LOCK) {
            JSONArray copy=read("history");
            for (int i=0;i<copy.length();i++) {
                if (same(copy.optJSONObject(i),id,episode)) {
                    copy.remove(i);
                    write("history",copy);
                    return true;
                }
            }
            return false;
        }
    }
    long resume(LocalRoute route) {
        synchronized (LOCK) {
            JSONArray rows=read("history");
            for (int i=0;i<rows.length();i++) {
                JSONObject x=rows.optJSONObject(i);
                if (!same(x,route.id,route.episode)) continue;
                if (!x.optString("cut").equals(route.cut) || x.optBoolean("completed")
                        || !route.durationMatches(x.optLong("durationMs"))) return 0;
                long p=x.optLong("positionMs",0);
                return p>=0 && p<route.durationMs ? p : 0;
            }
        }
        return 0;
    }
    // Accepted in process; apply() is not by itself proof of disk durability.
    boolean confirm(LocalRoute route, PlaybackEvidence proof) {
        long ms=proof.checkpoint();
        if (ms<=0 || ms>route.durationMs || !proof.matches(route)) return false;
        synchronized (LOCK) {
            try {
                JSONArray old=read("history");
                JSONArray keep=new JSONArray().put(new JSONObject()
                        .put("itemId",route.id).put("episodeId",route.episode).put("cut",route.cut)
                        .put("positionMs",ms).put("durationMs",route.durationMs)
                        .put("completed",proof.complete()).put("updatedAtMs",System.currentTimeMillis()));
                for(int i=0; i<old.length()&&keep.length()<MAX_HISTORY;i++){
                    JSONObject row=old.optJSONObject(i);
                    if(row!=null&&!same(row,route.id,route.episode)) keep.put(row);
                }
                write("history",keep);
                return true;
            } catch (JSONException ignored) { return false; }
        }
    }
}
