package app.liteflix.tv;

import androidx.annotation.RequiresApi;
import android.content.Context;
import android.os.Build;
import app.liteflix.tv.data.CatalogRepository;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Publish the compact projection after validation, never during network or disk I/O. */
final class Directory {
    private final File root;
    private final Context context;
    private volatile CatalogRepository source; // worker-thread confined, lock-free snapshot reads
    private volatile Published current;
    private static final class Published {
        final CatalogRepository.Snapshot state;
        final String json;
        Published(CatalogRepository.Snapshot state,String json) { this.state=state; this.json=json; }
    }

    Directory(Context context) {
        this.context=context.getApplicationContext();
        root = new File(context.getFilesDir(),"catalog-v1");
        publish(null);
    }
    boolean contains(String id) {
        if (!Policy.id(id)) return false;
        if (!BundledSamples.episodes(id).isEmpty()) return true;
        CatalogRepository.Snapshot s=current.state;
        return s!=null && s.contains(id);
    }
    app.liteflix.tv.data.OfficialPage officialPage(String id) {
        CatalogRepository.Snapshot s=current.state;
        return s!=null && Policy.id(id) && id.startsWith("live:") ? s.officialPage(id) : null;
    }
    List<String> episodes(String id) {
        if(!Policy.id(id)) return Collections.emptyList();
        List<String> local=BundledSamples.episodes(id);
        if(!local.isEmpty()) return local;
        CatalogRepository.Snapshot s=current.state;
        return s==null?Collections.emptyList():s.episodeIds(id);
    }
    String document(JSONObject library,boolean refreshing) throws JSONException {
        String json=current.json;
        JSONObject ext=new JSONObject().put("library",library)
                .put("version",BuildConfig.VERSION_NAME).put("refreshing",refreshing);
        // Both parts were independently JSON encoded. No JS string concatenation or HTML rendering.
        return json.substring(0,json.length()-1)+","+ext.toString().substring(1);
    }
    private CatalogRepository cache() {
        CatalogRepository current=source;
        if(current!=null)return current;
        synchronized(this){
            if(source==null)source=CatalogRepository.open(root,name -> readEmbedded(name));
            return source;
        }
    }
    private byte[] readEmbedded(String name) throws java.io.IOException {
        try(java.io.InputStream in=context.getAssets().open("embedded/"+name);
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] buf=new byte[8192]; int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>4*1024*1024)throw new java.io.IOException("embedded size");out.write(buf,0,n);}
            return out.toByteArray();
        }
    }
    List<PlaybackRoute> evidenceDebugRoutes(String id) {
        if(!BuildConfig.DEBUG)return Collections.emptyList();
        try{return app.liteflix.tv.data.EmbeddedEvidence.debugRoutes(true,readEmbedded("qa-sources.json"),id);}
        catch(java.io.IOException | JSONException | IllegalArgumentException invalid){return Collections.emptyList();}
    }
    CatalogRepository.Snapshot playbackSnapshot() {
        return cache().snapshot();
    }
    void open() {
        if(current.state==null)publish(cache().snapshot());
    }
    /** Worker only. No refresh(), route resolution or publishing to the WebView. */
    RecoveryShelf inspectCache(JSONObject records) throws JSONException {
        return RecoveryShelf.from(cache().snapshot(),records);
    }
    boolean evictDiskOnly() {
        open();
        return cache().clearDiskCache();
    }
    void refresh(boolean force) {
        open();
        publish(cache().refresh(force));
    }
    boolean needsRetry() {
        CatalogRepository.Snapshot state=current.state;
        return state!=null && state.needsRetry();
    }
    private void publish(CatalogRepository.Snapshot state) {
        try {
            JSONObject doc=state!=null ? state.toCompactJson() :
                    new JSONObject().put("schema",1).put("revision","starting")
                            .put("catalogStatus",new JSONObject())
                            .put("items",new JSONArray()).put("featured",new JSONArray()).put("rails",new JSONArray());
            if (state!=null && doc.getJSONArray("items").length()>0 && Build.VERSION.SDK_INT>=29)
                Han.addIndex(doc);
            BundledSamples.augment(doc);
            RouteInventory.addCounts(doc);
            // QA routes remain native-only data; JS gets summaries, not URLs or a playable capability.
            if(state!=null) try {doc.put("embeddedEvidence",app.liteflix.tv.data.EmbeddedEvidence.summaries(readEmbedded("qa-sources.json")));}
            catch(java.io.IOException | JSONException invalid){doc.put("embeddedEvidence",new JSONArray());}
            current=new Published(state,doc.toString());
        } catch (JSONException invalid) {
            if (current==null) current=new Published(null,"{\"schema\":1,\"items\":[]}");
        }
    }
    @RequiresApi(29)
    private static final class Han {
        static void addIndex(JSONObject doc) throws JSONException {
            try {
                android.icu.text.Transliterator latin=android.icu.text.Transliterator
                        .getInstance("Han-Latin; Latin-ASCII; Lower");
                JSONArray list=doc.getJSONArray("items");
                for(int i=0;i<list.length();i++) {
                    JSONObject o=list.getJSONObject(i);
                    String title=o.getString("title");
                    String normalized=latin.transliterate(title).toLowerCase(Locale.ROOT);
                    StringBuilder whole=new StringBuilder(), initials=new StringBuilder();
                    for(String term : normalized.split("[^a-z0-9]+")) {
                        if(!term.isEmpty()) { whole.append(term); initials.append(term.charAt(0)); }
                    }
                    if(whole.length()>0) o.put("keywords",o.optString("keywords")+" "+whole+" "+initials);
                }
                doc.put("pinyin",true);
            } catch (RuntimeException unsupported) {
                doc.put("pinyin",false); // Older vendor ICU bundles can omit compound transforms.
            }
        }
    }
}
