package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.liteflix.tv.data.CatalogRepository.Document;
import app.liteflix.tv.data.CatalogRepository.Site;

import static app.liteflix.tv.data.Wire.check;

/** A validated value for one feed. Native-only route candidates never enter the bridge DTO. */
final class CatalogData {
    private static final Pattern SITE_ID = Pattern.compile("[a-z0-9._-]{1,64}");
    private static final Pattern SEASONS = Pattern.compile("[0-9]{1,3}(,[0-9]{1,3}){0,11}");
    private static final Pattern EPISODE = Pattern.compile("s([1-9][0-9]?):e([1-9][0-9]{0,2})");
    private static final Pattern REGION = Pattern.compile("[A-Z]{2}");
    private static final int MAX_ITEMS = 8000;
    final String version, checked;
    final Map<String,Item> items;
    final List<Rail> rails, rankings;
    final List<String> calendar, featured;
    final List<Site> sites;
    final int pages, restricted;
    final Classification classification;

    private CatalogData(String version, String checked, Map<String,Item> items, List<Rail> rails,
                        List<Rail> rankings, List<String> calendar, List<Site> sites, Classification classification) {
        this.version = version;
        this.classification = classification;
        this.checked = checked;
        this.items = Collections.unmodifiableMap(items);
        this.rails = Collections.unmodifiableList(rails);
        this.rankings = Collections.unmodifiableList(rankings);
        this.calendar = Collections.unmodifiableList(calendar);
        this.sites = Collections.unmodifiableList(sites);
        this.featured = featured(rails,rankings);
        int web = 0, guarded = 0;
        for (Item item : items.values()) {
            if ("PAGE".equals(item.kind)) ++web;
            if (item.restricted) ++guarded;
        }
        pages = web;
        restricted = guarded;
    }

    boolean isOlderThan(CatalogData old) {
        int cmp = Wire.compareVersions(version, old.version);
        return cmp < 0 || (cmp == 0 && checked.compareTo(old.checked) < 0);
    }

    static CatalogData parse(Document doc, byte[] bytes, boolean disk) throws JSONException {
        JSONObject root = Wire.object(bytes,doc.maxBytes);
        String version = Wire.version(root.get("version"));
        Map<String,Item> items = new LinkedHashMap<>();
        List<Rail> rails = new ArrayList<>(), rankings = new ArrayList<>();
        List<String> calendar = new ArrayList<>();
        List<Site> sites = new ArrayList<>();
        String checked;
        Classification classification = Classification.missing(version);
        if (doc == Document.CATALOG) {
            checked = Wire.date(root.get("updated"), false);
            Wire.text(root.get("source"), 256, false);
            JSONObject raw = root.getJSONObject("items");
            check(raw.length() > 0 && raw.length() <= MAX_ITEMS);
            // JSONObject iteration order differs on Android/JVM. Use the upstream calendar
            // first, then stable IDs for items omitted from that calendar.
            Set<String> known = new TreeSet<>();
            for (Iterator<?> it = raw.keys(); it.hasNext();) known.add(Wire.id(it.next()));
            calendar = references(root.getJSONArray("calendar"),known);
            Set<String> ordered = new LinkedHashSet<>(calendar);
            ordered.addAll(known);
            classification=Classification.parse(root,version,known,disk);
            int totalEpisodes = 0;
            for (String id : ordered) {
                Item item = Item.media(id,raw.getJSONArray(id),classification.facts(id));
                items.put(id,item);
                for (int count : item.seasons) totalEpisodes += count;
                check(totalEpisodes <= 250000);
            }
            Set<String> used = new HashSet<>();
            rails = parseRails(root.getJSONArray("rails"),known,used);
            check(!rails.isEmpty());
            rankings = parseRails(root.getJSONArray("rankings"),known,used);
        } else {
            checked = Wire.checked(root.get("checked"));
            JSONObject fail = root.getJSONObject("fail");
            if (doc == Document.SOURCES) sites = sources(root.getJSONArray("sites"),fail,disk);
            else channels(root.getJSONArray("channels"),fail,items,disk);
        }
        return new CatalogData(version,checked,items,rails,rankings,calendar,sites,classification);
    }

