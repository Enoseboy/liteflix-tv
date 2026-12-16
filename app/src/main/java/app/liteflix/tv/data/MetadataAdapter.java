package app.liteflix.tv.data;

import java.util.Iterator;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import static app.liteflix.tv.data.Wire.check;

/**
 * Reader only. Converts an explicitly versioned metadata map to the existing
 * evidence contract. The canonical classification map always wins; a map without
 * provenance, a different minute's catalog or an untyped ID earns no membership.
 */
final class MetadataAdapter {
    private MetadataAdapter() {}
    static String trustedCategory(String label) {
        switch(label){
            case "动画": case "动画片": case "日本动漫": case "日韩动漫": case "欧美动漫":
            case "国产动漫": case "海外动漫": case "港台动漫": return "animation";
            case "纪录片": case "记录片": return "documentary";
            default: return null;
        }
    }
    private static String genre(Object value) {
        String t=Wire.text(value,32,false);
        switch(t){
            case "动画":return "animation";
            case "纪录片":case "记录片":return "documentary";
            case "家庭":return "family";
            case "儿童":return "kids";
            default:return t;
        }
    }
    private static String audience(Object value)throws JSONException {
        check(value instanceof JSONArray);
        JSONArray labels=(JSONArray)value;
        check(labels.length()==1);
        String t=Wire.text(labels.get(0),12,false);
        switch(t){
            case "少儿":return "youth";
            case "儿童":return "children";
            case "其他":return "other";
            default:return t;
        }
    }
    private static JSONObject field(JSONObject row,String name,String provider)throws JSONException {
        // The ID here is supplied by upstream evidence, never inferred from a numeric title ID.
        JSONObject evidence=row.getJSONObject("provenance").getJSONObject(provider);
        JSONObject p=new JSONObject();
        for(String key:new String[]{"provider","itemId","issuer","evidenceId","asOf","policy","basis"})
            if(evidence.has(key))p.put(key,evidence.get(key));
        Object v=row.get(name);
        if("genres".equals(name)) {
            check(v instanceof JSONArray);
            JSONArray raw=(JSONArray)v;
            check(raw.length()<=32);
            JSONArray tags=new JSONArray();
            for(int i=0;i<raw.length();i++)tags.put(genre(raw.get(i)));
            if(row.has("genres_complete"))p.put("complete",row.get("genres_complete"));
            return p.put("values",tags);
        }
        if("audience".equals(name))return p.put("value",audience(v));
        if("original_language".equals(name))return p.put("value",v);
        return p.put("values",v);
    }
    private static void copy(JSONObject row,JSONObject normalized,String name,String target,String provider)
            throws JSONException {
        if(!row.has(name))return;
        try{normalized.put(target,field(row,name,provider));}
        catch(JSONException|IllegalArgumentException invalid){normalized.put(target,JSONObject.NULL);}
    }
    static JSONObject convert(JSONObject root,String version)throws JSONException {
        JSONObject meta=root.getJSONObject("meta");
        boolean wrapper=meta.has("items");
        check(root.has("metaVersion") || (wrapper && (meta.has("version") || meta.has("catalogVersion"))));
        if(root.has("metaVersion"))check(version.equals(Wire.version(root.get("metaVersion"))));
        if(wrapper && meta.has("version"))check(version.equals(Wire.version(meta.get("version"))));
        if(wrapper && meta.has("catalogVersion"))check(version.equals(Wire.version(meta.get("catalogVersion"))));
        if(wrapper && meta.has("schema"))check(Wire.integer(meta.get("schema"),1,1)==1);
        JSONObject input=wrapper?meta.getJSONObject("items"):meta;
        check(input.length()<=8000);
        JSONObject items=new JSONObject();
        for(Iterator<?> it=input.keys();it.hasNext();){
            String id=(String)it.next();
            JSONObject row=input.optJSONObject(id);
            if(row==null || !id.matches("(movie|tv):[1-9][0-9]{0,9}")){items.put(id,JSONObject.NULL);continue;}
            JSONObject normalized=new JSONObject();
            copy(row,normalized,"genres","genres","tmdb");
            copy(row,normalized,"original_language","originalLanguage","tmdb");
            copy(row,normalized,"audience","audience","publisher");
            copy(row,normalized,"source_types","sourceTypes","cms");
            copy(row,normalized,"langs","langs","cms");
            items.put(id,normalized.length()==0?JSONObject.NULL:normalized);
        }
        return new JSONObject().put("schema",1).put("catalogVersion",version).put("items",items);
    }
}
