package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One owner per app-private directory. Open and refresh on a worker. snapshot() is
 * lock-free: pin one Snapshot per playback, and use newer ones for the next selection.
 * There is deliberately no reference to an Activity, WebView or player here.
 */
public final class CatalogRepository {
    public static final long TTL_MS = 30L * 60 * 1000;
    public enum Document {
        CATALOG(4 * 1024 * 1024), SOURCES(128 * 1024), LIVE(512 * 1024);
        final int maxBytes;
        Document(int maxBytes) { this.maxBytes = maxBytes; }
        String key() { return name().toLowerCase(Locale.ROOT); }
        String endpoint() {
            return "https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/" + key() + ".json";
        }
    }

    /** Native metadata only. Membership is not a grant to connect to a site. */
    public static final class Site {
        public final String id, name;
        public final int fail;
        final String origin;
        Site(String id, String name, int fail, String origin) {
            this.id = id;
            this.name = name;
            this.fail = fail;
            this.origin = origin;
        }
    }

    interface Fetcher { byte[] read(Document doc) throws IOException; }
    public interface SeedReader { byte[] read(String name) throws IOException; }
    interface Clock { long millis(); }
    private final CatalogStore store;
    private final Fetcher fetcher;
    private final Clock clock;
    private final AtomicBoolean refreshing = new AtomicBoolean();
    // Copy-on-write publication: readers never see a partially changed set of entries.
    private volatile Slot[] slots;

    public static CatalogRepository open(File dataDir) {
        return new CatalogRepository(dataDir, CatalogStore::download, System::currentTimeMillis);
    }

    public static CatalogRepository open(File dataDir, SeedReader seed) {
        return new CatalogRepository(dataDir, CatalogStore::download, System::currentTimeMillis, seed);
    }
    CatalogRepository(File dataDir, Fetcher fetcher, Clock clock) { this(dataDir, fetcher, clock, null); }
    CatalogRepository(File dataDir, Fetcher fetcher, Clock clock, SeedReader seed) {
        if (dataDir == null || fetcher == null || clock == null) throw new IllegalArgumentException();
        this.store = new CatalogStore(dataDir);
        this.fetcher = fetcher;
        this.clock = clock;
        Slot[] initial = new Slot[Document.values().length];
        for (Document d : Document.values()) {
            Slot slot;
            try {
                CatalogStore.Record saved = store.read(d);
                if (saved == null) slot = Slot.empty("empty");
                else slot = new Slot(CatalogData.parse(d, saved.bytes, true), saved.savedAt,
                        CatalogStore.hash(saved.bytes), "");
            } catch (IOException | JSONException | IllegalArgumentException | SecurityException e) {
                slot = Slot.empty("cache_read");
            }
            // Boot from immutable bundled metadata, not from a network ping or unverified site grant.
            if (seed != null && d == Document.CATALOG) {
                try {
                    byte[] bytes=seed.read("catalog.json");
                    CatalogData packed=CatalogData.parse(d,bytes,true);
                    if (slot.data==null || slot.data.isOlderThan(packed))
                        slot=new Slot(packed,0,CatalogStore.hash(bytes),"bundled");
                } catch (IOException | JSONException | IllegalArgumentException | SecurityException ignored) {}
            }
            initial[d.ordinal()] = slot;
        }
        slots = initial;
    }

    public Snapshot snapshot() { return new Snapshot(slots, clock.millis()); }

    /**
     * Single-flight: a concurrent call returns the currently published snapshot, never waits.
     * A failed document keeps its previous object, hash and success timestamp independently.
     * 'force' bypasses only the age check, never validation or rollback protection.
     */
    public Snapshot refresh(boolean force) {
        if (!refreshing.compareAndSet(false, true)) return snapshot();
        try {
            Slot[] next = slots.clone();
            for (Document d : Document.values()) {
                if (Thread.currentThread().isInterrupted()) break;
                int i = d.ordinal();
                if (force || next[i].stale(clock.millis())) next[i] = update(d, next[i]);
            }
            slots = next;
            return snapshot();
        } finally {
            refreshing.set(false);
        }
    }

