package app.liteflix.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Process-local opaque playback sessions. Only native activities exchange the
 * session token; resolved URLs never cross the WebView bridge or disk.
 */
public final class PlaybackSessionStore {
    public interface TimeSource { long millis(); }
    public static final long DEFAULT_TTL_MS = 15L * 60 * 1000;
    public static final int MAX_SESSIONS = 32;
    public static final int MAX_ROUTES = 24;
    public static final PlaybackSessionStore SHARED = new PlaybackSessionStore();

    public static final class Session {
        public final String token, itemId, episodeId;
        public final List<PlaybackRoute> routes;
        private final long createdAt;

        private Session(String token, String itemId, String episodeId, List<PlaybackRoute> routes, long createdAt) {
            this.token = token; this.itemId = itemId; this.episodeId = episodeId;
            this.routes = Collections.unmodifiableList(new ArrayList<>(routes));
            this.createdAt = createdAt;
        }
    }

    private final TimeSource clock;
    private final long ttlMs;
    private final LinkedHashMap<String, Session> sessions = new LinkedHashMap<>(8, .75f, true);

    public PlaybackSessionStore() { this(() -> System.currentTimeMillis(), DEFAULT_TTL_MS); }

    PlaybackSessionStore(TimeSource clock, long ttlMs) {
        if (clock == null || ttlMs <= 0) throw new IllegalArgumentException("Invalid session store");
        this.clock = clock;
        this.ttlMs = ttlMs;
    }

    public synchronized Session register(String itemId, String episodeId, List<PlaybackRoute> routes) {
        if (!Policy.id(itemId) || !Policy.episode(episodeId) || routes == null || routes.isEmpty()
                || routes.size() > MAX_ROUTES) throw new IllegalArgumentException("Invalid playback session");
        List<PlaybackRoute> copy = new ArrayList<>();
        for (PlaybackRoute route : routes) {
            if (route == null || !itemId.equals(route.itemId) || !episodeId.equals(route.episodeId))
                throw new IllegalArgumentException("Mismatched playback route");
            copy.add(route);
        }
        long now = clock.millis();
        prune(now);
        while (sessions.size() >= MAX_SESSIONS) {
            Iterator<String> it = sessions.keySet().iterator();
            if (!it.hasNext()) break;
            it.next(); it.remove();
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        Session session = new Session(token, itemId, episodeId, copy, now);
        sessions.put(token, session);
        return session;
    }

    public synchronized Session get(String token) {
        if (token == null || token.isEmpty() || token.length() > 64) return null;
        Session session = sessions.get(token);
        if (session == null) return null;
        if (expired(session, clock.millis())) {
            sessions.remove(token);
            return null;
        }
        return session;
    }

    public synchronized void clear() { sessions.clear(); }

    public synchronized int size() { prune(clock.millis()); return sessions.size(); }

    private boolean expired(Session session, long now) {
        return now < session.createdAt || now - session.createdAt >= ttlMs;
    }

    private void prune(long now) {
        Iterator<Map.Entry<String, Session>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            if (expired(it.next().getValue(), now)) it.remove();
        }
    }
}
