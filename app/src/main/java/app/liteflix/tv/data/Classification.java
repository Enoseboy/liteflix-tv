package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static app.liteflix.tv.data.Wire.check;

/**
 * Optional, same-catalog enrichment. No network or title/region/rail heuristics.
 * Evidence is an upstream assertion attached to one typed item, not an authorization grant.
 */
final class Classification {
    private static final Set<String> ISO_LANG = new HashSet<>(Arrays.asList(Locale.getISOLanguages()));
    private static final Set<String> GENRES = new HashSet<>(Arrays.asList(
            "action","adventure","animation","comedy","crime","documentary","drama","family","fantasy",
            "history","horror","music","mystery","romance","science-fiction","tv-movie","thriller","war",
            "western","action-adventure","kids","news","reality","sci-fi-fantasy","soap","talk","war-politics"));
    private static final String TARGET_POLICY = "publisher-target-audience-v1";

    static final class Facts {
        final Proof genres, language, audience;
        Facts(Proof genres,Proof language,Proof audience) {
            this.genres=genres; this.language=language; this.audience=audience;
        }
        boolean any() { return genres != null || language != null || audience != null; }
    }
    private static final Facts UNKNOWN = new Facts(null,null,null);

    static final class Proof {
        final String provider, issuer, itemId, evidenceId, asOf, value;
        final Set<String> values;
        final boolean complete;
        private Proof(String provider,String issuer,String itemId,String evidenceId,String asOf,String value,Set<String> values,
                      boolean complete) {
            this.provider=provider; this.issuer=issuer; this.itemId=itemId; this.evidenceId=evidenceId; this.asOf=asOf;
            this.value=value; this.values=values; this.complete=complete;
        }
        JSONObject json(String field) throws JSONException {
            JSONObject f = new JSONObject().put("provider",provider).put("itemId",itemId)
                    .put("evidenceId",evidenceId).put("asOf",asOf);
            if ("genres".equals(field)) return f.put("values",new JSONArray(values)).put("complete",complete);
            if ("audience".equals(field)) f.put("issuer",issuer).put("policy",TARGET_POLICY).put("basis","explicit-target-audience");
            return f.put("value",value);
        }
    }

    final String version, state;
    final int invalidCount;
    private final Map<String,Facts> records;

    private Classification(String version,String state,int invalidCount,Map<String,Facts> records) {
        this.version=version; this.state=state; this.invalidCount=invalidCount;
        this.records=Collections.unmodifiableMap(records);
    }

    static Classification missing(String version) {
        return new Classification(version,"missing",0,Collections.emptyMap());
    }

    Facts facts(String id) {
        Facts f=records.get(id);
        return f == null ? UNKNOWN : f;
    }

    JSONObject status() throws JSONException {
        return new JSONObject().put("state",state).put("records",records.size()).put("invalidCount",invalidCount);
    }

    static Classification parse(Object raw,String version,Set<String> known,boolean cache) {
        if (raw == null) return missing(version);
        try {
            check(raw instanceof JSONObject);
            JSONObject group = (JSONObject) raw;
            check(Wire.integer(group.get("schema"),1,1)==1);
            check(version.equals(Wire.version(group.get("catalogVersion"))));
            JSONObject items = group.getJSONObject("items");
            check(items.length() <= 8000);
            int bad = cache && group.has("_invalid")
                    ? Wire.integer(group.get("_invalid"),0,32000) : 0;
            Map<String,Facts> accepted = new HashMap<>();
            for(Iterator<?> it=items.keys(); it.hasNext();) {
                String id=(String)it.next();
                JSONObject item = items.optJSONObject(id);
                if (!known.contains(id) || item==null) { bad++; continue; }
                Proof g=null, l=null, a=null;
                if (item.has("genres")) {
                    g=read(item.opt("genres"),id,"genres");
                    if (g==null) bad++;
                }
                if (item.has("originalLanguage")) {
                    l=read(item.opt("originalLanguage"),id,"originalLanguage");
                    if (l==null) bad++;
                }
                if (item.has("audience")) {
                    a=read(item.opt("audience"),id,"audience");
                    if (a==null) bad++;
                }
                Facts facts=new Facts(g,l,a);
                if (facts.any()) accepted.put(id,facts);
            }
            Map<String,Facts> ordered=new LinkedHashMap<>();
            for (String id:known) {
                Facts row=accepted.get(id);
                if (row!=null) ordered.put(id,row);
            }
            return new Classification(version,bad==0?"available":"partial",bad,ordered);
        } catch (JSONException | IllegalArgumentException invalid) {
            return new Classification(version,"invalid",1,Collections.emptyMap());
        }
    }

    private static Proof read(Object object,String id,String field) {
        if (!(object instanceof JSONObject)) return null;
        JSONObject raw=(JSONObject)object;
        try {
            String provider=Wire.id(raw.get("provider"));
            check((field.equals("audience")?"publisher":"tmdb").equals(provider));
            check(Wire.id(raw.get("itemId")).equals(id));
            String issuer="";
            if (field.equals("audience")) {
                issuer=Wire.id(raw.get("issuer"));
                check(issuer.matches("[a-z0-9][a-z0-9-]{1,31}"));
            }
            String ref=Wire.id(raw.get("evidenceId"));
            String stem=provider+":"+(issuer.isEmpty()?"":issuer+":")+id+".";
            check(ref.startsWith(stem) && ref.substring(stem.length()).matches("[A-Za-z0-9_-]{1,24}"));
            String asOf=Wire.date(raw.get("asOf"),false);
            if (field.equals("genres")) {
                JSONArray tags=raw.getJSONArray("values");
                check(tags.length()>0 && tags.length()<=GENRES.size());
                Set<String> values=new java.util.TreeSet<>();
                for(int j=0;j<tags.length();++j) {
                    String tag=Wire.id(tags.get(j));
                    check(GENRES.contains(tag) && values.add(tag));
                }
                boolean complete=raw.has("complete") && Boolean.TRUE.equals(raw.get("complete"));
                if (raw.has("complete")) check(raw.get("complete") instanceof Boolean);
                return new Proof(provider,issuer,id,ref,asOf,"",Collections.unmodifiableSet(values),complete);
            }
            String value=Wire.id(raw.get("value"));
            if (field.equals("originalLanguage")) {
                check(value.length()==2 && ISO_LANG.contains(value));
            } else {
                check(TARGET_POLICY.equals(raw.optString("policy")) &&
                        "explicit-target-audience".equals(raw.optString("basis")) &&
                        ("children".equals(value)||"youth".equals(value)||"other".equals(value)));
            }
            return new Proof(provider,issuer,id,ref,asOf,value,Collections.emptySet(),true);
        } catch (JSONException | IllegalArgumentException invalid) { return null; }
    }

    JSONObject encode() throws JSONException {
        if (state.equals("missing")) return null;
        // Preserve the status across restart without storing an invalid payload or unknown assertion.
        if (state.equals("invalid")) return new JSONObject().put("schema",0);
        JSONObject items=new JSONObject();
        for (Map.Entry<String,Facts> row:records.entrySet()) {
            Facts facts=row.getValue();
            JSONObject entry=new JSONObject();
            if (facts.genres!=null) entry.put("genres",facts.genres.json("genres"));
            if (facts.language!=null) entry.put("originalLanguage",facts.language.json("originalLanguage"));
            if (facts.audience!=null) entry.put("audience",facts.audience.json("audience"));
            items.put(row.getKey(),entry);
        }
        return new JSONObject().put("schema",1).put("catalogVersion",version)
                .put("_invalid",invalidCount).put("items",items);
    }
}
