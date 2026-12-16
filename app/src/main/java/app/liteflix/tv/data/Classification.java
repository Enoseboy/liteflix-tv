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
        final Proof genres, language, audience, sourceTypes, audioLabels;
        private final Set<String> tags;
        Facts(Proof genres,Proof language,Proof audience,Proof sources,Proof labels) {
            this.genres=genres; this.language=language; this.audience=audience;
            sourceTypes=sources; audioLabels=labels;
            Set<String> all=new java.util.TreeSet<>();
            if(genres!=null)all.addAll(genres.values);
            // A complete, explicit TMDB list takes precedence over secondary CMS categories.
            if(sources!=null && (genres==null || !genres.complete))for(String type:sources.values) {
                String tag=MetadataAdapter.trustedCategory(type);
                if(tag!=null)all.add(tag);
            }
            tags=Collections.unmodifiableSet(all);
        }
        boolean any() { return genres!=null || language!=null || audience!=null || sourceTypes!=null || audioLabels!=null; }
        boolean has(String tag){return tags.contains(tag);}
        JSONObject display() throws JSONException {
            JSONObject out=new JSONObject();
            if(!tags.isEmpty())out.put("genres",new JSONArray(tags));
            if(language!=null)out.put("originalLanguage",language.value);
            if(audience!=null)out.put("audience",audience.value);
            if(sourceTypes!=null)out.put("sourceTypes",new JSONArray(sourceTypes.values));
            if(audioLabels!=null)out.put("langs",new JSONArray(audioLabels.values));
            return out;
        }
    }
    static final Facts UNKNOWN = new Facts(null,null,null,null,null);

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
            if ("cms".equals(provider))return f.put("issuer",issuer).put("values",new JSONArray(values));
            if ("audience".equals(field)) f.put("issuer",issuer).put("policy",TARGET_POLICY).put("basis","explicit-target-audience");
            return f.put("value",value);
        }
    }

    final String version, state, contract;
    final int invalidCount;
    final boolean ignoredMeta;
    private final Map<String,Facts> records;

    private Classification(String version,String state,int invalidCount,Map<String,Facts> records,
                           String contract,boolean ignoredMeta) {
        this.version=version; this.state=state; this.invalidCount=invalidCount;
        this.records=Collections.unmodifiableMap(records);
        this.contract=contract; this.ignoredMeta=ignoredMeta;
    }

    static Classification missing(String version) {
        return new Classification(version,"missing",0,Collections.emptyMap(),"none",false);
    }

    Facts facts(String id) {
        Facts f=records.get(id);
        return f == null ? UNKNOWN : f;
    }

    JSONObject status() throws JSONException {
        return new JSONObject().put("state",state).put("records",records.size()).put("invalidCount",invalidCount)
                .put("version",version).put("contract",contract).put("ignoredMeta",ignoredMeta);
    }

    static Classification parse(JSONObject root,String version,Set<String> known,boolean cache) {
        boolean canonical=root.has("classification");
        boolean meta=root.has("meta");
        if(!canonical&&!meta)return missing(version);
        String contract=canonical?"classification":"meta";
        boolean ignored=canonical&&meta;
        try {
            // Never merge two competing maps, even if one is malformed.
            JSONObject group=canonical?root.getJSONObject("classification"):MetadataAdapter.convert(root,version);
            if(cache) {
                if("meta".equals(group.optString("_origin")))contract="meta";
                ignored=ignored||group.optBoolean("_ignoredMeta",false);
            }
            check(Wire.integer(group.get("schema"),1,1)==1);
            check(group.has("catalogVersion") || group.has("version"));
            if(group.has("catalogVersion"))check(version.equals(Wire.version(group.get("catalogVersion"))));
            if(group.has("version"))check(version.equals(Wire.version(group.get("version"))));
            JSONObject items = group.getJSONObject("items");
            check(items.length() <= 8000);
            int bad = (cache||!canonical) && group.has("_invalid")
                    ? Wire.integer(group.get("_invalid"),0,80000) : 0;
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
                Proof types=read(item.opt("sourceTypes"),id,"sourceTypes");
                Proof langs=read(item.opt("langs"),id,"langs");
                if(item.has("sourceTypes") && types==null)bad++;
                if(item.has("langs") && langs==null)bad++;
                Facts facts=new Facts(g,l,a,types,langs);
                if (facts.any()) accepted.put(id,facts);
            }
            Map<String,Facts> ordered=new LinkedHashMap<>();
            for (String id:known) {
                Facts row=accepted.get(id);
                if (row!=null) ordered.put(id,row);
            }
            return new Classification(version,bad==0?"available":"partial",bad,ordered,contract,ignored);
        } catch (JSONException | IllegalArgumentException invalid) {
            return new Classification(version,"invalid",1,Collections.emptyMap(),contract,ignored);
        }
    }

    private static Proof read(Object object,String id,String field) {
        if (!(object instanceof JSONObject)) return null;
        JSONObject raw=(JSONObject)object;
        try {
            String provider=Wire.id(raw.get("provider"));
            boolean cms="sourceTypes".equals(field)||"langs".equals(field);
            check((cms?"cms":field.equals("audience")?"publisher":"tmdb").equals(provider));
            check(Wire.id(raw.get("itemId")).equals(id));
            String issuer="";
            if (cms || field.equals("audience")) {
                issuer=Wire.id(raw.get("issuer"));
                check(issuer.matches("[a-z0-9][a-z0-9-]{1,31}"));
            }
            String ref=Wire.id(raw.get("evidenceId"));
            String stem=provider+":"+(issuer.isEmpty()?"":issuer+":")+id+".";
            check(ref.startsWith(stem) && ref.substring(stem.length()).matches("[A-Za-z0-9_-]{1,24}"));
            String asOf=Wire.date(raw.get("asOf"),false);
            if(cms){
                JSONArray labels=raw.getJSONArray("values");
                check(labels.length()>0 && labels.length()<=12);
                Set<String> values=new java.util.TreeSet<>();
                for(int i=0;i<labels.length();i++) {
                    String tag=Wire.text(labels.get(i),24,false);
                    check(tag.matches("[0-9A-Za-z \\u3400-\\u9fff·-]{1,24}") && values.add(tag));
                }
                return new Proof(provider,issuer,id,ref,asOf,"",Collections.unmodifiableSet(values),false);
            }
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
        if (state.equals("invalid")) return new JSONObject().put("schema",0).put("_origin",contract)
                .put("_ignoredMeta",ignoredMeta);
        JSONObject items=new JSONObject();
        for (Map.Entry<String,Facts> row:records.entrySet()) {
            Facts facts=row.getValue();
            JSONObject entry=new JSONObject();
            if (facts.genres!=null) entry.put("genres",facts.genres.json("genres"));
            if (facts.language!=null) entry.put("originalLanguage",facts.language.json("originalLanguage"));
            if (facts.audience!=null) entry.put("audience",facts.audience.json("audience"));
            if (facts.sourceTypes!=null)entry.put("sourceTypes",facts.sourceTypes.json("sourceTypes"));
            if (facts.audioLabels!=null)entry.put("langs",facts.audioLabels.json("langs"));
            items.put(row.getKey(),entry);
        }
        return new JSONObject().put("schema",1).put("catalogVersion",version)
                .put("_invalid",invalidCount).put("items",items).put("_origin",contract)
                .put("_ignoredMeta",ignoredMeta);
    }
}
