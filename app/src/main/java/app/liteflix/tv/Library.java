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
            return new JSONObject().put("favorites",read("favorites")).put("history",read("history")).put("wishes",read("wishes"));
        }
    }
    boolean toggle(String id) { return toggleList(id,"favorites"); }
    boolean toggleWish(String id) { return toggleList(id,"wishes"); }
    private boolean toggleList(String id,String key) {
        if (!Policy.id(id)) return false;
        synchronized (LOCK) {
            JSONArray copy=read(key);
            for (int i=0;i<copy.length();i++) {
                if (id.equals(copy.optString(i))) {
                    copy.remove(i);
                    write(key,copy);
                    return true;
                }
            }
            if (copy.length()>=MAX_FAVORITES) return false;
            write(key,copy.put(id));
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

    long resume(PlaybackRoute route) {
        if (route == null) return 0;
        synchronized (LOCK) {
            JSONArray rows = read("history");
            for (int i = 0; i < rows.length(); i++) {
                JSONObject x = rows.optJSONObject(i);
                if (!same(x, route.itemId, route.episodeId) || x.optBoolean("completed")) continue;
                long storedDuration = x.optLong("durationMs");
                long bound = route.durationMs > 0 ? route.durationMs : storedDuration;
                if (route.durationMs > 0 && storedDuration > 0
                        && Math.abs(storedDuration - route.durationMs) > 500) continue;
                long p = x.optLong("positionMs", 0);
                return p > 0 && p < bound ? p : 0;
            }
        }
        return 0;
    }
    // Accepted in process; apply() is not by itself proof of disk durability.
    boolean confirm(LocalRoute route, PlaybackEvidence proof) {
        long ms=proof.checkpoint();
        if (ms<=0 || ms>route.durationMs || !proof.matches(route)) return false;
        return commit(route.id,route.episode,route.cut,route.durationMs,ms,proof.complete());
    }

    boolean confirm(PlaybackRoute route, PlaybackEvidence proof) {
        if (route == null || route.itemId.startsWith("qa:") || proof == null || !proof.matches(route)) return false;
        long ms = proof.checkpoint();
        long duration = proof.durationMs() > 0 ? proof.durationMs() : route.durationMs;
        if (ms <= 0 || duration <= 0 || ms > duration) return false;
        return commit(route.itemId, route.episodeId, route.siteId + "|" + route.line,
                duration, ms, proof.complete());
    }

    private boolean commit(String itemId,String episode,String cut,long durationMs,long ms,boolean completed) {
        synchronized (LOCK) {
            try {
                JSONArray old=read("history");
                JSONArray keep=new JSONArray().put(new JSONObject()
                        .put("itemId",itemId).put("episodeId",episode).put("cut",cut)
                        .put("positionMs",ms).put("durationMs",durationMs)
                        .put("completed",completed).put("updatedAtMs",System.currentTimeMillis()));
                for(int i=0; i<old.length()&&keep.length()<MAX_HISTORY;i++){
                    JSONObject row=old.optJSONObject(i);
                    if(row!=null&&!same(row,itemId,episode)) keep.put(row);
                }
                write("history",keep);
                return true;
            } catch (JSONException ignored) { return false; }
        }
    }
}
