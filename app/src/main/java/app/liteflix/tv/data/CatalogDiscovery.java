package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import app.liteflix.tv.data.CatalogData.Item;
import app.liteflix.tv.data.CatalogData.Rail;
import app.liteflix.tv.data.Classification.Facts;
import app.liteflix.tv.data.Classification.Proof;

import static app.liteflix.tv.data.Wire.check;

/** ID-first display rules shared by the TV bridge and local unit tests. */
final class CatalogDiscovery {
    private CatalogDiscovery() {}
    private enum Truth { YES, NO, UNKNOWN }
    private enum Section {
        MOVIES("movies"),SERIES("series"),YOUTH("youth"),CHILDREN("children"),ANIM("animation"),
        EN_ANIM("englishAnimation"),DOC("documentary"),EN_DOC("englishDocumentary");
        final String id;
        Section(String id) { this.id=id; }
    }

    private static Truth answer(boolean yes) { return yes?Truth.YES:Truth.NO; }
    private static Truth genre(Facts f,String target) {
        if(f.has(target))return Truth.YES;
        return f.genres!=null&&f.genres.complete?Truth.NO:Truth.UNKNOWN;
    }
    private static Truth english(Proof l) { return l==null?Truth.UNKNOWN:answer(l.value.equals("en")); }
    private static Truth audience(Proof a,String target) { return a==null?Truth.UNKNOWN:answer(a.value.equals(target)); }
    private static Truth and(Truth a,Truth b) {
        if (a==Truth.NO || b==Truth.NO) return Truth.NO;
        return a==Truth.YES && b==Truth.YES ? Truth.YES : Truth.UNKNOWN;
    }

    private static Truth classify(Section key,Item item,Facts facts) {
        switch (key) {
            case MOVIES: return answer(item.type.equals("movies"));
            case SERIES: return answer(item.type.equals("series"));
            case YOUTH: return audience(facts.audience,"youth");
            case CHILDREN: return audience(facts.audience,"children");
            case ANIM: return genre(facts,"animation");
            case DOC: return genre(facts,"documentary");
            case EN_ANIM: return and(genre(facts,"animation"),english(facts.language));
            case EN_DOC: return and(genre(facts,"documentary"),english(facts.language));
            default: throw new AssertionError("unknown section");
        }
    }

    /** Snapshot order, no cross-catalog query, case-sensitive slugs and explicit language only. */
    static List<String> select(CatalogData cat,String section,String tag,String originalLanguage,
                               String year,String region) {
        if(cat==null || section==null || tag==null || originalLanguage==null || year==null || region==null)
            return Collections.emptyList();
        if(!(year.isEmpty() || year.matches("[0-9]{4}")) ||
            !(region.isEmpty() || region.matches("[A-Z]{2}")) ||
            !(originalLanguage.isEmpty() || originalLanguage.matches("[a-z]{2}")) ||
            !(tag.isEmpty() || tag.matches("[a-z-]{1,24}")))return Collections.emptyList();
        Section filter=null;
        for(Section candidate:Section.values())if(candidate.id.equals(section)){filter=candidate;break;}
        if(filter==null&&!"all".equals(section))return Collections.emptyList();
        List<String> results=new ArrayList<>();
        for(Item it:cat.items.values()){
            Facts f=it.facts;
            if(filter!=null&&classify(filter,it,f)!=Truth.YES)continue;
            if(!tag.isEmpty()&&!f.has(tag))continue;
            if(!originalLanguage.isEmpty()&&(f.language==null||!originalLanguage.equals(f.language.value)))continue;
            if(!region.isEmpty()&&!region.equals(it.country))continue;
            if(!year.isEmpty()&&!it.date.startsWith(year+"-"))continue;
            results.add(it.id);
        }
        return Collections.unmodifiableList(results);
    }

