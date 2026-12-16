package app.liteflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Text-only recovery projection of an already parsed repository snapshot. No
 * raw row, route, id, browser object or mutable account entry leaves this class.
 * Even a restricted channel is solely a line of text here.
 */
final class RecoveryShelf {
    enum Tab {
        MOVIES("电影"), SERIES("剧集"), LIVE("频道"), FAVORITES("收藏"), HISTORY("历史");
        final String title;
        Tab(String title) { this.title=title; }
    }
    static final int PAGE=6;
    static final class Row {
        final String title,note;
        Row(String title,String note) { this.title=title; this.note=note; }
    }
    private static final Pattern HIDDEN=Pattern.compile("[\\p{Cc}\\p{Cf}]+");
    private static final Pattern ADDRESS=Pattern.compile("(?i)://|www\\.|[?&](?:token|sign|key)=|[<>]");
    private final List<List<Row>> tabs=new ArrayList<>();
    private final int[] unresolved=new int[Tab.values().length];
    final String catalog,live;
    private final boolean broken;

    private RecoveryShelf(String catalog,String live,boolean broken) {
        this.catalog=catalog;
        this.live=live;
        this.broken=broken;
        for(Tab ignored:Tab.values())tabs.add(new ArrayList<>());
    }
    static RecoveryShelf unavailable() {
        return new RecoveryShelf("读取失败","读取失败",true);
    }
    private static String text(JSONObject o,String key) {
        Object value=o.opt(key);
        return value instanceof String?(String)value:"";
    }
    private static long num(JSONObject o,String key) {
        Object value=o.opt(key);
        return value instanceof Long || value instanceof Integer ? ((Number)value).longValue() : 0;
    }
    private static String last(JSONObject status,String kind) {
        JSONObject info=status==null?null:status.optJSONObject(kind);
        if(info==null)return "无缓存";
        long time=num(info,"lastSuccessMs");
        boolean failed=!text(info,"error").isEmpty()&&!"empty".equals(text(info,"error"));
        if(time<=0||time>=253402300800000L)return failed?"读取失败":"无缓存";
        String date=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT).format(new Date(time));
        return date+(failed?" · 同步失败":info.optBoolean("stale",true)?" · 已过期":"");
    }
    private static String time(long ms) {
        return String.format(Locale.ROOT,"%d:%02d",ms/60000,(ms/1000)%60);
    }
    private static String title(String raw) {
        if(raw.length()>512)return "";
        String plain=HIDDEN.matcher(raw).replaceAll(" ").trim();
        if(ADDRESS.matcher(plain).find())return "";
        return plain.codePointCount(0,plain.length())>120?plain.substring(0,plain.offsetByCodePoints(0,120))+"…":plain;
    }
    static RecoveryShelf from(app.liteflix.tv.data.CatalogRepository.Snapshot snapshot,JSONObject library)
            throws org.json.JSONException {
        return read(snapshot.toCompactJson(),library);
    }
    static RecoveryShelf read(JSONObject catalog,JSONObject library) {
        if(catalog==null||catalog.optInt("schema",0)!=1||library==null)return unavailable();
        JSONArray items=catalog.optJSONArray("items");
        if(items==null||items.length()>16000)return unavailable();
        JSONObject status=catalog.optJSONObject("catalogStatus");
        RecoveryShelf out=new RecoveryShelf(last(status,"catalog"),last(status,"live"),false);
        Map<String,Row> byId=new HashMap<>();
        for(int i=0;i<items.length();i++) {
            JSONObject item=items.optJSONObject(i);
            if(item==null||item.optBoolean("sample")||item.optBoolean("test"))continue;
            String type=text(item,"type");
            Tab tab="movies".equals(type)?Tab.MOVIES:"series".equals(type)?Tab.SERIES:"live".equals(type)?Tab.LIVE:null;
            if(tab==null)continue;
            String id=text(item,"id"), label=title(text(item,"title"));
            if(!Policy.id(id)||label.isEmpty()||byId.containsKey(id)) {
                out.unresolved[tab.ordinal()]++;
                continue;
            }
            String date=text(item,"date");
            String note=tab.title;
            if(tab!=Tab.LIVE&&date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))note+="  ·  "+date.substring(0,4);
            Row row=new Row(label,note);
            byId.put(id,row);
            out.tabs.get(tab.ordinal()).add(row);
        }
        out.attach(Tab.FAVORITES,library.optJSONArray("favorites"),byId,500);
        out.attach(Tab.HISTORY,library.optJSONArray("history"),byId,250);
        return out;
    }
    private void attach(Tab tab,JSONArray entries,Map<String,Row> byId,int cap) {
        if(entries==null)return;
        int n=tab.ordinal();
        Set<String> seen=new HashSet<>();
        unresolved[n]=Math.max(0,entries.length()-cap);
        for(int i=0;i<Math.min(entries.length(),cap);i++) {
            if(tab==Tab.FAVORITES) {
                String id=entries.opt(i) instanceof String?entries.optString(i):"";
                Row row=byId.get(id);
                if(row==null)unresolved[n]++;
                else if(seen.add(id))tabs.get(n).add(row);
                continue;
            }
            JSONObject h=entries.optJSONObject(i);
            if(h==null){unresolved[n]++;continue;}
            String id=text(h,"itemId"),ep=text(h,"episodeId");
            long pos=num(h,"positionMs"),duration=num(h,"durationMs");
            Row row=byId.get(id);
            if(row==null||!Policy.episode(ep)||pos<=0||pos>duration||duration>86400000L) {
                unresolved[n]++;
                continue;
            }
            if(!seen.add(id+"|"+ep))continue;
            String progress=Boolean.TRUE.equals(h.opt("completed"))?"已看完":time(pos)+" / "+time(duration);
            String episode="S"+ep.substring(1).replace(":e"," E");
            tabs.get(n).add(new Row(row.title,episode+"  ·  "+progress));
        }
    }
    List<Row> rows(Tab tab) { return Collections.unmodifiableList(tabs.get(tab.ordinal())); }
    String status(Tab tab) {
        if(broken)return "本机缓存读取失败，请返回后重试。";
        int missing=unresolved[tab.ordinal()];
        if(missing>0)return missing+" 条资料缺失或不完整，未展示。原记录未更改。";
        if(!rows(tab).isEmpty())return "仅列出本机可匹配的资料，不代表可以播放。";
        switch(tab) {
            case HISTORY:return "没有可展示的观看记录。";
            case FAVORITES:return "没有可展示的收藏。";
            case LIVE:return "频道缓存不足，请在完整主页同步。";
            default:return "片库缓存不足，请在完整主页同步。";
        }
    }

    /** Bounded per-tab row focus. BACK: detail → original row → tab → recovery menu. */
    static final class Cursor {
        private final RecoveryShelf shelf;
        private final int[] positions=new int[Tab.values().length];
        private int column;
        private boolean inList,detail;
        Cursor(RecoveryShelf shelf) { this.shelf=shelf; }
        Tab tab(){return Tab.values()[column];}
        int index(){return positions[column];}
        int first(){return (index()/PAGE)*PAGE;}
        boolean list(){return inList;}
        boolean detail(){return detail;}
        boolean input(String key) {
            if("back".equals(key)) {
                if(detail)detail=false;
                else if(inList)inList=false;
                else return false;
                return true;
            }
            boolean ok="activate".equals(key);
            if(detail){if(ok)detail=false;return true;}
            int end=shelf.rows(tab()).size()-1;
            int horizontal="right".equals(key)?1:"left".equals(key)?-1:0;
            if(!inList) {
                if(horizontal!=0)column=Math.max(0,Math.min(Tab.values().length-1,column+horizontal));
                else if(end>=0&&(ok||"down".equals(key)))inList=true;
            } else if(ok)detail=true;
            else if("up".equals(key)&&index()==0)inList=false;
            else {
                int delta="up".equals(key)?-1:"down".equals(key)?1:horizontal*PAGE;
                if(horizontal==0 || (index()/PAGE+horizontal>=0 && index()/PAGE+horizontal<=end/PAGE))
                    positions[column]=Math.max(0,Math.min(end,index()+delta));
            }
            return true;
        }
    }
}
