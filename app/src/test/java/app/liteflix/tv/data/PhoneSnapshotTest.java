package app.liteflix.tv.data;

import app.liteflix.tv.PlaybackRoute;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

/** Offline verification against snapshots copied from the phone repository data. */
public final class PhoneSnapshotTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static byte[] resource(String name) throws Exception {
        try (InputStream in = PhoneSnapshotTest.class.getResourceAsStream("/phone/" + name)) {
            assertNotNull("missing phone snapshot " + name, in);
            return in.readAllBytes();
        }
    }

    private CatalogRepository.Snapshot snapshot() throws Exception {
        Map<CatalogRepository.Document, byte[]> docs = new EnumMap<>(CatalogRepository.Document.class);
        docs.put(CatalogRepository.Document.CATALOG, resource("catalog.json"));
        docs.put(CatalogRepository.Document.SOURCES, resource("sources.json"));
        docs.put(CatalogRepository.Document.LIVE, resource("live.json"));
        File dir = tmp.newFolder("phone-data");
        return new CatalogRepository(dir, d -> docs.get(d), () -> 1_700_000_000_000L).refresh(true);
    }

    @Test public void parsesPhoneSnapshotsAndResolvesLiveAndVodShapes() throws Exception {
        CatalogRepository.Snapshot snapshot = snapshot();
        assertEquals(8, snapshot.sites().size());
        JSONObject boot = snapshot.toCompactJson();
        String dto = boot.toString();
        assertFalse(dto.contains("http://"));
        assertFalse(dto.contains("https://"));
        assertFalse(dto.contains("auth_key"));
        JSONArray items = boot.getJSONArray("items");
        assertTrue(items.length() >= 1200);
        int liveCount = 0, runtimePlayable = 0;
        String movieId = null, movieTitle = null, movieYear = null;
        for (int i = 0; i < items.length(); i++) {
            JSONObject row = items.getJSONObject(i);
            if ("movies".equals(row.optString("type")) && movieId == null && !row.optString("title").isEmpty()) {
                movieId = row.getString("id");
                movieTitle = row.getString("title");
                String date = row.optString("date");
                movieYear = date.length() >= 4 ? date.substring(0, 4) : "";
            }
            if ("live".equals(row.optString("type"))) {
                liveCount++;
                if (row.optBoolean("runtimePlayable")) runtimePlayable++;
            }
        }
        assertTrue(liveCount >= 70);
        assertTrue(runtimePlayable >= 1);
        List<PlaybackRoute> channels = new LiveResolver(snapshot).all();
        assertTrue(channels.size() >= 50);
        boolean hasQuery = false;
        for (PlaybackRoute route : channels) if (route.url.contains("?")) hasQuery = true;
        assertTrue(hasQuery);

        assertNotNull(movieId);
        JSONObject row = new JSONObject().put("vod_id", 1).put("vod_name", movieTitle)
                .put("vod_year", movieYear).put("type_name", "电影")
                .put("vod_play_from", "主线").put("vod_play_url", "正片$https://media.example/a.m3u8");
        byte[] fixture = new JSONObject().put("list", new JSONArray().put(row))
                .toString().getBytes(StandardCharsets.UTF_8);
        try (PlaybackResolver resolver = new PlaybackResolver(snapshot, site -> (q, t) -> fixture)) {
            List<PlaybackRoute> routes = resolver.resolve(movieId, "s1:e1", 800);
            assertEquals(1, routes.size());
            assertEquals("https://media.example/a.m3u8", routes.get(0).url);
        }
    }
}
