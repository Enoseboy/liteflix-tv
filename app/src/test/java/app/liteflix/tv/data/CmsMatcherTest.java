package app.liteflix.tv.data;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;
import static app.liteflix.tv.data.CmsMatcher.*;

public final class CmsMatcherTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private CatalogRepository.Snapshot snapshot;
    private static final String A = "https://a.example", B = "https://b.example";
    private static final byte[] EMPTY = "{\"list\":[]}".getBytes(StandardCharsets.UTF_8);

    @Before public void setup() throws Exception {
        byte[] sources = """
            {"version":"2026.12.16","fail":{"a":2},"checked":"2026-12-16 08:54 UTC",
             "sites":[{"id":"a","name":"测试A","api":"https://a.example"},
                      {"id":"b","name":"测试B","api":"https://b.example"},
                      {"id":"c","name":"禁用","api":"https://c.example","on":false}]}
            """.getBytes(StandardCharsets.UTF_8);
        snapshot = new CatalogRepository(tmp.newFolder(),d -> {
            if (d != CatalogRepository.Document.SOURCES) throw new IOException("offline");
            return sources;
        },System::currentTimeMillis).refresh(false);
    }

    private static byte[] fixture(String title, String year, String from, String urls) throws Exception {
        JSONObject item = new JSONObject().put("vod_id",42).put("vod_name",title)
                .put("vod_year",year).put("type_name","电影").put("vod_play_from",from).put("vod_play_url",urls);
        return new JSONObject().put("list",new JSONArray().put(item)).toString().getBytes(StandardCharsets.UTF_8);
    }

    @Test public void noAuthorizationIsImpliedByNameOrHostOrMetadata() throws Exception {
        AtomicInteger probes = new AtomicInteger();
        Adapter never = (q,intTimeout) -> { probes.incrementAndGet(); return EMPTY; };
        try (CmsMatcher matcher = new CmsMatcher(List.of(
                new Binding("a","https://prior-a.example",never),
                new Binding("typo",B,never),new Binding("c","https://c.example",never)))) {
            Result result = matcher.search(snapshot,"电影",600);
            assertEquals(0,probes.get());
            assertEquals(2,result.skipped);
            assertEquals(0,result.completed);
            assertTrue(result.hits.isEmpty());
        }
    }

    @Test public void parseLinesAndLabelsButNeverTreatPageOrSensitiveQueryAsMedia() throws Exception {
        byte[] data = fixture("电影","2025","主线$$$备用",
                "第一集$https://media.example/a.m3u8#第二集$https://media.example/b.mp4"
                +"#坏$http://bad.example/c.mp4#跳转$https://web.example/watch?url=x.m3u8"
                +"$$$预告$https://preview.example/one.mp4#签名$https://d.example/x.m3u8?token=private"
                +"#网页$https://page.example/page.html#嵌套$javascript:alert(1)");
        try (CmsMatcher matcher = new CmsMatcher(List.of(new Binding("a",A,(q,t)->data)))) {
            Result r = matcher.search(snapshot,"电影",900);
            assertEquals(1,r.completed); assertEquals(1,r.skipped);
            assertEquals(1,r.hits.size());
            List<Choice> choices = r.hits.get(0).choices;
            assertEquals(4,choices.size());
            assertEquals("第一集",choices.get(0).label);
            assertEquals("HLS",choices.get(0).format);
            assertEquals("MP4",choices.get(1).format);
            assertEquals("备用",choices.get(2).line);
            assertEquals("签名",choices.get(3).label);
            assertEquals("HLS",choices.get(3).format);
            assertEquals("https://d.example/x.m3u8?token=private",choices.get(3).candidate.toString());
            assertNotEquals(choices.get(0).id,choices.get(1).id);
            assertThrows(UnsupportedOperationException.class,choices::clear);
        }
    }

    @Test public void nullListIsEmptyNotFailure() throws Exception {
        byte[] data = "{\"code\":1,\"msg\":\"empty\",\"list\":null}".getBytes(StandardCharsets.UTF_8);
        try (CmsMatcher matcher = new CmsMatcher(List.of(new Binding("a",A,(q,t)->data)))) {
            Result r = matcher.search(snapshot,"没有结果",900);
            assertEquals(1,r.completed); assertEquals(0,r.failed);
            assertTrue(r.hits.isEmpty());
        }
    }

    @Test public void parallelDedupUsesStableUpstreamOrderNotResponseSpeed() throws Exception {
        byte[] first = fixture("影片","2025","甲","正片$https://m.example/a.m3u8");
        byte[] second = fixture("影片","2025","乙","正片$https://m.example/a.m3u8#正片$https://m.example/b.mp4");
        CountDownLatch bRan = new CountDownLatch(1);
        try (CmsMatcher matcher = new CmsMatcher(List.of(
                new Binding("b",B,(q,t)->{ bRan.countDown(); return second; }),
                new Binding("a",A,(q,t)->{
                    if (!bRan.await(700,TimeUnit.MILLISECONDS)) throw new IOException("not parallel");
                    return first;
                })))) {
            Result result = matcher.search(snapshot,"影片",1200);
            assertEquals(2,result.completed);
            assertEquals(1,result.hits.size());
            Hit hit = result.hits.get(0);
            assertEquals(2,hit.choices.size());
            assertEquals("a",hit.choices.get(0).siteId);
            assertEquals("b",hit.choices.get(1).siteId);
            assertTrue(hit.id.matches("cms:[0-9a-f]{24}"));
        }
    }

    @Test public void titleAloneDoesNotMergeDifferentCutsOrUnknownYears() throws Exception {
        for (String year : List.of("2024","")) {
            byte[] first = fixture("影片","2025","甲","正片$https://m.example/a.m3u8");
            byte[] second = fixture("影片",year,"乙","正片$https://m.example/b.mp4");
            try (CmsMatcher matcher = new CmsMatcher(List.of(new Binding("a",A,(q,t)->first),new Binding("b",B,(q,t)->second)))) {
                assertEquals(2,matcher.search(snapshot,"影片",1000).hits.size());
            }
        }
    }

    @Test public void timeoutDoesNotDropOtherSiteOrBecomeFallbackAuthorization() throws Exception {
        byte[] first = fixture("影片","2025","甲","正片$https://m.example/a.m3u8");
        CountDownLatch stalled = new CountDownLatch(1);
        try (CmsMatcher matcher = new CmsMatcher(List.of(
                new Binding("a",A,(q,t)->first),new Binding("b",B,(q,t)->{stalled.await();return EMPTY;})))) {
            long started = System.nanoTime();
            Result r = matcher.search(snapshot,"影片",500);
            assertEquals(1,r.timedOut);
            assertEquals(1,r.completed);
            assertEquals(1,r.hits.size());
            assertTrue(System.nanoTime()-started < TimeUnit.SECONDS.toNanos(2));
        } finally { stalled.countDown(); }
    }

    @Test public void transportFailureIsRedactedAndRequestBoundariesHold() throws Exception {
        try (CmsMatcher matcher = new CmsMatcher(List.of(
                new Binding("a",A,(q,t)->{throw new SocketTimeoutException("private");}),
                new Binding("b",B,(q,t)->new byte[]{0,1,2})))) {
            Result r = matcher.search(snapshot,"影片",800);
            assertEquals(1,r.timedOut);
            assertEquals(1,r.failed);
            assertThrows(IllegalArgumentException.class,()->matcher.search(snapshot,"https://x.example",500));
            assertThrows(IllegalArgumentException.class,()->matcher.search(snapshot,"影片",60000));
        }
    }
}
