package app.liteflix.tv.data;

import app.liteflix.tv.PlaybackRoute;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public final class LiveResolverTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private CatalogRepository.Snapshot snapshot(String live) throws Exception {
        File dir = tmp.newFolder("live-data");
        Map<CatalogRepository.Document, String> docs = new EnumMap<>(CatalogRepository.Document.class);
        docs.put(CatalogRepository.Document.SOURCES,
                "{\"version\":\"1\",\"sites\":[{\"id\":\"a\",\"name\":\"A\",\"api\":\"https://a.example\"}],\"fail\":{},\"checked\":\"2026-12-20 06:00 UTC\"}");
        docs.put(CatalogRepository.Document.CATALOG,
                "{\"version\":\"1\",\"updated\":\"2026-12-20\",\"source\":\"synthetic\",\"items\":{\"movie:1\":[\"movie\",1,\"电影\",\"2026-01-01\",\"\",0,\"\",\"\",\"CN\",\"\"]},\"rails\":[{\"id\":\"r\",\"title\":\"R\",\"ids\":[\"movie:1\"]}],\"rankings\":[],\"calendar\":[\"movie:1\"]}");
        docs.put(CatalogRepository.Document.LIVE, live);
        return new CatalogRepository(dir, d -> docs.get(d).getBytes(StandardCharsets.UTF_8), () -> 1_700_000_000_000L).refresh(false);
    }

    @Test public void resolvesDirectHttpsLiveChannelsAndRejectsRestrictedOrRemoteInput() throws Exception {
        String live = """
            {"version":"1","checked":"2026-12-20 06:00 UTC","fail":{},
             "channels":[
              {"name":"测试高清","group":"卫视","url":"https://live.example/a.m3u8"},
              {"name":"备选流","group":"地方","url":"https://live.example/b.flv"},
              {"name":"带参","group":"地方","url":"https://live.example/c.m3u8?token=secret"},
              {"name":"官网台","group":"央视","page":"https://www.cctv.com/live/"}]}
            """;
        CatalogRepository.Snapshot snapshot = snapshot(live);
        LiveResolver resolver = new LiveResolver(snapshot);
        // Find the generated channel ids through the public bootstrap projection.
        org.json.JSONArray items = snapshot.toCompactJson().getJSONArray("items");
        String direct = null, flv = null, query = null;
        for (int i = 0; i < items.length(); i++) {
            org.json.JSONObject row = items.getJSONObject(i);
            if ("live".equals(row.optString("type"))) {
                String name = row.optString("title");
                if ("测试高清".equals(name)) direct = row.getString("id");
                if ("备选流".equals(name)) flv = row.getString("id");
                if ("带参".equals(name)) query = row.getString("id");
            }
        }
        assertNotNull(direct); assertNotNull(flv);
        List<PlaybackRoute> routes = resolver.resolve(direct);
        assertEquals(1, routes.size());
        assertEquals("https://live.example/a.m3u8", routes.get(0).url);
        assertEquals("HLS", routes.get(0).format);
        assertEquals("卫视", routes.get(0).siteName);
        List<PlaybackRoute> all = resolver.all();
        assertEquals(3, all.size());
        assertEquals(direct, all.get(0).itemId);
        assertEquals("FLV", resolver.resolve(flv).get(0).format);
        List<PlaybackRoute> signedRoute = resolver.resolve(query);
        assertEquals(1, signedRoute.size());
        assertEquals("https://live.example/c.m3u8?token=secret", signedRoute.get(0).url);
        assertTrue(resolver.resolve(query).size()==1);
        assertTrue(resolver.resolve("live:unknown").isEmpty());
        assertTrue(resolver.resolve("https://evil.example/a.m3u8").isEmpty());
        assertFalse(resolver.officialPage(direct));
    }
}