    private static int fail(JSONObject fail, String key) throws JSONException {
        return fail.has(key) ? Wire.integer(fail.get(key),0,1_000_000) : 0;
    }

    private static List<Site> sources(JSONArray list, JSONObject fail, boolean disk) throws JSONException {
        check((disk || list.length() > 0) && list.length() <= 512);
        List<Site> result = new ArrayList<>();
        Set<String> used = new HashSet<>();
        boolean enabled = false;
        for (int i=0; i<list.length(); i++) {
            JSONObject site = list.getJSONObject(i);
            if (site.has("on")) {
                check(site.get("on") instanceof Boolean);
                if (!site.getBoolean("on")) continue;
            }
            enabled = true;
            String id = Wire.text(site.get("id"),64,false);
            String name = Wire.text(site.get("name"),96,false);
            Object api = site.get("api");
            check(api instanceof String);
            URI uri = Wire.https((String)api);
            if (!SITE_ID.matcher(id).matches() || uri == null || uri.getRawQuery() != null ||
                    !(uri.getRawPath().isEmpty() || uri.getRawPath().equals("/")) || !used.add(id)) continue;
            if (result.size() < 12) result.add(new Site(id,name,fail(fail,id),"https://"+uri.getRawAuthority()));
        }
        // Explicit disable of all sites is authoritative. Garbage swallowing all enabled sites isn't.
        check(!enabled || !result.isEmpty());
        return result;
    }

    private static void channels(JSONArray channels, JSONObject fail, Map<String,Item> result,
                                 boolean disk) throws JSONException {
        check(channels.length() > 0 && channels.length() <= 2000);
        for (int i=0; i<channels.length(); i++) {
            JSONObject row = channels.getJSONObject(i);
            String name = Wire.text(row.get("name"), 128,false);
            String group = Wire.text(row.get("group"), 96,false);
            String normal = Wire.normalize(name);
            check(!normal.isEmpty());
            String id = "live:" + CatalogStore.hash(normal.getBytes(StandardCharsets.UTF_8)).substring(0,24);
            boolean blocked = disk && row.optBoolean("_restricted",false);
            String kind;
            String candidate = "";
            String runtimeUrl = "";
            if (blocked) {
                kind = row.getString("_kind");
                check(kind.equals("DIRECT") || kind.equals("PAGE"));
            } else {
                check(row.has("url") || row.has("page"));
                URI url = permittedShape(row,"url"), page = permittedShape(row,"page");
                if (url == null && page == null) continue;
                URI selected = url != null ? url : page;
                kind = url != null ? "DIRECT" : "PAGE";
                // A temporary query is not a durable grant. Keep the runtime address only
                // in memory for this fresh snapshot; encoded/disk forms remain restricted.
                blocked = selected.getRawQuery() != null || (url==null && !row.optString("url","").isEmpty());
                if (!blocked) candidate = selected.toASCIIString();
                else if (url != null && url.getRawQuery() != null) runtimeUrl = selected.toASCIIString();
            }
            if (!result.containsKey(id))
                result.put(id,Item.channel(id,name,group,kind,candidate,runtimeUrl,blocked,fail(fail,name)));
        }
        check(!result.isEmpty());
    }

    private static URI permittedShape(JSONObject row, String key) throws JSONException {
        if (!row.has(key)) return null;
        Object value = row.get(key);
        check(value instanceof String);
        return Wire.https((String)value);
    }

    private static List<String> references(JSONArray refs, Set<String> known) throws JSONException {
        check(refs.length() <= MAX_ITEMS);
        Set<String> result = new LinkedHashSet<>();
        for (int i=0; i<refs.length(); i++) {
            String id = Wire.id(refs.get(i));
            check(known.contains(id));
            result.add(id);
        }
        return new ArrayList<>(result);
    }

    private static List<Rail> parseRails(JSONArray raw, Set<String> known, Set<String> used) throws JSONException {
        check(raw.length() <= 128);
        List<Rail> result = new ArrayList<>();
        for (int i=0; i<raw.length(); i++) {
            JSONObject row = raw.getJSONObject(i);
            String id = Wire.id(row.get("id"));
            check(used.add(id));
            String title = Wire.text(row.get("title"),96,false);
            List<String> ids = references(row.getJSONArray("ids"), known);
            if (!ids.isEmpty()) result.add(new Rail(id,title,ids));
        }
        return result;
    }

