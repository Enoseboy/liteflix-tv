package app.liteflix.tv;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.*;

public final class PlaybackSessionStoreTest {
    private static PlaybackRoute route(String item, String ep, String url) {
        return new PlaybackRoute(item, ep, "site.a", "站点A", "主线", "正片", "HLS", url, 0);
    }

    @Test public void routeValidationKeepsOnlyHttpsAndHidesUrlFromToString() {
        PlaybackRoute route = route("movie:7", "s1:e1", "https://media.example/a.m3u8?token=secretXYZ");
        assertTrue(route.toString().contains("movie:7"));
        assertFalse(route.toString().contains("secretXYZ"));
        assertFalse(route.toString().contains("media.example"));
        assertTrue(route.compatible(route("movie:7", "s1:e1", "https://backup.example/b.mp4")));
        assertFalse(route.compatible(route("movie:7", "s1:e2", "https://backup.example/b.mp4")));
        for (String bad : Arrays.asList("http://media.example/a.m3u8", "https://u:p@media.example/a.m3u8",
                "https://media.example/a.m3u8#frag", "https://127.0.0.1/a.m3u8", "file:///a.m3u8",
                "https://media.example/" + "a".repeat(4100))) {
            assertThrows(bad, IllegalArgumentException.class, () -> route("movie:7", "s1:e1", bad));
        }
        assertThrows(IllegalArgumentException.class, () -> new PlaybackRoute("bad id", "s1:e1", "site.a",
                "A", "line", "label", "HLS", "https://media.example/a.m3u8", 0));
        assertThrows(IllegalArgumentException.class, () -> new PlaybackRoute("movie:7", "s1:e1", "site.a",
                "A", "line", "label", "DASH", "https://media.example/a.m3u8", 0));
    }

    @Test public void sessionTokensAreOpaqueBoundAndExpire() {
        AtomicLong now = new AtomicLong(1000);
        PlaybackSessionStore store = new PlaybackSessionStore(now::get, 5000);
        List<PlaybackRoute> routes = Arrays.asList(
                route("movie:7", "s1:e1", "https://media.example/a.m3u8"),
                route("movie:7", "s1:e1", "https://backup.example/b.mp4"));
        PlaybackSessionStore.Session session = store.register("movie:7", "s1:e1", routes);
        assertTrue(session.token.matches("[0-9a-f]{32}"));
        assertEquals(2, session.routes.size());
        assertSame(session, store.get(session.token));
        assertEquals(1, store.size());
        now.set(5999);
        assertNotNull(store.get(session.token));
        now.set(6000);
        assertNull(store.get(session.token));
        assertEquals(0, store.size());
        assertNull(store.get(null));
        assertNull(store.get("../token"));
        assertThrows(IllegalArgumentException.class, () -> store.register("movie:7", "s1:e1",
                Collections.singletonList(route("movie:8", "s1:e1", "https://media.example/a.m3u8"))));
        assertThrows(UnsupportedOperationException.class, () -> session.routes.clear());
    }

    @Test public void liveSessionCarriesOrderedChannelsAndSelection() {
        AtomicLong now = new AtomicLong(1000);
        PlaybackSessionStore store = new PlaybackSessionStore(now::get, 5000);
        PlaybackRoute a = new PlaybackRoute("live:aaa", "s1:e1", "live", "央视", "频道A", "直连", "频道A", "HLS", "https://live.example/a.m3u8", 0);
        PlaybackRoute b = new PlaybackRoute("live:bbb", "s1:e1", "live", "卫视", "频道B", "直连", "频道B", "FLV", "https://live.example/b.flv", 0);
        PlaybackSessionStore.LiveSession session = store.registerLive(Arrays.asList(a, b), 1);
        assertTrue(session.token.matches("[0-9a-f]{32}"));
        assertEquals(2, session.channels.size());
        assertEquals(1, session.selected);
        assertSame(session, store.getLive(session.token));
        assertNull(store.get(session.token));
        assertThrows(IllegalArgumentException.class, () -> store.registerLive(Collections.singletonList(route("movie:7", "s1:e1", "https://media.example/a.m3u8")), 0));
        assertThrows(IllegalArgumentException.class, () -> store.registerLive(Arrays.asList(a, b), 2));
        store.clear();
        assertNull(store.getLive(session.token));
    }

    @Test public void boundedStoreEvictsOldestAndCapsRouteCount() {
        AtomicLong now = new AtomicLong(1000);
        PlaybackSessionStore store = new PlaybackSessionStore(now::get, 60000);
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < PlaybackSessionStore.MAX_SESSIONS + 2; i++) {
            tokens.add(store.register("movie:7", "s1:e1",
                    Collections.singletonList(route("movie:7", "s1:e1", "https://media.example/" + i + ".m3u8"))).token);
        }
        assertEquals(PlaybackSessionStore.MAX_SESSIONS, store.size());
        assertNull(store.get(tokens.get(0)));
        assertNotNull(store.get(tokens.get(tokens.size() - 1)));
        List<PlaybackRoute> tooMany = new ArrayList<>();
        for (int i = 0; i < PlaybackSessionStore.MAX_ROUTES + 1; i++)
            tooMany.add(route("movie:7", "s1:e1", "https://media.example/" + i + ".m3u8"));
        assertThrows(IllegalArgumentException.class, () -> store.register("movie:7", "s1:e1", tooMany));
        store.clear();
        assertEquals(0, store.size());
    }
}
