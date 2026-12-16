package app.liteflix.tv.data;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static app.liteflix.tv.data.CatalogRepository.Document;

public final class OfficialPageTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    private String source;
    private final String name="CCTV-1 综合";
    private final String web="https://tv.cctv.com/live/cctv1/";

    private static JSONObject row(String name,String page)throws Exception{
        return new JSONObject().put("name",name).put("group","本地验证").put("page",page);
    }
    private void feed(JSONObject... rows)throws Exception{
        JSONArray channels=new JSONArray();
        for(JSONObject row:rows)channels.put(row);
        source=new JSONObject().put("version","2026.12.16").put("checked","2026-12-16 10:30 UTC")
                .put("fail",new JSONObject()).put("channels",channels).toString();
    }
    private CatalogRepository open(File dir){
        return new CatalogRepository(dir,d->{
            if(d!=Document.LIVE)throw new IOException("not part of this test");
            return source.getBytes(StandardCharsets.UTF_8);
        },()->1766360000000L);
    }
    private static List<String> ids(CatalogRepository.Snapshot s)throws Exception{
        JSONArray rows=s.toCompactJson().getJSONArray("items");
        List<String> ids=new ArrayList<>();
        for(int i=0;i<rows.length();i++)ids.add(rows.getJSONObject(i).getString("id"));
        return ids;
    }
    private OfficialPage page()throws Exception{
        feed(row(name,web));
        CatalogRepository.Snapshot s=open(tmp.newFolder()).refresh(true);
        assertEquals(1,ids(s).size());
        OfficialPage p=s.officialPage(ids(s).get(0));assertNotNull(p);return p;
    }

    @Test public void pageIsNativeOnlyAndBoundToTheCurrentChannel()throws Exception{
        feed(row(name,web),row("仅目录","https://example.org/"),row("CCTV-2 财经",web));
        File dir=tmp.newFolder();
        CatalogRepository repo=open(dir);
        CatalogRepository.Snapshot s=repo.refresh(true);
        List<String> ids=ids(s);assertEquals(3,ids.size());
        OfficialPage p=s.officialPage(ids.get(0));assertNotNull(p);
        assertEquals(name,p.label());assertEquals(ids.get(0),p.channel());assertEquals(web,p.address());
        assertEquals("tv.cctv.com",p.host());
        assertNull(s.officialPage(ids.get(1)));assertNull(s.officialPage(ids.get(2)));
        assertNull(s.officialPage(web));assertNull(s.officialPage(null));assertNull(s.officialPage("movie:1"));
        JSONObject dto=s.toCompactJson();
        assertFalse(dto.toString().contains("https:"));
        assertFalse(s.toBootstrapJson().toString().contains("tv.cctv.com"));
        assertTrue(dto.getJSONArray("items").getJSONObject(0).getBoolean("officialPage"));
        assertFalse(dto.getJSONArray("items").getJSONObject(1).optBoolean("officialPage"));
        assertNotNull(open(dir).snapshot().officialPage(ids.get(0)));
        feed(row(name,"https://example.org/channel"));
        assertNull(repo.refresh(true).officialPage(ids.get(0)));
        assertNull(open(dir).snapshot().officialPage(ids.get(0)));
        assertNotNull(s.officialPage(ids.get(0))); // old snapshot remains immutable
    }

    @Test public void rejectsUnavailableAndSwappedOrRestrictedRows()throws Exception{
        for(JSONObject row:new JSONObject[]{
            row(name,web+"?lease=private"),row(name,web+"mirror/"),row(name,web.replace("tv.","www.")),
            row(name,web).put("url","https://www.example.org/news.m3u8"),row(name,web).put("url","http://example.org/"),
            row(name,web.replace("cctv1","cctv2")),row("冒名栏目",web),row(name,web+"#redirect")}){
            feed(row,row("其他","https://example.org/"));
            File folder=tmp.newFolder();
            CatalogRepository.Snapshot now=open(folder).refresh(true);
            assertFalse(ids(now).isEmpty());
            for(String id:ids(now))assertNull(now.officialPage(id));
            assertFalse(now.toCompactJson().toString().contains("private"));
            CatalogRepository.Snapshot disk=open(folder).snapshot();
            for(String id:ids(disk))assertNull(disk.officialPage(id));
        }
    }

    @Test public void exactMainFrameHasNoFallbackPaths()throws Exception{
        OfficialPage p=page();
        assertTrue(p.acceptsDocument("GET",web));
        for(String bad:new String[]{null,"",web+"?s=1",web+"#x",web+"..","http://tv.cctv.com/live/cctv1/",
                web+"../cctv1/","https://tv.cctv.com:443/live/cctv1/","https://tv.cctv.com.other.example/live/cctv1/",
                "https://tv.cctv.com@other.example/live/cctv1/","content://other","file:///a","intent://x","javascript:noop()"})
            assertFalse(p.acceptsDocument("GET",bad));
        assertFalse(p.acceptsDocument("POST",web));assertFalse(p.acceptsDocument(null,web));
    }

    @Test public void passiveResourcesAreNotAStreamProxy()throws Exception{
        OfficialPage p=page();
        for(String good:new String[]{"style.css","app/a.jpg","logo.webp?v=2","fonts/desktop.woff2"})
            assertTrue(p.acceptsResource("GET",web+good));
        for(String bad:new String[]{"index.html","app.js","poster.svg","h.m3u8","stream.mp4","x.ts","x.mpd",
                "go?redirect=foo.jpg","foo.jpg?url=https://example.org","foo.jpg?token=abc","../foo.jpg",
                "%2e%2E/m.jpg","a%2Fb.jpg","//z.jpg","x.png#fragment","file.php;a.gif"})
            assertFalse(bad,p.acceptsResource("GET",web+bad));
        for(String bad:new String[]{"https://tv.cctv.com.example.org/x.png","http://tv.cctv.com/x.png",
                "https://tv.cctv.com:443/x.png","https://tv.cctv.com@sample.example/x.png","file:///tmp/a.png",
                "content://app/a.jpg","data:text/plain,x","https://localhost/logo.jpg",null})
            assertFalse(p.acceptsResource("GET",bad));
        assertFalse(p.acceptsResource("POST",web+"a.css"));
    }
}
