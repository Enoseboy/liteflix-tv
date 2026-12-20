package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static app.liteflix.tv.data.CatalogRepository.Document;
import static app.liteflix.tv.data.CatalogRepository.Snapshot;
import static org.junit.Assert.*;

public final class CatalogRepositoryTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private final EnumMap<Document, String> answers = new EnumMap<>(Document.class);
    private volatile long now = 1_700_000_000_000L;
    private int calls;
    private File dir;
    private CatalogRepository repo;
    private IOException failure;

    private static final String CATALOG = """
        {"version":"2026.12.16.0631","updated":"2026-12-16","source":"synthetic",
         "items":{"movie:7":["movie",7,"片名","2026-02-21","/p.jpg",8.8,"文本","/b.jpg","",""],
                  "tv:7":["tv",7,"连续剧","2026-01-31","",0.0,"","","CN","2,0,1"]},
         "rails":[{"id":"week-cn","title":"本周国剧","ids":["tv:7","movie:7"]}],
         "rankings":[{"id":"rank-one","title":"第一","ids":["movie:7"]}],
         "calendar":["movie:7","tv:7"]}
        """;
    private static final String SOURCES = """
        {"version":"2026.12.14","help":{},"sites":[
          {"id":"site.0","name":"站点0","api":"https://a.example/","on":true},
          {"id":"site_1","name":"站点1","api":"https://b.example"},
          {"id":"disabled","name":"禁用","api":"https://disabled.example","on":false}],
         "fail":{"site.0":4},"checked":"2026-12-16 08:53 UTC"}
        """;
    private static final String LIVE = """
        {"version":"2026.12.13-2","channels":[
          {"name":"台 A","group":"组一","url":"https://stream.example/a.m3u8"},
          {"name":"台A","group":"重复","url":"https://other.example/other.m3u8"},
          {"name":"台 B","group":"组二","page":"https://www.example/program"},
          {"name":"台 C","group":"组一","url":"https://stream.example/c.m3u8?auth_key=secretXYZ"}],
         "checked":"2026-12-16 08:54 UTC","fail":{"台 A":3}}
        """;

    @Before public void setUp() throws Exception {
        dir = tmp.newFolder("private");
        answers.put(Document.CATALOG, CATALOG);
        answers.put(Document.SOURCES, SOURCES);
        answers.put(Document.LIVE, LIVE);
        repo = open();
    }

    private CatalogRepository open() {
        return new CatalogRepository(dir, this::fetch, () -> now);
    }

    private byte[] fetch(Document key) throws IOException {
        ++calls;
        if (failure != null) throw failure;
        return answers.get(key).getBytes(StandardCharsets.UTF_8);
    }

    private JSONObject status(Snapshot s, String key) throws Exception {
        return s.status().getJSONObject(key);
    }

    private static JSONObject item(JSONObject dto, String name) throws Exception {
        JSONArray a = dto.getJSONArray("items");
        for (int i = 0; i < a.length(); ++i) {
            JSONObject it = a.getJSONObject(i);
            if (it.getString("title").equals(name)) return it;
        }
        throw new AssertionError(name);
    }

    @Test public void clearDiskCachePreservesPinnedStateAndUnrelatedFiles() throws Exception {
        Snapshot previous=repo.refresh(false);
        File preferences=new File(dir,"tv_library.xml");
        assertTrue(preferences.createNewFile());
        assertTrue(new File(dir,"sources.v1.pending").createNewFile());
        assertTrue(repo.clearDiskCache());
        assertTrue(preferences.isFile());
        assertFalse(new File(dir,"sources.v1.pending").exists());
        assertEquals(previous.revision(),repo.snapshot().revision());
        assertTrue(previous.toCompactJson().getJSONArray("items").length()>0);
        assertEquals(0,open().snapshot().toCompactJson().getJSONArray("items").length());
        assertTrue(repo.clearDiskCache());
        assertEquals(previous.revision(),repo.refresh(true).revision());
    }
    @Test public void evictionDoesNotRecurseIntoReplacementDirectories() throws Exception {
        File wrong=new File(dir,"live.v1.cache");
        assertTrue(wrong.mkdir());
        File child=new File(wrong,"keep");
        assertTrue(child.createNewFile());
        assertFalse(repo.clearDiskCache());
        assertTrue(child.exists());
    }

    @Test public void coldOfflineDoesNotInventData() throws Exception {
        assertEquals(0, calls);
        assertFalse(repo.snapshot().needsRetry());
        failure = new IOException("do not print secretXYZ");
        Snapshot s = repo.refresh(false);
        assertEquals(3, calls);
        assertTrue(s.needsRetry());
        assertEquals(0, s.toCompactJson().getJSONArray("items").length());
        for (String key : List.of("catalog","sources","live")) {
            assertTrue(status(s,key).getBoolean("stale"));
            assertEquals(0, status(s,key).getLong("lastSuccessMs"));
            assertEquals("network",status(s,key).getString("error"));
        }
        assertFalse(s.toBootstrapJson().toString().contains("secretXYZ"));
    }

    @Test public void identityAndSeasonGapsSurviveAndNeverInventEpisodes() throws Exception {
        Snapshot s = repo.refresh(false);
        JSONObject b = s.toCompactJson();
        assertEquals(1, b.getInt("schema"));
        assertEquals("tv:7", b.getJSONArray("featured").getString(0));
        assertEquals("movie:7", b.getJSONArray("rankings").getJSONObject(0).getJSONArray("ids").getString(0));
        assertEquals("movie:7", b.getJSONArray("calendar").getString(0));
        assertEquals("movies", item(b,"片名").getString("type"));
        assertEquals(8.8,item(b,"片名").getDouble("rating"),0.01);
        JSONObject series = item(b,"连续剧");
        assertEquals("series",series.getString("type"));
        assertTrue(series.isNull("rating"));
        assertFalse(series.has("episodes"));
        assertFalse(series.getJSONObject("seasonCounts").has("2"));
        assertEquals(1, series.getJSONObject("seasonCounts").getInt("3"));
        assertEquals(List.of("s1:e1","s1:e2","s3:e1"),s.episodeIds("tv:7"));
        assertTrue(s.hasEpisode("tv:7","s3:e1"));
        assertFalse(s.hasEpisode("tv:7","s2:e1"));
        assertFalse(s.hasEpisode("tv:7","s1:e01"));
        assertFalse(s.hasEpisode("movie:7","s1:e2"));
        assertFalse(s.hasEpisode(null,"s1:e1"));
        assertFalse(s.hasEpisode("tv:7",null));
        assertTrue(s.episodeIds("tv:8").isEmpty());
        assertEquals(3,item(s.toBootstrapJson(),"连续剧").getJSONArray("episodes").length());
        assertEquals(List.of("s1:e1"),s.episodeIds("movie:7"));
        assertThrows(UnsupportedOperationException.class,()->s.episodeIds("tv:7").add("bad"));
        answers.put(Document.CATALOG,CATALOG.replace("2,0,1",""));
        assertTrue(repo.refresh(true).episodeIds("tv:7").isEmpty());
    }

    @Test public void membershipIncludesItemsWithoutEpisodesNotUnknownOrUrl() throws Exception {
        answers.put(Document.CATALOG,CATALOG.replace("2,0,1",""));
        Snapshot s = repo.refresh(false);
        assertTrue(s.contains("tv:7"));
        assertTrue(s.episodeIds("tv:7").isEmpty());
        assertTrue(s.contains("movie:7"));
        assertTrue(s.contains(item(s.toCompactJson(),"台 A").getString("id")));
        assertFalse(s.contains("tv:77"));
        assertFalse(s.contains(null));
        assertFalse(s.contains("https://media.example/"));
        assertFalse(s.contains("x".repeat(4096)));
    }

    @Test public void channelsDeduplicateByNormalizedNameAndKeepRouteBoundaries() throws Exception {
        Snapshot s = repo.refresh(false);
        assertEquals(3,status(s,"live").getInt("count"));
        assertEquals(1,status(s,"live").getInt("pageCount"));
        assertEquals(2,status(s,"live").getInt("directCount"));
        assertEquals(1,status(s,"live").getInt("restrictedCount"));
        JSONObject dto = s.toCompactJson();
        String channelId = item(dto,"台 A").getString("id");
        assertTrue(channelId.matches("live:[a-z0-9]+"));
        assertEquals(List.of("s1:e1"),s.episodeIds(channelId));
        assertTrue(s.hasEpisode(channelId,"s1:e1"));
        assertEquals("组一", item(dto,"台 A").getString("genre"));
        assertEquals("PAGE",item(dto,"台 B").getString("routeKind"));
        assertTrue(item(dto,"台 C").getBoolean("restricted"));
        answers.put(Document.LIVE,LIVE.replace("台 A","台a").replace("/a.m3u8","/z.m3u8"));
        assertEquals(channelId, item(repo.refresh(true).toCompactJson(),"台a").getString("id"));
    }

    @Test public void noUrlOrAuthLeakThroughDtoOrDiskAndNoImplicitGrants() throws Exception {
        Snapshot s = repo.refresh(false);
        String dto = s.toBootstrapJson().toString();
        for (String forbidden : List.of("secretXYZ","https:","http:","auth_key","example","/p.jpg","/b.jpg"))
            assertFalse(forbidden,dto.contains(forbidden));
        for (String key : List.of("sources","live")) {
            assertEquals(0,status(s,key).getInt("authorizedCount"));
            assertEquals(0,status(s,key).getInt("verifiedCount"));
        }
        for (File f : dir.listFiles()) {
            String bytes = new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1);
            assertFalse(bytes.contains("secretXYZ"));
            assertFalse(bytes.contains("auth_key"));
        }
        Snapshot disk = open().snapshot();
        assertEquals(s.revision(), disk.revision());
        assertTrue(item(disk.toCompactJson(),"台 C").getBoolean("restricted"));
        assertEquals(1,status(disk,"live").getInt("restrictedCount"));
    }

    @Test public void sitesRespectOrderEnabledFailRootAndTwelveLimit() throws Exception {
        Snapshot s = repo.refresh(false);
        assertEquals(2,s.sites().size());
        assertEquals(4,s.sites().get(0).fail);
        assertEquals("site_1",s.sites().get(1).id);
        JSONObject input = new JSONObject(SOURCES);
        JSONArray a = input.getJSONArray("sites");
        for (String uri : List.of("http://clear.example","https://u:p@b.example","https://a.example?q=x",
                "https://a.example/api.php/provide/vod","https://127.0.0.1","https://a.example#x"))
            a.put(new JSONObject().put("id","bad"+a.length()).put("api",uri).put("name","非法"));
        a.put(new JSONObject().put("id","Bad-ID").put("api","https://bad.example").put("name","非法"));
        for (int i=2; i<15; i++) a.put(new JSONObject().put("id","ok"+i).put("api","https://s"+i+".example").put("name","OK"));
        answers.put(Document.SOURCES,input.toString());
        Snapshot s2 = repo.refresh(true);
        assertEquals(12,s2.sites().size());
        assertEquals("ok2",s2.sites().get(2).id);
        assertEquals("ok11",s2.sites().get(11).id);
        assertThrows(UnsupportedOperationException.class,()->s2.sites().clear());
    }

    @Test public void allExplicitlyDisabledIsNotAStaleEnabledList() throws Exception {
        repo.refresh(false);
        answers.put(Document.SOURCES,SOURCES.replace("\"on\":true","\"on\":false").replace("\"site_1\"","\"site_1\",\"on\":false"));
        assertEquals(0,repo.refresh(true).sites().size());
        assertEquals(0,open().snapshot().sites().size());
        assertFalse(status(open().snapshot(),"sources").getBoolean("stale"));
    }

    @Test public void diskAndMemoryTtlHalfHourAndManualRefresh() throws Exception {
        Snapshot first = repo.refresh(false);
        assertEquals(3,calls);
        now += 1_799_999;
        CatalogRepository cached = open();
        assertEquals(first.revision(),cached.refresh(false).revision());
        assertEquals(3,calls);
        ++now;
        assertTrue(status(cached.snapshot(),"sources").getBoolean("stale"));
        cached.refresh(false);
        assertEquals(6,calls);
        cached.refresh(true);
        assertEquals(9,calls);
        assertFalse(status(cached.snapshot(),"sources").getBoolean("stale"));
        assertEquals(now,status(cached.snapshot(),"sources").getLong("lastSuccessMs"));
        assertEquals("2026-12-16 08:54 UTC",status(cached.snapshot(),"live").getString("checked"));
        --now;
        cached.refresh(false);
        assertEquals(12,calls);
    }

    @Test public void timeoutRetainsSnapshotThenRetriesOnlyStaleFeeds() throws Exception {
        Snapshot good = repo.refresh(false);
        assertFalse(good.needsRetry());
        long before = now;
        now += 1_800_000;
        failure = new SocketTimeoutException("secretXYZ");
        Snapshot err = repo.refresh(false);
        assertTrue(err.needsRetry());
        assertEquals(good.revision(),err.revision());
        assertEquals(before,status(err,"live").getLong("lastSuccessMs"));
        assertEquals("timeout",status(err,"live").getString("error"));
        failure = null;
        answers.put(Document.LIVE,"{}");
        Snapshot partial = repo.refresh(false);
        assertEquals(9,calls);
        assertTrue(status(partial,"live").getBoolean("stale"));
        assertFalse(status(partial,"catalog").getBoolean("stale"));
        assertEquals(3,status(partial,"live").getInt("count"));
        answers.put(Document.LIVE,LIVE);
        Snapshot healed=repo.refresh(false);
        assertFalse(status(healed,"live").getBoolean("stale"));
        assertFalse(healed.needsRetry());
        assertEquals(10,calls);
    }

    @Test public void rejectCorruptPartialDanglingAndOversizedDocuments() throws Exception {
        Snapshot good = repo.refresh(false);
        for (String invalid : List.of("", "<html>", "{}", CATALOG+"junk", CATALOG.replace("\"calendar\"","\"other\""),
                CATALOG.replace("movie:7","movie:8"), CATALOG.replace("\"tv:7\",\"movie:7\"","\"tv:8\",\"movie:7\""),
                CATALOG.replace("2,0,1","2000000"), CATALOG.replace("\"片名\"","\"https://evil.example\""),
                CATALOG.replace("2026-02-21","2026-02-30"), "[".repeat(100_000), " ".repeat(4_300_000))) {
            answers.put(Document.CATALOG,invalid);
            Snapshot failed = repo.refresh(true);
            assertTrue(status(failed,"catalog").getBoolean("stale"));
            assertEquals(good.revision(),failed.revision());
            assertEquals(good.revision(),open().snapshot().revision());
        }
        answers.put(Document.SOURCES,SOURCES.replace("\"sites\"","\"unknown\""));
        answers.put(Document.LIVE,LIVE.replace("\"channels\"","\"unknown\""));
        Snapshot failed = repo.refresh(true);
        assertTrue(status(failed,"sources").getBoolean("stale"));
        assertTrue(status(failed,"live").getBoolean("stale"));
        assertEquals(good.revision(),open().snapshot().revision());
    }

    @Test public void downgradeCannotReplaceNewerCache() throws Exception {
        Snapshot good = repo.refresh(false);
        answers.put(Document.CATALOG,CATALOG.replace("0631","0500"));
        answers.put(Document.LIVE,LIVE.replace("08:54 UTC","08:52 UTC"));
        answers.put(Document.SOURCES,SOURCES.replace("12.14","12.9"));
        Snapshot bad = repo.refresh(true);
        for (String key : List.of("catalog","sources","live"))
            assertEquals("older",status(bad,key).getString("error"));
        assertEquals(good.revision(),open().snapshot().revision());
    }

    @Test public void pinnedOldSnapshotIsImmutableDuringReplacement() throws Exception {
        Snapshot old = repo.refresh(false);
        JSONObject hacked = old.toCompactJson();
        item(hacked,"连续剧").put("title","polluted");
        hacked.getJSONArray("featured").put(0,"movie:7");
        answers.put(Document.CATALOG,CATALOG.replace("连续剧","另一部").replace("2,0,1","1"));
        Snapshot newer = repo.refresh(true);
        assertNotEquals(old.revision(),newer.revision());
        assertEquals(1,newer.episodeIds("tv:7").size());
        assertEquals(3,old.episodeIds("tv:7").size());
        assertEquals("tv:7",old.toCompactJson().getJSONArray("featured").getString(0));
        assertEquals("tv:7",item(old.toCompactJson(),"连续剧").getString("id"));
        assertEquals(newer.revision(),open().snapshot().revision());
    }

    @Test public void corruptDiskIsIsolatedAndSelfHeals() throws Exception {
        Snapshot good = repo.refresh(false);
        File live = Arrays.stream(dir.listFiles()).filter(f->f.getName().startsWith("live")).findFirst().orElseThrow();
        byte[] data = Files.readAllBytes(live.toPath());
        data[data.length-1] ^= 1;
        Files.write(live.toPath(),data);
        CatalogRepository after = open();
        assertEquals(0,status(after.snapshot(),"live").getInt("count"));
        assertEquals(2,status(after.snapshot(),"catalog").getInt("count"));
        assertEquals(good.revision(),after.refresh(false).revision());
        assertEquals(4,calls);
    }

    @Test public void refreshDoesNotBlockReadersOrRaceAnotherRefresh() throws Exception {
        Snapshot first = repo.refresh(false);
        CountDownLatch waiting = new CountDownLatch(1), release = new CountDownLatch(1);
        CatalogRepository slow = new CatalogRepository(dir, d -> {
            if (d == Document.CATALOG) {
                waiting.countDown();
                try {
                    if (!release.await(4, TimeUnit.SECONDS)) throw new IOException("test timeout");
                } catch (InterruptedException e) { throw new IOException(e); }
            }
            return fetch(d);
        }, () -> now);
        FutureTask<Snapshot> work = new FutureTask<>(()->slow.refresh(true));
        Thread t = new Thread(work);
        t.start();
        try {
            assertTrue(waiting.await(2, TimeUnit.SECONDS));
            assertEquals(first.revision(),slow.snapshot().revision());
            assertEquals(first.revision(),slow.refresh(true).revision());
            assertFalse(work.isDone());
        } finally { release.countDown(); }
        work.get(4,TimeUnit.SECONDS);
        assertEquals(6,calls);
    }

    @Test public void endpointsAreExactlyTheThreePublicStaticDocuments() {
        assertEquals(3,Document.values().length);
        for (Document doc : Document.values()) {
            assertEquals("https://raw.githubusercontent.com/Enoseboy/liteflix-catalog/main/"
                    +doc.name().toLowerCase(java.util.Locale.ROOT)+".json", doc.endpoint());
        }
    }
}
