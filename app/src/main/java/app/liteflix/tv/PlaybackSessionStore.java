package app.liteflix.tv;

import app.liteflix.tv.data.PlaybackPlan;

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
    public static final int MAX_LIVE_SESSIONS = 8;
    public static final int MAX_ROUTES = 24;
    public static final PlaybackSessionStore SHARED = new PlaybackSessionStore();

    public static final class Session {
        public final String token, itemId, episodeId;
        public final List<PlaybackRoute> routes;
        public final List<String> episodeIds;
        private final Map<String, List<PlaybackRoute>> episodeRoutes;
        private final long createdAt;

        private Session(String token, String itemId, String episodeId, List<String> episodeIds,
                        Map<String, List<PlaybackRoute>> episodeRoutes, long createdAt) {
            this.token = token; this.itemId = itemId; this.episodeId = episodeId;
            this.episodeIds = Collections.unmodifiableList(new ArrayList<>(episodeIds));
            Map<String, List<PlaybackRoute>> copy = new LinkedHashMap<>();
            for (String episode : episodeIds)
                copy.put(episode, Collections.unmodifiableList(new ArrayList<>(episodeRoutes.get(episode))));
            this.episodeRoutes = Collections.unmodifiableMap(copy);
            this.routes = this.episodeRoutes.get(episodeId);
            this.createdAt = createdAt;
        }

        public List<PlaybackRoute> routes(String episode) {
            List<PlaybackRoute> list = episodeRoutes.get(episode);
            return list == null ? Collections.emptyList() : list;
        }
    }

    public static final class LiveSession {
        public final String token;
        public final List<PlaybackRoute> channels;
        public final int selected;
        private final long createdAt;

        private LiveSession(String token, List<PlaybackRoute> channels, int selected, long createdAt) {
            this.token = token;
            this.channels = Collections.unmodifiableList(new ArrayList<>(channels));
            this.selected = selected;
            this.createdAt = createdAt;
        }
    }

    private final TimeSource clock;
    private final long ttlMs;
    private final LinkedHashMap<String, Session> sessions = new LinkedHashMap<>(8, .75f, true);
    private final LinkedHashMap<String, LiveSession> liveSessions = new LinkedHashMap<>(4, .75f, true);

    public PlaybackSessionStore() { this(() -> System.currentTimeMillis(), DEFAULT_TTL_MS); }

    PlaybackSessionStore(TimeSource clock, long ttlMs) {
        if (clock == null || ttlMs <= 0) throw new IllegalArgumentException("Invalid session store");
        this.clock = clock;
        this.ttlMs = ttlMs;
    }

    public synchronized Session register(String itemId, String episodeId, List<PlaybackRoute> routes) {
        Map<String, List<PlaybackRoute>> byEpisode = new LinkedHashMap<>();
        byEpisode.put(episodeId, routes);
        return registerInternal(itemId, episodeId, Collections.singletonList(episodeId), byEpisode);
    }

    public synchronized Session register(PlaybackPlan plan) {
        if (plan == null) throw new IllegalArgumentException("Invalid playback plan");
        List<PlaybackRoute> current = plan.routes(plan.episodeId);
        if (current == null || current.isEmpty()) throw new IllegalArgumentException("Empty playback plan");
        return registerInternal(plan.itemId, plan.episodeId, plan.episodeIds, plan.allRoutes());
    }

    private Session registerInternal(String itemId, String episodeId, List<String> episodeIds,
                                     Map<String, List<PlaybackRoute>> episodeRoutes) {
        if (!Policy.id(itemId) || !Policy.episode(episodeId) || episodeIds == null || episodeIds.isEmpty()
                || !episodeIds.contains(episodeId) || episodeRoutes == null)
            throw new IllegalArgumentException("Invalid playback session");
        Map<String, List<PlaybackRoute>> copy = new LinkedHashMap<>();
        for (String episode : episodeIds) {
            if (!Policy.episode(episode)) throw new IllegalArgumentException("Invalid episode id");
            List<PlaybackRoute> list = episodeRoutes.get(episode);
            if (list == null || list.size() > MAX_ROUTES)
                throw new IllegalArgumentException("Invalid episode routes");
            List<PlaybackRoute> checked = new ArrayList<>();
            for (PlaybackRoute route : list) {
                if (route == null || !itemId.equals(route.itemId) || !episode.equals(route.episodeId))
                    throw new IllegalArgumentException("Mismatched playback route");
                checked.add(route);
            }
            copy.put(episode, checked);
        }
        if (copy.get(episodeId).isEmpty()) throw new IllegalArgumentException("Empty current episode");
        long now = clock.millis();
        prune(now);
        while (sessions.size() >= MAX_SESSIONS) {
            Iterator<String> it = sessions.keySet().iterator();
            if (!it.hasNext()) break;
            it.next(); it.remove();
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        Session session = new Session(token, itemId, episodeId, episodeIds, copy, now);
        sessions.put(token, session);
        return session;
    }

    public synchronized LiveSession registerLive(List<PlaybackRoute> channels, int selected) {
        if (channels == null || channels.isEmpty() || selected < 0 || selected >= channels.size()
                || channels.size() > 500) throw new IllegalArgumentException("Invalid live session");
        List<PlaybackRoute> copy = new ArrayList<>();
        for (PlaybackRoute route : channels) {
            if (route == null || !route.itemId.startsWith("live:") || !"s1:e1".equals(route.episodeId))
                throw new IllegalArgumentException("Invalid live channel");
            copy.add(route);
        }
        long now = clock.millis();
        prune(now);
        while (liveSessions.size() >= MAX_LIVE_SESSIONS) {
            Iterator<String> it = liveSessions.keySet().iterator();
            if (!it.hasNext()) break;
            it.next(); it.remove();
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        LiveSession session = new LiveSession(token, copy, selected, now);
        liveSessions.put(token, session);
        return session;
    }

    public synchronized Session get(String token) {
        if (token == null || token.isEmpty() || token.length() > 64) return null;
        Session session = sessions.get(token);
        if (session == null) return null;
        if (expired(session.createdAt, clock.millis())) {
            sessions.remove(token);
            return null;
        }
        return session;
    }

    public synchronized LiveSession getLive(String token) {
        if (token == null || token.isEmpty() || token.length() > 64) return null;
        LiveSession session = liveSessions.get(token);
        if (session == null) return null;
        if (expired(session.createdAt, clock.millis())) {
            liveSessions.remove(token);
            return null;
        }
        return session;
    }

    public synchronized void clear() { sessions.clear(); liveSessions.clear(); }

    public synchronized int size() { prune(clock.millis()); return sessions.size(); }

    private boolean expired(long createdAt, long now) {
        return now < createdAt || now - createdAt >= ttlMs;
    }

    private void prune(long now) {
        Iterator<Map.Entry<String, Session>> it = sessions.entrySet().iterator();
        while (it.hasNext()) if (expired(it.next().getValue().createdAt, now)) it.remove();
        Iterator<Map.Entry<String, LiveSession>> live = liveSessions.entrySet().iterator();
        while (live.hasNext()) if (expired(live.next().getValue().createdAt, now)) live.remove();
    }
}