    static JSONObject sections(CatalogData cat,String status) throws JSONException {
        JSONObject result=new JSONObject();
        int total=cat==null?0:cat.items.size();
        for(Section kind:Section.values()) {
            int known=0;
            JSONArray ids=new JSONArray();
            String state=status;
            if (cat!=null) {
                for(Item it:cat.items.values()) {
                    Truth verdict=classify(kind,it,it.facts);
                    if (verdict!=Truth.UNKNOWN) known++;
                    if (verdict==Truth.YES) ids.put(it.id);
                }
                state=ids.length()>0?"ready":known==total?"empty":"unclassified";
            }
            result.put(kind.id,new JSONObject().put("state",state).put("ids",ids)
                    .put("knownCount",known).put("totalCount",total));
        }
        return result;
    }

    static String today(long now) {
        return new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date(now));
    }

    private static Iterable<String> calendarIds(CatalogData cat) {
        return cat==null?Collections.emptyList() : cat.calendar.isEmpty()?cat.items.keySet():cat.calendar;
    }

    static JSONObject menu(CatalogData cat,String status,String today) throws JSONException {
        JSONArray topics=new JSONArray(), choices=new JSONArray();
        int dated=0;
        JSONObject metadata=Classification.missing("").status();
        if (cat!=null) {
            for (Rail r:cat.rails)
                if (!"trending".equals(r.id) && topics.length()<12) topics.put(r.json());
            TreeMap<String,Integer> counts=new TreeMap<>(Collections.reverseOrder());
            for (String id:calendarIds(cat)) {
                String date=cat.items.get(id).date;
                if (date.isEmpty()) continue;
                dated++;
                String y=date.substring(0,4);
                Integer before=counts.get(y);
                counts.put(y,before==null?1:before+1);
            }
            int here=Integer.parseInt(today.substring(0,4));
            for (int i=Math.min(9999,here+1);i>=Math.max(1,here-11);--i)
                choices.put(String.format(Locale.US,"%04d",i));
            for (Map.Entry<String,Integer> e:counts.entrySet()) {
                if (choices.length()>=24) break;
                int y=Integer.parseInt(e.getKey());
                if (y>1900 && y<here-11 && e.getValue()>=10) choices.put(e.getKey());
            }
            metadata=cat.classification.status();
        }
        return new JSONObject().put("state",status).put("today",today).put("yearChoices",choices)
                .put("datedCount",dated).put("topics",topics).put("metadata",metadata);
    }

    static JSONObject calendar(CatalogData cat,String selector,String today) throws JSONException {
        String validToday=Wire.date(today,false);
        boolean soon="soon".equals(selector);
        check(soon || (selector!=null && selector.matches("[0-9]{4}") && !selector.equals("0000")));
        Map<String,List<String>> days = new TreeMap<>(soon?null:Collections.reverseOrder());
        int total=0;
        for (String id:calendarIds(cat)) {
            String date=cat.items.get(id).date;
            if (date.isEmpty() || (soon?date.compareTo(validToday)<=0:!date.startsWith(selector))) continue;
            List<String> group=days.get(date);
            if (group==null) { group=new ArrayList<>(); days.put(date,group); }
            group.add(id); ++total;
        }
        Map<String,JSONArray> months=new LinkedHashMap<>();
        for (Map.Entry<String,List<String>> day:days.entrySet()) {
            String date=day.getKey(), month=date.substring(0,7);
            JSONArray rows=months.get(month);
            if (rows==null) { rows=new JSONArray(); months.put(month,rows); }
            rows.put(new JSONObject().put("date",date).put("ids",new JSONArray(day.getValue())));
        }
        JSONArray data=new JSONArray();
        for (Map.Entry<String,JSONArray> m:months.entrySet()) {
            String key=m.getKey();
            data.put(new JSONObject().put("key",key)
                    .put("label",Integer.parseInt(key.substring(5))+"月").put("days",m.getValue()));
        }
        return new JSONObject().put("selector",selector).put("total",total).put("months",data);
    }
}