    private static List<String> featured(List<Rail> rails, List<Rail> rankings) {
        // Do not turn the calendar's far-future releases into the default recommendation list.
        Set<String> picked = new LinkedHashSet<>();
        for (Rail rail : rails) if ("trending".equals(rail.id)) picked.addAll(rail.ids);
        for (Rail rail : rails) if (picked.size() < 12) picked.addAll(rail.ids);
        for (Rail rail : rankings) if (picked.size() < 12) picked.addAll(rail.ids);
        List<String> ordered = new ArrayList<>(picked);
        return Collections.unmodifiableList(ordered.subList(0,Math.min(12,ordered.size())));
    }

    /** Serialize only validated schema fields; no help payloads, auth parameters or extra keys. */
    byte[] encode(Document doc) throws JSONException {
        JSONObject root = new JSONObject().put("version",version);
        if (doc == Document.CATALOG) {
            JSONObject all = new JSONObject();
            for (Item item : items.values()) all.put(item.id,item.tuple());
            JSONArray rows = new JSONArray(), tops = new JSONArray();
            for (Rail rail : rails) rows.put(rail.json());
            for (Rail rail : rankings) tops.put(rail.json());
            root.put("source","LiteFlix").put("updated",checked).put("items",all)
                .put("rails",rows).put("rankings",tops).put("calendar",new JSONArray(calendar));
            JSONObject enrichment = classification.encode();
            if (enrichment != null) root.put("classification",enrichment);
        } else {
            JSONObject fail = new JSONObject();
            JSONArray rows = new JSONArray();
            if (doc == Document.SOURCES) {
                for (Site site : sites) {
                    rows.put(new JSONObject().put("id",site.id).put("name",site.name).put("api",site.origin));
                    if (site.fail > 0) fail.put(site.id,site.fail);
                }
                root.put("sites",rows);
            } else {
                for (Item ch : items.values()) {
                    JSONObject row = new JSONObject().put("name",ch.title).put("group",ch.genre);
                    if (ch.restricted) row.put("_restricted",true).put("_kind",ch.kind);
                    else row.put(ch.kind.equals("PAGE") ? "page" : "url",ch.candidate);
                    if (ch.fail > 0) fail.put(ch.title,ch.fail);
                    rows.put(row);
                }
                root.put("channels",rows);
            }
            root.put("fail",fail).put("checked",checked);
        }
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }

    static final class Rail {
        final String id, title;
        final List<String> ids;
        Rail(String id, String title, List<String> ids) {
            this.id = id; this.title = title; this.ids = Collections.unmodifiableList(ids);
        }
        JSONObject json() throws JSONException {
            return new JSONObject().put("id",id).put("title",title).put("ids",new JSONArray(ids));
        }
    }
    static final class Item {
        final String id, title, type, date, poster, backdrop, summary, country, spec, genre;
        final String kind, candidate, runtimeUrl;
        final int fail;
        final boolean restricted;
        private final int[] seasons;
        private final double rating;

        final Classification.Facts facts;
        private Item(String id, JSONArray tuple, Classification.Facts facts) throws JSONException {
            this.facts=facts;
            check(tuple.length() == 10);
            String rawType = Wire.text(tuple.get(0),8,false);
            check("movie".equals(rawType) || "tv".equals(rawType));
            int number = Wire.integer(tuple.get(1),1,Integer.MAX_VALUE);
            check(id.equals(rawType + ":" + number));
            this.id = id;
            boolean film = rawType.equals("movie");
            type = film ? "movies" : "series";
            genre = film ? "电影" : "剧集";
            title = Wire.text(tuple.get(2),256,false);
            date = Wire.date(tuple.get(3),true);
            poster = Wire.picture(tuple.get(4));
            check(tuple.get(5) instanceof Number);
            rating = tuple.getDouble(5);
            check(rating >= 0 && rating <= 10);
            summary = Wire.text(tuple.get(6),1024,true);
            backdrop = Wire.picture(tuple.get(7));
            country = Wire.text(tuple.get(8),2,true);
            check(country.isEmpty() || REGION.matcher(country).matches());
            spec = Wire.text(tuple.get(9),64,true);
            if (film) {
                check(spec.isEmpty());
                seasons = new int[] {1};
            } else if (spec.isEmpty()) {
                seasons = new int[0];
            } else {
                check(SEASONS.matcher(spec).matches());
                String[] counts = spec.split(",");
                seasons = new int[counts.length];
                for (int i = 0; i < counts.length; ++i) {
                    seasons[i] = Integer.parseInt(counts[i]);
                    check(seasons[i] <= 200);
                }
            }
            kind = candidate = runtimeUrl = "";
            restricted = false;
            fail = 0;
        }

