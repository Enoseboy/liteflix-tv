package app.liteflix.tv.data;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Offline QA: re-evaluate only the PAGE rows and hydrate an already sanitized local projection. */
public final class OfficialPageProbe {
    private OfficialPageProbe(){}
    private static final Pattern PRIVATE=Pattern.compile("https?:|authorization|bearer |[?&]token=",Pattern.CASE_INSENSITIVE);
    private static void check(boolean ok){if(!ok)throw new AssertionError("Official page projection mismatch");}
    public static void main(String[] args)throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("live.json compact.json new-compact.json");
        CatalogData source=CatalogData.parse(CatalogRepository.Document.LIVE,Files.readAllBytes(Path.of(args[0])),false);
        Map<String,CatalogData.Item> pages=new HashMap<>();
        for(CatalogData.Item row:source.items.values()){
            if(!row.kind.equals("PAGE"))continue;
            check(OfficialPage.resolve(row)!=null && row.json(false).getBoolean("officialPage"));
            pages.put(row.id,row);
        }
        int seen=pages.size();
        String sanitized=new String(Files.readAllBytes(Path.of(args[1])),StandardCharsets.UTF_8);
        check(!PRIVATE.matcher(sanitized).find());
        JSONObject snapshot=new JSONObject(sanitized);
        JSONArray all=snapshot.getJSONArray("items");
        int live=0;
        for(int i=0;i<all.length();i++){
            JSONObject entry=all.getJSONObject(i);
            if(!"live".equals(entry.getString("type")))continue;
            ++live;
            if(!"PAGE".equals(entry.getString("routeKind"))) {
                check(!entry.optBoolean("officialPage",false));
                continue;
            }
            CatalogData.Item row=pages.remove(entry.getString("id"));
            check(row!=null && row.title.equals(entry.getString("title"))
                    && row.genre.equals(entry.getString("genre")) && !entry.optBoolean("restricted",false));
            entry.put("officialPage",row.json(false).getBoolean("officialPage"));
        }
        check(pages.isEmpty() && seen>0);
        String text=snapshot.toString();
        check(!PRIVATE.matcher(text).find());
        Files.write(Path.of(args[2]),text.getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
        System.out.println("Official PAGE entries matched by ID, name and group: "+seen+"/"+live+
                ". No website or stream fetched.");
    }
}
