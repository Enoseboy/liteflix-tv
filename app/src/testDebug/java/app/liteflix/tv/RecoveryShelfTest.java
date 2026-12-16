package app.liteflix.tv;

import app.liteflix.tv.data.CatalogRepository;
import app.liteflix.tv.data.RecoveryCacheFixture;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import static app.liteflix.tv.RecoveryShelf.Tab.*;
import static org.junit.Assert.*;

public final class RecoveryShelfTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    private static JSONObject doc(int count) throws Exception {
        JSONArray items=new JSONArray();
        for(int i=0;i<count;i++)
            items.put(new JSONObject().put("id","movie:"+i).put("title","电影 "+i).put("type","movies")
                    .put("date","2003-05-25").put("url","https://never.example/sensitive"));
        return new JSONObject().put("schema",1).put("items",items);
    }
    private static JSONObject history(String id,String episode,long ms) throws Exception {
        return new JSONObject().put("itemId",id).put("episodeId",episode).put("positionMs",ms)
            .put("durationMs",7200000).put("completed",false).put("cut","do-not-display");
    }
    private static RecoveryShelf.Cursor cursor(int count) throws Exception {
        return new RecoveryShelf.Cursor(RecoveryShelf.read(doc(count),new JSONObject()));
    }
    @Test public void handlesMissingOrDamagedCacheWithoutFabricatingResults() throws Exception {
        assertTrue(RecoveryShelf.read(new JSONObject(),new JSONObject()).status(MOVIES).contains("读取失败"));
        RecoveryShelf empty=RecoveryShelf.read(doc(0),new JSONObject());
        assertEquals("无缓存",empty.catalog);
        assertEquals("无缓存",empty.live);
        assertTrue(empty.rows(LIVE).isEmpty());
        assertTrue(empty.status(LIVE).contains("缓存不足"));
        assertTrue(empty.status(HISTORY).contains("没有可展示"));
        RecoveryShelf.Cursor c=cursor(0);
        assertTrue(c.input("down"));assertFalse(c.list());assertFalse(c.input("back"));
    }
    @Test public void independentSyncDatesAndErrorsNotGuessedFromListLength() throws Exception {
        JSONObject dates=new JSONObject()
            .put("catalog",new JSONObject().put("lastSuccessMs",1700000000000L).put("stale",true))
            .put("live",new JSONObject().put("lastSuccessMs",0L).put("error","cache_read"));
        RecoveryShelf s=RecoveryShelf.read(doc(1).put("catalogStatus",dates),new JSONObject());
        assertTrue(s.catalog.startsWith("2023-11"));assertTrue(s.catalog.contains("已过期"));
        assertEquals("读取失败",s.live);assertEquals(1,s.rows(MOVIES).size());
    }
    @Test public void stableFavoritesOnlyAndUnmatchedStayCounted() throws Exception {
        JSONObject lib=new JSONObject().put("favorites",new JSONArray().put("movie:3").put("movie:0")
                .put("movie:3").put("movie:99").put(JSONObject.NULL));
        JSONObject doc=doc(4);
        String prior=lib.toString(),oldDoc=doc.toString();
        RecoveryShelf s=RecoveryShelf.read(doc,lib);
        assertEquals("电影 3",s.rows(FAVORITES).get(0).title);
        assertEquals("电影 0",s.rows(FAVORITES).get(1).title);
        assertEquals(2,s.rows(FAVORITES).size());
        assertTrue(s.status(FAVORITES).startsWith("2 条"));
        assertEquals(prior,lib.toString());assertEquals(oldDoc,doc.toString());
        assertThrows(UnsupportedOperationException.class,()->s.rows(FAVORITES).clear());
        doc.getJSONArray("items").getJSONObject(3).put("title","已变更");
        assertEquals("电影 3",s.rows(FAVORITES).get(0).title);
    }
    @Test public void episodesDeduplicateByItemAndEpisodeNotDisplayTitle() throws Exception {
        JSONArray rows=new JSONArray().put(history("movie:0","s2:e3",66531))
          .put(history("movie:0","s2:e3",1000))
          .put(history("movie:0","s2:e2",7200000).put("completed",true))
          .put(history("movie:0","s1:e1",0)).put(history("movie:0","../s",3200))
          .put(history("movie:0","s3:e1",7200001)).put(history("movie:8","s3:e1",1800));
        RecoveryShelf s=RecoveryShelf.read(doc(1),new JSONObject().put("history",rows));
        assertEquals(2,s.rows(HISTORY).size());
        assertEquals("S2 E3  ·  1:06 / 120:00",s.rows(HISTORY).get(0).note);
        assertEquals("S2 E2  ·  已看完",s.rows(HISTORY).get(1).note);
        assertTrue(s.status(HISTORY).startsWith("4 条"));
    }
    @Test public void stripsControlCodesAddressesMarkupAndNeverShowsCredentials() throws Exception {
        JSONObject d=doc(9);
        JSONArray items=d.getJSONArray("items");
        String[] names={"<img src=x>","https://x.example","  ","x?token=abc","www.example","abc\u202E\nxyz"};
        for(int i=0;i<names.length;i++)items.getJSONObject(i).put("title",names[i]);
        items.getJSONObject(6).put("sample",true);
        items.getJSONObject(7).put("id","../evil");
        items.getJSONObject(8).put("id","movie:5");
        RecoveryShelf s=RecoveryShelf.read(d,new JSONObject());
        assertEquals(1,s.rows(MOVIES).size());assertEquals("abc xyz",s.rows(MOVIES).get(0).title);
        assertEquals("电影  ·  2003",s.rows(MOVIES).get(0).note);
        assertTrue(s.status(MOVIES).startsWith("7 条"));
    }
    @Test public void neverSplitsSupplementaryCharacters() throws Exception {
        JSONObject d=doc(1);String name="𠀀".repeat(121);
        d.getJSONArray("items").getJSONObject(0).put("title",name);
        assertEquals("𠀀".repeat(120)+"…",RecoveryShelf.read(d,new JSONObject()).rows(MOVIES).get(0).title);
    }
    @Test public void backReturnsToExactRowPageTabAndMenu() throws Exception {
        RecoveryShelf.Cursor c=cursor(17);
        c.input("down");c.input("right");c.input("down");c.input("activate");
        assertEquals(7,c.index());assertEquals(6,c.first());assertTrue(c.detail());
        c.input("down");c.input("right");assertEquals(7,c.index());
        assertTrue(c.input("back"));assertFalse(c.detail());assertTrue(c.list());
        assertEquals(7,c.index());assertTrue(c.input("back"));assertFalse(c.list());
        c.input("right");assertEquals(SERIES,c.tab());assertEquals(0,c.index());
        c.input("left");assertEquals(MOVIES,c.tab());assertEquals(7,c.index());
        c.input("activate");assertTrue(c.list());assertEquals(7,c.index());
        assertTrue(c.input("back"));assertFalse(c.input("back"));
    }
    @Test public void noWrapOnPageTabAndRecordEdges() throws Exception {
        RecoveryShelf.Cursor c=cursor(14);
        for(int i=0;i<10;i++)c.input("right");
        assertEquals(HISTORY,c.tab());assertFalse(c.list());
        for(int i=0;i<10;i++)c.input("left");
        assertEquals(MOVIES,c.tab());c.input("down");c.input("up");assertFalse(c.list());
        c.input("down");c.input("left");assertEquals(0,c.index());
        for(int i=0;i<5;i++)c.input("down");
        c.input("right");assertEquals(11,c.index());c.input("right");assertEquals(13,c.index());
        c.input("down");c.input("right");assertEquals(13,c.index());assertEquals(12,c.first());
        c.input("activate");c.input("activate");assertTrue(c.list());assertFalse(c.detail());
    }
    @Test public void staleDiskRemainsReadableWithoutNetworkOrMutatingBytes() throws Exception {
        File dir=tmp.newFolder("reader");
        AtomicInteger calls=new AtomicInteger();
        CatalogRepository repo=RecoveryCacheFixture.open(dir,true,calls);
        File[] files=dir.listFiles();assertNotNull(files);assertEquals(2,files.length);
        Map<File,byte[]> before=new HashMap<>();
        for(File f:files)before.put(f,Files.readAllBytes(f.toPath()));
        RecoveryShelf s=RecoveryShelf.from(repo.snapshot(),new JSONObject());
        assertEquals(1,s.rows(MOVIES).size());assertEquals(1,s.rows(SERIES).size());
        assertEquals(2,s.rows(LIVE).size());assertNotEquals(s.catalog,s.live);
        assertTrue(s.catalog.contains("已过期"));
        assertEquals(0,calls.get());assertEquals(2,dir.list().length);
        for(File f:files)assertArrayEquals(before.get(f),Files.readAllBytes(f.toPath()));
    }
    @Test public void noCacheDoesNotStartRefreshOrCreateDirectories() throws Exception {
        File root=new File(tmp.getRoot(),"absent");
        AtomicInteger calls=new AtomicInteger();
        CatalogRepository repo=RecoveryCacheFixture.open(root,false,calls);
        RecoveryShelf s=RecoveryShelf.from(repo.snapshot(),new JSONObject().put("favorites",new JSONArray().put("tv:7")));
        assertEquals(0,calls.get());assertFalse(root.exists());
        assertTrue(s.rows(FAVORITES).isEmpty());assertTrue(s.status(FAVORITES).startsWith("1 条"));
    }
}
