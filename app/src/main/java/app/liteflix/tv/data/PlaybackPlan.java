package app.liteflix.tv.data;

import app.liteflix.tv.PlaybackRoute;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable per-item route plan for one catalog lookup. URLs remain native-only. */
public final class PlaybackPlan {
    public final String itemId, episodeId;
    public final List<String> episodeIds;
    private final Map<String, List<PlaybackRoute>> routes;

    PlaybackPlan(String itemId, String episodeId, List<String> episodeIds,
                 Map<String, List<PlaybackRoute>> routes) {
        if (itemId == null || episodeId == null || episodeIds == null || !episodeIds.contains(episodeId)
                || routes == null) throw new IllegalArgumentException("Invalid playback plan");
        this.itemId = itemId;
        this.episodeId = episodeId;
        this.episodeIds = Collections.unmodifiableList(new ArrayList<>(episodeIds));
        Map<String, List<PlaybackRoute>> copy = new LinkedHashMap<>();
        for (String ep : episodeIds) {
            List<PlaybackRoute> list = routes.get(ep);
            copy.put(ep, Collections.unmodifiableList(new ArrayList<>(list == null ? Collections.emptyList() : list)));
        }
        this.routes = Collections.unmodifiableMap(copy);
    }

    public List<PlaybackRoute> routes(String episode) {
        List<PlaybackRoute> list = routes.get(episode);
        return list == null ? Collections.emptyList() : list;
    }

    public Map<String, List<PlaybackRoute>> allRoutes() { return routes; }
}
