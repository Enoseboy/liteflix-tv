package app.liteflix.tv.data;

import app.liteflix.tv.PlaybackRoute;
import app.liteflix.tv.data.CatalogRepository.Document;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public final class PlaybackResolverTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final String SOURCES = """
        {"version":"2026.12.20","sites":[
          {"id":"site-a","name":"站点A","api":"https://a.example"},
          {"id":"site-b","name":"站点B","api":"https://b.example"}],
         "fail":{},"checked":"2026-12-20 06:00 UTC"}
        """;
    private static final String CATALOG = """
        {"version":"2026.12.20.0001","updated":"2026-12-20","source":"synthetic",
         "items":{
          "movie:7":["movie",7,"流浪 地球","2026-01-02","",8.0,"","","CN",""],
          "tv:7":["tv",7,"测试剧集","2026-01-03","",0.0,"","","CN","2,1"]},
         "rails":[{"id":"week","title":"本周","ids":["movie:7","tv:7"]}],
         "rankings":[],"calendar":["movie:7","tv:7"]}
        """;

    private CatalogRepository.Snapshot snapshot() throws Exception {
        File dir = tmp.newFolder("data");
        Map<Document, String> docs = new EnumMap<>(Document.class);
        docs.put(Document.SOURCES, SOURCES);
        docs.put(Document.CATALOG, CATALOG);
        docs.put(Document.LIVE, "{\"version\":\"1\",\"channels\":[{\"name\":\"频道\",\"group\":\"组\",\"url\":\"https://live.example/a.m3u8\"}],\"fail\":{},\"checked\":\"2026-12-20 06:00 UTC\"}");
        return new CatalogRepository(dir, d -> {
            String value = docs.get(d);
            if (value == null) throw new IOException("offline");
            return value.getBytes(StandardCharsets.UTF_8);
        }, () -> 1_700_000_000_000L).refresh(false);
    }

    private static byte[] cms(String title, String year, String type, String lines, String play) throws Exception {
        org.json.JSONObject row = new org.json.JSONObject().put("vod_id", 7).put("vod_name", title)
                .put("vod_year", year).put("type_name", type)
                .put("vod_play_from", lines).put("vod_play_url", play);
        return new org.json.JSONObject().put("list", new org.json.JSONArray().put(row))
                .toString().getBytes(StandardCharsets.UTF_8);
    }

    @Test public void resolvesMatchingMovieRoutesAndKeepsRuntimeQueryNative() throws Exception {
        CatalogRepository.Snapshot snapshot = snapshot();
        byte[] movie = cms("流浪地球", "2026", "电影", "主线$$$备用",
                "正片$https://media.example/a.m3u8?token=abc$$$正片$https://backup.example/b.mp4");
        try (PlaybackResolver resolver = new PlaybackResolver(snapshot,
                site -> (query, timeout) -> movie)) {
            List<PlaybackRoute> routes = resolver.resolve("movie:7", "s1:e1", 800);
            assertEquals(2, routes.size());
            assertEquals("site-a", routes.get(0).siteId);
            assertEquals("站点A", routes.get(0).siteName);
            assertEquals("主线", routes.get(0).line);
            assertEquals("正片", routes.get(0).label);
            assertEquals("HLS", routes.get(0).format);
            assertEquals("https://media.example/a.m3u8?token=abc", routes.get(0).url);
            assertEquals("MP4", routes.get(1).format);
            assertEquals("https://backup.example/b.mp4", routes.get(1).url);
            assertFalse(routes.get(0).toString().contains("token=abc"));
        }
    }

    @Test public void selectsEpisodeAcrossSeasonCountsAndRejectsMissingEpisodes() throws Exception {
        CatalogRepository.Snapshot snapshot = snapshot();
        byte[] series = cms("测试剧集", "2026", "剧集", "主线",
                "第1集$https://media.example/e1.m3u8#第2集$https://media.example/e2.m3u8#第3集$https://media.example/e3.m3u8");
        try (PlaybackResolver resolver = new PlaybackResolver(snapshot, site -> (q, t) -> series)) {
            assertEquals("https://media.example/e2.m3u8",
                    resolver.resolve("tv:7", "s1:e2", 800).get(0).url);
            assertEquals("https://media.example/e3.m3u8",
                    resolver.resolve("tv:7", "s2:e1", 800).get(0).url);
            assertTrue(resolver.resolve("tv:7", "s1:e3", 800).isEmpty());
            assertTrue(resolver.resolve("tv:8", "s1:e1", 800).isEmpty());
            assertTrue(resolver.resolve("movie:7", "s9:e1", 800).isEmpty());
        }
    }

    @Test public void planKeepsAllEpisodeRoutesFromSingleSearch() throws Exception {
        CatalogRepository.Snapshot snapshot = snapshot();
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        byte[] series = cms("测试剧集", "2026", "剧集", "主线",
                "第1集$https://media.example/e1.m3u8#第2集$https://media.example/e2.m3u8#第3集$https://media.example/e3.m3u8");
        try (PlaybackResolver resolver = new PlaybackResolver(snapshot, site ->
                site.id.equals("site-a") ? (q, t) -> { calls.incrementAndGet(); return series; } : null)) {
            PlaybackPlan plan = resolver.plan("tv:7", "s1:e1", 800);
            assertEquals(1, calls.get());
            assertEquals(List.of("s1:e1", "s1:e2", "s2:e1"), plan.episodeIds);
            assertEquals("https://media.example/e1.m3u8", plan.routes("s1:e1").get(0).url);
            assertEquals("https://media.example/e2.m3u8", plan.routes("s1:e2").get(0).url);
            assertEquals("https://media.example/e3.m3u8", plan.routes("s2:e1").get(0).url);
            app.liteflix.tv.PlaybackSessionStore.Session session =
                    new app.liteflix.tv.PlaybackSessionStore().register(plan);
            assertEquals(3, session.episodeIds.size());
            assertEquals(1, session.routes("s1:e2").size());
        }
    }

    @Test public void matchesAnnotatedTitlesAndRanksExactBeforeVariants() throws Exception {
        CatalogRepository.Snapshot snapshot = snapshot();
        org.json.JSONArray rows = new org.json.JSONArray();
        for (String[] row : new String[][]{
                {"流浪地球：特别版", "2026", "https://variant.example/a.m3u8"},
                {"流浪地球", "2026", "https://exact.example/a.m3u8"},
                {"流浪地球2", "2026", "https://sequel.example/a.m3u8"},
                {"流浪地球", "2025", "https://old.example/a.m3u8"}}) {
            rows.put(new org.json.JSONObject().put("vod_id", 1).put("vod_name", row[0])
                    .put("vod_year", row[1]).put("type_name", "电影")
                    .put("vod_play_from", "主线").put("vod_play_url", "正片$" + row[2]));
        }
        byte[] data = new org.json.JSONObject().put("list", rows).toString().getBytes(StandardCharsets.UTF_8);
        try (PlaybackResolver resolver = new PlaybackResolver(snapshot, site ->
                site.id.equals("site-a") ? (q, t) -> data : (q, t) -> { throw new IOException("down"); })) {
            List<PlaybackRoute> routes = resolver.resolve("movie:7", "s1:e1", 800);
            assertEquals(2, routes.size());
            assertEquals("https://exact.example/a.m3u8", routes.get(0).url);
            assertEquals("https://variant.example/a.m3u8", routes.get(1).url);
        }
    }

    @Test public void healthSkipsDisabledSourceAndRecoversFromSuccess() throws Exception {
        CatalogRepository.Snapshot snapshot = snapshot();
        SourceHealth health = new SourceHealth();
        java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(1000);
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        byte[] right = cms("流浪地球", "2026", "电影", "新", "正片$https://new.example/a.m3u8");
        CmsMatcher.Adapter failing = (q, t) -> { calls.incrementAndGet(); throw new IOException("down"); };
        CmsMatcher.Adapter working = (q, t) -> { calls.incrementAndGet(); return right; };
        try (PlaybackResolver r = new PlaybackResolver(snapshot,
                site -> site.id.equals("site-a") ? failing : null, health, now::get)) {
            assertTrue(r.resolve("movie:7", "s1:e1", 800).isEmpty());
            assertEquals(1, health.status("site-a", now.get()).failStreak);
            assertTrue(r.resolve("movie:7", "s1:e1", 800).isEmpty());
            assertFalse(health.available("site-a", now.get()));
            assertEquals(2, calls.get());
        }
        try (PlaybackResolver r = new PlaybackResolver(snapshot,
                site -> site.id.equals("site-a") ? failing : null, health, now::get)) {
            assertTrue(r.resolve("movie:7", "s1:e1", 800).isEmpty());
            assertEquals(2, calls.get()); // disabled source was not called again
        }
        now.addAndGet(SourceHealth.FIRST_PAUSE_MS);
        try (PlaybackResolver r = new PlaybackResolver(snapshot,
                site -> site.id.equals("site-a") ? working : null, health, now::get)) {
            assertEquals(1, r.resolve("movie:7", "s1:e1", 800).size());
            assertEquals(0, health.status("site-a", now.get()).failStreak);
        }
    }

    @Test public void skipsWrongYearAndKeepsWorkingWhenOneSiteFails() throws Exception {
        CatalogRepository.Snapshot snapshot = snapshot();
        byte[] wrong = cms("流浪地球", "2025", "电影", "旧", "正片$https://old.example/a.m3u8");
        byte[] right = cms("流浪地球", "2026", "电影", "新", "正片$https://new.example/a.m3u8");
        Map<String, CmsMatcher.Adapter> adapters = new HashMap<>();
        adapters.put("site-a", (q, t) -> { throw new SocketTimeoutException("slow"); });
        adapters.put("site-b", (q, t) -> wrong);
        Map<String, CmsMatcher.Adapter> matching = new HashMap<>();
        matching.put("site-a", (q, t) -> right);
        matching.put("site-b", (q, t) -> { throw new IOException("down"); });
        try (PlaybackResolver resolver = new PlaybackResolver(snapshot, site -> adapters.get(site.id))) {
            assertTrue(resolver.resolve("movie:7", "s1:e1", 600).isEmpty());
        }
        try (PlaybackResolver resolver = new PlaybackResolver(snapshot, site -> matching.get(site.id))) {
            List<PlaybackRoute> routes = resolver.resolve("movie:7", "s1:e1", 600);
            assertEquals(1, routes.size());
            assertEquals("https://new.example/a.m3u8", routes.get(0).url);
            assertEquals("site-a", routes.get(0).siteId);
        }
    }
}