        private Item(String id, String name, String group, String kind, String url,
                     String runtimeUrl, boolean guarded, int fail) {
            this.id = id; this.title = name; this.genre = group; this.kind = kind;
            this.candidate = url; this.runtimeUrl = runtimeUrl; this.restricted = guarded; this.fail = fail;
            facts=Classification.UNKNOWN;
            type = "live"; seasons = new int[] {1};
            country = date = summary = poster = backdrop = spec = "";
            rating = 0;
        }

        static Item media(String id, JSONArray tuple,Classification.Facts facts) throws JSONException {
            return new Item(id,tuple,facts);
        }
        static Item channel(String id, String name, String group, String kind, String url,
                            String runtimeUrl, boolean guarded, int fail) {
            return new Item(id,name,group,kind,url,runtimeUrl,guarded,fail);
        }

        JSONArray tuple() throws JSONException {
            int colon = id.indexOf(':');
            return new JSONArray().put(id.substring(0,colon)).put(Integer.parseInt(id.substring(colon+1)))
                    .put(title).put(date).put(poster).put(rating).put(summary).put(backdrop).put(country).put(spec);
        }

        List<String> episodes() {
            List<String> result = new ArrayList<>();
            for (int season=0; season<seasons.length; season++)
                for (int e=1; e<=seasons[season]; e++) result.add("s"+(season+1)+":e"+e);
            return Collections.unmodifiableList(result);
        }

        boolean hasEpisode(String ep) {
            if (ep == null || ep.length() > 8) return false;
            Matcher m = EPISODE.matcher(ep);
            if (!m.matches()) return false;
            int s = Integer.parseInt(m.group(1));
            return s <= seasons.length && Integer.parseInt(m.group(2)) <= seasons[s-1];
        }

        /** Zero-based order used by CMS episode lists; -1 when the episode does not exist. */
        int episodeIndex(String ep) {
            if (!hasEpisode(ep)) return -1;
            Matcher m = EPISODE.matcher(ep);
            if (!m.matches()) return -1;
            int season = Integer.parseInt(m.group(1));
            int number = Integer.parseInt(m.group(2));
            int index = 0;
            for (int i = 0; i < season - 1; i++) index += seasons[i];
            return index + number - 1;
        }

        JSONObject json(boolean full) throws JSONException {
            JSONObject seasonCounts = new JSONObject();
            for (int i=0; i<seasons.length; i++)
                if (seasons[i] > 0) seasonCounts.put(Integer.toString(i+1),seasons[i]);
            JSONObject json = new JSONObject().put("id",id).put("title",title).put("type",type)
                    .put("genre",genre).put("date",date).put("keywords",(genre+" "+country).trim())
                    .put("country",country).put("rating",rating > 0 ? (Object) rating : JSONObject.NULL)
                    .put("summary",summary).put("seasonCounts",seasonCounts)
                    .put("hasPoster",!poster.isEmpty()).put("hasBackdrop",!backdrop.isEmpty());
            if (full) json.put("episodes",new JSONArray(episodes()));
            if(facts.any())json.put("metadata",facts.display());
            if ("live".equals(type)) {
                json.put("routeKind",kind).put("restricted",restricted).put("fail",fail);
                if (!runtimeUrl.isEmpty()) json.put("runtimePlayable",true);
                if (OfficialPage.resolve(this)!=null) json.put("officialPage",true);
            }
            return json;
        }
    }
}