    /**
     * Evict cache files only, never the in-memory catalogue currently in use or personal data.
     * Serialize with refresh so a partial write cannot accidentally reappear after eviction.
     */
    public boolean clearDiskCache() {
        if (!refreshing.compareAndSet(false,true)) return false;
        try { return store.evict(); }
        finally { refreshing.set(false); }
    }

    private Slot update(Document doc, Slot old) {
        byte[] bytes;
        try {
            bytes = fetcher.read(doc);
        } catch (SocketTimeoutException timeout) {
            return old.error("timeout");
        } catch (IOException | SecurityException network) {
            return old.error("network");
        }
        CatalogData data;
        byte[] encoded;
        try {
            data = CatalogData.parse(doc, bytes, false);
            if (old.data != null && data.isOlderThan(old.data)) return old.error("older");
            // Write only a schema-filtered copy. Never cache signed query values.
            encoded = data.encode(doc);
        } catch (JSONException | IllegalArgumentException invalid) {
            return old.error("invalid");
        }
        long now = clock.millis();
        if (now <= 0) return old.error("clock");
        try {
            store.write(doc, now, encoded);
        } catch (IOException | SecurityException disk) {
            return old.error("cache_write");
        }
        return new Slot(data, now, CatalogStore.hash(encoded), "");
    }

    private static final class Slot {
        final CatalogData data;
        final long saved;
        final String hash, error;
        Slot(CatalogData data, long saved, String hash, String error) {
            this.data = data; this.saved = saved; this.hash = hash; this.error = error;
        }
        static Slot empty(String cause) { return new Slot(null, 0, "empty", cause); }
        Slot error(String cause) { return new Slot(data, saved, hash, cause); }
        boolean stale(long now) {
            return data == null || !error.isEmpty() || now < saved || now - saved >= TTL_MS;
        }
    }

    public static final class Snapshot {
        private final Slot[] view;
        private final long capturedAt;
        private Snapshot(Slot[] slots, long capturedAt) {
            this.view = slots; this.capturedAt = capturedAt;
        }

        public String revision() {
            StringBuilder id = new StringBuilder("v1");
            for (Slot s : view) id.append('.').append(s.hash, 0, Math.min(16, s.hash.length()));
            return id.toString();
        }
        public List<Site> sites() {
            CatalogData data = view[Document.SOURCES.ordinal()].data;
            return data == null ? Collections.emptyList() : data.sites;
        }
        /** Ordered live channel IDs from the pinned live snapshot. */
        public List<String> liveChannelIds() {
            CatalogData data = view[Document.LIVE.ordinal()].data;
            return data == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(data.items.keySet()));
        }
        private CatalogData.Item item(String id) {
            if (id == null || id.length() > 96) return null;
            Document d = id.startsWith("live:") ? Document.LIVE : Document.CATALOG;
            CatalogData data = view[d.ordinal()].data;
            return data == null ? null : data.items.get(id);
        }
        /** Package-private metadata lookup for the native playback resolver. */
        CatalogData.Item playbackItem(String id) { return item(id); }
        /** O(1) catalog membership, independent of episode availability, grants or playback. */
        public boolean contains(String itemId) { return item(itemId) != null; }
        /** True while any feed has a failed sync (not merely an absent cold cache) to retry sooner. */
        public boolean needsRetry() {
            for (Slot s : view) if (!s.error.isEmpty() && !"empty".equals(s.error)) return true;
            return false;
        }
        /** Only native UI can consume this object. Compact DTOs contain a capability flag, never a URL. */
        public OfficialPage officialPage(String id) { return OfficialPage.resolve(item(id)); }
        public List<String> episodeIds(String itemId) {
            CatalogData.Item item = item(itemId);
            return item == null ? Collections.emptyList() : item.episodes();
        }
        public boolean hasEpisode(String itemId, String episodeId) {
            CatalogData.Item item = item(itemId);
            return item != null && item.hasEpisode(episodeId);
        }

        /** Fresh detached objects; changing the JS projection cannot mutate a pinned snapshot. */
        public JSONObject status() throws JSONException {
            JSONObject out = new JSONObject();
            for (Document doc : Document.values()) {
                Slot s = view[doc.ordinal()];
                CatalogData d = s.data;
                JSONObject status = new JSONObject()
                        .put("bundled",s.saved==0 && d!=null)
                        .put("version", d == null ? "" : d.version)
                        .put("checked", d == null ? "" : d.checked)
                        .put("lastSuccessMs", s.saved)
                        .put("stale", s.stale(capturedAt))
                        .put("error", s.error)
                        .put("count", d == null ? 0 : doc == Document.SOURCES ? d.sites.size() : d.items.size());
                if (doc != Document.CATALOG) {
                    // P2 supplies inventory only. A separate, authorized playback layer owns grants and proof.
                    status.put("authorizedCount", 0).put("verifiedCount", 0);
                }
                if (doc == Document.LIVE) {
                    status.put("pageCount", d == null ? 0 : d.pages)
                          .put("directCount", d == null ? 0 : d.items.size() - d.pages)
                          .put("restrictedCount", d == null ? 0 : d.restricted);
                }
                out.put(doc.key(), status);
            }
            return out;
        }
        /** Stable channel-independent selection over this pinned catalog. Blank optional filters mean any. */
        public List<String> catalogIds(String section,String genre,String originalLanguage,String year,String region) {
            return CatalogDiscovery.select(view[Document.CATALOG.ordinal()].data,section,genre,originalLanguage,year,region);
        }
        public JSONObject toBootstrapJson() throws JSONException { return projection(true); }

        /** Monthly and daily TV discovery axis, transmitting stable IDs only. */
        public JSONObject discoveryCalendar(String selector) throws JSONException {
            return discoveryCalendar(selector,CatalogDiscovery.today(capturedAt));
        }
        JSONObject discoveryCalendar(String selector,String today) throws JSONException {
            return CatalogDiscovery.calendar(view[Document.CATALOG.ordinal()].data,selector,today);
        }
        public JSONObject toCompactJson() throws JSONException { return projection(false); }

        private JSONObject projection(boolean full) throws JSONException {
            JSONArray items = new JSONArray(), rails = new JSONArray(), rankings = new JSONArray();
            JSONArray featured = new JSONArray(), calendar = new JSONArray();
            Slot catalog = view[Document.CATALOG.ordinal()];
            CatalogData cat = catalog.data;
            String state = cat!=null ? "ready" : catalog.error.equals("empty") ? "loading" : "error";
            CatalogData live = view[Document.LIVE.ordinal()].data;
            if (cat != null) {
                for (CatalogData.Item item : cat.items.values()) items.put(item.json(full));
                for (CatalogData.Rail r : cat.rails) rails.put(r.json());
                for (CatalogData.Rail r : cat.rankings) rankings.put(r.json());
                for (String id : cat.featured) featured.put(id);
                for (String id : cat.calendar) calendar.put(id);
            }
            if (live != null) {
                for (CatalogData.Item item : live.items.values()) items.put(item.json(full));
            }
            return new JSONObject().put("schema", 1).put("revision", revision())
                    .put("items", items).put("featured", featured).put("rails", rails)
                    .put("rankings", rankings).put("calendar", calendar).put("catalogStatus", status())
                    .put("sections",CatalogDiscovery.sections(cat,state))
                    .put("discovery",CatalogDiscovery.menu(cat,state,CatalogDiscovery.today(capturedAt)));
        }
    }
}
